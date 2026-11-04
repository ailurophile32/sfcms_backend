package com.liangyu.system.service.impl;

import com.alibaba.fastjson2.JSON;
import com.alibaba.fastjson2.JSONArray;
import com.alibaba.fastjson2.JSONObject;
import com.liangyu.common.exception.ServiceException;
import com.liangyu.common.utils.StringUtils;
import com.liangyu.system.domain.SysWorkflowConfig;
import com.liangyu.system.enums.WorkflowTaskStatus;
import com.liangyu.system.mapper.SysWorkflowConfigMapper;
import com.liangyu.system.mapper.SysWorkflowTaskMapper;
import java.util.Set;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

/** 检查用户是否仍被启用流程配置引用，防止配置中的失效用户ID。 */
@Service
public class SysWorkflowReferenceService
{
    private static final String STATUS_ENABLED = "0";
    private static final int RECORD_TYPE_TASK = 0;
    private static final Set<String> USER_KEYS = Set.of("userId", "staffIds", "operatorUserIds", "ccTargetIds");

    @Autowired
    private SysWorkflowConfigMapper workflowConfigMapper;

    @Autowired
    private SysWorkflowTaskMapper workflowTaskMapper;

    public void checkUserChangeAllowed(Long userId, String action)
    {
        // 仅删除、停用、失活等会让用户ID失效的操作需要阻断，组织调整不在此处理。
        String flowName = findReferencedFlowName(userId);
        if (StringUtils.isNotEmpty(flowName))
        {
            throw new ServiceException("用户已被启用流程【" + flowName + "】引用，请先调整流程");
        }
        if (hasPendingWorkflowTask(userId))
        {
            throw new ServiceException("用户存在未处理流程待办，请先处理或转办待办后再" + safeAction(action));
        }
    }

    public boolean isUserReferenced(Long userId)
    {
        return StringUtils.isNotEmpty(findReferencedFlowName(userId));
    }

    private boolean hasPendingWorkflowTask(Long userId)
    {
        if (userId == null)
        {
            return false;
        }
        return workflowTaskMapper.existsAnyPendingWorkflowAssignee(
                userId, RECORD_TYPE_TASK, WorkflowTaskStatus.PENDING.getCode());
    }

    private String safeAction(String action)
    {
        return StringUtils.isEmpty(action) ? "操作" : action;
    }

    private String findReferencedFlowName(Long id)
    {
        if (id == null)
        {
            return null;
        }
        // ponytail: only enabled editable configs block user invalidation; running instances keep their snapshots.
        SysWorkflowConfig configQuery = new SysWorkflowConfig();
        configQuery.setStatus(STATUS_ENABLED);
        for (SysWorkflowConfig config : workflowConfigMapper.selectWorkflowConfigList(configQuery))
        {
            JSONObject references = parse(config.getConfigJson());
            if (references != null && com.liangyu.system.enums.BusinessFormKey.QUALITY_RELEASE.code().equals(config.getFormKey()))
            {
                // 新放行的五个节点不再消费配置办理人；抄送、管理员及旧实例待办仍按原规则保护。
                JSONArray nodes = references.getJSONArray("nodes");
                if (nodes != null) for (int i = 0; i < nodes.size(); i++)
                {
                    JSONObject node = nodes.getJSONObject(i);
                    if (!QualityReleaseOwnerPolicy.specialNode(node)) continue;
                    for (String key : Set.of("operatorConfigs", "assignees", "operatorUserIds", "staffIds", "operatorRules", "operatorUsers"))
                        node.remove(key);
                }
            }
            if (hasId(references, USER_KEYS, id))
            {
                return StringUtils.isEmpty(config.getFlowName()) ? "流程配置" : config.getFlowName();
            }
        }
        return null;
    }

    private JSONObject parse(String json)
    {
        if (StringUtils.isEmpty(json))
        {
            return null;
        }
        try
        {
            return JSON.parseObject(json);
        }
        catch (Exception e)
        {
            return null;
        }
    }

    private boolean hasId(Object value, Set<String> keys, Long id)
    {
        // 递归读取 JSON 中所有办理人/抄送人ID字段，不使用姓名兼容匹配。
        if (value instanceof JSONObject)
        {
            JSONObject object = (JSONObject) value;
            for (String key : object.keySet())
            {
                Object child = object.get(key);
                if ((keys.contains(key) && containsId(child, id)) || hasId(child, keys, id))
                {
                    return true;
                }
            }
        }
        if (value instanceof JSONArray)
        {
            JSONArray array = (JSONArray) value;
            for (int i = 0; i < array.size(); i++)
            {
                if (hasId(array.get(i), keys, id))
                {
                    return true;
                }
            }
        }
        return false;
    }

    private boolean containsId(Object value, Long id)
    {
        if (value instanceof Number)
        {
            return id.longValue() == ((Number) value).longValue();
        }
        if (value instanceof String)
        {
            return String.valueOf(id).equals(((String) value).trim());
        }
        if (value instanceof JSONArray)
        {
            JSONArray array = (JSONArray) value;
            for (int i = 0; i < array.size(); i++)
            {
                if (containsId(array.get(i), id))
                {
                    return true;
                }
            }
        }
        return false;
    }

}
