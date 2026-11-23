package com.liangyu.system.utils;

import com.alibaba.fastjson2.JSON;
import com.alibaba.fastjson2.JSONArray;
import com.alibaba.fastjson2.JSONObject;
import com.liangyu.system.domain.SysWorkflowInstance;
import com.liangyu.system.domain.SysWorkflowLog;
import com.liangyu.system.domain.SysWorkflowTask;
import com.liangyu.system.enums.WorkflowLogEventType;
import com.liangyu.system.enums.WorkflowLogResultType;
import com.liangyu.system.enums.WorkflowTaskStatus;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.Date;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.function.Function;
import com.liangyu.common.core.domain.entity.SysUser;

/** 核电正文与封面共用的实际签字事实；不从表单姓名或模板旧签字猜测办理人。 */
public final class NuclearQualityPlanWorkflowSignatures
{
    public static final String PREPARATION = "PROCESS_PREPARATION";
    public static final String REVIEW = "PROCESS_INTERNAL_REVIEW";
    public static final String APPROVAL = "PROCESS_INTERNAL_APPROVAL";
    public static final String COUNTERSIGN = "QUALITY_COUNTERSIGN";
    public static final String RECORDS = "workflowSignatures";
    private static final Map<String, String> COVER_FIELDS = Map.of(
            "draftedBy", PREPARATION, "checkedBy", REVIEW, "reviewedBy", COUNTERSIGN, "approvedBy", APPROVAL);
    private static final ZoneId ZONE = ZoneId.of("Asia/Shanghai");

    private NuclearQualityPlanWorkflowSignatures() { }

    public record Fact(Long userId, String name, Date completedAt, Integer round) { }

    /** 按日志时间回放反向动作，清除目标及其后节点的旧签字，再收集有效轮次的真实已办任务。 */
    public static Map<String, List<Fact>> resolve(SysWorkflowInstance instance, List<SysWorkflowTask> tasks,
            List<SysWorkflowLog> logs)
    {
        Map<String, List<Fact>> result = new LinkedHashMap<>();
        if (instance == null || logs == null) return result;
        Map<String, Integer> indexes = new LinkedHashMap<>();
        JSONObject snapshot = JSON.parseObject(instance.getConfigSnapshot() == null ? "{}" : instance.getConfigSnapshot());
        JSONArray nodes = snapshot.getJSONArray("nodes");
        if (nodes != null) for (int i = 0; i < nodes.size(); i++) indexes.put(nodes.getJSONObject(i).getString("nodeCode"), i);
        for (SysWorkflowLog log : logs) if (log.getNodeCode() != null && log.getNodeIndex() != null)
            indexes.putIfAbsent(log.getNodeCode(), log.getNodeIndex());
        Map<Long, SysWorkflowTask> taskById = new LinkedHashMap<>();
        if (tasks != null) for (SysWorkflowTask task : tasks) if (task.getTaskId() != null) taskById.put(task.getTaskId(), task);
        List<SysWorkflowLog> sorted = logs.stream()
                .filter(log -> (log.getDelFlag() == null || "0".equals(log.getDelFlag())) && Objects.equals(log.getRecordType(), 0))
                .sorted(Comparator.comparing(SysWorkflowLog::getOperateTime, Comparator.nullsFirst(Comparator.naturalOrder()))
                        .thenComparing(SysWorkflowLog::getLogId, Comparator.nullsFirst(Comparator.naturalOrder())))
                .toList();
        for (SysWorkflowLog log : sorted)
        {
            if (isEvent(log, WorkflowLogEventType.REJECT) || isEvent(log, WorkflowLogEventType.WITHDRAW)
                    || isEvent(log, WorkflowLogEventType.ROLLBACK))
            {
                Integer target = indexes.get(log.getToNodeCode());
                result.keySet().removeIf(code -> target == null || indexes.getOrDefault(code, Integer.MAX_VALUE) >= target);
                continue;
            }
            if (!COVER_FIELDS.containsValue(log.getNodeCode()) || !Objects.equals(log.getOperatorType(), 0)
                    || log.getOperatorUserId() == null || log.getOperateTime() == null
                    || !(isEvent(log, WorkflowLogEventType.SUBMIT) || isEvent(log, WorkflowLogEventType.APPROVE))
                    || !(isResult(log, WorkflowLogResultType.HANDLED) || isResult(log, WorkflowLogResultType.ADVANCED)
                         || isResult(log, WorkflowLogResultType.COMPLETED))) continue;
            if (log.getTaskId() != null)
            {
                SysWorkflowTask task = taskById.get(log.getTaskId());
                if (task == null || !Objects.equals(task.getRecordType(), 0)
                        || !Objects.equals(task.getTaskStatus(), WorkflowTaskStatus.DONE.getCode())
                        || !Objects.equals(task.getNodeCode(), log.getNodeCode())
                        || !Objects.equals(task.getNodeRound(), log.getNodeRound())
                        || !Objects.equals(task.getAssigneeUserId(), log.getOperatorUserId())) continue;
            }
            List<Fact> facts = result.computeIfAbsent(log.getNodeCode(), key -> new ArrayList<>());
            if (!facts.isEmpty() && !Objects.equals(facts.get(0).round(), log.getNodeRound())) facts.clear();
            facts.removeIf(fact -> Objects.equals(fact.userId(), log.getOperatorUserId()));
            facts.add(new Fact(log.getOperatorUserId(), log.getOperatorUserName(), log.getOperateTime(), log.getNodeRound()));
        }
        return result;
    }

