package com.liangyu.system.utils;

import com.alibaba.fastjson2.JSONArray;
import com.alibaba.fastjson2.JSONObject;
import com.liangyu.system.enums.WorkflowAction;
import com.liangyu.system.enums.WorkflowNodeType;

/** 流程节点动作规则，供运行时执行校验和业务按钮回显共用。 */
public final class WorkflowNodeActions
{
    private WorkflowNodeActions()
    {
    }

    /** 只按快照 actions 授予驳回；首节点、结束节点和无有效上一节点时一律禁止。 */
    public static boolean canReject(JSONArray nodes, int nodeIndex)
    {
        if (nodes == null || nodeIndex <= 0 || nodeIndex >= nodes.size()) return false;
        JSONObject node = nodes.getJSONObject(nodeIndex);
        JSONObject previous = nodes.getJSONObject(nodeIndex - 1);
        if (node == null || previous == null) return false;
        // 历史快照的节点类型不完整时不授予动作，避免按钮查询因无效配置直接报错。
        try
        {
            if (WorkflowNodeType.END == WorkflowNodeType.fromValue(node.get("type"))
                    || WorkflowNodeType.END == WorkflowNodeType.fromValue(previous.get("type"))) return false;
        }
        catch (IllegalArgumentException exception)
        {
            return false;
        }
        JSONArray actions = node.getJSONArray("actions");
        return actions != null && actions.contains(WorkflowAction.REJECT.getCode());
    }
}
