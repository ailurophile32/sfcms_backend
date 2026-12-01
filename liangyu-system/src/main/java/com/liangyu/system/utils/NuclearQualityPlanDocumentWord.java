package com.liangyu.system.utils;

import com.alibaba.fastjson2.JSONArray;
import com.alibaba.fastjson2.JSONObject;
import com.liangyu.common.exception.ServiceException;
import com.liangyu.system.utils.NuclearQualityPlanCoverWord.Revision;
import com.liangyu.system.utils.NuclearQualityPlanCoverWord.Signer;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.util.ArrayList;
import java.util.List;
import org.apache.poi.xwpf.usermodel.*;
import org.apache.poi.util.Units;

/** 完整质量计划：复用原件或完整空模板，不裁剪正文。 */
public final class NuclearQualityPlanDocumentWord
{
    private NuclearQualityPlanDocumentWord() { }
    private static final String[] CNNC_COLUMNS = {"no", "procedure", "docNo", "docRev", "pointA", "pointB", "pointC", "operator", "implA", "implB", "implC", "recordNo", "remark"};
    private static final String[] CGN_COLUMNS = {"no", "desc", "appDocNo", "appRev", "operator", "notificationPoint1", "notificationPoint2", "witnessI", "witnessII", "recordNo", "annotation"};

    /** 汇总编制必填及模板容量问题；实际执行签字、记录和备注允许空白。 */
    public static List<String> missing(JSONObject form, boolean cnnc, boolean manual)
    {
        List<String> missing = new ArrayList<>();
        JSONObject data = form.getJSONObject("data");
        if (data == null) data = new JSONObject();
        String[][] required = cnnc ? new String[][] {
            {"fileNo", "文件编号"}, {"qualityPlanNo", "质量计划编号"}, {"manufactureOrders", "制造单号"},
            {"drawingNo", "封面图号"}, {"applicableUnits", "适用机组"}, {"qaGrade", "封面质保等级"},
            {"equipmentName", "设备名称"}, {"partName", "零件名称"}, {"planTitle", "计划名称"},
            {"tableInternalNo", "内部编号"}, {"state", "状态"}
        } : new String[][] {
            {"projectName", "项目名称"}, {"engineeringFileCode", "DOC.NO工程文件编码"}, {"planTitle", "计划名称"},
            {"internalFileNo", "内部编号"}, {"coverRev", "当前版本"}, {"state", "状态"}
        };
        for (String[] field : required) if (value(data.get(field[0])).isBlank()) missing.add("基本信息 / " + field[1] + "：不能为空");
        if (cnnc && manual)
            for (String[] field : new String[][] {{"projectName","项目名称"},{"tableUnits","机组号"},{"tablePlanTitle","明细表计划名称"},
                    {"qapGradeTable","明细质保等级"},{"componentName","零部件名称"},{"componentMaterial","零部件材料"},
                    {"specGrade","规范等级"},{"tableDrawingNo","明细图号"}})
                if (value(data.get(field[0])).isBlank()) missing.add("计划明细表 / " + field[1] + "：不能为空");
        if (!cnnc)
        {
            String category = value(data.get("documentCategory"));
            if (!category.isBlank() && !category.matches("[ABC]")) missing.add("基本信息 / 文件种类：请选择A、B或C");
            if (value(data.get("engineeringFileCode")).length() > 19) missing.add("封面 / DOC.NO：超过19个字符格，不能截断");
            if (value(data.get("referenceDocumentCode")).length() > 21) missing.add("封面 / 参考文件编码：超过21个字符格，不能截断");
            if (manual && value(data.get("process")).isBlank()) missing.add("计划明细表 / 制造工序：不能为空");
        }
        JSONArray rows = rows(form, cnnc ? "qualityRows" : "processRows");
        if (rows.isEmpty()) missing.add("计划明细表：至少需要一道工序");
        if (rows.size() > 5000) missing.add("计划明细表：不能超过5000道工序");
        for (int i = 0; i < rows.size(); i++)
        {
            JSONObject row = rows.getJSONObject(i);
            if (value(row.get("no")).isBlank()) missing.add("计划明细表 / 第" + (i + 1) + "行 / 序号：不能为空");
            if (value(row.get(cnnc ? "procedure" : "desc")).isBlank()) missing.add("计划明细表 / 第" + (i + 1) + "行 / 工序名称：不能为空");
            for (String extra : cnnc ? new String[] {"pointD", "implD"} : new String[] {"notificationPoint3", "notificationPoint4", "witnessIII", "witnessIV"})
                if (!value(row.get(extra)).isBlank()) missing.add("计划明细表 / 第" + (i + 1) + "行 / " + extra + "：超出已确认模板参与方列，不能遗漏导出");
        }
        JSONArray revisions = rows(form, cnnc ? "revisionRows" : "modRows");
        if (revisions.isEmpty()) missing.add("升版记录：至少需要一条记录");
        for (int i = 0; i < revisions.size(); i++) if (value(revisions.getJSONObject(i).get("rev")).isBlank())
            missing.add("升版记录 / 第" + (i + 1) + "行 / 版本：不能为空");
        return missing;
    }

