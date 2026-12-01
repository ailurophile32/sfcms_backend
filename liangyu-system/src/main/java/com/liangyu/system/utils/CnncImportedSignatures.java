package com.liangyu.system.utils;

import com.alibaba.fastjson2.JSONArray;
import com.alibaba.fastjson2.JSONObject;
import com.liangyu.common.core.domain.entity.SysUser;
import com.liangyu.common.exception.ServiceException;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.function.Function;

/** 厂内中核当前版文字签字：导入身份与实际流程事实分开标识，不识别图片或借用历史姓名。 */
public final class CnncImportedSignatures
{
    public static final List<String> NODES = List.of(NuclearQualityPlanWorkflowSignatures.PREPARATION,
            NuclearQualityPlanWorkflowSignatures.REVIEW, NuclearQualityPlanWorkflowSignatures.APPROVAL,
            NuclearQualityPlanWorkflowSignatures.COUNTERSIGN);
    private static final Map<String, String> FIELDS = Map.of(NODES.get(0), "draftedBy", NODES.get(1), "checkedBy",
            NODES.get(2), "approvedBy", NODES.get(3), "reviewedBy");

    private CnncImportedSignatures() { }

    /** 仅从当前版三类姓名格和封面会签区读取文字；getText不包含签字图片。 */
    public static JSONObject read(List<List<List<String>>> tables, String revision)
    {
        JSONObject result = new JSONObject();
        NODES.forEach(node -> result.put(node, new JSONArray()));
        for (var table : tables)
        {
            int header = -1;
            for (int i = 0; i < table.size(); i++)
            {
                String text = String.join("", table.get(i)).replaceAll("\\s", "").toLowerCase(java.util.Locale.ROOT);
                if ((text.contains("drafted") || text.contains("编制"))
                        && (text.contains("approved") || text.contains("批准")) && (text.contains("日期") || text.contains("date"))) { header = i; break; }
            }
            if (header < 0) continue;
            for (int i = 0; i < header; i++)
            {
                var row = table.get(i);
                if (row.size() != 8 || !cell(row, 0).matches("[A-Za-z0-9][A-Za-z0-9._-]*")) continue;
                if (revision != null && !revision.isBlank() && !revision.equals(cell(row, 0))) continue;
                for (int j = 0; j < 3; j++) add(result.getJSONArray(NODES.get(j)), cell(row, 2 + j * 2), cell(row, 3 + j * 2));
                break;
            }
            boolean countersign = false;
            for (var row : table)
            {
                String text = String.join("", row);
                if ((text.contains("Department") || text.contains("部门")) && (text.contains("Sign") || text.contains("签字")))
                { countersign = true; continue; }
                if (text.contains("流水号")) countersign = false;
                if (countersign && row.size() == 6)
                    for (int j = 0; j < 2; j++) add(result.getJSONArray(NODES.get(3)), cell(row, j * 3 + 1), cell(row, j * 3 + 2));
            }
            break;
        }
        return result;
    }

    /** 后端重新解析姓名及日期并批量匹配；客户端ID、匹配原因和来源均不作为权威输入。 */
    public static JSONObject resolve(JSONObject incoming, Function<List<String>, List<SysUser>> lookup)
    {
        JSONObject result = new JSONObject();
        LinkedHashSet<String> names = new LinkedHashSet<>();
        for (String node : NODES)
        {
            JSONArray rows = new JSONArray();
            JSONArray supplied;
            try { supplied = incoming.getJSONArray(node); }
            catch (RuntimeException error) { throw new ServiceException("导入签字人员格式不正确"); }
            if (supplied == null) throw new ServiceException("导入签字人员缺少角色：" + node);
            if (supplied.size() > 200) throw new ServiceException("每类导入签字人员不能超过200人");
            for (int i = 0; i < supplied.size(); i++)
            {
                JSONObject person;
                try { person = supplied.getJSONObject(i); }
                catch (RuntimeException error) { throw new ServiceException("导入签字人员格式不正确"); }
                if (person == null) throw new ServiceException("导入签字人员格式不正确");
                add(rows, person.getString("userName"), person.getString("handledDate"));
            }
            for (Object value : rows)
            {
                String name = ((JSONObject) value).getString("userName");
                if (!name.isBlank()) names.add(name);
            }
            result.put(node, rows);
        }
        List<SysUser> users = names.isEmpty() ? List.of() : lookup.apply(new ArrayList<>(names));
        for (String node : NODES) for (Object value : result.getJSONArray(node))
        {
            JSONObject row = (JSONObject) value;
            String name = row.getString("userName");
            row.put("source", "IMPORT");
            if (name.isBlank()) continue;
            List<SysUser> matches = users.stream().filter(user -> "0".equals(user.getDelFlag()))
                    .filter(user -> name.equals(displayName(user))).toList();
            if (matches.size() == 1) row.put("userId", matches.get(0).getUserId());
            else row.put("matchIssue", matches.isEmpty() ? "NOT_FOUND" : "AMBIGUOUS");
        }
        return result;
    }

