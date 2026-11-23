package com.liangyu.system.utils;

import com.alibaba.fastjson2.JSONArray;
import com.alibaba.fastjson2.JSONObject;
import com.liangyu.common.exception.ServiceException;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;

/** 供方Word明细的参与方列按实际数量解析，避免扩展列挤占记录号、备注或签字。 */
public final class SupplierNuclearWordRows
{
    private SupplierNuclearWordRows() { }

    public static JSONObject read(List<List<List<String>>> tables, boolean cnnc)
    {
        JSONObject result = new JSONObject();
        JSONObject data = new JSONObject();
        JSONArray rows = new JSONArray();
        JSONArray revisions = new JSONArray();
        int participants = 0;
        for (List<List<String>> table : tables)
        {
            String all = table.stream().flatMap(List::stream).collect(java.util.stream.Collectors.joining("\n"));
            String compact = all.replaceAll("\\s", "");
            for (List<String> cells : table)
            {
                for (int j = 0; j < cells.size(); j++)
                {
                    String label = get(cells, j).replaceAll("\\s", "");
                    if (!cnnc && (label.startsWith("产品名称") || label.startsWith("部件名称")))
                        data.put("process", get(cells, j + 1));
                    if (!cnnc && label.startsWith("工作号")) data.put("jobNo", get(cells, j + 1));
                    if (!cnnc && label.startsWith("质保等级"))
                    {
                        String grade = get(cells, j).replaceFirst("(?is)^.*?(?:QA\\s*level|[:：])\\s*", "").trim();
                        if (!grade.equals(get(cells, j))) data.put("qaGrade", grade);
                        else data.put("qaGrade", get(cells, j + 1));
                    }
                }
                if (cnnc && String.join("", cells).contains("质量计划编号") && String.join("", cells).contains("核安全等级"))
                    data.put("projectName", get(cells, 0));
            }
            if (compact.contains("符号说明") || compact.contains("注释"))
            {
                Pattern party = Pattern.compile("[“\"‘']?\\s*([1-4A-D])\\s*[”\"’']?\\s*[-－—:：]\\s*(.*?)(?=[“\"‘']?\\s*[1-4A-D]\\s*[”\"’']?\\s*[-－—:：]|$)", Pattern.DOTALL);
                for (List<String> cells : table) for (String cell : cells)
                {
                    var matcher = party.matcher(cell);
                    while (matcher.find())
                    {
                        String name = matcher.group(2).trim();
                        if (!name.isEmpty()) data.put("participant" + matcher.group(1), name.length() > 500 ? name.substring(0, 500) : name);
                    }
                }
            }
            if (!cnnc && compact.contains("质量计划编号"))
                for (List<String> cells : table)
                {
                    for (int j = 0; j + 1 < cells.size(); j++)
                        if (get(cells, j).replaceAll("\\s", "").startsWith("质量计划编号"))
                        {
                            String no = get(cells, j + 1).replaceAll("\\s", "");
                            if (!no.isEmpty()) { data.put("qualityPlanNo", no); data.put("internalFileNo", no); }
                        }
                    List<String> nonempty = cells.stream().filter(value -> value != null && !value.isBlank()).toList();
                    if (nonempty.size() == 1 && nonempty.get(0).contains("计划") && !nonempty.get(0).contains("说明"))
                        data.put("planTitle", nonempty.get(0));
                }
            for (int i = 1; i < table.size(); i++)
            {
                String labels = String.join("", table.get(i));
                if (!(labels.contains("Drafted") || labels.contains("编写")) || !(labels.contains("Approved") || labels.contains("批准"))) continue;
                List<String> latest = table.get(i - 1);
                if (cnnc)
                {
                    JSONArray signatures = new JSONArray();
                    for (int k = 0; k < i; k++)
                    {
                        List<String> values = table.get(k);
                        if (values.size() != 8 || !get(values, 0).matches("[A-Za-z0-9][A-Za-z0-9._-]*")) continue;
                        JSONObject signature = new JSONObject();
                        String[] keys = {"rev", "state", "draftedBy", "draftedDate", "reviewedBy", "reviewedDate", "approvedBy", "approvedDate"};
                        for (int j = 0; j < keys.length; j++) signature.put(keys[j], get(values, j));
                        signatures.add(signature);
                    }
                    if (!signatures.isEmpty())
                    {
                        data.put("externalSignatureRows", signatures);
                        data.putAll(signatures.getJSONObject(0));
                    }
                    continue;
                }
                List<String> signatureNames = latest;
                // 新工程封面版本及日期在签名行，打印姓名位于下一行。
                if (i >= 2 && get(latest, 0).isBlank() && !get(table.get(i - 2), 0).isBlank()) latest = table.get(i - 2);
                if (latest.size() >= 8) data.put("coverRev", get(latest, 0));
                if (latest.size() == 8 && i + 1 < table.size()) data.put("projectName", String.join("", table.get(i + 1)));
                String precedingSignature = null;
                for (int j = 0; j < table.get(i).size(); j++)
                {
                    String label = get(table.get(i), j).toLowerCase(java.util.Locale.ROOT);
                    String key = label.contains("drafted") || label.contains("编写") ? "draftedBy"
                        : label.contains("checked") || label.contains("校核") ? "checkedBy"
                        : label.contains("review") || label.contains("审核") ? "reviewedBy"
                        : label.contains("approved") || label.contains("批准") ? "approvedBy" : null;
                    if (key != null) { data.put(key, get(signatureNames, j)); precedingSignature = key; }
                    else if (label.contains("date") || label.contains("日期"))
                    {
                        String date = date(get(latest, j));
                        if (precedingSignature != null) data.put(precedingSignature.replace("By", "Date"), date);
                        if (!data.containsKey("coverDate") && !date.isEmpty()) data.put("coverDate", date);
                        precedingSignature = null;
                    }
                    else if (label.contains("modification") || label.contains("修改")) data.put("modificationObservation", get(latest, j));
                    else if (label.contains("state") || label.contains("状态")) data.put("state", get(latest, j));
                }
                JSONArray history = readCgnSignatureRows(table, i);
                if (!history.isEmpty())
                {
                    data.putAll(history.getJSONObject(0));
                    data.put("externalSignatureRows", history);
                }
            }
            if (!cnnc && all.contains("DOC.NO"))
                for (List<String> cells : table) for (String cell : cells)
                {
                    if (cell.contains("DOC.NO"))
                    {
                        String code = cell.substring(cell.indexOf("DOC.NO") + 6).trim();
                        if (code.isEmpty() && cells.size() > 2) code = String.join("", cells.subList(1, cells.size())).strip();
                        if (!code.isEmpty()) data.put("engineeringFileCode", code);
                    }
                    if (cell.contains("TITLE")) data.put("planTitle", cell.replaceFirst(".*?TITLE[：:]?", "").trim());
                    var internal = Pattern.compile("内部编码[：:]\\s*(.*?)\\s+Rev[.．]?\\s*(.*)").matcher(cell);
                    if (internal.find()) { data.put("qualityPlanNo", internal.group(1)); data.put("internalFileNo", internal.group(1)); data.put("coverRev", internal.group(2)); }
                }
            if (cnnc)
            {
                JSONArray countersigners = new JSONArray();
                boolean signing = false;
                for (List<String> cells : table)
                {
                    String text = String.join("", cells);
                    if (text.contains("Department") && text.contains("Sign")) { signing = true; continue; }
                    if (text.contains("流水号")) signing = false;
                    if (!signing || cells.size() != 6) continue;
                    for (int j = 0; j < 2; j++) if (!get(cells, j * 3 + 1).isBlank())
                    {
                        JSONObject signer = new JSONObject(); signer.put("deptName", get(cells, j * 3));
                        signer.put("userName", get(cells, j * 3 + 1)); signer.put("handledDate", date(get(cells, j * 3 + 2)));
                        countersigners.add(signer);
                    }
                }
                if (!countersigners.isEmpty()) data.put("countersigners", countersigners);
            }
            int header = -1;
            for (int i = 0; i < table.size(); i++)
            {
                String line = String.join("", table.get(i));
                if (line.contains("序号") && line.contains(cnnc ? "工序名称" : "工序描述")) { header = i; break; }
            }
            if (header >= 0)
            {
                for (int i = header + 1; i < table.size(); i++)
                {
                    List<String> cells = table.get(i);
                    if (cells.size() == 1 && get(cells, 0).matches("[一二三四五六七八九十]+[、．.].*"))
                    {
                        continue;
                    }
                    if (!get(cells, 0).matches("[0-9]+(?:[.．-][0-9]+)*")) continue;
                    int count = (cells.size() - 7) / 2;
                    if (count < 2 || count > 4 || cells.size() != 7 + count * 2)
                        throw new ServiceException("第" + (tables.indexOf(table) + 1) + "张表第" + (i + 1) + "行参与方列无法识别，请使用2至4方的Word表格模板");
                    if (participants != 0 && participants != count) throw new ServiceException("同一计划的参与方列数量不一致");
                    participants = count;
                    JSONObject row = new JSONObject();
                    row.put("no", get(cells, 0)); row.put(cnnc ? "procedure" : "desc", get(cells, 1));
                    row.put(cnnc ? "docNo" : "appDocNo", get(cells, 2));
                    row.put(cnnc ? "docRev" : "appRev", get(cells, 3));
                    if (!cnnc) row.put("operator", get(cells, 4));
                    for (int party = 0; party < count; party++)
                    {
                        row.put(cnnc ? "point" + (char) ('A' + party) : "notificationPoint" + (party + 1),
                                get(cells, (cnnc ? 4 : 5) + party));
                        row.put(cnnc ? "impl" + (char) ('A' + party) : "witness" + List.of("I", "II", "III", "IV").get(party),
                                get(cells, 5 + count + party));
                    }
                    if (cnnc) row.put("operator", get(cells, 4 + count));
                    row.put("recordNo", get(cells, 5 + count * 2));
                    row.put(cnnc ? "remark" : "annotation", get(cells, 6 + count * 2));
                    rows.add(row);
                    if (rows.size() > 5000) throw new ServiceException("每份Word工序不能超过5000条");
                }
            }
            if (cnnc && all.contains("更改内容") && all.contains("更改时间"))
            {
                for (int i = 1; i < table.size(); i++)
                {
                    List<String> cells = table.get(i);
                    if (get(cells, 0).isBlank()) continue;
                    JSONObject row = new JSONObject(); row.put("rev", get(cells, 0)); row.put("date", get(cells, 1));
                    row.put("content", get(cells, 2)); row.put("reason", get(cells, 3)); row.put("person", get(cells, 4)); row.put("remark", get(cells, 5));
                    revisions.add(row);
                }
            }
        }
        if (participants > 0) data.put("participantCount", String.valueOf(participants));
        JSONObject signatures = NuclearQualityPlanWorkflowSignatures.supplierRecords(data, cnnc);
        if (data.getJSONArray("countersigners") != null)
            signatures.put(NuclearQualityPlanWorkflowSignatures.COUNTERSIGN, data.remove("countersigners"));
        data.put(NuclearQualityPlanWorkflowSignatures.RECORDS, signatures);
        JSONArray external = data.getJSONArray("externalSignatureRows");
        if (external != null) for (int i = 0; i < external.size(); i++)
        {
            JSONObject row = external.getJSONObject(i);
            row.put(NuclearQualityPlanWorkflowSignatures.RECORDS, NuclearQualityPlanWorkflowSignatures.supplierRecords(row, cnnc));
        }
        result.put("data", data); result.put(cnnc ? "qualityRows" : "processRows", rows);
        if (cnnc) result.put("revisionRows", revisions);
        result.put("coverOnly", rows.isEmpty()); result.put("total", rows.size());
        return result;
    }

