package com.liangyu.system.service.impl;

import com.alibaba.fastjson2.JSON;
import com.alibaba.fastjson2.JSONArray;
import com.alibaba.fastjson2.JSONObject;
import com.liangyu.common.core.domain.entity.SysUser;
import com.liangyu.common.exception.ServiceException;
import com.liangyu.common.utils.StringUtils;
import com.liangyu.system.domain.SysWorkflowConfig;
import com.liangyu.system.domain.SysWorkflowConfigSnapshot;
import com.liangyu.system.domain.SysWorkflowInstance;
import com.liangyu.system.domain.SysWorkflowLog;
import com.liangyu.system.domain.SysWorkflowTask;
import com.liangyu.system.enums.WorkflowConfigStatus;
import com.liangyu.system.enums.WorkflowInstanceStatus;
import com.liangyu.system.enums.WorkflowSignMode;
import com.liangyu.system.enums.WorkflowNodeType;
import com.liangyu.system.enums.WorkflowLogEventType;
import com.liangyu.system.enums.WorkflowLogResultType;
import com.liangyu.system.enums.WorkflowTaskStatus;
import com.liangyu.system.enums.BusinessFormKey;
import com.liangyu.system.mapper.SysUserMapper;
import com.liangyu.system.mapper.SysWorkflowConfigSnapshotMapper;
import com.liangyu.system.mapper.SysWorkflowConfigMapper;
import com.liangyu.system.mapper.SysWorkflowInstanceMapper;
import com.liangyu.system.mapper.SysWorkflowLogMapper;
import com.liangyu.system.mapper.SysWorkflowTaskMapper;
import com.liangyu.system.service.ISysWorkflowInstanceService;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Date;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 通用流程运行实现；实例、任务和审计日志始终在同一事务中变更。
 * 运行时只读取实例冻结快照，并通过实例行锁防止同一节点重复办理。
 */
@Service
public class SysWorkflowInstanceServiceImpl implements ISysWorkflowInstanceService
{
    private static final String STATUS_ENABLED = WorkflowConfigStatus.ENABLED.getCode();
    private static final String DEL_FLAG_NORMAL = "0";
    private static final int RECORD_TYPE_TASK = 0;
    private static final int RECORD_TYPE_CC_NOTICE = 2;
    private static final int READ_STATUS_UNREAD = 0;
    private static final String OPERATOR_STRATEGY_ALL = "all";
    private static final String OPERATOR_STRATEGY_INITIATOR = "initiator";

    private final SysWorkflowConfigMapper workflowConfigMapper;

    private final SysWorkflowInstanceMapper workflowInstanceMapper;

    private final SysWorkflowConfigSnapshotMapper workflowConfigSnapshotMapper;

    private final SysUserMapper userMapper;

    private final SysWorkflowTaskMapper workflowTaskMapper;

    private final SysWorkflowLogMapper workflowLogMapper;

    @Autowired
    public SysWorkflowInstanceServiceImpl(SysWorkflowConfigMapper workflowConfigMapper,
            SysWorkflowInstanceMapper workflowInstanceMapper, SysWorkflowConfigSnapshotMapper workflowConfigSnapshotMapper,
            SysUserMapper userMapper, SysWorkflowTaskMapper workflowTaskMapper, SysWorkflowLogMapper workflowLogMapper)
    {
        this.workflowConfigMapper = workflowConfigMapper;
        this.workflowInstanceMapper = workflowInstanceMapper;
        this.workflowConfigSnapshotMapper = workflowConfigSnapshotMapper;
        this.userMapper = userMapper;
        this.workflowTaskMapper = workflowTaskMapper;
        this.workflowLogMapper = workflowLogMapper;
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
    public SysWorkflowInstance selectWorkflowInstanceByBusiness(Long formType, Long businessId)
    {
        return selectWorkflowInstanceByBusiness(requireFormKey(formType), businessId);
    }

    @Override
    public SysWorkflowInstance selectWorkflowInstanceByBusiness(Integer formKey, Long businessId)
    {
        formKey = requireFormKey(formKey);
        if (businessId == null)
        {
            throw new ServiceException("关联表单和业务ID不能为空");
        }
        return workflowInstanceMapper.selectWorkflowInstanceByBusiness(formKey, businessId);
    }

    @Override
    @Transactional
    public SysWorkflowConfigSnapshot publishWorkflowConfigSnapshot(SysWorkflowConfig config, String createBy)
    {
        // 发布时把办理人和抄送人解析为用户快照，后续组织调整不影响已启动实例。
        String snapshot = freezeAssigneeSnapshot(config.getConfigJson());
        SysWorkflowConfigSnapshot published = new SysWorkflowConfigSnapshot();
        published.setConfigId(config.getConfigId());
        published.setFlowCode(config.getFlowCode());
        published.setFlowName(config.getFlowName());
        published.setFormKey(requireFormKey(config.getFormKey(), config.getFormType()));
        published.setFormType(config.getFormType());
        published.setVersion(config.getVersion());
        published.setManagerUserId(config.getManagerUserId());
        published.setManagerUserName(config.getManagerUserName());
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
        if (isCnncQualityPlanChange(formKey))
        {
            config.setConfigJson(removeCnncPrepareNode(config.getConfigJson()));
        }
        SysWorkflowConfigSnapshot published = workflowConfigSnapshotMapper.selectLatestWorkflowConfigSnapshotByFormKey(formKey);
        // 中核变更只认当前固定五节点；配置改动后启动前自动刷新发布快照。
        if (isCnncQualityPlanChange(formKey) && !isExpectedCnncQualityPlanChangeNodes(config.getConfigJson()))
        {
            throw new ServiceException("中核质量计划变更流程必须重新保存并发布为五节点配置");
        }
        boolean configChanged = published == null || published.getConfigId() == null
                || !published.getConfigId().equals(config.getConfigId())
                || (config.getConfigFingerprint() != null
                        && !config.getConfigFingerprint().equals(published.getConfigFingerprint()))
                || isCnncQualityPlanChangeSnapshotStale(formKey, published);
        return configChanged ? publishWorkflowConfigSnapshot(config, createBy) : published;
    }

    private boolean isCnncQualityPlanChangeSnapshotStale(Integer formKey, SysWorkflowConfigSnapshot published)
    {
        return isCnncQualityPlanChange(formKey)
                && (published == null || !isExpectedCnncQualityPlanChangeNodes(published.getConfigSnapshot()));
    }

    private boolean isCnncQualityPlanChange(Integer formKey)
    {
        return BusinessFormKey.CNNC_QUALITY_PLAN_CHANGE.code().equals(formKey);
    }

    private String removeCnncPrepareNode(String configJson)
    {
        JSONObject config = JSON.parseObject(StringUtils.defaultIfEmpty(configJson, "{}"));
        JSONArray sections = config.getJSONArray("sections");
        if (sections != null)
        {
            JSONArray values = new JSONArray();
            for (int i = 0; i < sections.size(); i++)
            {
                JSONObject section = sections.getJSONObject(i);
                if (!"supplier_prepare".equals(trim(section.getString("key"))))
                {
                    values.add(section);
                }
            }
            config.put("sections", values);
        }
        JSONArray nodes = config.getJSONArray("nodes");
        if (nodes != null)
        {
            JSONArray values = new JSONArray();
            for (int i = 0; i < nodes.size(); i++)
            {
                JSONObject node = nodes.getJSONObject(i);
                String nodeCode = nodeCode(node, i);
                if ("SUPPLIER_PREPARE".equals(nodeCode))
                {
                    continue;
                }
                if ("CHANGE_DRAFT".equals(nodeCode))
                {
                    node.put("submitButtonText", "提交至审核确认");
                }
                values.add(node);
            }
            config.put("nodes", values);
        }
        return JSON.toJSONString(config);
    }

    private boolean isExpectedCnncQualityPlanChangeNodes(String configJson)
    {
        JSONArray nodes = readNodes(configJson);
        String[] expected = { "CHANGE_DRAFT", "SUPPLIER_REVIEW", "SUPPLIER_APPROVAL",
                "SUPERVISION_CONFIRM", "COMPLETED" };
        if (nodes.size() != expected.length)
        {
            return false;
        }
        for (int i = 0; i < expected.length; i++)
        {
            if (!expected[i].equals(nodeCode(nodes.getJSONObject(i), i)))
            {
                return false;
            }
        }
        return true;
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
            JSONArray nodes = readEnabledSnapshotNodes(formKey);
            JSONObject firstNode = firstNonEndNode(nodes);
            return firstNode != null && containsAssignee(firstNode.getJSONArray("assignees"), userId);
        }
        SysWorkflowInstance instance = requireExisting(instanceId);
        if (!formKey.equals(normalizeInstanceFormKey(instance)))
        {
            return false;
        }
        return workflowTaskMapper.selectPendingWorkflowTask(instanceId, instance.getCurrentNodeRound(), userId,
                RECORD_TYPE_TASK, WorkflowTaskStatus.PENDING.getCode()) != null;
    }

