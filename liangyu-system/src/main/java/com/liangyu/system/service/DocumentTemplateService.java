package com.liangyu.system.service;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.math.BigInteger;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;
import org.apache.poi.util.Units;
import org.apache.poi.xwpf.usermodel.IBodyElement;
import org.apache.poi.xwpf.usermodel.ParagraphAlignment;
import org.apache.poi.xwpf.usermodel.XWPFDocument;
import org.apache.poi.xwpf.usermodel.XWPFParagraph;
import org.apache.poi.xwpf.usermodel.XWPFRun;
import org.apache.poi.xwpf.usermodel.XWPFTable;
import org.apache.poi.xwpf.usermodel.XWPFTableCell;
import org.apache.poi.xwpf.usermodel.XWPFTableRow;
import org.openxmlformats.schemas.wordprocessingml.x2006.main.CTPPr;
import org.openxmlformats.schemas.wordprocessingml.x2006.main.CTRPr;
import org.openxmlformats.schemas.wordprocessingml.x2006.main.CTRow;
import org.openxmlformats.schemas.wordprocessingml.x2006.main.CTTabStop;
import org.openxmlformats.schemas.wordprocessingml.x2006.main.CTTcPr;
import org.openxmlformats.schemas.wordprocessingml.x2006.main.STTabJc;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;
import com.liangyu.common.exception.ServiceException;
import com.liangyu.common.utils.SecurityUtils;
import com.liangyu.common.utils.StringUtils;
import com.liangyu.common.utils.file.FileUploadUtils;
import com.liangyu.common.utils.file.SafeFilePaths;
import com.liangyu.system.service.DocumentTemplateBusinessAdapter.BusinessDocument;
import com.liangyu.system.service.DocumentTemplateBusinessAdapter.FieldDefinition;
import com.liangyu.system.service.DocumentTemplateBusinessAdapter.FieldType;
import com.liangyu.system.service.DocumentTemplateBusinessAdapter.FieldValue;
import com.liangyu.system.service.DocumentTemplateBusinessAdapter.ImageValue;
import com.liangyu.system.service.DocumentTemplateBusinessAdapter.ImageGalleryDefinition;
import com.liangyu.system.service.DocumentTemplateBusinessAdapter.IndexedFieldDefinition;

/**
 * 通用 Word 模板存储、预检和导出服务。
 *
 * <p>职责：只接受服务端注册的业务适配器，实时扫描模板目录并对 DOCX 安全、标签兼容性和业务数据做校验。
 * 不持久化模板元数据或预检状态。</p>
 */
@Service("documentTemplateService")
public class DocumentTemplateService
{
    private static final Pattern EXPLICIT_LABEL = Pattern.compile("^\\s*([\\p{IsHan}][^：:\\r\\n]{0,39})\\s*[：:]\\s*(.*)$", Pattern.DOTALL);
    private static final long MAX_UNCOMPRESSED_SIZE = 50L * 1024 * 1024;
    private static final int MAX_ZIP_ENTRIES = 2000;
    private static final double MAX_IMAGE_WIDTH_POINTS = 420D;
    private static final double MAX_IMAGE_HEIGHT_POINTS = 540D;
    private static final double MAX_SIGNATURE_WIDTH_POINTS = 80D;
    private static final double MAX_SIGNATURE_HEIGHT_POINTS = 28D;
    private static final int LONG_TEXT_INDENT_TWIPS = 420;
    private final Map<String, DocumentTemplateBusinessAdapter> adapters;

    /** 注册全部业务适配器，并拒绝重复业务编码。 */
    public DocumentTemplateService(List<DocumentTemplateBusinessAdapter> adapterList)
    {
        Map<String, DocumentTemplateBusinessAdapter> registered = new LinkedHashMap<>();
        for (DocumentTemplateBusinessAdapter adapter : adapterList)
        {
            String code = normalizeBusinessCode(adapter.businessCode());
            if (registered.putIfAbsent(code, adapter) != null)
            {
                throw new IllegalStateException("文档模板业务编码重复: " + adapter.businessCode());
            }
            validateAdapter(adapter);
        }
        this.adapters = Map.copyOf(registered);
    }

    /** 动态权限表达式入口；未知业务编码始终拒绝。 */
    public boolean hasPermission(String businessCode)
    {
        DocumentTemplateBusinessAdapter adapter = adapters.get(normalizeBusinessCode(businessCode));
        return adapter != null && SecurityUtils.hasPermi(adapter.permission());
    }

    /** 实时列举当前业务模板并重新执行安全和兼容性预检。 */
    public List<TemplateSummary> list(String businessCode)
    {
        DocumentTemplateBusinessAdapter adapter = requireAuthorizedAdapter(businessCode);
        Path directory = businessDirectory(adapter, true);
        try (Stream<Path> paths = Files.list(directory))
        {
            return paths
                    .filter(path -> Files.isRegularFile(path, LinkOption.NOFOLLOW_LINKS))
                    .filter(path -> path.getFileName().toString().toLowerCase(Locale.ROOT).endsWith(".docx"))
                    .map(path -> summary(path, adapter))
                    .sorted(Comparator.comparingLong(TemplateSummary::lastModified).reversed())
                    .toList();
        }
        catch (IOException e)
        {
            throw new ServiceException("模板目录读取失败");
        }
    }

    /** 上传模板；先在同目录临时文件中完成安全和标签预检，再原子落盘。 */
    public TemplateSummary upload(String businessCode, MultipartFile file)
    {
        DocumentTemplateBusinessAdapter adapter = requireAuthorizedAdapter(businessCode);
        String originalName = safeDocxName(file == null ? null : file.getOriginalFilename());
        if (file == null || file.isEmpty())
        {
            throw new ServiceException("模板文件不能为空");
        }
        if (file.getSize() > FileUploadUtils.DEFAULT_MAX_SIZE)
        {
            throw new ServiceException("模板文件大小不能超过 10MB");
        }
        Path directory = businessDirectory(adapter, true);
        rejectDuplicateName(directory, originalName);
        Path temporary = null;
        try
        {
            temporary = Files.createTempFile(directory, ".upload-", ".tmp");
            requireDirectChild(directory, temporary);
            try (InputStream input = file.getInputStream())
            {
                Files.copy(input, temporary, StandardCopyOption.REPLACE_EXISTING);
            }
            validateDocxSecurity(temporary);
            List<Issue> issues = inspectTemplate(temporary, adapter, null, false);
            Path target = directory.resolve(originalName).normalize();
            requireDirectChild(directory, target);
            try
            {
                Files.move(temporary, target, StandardCopyOption.ATOMIC_MOVE);
            }
            catch (AtomicMoveNotSupportedException e)
            {
                Files.move(temporary, target);
            }
            temporary = null;
            return new TemplateSummary(originalName, Files.size(target), Files.getLastModifiedTime(target).toMillis(),
                    issues.isEmpty(), issues);
        }
        catch (java.nio.file.FileAlreadyExistsException e)
        {
            throw new ServiceException("同名模板已存在，请先删除后再上传");
        }
        catch (IOException e)
        {
            throw new ServiceException("模板上传失败");
        }
        finally
        {
            if (temporary != null)
            {
                try
                {
                    requireDirectChild(directory, temporary);
                    Files.deleteIfExists(temporary);
                }
                catch (IOException | ServiceException ignored)
                {
                }
            }
        }
    }

