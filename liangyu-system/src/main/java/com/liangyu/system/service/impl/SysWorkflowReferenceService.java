package com.liangyu.system.service.impl;

import com.alibaba.fastjson2.JSON;
import com.alibaba.fastjson2.JSONArray;
import com.alibaba.fastjson2.JSONObject;
import com.liangyu.common.exception.ServiceException;
import com.liangyu.common.utils.StringUtils;
import com.liangyu.system.domain.SysWorkflowConfig;
import com.liangyu.system.domain.SysWorkflowInstance;
import com.liangyu.system.mapper.SysWorkflowConfigMapper;
import com.liangyu.system.mapper.SysWorkflowInstanceMapper;
import java.util.Set;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

@Service
public class SysWorkflowReferenceService
{
    private static final String STATUS_ENABLED = "0";
    private static final int INSTANCE_RUNNING = 0;
    private static final Set<String> USER_KEYS = Set.of("userId", "staffIds", "operatorUserIds");

    @Autowired
    private SysWorkflowConfigMapper workflowConfigMapper;

    @Autowired
    private SysWorkflowInstanceMapper workflowInstanceMapper;

    public void checkUserChangeAllowed(Long userId, String action)
    {
        if (isUserReferenced(userId))
        {
            throw new ServiceException("用户已被启用流程配置或运行中流程引用，请先调整流程或转办后再" + action);
        }
    }

    public boolean isUserReferenced(Long userId)
    {
        return isReferenced(userId);
    }

    private boolean isReferenced(Long id)
    {
        if (id == null)
        {
            return false;
        }
        // ponytail: JSON scan is enough for today's workflow volume; add a ref table if this becomes hot.
        SysWorkflowConfig configQuery = new SysWorkflowConfig();
        configQuery.setStatus(STATUS_ENABLED);
        for (SysWorkflowConfig config : workflowConfigMapper.selectWorkflowConfigList(configQuery))
        {
            if (hasId(parse(config.getConfigJson()), USER_KEYS, id))
            {
                return true;
            }
        }

        SysWorkflowInstance instanceQuery = new SysWorkflowInstance();
        instanceQuery.setInstanceStatus(INSTANCE_RUNNING);
        for (SysWorkflowInstance instance : workflowInstanceMapper.selectWorkflowInstanceList(instanceQuery))
        {
            if (containsDelimitedId(instance.getCurrentAssignee(), id)
                    || hasId(parse(instance.getConfigSnapshot()), USER_KEYS, id))
            {
                return true;
            }
        }
        return false;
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

    private boolean containsDelimitedId(String text, Long id)
    {
        if (StringUtils.isEmpty(text))
        {
            return false;
        }
        String needle = String.valueOf(id);
        for (String item : text.split(","))
        {
            if (needle.equals(item.trim()))
            {
                return true;
            }
        }
        return false;
    }
}
