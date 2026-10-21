package com.liangyu.system.service.impl;

import com.alibaba.fastjson2.JSON;
import com.alibaba.fastjson2.JSONArray;
import com.alibaba.fastjson2.JSONObject;
import com.liangyu.common.core.domain.entity.SysRole;
import com.liangyu.common.exception.ServiceException;
import com.liangyu.common.utils.StringUtils;
import com.liangyu.system.enums.BusinessFormKey;
import com.liangyu.system.mapper.SysRoleMapper;
import java.util.LinkedHashMap;
import java.util.Map;
import org.springframework.stereotype.Component;

/**
 * 统一补齐并校验流程配置中的稳定角色 ID，避免保存、手工发布和自动发布使用不同规则。
 */
@Component
public class WorkflowRoleReferenceValidator
{
    private static final String STATUS_ENABLED = "0";
    private static final String DEL_FLAG_NORMAL = "0";
    private static final Map<String, String> QUALITY_RELEASE_NODE_ROLE_KEYS = Map.ofEntries(
            Map.entry("LOGISTICS_START", "workflow_logistics_dept"),
            Map.entry("RELEASE_PREPARATION", "workflow_supervision_specialist"),
            Map.entry("EXTERNAL_INSPECTION", "workflow_external_inspection"),
            Map.entry("PROJECT_MANAGER_APPROVAL", "workflow_project_manager"),
            Map.entry("SUPERVISION_SPECIALIST_APPROVAL", "workflow_supervision_specialist"),
            Map.entry("MONITOR_PREPARATION", "workflow_supervision_specialist"),
            Map.entry("MONITOR_RETURN", "workflow_external_inspection"),
            Map.entry("MONITOR_CONFIRMATION", "workflow_project_manager"),
            Map.entry("MONITOR_APPROVAL", "workflow_supervision_specialist"),
            Map.entry("COMPLETED", "workflow_system"));

    private final SysRoleMapper roleMapper;

    public WorkflowRoleReferenceValidator(SysRoleMapper roleMapper)
    {
        this.roleMapper = roleMapper;
    }

    /** 只补空值；已有但错误的角色 ID 留给校验阶段明确阻断。 */
    public String completeRequiredRoleIds(String configJson, Integer formKey)
    {
        if (!BusinessFormKey.QUALITY_RELEASE.code().equals(formKey) || StringUtils.isEmpty(configJson))
        {
            return configJson;
        }
        JSONObject config = parseConfig(configJson);
        JSONArray nodes = config.getJSONArray("nodes");
        if (nodes == null)
        {
            return configJson;
        }
        Map<String, SysRole> rolesByKey = new LinkedHashMap<>();
        for (int i = 0; i < nodes.size(); i++)
        {
            JSONObject node = nodes.getJSONObject(i);
            String roleKey = QUALITY_RELEASE_NODE_ROLE_KEYS.get(nodeCode(node));
            if (roleKey == null)
            {
                continue;
            }
            SysRole role = rolesByKey.computeIfAbsent(roleKey, this::requireEnabledRoleByKey);
            if (node.get("roleId") == null)
            {
                node.put("roleId", role.getRoleId());
            }
            JSONObject operatorConfig = activeOperatorConfig(node);
            if (operatorConfig != node && operatorConfig.get("roleId") == null
                    && role.getRoleName().equals(trim(operatorConfig.getString("role"))))
            {
                operatorConfig.put("roleId", role.getRoleId());
            }
        }
        return JSON.toJSONString(config);
    }

    /** 校验全部显式角色引用；质量监装放行还强制校验固定节点和角色筛选规则。 */
    public void validateRoleReferences(String configJson, Integer formKey)
    {
        JSONObject config = parseConfig(configJson);
        JSONArray nodes = config.getJSONArray("nodes");
        if (nodes == null)
        {
            return;
        }
        boolean qualityRelease = BusinessFormKey.QUALITY_RELEASE.code().equals(formKey);
        Map<Long, SysRole> rolesById = new LinkedHashMap<>();
        Map<String, SysRole> rolesByKey = new LinkedHashMap<>();
        for (int i = 0; i < nodes.size(); i++)
        {
            JSONObject node = nodes.getJSONObject(i);
            String nodeName = StringUtils.defaultIfEmpty(trim(node.getString("name")), "第" + (i + 1) + "个节点");
            String expectedRoleKey = qualityRelease ? QUALITY_RELEASE_NODE_ROLE_KEYS.get(nodeCode(node)) : null;
            validateRoleReference(node, "流程节点「" + nodeName + "」", expectedRoleKey != null,
                    expectedRoleKey, rolesById, rolesByKey);
            validateRules(node, nodeName, qualityRelease, rolesById, rolesByKey);
            JSONObject operatorConfigs = node.getJSONObject("operatorConfigs");
            if (operatorConfigs == null)
            {
                continue;
            }
            for (String strategy : operatorConfigs.keySet())
            {
                JSONObject operatorConfig = operatorConfigs.getJSONObject(strategy);
                if (operatorConfig == null)
                {
                    continue;
                }
                boolean roleRequired = qualityRelease && !StringUtils.isEmpty(trim(operatorConfig.getString("role")));
                validateRoleReference(operatorConfig, "流程节点「" + nodeName + "」的办理人配置",
                        roleRequired, null, rolesById, rolesByKey);
                validateRules(operatorConfig, nodeName, qualityRelease, rolesById, rolesByKey);
            }
        }
    }