    /** 永久删除服务端已确认属于当前业务目录的模板文件。 */
    public void delete(String businessCode, String templateName)
    {
        DocumentTemplateBusinessAdapter adapter = requireAuthorizedAdapter(businessCode);
        Path template = resolveExistingTemplate(adapter, templateName);
        try
        {
            Files.delete(template);
        }
        catch (IOException e)
        {
            throw new ServiceException("模板删除失败，文件可能正在使用中");
        }
    }

    /**
     * 正式导出；重新完成权限、路径、安全、标签兼容性和已保存业务数据校验。
     */
    public ExportResult export(ExportRequest request)
    {
        if (request == null)
        {
            throw new ServiceException("导出参数不能为空");
        }
        DocumentTemplateBusinessAdapter adapter = requireAuthorizedAdapter(request.businessCode());
        Path template = resolveExistingTemplate(adapter, request.templateName());
        try
        {
            validateDocxSecurity(template);
        }
        catch (ServiceException e)
        {
            throw new TemplateValidationException("模板安全校验未通过",
                    List.of(new Issue("SECURITY", "", "文档包", e.getMessage())));
        }
        BusinessDocument data;
        try
        {
            data = adapter.load(request.recordId(), SecurityUtils.getUsername(), SecurityUtils.getUserId());
        }
        catch (ServiceException e)
        {
            throw new TemplateValidationException("业务数据校验未通过",
                    List.of(new Issue("BUSINESS_DATA", "", "业务记录", e.getMessage())));
        }
        if (data == null)
        {
            throw new TemplateValidationException("业务数据校验未通过",
                    List.of(new Issue("BUSINESS_DATA", "", "业务记录", "业务适配器未返回已保存数据")));
        }
        try (XWPFDocument document = new XWPFDocument(Files.newInputStream(template));
                ByteArrayOutputStream output = new ByteArrayOutputStream())
        {
            List<Issue> issues = inspectDocument(document, adapter, data, true);
            if (!issues.isEmpty())
            {
                throw new TemplateValidationException("模板与当前业务不兼容", issues);
            }
            document.write(output);
            String fileName = safeExportPart(adapter.businessName()) + "-"
                    + safeExportPart(StringUtils.defaultIfBlank(data.businessNo(), request.recordId())) + "-"
                    + stripDocxSuffix(request.templateName()) + ".docx";
            return new ExportResult(output.toByteArray(), fileName, data.warnings());
        }
        catch (TemplateValidationException e)
        {
            throw e;
        }
        catch (IOException e)
        {
            throw new ServiceException("模板导出失败，请检查模板文件");
        }
    }

    private TemplateSummary summary(Path path, DocumentTemplateBusinessAdapter adapter)
    {
        try
        {
            requireDirectChild(businessDirectory(adapter, false), path);
        }
        catch (IOException e)
        {
            throw new ServiceException("模板文件路径无法校验");
        }
        List<Issue> issues = new ArrayList<>();
        try
        {
            validateDocxSecurity(path);
            issues.addAll(inspectTemplate(path, adapter, null, false));
            return new TemplateSummary(path.getFileName().toString(), Files.size(path),
                    Files.getLastModifiedTime(path).toMillis(), issues.isEmpty(), issues);
        }
        catch (RuntimeException | IOException e)
        {
            issues.add(new Issue("SECURITY", "", "文档包", e.getMessage() == null ? "模板文件无法读取" : e.getMessage()));
            return new TemplateSummary(path.getFileName().toString(), safeSize(path), safeLastModified(path), false, issues);
        }
    }

    private List<Issue> inspectTemplate(Path path, DocumentTemplateBusinessAdapter adapter,
            BusinessDocument data, boolean fill)
    {
        try (XWPFDocument document = new XWPFDocument(Files.newInputStream(path)))
        {
            return inspectDocument(document, adapter, data, fill);
        }
        catch (IOException e)
        {
            return List.of(new Issue("DAMAGED_DOCUMENT", "", "文档包", "DOCX 已损坏、加密或无法读取"));
        }
    }

    private List<Issue> inspectDocument(XWPFDocument document, DocumentTemplateBusinessAdapter adapter,
            BusinessDocument data, boolean fill)
    {
        TemplateContext context = new TemplateContext(adapter, data, fill);
        int paragraphIndex = 0;
        int tableIndex = 0;
        for (IBodyElement element : document.getBodyElements())
        {
            if (element instanceof XWPFParagraph paragraph)
            {
                scanParagraph(paragraph, "正文第" + (++paragraphIndex) + "段", context);
            }
            else if (element instanceof XWPFTable table)
            {
                scanTable(table, "表格" + (++tableIndex), context);
            }
        }
        return List.copyOf(context.issues);
    }

    private void scanTable(XWPFTable table, String location, TemplateContext context)
    {
        expandIndexedRows(table, context);
        Set<XWPFTableCell> structuralCells = renderImageGalleries(table, context);
        List<XWPFTableRow> rows = table.getRows();
        for (int rowIndex = 0; rowIndex < rows.size(); rowIndex++)
        {
            List<XWPFTableCell> cells = rows.get(rowIndex).getTableCells();
            for (int columnIndex = 0; columnIndex < cells.size(); columnIndex++)
            {
                XWPFTableCell cell = cells.get(columnIndex);
                FieldDefinition definition = context.definition(cell.getText());
                if (definition == null)
                {
                    continue;
                }
                String cellLocation = location + "第" + (rowIndex + 1) + "行第" + (columnIndex + 1) + "列";
                XWPFTableCell target = columnIndex + 1 < cells.size() ? cells.get(columnIndex + 1) : null;
                if (target == null)
                {
                    continue;
                }
                definition = context.nextDefinition(cell.getText());
                if (definition == null)
                {
                    continue;
                }
                structuralCells.add(cell);
                if (definition.type() == FieldType.STATIC)
                {
                    if (target != null && context.definition(target.getText()) == null)
                    {
                        structuralCells.add(target);
                    }
                    context.matched++;
                    continue;
                }
                List<InlineLabelMatch> targetMatches = context.labelMatches(target.getText());
                if (context.definition(target.getText()) != null)
                {
                    context.issue("MISSING_TARGET", definition.label(), cellLocation,
                            "请在标签右侧增加可写入的单元格");
                    continue;
                }
                structuralCells.add(target);
                context.matched++;
                if (!targetMatches.isEmpty())
                {
                    writeMixedTargetCell(target, definition, context);
                }
                else if (context.fill)
                {
                    writeCell(target, definition, context.value(definition.key()));
                }
            }
        }
        for (int rowIndex = 0; rowIndex < rows.size(); rowIndex++)
        {
            List<XWPFTableCell> cells = rows.get(rowIndex).getTableCells();
            for (int columnIndex = 0; columnIndex < cells.size(); columnIndex++)
            {
                XWPFTableCell cell = cells.get(columnIndex);
                String cellLocation = location + "第" + (rowIndex + 1) + "行第" + (columnIndex + 1) + "列";
                if (!structuralCells.contains(cell))
                {
                    int paragraphIndex = 0;
                    while (paragraphIndex < cell.getParagraphs().size())
                    {
                        XWPFParagraph paragraph = cell.getParagraphs().get(paragraphIndex);
                        FieldDefinition definition = scanParagraph(paragraph,
                                cellLocation + "第" + (paragraphIndex + 1) + "段", context);
                        if (context.fill && definition != null && definition.type() == FieldType.TEXT_BLOCK)
                        {
                            clearTextBlockContinuation(cell, paragraphIndex, context);
                        }
                        paragraphIndex++;
                    }
                }
                int nestedIndex = 0;
                for (XWPFTable nested : cell.getTables())
                {
                    scanTable(nested, cellLocation + "内表格" + (++nestedIndex), context);
                }
            }
        }
    }