    /** 兼容正文四个姓名及日期字段，与持久化节点明细保持同一映射。 */
    public static String displayForm(String formJson, Map<String, List<Fact>> facts)
    {
        JSONObject form = JSON.parseObject(formJson == null || formJson.isBlank() ? "{}" : formJson);
        JSONObject data = form.getJSONObject("data");
        if (data == null) { data = new JSONObject(); form.put("data", data); }
        for (var field : COVER_FIELDS.entrySet())
        {
            List<Fact> signers = facts.getOrDefault(field.getValue(), List.of());
            data.put(field.getKey(), String.join("、", signers.stream().map(Fact::name)
                    .filter(name -> name != null && !name.isBlank()).toList()));
            data.put(field.getKey().replace("By", "Date"), String.join("、", signers.stream()
                    .map(fact -> date(fact.completedAt())).toList()));
            data.remove(field.getKey() + "Id");
            if (signers.size() == 1) data.put(field.getKey() + "Id", signers.get(0).userId());
        }
        data.put("coverDate", date(facts.getOrDefault(APPROVAL, List.of()).stream()
                .map(Fact::completedAt).max(Date::compareTo).orElse(null)));
        return form.toJSONString();
    }

    /** 在流程动作事务内持久化；导出不再查询流程来补充人员或日期。部门、姓名保留办理时快照。 */
    public static String persistForm(String formJson, Map<String, List<Fact>> facts, Function<Long, SysUser> users)
    {
        JSONObject form = JSON.parseObject(displayForm(formJson, facts));
        JSONObject data = form.getJSONObject("data");
        JSONObject oldData = JSON.parseObject(formJson == null || formJson.isBlank() ? "{}" : formJson).getJSONObject("data");
        JSONObject previous = oldData == null ? null : oldData.getJSONObject(RECORDS);
        JSONObject records = new JSONObject();
        for (String code : List.of(PREPARATION, REVIEW, APPROVAL, COUNTERSIGN))
        {
            JSONArray rows = new JSONArray();
            for (Fact fact : facts.getOrDefault(code, List.of()))
            {
                JSONObject row = null;
                JSONArray old = previous == null ? null : previous.getJSONArray(code);
                if (old != null) for (int i = 0; i < old.size(); i++)
                    if (Objects.equals(old.getJSONObject(i).getLong("userId"), fact.userId())
                            && Objects.equals(old.getJSONObject(i).getString("handledAt"), String.valueOf(fact.completedAt().getTime())))
                        row = new JSONObject(old.getJSONObject(i));
                if (row == null)
                {
                    SysUser user = users.apply(fact.userId());
                    row = new JSONObject();
                    row.put("userId", fact.userId()); row.put("userName", fact.name());
                    row.put("deptId", user == null ? null : user.getDeptId());
                    row.put("deptName", user == null || user.getDept() == null ? "" : user.getDept().getDeptName());
                    row.put("handledDate", date(fact.completedAt()));
                    row.put("handledAt", String.valueOf(fact.completedAt().getTime()));
                }
                rows.add(row);
            }
            records.put(code, rows);
        }
        data.put(RECORDS, records);
        // 历史节点不随用户后来改名漂移，页面兼容字段也采用同一份已保存姓名。
        COVER_FIELDS.forEach((field, code) -> data.put(field, String.join("、", records.getJSONArray(code).stream()
                .map(value -> ((JSONObject) value).getString("userName")).filter(Objects::nonNull).toList())));
        return form.toJSONString();
    }

