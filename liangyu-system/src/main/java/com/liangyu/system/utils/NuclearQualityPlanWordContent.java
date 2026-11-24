package com.liangyu.system.utils;

import com.alibaba.fastjson2.JSONArray;
import com.alibaba.fastjson2.JSONObject;
import com.liangyu.common.exception.ServiceException;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;
import org.apache.poi.hwpf.HWPFDocument;
import org.apache.poi.hwpf.usermodel.TableIterator;
import org.apache.poi.poifs.filesystem.FileMagic;
import org.apache.poi.xwpf.usermodel.XWPFDocument;
import org.apache.poi.xwpf.usermodel.IBodyElement;
import org.apache.poi.xwpf.usermodel.XWPFParagraph;
import org.apache.poi.xwpf.usermodel.XWPFSDT;
import org.apache.poi.xwpf.usermodel.XWPFTable;
import org.springframework.web.multipart.MultipartFile;

/** 原模板的说明和中核升版记录；只带入原文，不生成缺失的业务内容。 */
public final class NuclearQualityPlanWordContent
{
    private static final String CNNC_EXPLANATION_TITLE = "质量计划编制实施说明";
    private static final List<String> CNNC_LABELS = List.of("编制依据", "编制目的", "适用范围", "管理部门", "实施要求", "见证要求", "版次说明");
    private static final List<String> CNNC_KEYS = List.of("basis", "purpose", "scope", "management", "implementation", "witness", "revision");
    private static final List<String> CNNC_END_LABELS = List.of("升版记录", "质量计划表格", "质量计划明细表", "制造流程图", "工艺流程图");
    private static final String HEADING_SPACE = "[\\h\\p{Cf}]*";
    private static final Pattern CNNC_TITLE_PATTERN = cnncHeadingPattern(List.of(CNNC_EXPLANATION_TITLE), false);
    private static final Pattern CNNC_SECTION_PATTERN = cnncHeadingPattern(java.util.stream.Stream.of(
            CNNC_LABELS, CNNC_END_LABELS, List.of(CNNC_EXPLANATION_TITLE)).flatMap(List::stream).toList(), true);

    private NuclearQualityPlanWordContent() { }

    public static void validateType(List<List<List<String>>> tables, boolean cnnc)
    {
        boolean hasCnnc = false, hasCgn = false;
        for (var table : tables) for (var row : table)
        {
            String text = String.join("", row).replaceAll("\\s", "");
            if (!text.contains("序号") && !text.contains("SL.No")) continue;
            hasCnnc |= text.contains("工序名称");
            hasCgn |= text.contains("工序描述") || text.contains("ProcedureDescription");
        }
        if ((hasCnnc && hasCgn) || (cnnc ? hasCgn : hasCnnc))
            throw new ServiceException("文档类型与当前计划不一致或包含两类明细，请上传对应的中核或广核模板");
    }

    public static void enrich(JSONObject result, MultipartFile file, boolean cnnc, List<List<List<String>>> tables) throws Exception
    {
        JSONObject explanation = readExplanation(file, cnnc);
        if (!explanation.isEmpty()) result.put("ddpExplanation", explanation);
        if (cnnc)
        {
            JSONArray revisions = new JSONArray();
            for (var table : tables)
            {
                boolean header = false;
                for (var cells : table)
                {
                    String text = String.join("", cells).replaceAll("\\s", "");
                    if (text.contains("版次") && text.contains("更改时间") && text.contains("更改内容")) { header = true; continue; }
                    if (!header || cells.size() < 6 || !cells.get(0).strip().matches("[A-Za-z0-9][A-Za-z0-9._-]*")) continue;
                    JSONObject row = new JSONObject();
                    String[] keys = {"rev", "date", "content", "reason", "person", "remark"};
                    for (int i = 0; i < keys.length; i++) row.put(keys[i], cells.get(i).strip());
                    String date = row.getString("date");
                    if (date.matches("\\d{4}[./-]\\d{1,2}[./-]\\d{1,2}"))
                    {
                        String[] parts = date.split("[./-]");
                        try { row.put("date", java.time.LocalDate.of(Integer.parseInt(parts[0]), Integer.parseInt(parts[1]), Integer.parseInt(parts[2])).toString()); }
                        catch (java.time.DateTimeException error) { throw new ServiceException("升版记录日期无效：" + date); }
                    }
                    revisions.add(row);
                }
            }
            if (!revisions.isEmpty()) result.put("revisionRows", revisions);
        }
    }

