package com.liangyu.system.service;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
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
import org.apache.poi.xwpf.usermodel.XWPFDocument;
import org.apache.poi.xwpf.usermodel.XWPFParagraph;
import org.apache.poi.xwpf.usermodel.XWPFRun;
import org.apache.poi.xwpf.usermodel.XWPFTable;
import org.apache.poi.xwpf.usermodel.XWPFTableCell;
import org.apache.poi.xwpf.usermodel.XWPFTableRow;
import org.openxmlformats.schemas.wordprocessingml.x2006.main.CTRPr;
import org.openxmlformats.schemas.wordprocessingml.x2006.main.CTRow;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;
import com.liangyu.common.config.LiangYuConfig;
import com.liangyu.common.exception.ServiceException;
import com.liangyu.common.utils.SecurityUtils;
import com.liangyu.common.utils.StringUtils;
import com.liangyu.common.utils.file.FileUploadUtils;
import com.liangyu.system.service.DocumentTemplateBusinessAdapter.BusinessDocument;
import com.liangyu.system.service.DocumentTemplateBusinessAdapter.FieldDefinition;
import com.liangyu.system.service.DocumentTemplateBusinessAdapter.FieldType;
import com.liangyu.system.service.DocumentTemplateBusinessAdapter.FieldValue;
import com.liangyu.system.service.DocumentTemplateBusinessAdapter.ImageValue;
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
                    Files.deleteIfExists(temporary);
                }
                catch (IOException ignored)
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
        Set<XWPFTableCell> structuralCells = new HashSet<>();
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
                structuralCells.add(cell);
                XWPFTableCell target = columnIndex + 1 < cells.size() ? cells.get(columnIndex + 1) : null;
                if (definition.type() == FieldType.STATIC)
                {
                    if (target != null && context.definition(target.getText()) == null)
                    {
                        structuralCells.add(target);
                    }
                    context.matched++;
                    continue;
                }
                if (target == null || context.definition(target.getText()) != null)
                {
                    context.issue("MISSING_TARGET", definition.label(), cellLocation,
                            "请在标签右侧增加可写入的单元格");
                    continue;
                }
                structuralCells.add(target);
                context.matched++;
                if (context.fill)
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
                    for (XWPFParagraph paragraph : cell.getParagraphs())
                    {
                        scanParagraph(paragraph, cellLocation + "第" + (++paragraphIndex) + "段", context);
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

    private void scanParagraph(XWPFParagraph paragraph, String location, TemplateContext context)
    {
        String text = StringUtils.defaultString(paragraph.getText());
        Matcher matcher = EXPLICIT_LABEL.matcher(text);
        if (!matcher.matches())
        {
            return;
        }
        String label = matcher.group(1).trim();
        FieldDefinition definition = context.definition(label);
        if (definition == null)
        {
            context.issue("UNKNOWN_LABEL", label, location, "请删除该标签，或改为当前业务字段词典中的标准标签");
            return;
        }
        if (definition.type() == FieldType.STATIC)
        {
            context.matched++;
            return;
        }
        if (definition.type() == FieldType.IMAGES)
        {
            context.issue("INVALID_IMAGE_TARGET", definition.label(), location, "图片字段请放在表格标签右侧的单元格中");
            return;
        }
        context.matched++;
        if (context.fill)
        {
            int halfWidthColon = text.indexOf(':');
            int fullWidthColon = text.indexOf('：');
            int colonIndex = halfWidthColon < 0 ? fullWidthColon
                    : fullWidthColon < 0 ? halfWidthColon : Math.min(halfWidthColon, fullWidthColon);
            String prefix = text.substring(0, colonIndex + 1);
            setParagraphText(paragraph, prefix + context.value(definition.key()).text());
        }
    }

    private void writeCell(XWPFTableCell cell, FieldDefinition definition, FieldValue value)
    {
        if (definition.type() == FieldType.STATIC)
        {
            return;
        }
        clearCellParagraphs(cell);
        if (definition.type() == FieldType.TEXT)
        {
            setParagraphText(cell.getParagraphs().get(0), value.text());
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
        first.setText(lines.length == 0 ? "" : lines[0]);
        for (int index = 1; index < lines.length; index++)
        {
            first.addBreak();
            first.setText(lines[index]);
        }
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
        Path root = Path.of(LiangYuConfig.getProfile(), "export-templates").toAbsolutePath().normalize();
        Path directory = root.resolve(adapter.directoryName()).normalize();
        if (!directory.startsWith(root) || directory.equals(root))
        {
            throw new ServiceException("模板业务目录配置非法");
        }
        try
        {
            if (create) Files.createDirectories(directory);
            return directory;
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

    private void requireDirectChild(Path directory, Path path)
    {
        Path normalized = path.toAbsolutePath().normalize();
        if (!normalized.getParent().equals(directory.toAbsolutePath().normalize()))
        {
            throw new ServiceException("模板路径非法");
        }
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
                || adapter.indexedFields() == null)
        {
            throw new IllegalStateException("文档模板业务适配器配置非法: " + adapter.businessCode());
        }
        Set<String> labels = new HashSet<>();
        for (FieldDefinition field : adapter.fields())
        {
            List<String> names = new ArrayList<>();
            names.add(field.label());
            names.addAll(field.aliases());
            for (String name : names)
            {
                if (!labels.add(normalizeLabel(name)))
                {
                    throw new IllegalStateException("文档模板标签重复: " + name);
                }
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

    private static final class TemplateContext
    {
        private final Map<String, FieldDefinition> definitions = new HashMap<>();
        private final List<IndexedFieldDefinition> indexedDefinitions;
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
            for (FieldDefinition field : adapter.fields())
            {
                definitions.put(normalizeLabel(field.label()), field);
                for (String alias : field.aliases())
                {
                    definitions.put(normalizeLabel(alias), field);
                }
            }
        }

        private FieldDefinition definition(String label)
        {
            FieldDefinition exact = definitions.get(normalizeLabel(label));
            if (exact != null)
            {
                return exact;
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

        private List<IndexedFieldDefinition> indexedDefinitions()
        {
            return indexedDefinitions;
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
