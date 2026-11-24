package com.liangyu.system.utils;

import com.alibaba.fastjson2.JSONArray;
import com.alibaba.fastjson2.JSONObject;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.apache.poi.poifs.filesystem.FileMagic;
import org.apache.poi.hwpf.HWPFDocument;
import org.apache.poi.xwpf.usermodel.XWPFDocument;
import org.springframework.web.multipart.MultipartFile;

/** 只读取封面可编辑业务字段；模板的旧签名、旧日期及版次不作为系统流程/版本事实。 */
public final class NuclearQualityPlanCoverFields
{
    private NuclearQualityPlanCoverFields() { }

    public static JSONObject read(MultipartFile file, boolean cnnc, List<List<List<String>>> tables) throws Exception
    {
        JSONObject data = new JSONObject();
        for (List<List<String>> table : tables)
        {
            String text = table.stream().flatMap(List::stream).reduce("", (left, right) -> left + right);
            if (!cnnc && text.contains("DOC.NO"))
            {
                for (int i = 0; i < table.size(); i++)
                {
                    List<String> row = table.get(i);
                    String line = String.join("", row);
                    if (line.contains("DOC.NO")) put(data, "engineeringFileCode", line.substring(line.indexOf("DOC.NO") + 6).strip());
                    if (line.contains("Drafted") && line.contains("Approved") && i + 1 < table.size())
                        put(data, "projectName", String.join("\n", table.get(i + 1)).strip());
                    if (line.contains("参考文件编码") && i > 0) put(data, "planTitle", String.join("", table.get(i - 1)));
                    Matcher internal = Pattern.compile("内部编码[：:]\\s*(.*?)\\s+Rev[.．]?\\s*(.*)").matcher(line);
                    if (internal.find()) put(data, "internalFileNo", internal.group(1));
                }
            }
            if (cnnc && text.contains("供应商") && text.contains("质量计划编号"))
            {
                Map<String, String> fields = Map.ofEntries(
                        Map.entry("qualityPlanNo", "质量计划编号"), Map.entry("serialNo", "流水号"),
                        Map.entry("drawingNo", "图号"), Map.entry("qaGrade", "质保等级"),
                        Map.entry("equipmentName", "设备名称"), Map.entry("partName", "零件名称"),
                        Map.entry("supplier", "供应商"), Map.entry("preparationUnit", "编制单位"));
                fields.forEach((key, label) -> put(data, key, value(table, label)));
                String orders = value(table, "制造单号");
                JSONArray orderValues = new JSONArray();
                Matcher matcher = Pattern.compile("[A-Za-z]\\d{4}[A-Za-z]\\d{2}[A-Za-z]\\d+").matcher(orders);
                while (matcher.find()) orderValues.add(matcher.group());
                if (orderValues.isEmpty()) for (String item : orders.split("[\\s,，、;；]+"))
                    if (!item.isBlank()) orderValues.add(item);
                if (!orderValues.isEmpty()) data.put("manufactureOrders", orderValues);
                JSONArray units = new JSONArray();
                matcher = Pattern.compile("\\d+\\s*号?").matcher(value(table, "适用机组"));
                while (matcher.find()) units.add(matcher.group().replaceAll("\\s", "").replaceAll("号$", "") + "号");
                if (!units.isEmpty()) data.put("applicableUnits", units);
                for (int i = 0; i + 1 < table.size(); i++)
                    if (normalize(table.get(i).get(0)).startsWith("供应商"))
                        put(data, "planTitle", String.join("", table.get(i + 1)));
                break;
            }
            if (!cnnc && text.contains("质量计划内部文件编号"))
            {
                put(data, "internalFileNo", value(table, "质量计划内部文件编号"));
                for (int i = 0; i < table.size(); i++)
                {
                    List<String> row = table.get(i);
                    if (row.stream().anyMatch(cell -> normalize(cell).startsWith("质量计划内部文件编号")) && i > 0)
                        put(data, "planTitle", String.join("", table.get(i - 1)));
                    if (String.join("", row).contains("Drafted by") && String.join("", row).contains("Approved by") && i > 0)
                    {
                        List<String> latest = table.get(i - 1);
                        if (latest.size() >= 7) put(data, "modificationObservation", latest.get(6));
                    }
                }
                break;
            }
        }
        if (cnnc)
        {
            List<String> paragraphs = new ArrayList<>();
            if (FileMagic.valueOf(file.getBytes()) == FileMagic.OOXML)
            {
                try (var input = file.getInputStream(); var document = new XWPFDocument(input))
                {
                    for (var header : document.getHeaderList()) for (var paragraph : header.getParagraphs())
                        put(data, "fileNo", inlineValue(paragraph.getText(), "文件编号"));
                    document.getParagraphs().forEach(paragraph -> paragraphs.add(paragraph.getText()));
                }
            }
            else
            {
                try (var input = file.getInputStream(); var document = new HWPFDocument(input))
                {
                    var range = document.getRange();
                    for (int i = 0; i < range.numParagraphs(); i++)
                        if (!range.getParagraph(i).isInTable()) paragraphs.add(range.getParagraph(i).text());
                }
            }
            // 新增封面内部编号独立槽位，不覆盖原文件编号、质量计划编号或明细内部编号。
            for (String paragraph : paragraphs)
            {
                Matcher internal = NuclearQualityPlanCoverWord.CNNC_INTERNAL_NUMBER.matcher(paragraph.strip());
                if (!internal.find()) continue;
                data.put("coverInternalNo", internal.replaceFirst("").strip());
                break;
            }
        }
        return data;
    }

    private static String value(List<List<String>> table, String label)
    {
        for (List<String> row : table) for (int i = 0; i < row.size(); i++)
        {
            String cell = row.get(i);
            if (!normalize(cell).startsWith(label)) continue;
            String inline = inlineValue(cell, label);
            if (!inline.isBlank()) return inline;
            return i + 1 < row.size() ? row.get(i + 1).strip() : "";
        }
        return "";
    }

    private static String inlineValue(String text, String label)
    {
        int index = text.indexOf(label);
        if (index < 0) return "";
        String tail = text.substring(index + label.length()).strip();
        return tail.replaceFirst("^[*＊]?\\s*[:：]\\s*", "").strip();
    }

    private static String normalize(String value) { return value.replaceAll("\\s", ""); }

    private static void put(JSONObject data, String key, String value)
    {
        if (value != null && !value.isBlank()) data.put(key, value.strip());
    }
}
