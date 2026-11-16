package com.liangyu.system.utils;

import com.alibaba.fastjson2.JSONArray;
import com.alibaba.fastjson2.JSONObject;
import com.liangyu.common.exception.ServiceException;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Locale;
import java.util.zip.ZipInputStream;
import javax.imageio.ImageIO;
import com.liangyu.common.utils.file.SafeDocumentXml;
import com.liangyu.common.utils.file.SafeFilePaths;
import com.liangyu.common.utils.file.FileUploadUtils;
import org.apache.poi.util.Units;
import org.apache.poi.xwpf.usermodel.Document;
import org.apache.poi.xwpf.usermodel.XWPFDocument;
import org.apache.poi.xwpf.usermodel.XWPFParagraph;
import org.apache.poi.xwpf.usermodel.XWPFRun;
import org.apache.poi.xwpf.usermodel.XWPFTable;
import org.apache.poi.xwpf.usermodel.XWPFTableCell;
import org.apache.poi.xwpf.usermodel.XWPFTableRow;
import org.openxmlformats.schemas.wordprocessingml.x2006.main.CTRPr;
import org.openxmlformats.schemas.wordprocessingml.x2006.main.CTRow;
import org.openxmlformats.schemas.wordprocessingml.x2006.main.CTSectPr;
import org.openxmlformats.schemas.wordprocessingml.x2006.main.STHeightRule;
import org.w3c.dom.Node;

/** 在导入原件的副本中只保留封面，按语义槽位回填，不依赖模板固定行号。 */
public final class NuclearQualityPlanCoverWord
{
    private NuclearQualityPlanCoverWord() { }

    public record Signer(String name, String department, String date, byte[] image) { }
    public record Revision(String revision, String state, String modification,
            Map<String, List<Signer>> signatures) { }

    public static byte[] generate(byte[] source, boolean cnnc, JSONObject data, List<Revision> versions,
            List<Signer> countersigners)
    {
        try
        {
            // 裁剪 XML 后重新读取，防止 POI 的正文/表格缓存继续引用被移除的后续页面。
            byte[] cover = trimCover(source, cnnc);
            try (XWPFDocument document = new XWPFDocument(new ByteArrayInputStream(cover)))
            {
                XWPFTable table = coverTable(document, cnnc);
                if (cnnc) fillCnnc(document, table, data, versions, countersigners);
                else fillCgn(table, data, versions);
                ByteArrayOutputStream output = new ByteArrayOutputStream();
                document.write(output);
                return output.toByteArray();
            }
        }
        catch (ServiceException error) { throw error; }
        catch (Exception error)
        {
            ServiceException wrapped = invalid("封面 Word 生成失败，请检查导入模板的封面结构");
            wrapped.initCause(error);
            throw wrapped;
        }
    }

    /** 预检也验证封面边界，缺少必要锚点时明确拒绝，不导出错误正文。 */
    public static void validate(byte[] source, boolean cnnc)
    {
        try { trimCover(source, cnnc); }
        catch (ServiceException error) { throw error; }
        catch (Exception error) { throw new ServiceException("无法识别导入文件的封面结构，请使用相同结构的质量计划模板"); }
    }