    /** 只修改原件副本；原件路线保留明细，手工路线填充全表，末尾流程图始终取当前版本已保存的图片。 */
    public static byte[] generate(byte[] source, boolean cnnc, JSONObject form, boolean manual,
            List<Revision> revisions, List<Signer> countersigners)
    {
        try
        {
            NuclearQualityPlanCoverWord.validateSource(source);
            try (XWPFDocument document = new XWPFDocument(new ByteArrayInputStream(source)))
            {
                JSONObject data = form.getJSONObject("data");
                NuclearQualityPlanCoverWord.fillCompleteCover(document, cnnc, data, revisions, countersigners);
                XWPFTable record = find(document, cnnc ? "更改时间" : "修改范围及依据");
                fillRows(record, cnnc ? 1 : 2, rows(form, cnnc ? "revisionRows" : "modRows"),
                        cnnc ? new String[] {"rev","date","content","reason","person","remark"} : new String[] {"rev","date","section","page","scope"}, true);
                if (cnnc)
                {
                    fillCnncExplanation(document, form.getJSONObject(NuclearQualityPlanDdp.CONTENT));
                    fillCnnc(document, data, rows(form, "qualityRows"), manual);
                }
                else
                {
                    fillCgn(document, data, rows(form, "processRows"), manual);
                    alignCgnPageNumbers(document);
                }
                replaceProcessFlow(document, cnnc, NuclearQualityPlanFlowImage.read(form));
                document.enforceUpdateFields();
                ByteArrayOutputStream output = new ByteArrayOutputStream();
                document.write(output);
                return output.toByteArray();
            }
        }
        catch (ServiceException error) { throw error; }
        catch (Exception error)
        {
            ServiceException wrapped = new ServiceException("完整质量计划Word生成失败，请核对模板结构");
            wrapped.initCause(error); throw wrapped;
        }
    }

    /** 旧原件的首页通过制表符定位；仅在导出副本中改为与普通页相同的明确右对齐。 */
    private static void alignCgnPageNumbers(XWPFDocument document)
    {
        String namespace="http://schemas.openxmlformats.org/wordprocessingml/2006/main";
        for (XWPFFooter footer : document.getFooterList())
        {
            var paragraphs=((org.w3c.dom.Element)footer._getHdrFtr().getDomNode()).getElementsByTagNameNS(namespace,"p");
            for (int i=0;i<paragraphs.getLength();i++)
            {
                var paragraph=(org.w3c.dom.Element)paragraphs.item(i);
                boolean pageNumber=false;
                var fields=paragraph.getElementsByTagNameNS(namespace,"instrText");
                for (int j=0;j<fields.getLength();j++)
                    pageNumber|=fields.item(j).getFirstChild()!=null
                            && fields.item(j).getFirstChild().getNodeValue().strip().matches("(?is)^PAGE\\b.*");
                var simple=paragraph.getElementsByTagNameNS(namespace,"fldSimple");
                for (int j=0;j<simple.getLength();j++)
                    pageNumber|=((org.w3c.dom.Element)simple.item(j)).getAttributeNS(namespace,"instr").strip().matches("(?is)^PAGE\\b.*");
                if (!pageNumber) continue;
                var properties=paragraph.getElementsByTagNameNS(namespace,"pPr").item(0);
                if (properties==null)
                {
                    properties=paragraph.getOwnerDocument().createElementNS(namespace,"w:pPr");
                    paragraph.insertBefore(properties,paragraph.getFirstChild());
                }
                var align=((org.w3c.dom.Element)properties).getElementsByTagNameNS(namespace,"jc").item(0);
                if (align==null)
                {
                    align=paragraph.getOwnerDocument().createElementNS(namespace,"w:jc");
                    properties.insertBefore(align,((org.w3c.dom.Element)properties).getElementsByTagNameNS(namespace,"rPr").item(0));
                }
                ((org.w3c.dom.Element)align).setAttributeNS(namespace,"w:val","right");
                var tabs=paragraph.getElementsByTagNameNS(namespace,"tab");
                for (int j=tabs.getLength()-1;j>=0;j--)
                {
                    var tab=tabs.item(j);
                    if (tab.getParentNode().getLocalName().equals("r")) tab.getParentNode().removeChild(tab);
                }
            }
        }
    }