    private static JSONObject readExplanation(MultipartFile file, boolean cnnc) throws Exception
    {
        List<String> paragraphs = new ArrayList<>();
        List<String> instructionCells = new ArrayList<>();
        if (FileMagic.valueOf(file.getBytes()) == FileMagic.OOXML)
        {
            try (var input = file.getInputStream(); var document = new XWPFDocument(input))
            {
                if (cnnc)
                {
                    appendCnncBody(document.getBodyElements(), paragraphs);
                    return cnncSections(String.join("\n", paragraphs));
                }
                document.getParagraphs().forEach(p -> paragraphs.add(p.getText()));
                for (var table : document.getTables()) for (var row : table.getRows()) for (var cell : row.getTableCells())
                    instructionCells.add(cell.getParagraphs().stream().map(p -> p.getText()).collect(java.util.stream.Collectors.joining("\n")));
            }
        }
        else
        {
            try (var input = file.getInputStream(); var document = new HWPFDocument(input))
            {
                if (cnnc) return cnncSections(cnncDocText(document));
                String text = document.getRange().text().replace('\r', '\n').replace('\u0007', '\n');
                paragraphs.add(text);
                // 与DOCX一样以单元格为边界，避免把后续明细误当成空“适用文件”的内容。
                var tables = new TableIterator(document.getRange());
                while (tables.hasNext())
                {
                    var table = tables.next();
                    for (int i = 0; i < table.numRows(); i++)
                    {
                        var row = table.getRow(i);
                        for (int j = 0; j < row.numCells(); j++)
                            instructionCells.add(row.getCell(j).text().replace('\r', '\n').replace('\u0007', '\n'));
                    }
                }
            }
        }
        JSONObject result = new JSONObject();
        for (String source : instructionCells)
        {
            if (!source.contains("执行说明") || !source.contains("通知点")) continue;
            JSONObject found = sections(source,
                    new String[]{"编制说明", "执行说明", "通知点类型的说明", "注释", "适用文件", "工艺卡", "质量计划"},
                    new String[]{"preparation", "execution", "points", "notes", "references", "processCards", ""});
            JSONArray points = new JSONArray();
            var matcher = Pattern.compile("(?m)^\\s*[“\"‘']?([RWH])[”\"’']?\\s*[:：]\\s*(.+?)(?=\\n\\s*[“\"‘']?[RWH][”\"’']?\\s*[:：]|\\z)", Pattern.DOTALL).matcher(found.getString("points") == null ? "" : found.getString("points"));
            while (matcher.find())
            {
                JSONObject entry = new JSONObject(); entry.put("name", matcher.group(1)); entry.put("description", matcher.group(2).strip()); points.add(entry);
            }
            if (!points.isEmpty()) result.put("inspectionPoints", points);
            putList(result, "executionNotes", found.getString("execution"));
            putList(result, "references", found.getString("references"));
            putList(result, "processCards", found.getString("processCards"));
            List<String> supplement = new ArrayList<>();
            for (String key : List.of("preparation", "points", "notes"))
            {
                String value = found.getString(key);
                // 通知点说明的总述也保留到补充说明，避免原文遗漏。
                if (value != null && !value.isBlank()) supplement.add(value);
            }
            if (!supplement.isEmpty()) result.put("supplement", String.join("\n\n", supplement));
            break;
        }
        return result;
    }