    private static byte[] trimCover(byte[] source, boolean cnnc) throws Exception
    {
        validateSource(source);
        try (XWPFDocument document = new XWPFDocument(new ByteArrayInputStream(source)))
        {
            XWPFTable table = coverTable(document, cnnc);
            int end = document.getBodyElements().indexOf(table);
            CTSectPr section = null;
            if (cnnc)
            {
                boolean found = false;
                for (int i = end + 1; i < document.getBodyElements().size(); i++)
                {
                    var element = document.getBodyElements().get(i);
                    if (element instanceof XWPFParagraph paragraph && paragraph.getText().strip().startsWith("内部编号"))
                    {
                        end = i;
                        if (paragraph.getCTP().isSetPPr() && paragraph.getCTP().getPPr().isSetSectPr())
                        {
                            section = (CTSectPr) paragraph.getCTP().getPPr().getSectPr().copy();
                            paragraph.getCTP().getPPr().unsetSectPr();
                        }
                        found = true;
                        break;
                    }
                    if (element instanceof XWPFTable) break;
                }
                if (!found) throw invalid("未找到中核封面底部内部编号，不能确定封面边界");
            }
            else
            {
                int modification = rowIndex(table, "文件修改记录");
                if (modification < 0 && !(table.getText().contains("DOC.NO") && signatureHeader(table, false) >= 0))
                    throw invalid("未找到广核封面与文件修改记录的分界");
                if (modification >= 0) while (table.getNumberOfRows() > modification) table.removeRow(modification);
                // 原广核封面及文件修改记录属于首节；保留这一节纸张设置及页眉页脚。
                for (var paragraph : document.getParagraphs())
                    if (paragraph.getCTP().isSetPPr() && paragraph.getCTP().getPPr().isSetSectPr())
                    { section = (CTSectPr) paragraph.getCTP().getPPr().getSectPr().copy(); break; }
            }
            Node body = document.getDocument().getBody().getDomNode();
            List<Node> elements = new ArrayList<>();
            for (Node child = body.getFirstChild(); child != null; child = child.getNextSibling())
                if (child.getNodeType() == Node.ELEMENT_NODE && !"sectPr".equals(child.getLocalName())) elements.add(child);
            for (int i = elements.size() - 1; i > end; i--) body.removeChild(elements.get(i));
            if (section != null) document.getDocument().getBody().setSectPr(section);
            ByteArrayOutputStream output = new ByteArrayOutputStream();
            document.write(output);
            return output.toByteArray();
        }
    }

    /** 原件会继续作为 Word 交付，拒绝宏、活动控件、外部关系和解压超限包。 */
    public static void validateSource(byte[] source) throws Exception
    {
        if (source == null || source.length == 0 || source.length > FileUploadUtils.DEFAULT_MAX_SIZE)
            throw invalid("Word 文件不能为空且不能超过 10MB");
        int count = 0;
        long total = 0;
        try (var zip = new ZipInputStream(new ByteArrayInputStream(source)))
        {
            java.util.zip.ZipEntry entry;
            byte[] buffer = new byte[8192];
            while ((entry = zip.getNextEntry()) != null)
            {
                if (++count > 2000) throw invalid("Word 文件内部条目过多");
                String name = SafeFilePaths.zipEntryName(entry.getName()).toLowerCase(Locale.ROOT);
                if (name.contains("../") || name.startsWith("/") || name.endsWith("vbaproject.bin") || name.contains("/activex/"))
                    throw invalid("Word 文件包含不允许的宏、活动控件或内部路径");
                ByteArrayOutputStream relationship = name.endsWith(".rels") ? new ByteArrayOutputStream() : null;
                int size;
                while ((size = zip.read(buffer)) != -1)
                {
                    total += size;
                    if (total > 50L * 1024 * 1024) throw invalid("Word 文件解压后超过 50MB，不能处理");
                    if (relationship != null) relationship.write(buffer, 0, size);
                }
                if (relationship == null) continue;
                var relationships = SafeDocumentXml.parse(relationship.toByteArray())
                        .getElementsByTagNameNS("*", "Relationship");
                for (int i = 0; i < relationships.getLength(); i++)
                    if ("External".equalsIgnoreCase(((org.w3c.dom.Element) relationships.item(i)).getAttribute("TargetMode")))
                        throw invalid("Word 文件包含外部链接，请移除后重新导入");
            }
        }
    }

    private static XWPFTable coverTable(XWPFDocument document, boolean cnnc)
    {
        return document.getTables().stream().filter(table -> cnnc
                ? table.getText().contains("供应商") && table.getText().contains("质量计划编号")
                : (table.getText().contains("质量计划内部文件编号") || table.getText().contains("DOC.NO")) && table.getText().contains("Drafted by"))
                .findFirst().orElseThrow(() -> invalid("未找到对应的质量计划封面表格"));
    }