    /** 六项正文取系统快照，标题/版次说明保留；按模板段落复制样式，让长内容自然分页。 */
    private static void fillCnncExplanation(XWPFDocument document, JSONObject explanation)
    {
        String[] labels = {"编制目的", "编制依据", "适用范围", "管理部门", "实施要求", "见证要求", "版次说明"};
        String[] keys = {"purpose", "basis", "scope", "management", "implementation", "witness"};
        List<XWPFParagraph> headings = new ArrayList<>();
        int position = cnncHeading(document, "质量计划编制实施说明", 0);
        for (String label : labels)
        {
            position = cnncHeading(document, label, position + 1);
            headings.add(document.getParagraphs().get(position));
        }
        String paragraphNamespace = "http://schemas.microsoft.com/office/word/2010/wordml";
        var paragraphIds = new java.util.HashSet<String>();
        var allParagraphs = ((org.w3c.dom.Element) document.getDocument().getBody().getDomNode()).getElementsByTagNameNS(
                "http://schemas.openxmlformats.org/wordprocessingml/2006/main", "p");
        for (int i = 0; i < allParagraphs.getLength(); i++)
            paragraphIds.add(((org.w3c.dom.Element) allParagraphs.item(i)).getAttributeNS(paragraphNamespace, "paraId").toUpperCase(java.util.Locale.ROOT));
        int nextParagraphId = 1;
        // 从后向前替换，章节范围始终由原模板标题限定，不把其他说明内容当成锚点。
        for (int section = keys.length - 1; section >= 0; section--)
        {
            var paragraphs = document.getParagraphs();
            var next = headings.get(section + 1);
            var originals = new ArrayList<>(paragraphs.subList(paragraphs.indexOf(headings.get(section)) + 1, paragraphs.indexOf(next)));
            if (originals.isEmpty()) throw new ServiceException("中核模板缺少说明正文样式：" + labels[section]);
            var extraStyle = (org.openxmlformats.schemas.wordprocessingml.x2006.main.CTP) originals.get(originals.size() - 1).getCTP().copy();
            String content = explanation == null ? "" : value(explanation.get(keys[section]));
            String[] lines = content.replace("\r\n", "\n").replace('\r', '\n').split("\n", -1);
            for (int line = 0; line < lines.length; line++)
            {
                XWPFParagraph paragraph;
                if (line < originals.size()) paragraph = originals.get(line);
                else
                {
                    var cursor = next.getCTP().newCursor();
                    try { paragraph = document.insertNewParagraph(cursor); }
                    finally { cursor.dispose(); }
                    if (extraStyle.isSetPPr())
                    {
                        paragraph.getCTP().setPPr(extraStyle.getPPr());
                        if (paragraph.getCTP().getPPr().isSetSectPr()) paragraph.getCTP().getPPr().unsetSectPr();
                    }
                    var run = paragraph.createRun();
                    if (extraStyle.sizeOfRArray() > 0 && extraStyle.getRArray(0).isSetRPr())
                        run.getCTR().setRPr(extraStyle.getRArray(0).getRPr());
                }
                // WPS依赖唯一段落标识计算行位置，缺失时短正文可能与上一标题挤在同一行。
                if (!((org.w3c.dom.Element) paragraph.getCTP().getDomNode()).hasAttributeNS(paragraphNamespace, "paraId"))
                {
                    String id;
                    do { id = String.format(java.util.Locale.ROOT, "%08X", nextParagraphId++); } while (!paragraphIds.add(id));
                    ((org.w3c.dom.Element) paragraph.getCTP().getDomNode()).setAttributeNS(paragraphNamespace, "w14:paraId", id);
                }
                String text = lines[line];
                // Word自动编号不属于正文；兼容系统中手填/旧导入的同序号，避免导出成“2.1 2.1 …”。
                if (paragraph.getNumID() != null)
                    text = text.replaceFirst("^\\s*" + (section + 1) + "[.．]" + (line + 1)
                            + "(?:\\s+|[、:：)）]\\s*|(?=\\p{IsHan}))", "");
                NuclearQualityPlanCoverWord.setParagraph(paragraph, text);
                if (text.isBlank() && paragraph.getNumID() != null) paragraph.setNumID(java.math.BigInteger.ZERO);
            }
            for (var paragraph : originals.subList(Math.min(lines.length, originals.size()), originals.size()))
            {
                // 分节属性控制页眉及页面方向，即使正文为空也不能随旧段落删除。
                if (paragraph.getCTP().isSetPPr() && paragraph.getCTP().getPPr().isSetSectPr())
                    NuclearQualityPlanCoverWord.setParagraph(paragraph, "");
                else document.removeBodyElement(document.getBodyElements().indexOf(paragraph));
            }
        }
    }