    /** 左侧标签的值与右侧单元格内的其他字段共存时，分别填写且不互相删除。 */
    private void writeMixedTargetCell(XWPFTableCell cell, FieldDefinition primary, TemplateContext context)
    {
        boolean primaryUsed = false;
        for (XWPFParagraph paragraph : cell.getParagraphs())
        {
            String text = StringUtils.defaultString(paragraph.getText());
            List<InlineLabelMatch> matches = context.labelMatches(text);
            if (matches.isEmpty())
            {
                continue;
            }
            StringBuilder output = new StringBuilder();
            if (!primaryUsed)
            {
                output.append(context.value(primary.key()).text());
                output.append(trailingWhitespace(text.substring(0, matches.get(0).start())));
                primaryUsed = true;
            }
            else
            {
                output.append(text, 0, matches.get(0).start());
            }
            for (int index = 0; index < matches.size(); index++)
            {
                InlineLabelMatch match = matches.get(index);
                FieldDefinition definition = context.nextDefinition(match.label());
                if (definition == null)
                {
                    continue;
                }
                context.matched++;
                int nextStart = index + 1 < matches.size() ? matches.get(index + 1).start() : text.length();
                String originalValue = text.substring(match.end(), nextStart);
                output.append(text, match.start(), match.end());
                output.append(definition.type() == FieldType.STATIC
                        ? originalValue : context.value(definition.key()).text());
                if (definition.type() != FieldType.STATIC && index + 1 < matches.size())
                {
                    output.append(trailingWhitespace(originalValue));
                }
            }
            if (context.fill)
            {
                setParagraphText(paragraph, output.toString());
            }
        }
        if (!primaryUsed && context.fill)
        {
            writeCell(cell, primary, context.value(primary.key()));
        }
    }

    /** 按模板中的首组“图片行 + 标题行”复制或删除动态图片区。 */
    private Set<XWPFTableCell> renderImageGalleries(XWPFTable table, TemplateContext context)
    {
        Set<XWPFTableCell> structuralCells = new HashSet<>();
        for (ImageGalleryDefinition definition : context.imageGalleryDefinitions())
        {
            GalleryAnchor anchor = findImageGalleryAnchor(table, definition);
            if (anchor == null)
            {
                continue;
            }
            context.matched++;
            if (!context.fill)
            {
                structuralCells.addAll(anchor.imageRow().getTableCells());
                structuralCells.addAll(anchor.captionRow().getTableCells());
                continue;
            }
            List<ImageValue> images = context.value(definition.key()).images();
            if (images.isEmpty())
            {
                int captionIndex = table.getRows().indexOf(anchor.captionRow());
                int imageIndex = table.getRows().indexOf(anchor.imageRow());
                table.removeRow(Math.max(captionIndex, imageIndex));
                table.removeRow(Math.min(captionIndex, imageIndex));
                continue;
            }
            List<GalleryRows> rowPairs = expandImageGalleryRows(table, anchor, definition, images.size());
            int imageIndex = 0;
            for (GalleryRows pair : rowPairs)
            {
                int remaining = images.size() - imageIndex;
                boolean single = remaining == 1;
                if (single)
                {
                    mergeRowCells(pair.imageRow());
                    mergeRowCells(pair.captionRow());
                }
                List<XWPFTableCell> imageCells = pair.imageRow().getTableCells();
                List<XWPFTableCell> captionCells = pair.captionRow().getTableCells();
                int items = Math.min(definition.columns(), remaining);
                for (int column = 0; column < items; column++)
                {
                    ImageValue image = images.get(imageIndex);
                    writeGalleryImage(imageCells.get(column), image);
                    clearCellParagraphs(captionCells.get(column));
                    XWPFParagraph caption = captionCells.get(column).getParagraphs().get(0);
                    caption.setAlignment(ParagraphAlignment.CENTER);
                    setParagraphText(caption, definition.labelPrefix()
                            + (definition.startIndex() + imageIndex) + "：");
                    imageIndex++;
                }
                structuralCells.addAll(imageCells);
                structuralCells.addAll(captionCells);
            }
        }
        return structuralCells;
    }

    private GalleryAnchor findImageGalleryAnchor(XWPFTable table, ImageGalleryDefinition definition)
    {
        List<XWPFTableRow> rows = table.getRows();
        for (int rowIndex = 1; rowIndex < rows.size(); rowIndex++)
        {
            List<XWPFTableCell> cells = rows.get(rowIndex).getTableCells();
            if (cells.size() < definition.columns())
            {
                continue;
            }
            boolean matches = true;
            for (int column = 0; column < definition.columns(); column++)
            {
                int expected = definition.startIndex() + column;
                if (!isGalleryCaption(cells.get(column).getText(), definition.labelPrefix(), expected))
                {
                    matches = false;
                    break;
                }
            }
            if (matches)
            {
                return new GalleryAnchor(rows.get(rowIndex - 1), rows.get(rowIndex));
            }
        }
        return null;
    }

    private boolean isGalleryCaption(String text, String prefix, int index)
    {
        String expression = "^\\s*" + Pattern.quote(prefix) + "\\s*" + index + "\\s*[：:].*$";
        return Pattern.compile(expression, Pattern.DOTALL).matcher(StringUtils.defaultString(text)).matches();
    }