    /** 供方旧字段转为相同节点数组；中核审核是节点3，而不是广核的节点5。 */
    public static JSONObject supplierRecords(JSONObject data, boolean cnnc)
    {
        JSONObject saved = data.getJSONObject(RECORDS);
        JSONObject records = saved == null ? new JSONObject() : new JSONObject(saved);
        String[] nodes = {PREPARATION, REVIEW, APPROVAL, COUNTERSIGN};
        String[] fields = {"drafted", cnnc ? "reviewed" : "checked", "approved", cnnc ? "qc" : "reviewed"};
        for (int i = 0; i < nodes.length; i++)
        {
            if (records.containsKey(nodes[i])) continue;
            JSONArray rows = new JSONArray();
            String name = data.getString(fields[i] + "By");
            String date = data.getString(fields[i] + "Date");
            if (APPROVAL.equals(nodes[i]) && (date == null || date.isBlank())) date = data.getString("coverDate");
            if ((name != null && !name.isBlank()) || (date != null && !date.isBlank()))
            {
                String[] names = name == null || name.isBlank() ? new String[]{""} : name.split("[\\r\\n、]+");
                String[] dates = date == null ? new String[]{""} : date.split("[\\r\\n、]+", -1);
                for (int j = 0; j < names.length; j++)
                {
                    JSONObject row = new JSONObject(); row.put("userName", names[j].strip());
                    row.put("handledDate", supplierDate(dates.length == 1 ? dates[0] : j < dates.length ? dates[j] : "")); rows.add(row);
                }
            }
            records.put(nodes[i], rows);
        }
        return records;
    }

    private static String supplierDate(String value)
    {
        if (value == null || value.isBlank()) return "";
        var match = java.util.regex.Pattern.compile("(\\d{4})[-/.年](\\d{1,2})[-/.月](\\d{1,2})日?").matcher(value.strip());
        if (!match.matches()) return "";
        try { return java.time.LocalDate.of(Integer.parseInt(match.group(1)), Integer.parseInt(match.group(2)), Integer.parseInt(match.group(3))).toString(); }
        catch (java.time.DateTimeException invalid) { return ""; }
    }

    public static String date(Date value)
    {
        return value == null ? "" : value.toInstant().atZone(ZONE).toLocalDate().format(DateTimeFormatter.ISO_LOCAL_DATE);
    }

    private static boolean isEvent(SysWorkflowLog log, WorkflowLogEventType event)
    {
        return Objects.equals(log.getEventType(), event.getCode());
    }

    private static boolean isResult(SysWorkflowLog log, WorkflowLogResultType result)
    {
        return Objects.equals(log.getResultType(), result.getCode());
    }
}
