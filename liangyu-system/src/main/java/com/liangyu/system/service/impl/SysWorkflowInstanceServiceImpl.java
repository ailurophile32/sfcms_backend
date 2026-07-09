package com.liangyu.system.service.impl;

import com.alibaba.fastjson2.JSON;
import com.alibaba.fastjson2.JSONArray;
import com.alibaba.fastjson2.JSONObject;
import com.liangyu.common.core.domain.entity.SysRole;
import com.liangyu.common.core.domain.entity.SysUser;
import com.liangyu.common.exception.ServiceException;
import com.liangyu.common.utils.StringUtils;
import com.liangyu.system.domain.SysWorkflowConfig;
import com.liangyu.system.domain.SysWorkflowConfigSnapshot;
import com.liangyu.system.domain.SysWorkflowInstance;
import com.liangyu.system.enums.BusinessFormKey;
import com.liangyu.system.mapper.SysUserMapper;
import com.liangyu.system.mapper.SysWorkflowConfigSnapshotMapper;
import com.liangyu.system.mapper.SysWorkflowConfigMapper;
import com.liangyu.system.mapper.SysWorkflowInstanceMapper;
import com.liangyu.system.service.ISysWorkflowInstanceService;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class SysWorkflowInstanceServiceImpl implements ISysWorkflowInstanceService
{
    private static final String STATUS_ENABLED = "0";
    private static final String INSTANCE_RUNNING = "running";
    private static final String INSTANCE_COMPLETED = "completed";
    private static final String INSTANCE_REJECTED = "rejected";
    private static final String DEL_FLAG_NORMAL = "0";

    private final SysWorkflowConfigMapper workflowConfigMapper;

    private final SysWorkflowInstanceMapper workflowInstanceMapper;

    private final SysWorkflowConfigSnapshotMapper workflowConfigSnapshotMapper;

    private final SysUserMapper userMapper;

    @Autowired
    public SysWorkflowInstanceServiceImpl(SysWorkflowConfigMapper workflowConfigMapper,
            SysWorkflowInstanceMapper workflowInstanceMapper, SysWorkflowConfigSnapshotMapper workflowConfigSnapshotMapper,
            SysUserMapper userMapper)
    {
        this.workflowConfigMapper = workflowConfigMapper;
        this.workflowInstanceMapper = workflowInstanceMapper;
        this.workflowConfigSnapshotMapper = workflowConfigSnapshotMapper;
        this.userMapper = userMapper;
    }

    @Override
    public List<SysWorkflowInstance> selectWorkflowInstanceList(SysWorkflowInstance workflowInstance)
    {
        normalizeQuery(workflowInstance);
        return workflowInstanceMapper.selectWorkflowInstanceList(workflowInstance);
    }

    @Override
    public SysWorkflowInstance selectWorkflowInstanceById(Long instanceId)
    {
        return workflowInstanceMapper.selectWorkflowInstanceById(instanceId);
    }

    @Override
    public SysWorkflowInstance selectWorkflowInstanceByBusiness(Long formType, String businessId)
    {
        return selectWorkflowInstanceByBusiness(requireFormKey(formType), businessId);
    }

    @Override
    public SysWorkflowInstance selectWorkflowInstanceByBusiness(String formKey, String businessId)
    {
        formKey = requireFormKey(formKey);
        if (StringUtils.isEmpty(businessId))
        {
            throw new ServiceException("关联表单和业务ID不能为空");
        }
        return workflowInstanceMapper.selectWorkflowInstanceByBusiness(formKey, businessId.trim());
    }

    @Override
    @Transactional
    public SysWorkflowConfigSnapshot publishWorkflowConfigSnapshot(SysWorkflowConfig config, String createBy)
    {
        String snapshot = freezeAssigneeSnapshot(config.getConfigJson());
        SysWorkflowConfigSnapshot published = new SysWorkflowConfigSnapshot();
        published.setConfigId(config.getConfigId());
        published.setFlowCode(config.getFlowCode());
        published.setFlowName(config.getFlowName());
        published.setFormKey(requireFormKey(config.getFormKey(), config.getFormType()));
        published.setFormType(config.getFormType());
        published.setVersion(config.getVersion());
        published.setFlowMode(config.getFlowMode());
        published.setConfigFingerprint(config.getConfigFingerprint());
        published.setConfigSnapshot(snapshot);
        published.setDelFlag(DEL_FLAG_NORMAL);
        published.setCreateBy(createBy);
        published.setRemark(config.getRemark());
        workflowConfigSnapshotMapper.insertWorkflowConfigSnapshot(published);
        return published;
    }

    @Override
    @Transactional
    public SysWorkflowInstance startWorkflowInstance(Long formType, String businessId, String businessNo, String createBy)
    {
        return startWorkflowInstance(requireFormKey(formType), businessId, businessNo, createBy);
    }

    @Override
    @Transactional
    public SysWorkflowInstance startWorkflowInstance(String formKey, String businessId, String businessNo, String createBy)
    {
        formKey = requireFormKey(formKey);
        businessId = trim(businessId);
        if (StringUtils.isEmpty(businessId))
        {
            throw new ServiceException("关联表单和业务ID不能为空");
        }
        if (workflowInstanceMapper.selectWorkflowInstanceByBusiness(formKey, businessId) != null)
        {
            throw new ServiceException("该业务单据已存在流程实例");
        }
        SysWorkflowConfigSnapshot published = workflowConfigSnapshotMapper.selectLatestWorkflowConfigSnapshotByFormKey(formKey);
        if (published == null)
        {
            SysWorkflowConfig config = workflowConfigMapper.selectEnabledWorkflowConfigByFormKey(formKey, null);
            if (config == null || !STATUS_ENABLED.equals(config.getStatus()))
            {
                throw new ServiceException("未找到已发布的流程配置");
            }
            published = publishWorkflowConfigSnapshot(config, createBy);
        }
        JSONArray nodes = readNodes(published.getConfigSnapshot());
        SysWorkflowInstance instance = new SysWorkflowInstance();
        instance.setConfigId(published.getConfigId());
        instance.setFlowCode(published.getFlowCode());
        instance.setFlowName(published.getFlowName());
        instance.setFormKey(formKey);
        instance.setFormType(published.getFormType());
        instance.setVersion(published.getVersion());
        instance.setBusinessId(businessId);
        instance.setBusinessNo(trim(businessNo));
        instance.setConfigSnapshot(published.getConfigSnapshot());
        instance.setInstanceStatus(INSTANCE_RUNNING);
        instance.setDelFlag(DEL_FLAG_NORMAL);
        instance.setCreateBy(createBy);
        applyNode(instance, nodes, 0);
        workflowInstanceMapper.insertWorkflowInstance(instance);
        return instance;
    }

    @Override
    @Transactional
    public SysWorkflowInstance advanceWorkflowInstance(Long instanceId, String action, String operator, String updateBy)
    {
        SysWorkflowInstance instance = requireExisting(instanceId);
        if (!INSTANCE_RUNNING.equals(instance.getInstanceStatus()))
        {
            throw new ServiceException("流程实例已结束，不能继续办理");
        }
        JSONArray nodes = readNodes(instance.getConfigSnapshot());
        JSONObject current = nodes.getJSONObject(instance.getCurrentNodeIndex() == null ? 0 : instance.getCurrentNodeIndex());
        action = trim(action);
        if (StringUtils.isEmpty(action))
        {
            throw new ServiceException("流程动作不能为空");
        }
        if (!hasAction(current, action))
        {
            throw new ServiceException("当前节点不允许执行该动作");
        }
        instance.setCurrentAction(action);
        instance.setRemark(trim(operator));
        instance.setUpdateBy(updateBy);
        if ("reject".equals(action))
        {
            instance.setInstanceStatus(INSTANCE_REJECTED);
            workflowInstanceMapper.updateWorkflowInstance(instance);
            return instance;
        }
        int nextIndex = (instance.getCurrentNodeIndex() == null ? 0 : instance.getCurrentNodeIndex()) + 1;
        if (nextIndex >= nodes.size() || isEndNode(nodes.getJSONObject(nextIndex)))
        {
            if (nextIndex < nodes.size())
            {
                applyNode(instance, nodes, nextIndex);
            }
            instance.setInstanceStatus(INSTANCE_COMPLETED);
            workflowInstanceMapper.updateWorkflowInstance(instance);
            return instance;
        }
        applyNode(instance, nodes, nextIndex);
        workflowInstanceMapper.updateWorkflowInstance(instance);
        return instance;
    }

    @Override
    @Transactional
    public SysWorkflowInstance rollbackWorkflowInstance(Long instanceId, int targetNodeIndex, String action, String operator, String updateBy)
    {
        SysWorkflowInstance instance = requireExisting(instanceId);
        if (!INSTANCE_RUNNING.equals(instance.getInstanceStatus()))
        {
            throw new ServiceException("流程实例已结束，不能退回");
        }
        JSONArray nodes = readNodes(instance.getConfigSnapshot());
        if (targetNodeIndex < 0 || targetNodeIndex >= nodes.size() || isEndNode(nodes.getJSONObject(targetNodeIndex)))
        {
            throw new ServiceException("退回节点不正确");
        }
        instance.setCurrentAction(trim(action));
        instance.setRemark(trim(operator));
        instance.setUpdateBy(updateBy);
        applyNode(instance, nodes, targetNodeIndex);
        workflowInstanceMapper.updateWorkflowInstance(instance);
        return instance;
    }

    @Override
    public int deleteWorkflowInstanceByIds(Long[] instanceIds)
    {
        if (instanceIds == null || instanceIds.length == 0)
        {
            throw new ServiceException("请选择流程实例");
        }
        return workflowInstanceMapper.deleteWorkflowInstanceByIds(instanceIds);
    }

    private void applyNode(SysWorkflowInstance instance, JSONArray nodes, int index)
    {
        JSONObject node = nodes.getJSONObject(index);
        instance.setCurrentNodeIndex(index);
        instance.setCurrentNodeName(node.getString("name"));
        instance.setCurrentNodeType(node.getString("type"));
        instance.setCurrentNodeRole(node.getString("role"));
        Assignee assignee = resolveAssignee(node);
        instance.setCurrentAssignee(assignee.code);
        instance.setCurrentAssigneeName(assignee.name);
    }

    private Assignee resolveAssignee(JSONObject node)
    {
        if (isEndNode(node))
        {
            return new Assignee("系统", "系统");
        }
        JSONArray snapshots = node.getJSONArray("assignees");
        if (snapshots != null && !snapshots.isEmpty())
        {
            List<String> userIds = new ArrayList<>();
            List<String> names = new ArrayList<>();
            for (int i = 0; i < snapshots.size(); i++)
            {
                JSONObject assignee = snapshots.getJSONObject(i);
                addValue(userIds, assignee.getString("userId"));
                addValue(names, StringUtils.isEmpty(assignee.getString("nickName"))
                        ? assignee.getString("userName") : assignee.getString("nickName"));
            }
            if (!userIds.isEmpty())
            {
                return new Assignee(String.join(",", userIds), names.isEmpty() ? String.join(",", userIds) : String.join(",", names));
            }
        }
        List<String> assigneeIds = new ArrayList<>();
        List<String> assigneeNames = new ArrayList<>();
        addConfiguredAssigneeValues(node, assigneeIds, assigneeNames);
        if (!assigneeIds.isEmpty())
        {
            return new Assignee(String.join(",", assigneeIds), assigneeNames.isEmpty() ? String.join(",", assigneeIds) : String.join(",", assigneeNames));
        }
        if (!assigneeNames.isEmpty())
        {
            String text = String.join(",", assigneeNames);
            return new Assignee(text, text);
        }
        String roleId = trim(node.getString("roleId"));
        String role = node.getString("role");
        return new Assignee(StringUtils.isEmpty(roleId) ? role : roleId, role);
    }

    private String freezeAssigneeSnapshot(String configJson)
    {
        JSONObject config = JSON.parseObject(configJson);
        JSONArray nodes = config.getJSONArray("nodes");
        if (nodes == null || nodes.isEmpty())
        {
            throw new ServiceException("流程配置未包含节点");
        }
        for (int i = 0; i < nodes.size(); i++)
        {
            JSONObject node = nodes.getJSONObject(i);
            if (!isEndNode(node))
            {
                JSONArray assignees = resolveAssigneeSnapshots(node);
                if (assignees.isEmpty() && requiresIdentityResolution(node))
                {
                    throw new ServiceException("流程节点「" + node.getString("name") + "」未解析到可用办理人");
                }
                node.put("assignees", assignees);
                JSONArray ccAssignees = resolveCcAssigneeSnapshots(node);
                if (!ccAssignees.isEmpty())
                {
                    node.put("ccAssignees", ccAssignees);
                }
            }
        }
        return config.toJSONString();
    }

    private JSONArray resolveCcAssigneeSnapshots(JSONObject node)
    {
        if (!isEnabled(node.get("ccEnabled")))
        {
            return new JSONArray();
        }
        Map<Long, JSONObject> assignees = new LinkedHashMap<>();
        addAssignees(assignees, toLongList(node.getJSONArray("ccTargetIds")), null, null, null);
        JSONArray array = new JSONArray();
        array.addAll(assignees.values());
        return array;
    }

    private JSONArray resolveAssigneeSnapshots(JSONObject node)
    {
        Map<Long, JSONObject> assignees = new LinkedHashMap<>();
        addConfiguredAssigneeSnapshots(assignees, node);
        if (assignees.isEmpty())
        {
            addAssignees(assignees, new ArrayList<>(), null, getLong(node, "roleId"), node.getString("role"));
        }
        JSONArray array = new JSONArray();
        array.addAll(assignees.values());
        return array;
    }

    private void addConfiguredAssigneeSnapshots(Map<Long, JSONObject> assignees, JSONObject node)
    {
        addAssigneeSnapshots(assignees, node);
        JSONObject configs = node.getJSONObject("operatorConfigs");
        if (configs == null || configs.isEmpty())
        {
            return;
        }
        for (String key : configs.keySet())
        {
            Object value = configs.get(key);
            if (value instanceof JSONObject)
            {
                addAssigneeSnapshots(assignees, (JSONObject) value);
            }
        }
    }

    private void addAssigneeSnapshots(Map<Long, JSONObject> assignees, JSONObject config)
    {
        JSONArray rules = getOperatorRules(config);
        if (rules != null)
        {
            for (int i = 0; i < rules.size(); i++)
            {
                JSONObject rule = rules.getJSONObject(i);
                List<Long> staffIds = toLongList(rule.getJSONArray("staffIds"));
                if (!staffIds.isEmpty())
                {
                    addAssignees(assignees, staffIds, null,
                            null, rule.getString("role"));
                }
            }
        }
        List<Long> operatorUserIds = toLongList(config.getJSONArray("operatorUserIds"));
        if (!operatorUserIds.isEmpty())
        {
            addAssignees(assignees, operatorUserIds, null, null, config.getString("role"));
        }
    }

    private void addConfiguredAssigneeValues(JSONObject node, List<String> assigneeIds, List<String> assigneeNames)
    {
        addAssigneeValues(node, assigneeIds, assigneeNames);
        JSONObject configs = node.getJSONObject("operatorConfigs");
        if (configs == null || configs.isEmpty())
        {
            return;
        }
        for (String key : configs.keySet())
        {
            Object value = configs.get(key);
            if (value instanceof JSONObject)
            {
                addAssigneeValues((JSONObject) value, assigneeIds, assigneeNames);
            }
        }
    }

    private void addAssigneeValues(JSONObject config, List<String> assigneeIds, List<String> assigneeNames)
    {
        JSONArray rules = getOperatorRules(config);
        if (rules != null)
        {
            for (int i = 0; i < rules.size(); i++)
            {
                JSONObject rule = rules.getJSONObject(i);
                addArray(assigneeIds, rule.getJSONArray("staffIds"));
                addArray(assigneeNames, rule.getJSONArray("staff"));
                addArray(assigneeNames, rule.getJSONArray("staffs"));
            }
        }
        addArray(assigneeIds, config.getJSONArray("operatorUserIds"));
        addArray(assigneeNames, config.getJSONArray("operatorUsers"));
    }

    private boolean requiresIdentityResolution(JSONObject node)
    {
        if (requiresIdentityResolutionForConfig(node))
        {
            return true;
        }
        JSONObject configs = node.getJSONObject("operatorConfigs");
        if (configs == null || configs.isEmpty())
        {
            return false;
        }
        for (String key : configs.keySet())
        {
            Object value = configs.get(key);
            if (value instanceof JSONObject && requiresIdentityResolutionForConfig((JSONObject) value))
            {
                return true;
            }
        }
        return false;
    }

    private boolean requiresIdentityResolutionForConfig(JSONObject config)
    {
        if (getLong(config, "roleId") != null || !toLongList(config.getJSONArray("operatorUserIds")).isEmpty())
        {
            return true;
        }
        JSONArray rules = getOperatorRules(config);
        if (rules == null)
        {
            return false;
        }
        for (int i = 0; i < rules.size(); i++)
        {
            JSONObject rule = rules.getJSONObject(i);
            if (getLong(rule, "roleId") != null || getLong(rule, "scopeId") != null
                    || !toLongList(rule.getJSONArray("staffIds")).isEmpty())
            {
                return true;
            }
        }
        return false;
    }

    private void addAssignees(Map<Long, JSONObject> target, List<Long> userIds, Long deptId, Long roleId, String roleName)
    {
        if ((userIds == null || userIds.isEmpty()) && deptId == null && roleId == null)
        {
            return;
        }
        List<SysUser> users = userMapper.selectWorkflowAssignees(userIds == null || userIds.isEmpty() ? null : userIds, deptId, roleId);
        for (SysUser user : users)
        {
            if (user.getUserId() == null || target.containsKey(user.getUserId()))
            {
                continue;
            }
            JSONObject item = new JSONObject();
            item.put("userId", user.getUserId());
            item.put("userName", user.getUserName());
            item.put("nickName", user.getNickName());
            item.put("deptId", user.getDeptId());
            if (user.getDept() != null)
            {
                item.put("deptName", user.getDept().getDeptName());
            }
            if (roleId != null)
            {
                item.put("roleId", roleId);
                item.put("roleName", getRoleName(user, roleId, roleName));
            }
            else if (!StringUtils.isEmpty(roleName))
            {
                item.put("roleName", roleName);
            }
            target.put(user.getUserId(), item);
        }
    }

    private String getRoleName(SysUser user, Long roleId, String fallback)
    {
        if (user.getRoles() != null)
        {
            for (SysRole role : user.getRoles())
            {
                if (role.getRoleId() != null && role.getRoleId().equals(roleId))
                {
                    return role.getRoleName();
                }
            }
        }
        return fallback;
    }

    private boolean hasAction(JSONObject node, String action)
    {
        JSONArray actions = node.getJSONArray("actions");
        if (actions == null || actions.isEmpty())
        {
            return false;
        }
        return actions.contains(action);
    }

    private JSONArray readNodes(String configJson)
    {
        if (StringUtils.isEmpty(configJson))
        {
            throw new ServiceException("流程配置不能为空");
        }
        JSONArray nodes = JSON.parseObject(configJson).getJSONArray("nodes");
        if (nodes == null || nodes.isEmpty())
        {
            throw new ServiceException("流程配置未包含节点");
        }
        return nodes;
    }

    private JSONArray getOperatorRules(JSONObject node)
    {
        Object value = node.get("operatorRules");
        if (value instanceof JSONArray)
        {
            return (JSONArray) value;
        }
        if (value instanceof JSONObject)
        {
            JSONArray array = new JSONArray();
            array.add(value);
            return array;
        }
        return null;
    }

    private void addArray(List<String> target, JSONArray source)
    {
        if (source == null)
        {
            return;
        }
        for (int i = 0; i < source.size(); i++)
        {
            String value = trim(source.getString(i));
            if (!StringUtils.isEmpty(value) && !target.contains(value))
            {
                target.add(value);
            }
        }
    }

    private void addValue(List<String> target, String value)
    {
        value = trim(value);
        if (!StringUtils.isEmpty(value) && !target.contains(value))
        {
            target.add(value);
        }
    }

    private List<Long> toLongList(JSONArray source)
    {
        List<Long> values = new ArrayList<>();
        if (source == null)
        {
            return values;
        }
        for (int i = 0; i < source.size(); i++)
        {
            Long value = toLong(source.get(i));
            if (value != null && !values.contains(value))
            {
                values.add(value);
            }
        }
        return values;
    }

    private Long getLong(JSONObject object, String key)
    {
        return object == null ? null : toLong(object.get(key));
    }

    private Long toLong(Object value)
    {
        if (value instanceof Number)
        {
            return ((Number) value).longValue();
        }
        if (value instanceof String && !StringUtils.isEmpty((String) value))
        {
            try
            {
                return Long.valueOf(((String) value).trim());
            }
            catch (NumberFormatException e)
            {
                return null;
            }
        }
        return null;
    }

    private boolean isEndNode(JSONObject node)
    {
        return node != null && ("结束".equals(node.getString("type")) || "end".equalsIgnoreCase(node.getString("type")));
    }

    private boolean isEnabled(Object value)
    {
        String text = trim(String.valueOf(value));
        return Boolean.TRUE.equals(value) || "true".equalsIgnoreCase(text) || "1".equals(text);
    }

    private String requireFormKey(Long formType)
    {
        return requireFormKey(null, formType);
    }

    private String requireFormKey(String formKey)
    {
        return requireFormKey(formKey, null);
    }

    private String requireFormKey(String formKey, Long formType)
    {
        String key = BusinessFormKey.resolveKey(formKey, formType);
        if (StringUtils.isEmpty(key) || BusinessFormKey.fromKey(key) == null)
        {
            throw new ServiceException("关联表单不能为空");
        }
        return key;
    }

    private SysWorkflowInstance requireExisting(Long instanceId)
    {
        if (instanceId == null)
        {
            throw new ServiceException("流程实例ID不能为空");
        }
        SysWorkflowInstance instance = workflowInstanceMapper.selectWorkflowInstanceById(instanceId);
        if (instance == null)
        {
            throw new ServiceException("流程实例不存在");
        }
        return instance;
    }

    private void normalizeQuery(SysWorkflowInstance workflowInstance)
    {
        if (workflowInstance == null)
        {
            return;
        }
        workflowInstance.setFlowCode(trimToNull(workflowInstance.getFlowCode()));
        workflowInstance.setFlowName(trimToNull(workflowInstance.getFlowName()));
        workflowInstance.setBusinessId(trimToNull(workflowInstance.getBusinessId()));
        workflowInstance.setBusinessNo(trimToNull(workflowInstance.getBusinessNo()));
        workflowInstance.setInstanceStatus(trimToNull(workflowInstance.getInstanceStatus()));
        workflowInstance.setFilter(trimToNull(workflowInstance.getFilter()));
    }

    private String trim(String value)
    {
        return value == null ? null : value.trim();
    }

    private String trimToNull(String value)
    {
        String text = trim(value);
        return StringUtils.isEmpty(text) ? null : text;
    }

    private static class Assignee
    {
        private final String code;

        private final String name;

        private Assignee(String code, String name)
        {
            this.code = code;
            this.name = name;
        }
    }
}