    private List<GalleryRows> expandImageGalleryRows(XWPFTable table, GalleryAnchor anchor,
            ImageGalleryDefinition definition, int imageCount)
    {
        int requiredPairs = (imageCount + definition.columns() - 1) / definition.columns();
        List<GalleryRows> pairs = new ArrayList<>();
        pairs.add(new GalleryRows(anchor.imageRow(), anchor.captionRow()));
        CTRow imageTemplate = (CTRow) anchor.imageRow().getCtRow().copy();
        CTRow captionTemplate = (CTRow) anchor.captionRow().getCtRow().copy();
        XWPFTableRow previousCaption = anchor.captionRow();
        for (int pairIndex = 1; pairIndex < requiredPairs; pairIndex++)
        {
            int insertAt = table.getRows().indexOf(previousCaption) + 1;
            XWPFTableRow imageRow = new XWPFTableRow((CTRow) imageTemplate.copy(), table);
            XWPFTableRow captionRow = new XWPFTableRow((CTRow) captionTemplate.copy(), table);
            table.addRow(imageRow, insertAt);
            table.addRow(captionRow, insertAt + 1);
            pairs.add(new GalleryRows(imageRow, captionRow));
            previousCaption = captionRow;
        }
        return pairs;
    }

    private void mergeRowCells(XWPFTableRow row)
    {
        List<XWPFTableCell> cells = row.getTableCells();
        if (cells.size() < 2)
        {
            return;
        }
        XWPFTableCell first = cells.get(0);
        BigInteger width = BigInteger.ZERO;
        BigInteger span = BigInteger.ZERO;
        for (XWPFTableCell cell : cells)
        {
            CTTcPr properties = cell.getCTTc().isSetTcPr()
                    ? cell.getCTTc().getTcPr() : cell.getCTTc().addNewTcPr();
            if (properties.isSetTcW() && properties.getTcW().getW() != null)
            {
                width = width.add(properties.getTcW().getW());
            }
            span = span.add(properties.isSetGridSpan() && properties.getGridSpan().getVal() != null
                    ? properties.getGridSpan().getVal() : BigInteger.ONE);
        }
        CTTcPr firstProperties = first.getCTTc().isSetTcPr()
                ? first.getCTTc().getTcPr() : first.getCTTc().addNewTcPr();
        if (width.signum() > 0)
        {
            (firstProperties.isSetTcW() ? firstProperties.getTcW() : firstProperties.addNewTcW()).setW(width);
        }
        (firstProperties.isSetGridSpan() ? firstProperties.getGridSpan()
                : firstProperties.addNewGridSpan()).setVal(span);
        for (int index = row.getTableCells().size() - 1; index > 0; index--)
        {
            row.removeCell(index);
        }
    }

    private void writeGalleryImage(XWPFTableCell cell, ImageValue image)
    {
        clearCellParagraphs(cell);
        XWPFParagraph paragraph = cell.getParagraphs().get(0);
        paragraph.setAlignment(ParagraphAlignment.CENTER);
        double scale = Math.min(1D, Math.min(
                maxImageWidthPoints(cell) / Math.max(1D, image.width()),
                MAX_IMAGE_HEIGHT_POINTS / Math.max(1D, image.height())));
        try (InputStream input = new ByteArrayInputStream(image.bytes()))
        {
            paragraph.createRun().addPicture(input, image.pictureType(), image.name(),
                    Units.toEMU(Math.max(1, (int) Math.round(image.width() * scale))),
                    Units.toEMU(Math.max(1, (int) Math.round(image.height() * scale))));
        }
        catch (Exception e)
        {
            throw new ServiceException("图片附件写入 Word 失败: " + image.name());
        }
    }

    /** 仅在正式填充时，以起始编号行作为样式锚点补齐缺少的连续编号行。 */
    private void expandIndexedRows(XWPFTable table, TemplateContext context)
    {
        if (!context.fill)
        {
            return;
        }
        for (IndexedFieldDefinition definition : context.indexedDefinitions())
        {
            int lastRequiredIndex = context.lastRequiredIndex(definition);
            if (lastRequiredIndex <= definition.startIndex())
            {
                continue;
            }
            XWPFTableRow anchor = findIndexedRow(table, definition, definition.startIndex(), context);
            if (anchor == null)
            {
                continue;
            }
            for (int index = definition.startIndex() + 1; index <= lastRequiredIndex; index++)
            {
                if (findIndexedRow(table, definition, index, context) != null)
                {
                    continue;
                }
                XWPFTableRow previous = findIndexedRow(table, definition, index - 1, context);
                int insertAt = table.getRows().indexOf(previous) + 1;
                CTRow copiedRow = (CTRow) anchor.getCtRow().copy();
                XWPFTableRow inserted = new XWPFTableRow(copiedRow, table);
                table.addRow(inserted, insertAt);
                rewriteIndexedLabel(inserted, definition, index, context);
            }
        }
    }

    private XWPFTableRow findIndexedRow(XWPFTable table, IndexedFieldDefinition definition, int index,
            TemplateContext context)
    {
        for (XWPFTableRow row : table.getRows())
        {
            for (XWPFTableCell cell : row.getTableCells())
            {
                IndexedMatch match = context.indexedMatch(cell.getText());
                if (match != null && match.definition().equals(definition) && match.index() == index)
                {
                    return row;
                }
            }
        }
        return null;
    }

    private void rewriteIndexedLabel(XWPFTableRow row, IndexedFieldDefinition definition, int index,
            TemplateContext context)
    {
        for (XWPFTableCell cell : row.getTableCells())
        {
            IndexedMatch match = context.indexedMatch(cell.getText());
            if (match != null && match.definition().equals(definition)
                    && match.index() == definition.startIndex())
            {
                String source = StringUtils.defaultString(cell.getText()).stripTrailing();
                String colon = source.endsWith("：") ? "：" : source.endsWith(":") ? ":" : "";
                clearCellParagraphs(cell);
                setParagraphText(cell.getParagraphs().get(0), definition.labelPrefix() + index + colon);
                return;
            }
        }
    }

    private FieldDefinition scanParagraph(XWPFParagraph paragraph, String location, TemplateContext context)
    {
        String text = StringUtils.defaultString(paragraph.getText());
        List<InlineLabelMatch> matches = context.labelMatches(text);
        if (matches.isEmpty())
        {
            Matcher matcher = EXPLICIT_LABEL.matcher(text);
            if (matcher.matches())
            {
                String label = matcher.group(1).trim();
                context.issue("UNKNOWN_LABEL", label, location,
                        "请删除该标签，或改为当前业务字段词典中的标准标签");
            }
            return null;
        }
        InlineLabelMatch firstMatch = matches.get(0);
        FieldDefinition definition = context.nextDefinition(firstMatch.label());
        if (definition == null)
        {
            return null;
        }
        if (definition.type() == FieldType.IMAGES)
        {
            context.issue("INVALID_IMAGE_TARGET", definition.label(), location, "图片字段请放在表格标签右侧的单元格中");
            return definition;
        }
        if (definition.type() == FieldType.TEXT_AREA || definition.type() == FieldType.TEXT_BLOCK)
        {
            context.matched++;
            if (context.fill)
            {
                String prefix = text.substring(0, firstMatch.end());
                String value = context.value(definition.key()).text();
                setParagraphText(paragraph, prefix + (value.isEmpty() ? "" : "\n" + value), !value.isEmpty());
            }
            return definition;
        }
        if (definition.type() == FieldType.SIGNATURE_DATE)
        {
            context.matched++;
            if (context.fill)
            {
                String prefix = text.substring(0, firstMatch.end());
                XWPFTableCell cell = paragraph.getBody() instanceof XWPFTableCell tableCell ? tableCell : null;
                writeSignatureDate(paragraph, prefix, context.value(definition.key()), cell);
            }
            return definition;
        }
        return scanInlineFields(paragraph, text, matches, definition, context);
    }