    private static void fillCnnc(XWPFDocument document, XWPFTable table, JSONObject data,
            List<Revision> versions, List<Signer> countersigners) throws Exception
    {
        Map<String, String> fields = Map.ofEntries(
                Map.entry("qualityPlanNo", "质量计划编号"), Map.entry("serialNo", "流水号"),
                Map.entry("drawingNo", "图号"), Map.entry("qaGrade", "质保等级"),
                Map.entry("equipmentName", "设备名称"), Map.entry("partName", "零件名称"),
                Map.entry("supplier", "供应商"), Map.entry("preparationUnit", "编制单位"),
                Map.entry("manufactureOrders", "制造单号"), Map.entry("applicableUnits", "适用机组"));
        fields.forEach((key, label) -> fillLabel(table, label, value(data.get(key))));
        int supplier = rowIndex(table, "供应商");
        if (supplier < 0 || supplier + 1 >= table.getNumberOfRows()) throw invalid("中核封面缺少标题位置");
        setCell(table.getRow(supplier + 1).getCell(0), value(data.get("planTitle")));
        for (var header : document.getHeaderList()) for (var paragraph : header.getParagraphs())
        {
            String text = paragraph.getText();
            int index = text.indexOf("文件编号");
            if (index >= 0) setParagraph(paragraph, text.substring(0, index) + "文件编号：" + value(data.get("fileNo")));
        }
        for (var paragraph : document.getParagraphs()) if (paragraph.getText().strip().startsWith("内部编号"))
            setParagraph(paragraph, "内部编号" + value(data.get("tableInternalNo")));
        int header = signatureHeader(table, true);
        int start = header;
        while (start > 0 && table.getRow(start - 1).getTableCells().size() == 8) start--;
        if (start == header) throw invalid("中核封面缺少版本签批行");
        CTRow prototype = (CTRow) table.getRow(start).getCtRow().copy();
        for (int i = header - 1; i >= start; i--) table.removeRow(i);
        for (int i = 0; i < versions.size(); i++)
        {
            Revision revision = versions.get(i);
            XWPFTableRow row = copyRow(table, prototype);
            setCell(row.getCell(0), revision.revision());
            setCell(row.getCell(1), revision.state());
            String[] nodes = { NuclearQualityPlanWorkflowSignatures.PREPARATION,
                    NuclearQualityPlanWorkflowSignatures.REVIEW, NuclearQualityPlanWorkflowSignatures.APPROVAL };
            for (int j = 0; j < nodes.length; j++)
            {
                List<Signer> signers = revision.signatures().getOrDefault(nodes[j], List.of());
                setSignatures(row.getCell(2 + j * 2), signers);
                setDateCell(row.getCell(3 + j * 2), String.join("\n", signers.stream().map(Signer::date).toList()));
            }
            table.addRow(row, start + i);
        }
        int counterHeader = rowIndex(table, "Department");
        int notes = rowIndex(table, "*流水号");
        if (notes < 0) notes = rowIndex(table, "＊流水号");
        if (counterHeader < 0 || notes <= counterHeader + 1) throw invalid("中核封面缺少会签区或流水号说明");
        prototype = (CTRow) table.getRow(counterHeader + 1).getCtRow().copy();
        for (int i = notes - 1; i > counterHeader; i--) table.removeRow(i);
        int department = rowIndex(table, "会签单位");
        if (department >= 0) setCell(table.getRow(department).getCell(0), "会签单位："
                + String.join("、", countersigners.stream().map(Signer::department).filter(s -> !s.isBlank()).distinct().toList()));
        for (int i = 0; i < Math.max(1, (countersigners.size() + 1) / 2); i++)
        {
            XWPFTableRow row = copyRow(table, prototype);
            for (int j = 0; j < 2; j++)
            {
                int index = i * 2 + j;
                Signer signer = index < countersigners.size() ? countersigners.get(index) : null;
                setCell(row.getCell(j * 3), signer == null ? "" : signer.department());
                setSignatures(row.getCell(j * 3 + 1), signer == null ? List.of() : List.of(signer));
                setDateCell(row.getCell(j * 3 + 2), signer == null ? "" : signer.date());
            }
            table.addRow(row, counterHeader + 1 + i);
        }
    }

