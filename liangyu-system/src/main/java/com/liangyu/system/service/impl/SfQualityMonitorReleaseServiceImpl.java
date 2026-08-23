package com.liangyu.system.service.impl;

import com.alibaba.fastjson2.JSON;
import com.alibaba.fastjson2.JSONArray;
import com.alibaba.fastjson2.JSONObject;
import com.liangyu.common.exception.ServiceException;
import com.liangyu.common.utils.StringUtils;
import com.liangyu.common.utils.poi.ExcelUtil;
import com.liangyu.system.domain.SfQualityMonitorRelease;
import com.liangyu.system.domain.SysWorkflowInstance;
import com.liangyu.system.domain.SysWorkflowTask;
import com.liangyu.system.domain.vo.SfQualityMonitorReleaseExportVo;
import com.liangyu.system.enums.BusinessFormKey;
import com.liangyu.system.enums.QualityMonitorReleaseStage;
import com.liangyu.system.enums.QualityMonitorReleaseStatus;
import com.liangyu.system.enums.WorkflowInstanceStatus;
import com.liangyu.system.enums.WorkflowNodeType;
import com.liangyu.system.mapper.SfQualityMonitorReleaseMapper;
import com.liangyu.system.service.ISfQualityMonitorReleaseService;
import com.liangyu.system.service.ISysFormCodeService;
import com.liangyu.system.service.ISysWorkflowInstanceService;
import jakarta.servlet.http.HttpServletResponse;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

/** 质量监装放行实现：按节点校验业务表单，并将流转委托通用流程服务。 */
@Service
public class SfQualityMonitorReleaseServiceImpl implements ISfQualityMonitorReleaseService
{
    private static final Integer FORM_KEY = BusinessFormKey.QUALITY_RELEASE.code();
    private static final int STATUS_DRAFT = QualityMonitorReleaseStatus.DRAFT.getCode();
    private static final int STATUS_PROCESSING = QualityMonitorReleaseStatus.PROCESSING.getCode();
    private static final int STATUS_QUALITY_CLOSED = QualityMonitorReleaseStatus.QUALITY_CLOSED.getCode();
    private static final int STATUS_MONITOR_PROCESSING = QualityMonitorReleaseStatus.MONITOR_PROCESSING.getCode();
    private static final int STATUS_MONITOR_CLOSED = QualityMonitorReleaseStatus.MONITOR_CLOSED.getCode();
    private static final int STATUS_TERMINATED = QualityMonitorReleaseStatus.TERMINATED.getCode();
    private static final int STAGE_LOGISTICS_START = QualityMonitorReleaseStage.LOGISTICS_START.getCode();
    private static final int STAGE_RELEASE_PREPARATION = QualityMonitorReleaseStage.RELEASE_PREPARATION.getCode();
    private static final int STAGE_EXTERNAL_EXECUTION = QualityMonitorReleaseStage.EXTERNAL_EXECUTION.getCode();
    private static final int STAGE_APPROVAL_CLOSE = QualityMonitorReleaseStage.APPROVAL_CLOSE.getCode();
    private static final int STAGE_MONITOR_PREPARATION = QualityMonitorReleaseStage.MONITOR_PREPARATION.getCode();
    private static final int STAGE_MONITOR_RETURN = QualityMonitorReleaseStage.MONITOR_RETURN.getCode();
    private static final int STAGE_MONITOR_APPROVAL_CLOSE = QualityMonitorReleaseStage.MONITOR_APPROVAL_CLOSE.getCode();
    private static final int STAGE_COMPLETED = QualityMonitorReleaseStage.COMPLETED.getCode();

    @Autowired
    private SfQualityMonitorReleaseMapper releaseMapper;

    @Autowired
    private ISysFormCodeService formCodeService;

    @Autowired
    private ISysWorkflowInstanceService workflowInstanceService;

    @Override
    public List<SfQualityMonitorRelease> selectQualityMonitorReleaseList(SfQualityMonitorRelease release)
    {
        normalizeQuery(release);
        return releaseMapper.selectQualityMonitorReleaseList(release);
    }

    @Override
    public List<SfQualityMonitorReleaseExportVo> selectQualityMonitorReleaseExportList(SfQualityMonitorRelease release)
    {
        List<SfQualityMonitorReleaseExportVo> rows = new ArrayList<>();
        for (SfQualityMonitorRelease item : selectQualityMonitorReleaseList(release))
        {
            SfQualityMonitorReleaseExportVo row = new SfQualityMonitorReleaseExportVo();
            row.setReleaseNo(item.getReleaseNo());
            row.setProjectName(item.getProjectName());
            row.setContractNo(item.getContractNo());
            row.setPurchasePackageNo(item.getPurchasePackageNo());
            row.setBoxNo(item.getBoxNo());
            row.setSupplier(item.getSupplier());
            row.setManufacturer(item.getManufacturer());
            row.setInitiator(item.getInitiator());
            row.setReleaseConclusion(item.getReleaseConclusion());
            row.setEnableMonitor(yesNoLabel(item.getEnableMonitor()));
            row.setStatus(statusLabel(item.getStatus()));
            row.setUpdateTime(item.getUpdateTime() == null ? item.getCreateTime() : item.getUpdateTime());
            rows.add(row);
        }
        return rows;
    }

    @Override
    public SfQualityMonitorRelease selectQualityMonitorReleaseById(Long releaseId, Long userId)
    {
        SfQualityMonitorRelease release = requireExisting(releaseId);
        enrichWorkflowSummary(release);
        release.setCanOperate(canOperate(release, userId));
        release.setCanTerminate(canTerminate(release, userId));
        release.setCanWithdraw(canWithdraw(release, userId));
        return release;
    }