    /** 同一段落中的普通文本和固定字段逐个替换，保留字段间原有制表符与空白。 */
    private FieldDefinition scanInlineFields(XWPFParagraph paragraph, String text, List<InlineLabelMatch> matches,
            FieldDefinition firstDefinition, TemplateContext context)
    {
        StringBuilder output = new StringBuilder();
        output.append(text, 0, matches.get(0).start());
        FieldDefinition first = firstDefinition;
        for (int index = 0; index < matches.size(); index++)
        {
            InlineLabelMatch match = matches.get(index);
            FieldDefinition definition = index == 0 ? firstDefinition : context.nextDefinition(match.label());
            if (definition == null)
            {
                continue;
            }
            context.matched++;
            int nextStart = index + 1 < matches.size() ? matches.get(index + 1).start() : text.length();
            String originalValue = text.substring(match.end(), nextStart);
            output.append(text, match.start(), match.end());
            if (definition.type() == FieldType.STATIC)
            {
                output.append(originalValue);
            }
            else
            {
                output.append(context.value(definition.key()).text());
                if (index + 1 < matches.size())
                {
                    output.append(trailingWhitespace(originalValue));
                }
            }
        }
        if (context.fill)
        {
            setParagraphText(paragraph, output.toString());
        }
        return first;
    }

    private String trailingWhitespace(String value)
    {
        int index = value.length();
        while (index > 0 && Character.isWhitespace(value.charAt(index - 1)))
        {
            index--;
        }
        return value.substring(index);
    }

    /** 清理文本区块的模板旧正文，以下一个已注册字段标签作为保留边界。 */
    private void clearTextBlockContinuation(XWPFTableCell cell, int paragraphIndex, TemplateContext context)
    {
        int nextIndex = paragraphIndex + 1;
        while (nextIndex < cell.getParagraphs().size())
        {
            String text = StringUtils.defaultString(cell.getParagraphs().get(nextIndex).getText());
            if (!context.labelMatches(text).isEmpty())
            {
                return;
            }
            cell.removeParagraph(nextIndex);
        }
    }

    private void writeCell(XWPFTableCell cell, FieldDefinition definition, FieldValue value)
    {
        if (definition.type() == FieldType.STATIC)
        {
            return;
        }
        clearCellParagraphs(cell);
        if (definition.type() == FieldType.TEXT
                || definition.type() == FieldType.TEXT_AREA
                || definition.type() == FieldType.TEXT_BLOCK)
        {
            setParagraphText(cell.getParagraphs().get(0), value.text());
            return;
        }
        if (definition.type() == FieldType.SIGNATURE_DATE)
        {
            writeSignatureDate(cell.getParagraphs().get(0), "", value, cell);
            return;
        }
        List<ImageValue> images = value.images();
        if (images.isEmpty())
        {
            setParagraphText(cell.getParagraphs().get(0), "");
            return;
        }
        for (int index = 0; index < images.size(); index++)
        {
            XWPFParagraph paragraph = index == 0 ? cell.getParagraphs().get(0) : cell.addParagraph();
            ImageValue image = images.get(index);
            double scale = Math.min(1D, Math.min(
                    maxImageWidthPoints(cell) / Math.max(1D, image.width()),
                    MAX_IMAGE_HEIGHT_POINTS / Math.max(1D, image.height())));
            try (InputStream input = new ByteArrayInputStream(image.bytes()))
            {
                paragraph.createRun().addPicture(input, image.pictureType(), image.name(),
                        Units.toEMU(Math.max(1, (int) Math.round(image.width() * scale))),
                        Units.toEMU(Math.max(1, (int) Math.round(image.height() * scale))));
            }
            catch (Exception e)
            {
                throw new ServiceException("图片附件写入 Word 失败: " + image.name());
            }
        }
    }

    private double maxImageWidthPoints(XWPFTableCell cell)
    {
        try
        {
            if (cell.getCTTc().isSetTcPr() && cell.getCTTc().getTcPr().isSetTcW()
                    && cell.getCTTc().getTcPr().getTcW().getW() != null)
            {
                double configuredWidth = cell.getCTTc().getTcPr().getTcW().getW().doubleValue() / 20D;
                if (configuredWidth > 36D)
                {
                    return Math.min(MAX_IMAGE_WIDTH_POINTS, configuredWidth - 8D);
                }
            }
        }
        catch (RuntimeException ignored)
        {
            // 模板宽度声明异常时使用页面级安全上限，正式内容仍不会越过常规正文宽度。
        }
        return MAX_IMAGE_WIDTH_POINTS;
    }

    private void clearCellParagraphs(XWPFTableCell cell)
    {
        while (cell.getParagraphs().size() > 1)
        {
            cell.removeParagraph(cell.getParagraphs().size() - 1);
        }
        if (cell.getParagraphs().isEmpty())
        {
            cell.addParagraph();
        }
        setParagraphText(cell.getParagraphs().get(0), "");
    }

    private void setParagraphText(XWPFParagraph paragraph, String text)
    {
        setParagraphText(paragraph, text, false);
    }

    private void setParagraphText(XWPFParagraph paragraph, String text, boolean indentLinesAfterFirst)
    {
        List<XWPFRun> runs = paragraph.getRuns();
        CTRPr style = runs.isEmpty() || !runs.get(0).getCTR().isSetRPr()
                ? null : (CTRPr) runs.get(0).getCTR().getRPr().copy();
        for (int index = paragraph.getRuns().size() - 1; index >= 0; index--)
        {
            paragraph.removeRun(index);
        }
        XWPFRun first = paragraph.createRun();
        if (style != null) first.getCTR().setRPr(style);
        String[] lines = StringUtils.defaultString(text).split("\\R", -1);
        if (indentLinesAfterFirst && lines.length > 1)
        {
            addLongTextIndentTab(paragraph);
        }
        appendText(first, lines.length == 0 ? "" : lines[0]);
        for (int index = 1; index < lines.length; index++)
        {
            first.addBreak();
            if (indentLinesAfterFirst)
            {
                first.addTab();
            }
            appendText(first, lines[index]);
        }
    }

