package com.liangyu.system.utils;

import com.alibaba.fastjson2.JSON;
import com.alibaba.fastjson2.JSONArray;
import com.alibaba.fastjson2.JSONObject;
import com.liangyu.system.domain.SysWorkflowInstance;
import com.liangyu.system.enums.WorkflowInstanceStatus;
import java.util.Objects;

/** 项目经理只赋予补充字段权限，不作为工作流办理人。 */
public final class WitnessNoticeSupplementSupport
{
    public static final String SECTION = "cust_attend_pm";
    public static final String OPINION = "projectManagerOpinion";
    /** 复用通知型附件协作待办，不参与流程办理和会签计数。 */
    public static final String TASK_ACTION = "attachmentUpload";
    public static final String TASK_REMARK = "见证通知意见及附件补充";

    private WitnessNoticeSupplementSupport() { }

    /** 只读取节点1提交的运行人员，不读取流程配置中的历史补充名单。 */
    public static Long projectManagerUserId(SysWorkflowInstance instance)
    {
        if (instance == null) return null;
        JSONObject snapshot = JSON.parseObject(instance.getConfigSnapshot());
        JSONObject manager = snapshot == null ? null : snapshot.getJSONObject("witnessProjectManager");
        return manager == null ? null : manager.getLong("userId");
    }

    public static boolean containsUser(SysWorkflowInstance instance, Long userId)
    {
        return userId != null && Objects.equals(projectManagerUserId(instance), userId);
    }

    public static boolean isActive(SysWorkflowInstance instance)
    {
        if (instance == null || !Objects.equals(instance.getInstanceStatus(), WorkflowInstanceStatus.RUNNING.getCode()))
            return false;
        JSONArray nodes = nodes(instance);
        Integer index = instance.getCurrentNodeIndex();
        if (nodes == null || index == null || index < 0 || index >= nodes.size()) return false;
        JSONArray sections = nodes.getJSONObject(index).getJSONArray("sectionKeys");
        return sections != null && sections.contains("cust_attend");
    }

    private static JSONArray nodes(SysWorkflowInstance instance)
    {
        JSONObject snapshot = JSON.parseObject(instance.getConfigSnapshot());
        return snapshot == null ? null : snapshot.getJSONArray("nodes");
    }
}