    @Override
    public JSONObject selectWorkflowHistory(Long releaseId)
    {
        SfQualityMonitorRelease release = requireExisting(releaseId);
        JSONObject result = new JSONObject();
        JSONArray rounds = new JSONArray();
        result.put("rounds", rounds);
        if (release.getWorkflowInstanceId() == null)
        {
            return result;
        }
        SysWorkflowInstance instance = workflowInstanceService.selectWorkflowInstanceById(release.getWorkflowInstanceId());
        if (instance == null)
        {
            throw new ServiceException("流程实例不存在");
        }
        result.put("instanceStartTime", instance.getCreateTime());
        result.put("instanceEndTime", Integer.valueOf(WorkflowInstanceStatus.COMPLETED.getCode()).equals(instance.getInstanceStatus())
                || Integer.valueOf(WorkflowInstanceStatus.TERMINATED.getCode()).equals(instance.getInstanceStatus())
                || Integer.valueOf(WorkflowInstanceStatus.CANCELLED.getCode()).equals(instance.getInstanceStatus())
                ? instance.getUpdateTime() : null);
        result.put("logs", workflowInstanceService.selectWorkflowLogsByInstanceId(instance.getInstanceId()));
        result.put("messages", workflowInstanceService.selectWorkflowMessagesByInstanceId(instance.getInstanceId(), null));
        Map<Integer, JSONObject> grouped = new LinkedHashMap<>();
        List<SysWorkflowTask> tasks = workflowInstanceService.selectWorkflowTaskHistory(instance.getInstanceId());
        if (tasks != null)
        {
            for (SysWorkflowTask task : tasks)
            {
                Integer round = task.getNodeRound();
                JSONObject group = grouped.computeIfAbsent(round, key -> workflowRound(task));
                group.getJSONArray("tasks").add(workflowTask(task));
            }
        }
        rounds.addAll(grouped.values());
        return result;
    }

    private JSONObject workflowRound(SysWorkflowTask task)
    {
        JSONObject round = new JSONObject();
        round.put("nodeRound", task.getNodeRound());
        round.put("nodeIndex", task.getNodeIndex());
        round.put("nodeCode", task.getNodeCode());
        round.put("nodeName", task.getNodeName());
        round.put("signMode", task.getSignMode());
        round.put("tasks", new JSONArray());
        return round;
    }

    private JSONObject workflowTask(SysWorkflowTask task)
    {
        JSONObject item = new JSONObject();
        item.put("taskId", task.getTaskId());
        item.put("recordType", task.getRecordType());
        item.put("assigneeUserId", task.getAssigneeUserId());
        item.put("assigneeUserName", task.getAssigneeUserName());
        item.put("assigneeRoleId", task.getAssigneeRoleId());
        item.put("assigneeRoleName", task.getAssigneeRoleName());
        item.put("taskStatus", task.getTaskStatus());
        item.put("actionCode", task.getActionCode());
        item.put("opinion", task.getOpinion());
        item.put("toNodeCode", task.getToNodeCode());
        item.put("toNodeName", task.getToNodeName());
        item.put("operateTime", task.getOperateTime());
        item.put("remark", task.getRemark());
        return item;
    }