    private void appendText(XWPFRun run, String text)
    {
        String[] parts = StringUtils.defaultString(text).split("\\t", -1);
        for (int index = 0; index < parts.length; index++)
        {
            if (index > 0)
            {
                run.addTab();
            }
            run.setText(parts[index]);
        }
    }

    /** 清除模板示例文字和图片，写入电子签名，并把同一任务日期放到当前单元格右侧。 */
    private void writeSignatureDate(XWPFParagraph paragraph, String prefix, FieldValue value, XWPFTableCell cell)
    {
        List<XWPFRun> runs = paragraph.getRuns();
        CTRPr style = runs.isEmpty() || !runs.get(0).getCTR().isSetRPr()
                ? null : (CTRPr) runs.get(0).getCTR().getRPr().copy();
        for (int index = paragraph.getRuns().size() - 1; index >= 0; index--)
        {
            paragraph.removeRun(index);
        }
        paragraph.setAlignment(ParagraphAlignment.LEFT);
        addSignatureDateTab(paragraph, cell);
        XWPFRun labelRun = paragraph.createRun();
        if (style != null) labelRun.getCTR().setRPr((CTRPr) style.copy());
        labelRun.setText(prefix);
        if (!value.images().isEmpty())
        {
            ImageValue image = value.images().get(0);
            double scale = Math.min(1D, Math.min(
                    MAX_SIGNATURE_WIDTH_POINTS / Math.max(1D, image.width()),
                    MAX_SIGNATURE_HEIGHT_POINTS / Math.max(1D, image.height())));
            XWPFRun imageRun = paragraph.createRun();
            try (InputStream input = new ByteArrayInputStream(image.bytes()))
            {
                imageRun.addPicture(input, image.pictureType(), image.name(),
                        Units.toEMU(Math.max(1, (int) Math.round(image.width() * scale))),
                        Units.toEMU(Math.max(1, (int) Math.round(image.height() * scale))));
            }
            catch (Exception e)
            {
                throw new ServiceException("电子签名写入 Word 失败: " + image.name());
            }
        }
        XWPFRun dateRun = paragraph.createRun();
        if (style != null) dateRun.getCTR().setRPr((CTRPr) style.copy());
        dateRun.addTab();
        dateRun.setText("日期：" + value.text());
    }

    private void addSignatureDateTab(XWPFParagraph paragraph, XWPFTableCell cell)
    {
        CTPPr properties = paragraph.getCTP().isSetPPr()
                ? paragraph.getCTP().getPPr() : paragraph.getCTP().addNewPPr();
        CTTabStop tab = (properties.isSetTabs() ? properties.getTabs() : properties.addNewTabs()).addNewTab();
        tab.setVal(STTabJc.RIGHT);
        tab.setPos(BigInteger.valueOf(Math.max(1440, cellWidthTwips(cell) - 180)));
    }

    private int cellWidthTwips(XWPFTableCell cell)
    {
        if (cell != null && cell.getCTTc().isSetTcPr() && cell.getCTTc().getTcPr().isSetTcW()
                && cell.getCTTc().getTcPr().getTcW().getW() != null)
        {
            return cell.getCTTc().getTcPr().getTcW().getW().intValue();
        }
        return 9000;
    }

    /** 使用模板原正文的两字制表位，只缩进手工换行后的首行，不改变自动折行位置。 */
    private void addLongTextIndentTab(XWPFParagraph paragraph)
    {
        CTPPr properties = paragraph.getCTP().isSetPPr()
                ? paragraph.getCTP().getPPr() : paragraph.getCTP().addNewPPr();
        CTTabStop tab = (properties.isSetTabs() ? properties.getTabs() : properties.addNewTabs()).addNewTab();
        tab.setVal(STTabJc.LEFT);
        tab.setPos(BigInteger.valueOf(LONG_TEXT_INDENT_TWIPS));
    }

    private void validateDocxSecurity(Path path)
    {
        try
        {
            long size = Files.size(path);
            if (size <= 0 || size > FileUploadUtils.DEFAULT_MAX_SIZE)
            {
                throw new ServiceException(size <= 0 ? "模板文件不能为空" : "模板文件大小不能超过 10MB");
            }
            boolean contentTypes = false;
            boolean documentXml = false;
            long totalSize = 0;
            int entryCount = 0;
            try (ZipInputStream zip = new ZipInputStream(Files.newInputStream(path)))
            {
                ZipEntry entry;
                byte[] buffer = new byte[8192];
                while ((entry = zip.getNextEntry()) != null)
                {
                    if (++entryCount > MAX_ZIP_ENTRIES)
                    {
                        throw new ServiceException("DOCX 包含过多文件");
                    }
                    String name = entry.getName().replace('\\', '/');
                    Path entryPath = Path.of(name).normalize();
                    if (entryPath.isAbsolute() || name.startsWith("/") || name.contains("../"))
                    {
                        throw new ServiceException("DOCX 包含非法路径");
                    }
                    String lowerName = name.toLowerCase(Locale.ROOT);
                    if (lowerName.equals("[content_types].xml")) contentTypes = true;
                    if (lowerName.equals("word/document.xml")) documentXml = true;
                    if (lowerName.startsWith("word/vbaproject") || lowerName.startsWith("word/embeddings/")
                            || lowerName.startsWith("word/activex/"))
                    {
                        throw new ServiceException("DOCX 包含宏、嵌入对象或 ActiveX 内容");
                    }
                    ByteArrayOutputStream xml = lowerName.endsWith(".rels") || lowerName.equals("[content_types].xml")
                            ? new ByteArrayOutputStream() : null;
                    int read;
                    while ((read = zip.read(buffer)) >= 0)
                    {
                        totalSize += read;
                        if (totalSize > MAX_UNCOMPRESSED_SIZE)
                        {
                            throw new ServiceException("DOCX 解压后内容过大");
                        }
                        if (xml != null)
                        {
                            xml.write(buffer, 0, read);
                        }
                    }
                    if (xml != null)
                    {
                        String xmlText = xml.toString(StandardCharsets.UTF_8).toLowerCase(Locale.ROOT);
                        if (lowerName.endsWith(".rels") && xmlText.matches("(?s).*targetmode\\s*=\\s*[\\\"']external[\\\"'].*"))
                        {
                            throw new ServiceException("DOCX 包含外部链接内容");
                        }
                        if (lowerName.equals("[content_types].xml")
                                && (xmlText.contains("macroenabled") || xmlText.contains("vbaproject")))
                        {
                            throw new ServiceException("DOCX 包含宏内容");
                        }
                    }
                    zip.closeEntry();
                }
            }
            if (!contentTypes || !documentXml)
            {
                throw new ServiceException("文件不是有效的 DOCX 文档");
            }
            try (XWPFDocument ignored = new XWPFDocument(Files.newInputStream(path)))
            {
            }
        }
        catch (ServiceException e)
        {
            throw e;
        }
        catch (Exception e)
        {
            throw new ServiceException("DOCX 已损坏、加密或无法读取");
        }
    }