    private static int cnncHeading(XWPFDocument document, String label, int start)
    {
        var paragraphs = document.getParagraphs();
        for (int i = start; i < paragraphs.size(); i++)
        {
            String text = paragraphs.get(i).getText().replaceAll("(?U)[\\s\\p{Cf}]+", "")
                    .replaceFirst("^[0-9０-９]+[、.．:：)）]?", "").replaceFirst("[:：]$", "");
            if (text.equals(label)) return i;
        }
        throw new ServiceException("中核模板缺少说明位置：" + label);
    }

    private static void fillCnnc(XWPFDocument document, JSONObject data, JSONArray rows, boolean manual)
    {
        XWPFTable detail = find(document, "工序名称");
        if (detail.getNumberOfRows() < 8) throw new ServiceException("中核明细表缺少表头或明细样式行");
        // 固定内容始终按已确认模板规则，不能被空系统值覆盖。
        cell(detail,0,3,"核安全等级：NC");
        cell(detail,0,2,"质量计划编号：" + value(data.get("qualityPlanNo")));
        cell(detail,0,4,"版本：" + value(data.get("rev")));
        if (manual)
        {
            cell(detail,0,0,value(data.get("projectName"))); cell(detail,0,1,"机组号：" + value(data.get("tableUnits")));
            cell(detail,1,0,value(data.get("tablePlanTitle"))); cell(detail,1,2,"质保等级：" + value(data.get("qapGradeTable")));
            cell(detail,2,1,value(data.get("componentName"))); cell(detail,2,3,"规范等级：" + value(data.get("specGrade")));
            cell(detail,3,1,value(data.get("componentMaterial"))); cell(detail,3,3,"图号：" + value(data.get("tableDrawingNo")));
            cell(detail,4,1,value(data.get("manufactureOrders"))); cell(detail,4,3,"内部编号：" + value(data.get("tableInternalNo")));
            fillRows(detail,7,rows,CNNC_COLUMNS,false);
        }
    }