    /** 中核说明可跨正文与表格；按原顺序读取，不能在正文含有某个标题时丢弃所有单元格。 */
    private static void appendCnncBody(List<IBodyElement> elements, List<String> paragraphs)
    {
        for (var element : elements)
        {
            if (element instanceof XWPFParagraph paragraph)
            {
                var styles = paragraph.getDocument().getStyles();
                var style = styles == null || paragraph.getStyle() == null ? null : styles.getStyle(paragraph.getStyle());
                String name = style == null ? "" : style.getName();
                if (name != null && name.replaceAll("\\s", "").matches("(?i)(toc|目录).*")) continue;
                paragraphs.add(paragraph.getText());
            }
            else if (element instanceof XWPFTable table)
            {
                for (int i = 0; i < table.getRows().size(); i++)
                {
                    var row = table.getRow(i);
                    String header = table.getRows().subList(i, Math.min(i + 3, table.getRows().size())).stream()
                            .flatMap(item -> item.getTableCells().stream()).map(cell -> cell.getText())
                            .collect(java.util.stream.Collectors.joining(""));
                    String boundary = cnncTableBoundary(row.getTableCells().stream().map(cell -> cell.getText()).toList(), header);
                    if (boundary != null) paragraphs.add(boundary);
                    for (var cell : row.getTableCells()) appendCnncBody(cell.getBodyElements(), paragraphs);
                }
            }
            else if (element instanceof XWPFSDT control) paragraphs.add(control.getContent().getText());
        }
    }

    /** DOC 的正文与表格共享字符偏移；从后向前插入边界，避免说明尾段吞入无标题的明细表。 */
    private static String cnncDocText(HWPFDocument document)
    {
        var range = document.getRange();
        var text = new StringBuilder(range.text().replace('\r', '\n').replace('\u0007', '\n'));
        var boundaries = new java.util.TreeMap<Integer, String>();
        var tables = new TableIterator(range);
        while (tables.hasNext())
        {
            var table = tables.next();
            for (int i = 0; i < table.numRows(); i++)
            {
                var row = table.getRow(i);
                var cells = new ArrayList<String>();
                for (int j = 0; j < row.numCells(); j++) cells.add(row.getCell(j).text());
                var header = new StringBuilder();
                for (int j = i; j < Math.min(i + 3, table.numRows()); j++) header.append(table.getRow(j).text());
                String boundary = cnncTableBoundary(cells, header.toString());
                if (boundary != null) boundaries.put(row.getStartOffset() - range.getStartOffset(), boundary);
            }
        }
        boundaries.descendingMap().forEach((offset, boundary) -> text.insert(offset, "\n" + boundary + "\n"));
        return text.toString();
    }

    private static String cnncTableBoundary(List<String> cells, String header)
    {
        var columns = cells.stream().map(cell -> cell.replaceAll("(?U)[\\s\\p{Cf}\\u0007]+", "")).toList();
        String compact = header.replaceAll("(?U)[\\s\\p{Cf}\\u0007]+", "");
        if (columns.contains("序号") && compact.contains("工序名称")) return "质量计划表格";
        if (columns.contains("版次") && compact.contains("更改时间") && compact.contains("更改内容")) return "升版记录";
        return null;
    }

    /** 编号和标题内空白只用于定位，不改写正文；总标题之后遇到升版/明细边界即停止。 */
    private static JSONObject cnncSections(String source)
    {
        source = source.replace("\r\n", "\n").replace('\r', '\n').replace('\u000b', '\n')
                .replace('\f', '\n').replace('\u2028', '\n').replace('\u2029', '\n');
        var result = new JSONObject();
        var anchor = CNNC_TITLE_PATTERN.matcher(source);
        boolean anchored = anchor.find();
        if (anchored) source = source.substring(anchor.end());
        var matcher = CNNC_SECTION_PATTERN.matcher(source);
        String key = null;
        int start = 0;
        while (matcher.find())
        {
            String label = matcher.group("label").replaceAll("(?U)[\\s\\p{Cf}]+", "");
            if (key != null) appendCnncText(result, key, source.substring(start, matcher.start()));
            if (CNNC_END_LABELS.contains(label))
            {
                if (anchored || key != null) return result;
                continue;
            }
            // 重复页标题不清空当前章节；重复章节的后续原文追加，不覆盖前页段落。
            if (!CNNC_EXPLANATION_TITLE.equals(label)) key = CNNC_KEYS.get(CNNC_LABELS.indexOf(label));
            start = matcher.end();
        }
        if (key != null) appendCnncText(result, key, source.substring(start));
        return result;
    }