    private DocumentTemplateBusinessAdapter requireAuthorizedAdapter(String businessCode)
    {
        DocumentTemplateBusinessAdapter adapter = adapters.get(normalizeBusinessCode(businessCode));
        if (adapter == null)
        {
            throw new ServiceException("不支持的模板导出业务");
        }
        if (!SecurityUtils.hasPermi(adapter.permission()))
        {
            throw new ServiceException("无权使用当前业务的模板导出功能");
        }
        return adapter;
    }

    private Path businessDirectory(DocumentTemplateBusinessAdapter adapter, boolean create)
    {
        try
        {
            return SafeFilePaths.directory(SafeFilePaths.profileRoot(),
                    "export-templates/" + adapter.directoryName(), create);
        }
        catch (IOException e)
        {
            throw new ServiceException("模板目录无法创建");
        }
    }

    private Path resolveExistingTemplate(DocumentTemplateBusinessAdapter adapter, String templateName)
    {
        String safeName = safeDocxName(templateName);
        Path directory = businessDirectory(adapter, true);
        try (Stream<Path> files = Files.list(directory))
        {
            Path matched = files
                    .filter(path -> Files.isRegularFile(path, LinkOption.NOFOLLOW_LINKS))
                    .filter(path -> path.getFileName().toString().equalsIgnoreCase(safeName))
                    .findFirst().orElseThrow(() -> new ServiceException("模板不存在或已删除"));
            requireDirectChild(directory, matched);
            return matched;
        }
        catch (ServiceException e)
        {
            throw e;
        }
        catch (IOException e)
        {
            throw new ServiceException("模板目录读取失败");
        }
    }

    private void rejectDuplicateName(Path directory, String name)
    {
        try (Stream<Path> files = Files.list(directory))
        {
            if (files.anyMatch(path -> path.getFileName().toString().equalsIgnoreCase(name)))
            {
                throw new ServiceException("同名模板已存在，请先删除后再上传");
            }
        }
        catch (ServiceException e)
        {
            throw e;
        }
        catch (IOException e)
        {
            throw new ServiceException("模板目录读取失败");
        }
    }

    private void requireDirectChild(Path directory, Path path) throws IOException
    {
        Path normalized = path.toAbsolutePath().normalize();
        if (!normalized.getParent().equals(directory.toAbsolutePath().normalize()))
        {
            throw new ServiceException("模板路径非法");
        }
        Path root = SafeFilePaths.profileRoot();
        SafeFilePaths.deletableFile(root, root.relativize(normalized).toString());
    }

    private String safeDocxName(String name)
    {
        String value = StringUtils.defaultString(name).trim();
        if (value.isEmpty() || value.contains("/") || value.contains("\\")
                || !value.toLowerCase(Locale.ROOT).endsWith(".docx")
                || value.equals(".") || value.equals("..")
                || value.matches(".*[<>:\"|?*\\p{Cntrl}].*"))
        {
            throw new ServiceException("仅支持文件名安全的 DOCX 模板");
        }
        return value;
    }

    private void validateAdapter(DocumentTemplateBusinessAdapter adapter)
    {
        if (!adapter.directoryName().matches("[a-z0-9][a-z0-9-]{0,63}")
                || StringUtils.isBlank(adapter.permission()) || adapter.fields() == null
                || adapter.indexedFields() == null || adapter.imageGalleries() == null)
        {
            throw new IllegalStateException("文档模板业务适配器配置非法: " + adapter.businessCode());
        }
        Map<String, List<FieldDefinition>> labels = new HashMap<>();
        for (FieldDefinition field : adapter.fields())
        {
            if (StringUtils.isBlank(field.key()) || StringUtils.isBlank(field.label())
                    || field.type() == null || field.occurrence() < 0)
            {
                throw new IllegalStateException("文档模板字段配置非法: " + field.label());
            }
            List<String> names = new ArrayList<>();
            names.add(field.label());
            names.addAll(field.aliases());
            for (String name : names)
            {
                labels.computeIfAbsent(normalizeLabel(name), ignored -> new ArrayList<>()).add(field);
            }
        }
        for (Map.Entry<String, List<FieldDefinition>> entry : labels.entrySet())
        {
            List<FieldDefinition> definitions = entry.getValue().stream().distinct().toList();
            Set<Integer> occurrences = new HashSet<>();
            boolean allOccurrences = definitions.stream().anyMatch(field -> field.occurrence() == 0);
            boolean invalid = definitions.size() > 1 && allOccurrences;
            for (FieldDefinition definition : definitions)
            {
                invalid |= !occurrences.add(definition.occurrence());
            }
            if (invalid)
            {
                throw new IllegalStateException("文档模板标签规则重复或存在歧义: " + entry.getKey());
            }
        }
        Set<String> indexedPrefixes = new HashSet<>();
        for (IndexedFieldDefinition field : adapter.indexedFields())
        {
            String prefix = normalizeLabel(field.labelPrefix());
            if (StringUtils.isBlank(field.keyPrefix()) || StringUtils.isBlank(prefix)
                    || field.startIndex() < 0 || field.type() == null
                    || !indexedPrefixes.add(prefix))
            {
                throw new IllegalStateException("文档模板编号字段配置非法: " + field.labelPrefix());
            }
        }
        Set<String> galleryPrefixes = new HashSet<>();
        for (ImageGalleryDefinition gallery : adapter.imageGalleries())
        {
            String prefix = normalizeLabel(gallery.labelPrefix());
            if (StringUtils.isBlank(gallery.key()) || StringUtils.isBlank(prefix)
                    || gallery.startIndex() < 0 || gallery.columns() < 1
                    || !galleryPrefixes.add(prefix))
            {
                throw new IllegalStateException("文档模板图片区配置非法: " + gallery.labelPrefix());
            }
        }
    }

    private static String normalizeBusinessCode(String value)
    {
        return StringUtils.defaultString(value).trim().toUpperCase(Locale.ROOT);
    }

    private static String normalizeLabel(String value)
    {
        String normalized = StringUtils.defaultString(value).strip().replace('：', ':');
        while (normalized.endsWith(":"))
        {
            normalized = normalized.substring(0, normalized.length() - 1).stripTrailing();
        }
        return normalized;
    }

    private static String stripDocxSuffix(String value)
    {
        return StringUtils.defaultString(value).replaceFirst("(?i)\\.docx$", "");
    }

    private static String safeExportPart(String value)
    {
        String result = StringUtils.defaultString(value).replaceAll("[\\\\/:*?\"<>|\\r\\n]", "-").trim();
        return result.isEmpty() ? "未命名" : result;
    }

