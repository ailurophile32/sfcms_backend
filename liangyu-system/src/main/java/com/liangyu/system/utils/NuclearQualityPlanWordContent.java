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
import org.springframework.web.multipart.MultipartFile;

/** 原模板的说明和中核升版记录；只带入原文，不生成缺失的业务内容。 */
public final class NuclearQualityPlanWordContent
{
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
                document.getParagraphs().forEach(p -> paragraphs.add(p.getText()));
                for (var table : document.getTables()) for (var row : table.getRows()) for (var cell : row.getTableCells())
                    instructionCells.add(cell.getParagraphs().stream().map(p -> p.getText()).collect(java.util.stream.Collectors.joining("\n")));
            }
        }
        else
        {
            try (var input = file.getInputStream(); var document = new HWPFDocument(input))
            {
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
        if (cnnc)
        {
            String source = String.join("\n", paragraphs);
            // 部分版本将说明正文放进表格单元格。
            if (!source.contains("编制依据")) source = String.join("\n", instructionCells);
            return sections(source, new String[]{"编制依据", "编制目的", "适用范围", "管理部门", "实施要求", "见证要求", "版次说明", "升版记录", "质量计划表格"},
                    new String[]{"basis", "purpose", "scope", "management", "implementation", "witness", "revision", "", ""});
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