    private static void fillCgn(XWPFTable table, JSONObject data, List<Revision> versions) throws Exception
    {
        int internal = rowIndex(table, "质量计划内部文件编号");
        boolean supplierCover = internal < 0 && table.getText().contains("DOC.NO");
        if (supplierCover)
        {
            int titleAnchor = rowIndex(table, "参考文件编码");
            if (titleAnchor > 0 && !value(data.get("planTitle")).isBlank()) setCell(table.getRow(titleAnchor - 1).getCell(0), value(data.get("planTitle")));
            int supplierHeader = signatureHeader(table, false);
            if (supplierHeader >= 0 && supplierHeader + 1 < table.getRows().size() && !value(data.get("projectName")).isBlank())
                setCell(table.getRow(supplierHeader + 1).getCell(0), value(data.get("projectName")));
            for (XWPFTableRow row : table.getRows())
                for (XWPFTableCell cell : row.getTableCells())
                {
                    String text = cell.getText();
                    if (text.contains("内部编码")) setCell(cell, "内部编码：" + value(data.get("qualityPlanNo")) + "  Rev." + value(data.get("coverRev")));
                    else if (text.contains("DOC.NO") && !value(data.get("engineeringFileCode")).isBlank()) setCell(cell, "DOC.NO " + value(data.get("engineeringFileCode")));
                    else if (text.contains("TITLE") && !value(data.get("planTitle")).isBlank()) setCell(cell, "题目 TITLE：" + value(data.get("planTitle")));
                }
        }
        else
        {
            if (internal <= 0) throw invalid("广核封面缺少标题或内部文件编号");
            setCell(table.getRow(internal - 1).getCell(0), value(data.get("planTitle")));
            fillLabel(table, "质量计划内部文件编号", value(data.get("internalFileNo")));
        }
        int header = signatureHeader(table, false);
        if (header <= 0) throw invalid("广核封面缺少版本签批行");
        CTRow prototype = (CTRow) table.getRow(header - 1).getCtRow().copy();
        // 表头上方原来的占位空行及旧记录全部由实际升版记录替换。
        for (int i = header - 1; i >= 0; i--) table.removeRow(i);
        for (int i = 0; i < versions.size(); i++)
        {
            Revision revision = versions.get(i);
            XWPFTableRow row = copyRow(table, prototype);
            setCell(row.getCell(0), revision.revision());
            List<Signer> approval = revision.signatures().getOrDefault(NuclearQualityPlanWorkflowSignatures.APPROVAL, List.of());
            setCell(row.getCell(1), approval.stream().map(Signer::date).max(String::compareTo).orElse(""));
            String[] nodes = { NuclearQualityPlanWorkflowSignatures.PREPARATION, NuclearQualityPlanWorkflowSignatures.REVIEW,
                    NuclearQualityPlanWorkflowSignatures.COUNTERSIGN, NuclearQualityPlanWorkflowSignatures.APPROVAL };
            boolean separateState = row.getTableCells().size() >= 8;
            if (separateState) setCell(row.getCell(2), revision.state());
            for (int j = 0; j < nodes.length; j++) setSignatures(row.getCell(j + (separateState ? 3 : 2)), revision.signatures().getOrDefault(nodes[j], List.of()));
            setCell(row.getCell(separateState ? 7 : 6), revision.modification());
            table.addRow(row, i);
        }
    }

    private static XWPFTableRow copyRow(XWPFTable table, CTRow prototype)
    {
        // 先完成独立行的全部修改，再由调用方 addRow；addRow 会复制 XML，不能在添加后改原对象。
        XWPFTableRow row = new XWPFTableRow((CTRow) prototype.copy(), table);
        if (row.getCtRow().isSetTrPr()) for (var height : row.getCtRow().getTrPr().getTrHeightList()) height.setHRule(STHeightRule.AT_LEAST);
        return row;
    }

    private static void fillLabel(XWPFTable table, String label, String value)
    {
        for (XWPFTableRow row : table.getRows()) for (int i = 0; i < row.getTableCells().size(); i++)
        {
            XWPFTableCell cell = row.getCell(i);
            String text = cell.getText().replaceAll("\\s", "");
            if (!text.startsWith(label)) continue;
            String tail = text.substring(label.length());
            if ((tail.isEmpty() || tail.matches("[*＊]?[:：]?")) && i + 1 < row.getTableCells().size()) setCell(row.getCell(i + 1), value);
            else setCell(cell, label + "：" + value);
            return;
        }
        throw invalid("封面缺少字段位置：" + label);
    }