    private void validateRules(JSONObject owner, String nodeName, boolean qualityRelease,
            Map<Long, SysRole> rolesById, Map<String, SysRole> rolesByKey)
    {
        JSONArray rules = owner.getJSONArray("operatorRules");
        if (rules == null)
        {
            return;
        }
        for (int i = 0; i < rules.size(); i++)
        {
            JSONObject rule = rules.getJSONObject(i);
            boolean roleRequired = qualityRelease && !StringUtils.isEmpty(trim(rule.getString("role")));
            validateRoleReference(rule, "流程节点「" + nodeName + "」第" + (i + 1) + "条办理人规则",
                    roleRequired, null, rolesById, rolesByKey);
        }
    }

    private void validateRoleReference(JSONObject source, String location, boolean required, String expectedRoleKey,
            Map<Long, SysRole> rolesById, Map<String, SysRole> rolesByKey)
    {
        Long roleId = positiveLong(source.get("roleId"));
        if (roleId == null)
        {
            if (required)
            {
                throw new ServiceException(location + "缺少有效roleId");
            }
            return;
        }
        SysRole role = rolesById.computeIfAbsent(roleId, this::requireEnabledRoleById);
        if (expectedRoleKey != null)
        {
            SysRole expected = rolesByKey.computeIfAbsent(expectedRoleKey, this::requireEnabledRoleByKey);
            if (!expected.getRoleId().equals(roleId))
            {
                throw new ServiceException(location + "的roleId与角色" + expected.getRoleName() + "不一致");
            }
        }
        String roleName = trim(source.getString("role"));
        if (!StringUtils.isEmpty(roleName) && !roleName.equals(role.getRoleName()))
        {
            throw new ServiceException(location + "的角色名称与roleId不一致");
        }
    }

    private SysRole requireEnabledRoleById(Long roleId)
    {
        SysRole role = roleMapper.selectRoleById(roleId);
        if (!isEnabled(role))
        {
            throw new ServiceException("流程配置引用的roleId " + roleId + "不存在、已删除或已停用");
        }
        return role;
    }

    private SysRole requireEnabledRoleByKey(String roleKey)
    {
        SysRole role = roleMapper.checkRoleKeyUnique(roleKey);
        if (!isEnabled(role))
        {
            throw new ServiceException("流程配置所需角色" + roleKey + "不存在、已删除或已停用");
        }
        return role;
    }

    private boolean isEnabled(SysRole role)
    {
        return role != null && role.getRoleId() != null && STATUS_ENABLED.equals(role.getStatus())
                && DEL_FLAG_NORMAL.equals(role.getDelFlag());
    }

    private JSONObject activeOperatorConfig(JSONObject node)
    {
        String strategy = trim(node.getString("operatorStrategy"));
        JSONObject configs = node.getJSONObject("operatorConfigs");
        JSONObject config = configs == null || StringUtils.isEmpty(strategy) ? null : configs.getJSONObject(strategy);
        return config == null ? node : config;
    }

    private JSONObject parseConfig(String configJson)
    {
        try
        {
            return JSON.parseObject(configJson);
        }
        catch (Exception e)
        {
            throw new ServiceException("流程配置格式不正确");
        }
    }

    private Long positiveLong(Object value)
    {
        if (value == null)
        {
            return null;
        }
        try
        {
            Long number = value instanceof Number ? ((Number) value).longValue()
                    : Long.valueOf(String.valueOf(value).trim());
            return number != null && number > 0 ? number : null;
        }
        catch (NumberFormatException e)
        {
            return null;
        }
    }

    private String nodeCode(JSONObject node)
    {
        return trim(node.getString("nodeCode")).toUpperCase();
    }

    private String trim(String value)
    {
        return value == null ? "" : value.trim();
    }
}