    private static String get(List<String> cells, int index)
    {
        return index >= cells.size() || cells.get(index) == null ? "" : cells.get(index).trim();
    }

    private static JSONArray readCgnSignatureRows(List<List<String>> table, int header)
    {
        JSONArray history = new JSONArray();
        List<String> labels = table.get(header);
        for (int i = 0; i < header; i++)
        {
            List<String> values = table.get(i);
            if (values.size() != labels.size() || !get(values, 0).matches("[A-Za-z0-9][A-Za-z0-9._-]*")) continue;
            List<String> names = i + 1 < header && get(table.get(i + 1), 0).isBlank()
                    && table.get(i + 1).size() == values.size() ? table.get(i + 1) : values;
            JSONObject row = new JSONObject(); row.put("rev", get(values, 0)); row.put("coverRev", get(values, 0));
            String preceding = null;
            for (int j = 1; j < labels.size(); j++)
            {
                String label = get(labels, j).toLowerCase(java.util.Locale.ROOT);
                String key = label.contains("drafted") || label.contains("编写") ? "drafted"
                        : label.contains("checked") || label.contains("校核") ? "checked"
                        : label.contains("review") || label.contains("审核") ? "reviewed"
                        : label.contains("approved") || label.contains("批准") ? "approved" : null;
                if (key != null)
                {
                    row.put(key + "By", get(names, j)); preceding = key;
                    // 新封面同一签名框逐人写日期，不能再用公共批准日期覆盖编写/校核/会签日期。
                    var matcher = Pattern.compile("\\d{4}[-/.年]\\d{1,2}[-/.月]\\d{1,2}日?").matcher(get(values,j));
                    List<String> dates = new ArrayList<>();
                    while (matcher.find()) { String own = date(matcher.group()); if (!own.isBlank()) dates.add(own); }
                    if (!dates.isEmpty()) row.put(key + "Date",String.join("\n",dates));
                }
                else if (label.contains("date") || label.contains("日期"))
                {
                    String date = date(get(values, j));
                    if (preceding != null) row.put(preceding + "Date", date);
                    if (!date.isBlank()) row.putIfAbsent("coverDate", date);
                    preceding = null;
                }
                else if (label.contains("state") || label.contains("状态")) row.put("state", get(values, j));
                else if (label.contains("modification") || label.contains("修改")) row.put("modificationObservation", get(values, j));
            }
            if (labels.size() == 7 || labels.size() == 8)
                for (String key : List.of("drafted","checked","reviewed","approved"))
                    if (!get(values,1).isBlank() && !row.containsKey(key + "Date")) row.put(key + "Date",date(get(values,1)));
            history.add(row);
        }
        return history;
    }

    private static String date(String value)
    {
        var matcher = Pattern.compile("(\\d{4})[-/.年](\\d{1,2})[-/.月](\\d{1,2})日?").matcher(value.replaceAll("\\s", ""));
        if (!matcher.matches()) return "";
        try { return java.time.LocalDate.of(Integer.parseInt(matcher.group(1)), Integer.parseInt(matcher.group(2)), Integer.parseInt(matcher.group(3))).toString(); }
        catch (java.time.DateTimeException exception) { return ""; }
    }
}