    private static int signatureHeader(XWPFTable table, boolean cnnc)
    {
        for (int i = 0; i < table.getNumberOfRows(); i++)
        {
            String text = rowText(table.getRow(i));
            if (text.contains(cnnc ? "Drafted" : "Draftedby") && text.contains("Approved") && text.contains("Rev")) return i;
        }
        throw invalid("未找到封面签批表头");
    }

    private static int rowIndex(XWPFTable table, String text)
    {
        for (int i = 0; i < table.getNumberOfRows(); i++) if (rowText(table.getRow(i)).contains(text.replaceAll("\\s", ""))) return i;
        return -1;
    }

    private static String rowText(XWPFTableRow row)
    {
        return String.join("", row.getTableCells().stream().map(XWPFTableCell::getText).toList()).replaceAll("\\s", "");
    }

    private static void setCell(XWPFTableCell cell, String value)
    {
        if (cell == null) throw invalid("封面签批表格列数不匹配");
        while (cell.getParagraphs().size() > 1) cell.removeParagraph(cell.getParagraphs().size() - 1);
        XWPFParagraph paragraph = cell.getParagraphs().isEmpty() ? cell.addParagraph() : cell.getParagraphs().get(0);
        setParagraph(paragraph, value == null ? "" : value);
    }

    private static void setParagraph(XWPFParagraph paragraph, String value)
    {
        CTRPr style = paragraph.getRuns().isEmpty() || !paragraph.getRuns().get(0).getCTR().isSetRPr()
                ? null : (CTRPr) paragraph.getRuns().get(0).getCTR().getRPr().copy();
        while (!paragraph.getRuns().isEmpty()) paragraph.removeRun(0);
        XWPFRun run = paragraph.createRun();
        if (style != null) run.getCTR().setRPr(style);
        String[] lines = value.split("\n", -1);
        for (int i = 0; i < lines.length; i++) { if (i > 0) run.addBreak(); run.setText(lines[i]); }
    }

    /** 中核的日期窄列按原版小字号显示，避免 yyyy-MM-dd 在连字符处换行。 */
    private static void setDateCell(XWPFTableCell cell, String value)
    {
        setCell(cell, value);
        for (var paragraph : cell.getParagraphs()) for (var run : paragraph.getRuns())
        { run.setFontFamily("Arial"); run.setFontSize(8); }
    }

    private static void setSignatures(XWPFTableCell cell, List<Signer> signers) throws Exception
    {
        setCell(cell, "");
        for (int i = 0; i < signers.size(); i++)
        {
            Signer signer = signers.get(i);
            XWPFParagraph paragraph = i == 0 ? cell.getParagraphs().get(0) : cell.addParagraph();
            if (signer.image() == null)
            {
                paragraph.createRun().setText(signer.name());
                continue;
            }
            BufferedImage image = ImageIO.read(new ByteArrayInputStream(signer.image()));
            if (image == null) continue;
            double width = 68;
            if (cell.getCTTc().isSetTcPr() && cell.getCTTc().getTcPr().isSetTcW())
                width = Math.max(12, Math.min(width, cell.getCTTc().getTcPr().getTcW().getW().doubleValue() / 20 - 8));
            double ratio = Math.min(width / image.getWidth(), 25D / image.getHeight());
            paragraph.createRun().addPicture(new ByteArrayInputStream(signer.image()), Document.PICTURE_TYPE_PNG,
                    "电子签名.png", Units.toEMU(image.getWidth() * ratio), Units.toEMU(image.getHeight() * ratio));
        }
    }

    private static String value(Object value)
    {
        if (value instanceof JSONArray values) return String.join("、", values.stream().map(NuclearQualityPlanCoverWord::value).toList());
        return value == null ? "" : String.valueOf(value);
    }

    private static ServiceException invalid(String message) { return new ServiceException(message); }
}