    @Override
    @Transactional
    public boolean isWorkflowAssignee(Integer formKey, Long userId)
    {
        if (userId == null)
        {
            return false;
        }
        JSONArray nodes = readEnabledSnapshotNodes(formKey);
        for (int i = 0; i < nodes.size(); i++)
        {
            if (containsAssignee(nodes.getJSONObject(i).getJSONArray("assignees"), userId))
            {
                return true;
            }
        }
        return false;
    }

    @Override
    @Transactional
    public boolean isWorkflowCcRecipient(Integer formKey, Long userId)
    {
        if (userId == null)
        {
            return false;
        }
        JSONArray nodes = readEnabledSnapshotNodes(formKey);
        for (int i = 0; i < nodes.size(); i++)
        {
            if (containsAssignee(nodes.getJSONObject(i).getJSONArray("ccAssignees"), userId))
            {
                return true;
            }
        }
        return false;
    }

    @Override
    @Transactional
    public boolean isFirstNodeAssignee(Integer formKey, Long userId)
    {
        if (userId == null)
        {
            return false;
        }
        JSONArray nodes = readEnabledSnapshotNodes(formKey);
        JSONObject firstNode = firstNonEndNode(nodes);
        return firstNode != null && containsAssignee(firstNode.getJSONArray("assignees"), userId);
    }

    @Override
    @Transactional
    public boolean hasFirstNodeAssignees(Integer formKey)
    {
        JSONObject firstNode = firstNonEndNode(readEnabledSnapshotNodes(formKey));
        return firstNode != null && hasAssignees(firstNode);
    }

    /** 判断用户是否为当前启用流程配置的流程管理员。 */
    @Override
    public boolean isWorkflowManager(Integer formKey, Long userId)
    {
        if (userId == null)
        {
            return false;
        }
        SysWorkflowConfig config = workflowConfigMapper.selectEnabledWorkflowConfigByFormKey(requireFormKey(formKey), null);
        return config != null && userId.equals(config.getManagerUserId());
    }

    private JSONArray readEnabledSnapshotNodes(Integer formKey)
    {
        formKey = requireFormKey(formKey);
        try
        {
            return readNodes(ensureEnabledWorkflowSnapshot(formKey, null).getConfigSnapshot());
        }
        catch (ServiceException ignored)
        {
            // 查询权限在流程停用时降级为空；创建和推进实例仍由 ensureEnabledWorkflowSnapshot 阻断。
            return new JSONArray();
        }
    }

    private JSONObject firstNonEndNode(JSONArray nodes)
    {
        if (nodes == null) return null;
        for (int i = 0; i < nodes.size(); i++)
        {
            JSONObject node = nodes.getJSONObject(i);
            if (!isEndNode(node)) return node;
        }
        return null;
    }

