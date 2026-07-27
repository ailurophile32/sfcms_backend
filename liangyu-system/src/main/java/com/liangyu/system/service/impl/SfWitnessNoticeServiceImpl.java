package com.liangyu.system.service.impl;

import com.alibaba.fastjson2.JSON;
import com.alibaba.fastjson2.JSONArray;
import com.alibaba.fastjson2.JSONObject;
import com.liangyu.common.exception.ServiceException;
import com.liangyu.common.utils.StringUtils;
import com.liangyu.system.domain.SfInternalWitnessPlan;
import com.liangyu.system.domain.SfWitnessNotice;
import com.liangyu.system.domain.SysWorkflowInstance;
import com.liangyu.system.domain.SysWorkflowTask;
import com.liangyu.system.domain.vo.SfWitnessNoticeExportVo;
import com.liangyu.system.enums.BusinessFormKey;
import com.liangyu.system.enums.SfInternalWitnessPlanStatus;
import com.liangyu.system.enums.SfWitnessNoticeStage;
import com.liangyu.system.enums.SfWitnessNoticeStatus;
import com.liangyu.system.enums.SfWitnessNoticeYesNo;
import com.liangyu.system.enums.WorkflowInstanceStatus;
import com.liangyu.system.enums.WorkflowNodeType;
import com.liangyu.system.enums.WorkflowSignMode;
import com.liangyu.system.mapper.SfWitnessNoticeMapper;
import com.liangyu.system.service.ISfInternalWitnessPlanService;
import com.liangyu.system.service.ISfWitnessNoticeService;
import com.liangyu.system.service.ISysFormCodeService;
import com.liangyu.system.service.ISysWorkflowInstanceService;
import java.util.ArrayList;
import java.util.Date;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class SfWitnessNoticeServiceImpl implements ISfWitnessNoticeService
{
    private static final Integer FORM_KEY = BusinessFormKey.WITNESS_NOTICE.code();
    private static final Integer INTERNAL_FORM_KEY = BusinessFormKey.INTERNAL_WITNESS_PLAN.code();
    private static final Integer SOURCE_READY = SfInternalWitnessPlanStatus.NOTICE_READY.getCode();
    private static final int INTERNAL_NOTICE_NODE = 2;
    private static final int STATUS_DRAFT = SfWitnessNoticeStatus.DRAFT.getCode();
    private static final int STATUS_PROCESSING = SfWitnessNoticeStatus.PROCESSING.getCode();
    private static final int STATUS_CLOSED = SfWitnessNoticeStatus.CLOSED.getCode();
    private static final int STATUS_TERMINATED = SfWitnessNoticeStatus.TERMINATED.getCode();
    private static final int STAGE_ENTRY = SfWitnessNoticeStage.NOTICE_ENTRY.getCode();
    private static final int STAGE_CUSTOMER = SfWitnessNoticeStage.CUSTOMER_ATTEND.getCode();
    private static final int STAGE_INTERNAL = SfWitnessNoticeStage.INTERNAL_ATTEND.getCode();
    private static final int STAGE_EXECUTION = SfWitnessNoticeStage.EXECUTION.getCode();
    private static final int STAGE_CLOSE = SfWitnessNoticeStage.CLOSE.getCode();

    @Autowired
    private SfWitnessNoticeMapper witnessNoticeMapper;

    @Autowired
    private ISysWorkflowInstanceService workflowInstanceService;

    @Autowired
    private ISysFormCodeService formCodeService;

    @Autowired
    private ISfInternalWitnessPlanService internalWitnessPlanService;

    public void setWitnessNoticeMapper(SfWitnessNoticeMapper witnessNoticeMapper)
    {
        this.witnessNoticeMapper = witnessNoticeMapper;
    }

    @Override
    public JSONObject selectWitnessNoticeMeta(boolean includeWorkflow, Long userId)
    {
        JSONObject data = new JSONObject();
        data.put("yesNoOptions", SfWitnessNoticeYesNo.options());
        data.put("statusOptions", SfWitnessNoticeStatus.options());
        data.put("stageOptions", SfWitnessNoticeStage.options());
        data.put("initialCanOperate", canCreateDraft(userId));
        data.put("categoryTypeOptions", options(new Object[][] { { "厂内见证", 0 } }));
        data.put("productTypeOptions", options(new Object[][] { { "常规", 0 }, { "核电", 1 } }));
        data.put("witnessResultOptions", options(new Object[][] { { "合格", 1 }, { "不合格", 2 }, { "待处理", 3 } }));
        data.put("auditResultOptions", options(new Object[][] { { "通过", 1 }, { "退回", 2 } }));
        if (includeWorkflow)
        {
            JSONArray nodes = readNodes(workflowInstanceService.ensureEnabledWorkflowSnapshot(FORM_KEY, null).getConfigSnapshot());
            data.put("workflowNodes", workflowNodes(nodes));
        }
        return data;
    }

    @Override
    public List<SfWitnessNotice> selectWitnessNoticeList(SfWitnessNotice notice)
    {
        normalizeQuery(notice);
        List<SfWitnessNotice> rows = witnessNoticeMapper.selectWitnessNoticeList(notice);
        for (SfWitnessNotice row : rows)
        {
            fillLabels(row);
        }
        return rows;
    }

    @Override
    public List<SfWitnessNoticeExportVo> selectWitnessNoticeExportList(SfWitnessNotice notice)
    {
        List<SfWitnessNoticeExportVo> rows = new ArrayList<>();
        for (SfWitnessNotice item : selectWitnessNoticeList(notice))
        {
            SfWitnessNoticeExportVo row = new SfWitnessNoticeExportVo();
            row.setNoticeNo(item.getNoticeNo());
            row.setCategoryTypeLabel(item.getCategoryTypeLabel());
            row.setProductTypeLabel(item.getProductTypeLabel());
            row.setComponentName(item.getComponentName());
            row.setSupplierName(item.getSupplierName());
            row.setCustomerWitnessLabel(item.getCustomerWitnessLabel());
            row.setIsNuclearLabel(item.getIsNuclearLabel());
            row.setWitnessDate(item.getWitnessDate());
            row.setProgress(item.getProgress());
            row.setStageLabel(item.getStageLabel());
            row.setStatusLabel(item.getStatusLabel());
            rows.add(row);
        }
        return rows;
    }

    @Override
    public List<SfInternalWitnessPlan> selectCandidateInternalWitnessPlanList(SfInternalWitnessPlan plan)
    {
        normalizeCandidate(plan);
        return witnessNoticeMapper.selectCandidateInternalWitnessPlanList(plan == null ? new SfInternalWitnessPlan() : plan);
    }

    @Override
    public SfWitnessNotice selectWitnessNoticeById(Long noticeId, Long userId)
    {
        SfWitnessNotice notice = requireExisting(noticeId);
        fillLabels(notice);
        enrichWorkflowSummary(notice);
        notice.setCanOperate(canOperate(notice, userId));
        notice.setCanTerminate(canOperate(notice, userId) && !isTerminal(notice));
        return notice;
    }

    @Override
    public JSONObject selectWorkflowHistory(Long noticeId)
    {
        SfWitnessNotice notice = requireExisting(noticeId);
        JSONObject result = new JSONObject();
        JSONArray rounds = new JSONArray();
        result.put("rounds", rounds);
        if (notice.getWorkflowInstanceId() == null)
        {
            result.put("historyComplete", true);
            return result;
        }
        SysWorkflowInstance instance = workflowInstanceService.selectWorkflowInstanceById(notice.getWorkflowInstanceId());
        if (instance == null)
        {
            throw new ServiceException("流程实例不存在");
        }
        result.put("historyComplete", !Integer.valueOf(0).equals(instance.getHistoryComplete()));
        result.put("instanceStartTime", instance.getCreateTime());
        result.put("instanceEndTime", instance.getUpdateTime());
        result.put("logs", workflowInstanceService.selectWorkflowLogsByInstanceId(instance.getInstanceId()));
        Map<Integer, JSONObject> grouped = new LinkedHashMap<>();
        List<SysWorkflowTask> tasks = workflowInstanceService.selectWorkflowTaskHistory(instance.getInstanceId());
        if (tasks != null)
        {
            for (SysWorkflowTask task : tasks)
            {
                JSONObject group = grouped.computeIfAbsent(task.getNodeRound(), key -> workflowRound(task));
                group.getJSONArray("tasks").add(workflowTask(task));
            }
        }
        rounds.addAll(grouped.values());
        return result;
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public SfWitnessNotice createFromInternalPlan(Long planId, String operName, Long userId)
    {
        if (!canCreateDraft(userId))
        {
            throw new ServiceException("当前用户不能新建见证通知");
        }
        SfInternalWitnessPlan source = requireCandidatePlan(planId);
        SfWitnessNotice exists = witnessNoticeMapper.selectActiveWitnessNoticeByInternalPlanId(planId);
        if (exists != null)
        {
            throw new ServiceException("该厂内见证计划已生成见证通知");
        }
        SfWitnessNotice notice = insertFromInternalPlan(source, operName);
        return selectWitnessNoticeById(notice.getNoticeId(), userId);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public SfWitnessNotice createFromInternalPlanWorkflowTask(Long planId, String operName, Long userId)
    {
        SfInternalWitnessPlan source = requireInternalPlan(planId);
        SfWitnessNotice notice = witnessNoticeMapper.selectActiveWitnessNoticeByInternalPlanId(planId);
        if (Integer.valueOf(SOURCE_READY).equals(source.getPlanStatus()))
        {
            if (!canCreateFromInternalWorkflowTask(source, userId))
            {
                throw new ServiceException("当前用户不是厂内见证计划当前节点办理人，不能创建见证通知单");
            }
            if (notice == null)
            {
                notice = insertFromInternalPlan(source, operName);
            }
            internalWitnessPlanService.generateInternalWitnessNotice(planId, new SfInternalWitnessPlan(), operName, userId);
        }
        if (notice == null)
        {
            throw new ServiceException("该厂内见证计划未生成见证通知单");
        }
        return selectWitnessNoticeById(notice.getNoticeId(), userId);
    }

    @Override
    public int updateWitnessNotice(SfWitnessNotice notice, String operName, Long userId)
    {
        checkBody(notice);
        SfWitnessNotice old = requireExisting(notice.getNoticeId());
        requireEditable(old);
        mergeStableFields(notice, old);
        normalize(notice);
        notice.setUpdateBy(operName);
        notice.setVersion((old.getVersion() == null ? 0 : old.getVersion()) + 1);
        return witnessNoticeMapper.updateWitnessNotice(notice);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public SfWitnessNotice copyWitnessNotice(Long noticeId, String operName, Long userId)
    {
        if (!canCreateDraft(userId))
        {
            throw new ServiceException("当前用户不能复制见证通知");
        }
        SfWitnessNotice old = requireExisting(noticeId);
        SfWitnessNotice copy = new SfWitnessNotice();
        copyEditableFields(copy, old);
        copy.setNoticeNo(formCodeService.nextCode(FORM_KEY, operName));
        copy.setInternalPlanId(null);
        copy.setActiveKey(null);
        copy.setWorkflowInstanceId(null);
        copy.setStage(STAGE_ENTRY);
        copy.setProgress(SfWitnessNoticeStage.NOTICE_ENTRY.getProgress());
        copy.setStatus(STATUS_DRAFT);
        copy.setVersion(0);
        copy.setDelFlag("0");
        copy.setCreateBy(operName);
        normalize(copy);
        witnessNoticeMapper.insertWitnessNotice(copy);
        return selectWitnessNoticeById(copy.getNoticeId(), userId);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public SfWitnessNotice submitWitnessNotice(Long noticeId, SfWitnessNotice incoming, String operName, Long userId)
    {
        SfWitnessNotice current = requireLockedExisting(noticeId);
        requireEditable(current);
        current = saveIncoming(current, incoming, operName);
        String opinion = incoming == null ? null : incoming.getWorkflowOpinion();
        SysWorkflowInstance instance;
        if (current.getWorkflowInstanceId() == null)
        {
            instance = workflowInstanceService.startWorkflowInstance(FORM_KEY, current.getNoticeId(), current.getNoticeNo(), operName);
            instance = workflowInstanceService.advanceWorkflowInstance(instance.getInstanceId(), 0, "submit",
                    userId, operName, opinion, operName);
            if (Integer.valueOf(SfWitnessNoticeYesNo.NO.getCode()).equals(current.getCustomerWitness()))
            {
                instance = workflowInstanceService.advanceWorkflowInstance(instance.getInstanceId(), 1, "submit",
                        userId, operName, "跳过客户出席", operName);
            }
        }
        else
        {
            SysWorkflowInstance active = requireWorkflowInstance(current);
            int nodeIndex = active.getCurrentNodeIndex() == null ? 0 : active.getCurrentNodeIndex();
            instance = workflowInstanceService.advanceWorkflowInstance(active.getInstanceId(), nodeIndex, "submit",
                    userId, operName, opinion, operName);
            if (current.getStage() != null && current.getStage() == STAGE_CUSTOMER)
            {
                syncInternalPlanNotice(current, operName);
            }
        }
        applyWorkflow(current, instance);
        current.setUpdateBy(operName);
        witnessNoticeMapper.updateWitnessNotice(current);
        return selectWitnessNoticeById(current.getNoticeId(), userId);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public SfWitnessNotice terminateWitnessNotice(Long noticeId, SfWitnessNotice incoming, String operName, Long userId)
    {
        SfWitnessNotice current = requireLockedExisting(noticeId);
        requireEditable(current);
        String reason = trim(incoming == null ? null : incoming.getWorkflowOpinion());
        if (StringUtils.isEmpty(reason))
        {
            reason = trim(incoming == null ? null : incoming.getRemark());
        }
        if (StringUtils.isEmpty(reason))
        {
            throw new ServiceException("请填写终止原因");
        }
        if (current.getWorkflowInstanceId() != null)
        {
            workflowInstanceService.terminateWorkflowInstance(current.getWorkflowInstanceId(), userId, operName, reason, operName);
        }
        current.setStatus(STATUS_TERMINATED);
        current.setUpdateBy(operName);
        current.setRemark(reason);
        witnessNoticeMapper.updateWitnessNotice(current);
        return selectWitnessNoticeById(current.getNoticeId(), userId);
    }

    @Override
    public int deleteWitnessNoticeByIds(Long[] noticeIds, String operName)
    {
        if (noticeIds == null || noticeIds.length == 0)
        {
            throw new ServiceException("请选择要删除的见证通知");
        }
        for (Long noticeId : noticeIds)
        {
            requireEditable(requireExisting(noticeId));
        }
        return witnessNoticeMapper.deleteWitnessNoticeByIds(noticeIds, operName);
    }

    private SfInternalWitnessPlan requireCandidatePlan(Long planId)
    {
        if (planId == null)
        {
            throw new ServiceException("请选择厂内见证计划");
        }
        SfInternalWitnessPlan source = witnessNoticeMapper.selectInternalWitnessPlanByIdForUpdate(planId);
        if (source == null || !Integer.valueOf(SOURCE_READY).equals(source.getPlanStatus()))
        {
            throw new ServiceException("请选择已确认且未关联通知单的厂内见证计划");
        }
        return source;
    }

    private SfInternalWitnessPlan requireInternalPlan(Long planId)
    {
        if (planId == null)
        {
            throw new ServiceException("请选择厂内见证计划");
        }
        SfInternalWitnessPlan source = witnessNoticeMapper.selectInternalWitnessPlanByIdForUpdate(planId);
        if (source == null)
        {
            throw new ServiceException("厂内见证计划不存在");
        }
        return source;
    }

    private SfWitnessNotice insertFromInternalPlan(SfInternalWitnessPlan source, String operName)
    {
        SfWitnessNotice notice = inheritSource(source);
        notice.setNoticeNo(formCodeService.nextCode(FORM_KEY, operName));
        notice.setInternalPlanId(source.getPlanId());
        notice.setActiveKey("IWP:" + source.getPlanId());
        notice.setCreateBy(operName);
        witnessNoticeMapper.insertWitnessNotice(notice);
        return notice;
    }

    private boolean canCreateFromInternalWorkflowTask(SfInternalWitnessPlan source, Long userId)
    {
        // 节点3待办以厂内见证计划运行实例为准，不使用见证通知首节点或静态按钮权限推导。
        if (source == null || source.getPlanId() == null || userId == null
                || !Integer.valueOf(SOURCE_READY).equals(source.getPlanStatus()))
        {
            return false;
        }
        SysWorkflowInstance instance = workflowInstanceService.selectWorkflowInstanceByBusiness(INTERNAL_FORM_KEY,
                source.getPlanId());
        return instance != null
                && Integer.valueOf(WorkflowInstanceStatus.RUNNING.getCode()).equals(instance.getInstanceStatus())
                && Integer.valueOf(INTERNAL_NOTICE_NODE).equals(instance.getCurrentNodeIndex())
                && workflowInstanceService.isCurrentAssignee(INTERNAL_FORM_KEY, instance.getInstanceId(), userId);
    }

    private SfWitnessNotice inheritSource(SfInternalWitnessPlan source)
    {
        SfWitnessNotice notice = new SfWitnessNotice();
        notice.setCategoryType(0);
        notice.setProductType(0);
        notice.setJobNo(source.getJobNo());
        notice.setProjectName(source.getProjectName());
        notice.setPlanBasis(source.getPlanBasis());
        notice.setComponentName(source.getComponentName());
        notice.setPlanProcess(source.getPlanProcess());
        notice.setWitnessPoint(source.getWitnessPoint());
        notice.setPlannedWitnessDate(source.getPlannedWitnessDate());
        notice.setWitnessDate(source.getPlannedWitnessDate());
        notice.setNoticeWorkDays(source.getNoticeWorkDays());
        notice.setNoticeDate(source.getNoticeDate());
        notice.setWorkArea(source.getWorkArea());
        notice.setSerialNo(source.getSerialNo());
        notice.setIsAb(source.getIsAb());
        notice.setMatchOffset(source.getMatchOffset());
        notice.setAttachmentJson(defaultJsonArray(source.getAttachmentJson()));
        notice.setCustomerWitness(SfWitnessNoticeYesNo.YES.getCode());
        notice.setIsNuclear(SfWitnessNoticeYesNo.NO.getCode());
        notice.setSupplierWitness(SfWitnessNoticeYesNo.NO.getCode());
        notice.setStage(STAGE_ENTRY);
        notice.setProgress(SfWitnessNoticeStage.NOTICE_ENTRY.getProgress());
        notice.setStatus(STATUS_DRAFT);
        notice.setVersion(0);
        notice.setDelFlag("0");
        normalize(notice);
        return notice;
    }

    private SfWitnessNotice saveIncoming(SfWitnessNotice current, SfWitnessNotice incoming, String operName)
    {
        if (incoming == null)
        {
            return current;
        }
        mergeStableFields(incoming, current);
        normalize(incoming);
        incoming.setUpdateBy(operName);
        incoming.setVersion((current.getVersion() == null ? 0 : current.getVersion()) + 1);
        witnessNoticeMapper.updateWitnessNotice(incoming);
        return requireLockedExisting(current.getNoticeId());
    }

    private void applyWorkflow(SfWitnessNotice notice, SysWorkflowInstance instance)
    {
        notice.setWorkflowInstanceId(instance.getInstanceId());
        if (Integer.valueOf(WorkflowInstanceStatus.COMPLETED.getCode()).equals(instance.getInstanceStatus()))
        {
            notice.setStage(STAGE_CLOSE);
            notice.setProgress(SfWitnessNoticeStage.CLOSE.getProgress());
            notice.setStatus(STATUS_CLOSED);
            return;
        }
        int index = instance.getCurrentNodeIndex() == null ? 0 : instance.getCurrentNodeIndex();
        int stage = Math.max(STAGE_ENTRY, Math.min(STAGE_CLOSE, index));
        notice.setStage(stage);
        notice.setProgress(SfWitnessNoticeStage.fromCode(stage).getProgress());
        notice.setStatus(index <= 0 ? STATUS_DRAFT : STATUS_PROCESSING);
    }

    private void syncInternalPlanNotice(SfWitnessNotice notice, String operName)
    {
        if (notice.getInternalPlanId() == null)
        {
            return;
        }
        Date noticeDate = notice.getCustomerAttendDate() == null ? notice.getWitnessDate() : notice.getCustomerAttendDate();
        witnessNoticeMapper.updateInternalWitnessNoticeLink(notice.getInternalPlanId(), noticeDate, notice.getNoticeNo(), operName);
    }

    private void enrichWorkflowSummary(SfWitnessNotice notice)
    {
        if (notice.getWorkflowInstanceId() == null)
        {
            JSONArray nodes = readNodes(workflowInstanceService.ensureEnabledWorkflowSnapshot(FORM_KEY, null).getConfigSnapshot());
            notice.setWorkflowNodes(workflowNodes(nodes));
            enrichWorkflowButtons(notice, nodes, nodeIndexByStage(notice.getStage()));
            return;
        }
        SysWorkflowInstance instance = workflowInstanceService.selectWorkflowInstanceById(notice.getWorkflowInstanceId());
        if (instance == null)
        {
            return;
        }
        applyWorkflow(notice, instance);
        notice.setCurrentNodeCode(instance.getCurrentNodeCode());
        notice.setCurrentNodeName(instance.getCurrentNodeName());
        notice.setCurrentAssigneeName(instance.getCurrentAssigneeName());
        notice.setHistoryComplete(instance.getHistoryComplete());
        JSONArray nodes = readNodes(instance.getConfigSnapshot());
        notice.setWorkflowNodes(workflowNodes(nodes));
        enrichWorkflowButtons(notice, nodes, instance.getCurrentNodeIndex() == null ? 0 : instance.getCurrentNodeIndex());
        List<Long> pendingIds = new ArrayList<>();
        int completed = 0;
        int total = 0;
        List<SysWorkflowTask> tasks = workflowInstanceService.selectWorkflowTaskHistory(instance.getInstanceId());
        if (tasks != null)
        {
            for (SysWorkflowTask task : tasks)
            {
                if (!Integer.valueOf(instance.getCurrentNodeRound()).equals(task.getNodeRound())
                        || !Integer.valueOf(0).equals(task.getRecordType()))
                {
                    continue;
                }
                total++;
                if (Integer.valueOf(1).equals(task.getTaskStatus()))
                {
                    completed++;
                }
                else if (Integer.valueOf(0).equals(task.getTaskStatus()) && task.getAssigneeUserId() != null)
                {
                    pendingIds.add(task.getAssigneeUserId());
                }
            }
        }
        notice.setCurrentAssigneeIds(pendingIds);
        notice.setCompletedAssigneeCount(completed);
        notice.setTotalAssigneeCount(total);
    }

    private void enrichWorkflowButtons(SfWitnessNotice notice, JSONArray nodes, int nodeIndex)
    {
        if (nodeIndex < 0 || nodeIndex >= nodes.size())
        {
            notice.setCanReject(false);
            notice.setSubmitButtonText("提交");
            return;
        }
        JSONObject node = nodes.getJSONObject(nodeIndex);
        notice.setCurrentNodeType(WorkflowNodeType.fromValue(node.get("type")).getCode());
        if (StringUtils.isEmpty(notice.getCurrentNodeName()))
        {
            notice.setCurrentNodeName(trim(node.getString("name")));
        }
        notice.setSignMode(WorkflowSignMode.fromCodeOrDefault(node.getInteger("signMode"), WorkflowSignMode.OR_SIGN).getCode());
        notice.setCanReject(Boolean.TRUE.equals(node.getBoolean("allowReject")));
        String configured = trim(node.getString("submitButtonText"));
        notice.setSubmitButtonText(StringUtils.isEmpty(configured) ? submitButtonText(nodes, nodeIndex) : configured);
    }

    private boolean canOperate(SfWitnessNotice notice, Long userId)
    {
        if (userId == null || isTerminal(notice))
        {
            return false;
        }
        if (notice.getWorkflowInstanceId() == null)
        {
            return canCreateDraft(userId);
        }
        return workflowInstanceService.isCurrentAssignee(FORM_KEY, notice.getWorkflowInstanceId(), userId)
                || workflowInstanceService.isWorkflowManager(FORM_KEY, userId);
    }

    private boolean canCreateDraft(Long userId)
    {
        return userId != null && (!workflowInstanceService.hasFirstNodeAssignees(FORM_KEY)
                || workflowInstanceService.isFirstNodeAssignee(FORM_KEY, userId)
                || workflowInstanceService.isWorkflowManager(FORM_KEY, userId));
    }

    private void requireEditable(SfWitnessNotice notice)
    {
        if (isTerminal(notice))
        {
            throw new ServiceException("见证通知已关闭或终止，不能修改");
        }
    }

    private boolean isTerminal(SfWitnessNotice notice)
    {
        return notice != null && (Integer.valueOf(STATUS_CLOSED).equals(notice.getStatus())
                || Integer.valueOf(STATUS_TERMINATED).equals(notice.getStatus()));
    }

    private SfWitnessNotice requireExisting(Long noticeId)
    {
        if (noticeId == null)
        {
            throw new ServiceException("见证通知ID不能为空");
        }
        SfWitnessNotice notice = witnessNoticeMapper.selectWitnessNoticeById(noticeId);
        if (notice == null)
        {
            throw new ServiceException("见证通知不存在");
        }
        return notice;
    }

    private SfWitnessNotice requireLockedExisting(Long noticeId)
    {
        SfWitnessNotice notice = witnessNoticeMapper.selectWitnessNoticeByIdForUpdate(noticeId);
        if (notice == null)
        {
            throw new ServiceException("见证通知不存在");
        }
        return notice;
    }

    private SysWorkflowInstance requireWorkflowInstance(SfWitnessNotice notice)
    {
        SysWorkflowInstance instance = workflowInstanceService.selectWorkflowInstanceById(notice.getWorkflowInstanceId());
        if (instance == null)
        {
            throw new ServiceException("流程实例不存在");
        }
        return instance;
    }

    private void mergeStableFields(SfWitnessNotice target, SfWitnessNotice old)
    {
        target.setNoticeId(old.getNoticeId());
        target.setInternalPlanId(old.getInternalPlanId());
        target.setWorkflowInstanceId(old.getWorkflowInstanceId());
        target.setActiveKey(old.getActiveKey());
        target.setNoticeNo(old.getNoticeNo());
        target.setStage(old.getStage());
        target.setProgress(old.getProgress());
        target.setStatus(old.getStatus());
        target.setVersion(old.getVersion());
        target.setCreateBy(old.getCreateBy());
        target.setCreateTime(old.getCreateTime());
        target.setDelFlag(old.getDelFlag());
    }

    private void copyEditableFields(SfWitnessNotice target, SfWitnessNotice source)
    {
        target.setCategoryType(source.getCategoryType());
        target.setProductType(source.getProductType());
        target.setJobNo(source.getJobNo());
        target.setProjectName(source.getProjectName());
        target.setPlanBasis(source.getPlanBasis());
        target.setComponentName(source.getComponentName());
        target.setSupplierName(source.getSupplierName());
        target.setPlanProcess(source.getPlanProcess());
        target.setWitnessPoint(source.getWitnessPoint());
        target.setPlannedWitnessDate(source.getPlannedWitnessDate());
        target.setWitnessDate(source.getWitnessDate());
        target.setNoticeWorkDays(source.getNoticeWorkDays());
        target.setNoticeDate(source.getNoticeDate());
        target.setWorkArea(source.getWorkArea());
        target.setSerialNo(source.getSerialNo());
        target.setIsAb(source.getIsAb());
        target.setMatchOffset(source.getMatchOffset());
        target.setCustomerWitness(source.getCustomerWitness());
        target.setIsNuclear(source.getIsNuclear());
        target.setSupplierWitness(source.getSupplierWitness());
        target.setSupplierContact(source.getSupplierContact());
        target.setSupplierPhone(source.getSupplierPhone());
        target.setCustomerAttendJson(source.getCustomerAttendJson());
        target.setInternalAttendJson(source.getInternalAttendJson());
        target.setCustomerAttendDate(source.getCustomerAttendDate());
        target.setExecutionJson(source.getExecutionJson());
        target.setWitnessResult(source.getWitnessResult());
        target.setAuditJson(source.getAuditJson());
        target.setAuditResult(source.getAuditResult());
        target.setFormJson(source.getFormJson());
        target.setAttachmentJson(source.getAttachmentJson());
        target.setRemark(source.getRemark());
    }

    private void normalize(SfWitnessNotice notice)
    {
        notice.setNoticeNo(trim(notice.getNoticeNo()));
        notice.setJobNo(trim(notice.getJobNo()));
        notice.setProjectName(trim(notice.getProjectName()));
        notice.setComponentName(trim(notice.getComponentName()));
        notice.setSupplierName(trim(notice.getSupplierName()));
        notice.setPlanProcess(trim(notice.getPlanProcess()));
        notice.setWitnessPoint(trim(notice.getWitnessPoint()));
        notice.setWorkArea(trim(notice.getWorkArea()));
        notice.setSerialNo(trim(notice.getSerialNo()));
        notice.setSupplierContact(trim(notice.getSupplierContact()));
        notice.setSupplierPhone(trim(notice.getSupplierPhone()));
        notice.setCustomerAttendJson(defaultJsonObject(notice.getCustomerAttendJson()));
        notice.setInternalAttendJson(defaultJsonObject(notice.getInternalAttendJson()));
        notice.setExecutionJson(defaultJsonObject(notice.getExecutionJson()));
        notice.setAuditJson(defaultJsonObject(notice.getAuditJson()));
        notice.setFormJson(defaultJsonObject(notice.getFormJson()));
        notice.setAttachmentJson(defaultJsonArray(notice.getAttachmentJson()));
        if (notice.getVersion() == null)
        {
            notice.setVersion(0);
        }
    }

    private void normalizeQuery(SfWitnessNotice notice)
    {
        if (notice == null)
        {
            return;
        }
        notice.setNoticeNo(trim(notice.getNoticeNo()));
        notice.setJobNo(trim(notice.getJobNo()));
        notice.setComponentName(trim(notice.getComponentName()));
        notice.setSupplierName(trim(notice.getSupplierName()));
        notice.setFilter(trim(notice.getFilter()));
        notice.setNoticeIds(trim(notice.getNoticeIds()));
    }

    private void normalizeCandidate(SfInternalWitnessPlan plan)
    {
        if (plan == null)
        {
            return;
        }
        plan.setJobNo(trim(plan.getJobNo()));
        plan.setComponentName(trim(plan.getComponentName()));
        plan.setWitnessPoint(trim(plan.getWitnessPoint()));
        plan.setFilter(trim(plan.getFilter()));
    }

    private void fillLabels(SfWitnessNotice notice)
    {
        notice.setCategoryTypeLabel(notice.getCategoryType() == null || notice.getCategoryType() == 0 ? "厂内见证" : String.valueOf(notice.getCategoryType()));
        notice.setProductTypeLabel(notice.getProductType() == null || notice.getProductType() == 0 ? "常规" : "核电");
        notice.setCustomerWitnessLabel(SfWitnessNoticeYesNo.label(notice.getCustomerWitness()));
        notice.setIsNuclearLabel(SfWitnessNoticeYesNo.label(notice.getIsNuclear()));
        notice.setStageLabel(SfWitnessNoticeStage.fromCode(notice.getStage()).getLabel());
        notice.setStatusLabel(SfWitnessNoticeStatus.fromCode(notice.getStatus()).getLabel());
    }

    private JSONArray readNodes(String configSnapshot)
    {
        JSONObject config = JSON.parseObject(StringUtils.defaultIfEmpty(configSnapshot, "{}"));
        JSONArray nodes = config.getJSONArray("nodes");
        return nodes == null ? new JSONArray() : nodes;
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
            node.put("stage", stageForNode(source, i));
            node.put("sectionKeys", source.get("sectionKeys"));
            node.put("signMode", source.get("signMode"));
            values.add(node);
        }
        return values;
    }

    private Integer stageForNode(JSONObject node, int index)
    {
        if (node.getInteger("stage") != null)
        {
            return node.getInteger("stage");
        }
        if (WorkflowNodeType.END == WorkflowNodeType.fromValue(node.get("type")))
        {
            return STAGE_CLOSE;
        }
        return Math.max(STAGE_ENTRY, Math.min(STAGE_CLOSE, index));
    }

    private int nodeIndexByStage(Integer stage)
    {
        return stage == null ? 0 : Math.max(0, Math.min(STAGE_CLOSE, stage));
    }

    private String submitButtonText(JSONArray nodes, int nodeIndex)
    {
        if (nodeIndex + 1 >= nodes.size())
        {
            return "提交";
        }
        JSONObject next = nodes.getJSONObject(nodeIndex + 1);
        if (WorkflowNodeType.END == WorkflowNodeType.fromValue(next.get("type")))
        {
            return "提交";
        }
        String nextName = trim(next.getString("name"));
        return StringUtils.isEmpty(nextName) ? "提交" : "提交至" + nextName;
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
        item.put("taskStatus", task.getTaskStatus());
        item.put("actionCode", task.getActionCode());
        item.put("opinion", task.getOpinion());
        item.put("toNodeCode", task.getToNodeCode());
        item.put("toNodeName", task.getToNodeName());
        item.put("operateTime", task.getOperateTime());
        item.put("remark", task.getRemark());
        return item;
    }

    private JSONArray options(Object[][] rows)
    {
        JSONArray options = new JSONArray();
        for (Object[] row : rows)
        {
            JSONObject option = new JSONObject();
            option.put("label", row[0]);
            option.put("value", row[1]);
            options.add(option);
        }
        return options;
    }

    private String defaultJsonObject(String value)
    {
        return StringUtils.defaultIfEmpty(trim(value), "{}");
    }

    private String defaultJsonArray(String value)
    {
        return StringUtils.defaultIfEmpty(trim(value), "[]");
    }

    private void checkBody(SfWitnessNotice notice)
    {
        if (notice == null)
        {
            throw new ServiceException("见证通知不能为空");
        }
    }

    private String trim(String value)
    {
        return value == null ? "" : value.trim();
    }
}
