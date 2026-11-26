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
    public static final String MODE_KEY = "projectManagerInviteMode";
    public static final String MANUAL = "manual";

    private WitnessNoticeSupplementSupport() { }

    /** 只读取实际运行指派，不读取流程配置中的历史补充名单。 */
    public static Long projectManagerUserId(SysWorkflowInstance instance)
    {
        if (instance == null) return null;
        JSONObject snapshot = JSON.parseObject(instance.getConfigSnapshot());
        JSONObject manager = snapshot == null ? null : snapshot.getJSONObject("witnessProjectManager");
        return manager == null ? null : manager.getLong("userId");
    }

    public static boolean containsUser(SysWorkflowInstance instance, Long userId)
    {
        JSONObject manager = invitation(instance);
        return userId != null && Objects.equals(projectManagerUserId(instance), userId)
                && (!isManual(instance) || Boolean.TRUE.equals(manager.getBoolean("invited")));
    }

    public static JSONObject invitation(SysWorkflowInstance instance)
    {
        JSONObject snapshot = instance == null ? null : JSON.parseObject(instance.getConfigSnapshot());
        JSONObject manager = snapshot == null ? null : snapshot.getJSONObject("witnessProjectManager");
        return manager == null ? new JSONObject() : manager;
    }

    public static boolean isManual(SysWorkflowInstance instance)
    {
        return MANUAL.equals(invitation(instance).getString("mode"));
    }

    public static boolean isManual(String formJson)
    {
        JSONObject form = formJson == null || formJson.isBlank() ? null : JSON.parseObject(formJson);
        return form != null && MANUAL.equals(form.getString(MODE_KEY));
    }

    public static boolean isInvited(SysWorkflowInstance instance)
    {
        JSONObject manager = invitation(instance);
        return isActive(instance) && Boolean.TRUE.equals(manager.getBoolean("invited"))
                && Objects.equals(manager.getInteger("nodeRound"), instance.getCurrentNodeRound());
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
