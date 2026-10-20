package com.liangyu.system.utils;

import com.alibaba.fastjson2.JSON;
import com.alibaba.fastjson2.JSONArray;
import com.alibaba.fastjson2.JSONException;
import com.alibaba.fastjson2.JSONObject;
import com.liangyu.system.domain.SysWorkflowInstance;
import com.liangyu.system.domain.SysWorkflowTask;
import com.liangyu.system.enums.WorkflowSignMode;
import com.liangyu.system.enums.WorkflowTaskRecordType;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** 按实例冻结节点修正历史轮次的展示模式，隔离协填和抄送任务的个人模式。 */
public final class WorkflowHistoryRoundSupport
{
    private WorkflowHistoryRoundSupport()
    {
    }

    /**
     * 为已分组的历史轮次填充会签模式；冻结配置缺失时回退真实办理任务。
     * 输入包含完整任务历史，输出仅更新轮次 signMode，不修改任务、顺序、状态或日志。
     */
    public static void applySignModes(Collection<JSONObject> rounds, SysWorkflowInstance instance,
            List<SysWorkflowTask> tasks)
    {
        JSONArray nodes = snapshotNodes(instance);
        Map<Integer, Integer> handlerModes = new HashMap<>();
        if (tasks != null)
        {
            for (SysWorkflowTask task : tasks)
            {
                if (task != null && Integer.valueOf(WorkflowTaskRecordType.TASK.getCode()).equals(task.getRecordType())
                        && WorkflowSignMode.isValid(task.getSignMode()))
                {
                    handlerModes.putIfAbsent(task.getNodeRound(), task.getSignMode());
                }
            }
        }
        for (JSONObject round : rounds)
        {
            Integer mode = snapshotSignMode(nodes, round);
            if (mode == null) mode = handlerModes.get(round.getInteger("nodeRound"));
            if (mode != null) round.put("signMode", mode);
        }
    }

    /** 旧实例缺失或损坏的快照不应阻断历史查询，仍可使用真实办理任务的模式。 */
    private static JSONArray snapshotNodes(SysWorkflowInstance instance)
    {
        if (instance == null || instance.getConfigSnapshot() == null) return new JSONArray();
        try
        {
            JSONObject snapshot = JSON.parseObject(instance.getConfigSnapshot());
            JSONArray nodes = snapshot == null ? null : snapshot.getJSONArray("nodes");
            return nodes == null ? new JSONArray() : nodes;
        }
        catch (JSONException ignored)
        {
            return new JSONArray();
        }
    }

    /** 历史节点以稳定编码匹配；仅缺少编码的旧记录按索引查找，避免套用其它节点模式。 */
    private static Integer snapshotSignMode(JSONArray nodes, JSONObject round)
    {
        String nodeCode = round.getString("nodeCode");
        if (nodeCode != null && !nodeCode.isBlank())
        {
            for (int i = 0; i < nodes.size(); i++)
            {
                JSONObject node = nodes.getJSONObject(i);
                if (node != null && nodeCode.equals(node.getString("nodeCode"))) return validMode(node);
            }
            return null;
        }
        Integer index = round.getInteger("nodeIndex");
        return index != null && index >= 0 && index < nodes.size() ? validMode(nodes.getJSONObject(index)) : null;
    }

    private static Integer validMode(JSONObject node)
    {
        Integer mode = node == null ? null : node.getInteger("signMode");
        return WorkflowSignMode.isValid(mode) ? mode : null;
    }
}
