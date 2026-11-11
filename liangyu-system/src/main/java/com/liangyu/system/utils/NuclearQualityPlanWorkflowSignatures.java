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

/** 核电正文与封面共用的实际签字事实；不从表单姓名或模板旧签字猜测办理人。 */
public final class NuclearQualityPlanWorkflowSignatures
{
    public static final String PREPARATION = "PROCESS_PREPARATION";
    public static final String REVIEW = "PROCESS_INTERNAL_REVIEW";
    public static final String APPROVAL = "PROCESS_INTERNAL_APPROVAL";
    public static final String COUNTERSIGN = "QUALITY_COUNTERSIGN";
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

    /** 仅修改响应副本；正文四字段和 Word 使用完全相同的节点关系。 */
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
            data.remove(field.getKey() + "Id");
            if (signers.size() == 1) data.put(field.getKey() + "Id", signers.get(0).userId());
        }
        data.put("coverDate", date(facts.getOrDefault(APPROVAL, List.of()).stream()
                .map(Fact::completedAt).max(Date::compareTo).orElse(null)));
        return form.toJSONString();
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