    /** 只放宽已知标题的排版，不用正文关键词猜章节；同行正文必须有冒号或空白分隔。 */
    private static Pattern cnncHeadingPattern(List<String> labels, boolean inline)
    {
        String gap = "[\\s\\p{Cf}]*";
        String headings = labels.stream().map(label -> label.codePoints().mapToObj(code -> Pattern.quote(new String(Character.toChars(code))))
                .collect(java.util.stream.Collectors.joining(gap))).collect(java.util.stream.Collectors.joining("|"));
        String number = "(?:[（(\\[【]" + HEADING_SPACE + ")?(?:第" + HEADING_SPACE + ")?"
                + "[\\p{N}一二三四五六七八九十百千零〇两壹贰叁肆伍陆柒捌玖拾A-Za-z]+(?:[.．-][\\p{N}]+)*"
                + HEADING_SPACE + "(?:(?:章|节|条|部分)" + HEADING_SPACE + ")?[、.．:：)）\\]】—-]*" + gap;
        String tail = inline
                ? "(?:" + HEADING_SPACE + "[:：]" + HEADING_SPACE + "|[\\h\\p{Cf}]+(?=\\S)|" + HEADING_SPACE + "$)"
                : HEADING_SPACE + "[:：]?" + HEADING_SPACE + "$";
        return Pattern.compile("(?mU)^" + HEADING_SPACE + "(?:" + number + "|[•●▪◆★—–-]" + HEADING_SPACE + ")?"
                + "[【\\[（(「『“‘]?" + HEADING_SPACE + "(?<label>" + headings + ")" + HEADING_SPACE + "[】\\]）)」』”’]?" + tail);
    }

    private static void appendCnncText(JSONObject result, String key, String value)
    {
        String text = value.replaceAll("(?U)^[\\s\\p{Cf}]+|[\\s\\p{Cf}]+$", "");
        if (!text.isEmpty() && !text.matches("(?U)[-—_\\s\\p{Cf}]*"))
            result.put(key, result.containsKey(key) ? result.getString(key) + "\n" + text : text);
    }

    private static void putList(JSONObject result, String key, String value)
    {
        if (value == null || value.isBlank()) return;
        JSONObject entry = new JSONObject(); entry.put("description", value.strip());
        result.put(key, List.of(entry));
    }

    private static JSONObject sections(String source, String[] labels, String[] keys)
    {
        JSONObject result = new JSONObject();
        String headings = String.join("|", java.util.Arrays.stream(labels).map(Pattern::quote).toList());
        var matcher = Pattern.compile("(?m)^\\s*(?:[0-9一二三四五六七八九十]+[、.．)）]\\s*)?(" + headings + ")\\s*[:：]?\\s*$").matcher(source);
        String key = null;
        int start = 0;
        while (matcher.find())
        {
            if (key != null && !key.isEmpty()) putText(result, key, source.substring(start, matcher.start()));
            key = keys[java.util.Arrays.asList(labels).indexOf(matcher.group(1))]; start = matcher.end();
        }
        if (key != null && !key.isEmpty()) putText(result, key, source.substring(start));
        return result;
    }

    private static void putText(JSONObject result, String key, String value)
    {
        String text = value.strip();
        if (!text.isEmpty() && !text.matches("[-—_\\s]*")) result.put(key, text);
    }
}
