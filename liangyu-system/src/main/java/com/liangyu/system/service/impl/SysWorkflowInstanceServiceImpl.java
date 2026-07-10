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
import com.liangyu.system.domain.SysWorkflowTask;
import com.liangyu.system.enums.WorkflowConfigStatus;
import com.liangyu.system.enums.WorkflowSignMode;
import com.liangyu.system.enums.WorkflowNodeType;
import com.liangyu.system.enums.BusinessFormKey;
import com.liangyu.system.mapper.SysUserMapper;
import com.liangyu.system.mapper.SysWorkflowConfigSnapshotMapper;
import com.liangyu.system.mapper.SysWorkflowConfigMapper;
import com.liangyu.system.mapper.SysWorkflowInstanceMapper;
import com.liangyu.system.mapper.SysWorkflowTaskMapper;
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
    private static final String STATUS_ENABLED = WorkflowConfigStatus.ENABLED.getCode();
    private static final int INSTANCE_RUNNING = 0;
    private static final int INSTANCE_COMPLETED = 1;
    private static final int INSTANCE_REJECTED = 2;
    private static final String DEL_FLAG_NORMAL = "0";
    private static final int TASK_PENDING = 0;
    private static final int TASK_DONE = 1;
    private static final int TASK_REJECTED = 2;

    private final SysWorkflowConfigMapper workflowConfigMapper;

    private final SysWorkflowInstanceMapper workflowInstanceMapper;

    private final SysWorkflowConfigSnapshotMapper workflowConfigSnapshotMapper;

    private final SysUserMapper userMapper;

    private final SysWorkflowTaskMapper workflowTaskMapper;

    @Autowired
    public SysWorkflowInstanceServiceImpl(SysWorkflowConfigMapper workflowConfigMapper,
            SysWorkflowInstanceMapper workflowInstanceMapper, SysWorkflowConfigSnapshotMapper workflowConfigSnapshotMapper,
            SysUserMapper userMapper, SysWorkflowTaskMapper workflowTaskMapper)
    {
        this.workflowConfigMapper = workflowConfigMapper;
        this.workflowInstanceMapper = workflowInstanceMapper;
        this.workflowConfigSnapshotMapper = workflowConfigSnapshotMapper;
        this.userMapper = userMapper;
        this.workflowTaskMapper = workflowTaskMapper;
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
    public SysWorkflowInstance selectWorkflowInstanceByBusiness(Integer formKey, String businessId)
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
    public SysWorkflowConfigSnapshot ensureEnabledWorkflowSnapshot(Integer formKey, String createBy)
    {
        formKey = requireFormKey(formKey);
        SysWorkflowConfig config = workflowConfigMapper.selectEnabledWorkflowConfigByFormKey(formKey, null);
        if (config == null || !STATUS_ENABLED.equals(config.getStatus()))
        {
            throw new ServiceException("请先配置并启用对应业务流程");
        }
        SysWorkflowConfigSnapshot published = workflowConfigSnapshotMapper.selectLatestWorkflowConfigSnapshotByFormKey(formKey);
        boolean configChanged = published == null || published.getConfigId() == null
                || !published.getConfigId().equals(config.getConfigId())
                || (config.getConfigFingerprint() != null
                        && !config.getConfigFingerprint().equals(published.getConfigFingerprint()));
        return configChanged ? publishWorkflowConfigSnapshot(config, createBy) : published;
    }

    @Override
    @Transactional
    public boolean isCurrentAssignee(Integer formKey, Long instanceId, Long userId)
    {
        if (userId == null)
        {
            return false;
        }
        formKey = requireFormKey(formKey);
        if (instanceId == null)
        {
            String snapshot = ensureEnabledWorkflowSnapshot(formKey, null).getConfigSnapshot();
            JSONArray nodes = readNodes(snapshot);
            JSONArray assignees = nodes.getJSONObject(0).getJSONArray("assignees");
            return containsAssignee(assignees, userId);
        }
        SysWorkflowInstance instance = requireExisting(instanceId);
        if (!formKey.equals(instance.getFormKey()))
        {
            return false;
        }
        return workflowTaskMapper.selectPendingWorkflowTask(instanceId,
                instance.getCurrentNodeRound(), userId) != null;
    }

    private boolean containsAssignee(JSONArray assignees, Long userId)
    {
        if (assignees == null) return false;
        for (int i = 0; i < assignees.size(); i++)
        {
            JSONObject assignee = assignees.getJSONObject(i);
            if (userId.equals(assignee.getLong("userId")))
            {
                return true;
            }
        }
        return false;
    }

    @Override
    @Transactional
    public SysWorkflowInstance startWorkflowInstance(Long formType, String businessId, String businessNo, String createBy)
    {
        return startWorkflowInstance(requireFormKey(formType), businessId, businessNo, createBy);
    }

    @Override
    @Transactional
    public SysWorkflowInstance startWorkflowInstance(Integer formKey, String businessId, String businessNo, String createBy)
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
        SysWorkflowConfigSnapshot published = ensureEnabledWorkflowSnapshot(formKey, createBy);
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
        instance.setHistoryComplete(1);
        instance.setDelFlag(DEL_FLAG_NORMAL);
        instance.setCreateBy(createBy);
        applyNode(instance, nodes, 0);
        workflowInstanceMapper.insertWorkflowInstance(instance);
        createNodeTasks(instance, nodes.getJSONObject(0));
        return instance;
    }

    @Override
    @Transactional
    public SysWorkflowInstance advanceWorkflowInstance(Long instanceId, int expectedNodeIndex, String action, Long operatorUserId,
            String operator, String opinion, String updateBy)
    {
        SysWorkflowInstance instance = requireLocked(instanceId);
        requireExpectedNode(instance, expectedNodeIndex);
        if (!Integer.valueOf(INSTANCE_RUNNING).equals(instance.getInstanceStatus()))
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
        SysWorkflowTask task = requirePendingTask(instance, operatorUserId);
        String normalizedOpinion = normalizeOpinion(opinion);
        task.setTaskStatus(TASK_DONE);
        task.setActionCode(action);
        task.setOpinion(normalizedOpinion);
        task.setUpdateBy(updateBy);
        workflowTaskMapper.updateWorkflowTask(task);
        instance.setCurrentAction(action);
        instance.setRemark(trim(operator));
        instance.setUpdateBy(updateBy);
        WorkflowSignMode signMode = WorkflowSignMode.fromCodeOrDefault(current.getInteger("signMode"),
                WorkflowSignMode.OR_SIGN);
        if (signMode == WorkflowSignMode.ALL_SIGN
                && workflowTaskMapper.countPendingWorkflowTasks(instanceId, instance.getCurrentNodeRound()) > 0)
        {
            refreshAssigneeSummary(instance);
            workflowInstanceMapper.updateWorkflowInstance(instance);
            return instance;
        }
        if (signMode == WorkflowSignMode.OR_SIGN)
        {
            workflowTaskMapper.cancelPendingWorkflowTasks(instanceId, instance.getCurrentNodeRound(), task.getTaskId(),
                    "节点已由" + operator + "办理", updateBy);
        }
        int nextIndex = (instance.getCurrentNodeIndex() == null ? 0 : instance.getCurrentNodeIndex()) + 1;
        if (nextIndex >= nodes.size() || isEndNode(nodes.getJSONObject(nextIndex)))
        {
            if (nextIndex < nodes.size())
            {
                applyNode(instance, nodes, nextIndex);
                task.setToNodeCode(instance.getCurrentNodeCode());
                task.setToNodeName(instance.getCurrentNodeName());
                workflowTaskMapper.updateWorkflowTask(task);
                updateCancelledTaskTarget(instance, task);
            }
            instance.setInstanceStatus(INSTANCE_COMPLETED);
            workflowInstanceMapper.updateWorkflowInstance(instance);
            return instance;
        }
        applyNode(instance, nodes, nextIndex);
        task.setToNodeCode(instance.getCurrentNodeCode());
        task.setToNodeName(instance.getCurrentNodeName());
        workflowTaskMapper.updateWorkflowTask(task);
        updateCancelledTaskTarget(instance, task);
        workflowInstanceMapper.updateWorkflowInstance(instance);
        createNodeTasks(instance, nodes.getJSONObject(nextIndex));
        return instance;
    }

    @Override
    @Transactional
    public SysWorkflowInstance rollbackWorkflowInstance(Long instanceId, int expectedNodeIndex, int targetNodeIndex, String action,
            Long operatorUserId, String operator, String opinion, String updateBy)
    {
        String normalizedOpinion = normalizeOpinion(opinion);
        if (StringUtils.isEmpty(normalizedOpinion))
        {
            throw new ServiceException("退回意见不能为空");
        }
        SysWorkflowInstance instance = requireLocked(instanceId);
        requireExpectedNode(instance, expectedNodeIndex);
        if (!Integer.valueOf(INSTANCE_RUNNING).equals(instance.getInstanceStatus()))
        {
            throw new ServiceException("流程实例已结束，不能退回");
        }
        JSONArray nodes = readNodes(instance.getConfigSnapshot());
        action = trim(action);
        JSONObject current = nodes.getJSONObject(instance.getCurrentNodeIndex() == null ? 0 : instance.getCurrentNodeIndex());
        if (StringUtils.isEmpty(action) || !hasAction(current, action))
        {
            throw new ServiceException("当前节点不允许执行该退回动作");
        }
        int currentNodeIndex = instance.getCurrentNodeIndex() == null ? 0 : instance.getCurrentNodeIndex();
        if (targetNodeIndex != currentNodeIndex - 1)
        {
            throw new ServiceException("只能退回上一节点");
        }
        if (targetNodeIndex < 0 || targetNodeIndex >= nodes.size() || isEndNode(nodes.getJSONObject(targetNodeIndex)))
        {
            throw new ServiceException("退回节点不正确");
        }
        SysWorkflowTask task = requirePendingTask(instance, operatorUserId);
        task.setTaskStatus(TASK_REJECTED);
        task.setActionCode(action);
        task.setOpinion(normalizedOpinion);
        task.setUpdateBy(updateBy);
        workflowTaskMapper.updateWorkflowTask(task);
        workflowTaskMapper.cancelPendingWorkflowTasks(instanceId, instance.getCurrentNodeRound(), task.getTaskId(),
                "节点已退回", updateBy);
        instance.setCurrentAction(action);
        instance.setRemark(trim(operator));
        instance.setUpdateBy(updateBy);
        applyNode(instance, nodes, targetNodeIndex);
        task.setToNodeCode(instance.getCurrentNodeCode());
        task.setToNodeName(instance.getCurrentNodeName());
        workflowTaskMapper.updateWorkflowTask(task);
        updateCancelledTaskTarget(instance, task);
        workflowInstanceMapper.updateWorkflowInstance(instance);
        createNodeTasks(instance, nodes.getJSONObject(targetNodeIndex));
        return instance;
    }

    @Override
    public List<SysWorkflowTask> selectWorkflowTaskHistory(Long instanceId)
    {
        requireExisting(instanceId);
        return workflowTaskMapper.selectWorkflowTaskHistory(instanceId);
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
        instance.setCurrentNodeCode(nodeCode(node, index));
        instance.setCurrentNodeRound(instance.getCurrentNodeRound() == null ? 1 : instance.getCurrentNodeRound() + 1);
        instance.setCurrentNodeName(node.getString("name"));
        instance.setCurrentNodeType(WorkflowNodeType.fromValue(node.get("type")).getCode());
        instance.setCurrentNodeRole(node.getString("role"));
        Assignee assignee = resolveAssignee(node);
        instance.setCurrentAssignee(assignee.code);
        instance.setCurrentAssigneeName(assignee.name);
    }

    private String nodeCode(JSONObject node, int index)
    {
        String code = trim(node.getString("nodeCode"));
        return StringUtils.isEmpty(code) ? "NODE_" + (index + 1) : code.toUpperCase();
    }

    private SysWorkflowInstance requireLocked(Long instanceId)
    {
        if (instanceId == null) throw new ServiceException("流程实例ID不能为空");
        SysWorkflowInstance instance = workflowInstanceMapper.selectWorkflowInstanceByIdForUpdate(instanceId);
        if (instance == null) throw new ServiceException("流程实例不存在");
        return instance;
    }

    private SysWorkflowTask requirePendingTask(SysWorkflowInstance instance, Long userId)
    {
        SysWorkflowTask task = userId == null ? null : workflowTaskMapper.selectPendingWorkflowTask(
                instance.getInstanceId(), instance.getCurrentNodeRound(), userId);
        if (task == null)
        {
            throw new ServiceException("当前任务已办理或节点已流转，请刷新后重试");
        }
        return task;
    }

    private void requireExpectedNode(SysWorkflowInstance instance, int expectedNodeIndex)
    {
        if (!Integer.valueOf(expectedNodeIndex).equals(instance.getCurrentNodeIndex()))
        {
            throw new ServiceException("当前任务已办理或节点已流转，请刷新后重试");
        }
    }

    private String normalizeOpinion(String opinion)
    {
        String value = trim(opinion);
        if (value != null && value.length() > 1000)
        {
            throw new ServiceException("办理意见不能超过1000字");
        }
        return value;
    }

    private void updateCancelledTaskTarget(SysWorkflowInstance instance, SysWorkflowTask task)
    {
        workflowTaskMapper.updateCancelledWorkflowTaskTarget(task.getInstanceId(), task.getNodeRound(),
                instance.getCurrentNodeCode(), instance.getCurrentNodeName());
    }

    private void createNodeTasks(SysWorkflowInstance instance, JSONObject node)
    {
        if (isEndNode(node)) return;
        JSONArray assignees = node.getJSONArray("assignees");
        if (assignees == null || assignees.isEmpty())
        {
            throw new ServiceException("流程节点「" + node.getString("name") + "」未解析到可用办理人");
        }
        List<SysWorkflowTask> tasks = new ArrayList<>();
        for (int i = 0; i < assignees.size(); i++)
        {
            JSONObject assignee = assignees.getJSONObject(i);
            SysWorkflowTask task = new SysWorkflowTask();
            task.setInstanceId(instance.getInstanceId());
            task.setRecordType(0);
            task.setNodeRound(instance.getCurrentNodeRound());
            task.setNodeIndex(instance.getCurrentNodeIndex());
            task.setNodeCode(instance.getCurrentNodeCode());
            task.setNodeName(instance.getCurrentNodeName());
            task.setSignMode(WorkflowSignMode.fromCodeOrDefault(node.getInteger("signMode"),
                    WorkflowSignMode.OR_SIGN).getCode());
            task.setAssigneeUserId(assignee.getLong("userId"));
            task.setAssigneeUserName(StringUtils.isEmpty(assignee.getString("nickName"))
                    ? assignee.getString("userName") : assignee.getString("nickName"));
            task.setAssigneeRoleId(assignee.getLong("roleId"));
            task.setAssigneeRoleName(assignee.getString("roleName"));
            task.setTaskStatus(TASK_PENDING);
            task.setDelFlag(DEL_FLAG_NORMAL);
            tasks.add(task);
        }
        workflowTaskMapper.insertWorkflowTasks(tasks);
    }

    private void refreshAssigneeSummary(SysWorkflowInstance instance)
    {
        List<SysWorkflowTask> tasks = workflowTaskMapper.selectPendingWorkflowTasks(
                instance.getInstanceId(), instance.getCurrentNodeRound());
        List<String> ids = new ArrayList<>();
        List<String> names = new ArrayList<>();
        if (tasks != null)
        {
            for (SysWorkflowTask task : tasks)
            {
                addValue(ids, String.valueOf(task.getAssigneeUserId()));
                addValue(names, task.getAssigneeUserName());
            }
        }
        instance.setCurrentAssignee(String.join(",", ids));
        instance.setCurrentAssigneeName(String.join(",", names));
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
        if (node == null)
        {
            return false;
        }
        try
        {
            return WorkflowNodeType.END == WorkflowNodeType.fromValue(node.get("type"));
        }
        catch (IllegalArgumentException e)
        {
            return false;
        }
    }

    private boolean isEnabled(Object value)
    {
        String text = trim(String.valueOf(value));
        return Boolean.TRUE.equals(value) || "true".equalsIgnoreCase(text) || "1".equals(text);
    }

    private Integer requireFormKey(Long formType)
    {
        return requireFormKey(null, formType);
    }

    private Integer requireFormKey(Integer formKey)
    {
        return requireFormKey(formKey, null);
    }

    private Integer requireFormKey(Integer formKey, Long formType)
    {
        BusinessFormKey businessForm = BusinessFormKey.resolve(formKey, formType);
        if (businessForm == null)
        {
            throw new ServiceException("关联表单不能为空");
        }
        return businessForm.code();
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