    /** 仅替换导入来源或空的节点，已有实际流程签字不允许被再次导入覆盖。 */
    public static void apply(JSONObject data, JSONObject imported)
    {
        JSONObject saved = data.getJSONObject(NuclearQualityPlanWorkflowSignatures.RECORDS);
        if (saved == null) saved = new JSONObject();
        for (String node : NODES)
        {
            JSONArray old = saved.getJSONArray(node);
            if (old == null || old.isEmpty() || isImported(old)) saved.put(node, imported.getJSONArray(node));
        }
        data.put(NuclearQualityPlanWorkflowSignatures.RECORDS, saved);
        display(data);
    }

    /** 从已保存的同一份人员数组派生正文兼容字段；多人ID始终保留在数组中。 */
    public static void display(JSONObject data)
    {
        JSONObject records = data.getJSONObject(NuclearQualityPlanWorkflowSignatures.RECORDS);
        FIELDS.forEach((node, field) -> {
            JSONArray rows = records == null ? null : records.getJSONArray(node);
            if (rows == null) rows = new JSONArray();
            List<JSONObject> people = rows.stream().map(value -> (JSONObject) value).toList();
            data.put(field, String.join("、", people.stream().map(row -> text(row.getString("userName"))).filter(name -> !name.isBlank()).toList()));
            data.put(field.replace("By", "Date"), String.join("、", people.stream().map(row -> text(row.getString("handledDate"))).filter(date -> !date.isBlank()).toList()));
            data.remove(field + "Id");
            if (people.size() == 1 && people.get(0).getLong("userId") != null) data.put(field + "Id", people.get(0).getLong("userId"));
        });
        data.put("coverDate", data.getString("approvedDate"));
    }

    /** 空数组不代表导入身份；旧记录缺少source时按真实流程签字处理。 */
    public static boolean isImported(JSONArray rows)
    {
        return rows != null && !rows.isEmpty() && rows.stream().allMatch(value -> "IMPORT".equals(((JSONObject) value).getString("source")));
    }

    private static void add(JSONArray rows, String names, String date)
    {
        String cleaned = text(names);
        if (cleaned.length() > 500) throw new ServiceException("导入签字姓名不能超过500个字符");
        String validDate = date(date);
        for (String part : cleaned.split("[\\r\\n、,，;；]+", -1))
        {
            String name = part.strip();
            if (name.isEmpty() && validDate.isEmpty()) continue;
            if (!name.isEmpty() && rows.stream().anyMatch(value -> name.equals(((JSONObject) value).getString("userName")))) continue;
            JSONObject row = new JSONObject(); row.put("userName", name);
            if (!validDate.isEmpty()) row.put("handledDate", validDate);
            rows.add(row);
        }
    }

    private static String date(String value)
    {
        String normalized = text(value).replaceAll("[./年]", "-").replace("月", "-").replace("日", "");
        if (!normalized.matches("\\d{4}-\\d{1,2}-\\d{1,2}")) return "";
        try { String[] parts = normalized.split("-"); return LocalDate.of(Integer.parseInt(parts[0]), Integer.parseInt(parts[1]), Integer.parseInt(parts[2])).toString(); }
        catch (RuntimeException error) { return ""; }
    }

    private static String displayName(SysUser user) { return text(user.getNickName()).isBlank() ? text(user.getUserName()) : text(user.getNickName()); }
    private static String text(String value) { return value == null ? "" : value.strip(); }
    private static String cell(List<String> row, int index) { return index < row.size() ? text(row.get(index)) : ""; }
}
