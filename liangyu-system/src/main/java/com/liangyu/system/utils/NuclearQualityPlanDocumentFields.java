package com.liangyu.system.utils;

import com.alibaba.fastjson2.JSONObject;
import java.util.List;

/** 已确认模板的双向槽位；区分封面与明细，不能用同名标签的首个值覆盖另一区。 */
public final class NuclearQualityPlanDocumentFields
{
    private NuclearQualityPlanDocumentFields() { }

    /** 从已确认表格位置读取独立字段，保留空值，供厂内/供方共用。 */
    public static JSONObject read(List<List<List<String>>> tables, boolean cnnc)
    {
        JSONObject data = new JSONObject();
        for (var table : tables)
        {
            String all = compact(table.stream().flatMap(List::stream).reduce("",String::concat));
            if (cnnc && all.contains("供应商") && all.contains("质量计划编号"))
            {
                for (var row : table)
                    if (row.size() == 8 && get(row,0).matches("[A-Za-z0-9][A-Za-z0-9._-]*") && !get(row,1).isBlank())
                    { data.put("state",get(row,1)); break; }
            }
            if (cnnc && all.contains("工序名称") && all.contains("核安全等级") && table.size() >= 5)
            {
                put(data,"projectName",get(table.get(0),0));
                put(data,"tablePlanTitle",get(table.get(1),0));
                // 明细质保等级只能从明细槽位读取，封面的qaGrade由CoverFields独立读取。
                data.put("qapGradeTable",after(get(table.get(1),2),"质保等级"));
            }
            if (!cnnc && all.contains("DOC.NO") && all.contains("Draftedby"))
            {
                for (int r = 0; r < table.size(); r++)
                {
                    var row = table.get(r);
                    String line = compact(String.join("",row));
                    if (row.size() == 8 && get(row,0).matches("[A-Za-z0-9][A-Za-z0-9._-]*") && !data.containsKey("coverRev"))
                    { data.put("coverRev",get(row,0)); data.put("state",get(row,2)); }
                    if (line.contains("参考文件编码"))
                    {
                        StringBuilder code = new StringBuilder();
                        for (int c = 1; c < Math.min(22,row.size()); c++) code.append(get(row,c));
                        data.put("referenceDocumentCode",code.toString());
                        for (int i = r; i < Math.min(r + 3,table.size()); i++)
                            for (int c = 0; c + 1 < table.get(i).size(); c++)
                            {
                                String category = compact(get(table.get(i),c));
                                String mark = get(table.get(i),c + 1);
                                if (category.matches("[ABC]:.*") && mark.matches(".*[√✓✔].*")) data.put("documentCategory",category.substring(0,1));
                            }
                    }
                }
            }
            if (!cnnc && all.contains("说明Instruction") && table.size() >= 3)
                data.put("qaGrade",get(table.get(2),3));
        }
        return data;
    }
    private static String get(List<String> row, int column) { return column < row.size() ? row.get(column).strip() : ""; }
    private static String compact(String text) { return text.replaceAll("\\s",""); }
    private static String after(String text, String label) { return text.replaceFirst("^\\s*" + label + "\\s*[:：]?\\s*","").strip(); }
    private static void put(JSONObject data, String key, String value) { if (!value.isBlank()) data.put(key,value); }
}