    private static void fillCgn(XWPFDocument document, JSONObject data, JSONArray rows, boolean manual)
    {
        XWPFTable cover = find(document,"DOC.NO");
        int reference = NuclearQualityPlanCoverWord.rowIndex(cover,"参考文件编码");
        if (reference < 0) throw new ServiceException("广核封面缺少参考文件编码位置");
        String code = value(data.get("referenceDocumentCode"));
        for (int i = 0; i < 21; i++) cell(cover,reference,i + 1,i < code.length() ? code.substring(i,i + 1) : "");
        String category = value(data.get("documentCategory"));
        for (int i = reference; i < reference + 3; i++)
            for (int j = 0; j + 1 < cover.getRow(i).getTableCells().size(); j++)
            {
                String label = cover.getRow(i).getCell(j).getText().replaceAll("\\s", "");
                if (label.matches("[ABC]:.*")) cell(cover,i,j + 1,label.startsWith(category + ":") ? "√" : "");
            }
        List<XWPFTable> details = document.getTables().stream().filter(t -> compact(t.getText()).contains("ProcedureDescription")).toList();
        if (details.isEmpty()) throw new ServiceException("广核模板缺少工序明细表");
        for (XWPFTable table : document.getTables())
            for (XWPFTableRow row : table.getRows()) for (XWPFTableCell current : row.getTableCells())
                for (XWPFParagraph paragraph : current.getParagraphs())
                    if (paragraph.getText().contains("Quality Plan No.")) NuclearQualityPlanCoverWord.setParagraph(paragraph,
                            "Quality Plan No. " + value(data.get("internalFileNo")) + "  Rev." + value(data.get("coverRev")));
        if (manual)
        {
            XWPFTable instruction = document.getTables().stream().filter(t -> compact(t.getText()).contains("说明Instruction")).findFirst()
                    .orElseThrow(() -> new ServiceException("广核模板缺少固定说明页"));
            cell(instruction,0,3,value(data.get("process"))); cell(instruction,1,3,value(data.get("jobNo")));
            cell(instruction,2,3,value(data.get("qaGrade")));
            XWPFTable detail = details.get(0);
            cell(detail,0,3,value(data.get("process"))); cell(detail,1,3,value(data.get("jobNo")));
            fillRows(detail,5,rows,CGN_COLUMNS,false);
            // 第一张表的重复表头支持自动分页，不保留没有实际明细的后续占位表。
            for (int i = 0; i < 5; i++) detail.getRow(i).setRepeatHeader(true);
            for (int i = details.size() - 1; i > 0; i--)
            {
                int position = document.getBodyElements().indexOf(details.get(i));
                document.removeBodyElement(position);
                if (position > 0 && document.getBodyElements().get(position - 1) instanceof XWPFParagraph p
                        && p.getText().isBlank() && !(p.getCTP().isSetPPr() && p.getCTP().getPPr().isSetSectPr()))
                    document.removeBodyElement(position - 1);
            }
        }
    }

    private static void fillRows(XWPFTable table, int headerRows, JSONArray rows, String[] columns, boolean preserveTemplateRows)
    {
        if (table.getNumberOfRows() <= headerRows) throw new ServiceException("模板缺少可复制的数据行");
        var prototype = table.getRow(headerRows).getCtRow().copy();
        // 升版/文件修改记录保留原模板全部行及各自行高，未用行清空；只有记录超出容量才扩行。
        // 工序明细仍按实际数据生成，不能把模板占位行当作实际工序。
        if (!preserveTemplateRows) while (table.getNumberOfRows() > headerRows) table.removeRow(headerRows);
        int count = Math.max(rows.size(), Math.max(1,table.getNumberOfRows() - headerRows));
        for (int i = 0; i < count; i++)
        {
            boolean append = headerRows + i >= table.getNumberOfRows();
            XWPFTableRow row = append ? NuclearQualityPlanCoverWord.copyRow(table,
                    (org.openxmlformats.schemas.wordprocessingml.x2006.main.CTRow) prototype) : table.getRow(headerRows + i);
            if (row.getTableCells().size() < columns.length) throw new ServiceException("模板明细列数与对应字段不一致");
            JSONObject values = i < rows.size() ? rows.getJSONObject(i) : new JSONObject();
            for (int j = 0; j < columns.length; j++) NuclearQualityPlanCoverWord.setCell(row.getCell(j),value(values.get(columns[j])));
            if (append) table.addRow(row);
        }
    }

