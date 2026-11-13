package com.liangyu.system.utils;

import com.alibaba.fastjson2.JSON;
import com.alibaba.fastjson2.JSONArray;
import com.alibaba.fastjson2.JSONObject;
import com.liangyu.system.domain.SysWorkflowInstance;
import com.liangyu.system.enums.WorkflowInstanceStatus;
import java.util.Objects;

/** 补充名单只赋予字段权限，不作为工作流办理人。 */
public final class WitnessNoticeSupplementSupport
{
    public static final String SECTION = "cust_attend_pm";
    public static final String OPINION = "projectManagerOpinion";
    /** 复用通知型附件协作待办，不参与流程办理和会签计数。 */
    public static final String TASK_ACTION = "attachmentUpload";
    public static final String TASK_REMARK = "见证通知意见及附件补充";

    private WitnessNoticeSupplementSupport() { }

    public static boolean containsUser(JSONArray nodes, Long userId)
    {
        if (nodes == null || userId == null) return false;
        for (int i = 0; i < nodes.size(); i++)
        {
            JSONObject node = nodes.getJSONObject(i);
            if (node != null && node.getJSONArray("sectionKeys") != null
                    && node.getJSONArray("sectionKeys").contains("cust_attend"))
            {
                JSONArray ids = node.getJSONArray("supplementUserIds");
                if (ids != null && ids.stream().anyMatch(id -> Objects.equals(String.valueOf(userId), String.valueOf(id))))
                    return true;
            }
        }
        return false;
    }

    public static boolean containsUser(SysWorkflowInstance instance, Long userId)
    {
        return instance != null && containsUser(nodes(instance), userId);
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