    private boolean hasAssignees(JSONObject node)
    {
        JSONArray assignees = node == null ? null : node.getJSONArray("assignees");
        return assignees != null && !assignees.isEmpty();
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
    public SysWorkflowInstance startWorkflowInstance(Long formType, Long businessId, String businessNo, String createBy)
    {
        return startWorkflowInstance(requireFormKey(formType), businessId, businessNo, createBy);
    }

    @Override
    @Transactional
    public SysWorkflowInstance startWorkflowInstance(Integer formKey, Long businessId, String businessNo, String createBy)
    {
        return startWorkflowInstance(formKey, businessId, businessNo, createBy, Map.of());
    }

    @Override
    @Transactional
    public SysWorkflowInstance startWorkflowInstance(Integer formKey, Long businessId, String businessNo, String createBy,
            Map<Integer, List<Long>> nodeAssigneeOverrides)
    {
        // 实例、首节点任务和发起日志必须同时成功或同时回滚。
        formKey = requireFormKey(formKey);
        if (businessId == null)
        {
            throw new ServiceException("关联表单和业务ID不能为空");
        }
        if (workflowInstanceMapper.selectWorkflowInstanceByBusiness(formKey, businessId) != null)
        {
            throw new ServiceException("该业务单据已存在流程实例");
        }
        SysWorkflowConfigSnapshot published = ensureEnabledWorkflowSnapshot(formKey, createBy);
        JSONObject configSnapshot = JSON.parseObject(published.getConfigSnapshot());
        JSONArray nodes = configSnapshot.getJSONArray("nodes");
        if (nodes == null || nodes.isEmpty())
        {
            throw new ServiceException("Workflow config has no nodes");
        }
        resolveInitiatorAssignees(nodes, createBy);
        applyNodeAssigneeOverrides(nodes, nodeAssigneeOverrides);
        SysWorkflowInstance instance = new SysWorkflowInstance();
        instance.setConfigId(published.getConfigId());
        instance.setFlowCode(published.getFlowCode());
        instance.setFlowName(published.getFlowName());
        instance.setFormKey(formKey);
        instance.setFormType(published.getFormType());
        instance.setVersion(published.getVersion());
        instance.setBusinessId(businessId);
        instance.setBusinessNo(trim(businessNo));
        instance.setConfigSnapshot(configSnapshot.toJSONString());
        instance.setInstanceStatus(WorkflowInstanceStatus.RUNNING.getCode());
        instance.setDelFlag(DEL_FLAG_NORMAL);
        instance.setCreateBy(createBy);
        applyNode(instance, nodes, 0);
        workflowInstanceMapper.insertWorkflowInstance(instance);
        insertLog(instance, null, WorkflowLogEventType.START, WorkflowLogResultType.ADVANCED,
                0, null, createBy, createBy + "发起流程", null);
        return instance;
    }

    @Override
    @Transactional
    public SysWorkflowInstance restartWorkflowInstance(Integer formKey, Long businessId, String businessNo, String createBy,
            Map<Integer, List<Long>> nodeAssigneeOverrides)
    {
        formKey = requireFormKey(formKey);
        if (businessId == null)
        {
            throw new ServiceException("关联表单和业务ID不能为空");
        }
        SysWorkflowInstance existed = workflowInstanceMapper.selectWorkflowInstanceByBusiness(formKey, businessId);
        if (existed == null)
        {
            return startWorkflowInstance(formKey, businessId, businessNo, createBy, nodeAssigneeOverrides);
        }
        SysWorkflowInstance instance = requireLocked(existed.getInstanceId());
        if (!Integer.valueOf(WorkflowInstanceStatus.CANCELLED.getCode()).equals(instance.getInstanceStatus()))
        {
            throw new ServiceException("只有已取消的流程实例才能重新下达");
        }
        SysWorkflowConfigSnapshot published = ensureEnabledWorkflowSnapshot(formKey, createBy);
        JSONObject configSnapshot = JSON.parseObject(published.getConfigSnapshot());
        JSONArray nodes = configSnapshot.getJSONArray("nodes");
        if (nodes == null || nodes.isEmpty())
        {
            throw new ServiceException("Workflow config has no nodes");
        }
        resolveInitiatorAssignees(nodes, createBy);
        applyNodeAssigneeOverrides(nodes, nodeAssigneeOverrides);
        instance.setConfigId(published.getConfigId());
        instance.setFlowCode(published.getFlowCode());
        instance.setFlowName(published.getFlowName());
        instance.setFormType(published.getFormType());
        instance.setVersion(published.getVersion());
        instance.setBusinessNo(trim(businessNo));
        instance.setConfigSnapshot(configSnapshot.toJSONString());
        instance.setCurrentAction(null);
        instance.setInstanceStatus(WorkflowInstanceStatus.RUNNING.getCode());
        instance.setRemark(trim(createBy));
        instance.setUpdateBy(createBy);
        applyNode(instance, nodes, 0);
        workflowInstanceMapper.updateWorkflowInstance(instance);
        insertLog(instance, null, WorkflowLogEventType.START, WorkflowLogResultType.ADVANCED,
                0, null, createBy, createBy + "重新发起流程", null);
        return instance;
    }

    @Override
    @Transactional
    public SysWorkflowInstance advanceWorkflowInstance(Long instanceId, int expectedNodeIndex, String action, Long operatorUserId,
            String operator, String opinion, String updateBy)
    {
        // 行锁与 expectedNodeIndex 双重拦截重复提交；任务状态决定操作者是否仍可办理。
        SysWorkflowInstance instance = requireLocked(instanceId);
        requireExpectedNode(instance, expectedNodeIndex);
        if (!Integer.valueOf(WorkflowInstanceStatus.RUNNING.getCode()).equals(instance.getInstanceStatus()))
        {
            throw new ServiceException("流程实例已结束，不能继续办理");
        }
        action = trim(action);
        JSONArray nodes = readNodes(instance.getConfigSnapshot());
        JSONObject current = nodes.getJSONObject(instance.getCurrentNodeIndex() == null ? 0 : instance.getCurrentNodeIndex());
        if (StringUtils.isEmpty(action))
        {
            throw new ServiceException("流程动作不能为空");
        }
        if (!hasAction(current, action))
        {
            throw new ServiceException("当前节点不允许执行该动作");
        }
        boolean starterSubmitWithoutTask = isStarterSubmitWithoutTask(instance, action);
        SysWorkflowTask task = starterSubmitWithoutTask ? null : requirePendingTask(instance, operatorUserId);
        WorkflowSignMode signMode = WorkflowSignMode.fromCode(current.getInteger("signMode"));
        List<SysWorkflowTask> cancelledTasks = starterSubmitWithoutTask || (task != null && signMode == WorkflowSignMode.OR_SIGN)
                ? workflowTaskMapper.selectPendingWorkflowTasks(instanceId, instance.getCurrentNodeRound(),
                        RECORD_TYPE_TASK, WorkflowTaskStatus.PENDING.getCode()) : List.of();
        String normalizedOpinion = normalizeOpinion(opinion);
        SysWorkflowTask logTask = task == null ? transientTask(instance) : task;
        if (task != null)
        {
            task.setTaskStatus(WorkflowTaskStatus.DONE.getCode());
            task.setActionCode(action);
            task.setOpinion(normalizedOpinion);
            task.setUpdateBy(updateBy);
            workflowTaskMapper.updateWorkflowTask(task);
        }
        instance.setCurrentAction(action);
        instance.setRemark(trim(operator));
        instance.setUpdateBy(updateBy);
        if (task != null && signMode == WorkflowSignMode.ALL_SIGN
                && workflowTaskMapper.countPendingWorkflowTasks(instanceId, instance.getCurrentNodeRound(),
                        RECORD_TYPE_TASK, WorkflowTaskStatus.PENDING.getCode()) > 0)
        {
            // 会签未全部完成时只更新本人的任务和当前待办摘要，不推进实例节点。
            refreshAssigneeSummary(instance);
            workflowInstanceMapper.updateWorkflowInstance(instance);
            insertLog(instance, task, WorkflowLogEventType.fromAction(action), WorkflowLogResultType.HANDLED,
                    0, operatorUserId, operator, WorkflowLogEventType.fromAction(action).getLabel(), normalizedOpinion);
            return instance;
        }
        if (starterSubmitWithoutTask)
        {
            workflowTaskMapper.cancelPendingWorkflowTasks(instanceId, instance.getCurrentNodeRound(), null,
                    WorkflowTaskStatus.CANCELLED.getCode(), WorkflowTaskStatus.PENDING.getCode(), "首节点已提交", updateBy);
            workflowTaskMapper.cancelPendingWorkflowNotices(instanceId, instance.getCurrentNodeRound(),
                    WorkflowTaskStatus.CANCELLED.getCode(), WorkflowTaskStatus.PENDING.getCode(), "首节点已提交", updateBy);
        }
        if (task != null && signMode == WorkflowSignMode.OR_SIGN)
        {
            // 或签由一人完成即流转，同轮其他待办取消但必须保留历史和审计日志。
            workflowTaskMapper.cancelPendingWorkflowTasks(instanceId, instance.getCurrentNodeRound(), task.getTaskId(),
                    WorkflowTaskStatus.CANCELLED.getCode(), WorkflowTaskStatus.PENDING.getCode(),
                    "节点已由" + operator + "办理", updateBy);
        }
        int nextIndex = (instance.getCurrentNodeIndex() == null ? 0 : instance.getCurrentNodeIndex()) + 1;
        if (nextIndex >= nodes.size() || isEndNode(nodes.getJSONObject(nextIndex)))
        {
            if (nextIndex < nodes.size())
            {
                applyNode(instance, nodes, nextIndex);
                setTaskTarget(logTask, instance);
                updateTaskTarget(instance, task);
            }
            instance.setInstanceStatus(WorkflowInstanceStatus.COMPLETED.getCode());
            workflowInstanceMapper.updateWorkflowInstance(instance);
            insertLog(instance, logTask, WorkflowLogEventType.fromAction(action), WorkflowLogResultType.ADVANCED,
                    0, operatorUserId, operator, WorkflowLogEventType.fromAction(action).getLabel(), normalizedOpinion);
            insertCancelledLogs(instance, logTask, cancelledTasks, operator);
            insertLog(instance, null, WorkflowLogEventType.SYSTEM_COMPLETE, WorkflowLogResultType.COMPLETED,
                    1, null, "系统", "流程自动办结", null);
            return instance;
        }
        applyNode(instance, nodes, nextIndex);
        setTaskTarget(logTask, instance);
        updateTaskTarget(instance, task);
        workflowInstanceMapper.updateWorkflowInstance(instance);
        createNodeTasks(instance, nodes.getJSONObject(nextIndex));
        createCcNotificationTasks(instance, nodes.getJSONObject(nextIndex));
        insertLog(instance, logTask, WorkflowLogEventType.fromAction(action), WorkflowLogResultType.ADVANCED,
                0, operatorUserId, operator, WorkflowLogEventType.fromAction(action).getLabel(), normalizedOpinion);
        insertCancelledLogs(instance, logTask, cancelledTasks, operator);
        return instance;
    }

    @Override
    public JSONObject previewSubmit(Integer formKey, Long businessId, Long userId)
    {
        formKey = requireFormKey(formKey);
        if (businessId == null)
        {
            throw new ServiceException("关联表单和业务ID不能为空");
        }
        SysWorkflowInstance instance = workflowInstanceMapper.selectWorkflowInstanceByBusiness(formKey, businessId);
        if (instance == null)
        {
            JSONArray nodes = readNodes(ensureEnabledWorkflowSnapshot(formKey, null).getConfigSnapshot());
            resolveInitiatorAssignees(nodes, userId);
            JSONObject current = nodes.getJSONObject(0);
            if (!hasAction(current, "submit"))
            {
                throw new ServiceException("当前节点不允许执行该动作");
            }
            return previewAdvanceTarget(nodes, 0);
        }
        if (!formKey.equals(normalizeInstanceFormKey(instance)))
        {
            throw new ServiceException("流程实例与业务表单不匹配");
        }
        if (!Integer.valueOf(WorkflowInstanceStatus.RUNNING.getCode()).equals(instance.getInstanceStatus()))
        {
            throw new ServiceException("流程实例已结束，不能继续办理");
        }
        int currentIndex = instance.getCurrentNodeIndex() == null ? 0 : instance.getCurrentNodeIndex();
        JSONArray nodes = readNodes(instance.getConfigSnapshot());
        JSONObject current = nodes.getJSONObject(currentIndex);
        if (!hasAction(current, "submit"))
        {
            throw new ServiceException("当前节点不允许执行该动作");
        }
        SysWorkflowTask task = isStarterSubmitWithoutTask(instance, "submit")
                ? null : requirePendingTask(instance, userId);
        WorkflowSignMode signMode = WorkflowSignMode.fromCode(current.getInteger("signMode"));
        if (task != null && signMode == WorkflowSignMode.ALL_SIGN)
        {
            List<SysWorkflowTask> pending = workflowTaskMapper.selectPendingWorkflowTasks(
                    instance.getInstanceId(), instance.getCurrentNodeRound(), RECORD_TYPE_TASK,
                    WorkflowTaskStatus.PENDING.getCode());
            if (pending.size() > 1)
            {
                return previewStayOnCurrentNode(current, currentIndex, pending, userId);
            }
        }
        return previewAdvanceTarget(nodes, currentIndex);
    }

    private JSONObject previewAdvanceTarget(JSONArray nodes, int currentIndex)
    {
        JSONObject current = nodes.getJSONObject(currentIndex);
        int targetIndex = currentIndex + 1;
        JSONObject preview = previewBase(current, currentIndex, false);
        if (targetIndex >= nodes.size())
        {
            preview.put("completed", true);
            preview.put("targetNodeName", "流程办结");
            preview.put("assignees", new JSONArray());
            return preview;
        }
        JSONObject target = nodes.getJSONObject(targetIndex);
        preview.put("targetNodeCode", nodeCode(target, targetIndex));
        preview.put("targetNodeName", target.getString("name"));
        preview.put("completed", isEndNode(target));
        JSONArray assignees = isEndNode(target) ? new JSONArray() : previewAssignees(target);
        preview.put("assignees", assignees);
        if (!isEndNode(target) && assignees.isEmpty())
        {
            preview.put("emptyReason", "流程节点「" + target.getString("name") + "」未解析到可用办理人");
        }
        return preview;
    }

    private JSONObject previewStayOnCurrentNode(JSONObject current, int currentIndex, List<SysWorkflowTask> pending,
            Long userId)
    {
        JSONObject preview = previewBase(current, currentIndex, true);
        preview.put("targetNodeCode", nodeCode(current, currentIndex));
        preview.put("targetNodeName", current.getString("name"));
        preview.put("completed", false);
        JSONArray assignees = new JSONArray();
        for (SysWorkflowTask task : pending)
        {
            if (userId != null && userId.equals(task.getAssigneeUserId()))
            {
                continue;
            }
            JSONObject item = new JSONObject();
            item.put("userId", task.getAssigneeUserId());
            item.put("userName", task.getAssigneeUserName());
            item.put("roleId", task.getAssigneeRoleId());
            item.put("roleName", task.getAssigneeRoleName());
            assignees.add(item);
        }
        preview.put("assignees", assignees);
        return preview;
    }

    private JSONObject previewBase(JSONObject current, int currentIndex, boolean stayOnCurrentNode)
    {
        JSONObject preview = new JSONObject();
        preview.put("currentNodeCode", nodeCode(current, currentIndex));
        preview.put("currentNodeName", current.getString("name"));
        preview.put("stayOnCurrentNode", stayOnCurrentNode);
        preview.put("completed", false);
        preview.put("emptyReason", "");
        return preview;
    }

    private JSONArray previewAssignees(JSONObject node)
    {
        JSONArray values = new JSONArray();
        JSONArray assignees = node.getJSONArray("assignees");
        if (assignees == null)
        {
            return values;
        }
        for (int i = 0; i < assignees.size(); i++)
        {
            JSONObject source = assignees.getJSONObject(i);
            JSONObject item = new JSONObject();
            item.put("userId", source.getLong("userId"));
            item.put("userName", StringUtils.isEmpty(source.getString("nickName"))
                    ? source.getString("userName") : source.getString("nickName"));
            item.put("roleId", source.getLong("roleId"));
            item.put("roleName", source.getString("roleName"));
            values.add(item);
        }
        return values;
    }

    @Override
    @Transactional
    public SysWorkflowInstance rollbackWorkflowInstance(Long instanceId, int expectedNodeIndex, int targetNodeIndex, String action,
            Long operatorUserId, String operator, String opinion, String updateBy)
    {
        // 退回仅允许上一节点，并无条件取消同轮其他办理人的待办。
        String normalizedOpinion = normalizeOpinion(opinion);
        if (StringUtils.isEmpty(normalizedOpinion))
        {
            throw new ServiceException("退回意见不能为空");
        }
        SysWorkflowInstance instance = requireLocked(instanceId);
        requireExpectedNode(instance, expectedNodeIndex);
        if (!Integer.valueOf(WorkflowInstanceStatus.RUNNING.getCode()).equals(instance.getInstanceStatus()))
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
        List<SysWorkflowTask> cancelledTasks = workflowTaskMapper.selectPendingWorkflowTasks(instanceId,
                instance.getCurrentNodeRound(), RECORD_TYPE_TASK, WorkflowTaskStatus.PENDING.getCode());
        task.setTaskStatus(WorkflowTaskStatus.REJECTED.getCode());
        task.setActionCode(action);
        task.setOpinion(normalizedOpinion);
        task.setUpdateBy(updateBy);
        workflowTaskMapper.updateWorkflowTask(task);
        workflowTaskMapper.cancelPendingWorkflowTasks(instanceId, instance.getCurrentNodeRound(), task.getTaskId(),
                WorkflowTaskStatus.CANCELLED.getCode(), WorkflowTaskStatus.PENDING.getCode(), "节点已退回", updateBy);
        workflowTaskMapper.cancelPendingWorkflowNotices(instanceId, instance.getCurrentNodeRound(),
                WorkflowTaskStatus.CANCELLED.getCode(), WorkflowTaskStatus.PENDING.getCode(), "节点已退回", updateBy);
        instance.setCurrentAction(action);
        instance.setRemark(trim(operator));
        instance.setUpdateBy(updateBy);
        applyNode(instance, nodes, targetNodeIndex);
        task.setToNodeCode(instance.getCurrentNodeCode());
        task.setToNodeName(instance.getCurrentNodeName());
        workflowTaskMapper.updateWorkflowTask(task);
        updateCancelledTaskTarget(instance, task);
        workflowInstanceMapper.updateWorkflowInstance(instance);
        createNodeTasks(instance, nodes.getJSONObject(targetNodeIndex), true);
        createCcNotificationTasks(instance, nodes.getJSONObject(targetNodeIndex));
        insertLog(instance, task, WorkflowLogEventType.fromAction(action), WorkflowLogResultType.REJECTED,
                0, operatorUserId, operator, WorkflowLogEventType.fromAction(action).getLabel(), normalizedOpinion);
        insertCancelledLogs(instance, task, cancelledTasks, operator);
        return instance;
    }

    /** 由流程管理员终止运行中实例，并在同一事务取消待办和写入审计日志。 */
    @Override
    @Transactional
    public SysWorkflowInstance terminateWorkflowInstance(Long instanceId, Long operatorUserId, String operator,
            String reason, String updateBy)
    {
        // 终止和待办取消必须和实例状态、审计日志在同一事务提交。
        String normalizedReason = normalizeOpinion(reason);
        if (StringUtils.isEmpty(normalizedReason))
        {
            throw new ServiceException("终止原因不能为空");
        }
        SysWorkflowInstance instance = requireLocked(instanceId);
        if (!Integer.valueOf(WorkflowInstanceStatus.RUNNING.getCode()).equals(instance.getInstanceStatus()))
        {
            throw new ServiceException("流程实例已结束，不能终止");
        }
        if (!isWorkflowManager(normalizeInstanceFormKey(instance), operatorUserId))
        {
            throw new ServiceException("当前用户不是流程管理员，不能终止流程");
        }
        workflowTaskMapper.cancelPendingWorkflowTasks(instanceId, instance.getCurrentNodeRound(), null,
                WorkflowTaskStatus.CANCELLED.getCode(), WorkflowTaskStatus.PENDING.getCode(), "流程已终止", updateBy);
        workflowTaskMapper.cancelPendingWorkflowNotices(instanceId, instance.getCurrentNodeRound(),
                WorkflowTaskStatus.CANCELLED.getCode(), WorkflowTaskStatus.PENDING.getCode(), "流程已终止", updateBy);
        instance.setCurrentAction("terminate");
        instance.setInstanceStatus(WorkflowInstanceStatus.TERMINATED.getCode());
        instance.setRemark(trim(operator));
        instance.setUpdateBy(updateBy);
        workflowInstanceMapper.updateWorkflowInstance(instance);
        insertLog(instance, null, WorkflowLogEventType.TERMINATE, WorkflowLogResultType.TERMINATED,
                0, operatorUserId, operator, "流程已终止", normalizedReason);
        return instance;
    }

    @Override
    public boolean canWithdrawWorkflowInstance(Long instanceId, Long userId)
    {
        SysWorkflowInstance instance = instanceId == null ? null : workflowInstanceMapper.selectWorkflowInstanceById(instanceId);
        return canWithdrawWorkflowInstance(instance, userId);
    }

    @Override
    @Transactional
    public SysWorkflowInstance withdrawWorkflowInstance(Long instanceId, Long operatorUserId, String operator, String updateBy)
    {
        return cancelWorkflowInstance(instanceId, operatorUserId, operator, updateBy);
    }

    @Override
    @Transactional
    public SysWorkflowInstance cancelWorkflowInstance(Long instanceId, Long operatorUserId, String operator, String updateBy)
    {
        // 撤回只取消当前轮次待办和实例现态，已办任务与日志保留为审计历史。
        SysWorkflowInstance instance = requireLocked(instanceId);
        if (!canWithdrawWorkflowInstance(instance, operatorUserId))
        {
            throw new ServiceException("当前用户不是上一节点实际办理人，不能撤回");
        }
        if (!Integer.valueOf(WorkflowInstanceStatus.RUNNING.getCode()).equals(instance.getInstanceStatus()))
        {
            throw new ServiceException("流程实例已结束，不能撤回");
        }
        JSONArray nodes = readNodes(instance.getConfigSnapshot());
        int currentNodeIndex = instance.getCurrentNodeIndex() == null ? 0 : instance.getCurrentNodeIndex();
        List<SysWorkflowTask> cancelledTasks = workflowTaskMapper.selectPendingWorkflowTasks(instanceId,
                instance.getCurrentNodeRound(), RECORD_TYPE_TASK, WorkflowTaskStatus.PENDING.getCode());
        workflowTaskMapper.cancelPendingWorkflowTasks(instanceId, instance.getCurrentNodeRound(), null,
                WorkflowTaskStatus.CANCELLED.getCode(), WorkflowTaskStatus.PENDING.getCode(), "流程已撤回", updateBy);
        workflowTaskMapper.cancelPendingWorkflowNotices(instanceId, instance.getCurrentNodeRound(),
                WorkflowTaskStatus.CANCELLED.getCode(), WorkflowTaskStatus.PENDING.getCode(), "流程已撤回", updateBy);
        SysWorkflowTask logTask = transientTask(instance);
        instance.setCurrentAction("withdraw");
        instance.setRemark(trim(operator));
        instance.setUpdateBy(updateBy);
        if (currentNodeIndex <= 0)
        {
            instance.setInstanceStatus(WorkflowInstanceStatus.CANCELLED.getCode());
            workflowInstanceMapper.updateWorkflowInstance(instance);
            insertLog(instance, null, WorkflowLogEventType.WITHDRAW, WorkflowLogResultType.CANCELLED,
                    0, operatorUserId, operator, "流程已撤回", null);
            insertWithdrawCancelledLogs(instance, cancelledTasks);
            return instance;
        }
        applyNode(instance, nodes, currentNodeIndex - 1);
        setTaskTarget(logTask, instance);
        workflowInstanceMapper.updateWorkflowInstance(instance);
        createNodeTasks(instance, nodes.getJSONObject(currentNodeIndex - 1), true);
        createCcNotificationTasks(instance, nodes.getJSONObject(currentNodeIndex - 1));
        insertLog(instance, logTask, WorkflowLogEventType.WITHDRAW, WorkflowLogResultType.CANCELLED,
                0, operatorUserId, operator, "流程已撤回", null);
        insertWithdrawCancelledLogs(instance, cancelledTasks);
        return instance;
    }

    private boolean canWithdrawWorkflowInstance(SysWorkflowInstance instance, Long userId)
    {
        if (instance == null || userId == null
                || !Integer.valueOf(WorkflowInstanceStatus.RUNNING.getCode()).equals(instance.getInstanceStatus()))
        {
            return false;
        }
        JSONArray nodes = readNodes(instance.getConfigSnapshot());
        int currentIndex = instance.getCurrentNodeIndex() == null ? 0 : instance.getCurrentNodeIndex();
        Integer currentRound = instance.getCurrentNodeRound();
        if (currentIndex <= 0 || currentIndex >= nodes.size() || currentRound == null || currentRound <= 1)
        {
            return false;
        }
        if (!hasAction(nodes.getJSONObject(currentIndex - 1), "withdraw"))
        {
            return false;
        }
        Long actualSubmitter = previousAdvancedOperator(instance.getInstanceId(), currentIndex - 1, currentRound - 1);
        return userId.equals(actualSubmitter);
    }

    private Long previousAdvancedOperator(Long instanceId, int nodeIndex, int nodeRound)
    {
        Long operatorUserId = null;
        Long latestLogId = null;
        List<SysWorkflowLog> logs = workflowLogMapper.selectWorkflowLogsByInstanceId(instanceId);
        if (logs == null)
        {
            return null;
        }
        for (SysWorkflowLog log : logs)
        {
            if (log == null
                    || !Integer.valueOf(nodeIndex).equals(log.getNodeIndex())
                    || !Integer.valueOf(nodeRound).equals(log.getNodeRound())
                    || !Integer.valueOf(WorkflowLogResultType.ADVANCED.getCode()).equals(log.getResultType())
                    || !isForwardSubmitLog(log))
            {
                continue;
            }
            if (latestLogId == null || (log.getLogId() != null && log.getLogId() > latestLogId))
            {
                latestLogId = log.getLogId();
                operatorUserId = log.getOperatorUserId();
            }
        }
        return operatorUserId;
    }

    private boolean isForwardSubmitLog(SysWorkflowLog log)
    {
        return Integer.valueOf(WorkflowLogEventType.SUBMIT.getCode()).equals(log.getEventType())
                || Integer.valueOf(WorkflowLogEventType.APPROVE.getCode()).equals(log.getEventType());
    }

    @Override
    public List<SysWorkflowTask> selectWorkflowTaskHistory(Long instanceId)
    {
        requireExisting(instanceId);
        return workflowTaskMapper.selectWorkflowTaskHistory(instanceId);
    }

    @Override
    public List<SysWorkflowTask> selectPendingTaskNotices(Long userId)
    {
        if (userId == null) throw new ServiceException("用户ID不能为空");
        return workflowTaskMapper.selectPendingTaskNotices(userId, WorkflowTaskStatus.PENDING.getCode(),
                RECORD_TYPE_TASK, RECORD_TYPE_CC_NOTICE, WorkflowTaskStatus.REJECTED.getCode(),
                WorkflowInstanceStatus.COMPLETED.getCode(), WorkflowInstanceStatus.TERMINATED.getCode(),
                WorkflowInstanceStatus.CANCELLED.getCode(), WorkflowInstanceStatus.COMPLETED.getTaskNodeLabel(),
                WorkflowInstanceStatus.TERMINATED.getTaskNodeLabel(), WorkflowInstanceStatus.CANCELLED.getTaskNodeLabel(),
                BusinessFormKey.NUCLEAR_QUALITY_PLAN.code(),
                BusinessFormKey.CNNC_QUALITY_PLAN_CHANGE.code());
    }

    @Override
    public List<SysWorkflowTask> selectWorkflowTaskPage(Long userId, SysWorkflowTask query)
    {
        if (userId == null) throw new ServiceException("用户ID不能为空");
        SysWorkflowTask safeQuery = query == null ? new SysWorkflowTask() : query;
        normalizeWorkflowTaskPageScope(safeQuery);
        safeQuery.setFilter(trimToNull(safeQuery.getFilter()));
        safeQuery.setPriority(normalizeWorkbenchPriority(safeQuery.getPriority()));
        return workflowTaskMapper.selectWorkflowTaskPage(userId, safeQuery, WorkflowTaskStatus.PENDING.getCode(),
                WorkflowTaskStatus.DONE.getCode(), RECORD_TYPE_TASK, RECORD_TYPE_CC_NOTICE,
                WorkflowTaskStatus.REJECTED.getCode(), READ_STATUS_UNREAD,
                WorkflowInstanceStatus.COMPLETED.getCode(), WorkflowInstanceStatus.TERMINATED.getCode(),
                WorkflowInstanceStatus.CANCELLED.getCode(), WorkflowInstanceStatus.COMPLETED.getTaskNodeLabel(),
                WorkflowInstanceStatus.TERMINATED.getTaskNodeLabel(), WorkflowInstanceStatus.CANCELLED.getTaskNodeLabel(),
                BusinessFormKey.NUCLEAR_QUALITY_PLAN.code(),
                BusinessFormKey.CNNC_QUALITY_PLAN_CHANGE.code());
    }

    @Override
    public SysWorkflowTask selectWorkflowTaskSummary(Long userId)
    {
        if (userId == null) throw new ServiceException("用户ID不能为空");
        Date todayStart = dayStart(0);
        SysWorkflowTask summary = workflowTaskMapper.selectWorkflowTaskSummary(userId,
                WorkflowTaskStatus.PENDING.getCode(), WorkflowTaskStatus.DONE.getCode(),
                RECORD_TYPE_TASK, RECORD_TYPE_CC_NOTICE, READ_STATUS_UNREAD,
                BusinessFormKey.RCA.code(), BusinessFormKey.WITNESS_NOTICE.code(),
                BusinessFormKey.INTERNAL_WITNESS_PLAN.code(), dayStart(-1), todayStart, dayStart(1),
                monthStart(-1), monthStart(0), monthStart(1));
        return summary == null ? new SysWorkflowTask() : summary;
    }

    /** 统一列表 tab 参数，避免前端大小写或空格导致“已办”误落到待办查询。 */
    private void normalizeWorkflowTaskPageScope(SysWorkflowTask query)
    {
        String scope = query.getScope();
        if (StringUtils.isEmpty(scope))
        {
            query.setScope("todo");
            return;
        }
        scope = scope.trim().toLowerCase(Locale.ROOT);
        query.setScope("notice".equals(scope) || "done".equals(scope) ? scope : "todo");
    }

    /** 工作台优先级只使用现有逾期能力派生，不接受前端传入的任意 SQL 条件。 */
    private String normalizeWorkbenchPriority(String priority)
    {
        if (StringUtils.isEmpty(priority))
        {
            return null;
        }
        String value = priority.trim().toLowerCase(Locale.ROOT);
        return "high".equals(value) || "normal".equals(value) ? value : null;
    }

    @Override
    public int markWorkflowTaskRead(Long taskId, Long userId)
    {
        if (taskId == null || userId == null) throw new ServiceException("任务和用户ID不能为空");
        return workflowTaskMapper.markWorkflowTaskRead(taskId, userId, WorkflowTaskStatus.PENDING.getCode());
    }

    @Override
    public int markWorkflowTaskUnread(Long taskId, Long userId)
    {
        if (taskId == null || userId == null) throw new ServiceException("任务和用户ID不能为空");
        return workflowTaskMapper.markWorkflowTaskUnread(taskId, userId, WorkflowTaskStatus.PENDING.getCode());
    }

    @Override
    public int markWorkflowTasksRead(Long[] taskIds, Long userId)
    {
        if (taskIds == null || taskIds.length == 0 || userId == null) throw new ServiceException("任务和用户ID不能为空");
        return workflowTaskMapper.markWorkflowTasksRead(taskIds, userId, WorkflowTaskStatus.PENDING.getCode());
    }

    @Override
    public int markAllWorkflowTasksRead(Long userId)
    {
        if (userId == null) throw new ServiceException("用户ID不能为空");
        return workflowTaskMapper.markAllWorkflowTasksRead(userId, WorkflowTaskStatus.PENDING.getCode());
    }

    @Override
    public List<SysWorkflowLog> selectWorkflowLogList(SysWorkflowLog workflowLog)
    {
        return workflowLogMapper.selectWorkflowLogList(workflowLog == null ? new SysWorkflowLog() : workflowLog);
    }

    @Override
    public List<SysWorkflowLog> selectWorkflowLogsByInstanceId(Long instanceId)
    {
        requireExisting(instanceId);
        return workflowLogMapper.selectWorkflowLogsByInstanceId(instanceId);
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
                instance.getInstanceId(), instance.getCurrentNodeRound(), userId, RECORD_TYPE_TASK,
                WorkflowTaskStatus.PENDING.getCode());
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
                instance.getCurrentNodeCode(), instance.getCurrentNodeName(), WorkflowTaskStatus.CANCELLED.getCode(),
                RECORD_TYPE_TASK);
    }

    private boolean isStarterSubmitWithoutTask(SysWorkflowInstance instance, String action)
    {
        return "submit".equals(action)
                && (instance.getCurrentNodeIndex() == null || Integer.valueOf(0).equals(instance.getCurrentNodeIndex()));
    }

    private SysWorkflowTask transientTask(SysWorkflowInstance instance)
    {
        // 首节点提交没有真实待办，用临时任务快照保留日志的来源节点。
        SysWorkflowTask task = new SysWorkflowTask();
        task.setInstanceId(instance.getInstanceId());
        task.setNodeRound(instance.getCurrentNodeRound());
        task.setNodeIndex(instance.getCurrentNodeIndex());
        task.setNodeCode(instance.getCurrentNodeCode());
        task.setNodeName(instance.getCurrentNodeName());
        task.setSignMode(WorkflowSignMode.OR_SIGN.getCode());
        return task;
    }

    private void setTaskTarget(SysWorkflowTask task, SysWorkflowInstance instance)
    {
        if (task == null) return;
        task.setToNodeCode(instance.getCurrentNodeCode());
        task.setToNodeName(instance.getCurrentNodeName());
    }

    private void updateTaskTarget(SysWorkflowInstance instance, SysWorkflowTask task)
    {
        if (task == null) return;
        setTaskTarget(task, instance);
        workflowTaskMapper.updateWorkflowTask(task);
        updateCancelledTaskTarget(instance, task);
    }

    private void insertCancelledLogs(SysWorkflowInstance instance, SysWorkflowTask handledTask,
            List<SysWorkflowTask> candidates, String operator)
    {
        // 或签或退回会批量取消同轮其他待办，逐人记录才能保留完整审计轨迹。
        if (handledTask == null || candidates == null) return;
        for (SysWorkflowTask cancelled : candidates)
        {
            if (cancelled.getTaskId() == null || cancelled.getTaskId().equals(handledTask.getTaskId())) continue;
            cancelled.setToNodeCode(instance.getCurrentNodeCode());
            cancelled.setToNodeName(instance.getCurrentNodeName());
            insertLog(instance, cancelled, WorkflowLogEventType.SYSTEM_CANCEL, WorkflowLogResultType.CANCELLED,
                    1, null, "系统", "因" + operator + "已办理，" + cancelled.getAssigneeUserName() + "的待办已取消", null);
        }
    }

    private void insertWithdrawCancelledLogs(SysWorkflowInstance instance, List<SysWorkflowTask> candidates)
    {
        if (candidates == null) return;
        for (SysWorkflowTask cancelled : candidates)
        {
            setTaskTarget(cancelled, instance);
            insertLog(instance, cancelled, WorkflowLogEventType.SYSTEM_CANCEL, WorkflowLogResultType.CANCELLED,
                    1, null, "系统", "因流程撤回，" + cancelled.getAssigneeUserName() + "的待办已取消", null);
        }
    }

    private void insertLog(SysWorkflowInstance instance, SysWorkflowTask task, WorkflowLogEventType event,
            WorkflowLogResultType result, int operatorType, Long operatorUserId, String operator,
            String content, String opinion)
    {
        // 所有快照与任务/实例状态在同一事务写入，避免流程成功但审计日志缺失。
        SysWorkflowLog log = new SysWorkflowLog();
        log.setInstanceId(instance.getInstanceId());
        log.setTaskId(task == null ? null : task.getTaskId());
        log.setConfigId(instance.getConfigId());
        log.setFlowCode(instance.getFlowCode());
        log.setFlowName(instance.getFlowName());
        log.setFlowVersion(instance.getVersion());
        log.setFormKey(instance.getFormKey());
        log.setBusinessId(instance.getBusinessId());
        log.setBusinessNo(instance.getBusinessNo());
        log.setNodeRound(task == null ? instance.getCurrentNodeRound() : task.getNodeRound());
        log.setNodeIndex(task == null || task.getNodeIndex() == null ? instance.getCurrentNodeIndex() : task.getNodeIndex());
        log.setNodeCode(task == null || StringUtils.isEmpty(task.getNodeCode()) ? instance.getCurrentNodeCode() : task.getNodeCode());
        log.setNodeName(task == null || StringUtils.isEmpty(task.getNodeName()) ? instance.getCurrentNodeName() : task.getNodeName());
        log.setNodeType(logNodeType(instance, task));
        log.setToNodeCode(task == null ? instance.getCurrentNodeCode() : task.getToNodeCode());
        log.setToNodeName(task == null ? instance.getCurrentNodeName() : task.getToNodeName());
        SysUser operatorUser = workflowLogOperatorUser(operatorType, operatorUserId, operator);
        log.setOperatorType(operatorType);
        log.setOperatorUserId(operatorUserId == null && operatorUser != null ? operatorUser.getUserId() : operatorUserId);
        log.setOperatorUserName(workflowLogOperatorName(operatorUser, operator));
        log.setOperatorRoleId(task == null ? null : task.getAssigneeRoleId());
        log.setOperatorRoleName(task == null ? null : task.getAssigneeRoleName());
        log.setEventType(event.getCode());
        log.setResultType(result.getCode());
        String target = task == null ? null : trim(task.getToNodeName());
        log.setProcessContent(StringUtils.isEmpty(target) ? content : content + "，流转至" + target);
        log.setOpinion(opinion);
        log.setRecordType(0);
        log.setDelFlag(DEL_FLAG_NORMAL);
        workflowLogMapper.insertWorkflowLog(log);
    }

    private SysUser workflowLogOperatorUser(int operatorType, Long operatorUserId, String operator)
    {
        // 人工流程日志展示用户名称；系统日志保持固定“系统”，避免把系统文案当账号反查。
        if (operatorType != 0) return null;
        if (operatorUserId != null) return userMapper.selectUserById(operatorUserId);
        String userName = trim(operator);
        return StringUtils.isEmpty(userName) ? null : userMapper.selectUserByUserName(userName);
    }

    private String workflowLogOperatorName(SysUser user, String operator)
    {
        if (user == null) return trim(operator);
        String nickName = trim(user.getNickName());
        if (!StringUtils.isEmpty(nickName)) return nickName;
        String userName = trim(user.getUserName());
        return StringUtils.isEmpty(userName) ? trim(operator) : userName;
    }

    private Integer logNodeType(SysWorkflowInstance instance, SysWorkflowTask task)
    {
        // 实例可能已流转到目标节点，因此从冻结快照按原任务序号恢复处理节点类型。
        Integer index = task == null ? instance.getCurrentNodeIndex() : task.getNodeIndex();
        JSONArray nodes = readNodes(instance.getConfigSnapshot());
        if (index == null || index < 0 || index >= nodes.size()) return instance.getCurrentNodeType();
        return WorkflowNodeType.fromValue(nodes.getJSONObject(index).get("type")).getCode();
    }

    private void createNodeTasks(SysWorkflowInstance instance, JSONObject node)
    {
        createNodeTasks(instance, node, false);
    }

    private void createNodeTasks(SysWorkflowInstance instance, JSONObject node, boolean fallbackToCreator)
    {
        // 每位明确用户一条任务，角色和部门快照仅用于展示，不参与运行时再次匹配。
        if (isEndNode(node)) return;
        JSONArray assignees = node.getJSONArray("assignees");
        if (assignees == null || assignees.isEmpty())
        {
            if (fallbackToCreator)
            {
                SysWorkflowTask task = creatorFallbackTask(instance, node);
                workflowTaskMapper.insertWorkflowTasks(List.of(task));
                return;
            }
            if (Integer.valueOf(0).equals(instance.getCurrentNodeIndex())) return;
            throw new ServiceException("流程节点「" + node.getString("name") + "」未解析到可用办理人");
        }
        List<SysWorkflowTask> tasks = new ArrayList<>();
        for (int i = 0; i < assignees.size(); i++)
        {
            JSONObject assignee = assignees.getJSONObject(i);
            SysWorkflowTask task = new SysWorkflowTask();
            task.setInstanceId(instance.getInstanceId());
            task.setRecordType(RECORD_TYPE_TASK);
            task.setNodeRound(instance.getCurrentNodeRound());
            task.setNodeIndex(instance.getCurrentNodeIndex());
            task.setNodeCode(instance.getCurrentNodeCode());
            task.setNodeName(instance.getCurrentNodeName());
            task.setSignMode(WorkflowSignMode.fromCode(node.getInteger("signMode")).getCode());
            task.setAssigneeUserId(assignee.getLong("userId"));
            task.setAssigneeUserName(StringUtils.isEmpty(assignee.getString("nickName"))
                    ? assignee.getString("userName") : assignee.getString("nickName"));
            task.setAssigneeRoleId(assignee.getLong("roleId"));
            task.setAssigneeRoleName(assignee.getString("roleName"));
            task.setTaskStatus(WorkflowTaskStatus.PENDING.getCode());
            task.setFormKey(instance.getFormKey());
            task.setDueTime(resolveDueTime(node));
            task.setDelFlag(DEL_FLAG_NORMAL);
            tasks.add(task);
        }
        workflowTaskMapper.insertWorkflowTasks(tasks);
    }

    private SysWorkflowTask creatorFallbackTask(SysWorkflowInstance instance, JSONObject node)
    {
        // 退回/撤回到未配置办理人的节点时，按业务规则把待办交回流程发起人。
        String createBy = trim(instance.getCreateBy());
        SysUser user = StringUtils.isEmpty(createBy) ? null : userMapper.selectUserByUserName(createBy);
        if (user == null || user.getUserId() == null)
        {
            throw new ServiceException("流程节点「" + node.getString("name") + "」未配置办理人，且无法找到流程发起人");
        }
        SysWorkflowTask task = new SysWorkflowTask();
        task.setInstanceId(instance.getInstanceId());
        task.setRecordType(RECORD_TYPE_TASK);
        task.setNodeRound(instance.getCurrentNodeRound());
        task.setNodeIndex(instance.getCurrentNodeIndex());
        task.setNodeCode(instance.getCurrentNodeCode());
        task.setNodeName(instance.getCurrentNodeName());
        task.setSignMode(WorkflowSignMode.fromCode(node.getInteger("signMode")).getCode());
        task.setAssigneeUserId(user.getUserId());
        task.setAssigneeUserName(StringUtils.isEmpty(user.getNickName()) ? user.getUserName() : user.getNickName());
        task.setTaskStatus(WorkflowTaskStatus.PENDING.getCode());
        task.setFormKey(instance.getFormKey());
        task.setDueTime(resolveDueTime(node));
        task.setDelFlag(DEL_FLAG_NORMAL);
        return task;
    }

    private void createCcNotificationTasks(SysWorkflowInstance instance, JSONObject node)
    {
        // 抄送只在到达审批节点时生成通知记录，不参与办理任务匹配或会签/或签流转。
        if (!isApprovalNode(node))
        {
            return;
        }
        JSONArray assignees = node.getJSONArray("ccAssignees");
        if (assignees == null || assignees.isEmpty())
        {
            return;
        }
        List<SysWorkflowTask> tasks = new ArrayList<>();
        for (int i = 0; i < assignees.size(); i++)
        {
            JSONObject assignee = assignees.getJSONObject(i);
            Long userId = assignee.getLong("userId");
            if (userId == null)
            {
                continue;
            }
            SysWorkflowTask task = new SysWorkflowTask();
            task.setInstanceId(instance.getInstanceId());
            task.setRecordType(RECORD_TYPE_CC_NOTICE);
            task.setNodeRound(instance.getCurrentNodeRound());
            task.setNodeIndex(instance.getCurrentNodeIndex());
            task.setNodeCode(instance.getCurrentNodeCode());
            task.setNodeName(instance.getCurrentNodeName());
            task.setSignMode(WorkflowSignMode.OR_SIGN.getCode());
            task.setAssigneeUserId(userId);
            task.setAssigneeUserName(StringUtils.isEmpty(assignee.getString("nickName"))
                    ? assignee.getString("userName") : assignee.getString("nickName"));
            task.setAssigneeRoleId(assignee.getLong("roleId"));
            task.setAssigneeRoleName(assignee.getString("roleName"));
            task.setTaskStatus(WorkflowTaskStatus.PENDING.getCode());
            task.setActionCode("cc");
            task.setFormKey(instance.getFormKey());
            task.setRemark("抄送通知");
            task.setDelFlag(DEL_FLAG_NORMAL);
            tasks.add(task);
        }
        if (!tasks.isEmpty())
        {
            workflowTaskMapper.insertWorkflowTasks(tasks);
        }
    }

    /** 任务统计只按预计算截止时间过滤；节点未配置时限时不参与逾期索引查询。 */
    private Date resolveDueTime(JSONObject node)
    {
        Integer deadlineDays = node.getInteger("deadlineDays");
        if (deadlineDays == null || deadlineDays <= 0)
        {
            return null;
        }
        Calendar calendar = Calendar.getInstance();
        calendar.add(Calendar.DAY_OF_MONTH, deadlineDays);
        return calendar.getTime();
    }

    private Date dayStart(int offsetDays)
    {
        Calendar calendar = Calendar.getInstance();
        truncateTime(calendar);
        calendar.add(Calendar.DAY_OF_MONTH, offsetDays);
        return calendar.getTime();
    }

    private Date monthStart(int offsetMonths)
    {
        Calendar calendar = Calendar.getInstance();
        truncateTime(calendar);
        calendar.set(Calendar.DAY_OF_MONTH, 1);
        calendar.add(Calendar.MONTH, offsetMonths);
        return calendar.getTime();
    }

    private void truncateTime(Calendar calendar)
    {
        calendar.set(Calendar.HOUR_OF_DAY, 0);
        calendar.set(Calendar.MINUTE, 0);
        calendar.set(Calendar.SECOND, 0);
        calendar.set(Calendar.MILLISECOND, 0);
    }

    private void refreshAssigneeSummary(SysWorkflowInstance instance)
    {
        List<SysWorkflowTask> tasks = workflowTaskMapper.selectPendingWorkflowTasks(instance.getInstanceId(),
                instance.getCurrentNodeRound(), RECORD_TYPE_TASK, WorkflowTaskStatus.PENDING.getCode());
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
        // 节点摘要直接读取已冻结人员，不在运行时按角色、部门或姓名重新解析。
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
        if (snapshots != null)
        {
            return new Assignee("", "");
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
        // 冻结后的 assignees/ccAssignees 是实例运行唯一依据，不再按姓名或组织回查。
        JSONObject config = JSON.parseObject(configJson);
        JSONArray nodes = config.getJSONArray("nodes");
        if (nodes == null || nodes.isEmpty())
        {
            throw new ServiceException("流程配置未包含节点");
        }
        boolean firstNonEndNodeSeen = false;
        for (int i = 0; i < nodes.size(); i++)
        {
            JSONObject node = nodes.getJSONObject(i);
            if (!isEndNode(node))
            {
                boolean firstNonEndNode = !firstNonEndNodeSeen;
                firstNonEndNodeSeen = true;
                String strategy = operatorStrategy(node);
                if (OPERATOR_STRATEGY_ALL.equals(strategy) && !firstNonEndNode)
                {
                    throw new ServiceException("流程节点「" + node.getString("name") + "」不能选择所有人办理人");
                }
                JSONArray assignees = resolveAssigneeSnapshots(node);
                if (!OPERATOR_STRATEGY_ALL.equals(strategy) && !OPERATOR_STRATEGY_INITIATOR.equals(strategy) && assignees.isEmpty())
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
        addAssignees(assignees, toLongList(node.getJSONArray("ccTargetIds")), null);
        JSONArray array = new JSONArray();
        array.addAll(assignees.values());
        return array;
    }

    private JSONArray resolveAssigneeSnapshots(JSONObject node)
    {
        String strategy = operatorStrategy(node);
        if (OPERATOR_STRATEGY_ALL.equals(strategy) || OPERATOR_STRATEGY_INITIATOR.equals(strategy))
        {
            return new JSONArray();
        }
        Map<Long, JSONObject> assignees = new LinkedHashMap<>();
        addConfiguredAssigneeSnapshots(assignees, node);
        JSONArray array = new JSONArray();
        array.addAll(assignees.values());
        return array;
    }

    private void addConfiguredAssigneeSnapshots(Map<Long, JSONObject> assignees, JSONObject node)
    {
        // 运行快照只读取当前激活策略，配置页未保存的切换缓存不能参与待办生成。
        for (JSONObject config : orderedOperatorConfigs(node))
        {
            addAssigneeSnapshots(assignees, config);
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
                    addAssignees(assignees, staffIds, getLong(rule, "roleId"), rule.getString("role"));
                }
            }
        }
        List<Long> operatorUserIds = toLongList(config.getJSONArray("operatorUserIds"));
        if (!operatorUserIds.isEmpty())
        {
            addAssignees(assignees, operatorUserIds, getLong(config, "roleId"), config.getString("role"));
        }
    }

    private void addConfiguredAssigneeValues(JSONObject node, List<String> assigneeIds, List<String> assigneeNames)
    {
        for (JSONObject config : orderedOperatorConfigs(node))
        {
            addAssigneeValues(config, assigneeIds, assigneeNames);
        }
    }

    private JSONObject activeOperatorConfig(JSONObject node)
    {
        String strategy = operatorStrategy(node);
        JSONObject configs = node.getJSONObject("operatorConfigs");
        JSONObject config = configs == null ? null : configs.getJSONObject(strategy);
        return config == null ? node : config;
    }

    private String operatorStrategy(JSONObject node)
    {
        return StringUtils.defaultIfEmpty(trim(node.getString("operatorStrategy")), "role");
    }

    private List<JSONObject> orderedOperatorConfigs(JSONObject node)
    {
        return List.of(activeOperatorConfig(node));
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

    private void resolveInitiatorAssignees(JSONArray nodes, String createBy)
    {
        JSONArray initiatorAssignees = null;
        for (int i = 0; i < nodes.size(); i++)
        {
            JSONObject node = nodes.getJSONObject(i);
            if (!isEndNode(node) && OPERATOR_STRATEGY_INITIATOR.equals(operatorStrategy(node)))
            {
                if (initiatorAssignees == null)
                {
                    initiatorAssignees = resolveInitiatorAssigneeArray(createBy);
                }
                node.put("assignees", copyAssigneeArray(initiatorAssignees));
            }
        }
    }

    private void resolveInitiatorAssignees(JSONArray nodes, Long userId)
    {
        JSONArray initiatorAssignees = null;
        for (int i = 0; i < nodes.size(); i++)
        {
            JSONObject node = nodes.getJSONObject(i);
            if (!isEndNode(node) && OPERATOR_STRATEGY_INITIATOR.equals(operatorStrategy(node)))
            {
                if (initiatorAssignees == null)
                {
                    initiatorAssignees = resolveAssigneeArrayByUserId(userId);
                }
                node.put("assignees", copyAssigneeArray(initiatorAssignees));
            }
        }
    }

    private JSONArray resolveInitiatorAssigneeArray(String createBy)
    {
        SysUser user = StringUtils.isEmpty(trim(createBy)) ? null : userMapper.selectUserByUserName(createBy);
        if (user == null || user.getUserId() == null)
        {
            throw new ServiceException("流程发起人办理人未解析到有效用户");
        }
        return resolveAssigneeArrayByUserId(user.getUserId());
    }

    private JSONArray resolveAssigneeArrayByUserId(Long userId)
    {
        if (userId == null)
        {
            throw new ServiceException("流程发起人办理人未解析到有效用户");
        }
        Map<Long, JSONObject> assignees = new LinkedHashMap<>();
        addAssignees(assignees, List.of(userId), null);
        if (assignees.isEmpty())
        {
            throw new ServiceException("流程发起人办理人未解析到正常启用用户");
        }
        JSONArray array = new JSONArray();
        array.addAll(assignees.values());
        return array;
    }

    private JSONArray copyAssigneeArray(JSONArray source)
    {
        JSONArray copy = new JSONArray();
        for (int i = 0; i < source.size(); i++)
        {
            copy.add(JSON.parseObject(source.getJSONObject(i).toJSONString()));
        }
        return copy;
    }

    private void applyNodeAssigneeOverrides(JSONArray nodes, Map<Integer, List<Long>> nodeAssigneeOverrides)
    {
        if (nodeAssigneeOverrides == null || nodeAssigneeOverrides.isEmpty())
        {
            return;
        }
        for (Map.Entry<Integer, List<Long>> entry : nodeAssigneeOverrides.entrySet())
        {
            Integer index = entry.getKey();
            if (index == null || index < 0 || index >= nodes.size())
            {
                throw new ServiceException("Invalid workflow node assignee override");
            }
            JSONObject node = nodes.getJSONObject(index);
            Map<Long, JSONObject> assignees = new LinkedHashMap<>();
            addAssignees(assignees, entry.getValue(), node.getString("role"));
            if (assignees.isEmpty())
            {
                String nodeName = StringUtils.defaultIfEmpty(trim(node.getString("name")), String.valueOf(index + 1));
                throw new ServiceException("Workflow node " + nodeName + " has no available assignee");
            }
            JSONArray overridden = new JSONArray();
            overridden.addAll(assignees.values());
            node.put("assignees", overridden);
        }
    }

    private void addAssignees(Map<Long, JSONObject> target, List<Long> userIds, String roleName)
    {
        addAssignees(target, userIds, null, roleName);
    }

    private void addAssignees(Map<Long, JSONObject> target, List<Long> userIds, Long roleId, String roleName)
    {
        // 发布时校验用户仍存在且可用，同时保存名称和角色用于历史展示。
        if (userIds == null || userIds.isEmpty())
        {
            return;
        }
        addResolvedAssignees(target, userMapper.selectWorkflowAssignees(userIds), roleId, roleName);
    }

    private void addResolvedAssignees(Map<Long, JSONObject> target, List<SysUser> users, Long roleId, String roleName)
    {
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
            if (!StringUtils.isEmpty(roleName))
            {
                item.put("roleName", roleName);
            }
            if (roleId != null)
            {
                item.put("roleId", roleId);
            }
            target.put(user.getUserId(), item);
        }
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

    private boolean isApprovalNode(JSONObject node)
    {
        if (node == null)
        {
            return false;
        }
        try
        {
            return WorkflowNodeType.APPROVAL == WorkflowNodeType.fromValue(node.get("type"));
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

    private Integer normalizeInstanceFormKey(SysWorkflowInstance instance)
    {
        return requireFormKey(instance == null ? null : instance.getFormKey());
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
        workflowInstance.setBusinessNo(trimToNull(workflowInstance.getBusinessNo()));
        workflowInstance.setFilter(trimToNull(workflowInstance.getFilter()));
        workflowInstance.getParams().put("filterInstanceStatusCodes",
                WorkflowInstanceStatus.matchingCodes(workflowInstance.getFilter()));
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