    private static void replaceProcessFlow(XWPFDocument document, boolean cnnc, NuclearQualityPlanFlowImage.Image image) throws Exception
    {
        int title = -1;
        for (int i = 0; i < document.getBodyElements().size(); i++)
            if (document.getBodyElements().get(i) instanceof XWPFParagraph p && p.getText().strip().endsWith("流程图")) title = i;
        if (title < 0 && cnnc) throw new ServiceException("中核模板缺少工艺流程图输出位置");
        XWPFParagraph heading;
        if (title < 0) heading = document.createParagraph();
        else
        {
            heading = (XWPFParagraph) document.getBodyElements().get(title);
            // 移除模板示例或旧流程图，只修改导出副本。
            for (int i = document.getBodyElements().size() - 1; i > title; i--) document.removeBodyElement(i);
            // 模板的分节段落还含手工分页，叠加章节分页会产生一张空白页。
            for (int i = title - 1; i >= 0 && document.getBodyElements().get(i) instanceof XWPFParagraph previous && previous.getText().isBlank(); i--)
            {
                var element = (org.w3c.dom.Element) previous.getCTP().getDomNode();
                if (element.getElementsByTagNameNS("*", "drawing").getLength() > 0
                        || element.getElementsByTagNameNS("*", "pict").getLength() > 0) break;
                boolean sectionBoundary = previous.getCTP().isSetPPr() && previous.getCTP().getPPr().isSetSectPr();
                if (sectionBoundary)
                {
                    while (!previous.getRuns().isEmpty()) previous.removeRun(0);
                    previous.setPageBreak(false);
                    break;
                }
                document.removeBodyElement(i);
            }
        }
        NuclearQualityPlanCoverWord.setParagraph(heading, "工艺流程图");
        if (title < 0)
        {
            var run = heading.getRuns().get(0);
            run.setFontFamily("宋体"); run.setFontSize(16); run.setBold(true);
        }
        heading.setPageBreak(true);
        var properties = heading.getCTP().isSetPPr() ? heading.getCTP().getPPr() : heading.getCTP().addNewPPr();
        if (!properties.isSetKeepNext()) properties.addNewKeepNext();
        XWPFParagraph paragraph = document.createParagraph();
        paragraph.setAlignment(ParagraphAlignment.CENTER);
        paragraph.setSpacingBefore(0); paragraph.setSpacingAfter(0);
        if (image == null) return; // 选传：保留标题及空白，不生成节点或带出模板示例。
        var section = document.getDocument().getBody().getSectPr();
        // 预留标题、段距及行内图片基线高度，避免Word/WPS将标题与长图拆成两页。
        double width = 9026, height = 11558;
        if (section != null)
        {
            // 与封面页眉定位一致：兼容当前POI精简schema，不引入完整schema依赖。
            String namespace = "http://schemas.openxmlformats.org/wordprocessingml/2006/main";
            var element = (org.w3c.dom.Element) section.getDomNode();
            var sizes = element.getElementsByTagNameNS(namespace, "pgSz");
            var margins = element.getElementsByTagNameNS(namespace, "pgMar");
            if (sizes.getLength() > 0 && margins.getLength() > 0)
            {
                var size = (org.w3c.dom.Element) sizes.item(0);
                var margin = (org.w3c.dom.Element) margins.item(0);
                width = Double.parseDouble(size.getAttributeNS(namespace, "w"))
                        - Double.parseDouble(margin.getAttributeNS(namespace, "left")) - Double.parseDouble(margin.getAttributeNS(namespace, "right"));
                height = Double.parseDouble(size.getAttributeNS(namespace, "h"))
                        - Double.parseDouble(margin.getAttributeNS(namespace, "top")) - Double.parseDouble(margin.getAttributeNS(namespace, "bottom")) - 2400;
            }
        }
        if (width <= 0 || height <= 0) throw new ServiceException("流程图页面可用尺寸无效，请核对模板");
        double scale = Math.min(1, Math.min(width / (image.width() * 15.0), height / (image.height() * 15.0)));
        try (var input = new ByteArrayInputStream(image.bytes()))
        {
            paragraph.createRun().addPicture(input, image.type(), "工序流程图",
                    (int) Math.round(Units.pixelToEMU(image.width()) * scale),
                    (int) Math.round(Units.pixelToEMU(image.height()) * scale));
        }
    }

    private static XWPFTable find(XWPFDocument document, String label)
    {
        return document.getTables().stream().filter(t -> compact(t.getText()).contains(compact(label))).findFirst()
                .orElseThrow(() -> new ServiceException("完整模板缺少位置：" + label));
    }
    private static void cell(XWPFTable table, int row, int column, String value)
    {
        NuclearQualityPlanCoverWord.setCell(table.getRow(row).getCell(column),value);
    }
    static JSONArray rows(JSONObject form, String key)
    {
        JSONArray result = new JSONArray();
        JSONArray source = form.getJSONArray(key);
        if (source != null) for (Object item : source)
            if (item instanceof JSONObject row && row.entrySet().stream().anyMatch(e -> !List.of("id","key","_previewKey").contains(e.getKey()) && !value(e.getValue()).isBlank())) result.add(row);
        return result;
    }
    public static String value(Object value)
    {
        if (value instanceof List<?> values) return String.join("、",values.stream().map(NuclearQualityPlanDocumentWord::value).filter(s -> !s.isBlank()).toList());
        return value == null ? "" : String.valueOf(value).strip();
    }
    private static String compact(String value) { return value.replaceAll("\\s",""); }
}