    @Override
    public JSONObject selectQualityMonitorReleaseOptions(Long userId)
    {
        JSONObject data = new JSONObject();
        data.put("statusOptions", QualityMonitorReleaseStatus.options());
        data.put("terminalStatuses", QualityMonitorReleaseStatus.terminalStatuses());
        data.put("deleteCandidateStatuses", QualityMonitorReleaseStatus.deleteCandidateStatuses());
        data.put("yesNoOptions", optionArray(new Object[][] {
                { "否", 0 },
                { "是", 1 }
        }));
        data.put("monitorStatusOptions", optionArray(new Object[][] {
                { "未开启", 0 },
                { "办理中", 1 },
                { "已关闭", 2 }
        }));
        data.put("releaseConclusionOptions", optionArray(new Object[][] {
                { "同意放行", "同意放行" },
                { "有条件放行", "有条件放行" },
                { "不同意放行", "不同意放行" }
        }));
        JSONArray nodes = new JSONArray();
        boolean workflowEnabled = false;
        try
        {
            nodes = readNodes(workflowInstanceService.ensureEnabledWorkflowSnapshot(FORM_KEY, null).getConfigSnapshot());
            workflowEnabled = true;
        }
        catch (ServiceException ignored)
        {
            // Options feed table filters even when workflow is disabled; actions stay locked.
        }
        data.put("workflowNodes", workflowNodes(nodes));
        data.put("stageOptions", stageOptions(nodes));
        data.put("initialCanOperate", workflowEnabled && canStartWorkflow(userId));
        data.put("firstNodeHasAssignees", workflowEnabled && workflowInstanceService.hasFirstNodeAssignees(FORM_KEY));
        return data;
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public SfQualityMonitorRelease insertQualityMonitorRelease(SfQualityMonitorRelease release, String operName, Long userId)
    {
        checkBody(release);
        normalize(release);
        if (StringUtils.isEmpty(release.getReleaseNo()))
        {
            release.setReleaseNo(formCodeService.nextCode(FORM_KEY, operName));
        }
        ensureReleaseNoUnique(release);
        release.setStage(STAGE_LOGISTICS_START);
        release.setStatus(STATUS_DRAFT);
        release.setEnableMonitor(defaultInt(release.getEnableMonitor(), 0));
        release.setMonitorStatus(0);
        release.setDelFlag("0");
        release.setCreateBy(operName);
        releaseMapper.insertQualityMonitorRelease(release);
        return selectQualityMonitorReleaseById(release.getReleaseId(), userId);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public int updateQualityMonitorRelease(SfQualityMonitorRelease release, String operName, Long userId)
    {
        checkBody(release);
        SfQualityMonitorRelease old = requireLockedExisting(release.getReleaseId());
        if (isFinished(old))
        {
            throw new ServiceException("质量监装放行已结束，不能修改");
        }
        if (old.getWorkflowInstanceId() != null)
        {
            requireCanOperate(old, userId, "编辑");
        }
        mergeStableFields(release, old);
        normalize(release);
        ensureReleaseNoUnique(release);
        release.setUpdateBy(operName);
        return releaseMapper.updateQualityMonitorRelease(release);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public SfQualityMonitorRelease copyQualityMonitorRelease(Long releaseId, String operName, Long userId)
    {
        SfQualityMonitorRelease old = requireExisting(releaseId);
        SfQualityMonitorRelease copy = new SfQualityMonitorRelease();
        copyBusinessFields(copy, old);
        copy.setReleaseNo(null);
        copy.setReleaseConclusion(null);
        copy.setEnableMonitor(0);
        copy.setMonitorStatus(0);
        copy.setFormJson(stripWorkflowData(old.getFormJson()));
        copy.setAttachmentJson(old.getAttachmentJson());
        copy.setRemark(old.getRemark());
        return insertQualityMonitorRelease(copy, operName, userId);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public SfQualityMonitorRelease submitQualityMonitorRelease(Long releaseId, SfQualityMonitorRelease incoming,
            String operName, String operatorDisplayName, Long userId, boolean hasDraftSubmitPermission)
    {
        String workflowOpinion = incoming == null ? null : incoming.getWorkflowOpinion();
        List<Long> additionalTargetAssigneeIds = incoming == null ? null : incoming.getAdditionalTargetAssigneeIds();
        SfQualityMonitorRelease current = requireLockedExisting(releaseId);
        requireExpectedStage(current, incoming);
        requireCanOperate(current, userId, "提交/审批", hasDraftSubmitPermission);
        current = saveIncoming(current, incoming, operName);
        int stage = current.getStage() == null ? STAGE_LOGISTICS_START : current.getStage();
        if (stage == STAGE_LOGISTICS_START)
        {
            validateLogisticsStart(current);
            SysWorkflowInstance instance = current.getWorkflowInstanceId() == null
                    ? workflowInstanceService.startWorkflowInstance(FORM_KEY, current.getReleaseId(), current.getReleaseNo(), operName)
                    : requireWorkflowInstance(current);
            instance = workflowInstanceService.advanceWorkflowInstance(instance.getInstanceId(),
                    instance.getCurrentNodeIndex() == null ? 0 : instance.getCurrentNodeIndex(), "submit",
                    userId, operName, workflowOpinion, operName, additionalTargetAssigneeIds);
            applyWorkflow(current, instance);
        }
        else if (stage == STAGE_RELEASE_PREPARATION)
        {
            validateArrayField(current, "prepFiles", "放行准备资料必须上传");
            advanceCurrentNode(current, userId, operName, workflowOpinion, additionalTargetAssigneeIds);
        }
        else if (stage == STAGE_EXTERNAL_EXECUTION)
        {
            validateArrayField(current, "externalReturnFiles", "现场执行回传文档必须上传");
            advanceCurrentNode(current, userId, operName, workflowOpinion, additionalTargetAssigneeIds);
        }
        else if (stage == STAGE_APPROVAL_CLOSE)
        {
            validateApprovalClose(current);
            if (!isMonitorEnabled(current))
            {
                workflowInstanceService.cancelWorkflowInstance(requireInstanceId(current), userId, operName, operName);
                current.setStage(STAGE_COMPLETED);
                current.setStatus(STATUS_QUALITY_CLOSED);
                current.setMonitorStatus(0);
            }
            else
            {
                advanceCurrentNode(current, userId, operName, workflowOpinion, additionalTargetAssigneeIds);
            }
        }
        else if (stage == STAGE_MONITOR_PREPARATION)
        {
            validateMonitorPreparation(current);
            advanceCurrentNode(current, userId, operName, workflowOpinion, additionalTargetAssigneeIds);
        }
        else if (stage == STAGE_MONITOR_RETURN)
        {
            validateMonitorReturn(current);
            advanceCurrentNode(current, userId, operName, workflowOpinion, additionalTargetAssigneeIds);
        }
        else if (stage == STAGE_MONITOR_APPROVAL_CLOSE)
        {
            validateMonitorApprovalClose(current);
            advanceCurrentNode(current, userId, operName, workflowOpinion, additionalTargetAssigneeIds);
            current.setStage(STAGE_COMPLETED);
            current.setStatus(STATUS_MONITOR_CLOSED);
            current.setMonitorStatus(2);
        }
        else
        {
            throw new ServiceException("质量监装放行已结束，不能重复提交");
        }
        current.setUpdateBy(operName);
        releaseMapper.updateQualityMonitorRelease(current);
        return selectQualityMonitorReleaseById(current.getReleaseId(), userId);
    }

    @Override
    public JSONObject previewQualityMonitorReleaseSubmit(Long releaseId, Long userId, boolean hasDraftSubmitPermission)
    {
        SfQualityMonitorRelease current = requireExisting(releaseId);
        if (isFinished(current))
        {
            throw new ServiceException("质量监装放行已结束，不能继续办理");
        }
        requireCanOperate(current, userId, "提交/审批", hasDraftSubmitPermission);
        return workflowInstanceService.previewSubmit(FORM_KEY, current.getReleaseId(), userId);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public SfQualityMonitorRelease rejectQualityMonitorRelease(Long releaseId, SfQualityMonitorRelease incoming,
            String operName, Long userId)
    {
        String workflowOpinion = incoming == null ? null : incoming.getWorkflowOpinion();
        SfQualityMonitorRelease current = requireLockedExisting(releaseId);
        requireExpectedStage(current, incoming);
        requireCanOperate(current, userId, "退回");
        current = saveIncoming(current, incoming, operName);
        int stage = current.getStage() == null ? STAGE_LOGISTICS_START : current.getStage();
        if (!canRejectCurrentNode(current))
        {
            throw new ServiceException("当前节点不能退回");
        }
        SysWorkflowInstance instance = workflowInstanceService.rollbackWorkflowInstance(
                requireInstanceId(current), stage - 1, stage - 2, "reject", userId, operName, workflowOpinion, operName);
        applyWorkflow(current, instance);
        current.setUpdateBy(operName);
        releaseMapper.updateQualityMonitorRelease(current);
        return selectQualityMonitorReleaseById(current.getReleaseId(), userId);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public SfQualityMonitorRelease rollbackQualityMonitorRelease(Long releaseId, SfQualityMonitorRelease incoming,
            String operName, Long userId)
    {
        String workflowOpinion = incoming == null ? null : incoming.getWorkflowOpinion();
        SfQualityMonitorRelease current = requireLockedExisting(releaseId);
        requireExpectedStage(current, incoming);
        requireCanOperate(current, userId, "回退");
        current = saveIncoming(current, incoming, operName);
        int nodeIndex = (current.getStage() == null ? STAGE_LOGISTICS_START : current.getStage()) - 1;
        SysWorkflowInstance instance = workflowInstanceService.rollbackWorkflowInstance(
                requireInstanceId(current), nodeIndex, incoming == null ? null : incoming.getRollbackTargetNodeCode(),
                userId, operName, workflowOpinion, operName);
        applyWorkflow(current, instance);
        current.setUpdateBy(operName);
        releaseMapper.updateQualityMonitorRelease(current);
        return selectQualityMonitorReleaseById(current.getReleaseId(), userId);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public SfQualityMonitorRelease withdrawQualityMonitorRelease(Long releaseId, SfQualityMonitorRelease incoming,
            String operName, Long userId)
    {
        SfQualityMonitorRelease current = requireLockedExisting(releaseId);
        requireExpectedStage(current, incoming);
        SysWorkflowInstance instance = workflowInstanceService.withdrawWorkflowInstance(
                requireInstanceId(current), userId, operName, operName);
        applyWorkflow(current, instance);
        current.setUpdateBy(operName);
        releaseMapper.updateQualityMonitorRelease(current);
        return selectQualityMonitorReleaseById(current.getReleaseId(), userId);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public SfQualityMonitorRelease terminateQualityMonitorRelease(Long releaseId, SfQualityMonitorRelease incoming,
            String operName, Long userId)
    {
        String reason = incoming == null ? null : incoming.getWorkflowOpinion();
        SfQualityMonitorRelease current = requireLockedExisting(releaseId);
        if (current.getWorkflowInstanceId() == null)
        {
            throw new ServiceException("流程实例不存在，不能终止");
        }
        if (isFinished(current))
        {
            throw new ServiceException("质量监装放行已结束，不能终止");
        }
        workflowInstanceService.terminateWorkflowInstance(current.getWorkflowInstanceId(), userId, operName, reason, operName);
        current.setStatus(STATUS_TERMINATED);
        current.setUpdateBy(operName);
        releaseMapper.updateQualityMonitorRelease(current);
        return selectQualityMonitorReleaseById(current.getReleaseId(), userId);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public JSONObject importQualityMonitorReleaseDrafts(MultipartFile file, String operName, Long userId)
    {
        if (file == null || file.isEmpty())
        {
            throw new ServiceException("请选择要导入的文件");
        }
        try
        {
            ExcelUtil<SfQualityMonitorReleaseExportVo> util = new ExcelUtil<>(SfQualityMonitorReleaseExportVo.class);
            List<SfQualityMonitorReleaseExportVo> rows = util.importExcel(file.getInputStream());
            int success = 0;
            JSONArray errors = new JSONArray();
            for (int i = 0; i < rows.size(); i++)
            {
                SfQualityMonitorRelease draft = fromImportRow(rows.get(i));
                try
                {
                    validateBasicFields(draft);
                    insertQualityMonitorRelease(draft, operName, userId);
                    success++;
                }
                catch (ServiceException e)
                {
                    JSONObject error = new JSONObject();
                    error.put("row", i + 2);
                    error.put("message", e.getMessage());
                    errors.add(error);
                }
            }
            JSONObject result = new JSONObject();
            result.put("total", rows.size());
            result.put("success", success);
            result.put("failed", errors.size());
            result.put("errors", errors);
            return result;
        }
        catch (Exception e)
        {
            throw new ServiceException("导入质量监装放行失败：" + e.getMessage());
        }
    }

    @Override
    public void writeImportTemplate(HttpServletResponse response)
    {
        ExcelUtil<SfQualityMonitorReleaseExportVo> util = new ExcelUtil<>(SfQualityMonitorReleaseExportVo.class);
        util.importTemplateExcel(response, "质量监装放行");
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public int deleteQualityMonitorReleaseByIds(Long[] releaseIds)
    {
        if (releaseIds == null || releaseIds.length == 0)
        {
            throw new ServiceException("请选择要删除的质量监装放行单");
        }
        for (Long releaseId : releaseIds)
        {
            requireDeletableQualityMonitorRelease(requireLockedExisting(releaseId));
        }
        return releaseMapper.deleteQualityMonitorReleaseByIds(releaseIds);
    }

    private void advanceCurrentNode(SfQualityMonitorRelease current, Long userId, String operName, String workflowOpinion,
            List<Long> additionalTargetAssigneeIds)
    {
        int nodeIndex = (current.getStage() == null ? STAGE_LOGISTICS_START : current.getStage()) - 1;
        SysWorkflowInstance instance = workflowInstanceService.advanceWorkflowInstance(
                requireInstanceId(current), nodeIndex, "submit", userId, operName, workflowOpinion, operName,
                additionalTargetAssigneeIds);
        applyWorkflow(current, instance);
    }

    private void applyWorkflow(SfQualityMonitorRelease release, SysWorkflowInstance instance)
    {
        release.setWorkflowInstanceId(instance.getInstanceId());
        int index = instance.getCurrentNodeIndex() == null ? 0 : instance.getCurrentNodeIndex();
        int stage = index + 1;
        release.setStage(stage);
        if (Integer.valueOf(WorkflowInstanceStatus.COMPLETED.getCode()).equals(instance.getInstanceStatus())
                || stage >= STAGE_COMPLETED)
        {
            release.setStage(STAGE_COMPLETED);
            if (isMonitorEnabled(release))
            {
                release.setStatus(STATUS_MONITOR_CLOSED);
                release.setMonitorStatus(2);
            }
            else
            {
                release.setStatus(STATUS_QUALITY_CLOSED);
                release.setMonitorStatus(0);
            }
        }
        else if (stage >= STAGE_MONITOR_PREPARATION)
        {
            release.setStatus(STATUS_MONITOR_PROCESSING);
            release.setMonitorStatus(1);
        }
        else if (stage <= STAGE_LOGISTICS_START)
        {
            release.setStatus(STATUS_DRAFT);
        }
        else
        {
            release.setStatus(STATUS_PROCESSING);
        }
    }

    private void enrichWorkflowSummary(SfQualityMonitorRelease release)
    {
        if (release.getWorkflowInstanceId() == null)
        {
            JSONArray nodes = readEnabledNodesOrEmpty();
            release.setWorkflowNodes(workflowNodes(nodes));
            enrichWorkflowButtons(release, nodes, (release.getStage() == null ? STAGE_LOGISTICS_START : release.getStage()) - 1);
            release.setCanWithdraw(false);
            release.setCompletedAssigneeCount(0);
            release.setTotalAssigneeCount(0);
            return;
        }
        SysWorkflowInstance instance = workflowInstanceService.selectWorkflowInstanceById(release.getWorkflowInstanceId());
        if (instance == null)
        {
            return;
        }
        release.setCurrentNodeCode(instance.getCurrentNodeCode());
        release.setCurrentNodeName(instance.getCurrentNodeName());
        release.setCurrentNodeType(instance.getCurrentNodeType());
        release.setCurrentAssigneeName(instance.getCurrentAssigneeName());
        JSONArray nodes = readNodes(instance.getConfigSnapshot());
        release.setWorkflowNodes(workflowNodes(nodes));
        int nodeIndex = instance.getCurrentNodeIndex() == null ? 0 : instance.getCurrentNodeIndex();
        enrichWorkflowButtons(release, nodes, nodeIndex);
        release.setCompletedAssigneeCount(0);
        release.setTotalAssigneeCount(0);
    }

    private void enrichWorkflowButtons(SfQualityMonitorRelease release, JSONArray nodes, int nodeIndex)
    {
        if (nodeIndex < 0 || nodeIndex >= nodes.size())
        {
            release.setCanReject(false);
            release.setSubmitButtonText("提交");
            return;
        }
        JSONObject node = nodes.getJSONObject(nodeIndex);
        release.setCanReject(Boolean.TRUE.equals(node.getBoolean("allowReject")));
        String configured = trim(node.getString("submitButtonText"));
        if (!StringUtils.isEmpty(configured))
        {
            release.setSubmitButtonText(configured);
            return;
        }
        if (nodeIndex + 1 >= nodes.size())
        {
            release.setSubmitButtonText("提交");
            return;
        }
        JSONObject next = nodes.getJSONObject(nodeIndex + 1);
        if (WorkflowNodeType.END == WorkflowNodeType.fromValue(next.get("type")))
        {
            release.setSubmitButtonText("提交");
            return;
        }
        String nextName = trim(next.getString("name"));
        release.setSubmitButtonText(StringUtils.isEmpty(nextName) ? "提交" : "提交至" + nextName);
    }

    private JSONArray readNodes(String configSnapshot)
    {
        JSONObject config = JSON.parseObject(StringUtils.defaultIfEmpty(configSnapshot, "{}"));
        JSONArray nodes = config.getJSONArray("nodes");
        return nodes == null ? new JSONArray() : nodes;
    }

    private JSONArray readEnabledNodesOrEmpty()
    {
        try
        {
            return readNodes(workflowInstanceService.ensureEnabledWorkflowSnapshot(FORM_KEY, null).getConfigSnapshot());
        }
        catch (ServiceException ignored)
        {
            return new JSONArray();
        }
    }

    private JSONArray workflowNodes(JSONArray nodes)
    {
        JSONArray values = new JSONArray();
        for (int i = 0; i < nodes.size(); i++)
        {
            JSONObject source = nodes.getJSONObject(i);
            JSONObject node = new JSONObject();
            node.put("nodeCode", trim(source.getString("nodeCode")).toUpperCase());
            node.put("name", trim(source.getString("name")));
            node.put("type", source.get("type"));
            node.put("role", trim(source.getString("role")));
            node.put("submitButtonText", trim(source.getString("submitButtonText")));
            node.put("stage", i + 1);
            node.put("sectionKeys", source.get("sectionKeys"));
            node.put("actions", source.get("actions"));
            node.put("allowReject", source.get("allowReject"));
            node.put("rollbackRule", source.get("rollbackRule"));
            node.put("signMode", source.get("signMode"));
            node.put("optional", source.get("optional"));
            values.add(node);
        }
        return values;
    }

    private JSONArray stageOptions(JSONArray nodes)
    {
        JSONArray options = new JSONArray();
        for (int i = 0; i < nodes.size(); i++)
        {
            JSONObject node = nodes.getJSONObject(i);
            JSONObject option = new JSONObject();
            option.put("label", trim(node.getString("name")));
            option.put("value", i + 1);
            options.add(option);
        }
        return options;
    }

    private void validateLogisticsStart(SfQualityMonitorRelease release)
    {
        validateBasicFields(release);
        if (initialAttachmentCount(release.getAttachmentJson()) != 1)
        {
            throw new ServiceException("物流发起节点必须且只能上传一个放行附件");
        }
    }

    private void validateBasicFields(SfQualityMonitorRelease release)
    {
        requireText(release.getProjectName(), "项目名称不能为空");
        requireText(release.getContractNo(), "合同号不能为空");
        requireText(release.getPurchasePackageNo(), "采购包号不能为空");
        requireText(release.getBoxNo(), "箱号不能为空");
        requireText(release.getSupplier(), "供应商不能为空");
        requireText(release.getManufacturer(), "制造商不能为空");
        requireText(release.getInitiator(), "发起人不能为空");
    }

    private void validateApprovalClose(SfQualityMonitorRelease release)
    {
        requireText(release.getReleaseConclusion(), "放行结论不能为空");
        JSONObject data = formData(readForm(release.getFormJson()));
        requireText(first(data.getString("approvalOpinion"), release.getWorkflowOpinion()), "审批意见不能为空");
    }

    private void validateMonitorPreparation(SfQualityMonitorRelease release)
    {
        JSONObject data = formData(readForm(release.getFormJson()));
        requireText(data.getString("monitorDeviceName"), "监装设备不能为空");
        requireText(first(data.getString("monitorBoxNo"), release.getBoxNo()), "监装箱号不能为空");
        requireText(data.getString("monitorDate"), "监装日期不能为空");
        if (arrayField(data, "monitorPrepFiles").isEmpty() && arrayField(data, "monitorPrepRows").isEmpty())
        {
            throw new ServiceException("监装准备表单必须填写或上传");
        }
    }

    private void validateMonitorReturn(SfQualityMonitorRelease release)
    {
        JSONObject data = formData(readForm(release.getFormJson()));
        if (arrayField(data, "monitorReturnFiles").isEmpty() && arrayField(data, "packingMonitorFiles").isEmpty())
        {
            throw new ServiceException("装箱或监装记录必须回传");
        }
        requireText(data.getString("monitorConclusion"), "装箱监装结论不能为空");
    }

    private void validateMonitorApprovalClose(SfQualityMonitorRelease release)
    {
        JSONObject data = formData(readForm(release.getFormJson()));
        requireText(first(data.getString("monitorReleaseNo"), release.getReleaseNo()), "监装放行单号不能为空");
        requireText(data.getString("packingDate"), "装箱日期不能为空");
        requireText(data.getString("loadingDate"), "装车日期不能为空");
        requireText(first(data.getString("monitorApprovalRemark"), release.getWorkflowOpinion()), "监装审批备注不能为空");
    }

    private void validateArrayField(SfQualityMonitorRelease release, String key, String message)
    {
        JSONObject data = formData(readForm(release.getFormJson()));
        if (arrayField(data, key).isEmpty())
        {
            throw new ServiceException(message);
        }
    }

    private int initialAttachmentCount(String attachmentJson)
    {
        if (StringUtils.isEmpty(trim(attachmentJson)))
        {
            return 0;
        }
        Object parsed = JSON.parse(attachmentJson);
        if (parsed instanceof JSONArray)
        {
            return ((JSONArray) parsed).size();
        }
        if (parsed instanceof JSONObject)
        {
            JSONObject object = (JSONObject) parsed;
            JSONArray releaseFiles = firstArray(object, "releaseAttachment", "releaseFiles", "attachments");
            return releaseFiles == null ? 0 : releaseFiles.size();
        }
        return 0;
    }

    private JSONArray firstArray(JSONObject object, String... keys)
    {
        for (String key : keys)
        {
            JSONArray value = object.getJSONArray(key);
            if (value != null)
            {
                return value;
            }
        }
        return null;
    }

    private JSONArray arrayField(JSONObject data, String key)
    {
        JSONArray rows = data.getJSONArray(key);
        return rows == null ? new JSONArray() : rows;
    }

    private JSONObject readForm(String formJson)
    {
        if (StringUtils.isEmpty(trim(formJson)))
        {
            JSONObject form = new JSONObject();
            form.put("data", new JSONObject());
            return form;
        }
        return JSON.parseObject(formJson);
    }

    private JSONObject formData(JSONObject form)
    {
        JSONObject data = form.getJSONObject("data");
        if (data == null)
        {
            data = new JSONObject();
            form.put("data", data);
        }
        return data;
    }

    private SfQualityMonitorRelease saveIncoming(SfQualityMonitorRelease current, SfQualityMonitorRelease incoming,
            String operName)
    {
        if (incoming == null)
        {
            return current;
        }
        copyBusinessFields(current, incoming);
        current.setReleaseConclusion(trimToNull(incoming.getReleaseConclusion()));
        current.setEnableMonitor(defaultInt(incoming.getEnableMonitor(), current.getEnableMonitor()));
        current.setFormJson(incoming.getFormJson());
        current.setAttachmentJson(incoming.getAttachmentJson());
        current.setRemark(incoming.getRemark());
        normalize(current);
        current.setUpdateBy(operName);
        releaseMapper.updateQualityMonitorRelease(current);
        return current;
    }

    private void copyBusinessFields(SfQualityMonitorRelease target, SfQualityMonitorRelease source)
    {
        target.setProjectName(source.getProjectName());
        target.setContractNo(source.getContractNo());
        target.setPurchasePackageNo(source.getPurchasePackageNo());
        target.setBoxNo(source.getBoxNo());
        target.setSupplier(source.getSupplier());
        target.setManufacturer(source.getManufacturer());
        target.setInitiator(source.getInitiator());
    }

    private SfQualityMonitorRelease fromImportRow(SfQualityMonitorReleaseExportVo row)
    {
        SfQualityMonitorRelease release = new SfQualityMonitorRelease();
        release.setReleaseNo(trimToNull(row.getReleaseNo()));
        release.setProjectName(row.getProjectName());
        release.setContractNo(row.getContractNo());
        release.setPurchasePackageNo(row.getPurchasePackageNo());
        release.setBoxNo(row.getBoxNo());
        release.setSupplier(row.getSupplier());
        release.setManufacturer(row.getManufacturer());
        release.setInitiator(row.getInitiator());
        release.setReleaseConclusion(null);
        release.setEnableMonitor(parseYesNo(row.getEnableMonitor()));
        return release;
    }

    private void normalize(SfQualityMonitorRelease release)
    {
        release.setReleaseNo(trimToNull(release.getReleaseNo()));
        release.setProjectName(trimToNull(release.getProjectName()));
        release.setContractNo(trimToNull(release.getContractNo()));
        release.setPurchasePackageNo(trimToNull(release.getPurchasePackageNo()));
        release.setBoxNo(trimToNull(release.getBoxNo()));
        release.setSupplier(trimToNull(release.getSupplier()));
        release.setManufacturer(trimToNull(release.getManufacturer()));
        release.setInitiator(trimToNull(release.getInitiator()));
        release.setReleaseConclusion(trimToNull(release.getReleaseConclusion()));
        release.setEnableMonitor(defaultInt(release.getEnableMonitor(), 0));
        release.setMonitorStatus(defaultInt(release.getMonitorStatus(), 0));
        release.setStatus(defaultInt(release.getStatus(), STATUS_DRAFT));
        release.setStage(defaultInt(release.getStage(), STAGE_LOGISTICS_START));
        release.setFormJson(normalizeFormJson(release.getFormJson()));
        release.setAttachmentJson(StringUtils.isEmpty(trim(release.getAttachmentJson())) ? "[]" : release.getAttachmentJson());
    }

    private String normalizeFormJson(String formJson)
    {
        JSONObject form = readForm(formJson);
        formData(form);
        return form.toJSONString();
    }

    private String stripWorkflowData(String formJson)
    {
        JSONObject form = readForm(formJson);
        JSONObject data = formData(form);
        data.remove("approvalOpinion");
        data.remove("monitorApprovalRemark");
        return form.toJSONString();
    }

    private void normalizeQuery(SfQualityMonitorRelease release)
    {
        if (release == null)
        {
            return;
        }
        validateStatus(release.getStatus());
        release.setProjectName(trimToNull(release.getProjectName()));
        release.setContractNo(trimToNull(release.getContractNo()));
        release.setPurchasePackageNo(trimToNull(release.getPurchasePackageNo()));
        release.setBoxNo(trimToNull(release.getBoxNo()));
        release.setSupplier(trimToNull(release.getSupplier()));
        release.setReleaseConclusion(trimToNull(release.getReleaseConclusion()));
        release.setFilter(trimToNull(release.getFilter()));
        release.getParams().put("filterStatusCodes", QualityMonitorReleaseStatus.matchingCodes(release.getFilter()));
    }

    private void validateStatus(Integer status)
    {
        if (status != null)
        {
            QualityMonitorReleaseStatus.fromCode(status);
        }
    }

    private void ensureReleaseNoUnique(SfQualityMonitorRelease release)
    {
        if (StringUtils.isEmpty(release.getReleaseNo()))
        {
            return;
        }
        SfQualityMonitorRelease existed = releaseMapper.selectQualityMonitorReleaseByNo(release.getReleaseNo());
        if (existed != null && !existed.getReleaseId().equals(release.getReleaseId()))
        {
            throw new ServiceException("单据编号已存在");
        }
    }

    private void requireDeletableQualityMonitorRelease(SfQualityMonitorRelease release)
    {
        Integer status = release.getStatus();
        if (status == null)
        {
            throw new ServiceException("质量监装放行业务状态缺失，不能删除");
        }
        QualityMonitorReleaseStatus.fromCode(status);
        if (Integer.valueOf(STATUS_DRAFT).equals(status) && release.getWorkflowInstanceId() == null)
        {
            return;
        }
        if ((Integer.valueOf(STATUS_QUALITY_CLOSED).equals(status) || Integer.valueOf(STATUS_MONITOR_CLOSED).equals(status))
                && release.getWorkflowInstanceId() != null)
        {
            SysWorkflowInstance instance = workflowInstanceService.selectWorkflowInstanceById(release.getWorkflowInstanceId());
            if (instance != null && (Integer.valueOf(WorkflowInstanceStatus.COMPLETED.getCode()).equals(instance.getInstanceStatus())
                    || Integer.valueOf(WorkflowInstanceStatus.CANCELLED.getCode()).equals(instance.getInstanceStatus())))
            {
                return;
            }
        }
        throw new ServiceException("只能删除草稿或已正常关闭的质量监装放行单");
    }

    private Long requireInstanceId(SfQualityMonitorRelease release)
    {
        if (release.getWorkflowInstanceId() == null)
        {
            throw new ServiceException("流程实例不存在，请重新发起");
        }
        return release.getWorkflowInstanceId();
    }

    private SysWorkflowInstance requireWorkflowInstance(SfQualityMonitorRelease release)
    {
        SysWorkflowInstance instance = workflowInstanceService.selectWorkflowInstanceById(requireInstanceId(release));
        if (instance == null)
        {
            throw new ServiceException("流程实例不存在，请重新发起");
        }
        return instance;
    }

    private SfQualityMonitorRelease requireExisting(Long releaseId)
    {
        if (releaseId == null)
        {
            throw new ServiceException("质量监装放行ID不能为空");
        }
        SfQualityMonitorRelease release = releaseMapper.selectQualityMonitorReleaseById(releaseId);
        if (release == null)
        {
            throw new ServiceException("质量监装放行不存在");
        }
        return release;
    }

    private SfQualityMonitorRelease requireLockedExisting(Long releaseId)
    {
        if (releaseId == null)
        {
            throw new ServiceException("质量监装放行ID不能为空");
        }
        SfQualityMonitorRelease release = releaseMapper.selectQualityMonitorReleaseByIdForUpdate(releaseId);
        if (release == null)
        {
            throw new ServiceException("质量监装放行不存在");
        }
        return release;
    }

    private void requireExpectedStage(SfQualityMonitorRelease current, SfQualityMonitorRelease incoming)
    {
        if (incoming != null && incoming.getStage() != null
                && !incoming.getStage().equals(current.getStage()))
        {
            throw new ServiceException("当前任务已办理或节点已流转，请刷新后重试");
        }
    }

    private void mergeStableFields(SfQualityMonitorRelease target, SfQualityMonitorRelease old)
    {
        target.setStage(old.getStage());
        target.setStatus(old.getStatus());
        target.setMonitorStatus(old.getMonitorStatus());
        target.setWorkflowInstanceId(old.getWorkflowInstanceId());
        target.setDelFlag(old.getDelFlag());
        if (StringUtils.isEmpty(target.getReleaseNo()))
        {
            target.setReleaseNo(old.getReleaseNo());
        }
    }

    private boolean isFinished(SfQualityMonitorRelease release)
    {
        return release != null && (Integer.valueOf(STATUS_QUALITY_CLOSED).equals(release.getStatus())
                || Integer.valueOf(STATUS_MONITOR_CLOSED).equals(release.getStatus())
                || Integer.valueOf(STATUS_TERMINATED).equals(release.getStatus())
                || (release.getStage() != null && release.getStage() >= STAGE_COMPLETED));
    }

    private boolean canStartWorkflow(Long userId)
    {
        return canStartWorkflow(userId, false);
    }

    private boolean canStartWorkflow(Long userId, boolean hasDraftSubmitPermission)
    {
        if (userId == null)
        {
            return false;
        }
        return workflowInstanceService.hasFirstNodeAssignees(FORM_KEY)
                ? workflowInstanceService.isFirstNodeAssignee(FORM_KEY, userId)
                : hasDraftSubmitPermission;
    }

    private boolean canOperate(SfQualityMonitorRelease release, Long userId)
    {
        if (isFinished(release))
        {
            return false;
        }
        try
        {
            if (release.getWorkflowInstanceId() == null)
            {
                return canStartWorkflow(userId);
            }
            return workflowInstanceService.isCurrentAssignee(FORM_KEY, release.getWorkflowInstanceId(), userId);
        }
        catch (ServiceException ignored)
        {
            return false;
        }
    }

    private boolean canTerminate(SfQualityMonitorRelease release, Long userId)
    {
        if (release == null || release.getWorkflowInstanceId() == null)
        {
            return false;
        }
        try
        {
            SysWorkflowInstance instance = workflowInstanceService.selectWorkflowInstanceByBusiness(FORM_KEY, release.getReleaseId());
            return isMiddleWorkflowNode(instance) && workflowInstanceService.isWorkflowManager(FORM_KEY, userId);
        }
        catch (ServiceException ignored)
        {
            return false;
        }
    }

    private boolean canWithdraw(SfQualityMonitorRelease release, Long userId)
    {
        return release != null && release.getWorkflowInstanceId() != null
                && workflowInstanceService.canWithdrawWorkflowInstance(release.getWorkflowInstanceId(), userId);
    }

    private boolean isMiddleWorkflowNode(SysWorkflowInstance instance)
    {
        if (instance == null || instance.getCurrentNodeIndex() == null)
        {
            return false;
        }
        JSONArray nodes = readNodes(instance.getConfigSnapshot());
        int nodeIndex = instance.getCurrentNodeIndex();
        return nodeIndex > 0 && nodeIndex < nodes.size() - 1;
    }

    private void requireCanOperate(SfQualityMonitorRelease release, Long userId, String operation)
    {
        requireCanOperate(release, userId, operation, false);
    }

    private void requireCanOperate(SfQualityMonitorRelease release, Long userId, String operation,
            boolean hasDraftSubmitPermission)
    {
        if (release.getWorkflowInstanceId() == null)
        {
            if (!canStartWorkflow(userId, hasDraftSubmitPermission))
            {
                throw new ServiceException("当前用户没有办理人权限，不能" + operation);
            }
            return;
        }
        boolean canOperate = workflowInstanceService.isCurrentAssignee(FORM_KEY, release.getWorkflowInstanceId(), userId);
        if (!currentNodeHasAssignees(release) && !canOperate)
        {
            throw new ServiceException("当前流程节点未配置办理人，不能提交");
        }
        if (!canOperate)
        {
            throw new ServiceException("当前用户没有办理人权限，不能" + operation);
        }
    }

    private boolean currentNodeHasAssignees(SfQualityMonitorRelease release)
    {
        SysWorkflowInstance instance = workflowInstanceService.selectWorkflowInstanceById(release.getWorkflowInstanceId());
        if (instance == null)
        {
            return true;
        }
        JSONArray nodes = readNodes(instance.getConfigSnapshot());
        int index = instance.getCurrentNodeIndex() == null ? 0 : instance.getCurrentNodeIndex();
        if (index < 0 || index >= nodes.size())
        {
            return true;
        }
        JSONArray assignees = nodes.getJSONObject(index).getJSONArray("assignees");
        return assignees != null && !assignees.isEmpty();
    }

    private boolean canRejectCurrentNode(SfQualityMonitorRelease release)
    {
        SysWorkflowInstance instance = requireWorkflowInstance(release);
        JSONArray nodes = readNodes(instance.getConfigSnapshot());
        int index = instance.getCurrentNodeIndex() == null ? 0 : instance.getCurrentNodeIndex();
        return index > 0 && index < nodes.size() && Boolean.TRUE.equals(nodes.getJSONObject(index).getBoolean("allowReject"));
    }

    private boolean isMonitorEnabled(SfQualityMonitorRelease release)
    {
        return Integer.valueOf(1).equals(release.getEnableMonitor());
    }

    private int defaultInt(Integer value, int defaultValue)
    {
        return value == null ? defaultValue : value;
    }

    private Integer parseYesNo(String value)
    {
        String text = trim(value);
        if ("是".equals(text) || "1".equals(text) || "true".equalsIgnoreCase(text))
        {
            return 1;
        }
        return 0;
    }

    private String yesNoLabel(Integer value)
    {
        return Integer.valueOf(1).equals(value) ? "是" : "否";
    }

    private String statusLabel(Integer code)
    {
        if (code == null)
        {
            return "";
        }
        try
        {
            return QualityMonitorReleaseStatus.fromCode(code).getLabel();
        }
        catch (IllegalArgumentException e)
        {
            return String.valueOf(code);
        }
    }

    private JSONArray optionArray(Object[][] items)
    {
        JSONArray options = new JSONArray();
        if (items == null)
        {
            return options;
        }
        for (Object[] item : items)
        {
            JSONObject option = new JSONObject();
            option.put("label", item[0]);
            option.put("value", item[1]);
            options.add(option);
        }
        return options;
    }

    private void requireText(String value, String message)
    {
        if (StringUtils.isEmpty(trim(value)))
        {
            throw new ServiceException(message);
        }
    }

    private void checkBody(SfQualityMonitorRelease release)
    {
        if (release == null)
        {
            throw new ServiceException("请求参数不能为空");
        }
    }

    private String first(String... values)
    {
        if (values == null)
        {
            return null;
        }
        for (String value : values)
        {
            String text = trim(value);
            if (!StringUtils.isEmpty(text))
            {
                return text;
            }
        }
        return null;
    }

    private String trimToNull(String value)
    {
        String text = trim(value);
        return StringUtils.isEmpty(text) ? null : text;
    }

    private String trim(String value)
    {
        return value == null ? "" : value.replace('\u00A0', ' ').replace('\u3000', ' ')
                .replace('\u200B', ' ').replace('\uFEFF', ' ').trim();
    }
}