    private static long safeSize(Path path)
    {
        try
        {
            return Files.size(path);
        }
        catch (IOException e)
        {
            return 0L;
        }
    }

    private static long safeLastModified(Path path)
    {
        try
        {
            return Files.getLastModifiedTime(path).toMillis();
        }
        catch (IOException e)
        {
            return 0L;
        }
    }

    /** 模板兼容性问题。 */
    public record Issue(String type, String label, String location, String suggestion)
    {
    }

    /** 模板列表项。 */
    public record TemplateSummary(String name, long size, long lastModified, boolean compatible, List<Issue> issues)
    {
    }

    /** 正式导出请求。 */
    public record ExportRequest(String businessCode, String recordId, String templateName)
    {
    }

    /** 正式导出的内存文件及非阻断警告。 */
    public record ExportResult(byte[] bytes, String fileName, List<String> warnings)
    {
    }

    /** 携带结构化问题的模板校验异常。 */
    public static class TemplateValidationException extends RuntimeException
    {
        private static final long serialVersionUID = 1L;
        private final List<Issue> issues;

        /** 构造带全部结构化问题的校验异常。 */
        public TemplateValidationException(String message, List<Issue> issues)
        {
            super(message);
            this.issues = List.copyOf(issues);
        }

        /** 返回供 Blob JSON 响应展示的全部问题。 */
        public List<Issue> getIssues()
        {
            return issues;
        }
    }

    /** 已解析的编号字段及其模板编号。 */
    private record IndexedMatch(IndexedFieldDefinition definition, int index)
    {
    }

    private record InlineLabelMatch(String label, int start, int end)
    {
    }

    private record GalleryAnchor(XWPFTableRow imageRow, XWPFTableRow captionRow)
    {
    }

    private record GalleryRows(XWPFTableRow imageRow, XWPFTableRow captionRow)
    {
    }

    private static final class TemplateContext
    {
        private final Map<String, List<FieldDefinition>> definitions = new HashMap<>();
        private final Map<String, Integer> occurrenceCounters = new HashMap<>();
        private final Pattern labelPattern;
        private final List<IndexedFieldDefinition> indexedDefinitions;
        private final List<ImageGalleryDefinition> imageGalleryDefinitions;
        private final BusinessDocument data;
        private final boolean fill;
        private final List<Issue> issues = new ArrayList<>();
        private final Set<String> issueKeys = new LinkedHashSet<>();
        private int matched;

        private TemplateContext(DocumentTemplateBusinessAdapter adapter, BusinessDocument data, boolean fill)
        {
            this.data = data;
            this.fill = fill;
            this.indexedDefinitions = List.copyOf(adapter.indexedFields());
            this.imageGalleryDefinitions = List.copyOf(adapter.imageGalleries());
            Set<String> labelNames = new LinkedHashSet<>();
            for (FieldDefinition field : adapter.fields())
            {
                register(field.label(), field);
                labelNames.add(field.label());
                for (String alias : field.aliases())
                {
                    register(alias, field);
                    labelNames.add(alias);
                }
            }
            String alternatives = labelNames.stream()
                    .sorted(Comparator.comparingInt(String::length).reversed())
                    .map(Pattern::quote)
                    .reduce((left, right) -> left + "|" + right)
                    .orElse("(?!)");
            this.labelPattern = Pattern.compile("(" + alternatives + ")\\s*[：:]");
        }

        private void register(String label, FieldDefinition field)
        {
            List<FieldDefinition> registered = definitions.computeIfAbsent(normalizeLabel(label),
                    ignored -> new ArrayList<>());
            if (!registered.contains(field))
            {
                registered.add(field);
            }
        }

        private FieldDefinition definition(String label)
        {
            List<FieldDefinition> exact = definitions.get(normalizeLabel(label));
            if (exact != null && !exact.isEmpty())
            {
                return exact.get(0);
            }
            IndexedMatch match = indexedMatch(label);
            if (match == null)
            {
                return null;
            }
            IndexedFieldDefinition indexed = match.definition();
            return new FieldDefinition(indexed.keyPrefix() + match.index(), indexed.labelPrefix() + match.index(),
                    List.of(), indexed.type());
        }

        private FieldDefinition nextDefinition(String label)
        {
            List<FieldDefinition> candidates = definitions.get(normalizeLabel(label));
            if (candidates == null || candidates.isEmpty())
            {
                return definition(label);
            }
            FieldDefinition all = candidates.stream()
                    .filter(candidate -> candidate.occurrence() == 0)
                    .findFirst().orElse(null);
            if (all != null)
            {
                return all;
            }
            String counterKey = normalizeLabel(candidates.get(0).label());
            int occurrence = occurrenceCounters.merge(counterKey, 1, Integer::sum);
            return candidates.stream()
                    .filter(candidate -> candidate.occurrence() == occurrence)
                    .findFirst().orElse(null);
        }

        private List<InlineLabelMatch> labelMatches(String text)
        {
            List<InlineLabelMatch> matches = new ArrayList<>();
            Matcher matcher = labelPattern.matcher(StringUtils.defaultString(text));
            while (matcher.find())
            {
                matches.add(new InlineLabelMatch(matcher.group(1), matcher.start(), matcher.end()));
            }
            return matches;
        }

        private List<IndexedFieldDefinition> indexedDefinitions()
        {
            return indexedDefinitions;
        }

        private List<ImageGalleryDefinition> imageGalleryDefinitions()
        {
            return imageGalleryDefinitions;
        }

        private IndexedMatch indexedMatch(String label)
        {
            String normalized = normalizeLabel(label);
            for (IndexedFieldDefinition definition : indexedDefinitions)
            {
                String prefix = normalizeLabel(definition.labelPrefix());
                if (!normalized.startsWith(prefix))
                {
                    continue;
                }
                String suffix = normalized.substring(prefix.length());
                if (!suffix.matches("\\d+"))
                {
                    continue;
                }
                try
                {
                    int index = Integer.parseInt(suffix);
                    if (index >= definition.startIndex())
                    {
                        return new IndexedMatch(definition, index);
                    }
                }
                catch (NumberFormatException ignored)
                {
                    // 超大编号不属于可识别标签，按普通未知标签返回预检提示。
                }
            }
            return null;
        }

        private int lastRequiredIndex(IndexedFieldDefinition definition)
        {
            if (data == null)
            {
                return definition.startIndex() - 1;
            }
            int index = definition.startIndex();
            while (data.values().containsKey(definition.keyPrefix() + index))
            {
                index++;
            }
            return index - 1;
        }

        private FieldValue value(String key)
        {
            return data == null ? FieldValue.text("") : data.values().getOrDefault(key, FieldValue.text(""));
        }

        private void issue(String type, String label, String location, String suggestion)
        {
            String key = type + "|" + label + "|" + location;
            if (issueKeys.add(key))
            {
                issues.add(new Issue(type, label, location, suggestion));
            }
        }
    }
}
