package com.liangyu.system.service.impl;

import com.alibaba.fastjson2.JSON;
import com.alibaba.fastjson2.JSONArray;
import com.alibaba.fastjson2.JSONObject;
import com.liangyu.common.core.domain.entity.SysUser;
import com.liangyu.common.exception.ServiceException;
import com.liangyu.common.utils.StringUtils;
import com.liangyu.common.utils.poi.ExcelImportErrorFileUtils;
import com.liangyu.common.utils.poi.ExcelImportErrorFileUtils.ErrorDetail;
import com.liangyu.common.utils.poi.ExcelImportErrorFileUtils.ErrorMark;
import com.liangyu.common.utils.poi.ExcelImportErrorFileUtils.ImportSummary;
import com.liangyu.common.utils.poi.ExcelUtil;
import com.liangyu.system.domain.SfRcaReport;
import com.liangyu.system.domain.SfDictData;
import com.liangyu.system.domain.SfInternalWitnessPlan;
import com.liangyu.system.domain.SfWorkContact;
import com.liangyu.system.domain.SysWorkflowInstance;
import com.liangyu.system.domain.SysWorkflowConfig;
import com.liangyu.system.domain.SysWorkflowTask;
import com.liangyu.system.domain.dto.SfRcaAnalysisAutosaveRequest;
import com.liangyu.system.domain.vo.SfRcaReportExportVo;
import com.liangyu.system.domain.vo.SfRcaSourcePlanOptionVo;
import com.liangyu.system.enums.BusinessFormKey;
import com.liangyu.system.enums.SfRcaCloseResult;
import com.liangyu.system.enums.SfRcaIssueCategory;
import com.liangyu.system.enums.SfRcaIssueLevel;
import com.liangyu.system.enums.SfRcaMeasureStatus;
import com.liangyu.system.enums.SfRcaResponsibilityWeight;
import com.liangyu.system.enums.SfRcaStage;
import com.liangyu.system.enums.SfRcaStatus;
import com.liangyu.system.enums.WorkflowInstanceStatus;
import com.liangyu.system.enums.WorkflowNodeType;
import com.liangyu.system.enums.WorkflowTaskStatus;
import com.liangyu.system.mapper.SfRcaReportMapper;
import com.liangyu.system.mapper.SfInternalWitnessPlanMapper;
import com.liangyu.system.mapper.SfWorkContactMapper;
import com.liangyu.system.mapper.SysUserMapper;
import com.liangyu.system.service.ISfRcaReportService;
import com.liangyu.system.service.ISysFormCodeService;
import com.liangyu.system.service.ISysWorkflowConfigService;
import com.liangyu.system.service.ISysWorkflowInstanceService;
import jakarta.servlet.http.HttpServletResponse;
import java.util.ArrayList;
import java.util.Date;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.io.ByteArrayInputStream;
import java.time.LocalDate;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.ss.usermodel.WorkbookFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.multipart.MultipartFile;

/** RCA 纵向切片实现；业务 JSON 行权限和通用工作流任务在同一事务内更新。 */
@Service
public class SfRcaReportServiceImpl implements ISfRcaReportService
{
    private static final int TEXTAREA_MAX_LENGTH = 500;
    private static final Integer FORM_KEY = BusinessFormKey.RCA.code();
    private static final int RECORD_TYPE_TASK = 0;
    private static final String ADDED_ASSIGNEE_REMARK = "当前节点追加办理人";
    private static final String NODE_ANALYSIS = "ANALYSIS";
    private static final String NODE_ANALYSIS_NAME = "组织原因分析";
    private static final String REMARK_ANALYST = "分析人员";
    private static final String REMARK_LEAD_ANALYST = "主分析人员";
    private static final String ACTION_ANALYSIS_FILL = "analysisFill";
    private static final String REMARK_ANALYSIS_FILL_NOTICE = "原因分析协填通知";
    private static final String REMARK_NODE_ASSIGNEE = "节点办理人";
    private static final String SECTION_PROBLEM = "problem";
    private static final String SECTION_ANALYSIS = "analysis";
    private static final String SECTION_CAUSE_REVIEW = "cause_review";
    private static final String FORM_CAUSE_REVIEW = "causeReview";
    private static final String SECTION_DUTY_MEASURE = "duty_measure";
    private static final String SECTION_CLOSE_VERIFY = "close_verify";

    @Autowired private SfRcaReportMapper reportMapper;
    @Autowired private SfWorkContactMapper workContactMapper;
    @Autowired private SfInternalWitnessPlanMapper internalWitnessPlanMapper;
    @Autowired private SysUserMapper userMapper;
    @Autowired private ISysFormCodeService formCodeService;
    @Autowired private ISysWorkflowConfigService workflowConfigService;
    @Autowired private ISysWorkflowInstanceService workflowInstanceService;
    @Autowired private PlatformTransactionManager transactionManager;

    @Override
    public List<SfRcaReport> selectRcaReportList(SfRcaReport report)
    {
        normalizeQuery(report);
        List<SfRcaReport> rows = reportMapper.selectRcaReportList(report);
        if (rows != null) rows.forEach(this::enrichProgress);
        return rows;
    }

    @Override
    public List<SfRcaReportExportVo> selectRcaReportExportList(SfRcaReport report)
    {
        List<SfRcaReportExportVo> rows = new ArrayList<>();
        for (SfRcaReport item : selectRcaReportList(report))
        {
            SfRcaReportExportVo row = new SfRcaReportExportVo();
            row.setReportNo(item.getReportNo());
            row.setProjectName(item.getProjectName());
            row.setJobNo(item.getJobNo());
            row.setComponentName(item.getComponentName());
            row.setProductType(item.getProductType());
            row.setIssueCategory(enumLabel(item.getIssueCategory(), true));
            row.setIssueLevel(enumLabel(item.getIssueLevel(), false));
            row.setHasNcr(Integer.valueOf(1).equals(item.getHasNcr()) ? "是" : "否");
            row.setNcrNo(item.getNcrNo());
            row.setCompilerUserName(item.getCompilerUserName());
            row.setCompileDate(item.getCompileDate());
            row.setProblemDescription(item.getProblemDescription());
            row.setStatus(item.getStatus() == null ? "" : SfRcaStatus.fromCode(item.getStatus()).getLabel());
            row.setStage(item.getStage() == null ? "" : SfRcaStage.fromCode(item.getStage()).getLabel());
            row.setProgress(item.getProgress());
            rows.add(row);
        }
        return rows;
    }

    @Override
    public SfRcaReport selectRcaReportById(Long reportId, Long userId)
    {
        return selectRcaReportById(reportId, userId, false);
    }

    @Override
    public SfRcaReport selectRcaReportById(Long reportId, Long userId, boolean hasDraftSubmitPermission)
    {
        SfRcaReport report = requireExisting(reportId);
        enrichWorkflowSummary(report, userId, hasDraftSubmitPermission);
        enrichRowPermissions(report, userId, hasDraftSubmitPermission);
        return report;
    }

    @Override
    public JSONObject selectWorkflowHistory(Long reportId)
    {
        SfRcaReport report = requireExisting(reportId);
        JSONObject form = readForm(report.getFormJson());
        JSONArray analysisParticipants = array(form.getJSONObject(SECTION_ANALYSIS), "participants");
        JSONObject result = new JSONObject();
        result.put("rounds", new JSONArray());
        result.put("businessEvents", array(form, "businessEvents"));
        if (report.getWorkflowInstanceId() == null) return result;
        SysWorkflowInstance instance = requireWorkflowInstance(report);
        result.put("instanceStartTime", instance.getCreateTime());
        result.put("instanceEndTime", isTerminalInstance(instance) ? instance.getUpdateTime() : null);
        result.put("logs", workflowInstanceService.selectWorkflowLogsByInstanceId(instance.getInstanceId()));
        result.put("messages", workflowInstanceService.selectWorkflowMessagesByInstanceId(instance.getInstanceId(), null));
        Map<Integer, JSONObject> grouped = new LinkedHashMap<>();
        for (SysWorkflowTask task : safeTasks(workflowInstanceService.selectWorkflowTaskHistory(instance.getInstanceId())))
        {
            JSONObject round = grouped.computeIfAbsent(task.getNodeRound(), key -> workflowRound(task));
            round.getJSONArray("tasks").add(workflowTask(task, analysisParticipants));
        }
        result.getJSONArray("rounds").addAll(grouped.values());
        return result;
    }

    @Override
    public JSONObject selectRcaOptions(Long userId, String userName, String nickName)
    {
        JSONObject data = new JSONObject();
        data.put("formKey", FORM_KEY);
        data.put("statusOptions", SfRcaStatus.options());
        data.put("stageOptions", SfRcaStage.options());
        data.put("issueCategoryOptions", SfRcaIssueCategory.options());
        data.put("issueLevelOptions", SfRcaIssueLevel.options());
        data.put("yesNoOptions", yesNoOptions());
        data.put("leadOptions", yesNoOptions());
        data.put("responsibilityWeightOptions", SfRcaResponsibilityWeight.options());
        data.put("measureStatusOptions", SfRcaMeasureStatus.options());
        data.put("closeResultOptions", SfRcaCloseResult.options());
        data.put("deleteCandidateStatuses", JSON.parseArray("[0,2]"));
        data.put("terminalStatuses", JSON.parseArray("[2,3]"));
        JSONObject currentUser = new JSONObject();
        currentUser.put("userId", userId);
        currentUser.put("userName", userName);
        currentUser.put("nickName", nickName);
        data.put("currentUser", currentUser);
        JSONArray nodes = new JSONArray();
        boolean enabled = false;
        String workflowStartDisabledReason = null;
        try
        {
            nodes = readNodes(workflowInstanceService.ensureEnabledWorkflowSnapshot(FORM_KEY, null).getConfigSnapshot());
            enabled = true;
        }
        catch (ServiceException exception)
        {
            // 业务模板只维持文档结构；新实例仍必须通过启用快照校验。
            nodes = readBusinessTemplateNodes();
            workflowStartDisabledReason = StringUtils.defaultIfEmpty(trim(exception.getMessage()),
                    "RCA 流程未启用，请先启用流程");
        }
        data.put("workflowNodes", workflowNodes(nodes));
        data.put("workflowStartEnabled", enabled);
        if (!enabled) data.put("workflowStartDisabledReason", workflowStartDisabledReason);
        data.put("initialCanOperate", enabled && canStartWorkflow(userId, false));
        data.put("firstNodeHasAssignees", enabled && workflowInstanceService.hasFirstNodeAssignees(FORM_KEY));
        return data;
    }

    @Override
    public List<SfRcaSourcePlanOptionVo> selectSourcePlanOptions(String keyword, int pageNum, int pageSize, Long selectedValue)
    {
        return withOptionMeta(reportMapper.selectSourcePlanOptions(trimToNull(keyword), selectedValue,
                optionOffset(pageNum, pageSize), optionPageSize(pageSize)));
    }

    @Override
    public List<SfRcaSourcePlanOptionVo> selectWorkContactOptions(String keyword, int pageNum, int pageSize, Long selectedValue)
    {
        return withOptionMeta(reportMapper.selectWorkContactOptions(trimToNull(keyword), selectedValue,
                optionOffset(pageNum, pageSize), optionPageSize(pageSize)));
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public SfRcaReport insertRcaReport(SfRcaReport report, String operName, String operatorDisplayName, Long userId)
    {
        checkBody(report);
        normalize(report);
        report.setCompilerUserId(userId);
        report.setCompilerUserName(first(operatorDisplayName, operName));
        if (report.getCompileDate() == null) report.setCompileDate(new Date());
        resolveReferenceSnapshots(report);
        resolveWorkContactSnapshot(report);
        validateMainFields(report);
        report.setFormJson(emptyForm().toJSONString());
        if (StringUtils.isEmpty(report.getReportNo())) report.setReportNo(formCodeService.nextCode(FORM_KEY, operName));
        ensureReportNoUnique(report);
        report.setStatus(SfRcaStatus.DRAFT.getCode());
        report.setStage(SfRcaStage.PROBLEM.getCode());
        report.setWorkflowInstanceId(null);
        report.setDelFlag("0");
        report.setCreateBy(operName);
        reportMapper.insertRcaReport(report);
        return selectRcaReportById(report.getReportId(), userId);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public int updateRcaReport(SfRcaReport incoming, String operName, Long userId)
    {
        checkBody(incoming);
        SfRcaReport current = requireLockedExisting(incoming.getReportId());
        if (isFinished(current)) throw new ServiceException("RCA 已结束，不能修改");
        if (current.getWorkflowInstanceId() != null)
            throw new ServiceException("流程已启动，请通过当前节点办理接口保存内容");
        Long previousProcessDictId = current.getProcessDictId();
        String previousProcessName = current.getProcessName();
        Long previousWitnessPointDictId = current.getWitnessPointDictId();
        String previousWitnessPointName = current.getWitnessPointName();
        copyMainFields(current, incoming);
        current.setAttachmentJson(incoming.getAttachmentJson());
        current.setRemark(incoming.getRemark());
        normalize(current);
        resolveReferenceSnapshots(current, previousProcessDictId, previousProcessName,
                previousWitnessPointDictId, previousWitnessPointName);
        resolveWorkContactSnapshot(current);
        validateMainFields(current);
        ensureReportNoUnique(current);
        current.setUpdateBy(operName);
        return reportMapper.updateRcaReport(current);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public SfRcaReport copyRcaReport(Long reportId, String operName, String operatorDisplayName, Long userId)
    {
        SfRcaReport source = requireExisting(reportId);
        SfRcaReport copy = new SfRcaReport();
        copyMainFields(copy, source);
        copy.setReportNo(null);
        copy.setFormJson(emptyForm().toJSONString());
        copy.setAttachmentJson(source.getAttachmentJson());
        copy.setRemark(source.getRemark());
        return insertRcaReport(copy, operName, operatorDisplayName, userId);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public SfRcaReport autosaveAnalysis(Long reportId, SfRcaAnalysisAutosaveRequest request, String operName, Long userId)
    {
        if (request == null) throw new ServiceException("原因分析自动保存内容不能为空");
        SfRcaReport current = requireLockedExisting(reportId);
        requireExpectedAnalysisAutosaveStage(current, request);
        mergeAnalysisAutosave(current, request, userId);
        reportMapper.updateRcaReport(stampUpdate(current, operName));
        return selectRcaReportById(reportId, userId);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public SfRcaReport submitRcaReport(Long reportId, SfRcaReport incoming, String operName,
            String operatorDisplayName, Long userId, boolean hasDraftSubmitPermission)
    {
        SfRcaReport current = requireLockedExisting(reportId);
        requireExpectedStage(current, incoming);
        SysWorkflowInstance instance = current.getWorkflowInstanceId() == null ? null : requireWorkflowInstance(current);
        int stage = current.getStage() == null ? 0 : current.getStage();
        String opinion = incoming == null ? null : incoming.getWorkflowOpinion();
        List<Long> additionalTargetAssigneeIds = incoming == null ? null : incoming.getAdditionalTargetAssigneeIds();
        if (stage == SfRcaStage.PROBLEM.getCode())
        {
            saveProblem(current, incoming, operName);
            if (Integer.valueOf(1).equals(current.getHasNcr()))
            {
                if (!hasDraftSubmitPermission) throw new ServiceException("当前用户没有提交权限，不能关闭 RCA");
                validateMainFields(current);
                appendBusinessEvent(current, "NCR_DIRECT_CLOSE", "关联 NCR，RCA 无需启动分析流程直接关闭",
                        userId, operatorDisplayName);
                current.setStatus(SfRcaStatus.CLOSED.getCode());
                current.setStage(SfRcaStage.COMPLETED.getCode());
                reportMapper.updateRcaReport(stampUpdate(current, operName));
                return selectRcaReportById(reportId, userId);
            }
            requireCanOperate(current, userId, "提交/审批", hasDraftSubmitPermission);
            validateProblem(current);
            instance = workflowInstanceService.startWorkflowInstance(FORM_KEY, current.getReportId(),
                    current.getReportNo(), operName);
            instance = workflowInstanceService.advanceWorkflowInstance(instance.getInstanceId(), 0, "submit",
                    userId, operName, opinion, operName, additionalTargetAssigneeIds);
        }
        else if (stage == SfRcaStage.ANALYSIS.getCode())
        {
            requireCanOperate(current, userId, "提交/审批", false);
            List<Long> participantIds = analysisParticipantIds(readForm(current.getFormJson()));
            validateAnalysisCoordinatorConfirmation(current, instance, participantIds);
            workflowInstanceService.finishRcaAnalysisParticipantTasks(instance.getInstanceId(),
                    instance.getCurrentNodeRound(), participantIds, operName);
            reportMapper.updateRcaReport(stampUpdate(current, operName));
            instance = workflowInstanceService.advanceWorkflowInstance(instance.getInstanceId(),
                    instance.getCurrentNodeIndex(), "submit", userId, operName, opinion, operName,
                    additionalTargetAssigneeIds);
        }
        else if (stage == SfRcaStage.CAUSE_REVIEW.getCode())
        {
            requireCanOperate(current, userId, "提交/审批", false);
            saveCauseReview(current, incoming, operName, userId, operatorDisplayName);
            instance = workflowInstanceService.advanceWorkflowInstance(instance.getInstanceId(),
                    instance.getCurrentNodeIndex(), "submit", userId, operName, opinion, operName,
                    additionalTargetAssigneeIds);
        }
        else if (stage == SfRcaStage.DUTY_MEASURE.getCode())
        {
            requireCanOperate(current, userId, "提交/审批", false);
            boolean executor = isAddedExecutor(instance, userId);
            if (executor)
            {
                rejectAdditionalTargetsForPersonalTask(additionalTargetAssigneeIds, "措施执行人个人提交");
                mergeMeasureExecution(current, incoming, userId);
                validateExecutorMeasures(current, userId);
            }
            else
            {
                saveCombinedForCoordinator(current, incoming, operName, false, userId);
                validateCoordinatorCompletion(current, instance);
            }
            reportMapper.updateRcaReport(stampUpdate(current, operName));
            instance = workflowInstanceService.advanceWorkflowInstance(instance.getInstanceId(),
                    instance.getCurrentNodeIndex(), "submit", userId, operName, opinion, operName,
                    additionalTargetAssigneeIds);
        }
        else if (stage == SfRcaStage.CLOSE_VERIFY.getCode())
        {
            requireCanOperate(current, userId, "提交/审批", false);
            saveCloseVerify(current, incoming, operName, userId, operatorDisplayName);
            validateCloseVerify(current);
            reportMapper.updateRcaReport(stampUpdate(current, operName));
            instance = workflowInstanceService.advanceWorkflowInstance(instance.getInstanceId(),
                    instance.getCurrentNodeIndex(), "submit", userId, operName, opinion, operName,
                    additionalTargetAssigneeIds);
        }
        else
        {
            throw new ServiceException("RCA 已结束，不能重复提交");
        }
        applyWorkflow(current, instance);
        reportMapper.updateRcaReport(stampUpdate(current, operName));
        return selectRcaReportById(reportId, userId);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public SfRcaReport inviteAnalysisParticipants(Long reportId, SfRcaReport incoming, String operName, Long userId)
    {
        SfRcaReport current = requireLockedExisting(reportId);
        requireExpectedStage(current, incoming);
        if (!Integer.valueOf(SfRcaStage.ANALYSIS.getCode()).equals(current.getStage()))
            throw new ServiceException("仅组织原因分析节点允许邀请分析人员");
        requireCanOperate(current, userId, "邀请分析人员", false);
        SysWorkflowInstance instance = requireWorkflowInstance(current);
        if (isAddedExecutor(instance, userId)) throw new ServiceException("分析人员无权邀请其他分析人员");
        saveAnalysisRosterForCoordinator(current, incoming, operName);
        List<Long> participantIds = analysisParticipantIds(readForm(current.getFormJson()));
        requireNoCurrentAnalysisCoordinatorOverlap(instance, participantIds);
        reportMapper.updateRcaReport(stampUpdate(current, operName));
        workflowInstanceService.appendCurrentNodeNotices(instance.getInstanceId(), instance.getCurrentNodeIndex(),
                participantIds, ACTION_ANALYSIS_FILL, REMARK_ANALYSIS_FILL_NOTICE, userId, operName);
        return selectRcaReportById(reportId, userId);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public SfRcaReport inviteMeasureExecutors(Long reportId, SfRcaReport incoming, String operName, Long userId)
    {
        SfRcaReport current = requireLockedExisting(reportId);
        requireExpectedStage(current, incoming);
        if (!Integer.valueOf(SfRcaStage.DUTY_MEASURE.getCode()).equals(current.getStage()))
            throw new ServiceException("仅责任判定与纠正措施节点允许邀请执行人");
        requireCanOperate(current, userId, "邀请执行人", false);
        SysWorkflowInstance instance = requireWorkflowInstance(current);
        if (isAddedExecutor(instance, userId)) throw new ServiceException("措施执行人无权邀请其他执行人");
        saveCombinedForCoordinator(current, incoming, operName, true, userId);
        JSONObject form = readForm(current.getFormJson());
        JSONArray measures = form.getJSONObject("combined").getJSONArray("measures");
        List<Long> executorIds = userIds(measures, "executorUserId");
        if (executorIds.isEmpty()) throw new ServiceException("至少需要指定一名措施执行人");
        requireNoMeasureCoordinatorOverlap(userId, executorIds);
        reportMapper.updateRcaReport(stampUpdate(current, operName));
        workflowInstanceService.appendCurrentNodeAssignees(instance.getInstanceId(),
                instance.getCurrentNodeIndex(), executorIds, userId, operName);
        return selectRcaReportById(reportId, userId);
    }

    @Override
    public JSONObject previewRcaSubmit(Long reportId, Long userId, boolean hasDraftSubmitPermission)
    {
        SfRcaReport current = requireExisting(reportId);
        requireCanOperate(current, userId, "提交/审批", hasDraftSubmitPermission);
        return workflowInstanceService.previewSubmit(FORM_KEY, reportId, userId);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public SfRcaReport rejectRcaReport(Long reportId, SfRcaReport incoming, String operName, Long userId)
    {
        SfRcaReport current = requireLockedExisting(reportId);
        requireExpectedStage(current, incoming);
        requireCanOperate(current, userId, "退回", false);
        SysWorkflowInstance instance = requireWorkflowInstance(current);
        String opinion = incoming == null ? null : incoming.getWorkflowOpinion();
        if (StringUtils.isEmpty(trim(opinion))) throw new ServiceException("退回意见不能为空");
        if (Integer.valueOf(SfRcaStage.CLOSE_VERIFY.getCode()).equals(current.getStage()))
        {
            resetMeasureInvitationForRework(current);
            reportMapper.updateRcaReport(stampUpdate(current, operName));
        }
        instance = workflowInstanceService.rollbackWorkflowInstance(instance.getInstanceId(),
                instance.getCurrentNodeIndex(), instance.getCurrentNodeIndex() - 1, "reject",
                userId, operName, opinion, operName);
        applyWorkflow(current, instance);
        if (requiresAnalysisReinvite(current.getStage()))
            resetAnalysisInvitationForRework(current);
        reportMapper.updateRcaReport(stampUpdate(current, operName));
        return selectRcaReportById(reportId, userId);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public SfRcaReport rollbackRcaReport(Long reportId, SfRcaReport incoming, String operName, Long userId)
    {
        SfRcaReport current = requireLockedExisting(reportId);
        requireExpectedStage(current, incoming);
        requireCanOperate(current, userId, "回退", false);
        SysWorkflowInstance instance = requireWorkflowInstance(current);
        if (Integer.valueOf(SfRcaStage.CLOSE_VERIFY.getCode()).equals(current.getStage())
                && incoming != null && "DUTY_MEASURE".equalsIgnoreCase(trim(incoming.getRollbackTargetNodeCode())))
        {
            resetMeasureInvitationForRework(current);
            reportMapper.updateRcaReport(stampUpdate(current, operName));
        }
        instance = workflowInstanceService.rollbackWorkflowInstance(instance.getInstanceId(),
                instance.getCurrentNodeIndex(), incoming == null ? null : incoming.getRollbackTargetNodeCode(),
                userId, operName, incoming == null ? null : incoming.getWorkflowOpinion(), operName);
        applyWorkflow(current, instance);
        if (requiresAnalysisReinvite(current.getStage()))
            resetAnalysisInvitationForRework(current);
        reportMapper.updateRcaReport(stampUpdate(current, operName));
        return selectRcaReportById(reportId, userId);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public SfRcaReport withdrawRcaReport(Long reportId, SfRcaReport incoming, String operName, Long userId)
    {
        SfRcaReport current = requireLockedExisting(reportId);
        SysWorkflowInstance instance = workflowInstanceService.withdrawWorkflowInstance(
                requireInstanceId(current), userId, operName, operName);
        applyWorkflow(current, instance);
        if (requiresAnalysisReinvite(current.getStage()))
            resetAnalysisInvitationForRework(current);
        reportMapper.updateRcaReport(stampUpdate(current, operName));
        return selectRcaReportById(reportId, userId);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public SfRcaReport terminateRcaReport(Long reportId, SfRcaReport incoming, String operName, Long userId)
    {
        SfRcaReport current = requireLockedExisting(reportId);
        String reason = incoming == null ? null : incoming.getWorkflowOpinion();
        if (StringUtils.isEmpty(trim(reason))) throw new ServiceException("终止原因不能为空");
        workflowInstanceService.terminateWorkflowInstance(requireInstanceId(current), userId, operName, reason, operName);
        current.setStatus(SfRcaStatus.TERMINATED.getCode());
        reportMapper.updateRcaReport(stampUpdate(current, operName));
        return selectRcaReportById(reportId, userId);
    }

    @Override
    public JSONObject importRcaDrafts(MultipartFile file, String operName, String operatorDisplayName, Long userId)
    {
        if (file == null || file.isEmpty()) throw new ServiceException("请选择要导入的文件");
        byte[] workbookBytes;
        try
        {
            workbookBytes = file.getBytes();
            List<SfRcaReportExportVo> input = new ExcelUtil<>(SfRcaReportExportVo.class)
                    .importExcel(new ByteArrayInputStream(workbookBytes));
            List<SfRcaReport> drafts = new ArrayList<>();
            JSONArray errors = new JSONArray();
            List<ErrorMark> marks = new ArrayList<>();
            String sheetName = firstSheetName(workbookBytes);
            Set<String> reportNos = new LinkedHashSet<>();
            for (int i = 0; i < input.size(); i++)
            {
                try
                {
                    SfRcaReport draft = fromImportRow(input.get(i));
                    normalize(draft);
                    validateMainFields(draft);
                    if (draft.getReportNo() != null && !reportNos.add(draft.getReportNo()))
                        throw new ServiceException("报告编号在导入文件中重复");
                    if (draft.getReportNo() != null && reportMapper.selectRcaReportByNo(draft.getReportNo()) != null)
                        throw new ServiceException("RCA 报告编号已存在");
                    drafts.add(draft);
                }
                catch (RuntimeException e)
                {
                    JSONObject error = new JSONObject();
                    error.put("sheetName", sheetName);
                    error.put("rowNumber", i + 2);
                    error.put("reason", e.getMessage());
                    errors.add(error);
                    marks.add(new ErrorMark(sheetName, i + 1, -1, 0, 11, e.getMessage()));
                }
            }
            if (!errors.isEmpty())
            {
                int total = input.size();
                ImportSummary summary = new ImportSummary(total, 0, total, 0, null,
                        "导入文件存在业务校验错误，已回滚全部数据", "RCA报告导入模板", "修正错误标注后重新导入");
                String errorFileName = ExcelImportErrorFileUtils.markAndSave(workbookBytes,
                        file.getOriginalFilename(), marks, summary, ExcelImportErrorFileUtils.errorDetailsFrom(errors));
                return importFailureResult(file.getOriginalFilename(), total, errors, errorFileName,
                        "导入文件存在业务校验错误，已回滚全部数据");
            }
            TransactionTemplate transaction = new TransactionTemplate(transactionManager);
            transaction.executeWithoutResult(status -> {
                for (SfRcaReport draft : drafts) insertImportedDraft(draft, operName, operatorDisplayName, userId);
            });
            JSONObject result = new JSONObject();
            result.put("total", drafts.size());
            result.put("success", drafts.size());
            result.put("failedCount", 0);
            result.put("skipped", 0);
            result.put("failed", false);
            result.put("draftOnly", true);
            return result;
        }
        catch (Exception e)
        {
            try
            {
                workbookBytes = file.getBytes();
                String message = "导入 RCA 失败：" + e.getMessage();
                ImportSummary summary = new ImportSummary(0, 0, 0, 0, null,
                        message, "RCA报告导入模板", "请使用最新模板并保留标准表头");
                String errorFileName = ExcelImportErrorFileUtils.markAndSaveDetails(workbookBytes,
                        file.getOriginalFilename(), summary, List.of(new ErrorDetail(null, null, null, message)));
                return importFailureResult(file.getOriginalFilename(), 0, new JSONArray(), errorFileName, message);
            }
            catch (Exception errorFileException)
            {
                throw new ServiceException("导入 RCA 失败：" + e.getMessage());
            }
        }
    }

    @Override
    public void writeImportTemplate(HttpServletResponse response)
    {
        new ExcelUtil<>(SfRcaReportExportVo.class).importTemplateExcel(response, "RCA报告导入模板");
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public int deleteRcaReportByIds(Long[] reportIds)
    {
        if (reportIds == null || reportIds.length == 0) throw new ServiceException("请选择要删除的 RCA 报告");
        for (Long reportId : reportIds) requireDeletable(requireLockedExisting(reportId));
        return reportMapper.deleteRcaReportByIds(reportIds);
    }

    /** 发起阶段只保存问题登记字段；未来分析节点内容不得由请求提前写入。 */
    private void saveProblem(SfRcaReport current, SfRcaReport incoming, String operName)
    {
        if (incoming == null) return;
        Long previousProcessDictId = current.getProcessDictId();
        String previousProcessName = current.getProcessName();
        Long previousWitnessPointDictId = current.getWitnessPointDictId();
        String previousWitnessPointName = current.getWitnessPointName();
        copyMainFields(current, incoming);
        current.setAttachmentJson(incoming.getAttachmentJson());
        current.setRemark(incoming.getRemark());
        normalize(current);
        resolveReferenceSnapshots(current, previousProcessDictId, previousProcessName,
                previousWitnessPointDictId, previousWitnessPointName);
        resolveWorkContactSnapshot(current);
        reportMapper.updateRcaReport(stampUpdate(current, operName));
    }

    /** 分析人只允许覆盖自己稳定 rowId 的意见；填写日期由服务端回填展示字符串。 */
    private void mergeAnalysisResponse(SfRcaReport current, SfRcaReport incoming, Long userId)
    {
        if (incoming == null) throw new ServiceException("分析内容不能为空");
        JSONObject currentForm = readForm(current.getFormJson());
        JSONObject incomingForm = readForm(incoming.getFormJson());
        JSONObject currentAnalysis = currentForm.getJSONObject(SECTION_ANALYSIS);
        JSONObject incomingAnalysis = incomingForm.getJSONObject(SECTION_ANALYSIS);
        JSONArray existingRows = array(currentAnalysis, "participants");
        JSONArray incomingRows = array(incomingAnalysis, "participants");
        mergeOwnedRows(existingRows, incomingRows, "analystUserId", userId,
                List.of("professionalOpinion"));
        for (int i = 0; i < existingRows.size(); i++)
        {
            JSONObject row = existingRows.getJSONObject(i);
            if (userId.equals(row.getLong("analystUserId"))) row.put("fillDate", LocalDate.now().toString());
        }
        if (isLeadAnalyst(existingRows, userId))
        {
            currentAnalysis.put("directCause", trimToNull(incomingAnalysis.getString("directCause")));
            currentAnalysis.put("rootCause", trimToNull(incomingAnalysis.getString("rootCause")));
        }
        current.setFormJson(normalizeForm(currentForm).toJSONString());
    }

    /** 失焦自动保存只合并当前办理人的授权字段，避免后台静默覆盖他人意见或推进流程。 */
    private void mergeAnalysisAutosave(SfRcaReport current, SfRcaAnalysisAutosaveRequest request, Long userId)
    {
        requireTextareaLength(request.getProfessionalOpinion(), "专业意见");
        requireTextareaLength(request.getDirectCause(), "直接原因");
        requireTextareaLength(request.getRootCause(), "根本原因");
        JSONObject currentForm = readForm(current.getFormJson());
        JSONObject analysis = currentForm.getJSONObject(SECTION_ANALYSIS);
        if (analysis == null)
        {
            analysis = new JSONObject();
            currentForm.put(SECTION_ANALYSIS, analysis);
        }
        JSONArray rows = array(analysis, "participants");
        JSONObject participant = analysisParticipant(rows, userId);
        if (participant == null) throw new ServiceException("当前用户不是原因分析人员，不能自动保存原因分析内容");
        String opinion = trimToNull(request.getProfessionalOpinion());
        participant.put("professionalOpinion", opinion);
        participant.put("fillDate", opinion == null ? null : LocalDate.now().toString());
        if (Boolean.TRUE.equals(participant.getBoolean("lead")))
        {
            analysis.put("directCause", trimToNull(request.getDirectCause()));
            analysis.put("rootCause", trimToNull(request.getRootCause()));
        }
        current.setFormJson(normalizeForm(currentForm).toJSONString());
    }

    /** 分析名单仅能在分析节点由协调人首次邀请时写入，重复邀请保持幂等。 */
    private void saveAnalysisRosterForCoordinator(SfRcaReport current, SfRcaReport incoming, String operName)
    {
        JSONObject currentForm = readForm(current.getFormJson());
        JSONObject currentAnalysis = currentForm.getJSONObject(SECTION_ANALYSIS);
        if (Boolean.TRUE.equals(currentAnalysis.getBoolean("analysisInvited"))) return;
        if (incoming == null) throw new ServiceException("原因分析人员不能为空");
        JSONObject submitted = readForm(incoming.getFormJson()).getJSONObject(SECTION_ANALYSIS);
        if (submitted == null) throw new ServiceException("原因分析人员不能为空");
        JSONObject analysis = new JSONObject();
        JSONArray submittedRows = array(submitted, "participants");
        Map<String, JSONObject> previousRows = byRowId(array(currentAnalysis, "participants"));
        for (int i = 0; i < submittedRows.size(); i++)
        {
            JSONObject row = submittedRows.getJSONObject(i);
            JSONObject previous = previousRows.get(row.getString("rowId"));
            if (previous == null) continue;
            row.put("professionalOpinion", previous.getString("professionalOpinion"));
            row.put("fillDate", null);
        }
        analysis.put("participants", submittedRows);
        analysis.put("directCause", currentAnalysis.getString("directCause"));
        analysis.put("rootCause", currentAnalysis.getString("rootCause"));
        validateAnalysisRoster(analysis);
        hydrateUserSnapshots(array(analysis, "participants"), "analystUserId", "analystUserName");
        analysis.put("analysisInvited", true);
        currentForm.put(SECTION_ANALYSIS, analysis);
        current.setFormJson(normalizeForm(currentForm).toJSONString());
        reportMapper.updateRcaReport(stampUpdate(current, operName));
    }

    private void saveSection(SfRcaReport current, SfRcaReport incoming, String section, String operName)
    {
        if (incoming == null) return;
        JSONObject currentForm = readForm(current.getFormJson());
        JSONObject source = readForm(incoming.getFormJson()).getJSONObject(section);
        if (source != null) currentForm.put(section, source);
        current.setFormJson(normalizeForm(currentForm).toJSONString());
        reportMapper.updateRcaReport(stampUpdate(current, operName));
    }

    private void saveCauseReview(SfRcaReport current, SfRcaReport incoming, String operName,
            Long userId, String operatorDisplayName)
    {
        JSONObject currentForm = readForm(current.getFormJson());
        JSONObject incomingForm = incoming == null ? emptyForm() : readForm(incoming.getFormJson());
        JSONObject source = incomingForm.getJSONObject(FORM_CAUSE_REVIEW);
        if (source == null) source = incomingForm.getJSONObject(SECTION_CAUSE_REVIEW);
        JSONObject causeReview = source == null ? new JSONObject() : source;
        validateCauseReview(causeReview);
        causeReview.put("reviewConclusion", trimToNull(causeReview.getString("reviewConclusion")));
        causeReview.put("reviewerUserId", userId);
        causeReview.put("reviewerUserName", StringUtils.defaultIfEmpty(trim(operatorDisplayName), operName));
        causeReview.put("reviewDate", LocalDate.now().toString());
        currentForm.put(FORM_CAUSE_REVIEW, causeReview);
        current.setFormJson(normalizeForm(currentForm).toJSONString());
        reportMapper.updateRcaReport(stampUpdate(current, operName));
    }

    /** 协调人可维护两个独立表格；是否已邀请标记只能由邀请接口置为 true。 */
    private void saveCombinedForCoordinator(SfRcaReport current, SfRcaReport incoming, String operName,
            boolean markInvited, Long coordinatorUserId)
    {
        if (incoming == null) throw new ServiceException("责任判定和纠正措施不能为空");
        JSONObject currentForm = readForm(current.getFormJson());
        JSONObject oldCombined = currentForm.getJSONObject("combined");
        boolean invited = Boolean.TRUE.equals(oldCombined.getBoolean("measureInvited"));
        JSONObject submitted = readForm(incoming.getFormJson()).getJSONObject("combined");
        if (submitted == null) throw new ServiceException("责任判定和纠正措施不能为空");
        JSONObject combined = submitted;
        if (invited)
        {
            combined = new JSONObject();
            combined.put("responsibilities", array(submitted, "responsibilities"));
            JSONArray measures = array(oldCombined, "measures");
            if (hasOwnedRow(measures, "executorUserId", coordinatorUserId))
            {
                mergeOwnedRows(measures, array(submitted, "measures"), "executorUserId", coordinatorUserId,
                        List.of("content", "planCompleteDate", "status"));
            }
            combined.put("measures", measures);
        }
        validateCombinedRows(combined);
        hydrateUserSnapshots(array(combined, "responsibilities"), "ownerUserId", "ownerUserName");
        hydrateUserSnapshots(array(combined, "measures"), "executorUserId", "executorUserName");
        combined.put("measureInvited", invited || markInvited);
        currentForm.put("combined", combined);
        current.setFormJson(normalizeForm(currentForm).toJSONString());
        reportMapper.updateRcaReport(stampUpdate(current, operName));
    }

    private boolean hasOwnedRow(JSONArray rows, String ownerKey, Long ownerId)
    {
        for (int i = 0; i < rows.size(); i++)
        {
            if (ownerId != null && ownerId.equals(rows.getJSONObject(i).getLong(ownerKey))) return true;
        }
        return false;
    }

    /** 执行人只能按稳定 rowId 更新归属自己的措施执行字段，责任表和任务归属不可改写。 */
    private void mergeMeasureExecution(SfRcaReport current, SfRcaReport incoming, Long userId)
    {
        if (incoming == null) throw new ServiceException("措施执行内容不能为空");
        JSONObject currentForm = readForm(current.getFormJson());
        JSONObject incomingForm = readForm(incoming.getFormJson());
        JSONArray existing = array(currentForm.getJSONObject("combined"), "measures");
        JSONArray submitted = array(incomingForm.getJSONObject("combined"), "measures");
        mergeOwnedRows(existing, submitted, "executorUserId", userId,
                List.of("content", "planCompleteDate", "status"));
        current.setFormJson(normalizeForm(currentForm).toJSONString());
    }

    private void saveCloseVerify(SfRcaReport current, SfRcaReport incoming, String operName,
            Long userId, String operatorDisplayName)
    {
        saveSection(current, incoming, "closeVerify", operName);
        JSONObject form = readForm(current.getFormJson());
        JSONObject close = form.getJSONObject("closeVerify");
        close.put("closerUserId", userId);
        close.put("closerUserName", operatorDisplayName);
        if (close.getDate("closeDate") == null) close.put("closeDate", new Date());
        current.setFormJson(normalizeForm(form).toJSONString());
    }

    /** 关闭验证退回后旧执行待办已属于历史轮次，必须解锁分派并重新邀请当前轮执行人。 */
    private void resetMeasureInvitationForRework(SfRcaReport report)
    {
        JSONObject form = readForm(report.getFormJson());
        JSONObject combined = form.getJSONObject("combined");
        combined.put("measureInvited", false);
        JSONArray measures = array(combined, "measures");
        for (int i = 0; i < measures.size(); i++)
            measures.getJSONObject(i).put("status", SfRcaMeasureStatus.NOT_STARTED.getCode());
        report.setFormJson(normalizeForm(form).toJSONString());
    }

    private void resetAnalysisInvitationForRework(SfRcaReport report)
    {
        JSONObject form = readForm(report.getFormJson());
        JSONObject analysis = form.getJSONObject(SECTION_ANALYSIS);
        analysis.put("analysisInvited", false);
        JSONArray participants = array(analysis, "participants");
        for (int i = 0; i < participants.size(); i++) participants.getJSONObject(i).put("fillDate", null);
        report.setFormJson(normalizeForm(form).toJSONString());
    }

    static boolean requiresAnalysisReinvite(Integer targetStage)
    {
        return targetStage != null && targetStage <= SfRcaStage.ANALYSIS.getCode();
    }

    private void validateProblem(SfRcaReport report)
    {
        validateMainFields(report);
    }

    private void validateAnalysisRoster(JSONObject analysis)
    {
        JSONArray participants = array(analysis, "participants");
        if (participants.isEmpty()) throw new ServiceException("原因分析人员不能为空");
        requireUniqueRowIds(participants, "原因分析人员");
        LinkedHashSet<Long> analystUserIds = new LinkedHashSet<>();
        for (int i = 0; i < participants.size(); i++)
        {
            JSONObject row = participants.getJSONObject(i);
            Long analystUserId = row.getLong("analystUserId");
            if (analystUserId == null) throw new ServiceException("原因分析人员不能为空");
            if (row.getLong("deptId") == null) throw new ServiceException("原因分析人员部门不能为空");
            requireText(row.getString("deptName"), "原因分析人员部门不能为空");
            if (!analystUserIds.add(analystUserId)) throw new ServiceException("原因分析人员不能重复");
        }
        int leads = 0;
        for (int i = 0; i < participants.size(); i++) if (Boolean.TRUE.equals(participants.getJSONObject(i).getBoolean("lead"))) leads++;
        if (leads != 1) throw new ServiceException("原因分析人员必须且只能指定一名主分析员");
    }

    /** 无需启动流程的 NCR 直接关闭事件独立返回，不伪造 sys_workflow_log。 */
    private void appendBusinessEvent(SfRcaReport report, String code, String message, Long userId, String userName)
    {
        JSONObject form = readForm(report.getFormJson());
        JSONArray events = array(form, "businessEvents");
        JSONObject event = new JSONObject();
        event.put("code", code);
        event.put("message", message);
        event.put("operatorUserId", userId);
        event.put("operatorUserName", userName);
        event.put("operateTime", new Date());
        events.add(event);
        report.setFormJson(form.toJSONString());
    }

    private void validateAnalysisResponse(SfRcaReport report, Long userId)
    {
        JSONObject analysis = readForm(report.getFormJson()).getJSONObject(SECTION_ANALYSIS);
        JSONArray participants = array(analysis, "participants");
        boolean found = false;
        for (int i = 0; i < participants.size(); i++)
        {
            JSONObject row = participants.getJSONObject(i);
            if (!userId.equals(row.getLong("analystUserId"))) continue;
            found = true;
            requireText(row.getString("professionalOpinion"), "专业意见不能为空");
            requireTextareaLength(row.getString("professionalOpinion"), "专业意见");
            if (StringUtils.isEmpty(trim(row.getString("fillDate")))) throw new ServiceException("分析填报日期不能为空");
            if (Boolean.TRUE.equals(row.getBoolean("lead")))
            {
                requireText(analysis.getString("directCause"), "直接原因不能为空");
                requireText(analysis.getString("rootCause"), "根本原因不能为空");
                requireTextareaLength(analysis.getString("directCause"), "直接原因");
                requireTextareaLength(analysis.getString("rootCause"), "根本原因");
            }
        }
        if (!found) throw new ServiceException("当前用户不在原因分析人员名单中");
    }

    /** 配置协调人在全部动态分析任务和表单意见完成后才允许确认。 */
    private void validateAnalysisCoordinatorConfirmation(SfRcaReport report, SysWorkflowInstance instance,
            List<Long> participantIds)
    {
        JSONObject analysis = readForm(report.getFormJson()).getJSONObject(SECTION_ANALYSIS);
        if (!Boolean.TRUE.equals(analysis.getBoolean("analysisInvited")))
            throw new ServiceException("请先邀请原因分析人员");
        JSONArray participants = array(analysis, "participants");
        for (int i = 0; i < participants.size(); i++)
        {
            JSONObject row = participants.getJSONObject(i);
            requireText(row.getString("professionalOpinion"), "所有分析人员专业意见完成后才能确认");
            requireTextareaLength(row.getString("professionalOpinion"), "专业意见");
            if (StringUtils.isEmpty(trim(row.getString("fillDate")))) throw new ServiceException("所有分析人员填报日期完成后才能确认");
        }
        requireText(analysis.getString("directCause"), "直接原因不能为空");
        requireText(analysis.getString("rootCause"), "根本原因不能为空");
        requireTextareaLength(analysis.getString("directCause"), "直接原因");
        requireTextareaLength(analysis.getString("rootCause"), "根本原因");
    }

    /** 原因审核正文结论在正式提交流转时必填；草稿保存只复用长度校验。 */
    private void validateCauseReview(JSONObject causeReview)
    {
        if (causeReview == null) return;
        requireText(causeReview.getString("reviewConclusion"), "审核结论不能为空");
        validateCauseReviewLength(causeReview);
    }

    private void validateCauseReviewLength(JSONObject causeReview)
    {
        if (causeReview == null) return;
        requireTextareaLength(causeReview.getString("reviewConclusion"), "审核结论");
    }

    private void validateCombinedRows(JSONObject combined)
    {
        JSONArray responsibilities = array(combined, "responsibilities");
        JSONArray measures = array(combined, "measures");
        if (responsibilities.isEmpty()) throw new ServiceException("责任判定表不能为空");
        if (measures.isEmpty()) throw new ServiceException("纠正措施表不能为空");
        requireUniqueRowIds(responsibilities, "责任判定表");
        requireUniqueRowIds(measures, "纠正措施表");
        for (int i = 0; i < responsibilities.size(); i++)
        {
            JSONObject row = responsibilities.getJSONObject(i);
            if (row.getLong("subjectDeptId") == null) throw new ServiceException("责任部门不能为空");
            SfRcaResponsibilityWeight.fromCode(requiredInt(row, "weight", "责任权重不能为空"));
            requireText(row.getString("content"), "责任内容不能为空");
            requireTextareaLength(row.getString("content"), "责任内容");
        }
        for (int i = 0; i < measures.size(); i++)
        {
            JSONObject row = measures.getJSONObject(i);
            if (row.getLong("responsibleDeptId") == null) throw new ServiceException("措施责任部门不能为空");
            if (row.getLong("executorUserId") == null) throw new ServiceException("措施执行人不能为空");
            SfRcaMeasureStatus.fromCode(requiredInt(row, "status", "措施状态不能为空"));
            requireTextareaLength(row.getString("content"), "纠正措施内容");
        }
    }

    private void validateExecutorMeasures(SfRcaReport report, Long userId)
    {
        JSONArray measures = array(readForm(report.getFormJson()).getJSONObject("combined"), "measures");
        boolean found = false;
        for (int i = 0; i < measures.size(); i++)
        {
            JSONObject row = measures.getJSONObject(i);
            if (!userId.equals(row.getLong("executorUserId"))) continue;
            found = true;
            requireText(row.getString("content"), "纠正措施内容不能为空");
            requireTextareaLength(row.getString("content"), "纠正措施内容");
            if (row.getDate("planCompleteDate") == null) throw new ServiceException("计划完成日期不能为空");
            if (!Integer.valueOf(SfRcaMeasureStatus.COMPLETED.getCode()).equals(row.getInteger("status")))
                throw new ServiceException("提交前请将本人纠正措施更新为已完成");
        }
        if (!found) throw new ServiceException("当前用户没有可执行的纠正措施行");
    }

    /** 协调人最终确认前，服务端同时核验邀请事实、执行人待办和所有措施状态。 */
    private void validateCoordinatorCompletion(SfRcaReport report, SysWorkflowInstance instance)
    {
        JSONObject combined = readForm(report.getFormJson()).getJSONObject("combined");
        if (!Boolean.TRUE.equals(combined.getBoolean("measureInvited"))) throw new ServiceException("请先邀请纠正措施执行人");
        for (SysWorkflowTask task : currentRoundTasks(instance))
        {
            if (isAddedExecutorTask(task) && Integer.valueOf(WorkflowTaskStatus.PENDING.getCode()).equals(task.getTaskStatus()))
                throw new ServiceException("仍有措施执行人未提交，不能进入关闭验证");
        }
        JSONArray measures = array(combined, "measures");
        for (int i = 0; i < measures.size(); i++)
        {
            if (!Integer.valueOf(SfRcaMeasureStatus.COMPLETED.getCode()).equals(measures.getJSONObject(i).getInteger("status")))
                throw new ServiceException("所有纠正措施完成后才能进入关闭验证");
        }
    }

    private void validateCloseVerify(SfRcaReport report)
    {
        JSONObject close = readForm(report.getFormJson()).getJSONObject("closeVerify");
        JSONArray items = array(close, "items");
        if (items.isEmpty()) throw new ServiceException("关闭验证项目不能为空");
        requireUniqueRowIds(items, "关闭验证表");
        for (int i = 0; i < items.size(); i++)
        {
            JSONObject row = items.getJSONObject(i);
            requireText(row.getString("item"), "验证项目不能为空");
            requireAcceptableCloseResult(requiredInt(row, "result", "验证结果不能为空"));
        }
        requireText(close.getString("opinion"), "关闭验证意见不能为空");
        requireTextareaLength(close.getString("opinion"), "关闭验证意见");
    }

    private void enrichWorkflowSummary(SfRcaReport report, Long userId, boolean hasDraftSubmitPermission)
    {
        enrichProgress(report);
        report.setCanOperate(false);
        report.setCanTerminate(false);
        report.setCanReject(false);
        report.setCanWithdraw(false);
        report.setCanInviteAnalysis(false);
        report.setCanInviteExecutors(false);
        report.setMeasureExecutor(false);
        report.setPendingExecutorCount(0);
        if (report.getWorkflowInstanceId() == null)
        {
            JSONArray nodes = readEnabledNodesOrTemplate();
            report.setWorkflowNodes(workflowNodes(nodes));
            report.setCanOperate(!isFinished(report) && canStartWorkflow(userId, hasDraftSubmitPermission));
            report.setSubmitButtonText(submitButtonText(nodes, 0));
            return;
        }
        SysWorkflowInstance instance = requireWorkflowInstance(report);
        JSONArray nodes = readNodes(instance.getConfigSnapshot());
        report.setCurrentNodeCode(instance.getCurrentNodeCode());
        report.setCurrentNodeName(instance.getCurrentNodeName());
        report.setCurrentNodeType(instance.getCurrentNodeType());
        report.setCurrentAssigneeName(instance.getCurrentAssigneeName());
        report.setWorkflowNodes(workflowNodes(nodes));
        report.setStage(stageForInstance(instance, nodes));
        enrichProgress(report);
        boolean canOperate = workflowInstanceService.isCurrentAssignee(FORM_KEY, instance.getInstanceId(), userId);
        boolean executor = isAddedExecutor(instance, userId);
        report.setCanOperate(canOperate);
        report.setCanTerminate(isMiddleNode(instance, nodes) && workflowInstanceService.isWorkflowManager(FORM_KEY, userId));
        report.setCanWithdraw(workflowInstanceService.canWithdrawWorkflowInstance(instance.getInstanceId(), userId));
        int index = instance.getCurrentNodeIndex() == null ? 0 : instance.getCurrentNodeIndex();
        JSONObject node = index >= 0 && index < nodes.size() ? nodes.getJSONObject(index) : new JSONObject();
        report.setCanReject(Boolean.TRUE.equals(node.getBoolean("allowReject")));
        report.setSubmitButtonText(submitButtonText(nodes, index));
        report.setSignMode(node.getInteger("signMode"));
        report.setMeasureExecutor(executor);
        boolean analysisInvited = Boolean.TRUE.equals(readForm(report.getFormJson())
                .getJSONObject(SECTION_ANALYSIS).getBoolean("analysisInvited"));
        report.setAnalysisInvited(analysisInvited);
        report.setCanInviteAnalysis(canOperate && report.getStage() == SfRcaStage.ANALYSIS.getCode()
                && !executor && !analysisInvited);
        report.setCanInviteExecutors(canOperate && report.getStage() == SfRcaStage.DUTY_MEASURE.getCode() && !executor);
        int pendingExecutors = 0;
        int total = 0;
        int completed = 0;
        boolean invited = false;
        for (SysWorkflowTask task : currentRoundTasks(instance))
        {
            total++;
            if (!Integer.valueOf(WorkflowTaskStatus.PENDING.getCode()).equals(task.getTaskStatus())) completed++;
            if (isAddedExecutorTask(task))
            {
                invited = true;
                if (Integer.valueOf(WorkflowTaskStatus.PENDING.getCode()).equals(task.getTaskStatus())) pendingExecutors++;
            }
        }
        report.setCompletedAssigneeCount(completed);
        report.setTotalAssigneeCount(total);
        report.setPendingExecutorCount(pendingExecutors);
        report.setMeasureInvited(invited || Boolean.TRUE.equals(readForm(report.getFormJson()).getJSONObject("combined").getBoolean("measureInvited")));
    }

    /** 详情只在响应副本增加 canEdit，不把技术权限字段保存回业务 form_json。 */
    private void enrichRowPermissions(SfRcaReport report, Long userId, boolean hasDraftEditPermission)
    {
        boolean operate = Boolean.TRUE.equals(report.getCanOperate());
        boolean draftEditable = report.getWorkflowInstanceId() == null && hasDraftEditPermission;
        boolean coordinator = operate && report.getStage() == SfRcaStage.DUTY_MEASURE.getCode()
                && !Boolean.TRUE.equals(report.getMeasureExecutor());
        JSONObject response = readForm(report.getFormJson());
        boolean analysisInvited = Boolean.TRUE.equals(response.getJSONObject(SECTION_ANALYSIS)
                .getBoolean("analysisInvited"));
        JSONArray participants = array(response.getJSONObject("analysis"), "participants");
        boolean analysisRow = false;
        boolean lead = false;
        for (int i = 0; i < participants.size(); i++)
        {
            JSONObject row = participants.getJSONObject(i);
            boolean editable = analysisInvited && report.getStage() == SfRcaStage.ANALYSIS.getCode()
                    && userId != null && userId.equals(row.getLong("analystUserId"));
            row.put("canEdit", editable);
            analysisRow |= editable;
            lead |= editable && Boolean.TRUE.equals(row.getBoolean("lead"));
        }
        JSONArray measures = array(response.getJSONObject("combined"), "measures");
        boolean executionRow = false;
        for (int i = 0; i < measures.size(); i++)
        {
            JSONObject row = measures.getJSONObject(i);
            boolean editable = operate && report.getStage() == SfRcaStage.DUTY_MEASURE.getCode()
                    && userId != null && userId.equals(row.getLong("executorUserId"));
            row.put("canEdit", editable);
            executionRow |= editable;
        }
        report.setCanEditBasic((operate || draftEditable)
                && report.getStage() == SfRcaStage.PROBLEM.getCode());
        report.setCanEditAnalysisRoster(operate && report.getStage() == SfRcaStage.ANALYSIS.getCode()
                && !analysisRow && !analysisInvited);
        report.setCanEditAnalysisResponse(analysisRow);
        report.setCanEditAnalysisCause(lead);
        report.setCanEditResponsibilities(coordinator);
        report.setCanEditMeasureAssignments(coordinator && !Boolean.TRUE.equals(report.getMeasureInvited()));
        report.setCanEditMeasureExecution(executionRow);
        report.setCanInviteMeasures(coordinator && !Boolean.TRUE.equals(report.getMeasureInvited()));
        report.setCanInviteAnalysis(operate && report.getStage() == SfRcaStage.ANALYSIS.getCode()
                && !analysisRow && !analysisInvited);
        report.setAnalysisInvited(analysisInvited);
        report.setCanEditCloseVerify(operate && report.getStage() == SfRcaStage.CLOSE_VERIFY.getCode());
        report.setFormJson(response.toJSONString());
    }

    private void applyWorkflow(SfRcaReport report, SysWorkflowInstance instance)
    {
        report.setWorkflowInstanceId(instance.getInstanceId());
        JSONArray nodes = readNodes(instance.getConfigSnapshot());
        int stage = stageForInstance(instance, nodes);
        report.setStage(stage);
        if (Integer.valueOf(WorkflowInstanceStatus.COMPLETED.getCode()).equals(instance.getInstanceStatus())
                || stage == SfRcaStage.COMPLETED.getCode())
        {
            report.setStage(SfRcaStage.COMPLETED.getCode());
            report.setStatus(SfRcaStatus.CLOSED.getCode());
        }
        else report.setStatus(stage <= 0 ? SfRcaStatus.DRAFT.getCode() : SfRcaStatus.PROCESSING.getCode());
    }

    /** 新五节点和旧六节点快照都按 nodeCode/name 映射到当前 0..5 业务阶段。 */
    private int stageForInstance(SysWorkflowInstance instance, JSONArray nodes)
    {
        if (Integer.valueOf(WorkflowInstanceStatus.COMPLETED.getCode()).equals(instance.getInstanceStatus()))
            return SfRcaStage.COMPLETED.getCode();
        int index = instance.getCurrentNodeIndex() == null ? 0 : instance.getCurrentNodeIndex();
        if (index < 0 || index >= nodes.size()) return SfRcaStage.PROBLEM.getCode();
        JSONObject node = nodes.getJSONObject(index);
        if (WorkflowNodeType.END == WorkflowNodeType.fromValue(node.get("type"))) return SfRcaStage.COMPLETED.getCode();
        String code = StringUtils.defaultString(node.getString("nodeCode")).toUpperCase();
        String name = StringUtils.defaultString(node.getString("name"));
        if (code.contains("CLOSE") || name.contains("关闭验证")) return SfRcaStage.CLOSE_VERIFY.getCode();
        if (code.contains("DUTY") || code.contains("MEASURE") || name.contains("责任判定") || name.contains("纠正措施")) return SfRcaStage.DUTY_MEASURE.getCode();
        if (code.contains("CAUSE_REVIEW") || name.contains("原因审核")) return SfRcaStage.CAUSE_REVIEW.getCode();
        if (code.contains("ANALYSIS") || name.contains("组织原因分析")) return SfRcaStage.ANALYSIS.getCode();
        return SfRcaStage.PROBLEM.getCode();
    }

    private void normalize(SfRcaReport report)
    {
        report.setReportNo(trimToNull(report.getReportNo()));
        report.setProjectName(trimToNull(report.getProjectName()));
        report.setJobNo(trimToNull(report.getJobNo()));
        report.setComponentName(trimToNull(report.getComponentName()));
        report.setProductType(trimToNull(report.getProductType()));
        report.setNcrNo(trimToNull(report.getNcrNo()));
        report.setWorkContactNo(trimToNull(report.getWorkContactNo()));
        report.setCompilerUserName(trimToNull(report.getCompilerUserName()));
        report.setProblemDescription(trimToNull(report.getProblemDescription()));
        report.setProcessName(trimToNull(report.getProcessName()));
        report.setWitnessPointName(trimToNull(report.getWitnessPointName()));
        report.setHasNcr(report.getHasNcr() == null ? 0 : report.getHasNcr());
        JSONObject form = normalizeForm(readForm(report.getFormJson()));
        validateCauseReviewLength(form.getJSONObject(FORM_CAUSE_REVIEW));
        report.setFormJson(form.toJSONString());
        report.setAttachmentJson(StringUtils.isEmpty(trim(report.getAttachmentJson())) ? "[]" : report.getAttachmentJson());
        if (report.getRemark() != null && report.getRemark().length() > 500)
            throw new ServiceException("备注长度不能超过500个字符");
    }

    private JSONObject normalizeForm(JSONObject form)
    {
        JSONObject result = form == null ? new JSONObject() : form;
        if (result.getJSONObject("analysis") == null) result.put("analysis", new JSONObject().fluentPut("participants", new JSONArray()));
        if (result.getJSONObject("combined") == null) result.put("combined", new JSONObject().fluentPut("responsibilities", new JSONArray()).fluentPut("measures", new JSONArray()));
        if (result.getJSONObject(FORM_CAUSE_REVIEW) == null)
        {
            JSONObject legacyCauseReview = result.getJSONObject(SECTION_CAUSE_REVIEW);
            result.put(FORM_CAUSE_REVIEW, legacyCauseReview == null ? new JSONObject() : legacyCauseReview);
        }
        if (result.getJSONObject("closeVerify") == null) result.put("closeVerify", new JSONObject().fluentPut("items", new JSONArray()));
        return result;
    }

    private JSONObject emptyForm() { return normalizeForm(new JSONObject()); }

    private JSONObject readForm(String formJson)
    {
        if (StringUtils.isEmpty(trim(formJson))) return emptyForm();
        try
        {
            JSONObject parsed = JSON.parseObject(formJson);
            JSONObject wrapped = parsed == null ? null : parsed.getJSONObject("data");
            return normalizeForm(wrapped == null ? parsed : wrapped);
        }
        catch (Exception e) { throw new ServiceException("RCA 表单 JSON 格式不正确"); }
    }

    private void validateMainFields(SfRcaReport report)
    {
        requireText(report.getProjectName(), "项目名称不能为空");
        if (report.getProjectName().length() > 200) throw new ServiceException("项目名称长度不能超过200个字符");
        if (report.getIssueCategory() == null) throw new ServiceException("问题归类不能为空");
        if (report.getIssueLevel() == null) throw new ServiceException("问题等级不能为空");
        SfRcaIssueCategory.fromCode(report.getIssueCategory());
        SfRcaIssueLevel.fromCode(report.getIssueLevel());
        if (!Integer.valueOf(0).equals(report.getHasNcr()) && !Integer.valueOf(1).equals(report.getHasNcr()))
            throw new ServiceException("是否有 NCR 的值不正确");
        if (Integer.valueOf(1).equals(report.getHasNcr())) requireText(report.getNcrNo(), "NCR 编号不能为空");
        requireText(report.getProblemDescription(), "问题描述不能为空");
        requireTextareaLength(report.getProblemDescription(), "问题描述");
    }

    private void resolveWorkContactSnapshot(SfRcaReport report)
    {
        if (report.getWorkContactId() == null)
        {
            report.setWorkContactNo(trimToNull(report.getWorkContactNo()));
            if (report.getWorkContactNo() != null && report.getWorkContactNo().length() > 64)
                throw new ServiceException("关联工作联系单长度不能超过64个字符");
            return;
        }
        SfWorkContact contact = workContactMapper.selectWorkContactById(report.getWorkContactId());
        if (contact == null) throw new ServiceException("关联工作联系单不存在或已删除");
        report.setWorkContactNo(contact.getContactNo());
    }

    /** 所有关联 ID 由服务端反查并覆盖快照，客户端名称字段不作为业务事实。 */
    private void resolveReferenceSnapshots(SfRcaReport report)
    {
        resolveReferenceSnapshots(report, null, null, null, null);
    }

    /** 未变更的历史字典 ID 保留数据库快照；只有新选或变更 ID 才要求当前启用和菜单授权。 */
    private void resolveReferenceSnapshots(SfRcaReport report,
            Long previousProcessDictId, String previousProcessName,
            Long previousWitnessPointDictId, String previousWitnessPointName)
    {
        if (report.getSourcePlanId() != null)
        {
            SfInternalWitnessPlan plan = internalWitnessPlanMapper.selectInternalWitnessPlanById(report.getSourcePlanId());
            if (plan == null) throw new ServiceException("来源厂内见证计划不存在或已删除");
            report.setProjectName(plan.getProjectName());
            report.setJobNo(plan.getJobNo());
        }
        if (report.getProcessDictId() == null) report.setProcessName(null);
        else if (report.getProcessDictId().equals(previousProcessDictId))
            report.setProcessName(previousProcessName);
        else
        {
            SfDictData process = reportMapper.selectEnabledRcaDictData(report.getProcessDictId(), "plan_process");
            if (process == null) throw new ServiceException("工序字典项不存在、未启用或未授权给 RCA");
            report.setProcessName(process.getDictLabel());
        }
        if (report.getWitnessPointDictId() == null) report.setWitnessPointName(null);
        else if (report.getWitnessPointDictId().equals(previousWitnessPointDictId))
            report.setWitnessPointName(previousWitnessPointName);
        else
        {
            SfDictData witness = reportMapper.selectEnabledRcaDictData(report.getWitnessPointDictId(), "witness_point");
            if (witness == null) throw new ServiceException("见证点字典项不存在、未启用或未授权给 RCA");
            report.setWitnessPointName(witness.getDictLabel());
        }
    }

    private void hydrateUserSnapshots(JSONArray rows, String idKey, String nameKey)
    {
        List<Long> ids = userIds(rows, idKey);
        if (ids.isEmpty()) return;
        List<SysUser> users = userMapper.selectWorkflowAssignees(ids);
        Map<Long, SysUser> byId = new LinkedHashMap<>();
        if (users != null) for (SysUser user : users) byId.put(user.getUserId(), user);
        if (byId.size() != ids.size()) throw new ServiceException("人员包含不存在、停用或已删除的用户");
        for (int i = 0; i < rows.size(); i++)
        {
            JSONObject row = rows.getJSONObject(i);
            Long id = row.getLong(idKey);
            if (id == null) continue;
            SysUser user = byId.get(id);
            row.put(nameKey, StringUtils.isEmpty(user.getNickName()) ? user.getUserName() : user.getNickName());
        }
    }

    private void mergeOwnedRows(JSONArray existingRows, JSONArray submittedRows, String ownerKey,
            Long ownerId, List<String> editableKeys)
    {
        Map<String, JSONObject> submitted = byRowId(submittedRows);
        boolean found = false;
        for (int i = 0; i < existingRows.size(); i++)
        {
            JSONObject row = existingRows.getJSONObject(i);
            if (!ownerId.equals(row.getLong(ownerKey))) continue;
            found = true;
            JSONObject source = submitted.get(row.getString("rowId"));
            if (source == null) throw new ServiceException("提交内容缺少本人可编辑行");
            for (String key : editableKeys) row.put(key, source.get(key));
        }
        if (!found) throw new ServiceException("当前用户没有可编辑的表格行");
    }

    private Map<String, JSONObject> byRowId(JSONArray rows)
    {
        Map<String, JSONObject> result = new LinkedHashMap<>();
        for (int i = 0; i < rows.size(); i++)
        {
            JSONObject row = rows.getJSONObject(i);
            String rowId = trimToNull(row.getString("rowId"));
            if (rowId != null) result.put(rowId, row);
        }
        return result;
    }

    private void requireUniqueRowIds(JSONArray rows, String tableName)
    {
        Set<String> ids = new LinkedHashSet<>();
        for (int i = 0; i < rows.size(); i++)
        {
            String rowId = trimToNull(rows.getJSONObject(i).getString("rowId"));
            if (rowId == null) throw new ServiceException(tableName + "行标识不能为空");
            if (!ids.add(rowId)) throw new ServiceException(tableName + "存在重复行标识");
        }
    }

    private List<Long> analysisParticipantIds(JSONObject form)
    {
        List<Long> ids = userIds(array(form.getJSONObject("analysis"), "participants"), "analystUserId");
        if (ids.isEmpty()) throw new ServiceException("原因分析人员不能为空");
        return ids;
    }

    /** 协调人与动态分析人不能复用同一个会签任务，否则双重职责会被用户 ID 去重吞掉。 */
    static void requireNoAnalysisCoordinatorOverlap(JSONObject preview, List<Long> participantIds)
    {
        Set<Long> participants = participantIds == null ? Set.of() : new LinkedHashSet<>(participantIds);
        JSONArray assignees = preview == null ? null : preview.getJSONArray("assignees");
        if (assignees == null || assignees.isEmpty())
            throw new ServiceException("组织原因分析节点未配置可用的监造协调人");
        for (int i = 0; i < assignees.size(); i++)
        {
            Long coordinatorUserId = assignees.getJSONObject(i).getLong("userId");
            if (coordinatorUserId != null && participants.contains(coordinatorUserId))
                throw new ServiceException("原因分析人员不能同时作为组织原因分析节点的监造协调人，请调整人员后提交");
        }
    }

    static void requireNoMeasureCoordinatorOverlap(Long coordinatorUserId, List<Long> executorIds)
    {
        if (coordinatorUserId != null && executorIds != null && executorIds.contains(coordinatorUserId))
        {
            throw new ServiceException("措施协调人不能同时作为措施执行人，请重新选择执行人");
        }
    }

    /** 分析目标只允许配置协调人和表单分析人，拒绝产生无法识别职责的额外待办。 */
    static List<Long> mergeAnalysisTargetAssigneeIds(JSONObject preview, List<Long> participantIds,
            List<Long> requestedAdditionalIds)
    {
        LinkedHashSet<Long> coordinators = new LinkedHashSet<>();
        JSONArray assignees = preview == null ? null : preview.getJSONArray("assignees");
        if (assignees != null) for (int i = 0; i < assignees.size(); i++)
        {
            Long value = assignees.getJSONObject(i).getLong("userId");
            if (value != null) coordinators.add(value);
        }
        LinkedHashSet<Long> targets = new LinkedHashSet<>(participantIds == null ? List.of() : participantIds);
        if (requestedAdditionalIds != null) for (Long value : requestedAdditionalIds)
        {
            if (value == null) continue;
            if (!targets.contains(value) && !coordinators.contains(value))
                throw new ServiceException("组织原因分析的附加办理人必须来自监造协调人或分析人员名单");
            targets.add(value);
        }
        return new ArrayList<>(targets);
    }

    private void rejectAdditionalTargetsForPersonalTask(List<Long> additionalTargetAssigneeIds, String operation)
    {
        if (additionalTargetAssigneeIds != null && !additionalTargetAssigneeIds.isEmpty())
            throw new ServiceException(operation + "不能指定下一节点办理人，请由节点协调人最终确认时选择");
    }

    /** 只检查动态分析人员的未办任务，配置协调人的 hold 任务不计入阻断来源。 */
    static boolean hasPendingAnalysisParticipantTask(List<SysWorkflowTask> tasks, List<Long> participantIds)
    {
        Set<Long> participants = participantIds == null ? Set.of() : new LinkedHashSet<>(participantIds);
        if (tasks == null) return false;
        for (SysWorkflowTask task : tasks)
        {
            if (participants.contains(task.getAssigneeUserId())
                    && Integer.valueOf(WorkflowTaskStatus.PENDING.getCode()).equals(task.getTaskStatus())) return true;
        }
        return false;
    }

    /** 不合格项必须留在关闭验证节点修正，合格和不适用才允许关闭。 */
    static void requireAcceptableCloseResult(int resultCode)
    {
        SfRcaCloseResult result = SfRcaCloseResult.fromCode(resultCode);
        if (result == SfRcaCloseResult.UNQUALIFIED) throw new ServiceException("存在不合格验证项，不能关闭 RCA");
    }

    /** 无流程的 NCR 直接关闭和流程正常办结都属于可删除的正常关闭记录。 */
    static boolean isClosedReportDeletable(Integer status, Long workflowInstanceId, Integer instanceStatus)
    {
        if (!Integer.valueOf(SfRcaStatus.CLOSED.getCode()).equals(status)) return false;
        return workflowInstanceId == null
                || Integer.valueOf(WorkflowInstanceStatus.COMPLETED.getCode()).equals(instanceStatus);
    }

    private List<Long> userIds(JSONArray rows, String key)
    {
        LinkedHashSet<Long> values = new LinkedHashSet<>();
        if (rows != null) for (int i = 0; i < rows.size(); i++) { Long value = rows.getJSONObject(i).getLong(key); if (value != null) values.add(value); }
        return new ArrayList<>(values);
    }

    private boolean isLeadAnalyst(JSONArray rows, Long userId)
    {
        for (int i = 0; i < rows.size(); i++)
        {
            JSONObject row = rows.getJSONObject(i);
            if (userId.equals(row.getLong("analystUserId")) && Boolean.TRUE.equals(row.getBoolean("lead"))) return true;
        }
        return false;
    }

    private boolean isAddedExecutor(SysWorkflowInstance instance, Long userId)
    {
        for (SysWorkflowTask task : currentRoundTasks(instance))
            if (userId != null && userId.equals(task.getAssigneeUserId()) && isAddedExecutorTask(task)) return true;
        return false;
    }

    private boolean isAddedExecutorTask(SysWorkflowTask task)
    {
        return task != null && ADDED_ASSIGNEE_REMARK.equals(task.getRemark());
    }

    private void requireNoCurrentAnalysisCoordinatorOverlap(SysWorkflowInstance instance, List<Long> participantIds)
    {
        Set<Long> participants = new LinkedHashSet<>(participantIds == null ? List.of() : participantIds);
        for (SysWorkflowTask task : currentRoundTasks(instance))
        {
            if (!isAddedExecutorTask(task) && participants.contains(task.getAssigneeUserId()))
                throw new ServiceException("原因分析人员不能同时作为组织原因分析节点的监造协调人，请调整人员后邀请");
        }
    }

    private List<SysWorkflowTask> currentRoundTasks(SysWorkflowInstance instance)
    {
        List<SysWorkflowTask> result = new ArrayList<>();
        for (SysWorkflowTask task : safeTasks(workflowInstanceService.selectWorkflowTaskHistory(instance.getInstanceId())))
            if (Integer.valueOf(RECORD_TYPE_TASK).equals(task.getRecordType())
                    && instance.getCurrentNodeRound().equals(task.getNodeRound())) result.add(task);
        return result;
    }

    private List<SysWorkflowTask> safeTasks(List<SysWorkflowTask> tasks) { return tasks == null ? List.of() : tasks; }

    private void copyMainFields(SfRcaReport target, SfRcaReport source)
    {
        target.setSourcePlanId(source.getSourcePlanId()); target.setProjectName(source.getProjectName());
        target.setJobNo(source.getJobNo()); target.setComponentName(source.getComponentName()); target.setProductType(source.getProductType());
        target.setIssueCategory(source.getIssueCategory()); target.setIssueLevel(source.getIssueLevel()); target.setHasNcr(source.getHasNcr());
        target.setNcrNo(source.getNcrNo()); target.setWorkContactId(source.getWorkContactId()); target.setWorkContactNo(source.getWorkContactNo()); target.setProblemDescription(source.getProblemDescription());
        target.setProcessDictId(source.getProcessDictId()); target.setProcessName(source.getProcessName());
        target.setWitnessPointDictId(source.getWitnessPointDictId()); target.setWitnessPointName(source.getWitnessPointName());
    }

    private SfRcaReport stampUpdate(SfRcaReport report, String operName) { report.setUpdateBy(operName); return report; }

    private SfRcaReport fromImportRow(SfRcaReportExportVo row)
    {
        SfRcaReport report = new SfRcaReport();
        report.setReportNo(trimToNull(row.getReportNo())); report.setProjectName(row.getProjectName());
        report.setJobNo(row.getJobNo()); report.setComponentName(row.getComponentName()); report.setProductType(row.getProductType());
        report.setIssueCategory(parseCategory(row.getIssueCategory())); report.setIssueLevel(parseLevel(row.getIssueLevel()));
        report.setHasNcr(parseYesNo(row.getHasNcr())); report.setNcrNo(row.getNcrNo()); report.setCompileDate(row.getCompileDate());
        report.setProblemDescription(row.getProblemDescription()); return report;
    }

    /** 导入已完成全批预校验，写入时只建草稿且不读取/启动流程。 */
    private void insertImportedDraft(SfRcaReport report, String operName, String operatorDisplayName, Long userId)
    {
        report.setCompilerUserId(userId);
        report.setCompilerUserName(first(operatorDisplayName, operName));
        if (report.getCompileDate() == null) report.setCompileDate(new Date());
        if (StringUtils.isEmpty(report.getReportNo())) report.setReportNo(formCodeService.nextCode(FORM_KEY, operName));
        report.setStatus(SfRcaStatus.DRAFT.getCode());
        report.setStage(SfRcaStage.PROBLEM.getCode());
        report.setWorkflowInstanceId(null);
        report.setDelFlag("0");
        report.setCreateBy(operName);
        reportMapper.insertRcaReport(report);
    }

    private int parseCategory(String label) { for (SfRcaIssueCategory value : SfRcaIssueCategory.values()) if (value.getLabel().equals(trim(label))) return value.getCode(); throw new ServiceException("问题归类只能填写：质量、技术、管理、其他"); }
    private int parseLevel(String label) { for (SfRcaIssueLevel value : SfRcaIssueLevel.values()) if (value.getLabel().equals(trim(label))) return value.getCode(); throw new ServiceException("问题等级只能填写：一般、重要"); }
    private int parseYesNo(String label) { if ("是".equals(trim(label)) || "1".equals(trim(label))) return 1; if ("否".equals(trim(label)) || "0".equals(trim(label))) return 0; throw new ServiceException("是否有NCR只能填写：是、否"); }
    private String enumLabel(Integer code, boolean category) { if (code == null) return ""; return category ? SfRcaIssueCategory.fromCode(code).getLabel() : SfRcaIssueLevel.fromCode(code).getLabel(); }

    private void normalizeQuery(SfRcaReport report)
    {
        if (report == null) return;
        if (report.getStatus() != null) SfRcaStatus.fromCode(report.getStatus());
        if (report.getStage() != null) SfRcaStage.fromCode(report.getStage());
        if (report.getIssueCategory() != null) SfRcaIssueCategory.fromCode(report.getIssueCategory());
        if (report.getIssueLevel() != null) SfRcaIssueLevel.fromCode(report.getIssueLevel());
        report.setReportNo(trimToNull(report.getReportNo())); report.setProjectName(trimToNull(report.getProjectName()));
        report.setEquipmentKeyword(trimToNull(report.getEquipmentKeyword())); report.setCompilerKeyword(trimToNull(report.getCompilerKeyword()));
        report.setFilter(trimToNull(report.getFilter())); report.getParams().put("filterStatusCodes", SfRcaStatus.matchingCodes(report.getFilter()));
    }

    private void ensureReportNoUnique(SfRcaReport report)
    {
        SfRcaReport existed = reportMapper.selectRcaReportByNo(report.getReportNo());
        if (existed != null && !existed.getReportId().equals(report.getReportId())) throw new ServiceException("RCA 报告编号已存在");
    }

    private void requireDeletable(SfRcaReport report)
    {
        if (Integer.valueOf(SfRcaStatus.DRAFT.getCode()).equals(report.getStatus()) && report.getWorkflowInstanceId() == null) return;
        Integer instanceStatus = null;
        if (report.getWorkflowInstanceId() != null)
        {
            SysWorkflowInstance instance = workflowInstanceService.selectWorkflowInstanceById(report.getWorkflowInstanceId());
            instanceStatus = instance == null ? null : instance.getInstanceStatus();
        }
        if (isClosedReportDeletable(report.getStatus(), report.getWorkflowInstanceId(), instanceStatus)) return;
        throw new ServiceException("只能删除未发起草稿或已正常关闭的 RCA 报告");
    }

    private void requireCanOperate(SfRcaReport report, Long userId, String operation, boolean draftPermission)
    {
        if (isFinished(report)) throw new ServiceException("RCA 已结束，不能" + operation);
        if (report.getWorkflowInstanceId() == null)
        {
            // 直接调用流程动作时仍需透传缺失/停用配置的真实原因，不能降级成办理人权限错误。
            workflowInstanceService.ensureEnabledWorkflowSnapshot(FORM_KEY, null);
            if (!canStartWorkflow(userId, draftPermission)) throw new ServiceException("当前用户没有办理人权限，不能" + operation);
            return;
        }
        if (!workflowInstanceService.isCurrentAssignee(FORM_KEY, report.getWorkflowInstanceId(), userId))
            throw new ServiceException("当前用户没有办理人权限，不能" + operation);
    }

    private boolean canStartWorkflow(Long userId, boolean draftPermission)
    {
        if (userId == null) return false;
        try
        {
            return workflowInstanceService.hasFirstNodeAssignees(FORM_KEY)
                    ? workflowInstanceService.isFirstNodeAssignee(FORM_KEY, userId) : draftPermission;
        }
        catch (ServiceException ignored)
        {
            return false;
        }
    }

    private boolean isFinished(SfRcaReport report) { return report != null && (Integer.valueOf(SfRcaStatus.CLOSED.getCode()).equals(report.getStatus()) || Integer.valueOf(SfRcaStatus.TERMINATED.getCode()).equals(report.getStatus())); }
    private boolean isTerminalInstance(SysWorkflowInstance instance) { return instance != null && !Integer.valueOf(WorkflowInstanceStatus.RUNNING.getCode()).equals(instance.getInstanceStatus()); }
    private boolean isMiddleNode(SysWorkflowInstance instance, JSONArray nodes) { int index = instance.getCurrentNodeIndex() == null ? 0 : instance.getCurrentNodeIndex(); return index > 0 && index < nodes.size() - 1; }

    private void requireExpectedStage(SfRcaReport current, SfRcaReport incoming)
    { if (incoming != null && incoming.getStage() != null && !incoming.getStage().equals(current.getStage())) throw new ServiceException("当前任务已办理或节点已流转，请刷新后重试"); }

    private void requireExpectedAnalysisAutosaveStage(SfRcaReport current, SfRcaAnalysisAutosaveRequest request)
    {
        if (request.getStage() != null && !request.getStage().equals(current.getStage()))
            throw new ServiceException("当前任务已办理或节点已流转，请刷新后重试");
        if (!Integer.valueOf(SfRcaStage.ANALYSIS.getCode()).equals(current.getStage()))
            throw new ServiceException("仅组织原因分析节点允许自动保存");
    }

    private SfRcaReport requireExisting(Long reportId)
    {
        if (reportId == null) throw new ServiceException("RCA 报告ID不能为空");
        SfRcaReport report = reportMapper.selectRcaReportById(reportId);
        if (report == null) throw new ServiceException("RCA 报告不存在");
        return report;
    }

    private SfRcaReport requireLockedExisting(Long reportId)
    {
        if (reportId == null) throw new ServiceException("RCA 报告ID不能为空");
        SfRcaReport report = reportMapper.selectRcaReportByIdForUpdate(reportId);
        if (report == null) throw new ServiceException("RCA 报告不存在");
        return report;
    }

    private SysWorkflowInstance requireWorkflowInstance(SfRcaReport report)
    {
        SysWorkflowInstance instance = workflowInstanceService.selectWorkflowInstanceById(requireInstanceId(report));
        if (instance == null) throw new ServiceException("流程实例不存在，请重新发起");
        return instance;
    }

    private Long requireInstanceId(SfRcaReport report) { if (report.getWorkflowInstanceId() == null) throw new ServiceException("流程实例不存在，请重新发起"); return report.getWorkflowInstanceId(); }

    /** 未启动草稿没有实例快照时，优先展示启用配置，缺失时降级到后端业务模板。 */
    private JSONArray readEnabledNodesOrTemplate()
    { try { return readNodes(workflowInstanceService.ensureEnabledWorkflowSnapshot(FORM_KEY, null).getConfigSnapshot()); } catch (ServiceException ignored) { return readBusinessTemplateNodes(); } }

    /** 返回配置页与业务页共用的 RCA 默认结构，不携带任何运行权限。 */
    private JSONArray readBusinessTemplateNodes()
    {
        SysWorkflowConfig draft = workflowConfigService.buildWorkflowConfigDraft(BusinessFormKey.RCA.legacyMenuId());
        if (draft == null) throw new ServiceException("RCA 业务表单模板不存在");
        return readNodes(draft.getConfigJson());
    }
    private JSONArray readNodes(String snapshot) { JSONObject config = JSON.parseObject(StringUtils.defaultIfEmpty(snapshot, "{}")); JSONArray nodes = config.getJSONArray("nodes"); return nodes == null ? new JSONArray() : nodes; }

    private JSONArray workflowNodes(JSONArray nodes)
    {
        JSONArray result = new JSONArray();
        for (int i = 0; i < nodes.size(); i++)
        {
            JSONObject source = nodes.getJSONObject(i); JSONObject node = new JSONObject();
            node.put("nodeCode", source.getString("nodeCode")); node.put("name", source.getString("name")); node.put("type", source.get("type"));
            node.put("role", source.getString("role")); node.put("stage", workflowStageForNode(source)); node.put("sectionKeys", source.get("sectionKeys"));
            node.put("actions", source.get("actions")); node.put("allowReject", source.get("allowReject")); node.put("submitButtonText", source.get("submitButtonText"));
            node.put("signMode", source.get("signMode")); node.put("rollbackRule", source.get("rollbackRule")); result.add(node);
        }
        return result;
    }

    private int workflowStageForNode(JSONObject node)
    { SysWorkflowInstance probe = new SysWorkflowInstance(); probe.setCurrentNodeIndex(0); probe.setCurrentNodeCode(node.getString("nodeCode")); probe.setCurrentNodeName(node.getString("name")); JSONArray rows = new JSONArray(); rows.add(node); return stageForInstance(probe, rows); }

    private String submitButtonText(JSONArray nodes, int index)
    {
        if (index < 0 || index >= nodes.size()) return "提交";
        String configured = trim(nodes.getJSONObject(index).getString("submitButtonText"));
        if (!StringUtils.isEmpty(configured)) return configured;
        if (index + 1 >= nodes.size() || WorkflowNodeType.END == WorkflowNodeType.fromValue(nodes.getJSONObject(index + 1).get("type"))) return "提交";
        return "提交至" + nodes.getJSONObject(index + 1).getString("name");
    }

    private JSONObject workflowRound(SysWorkflowTask task) { JSONObject row = new JSONObject(); row.put("nodeRound", task.getNodeRound()); row.put("nodeIndex", task.getNodeIndex()); row.put("nodeCode", task.getNodeCode()); row.put("nodeName", task.getNodeName()); row.put("signMode", task.getSignMode()); row.put("tasks", new JSONArray()); return row; }
    private JSONObject workflowTask(SysWorkflowTask task, JSONArray analysisParticipants) { JSONObject row = new JSONObject(); row.put("taskId", task.getTaskId()); row.put("recordType", task.getRecordType()); row.put("assigneeUserId", task.getAssigneeUserId()); row.put("assigneeUserName", task.getAssigneeUserName()); row.put("taskStatus", task.getTaskStatus()); row.put("actionCode", task.getActionCode()); row.put("opinion", task.getOpinion()); row.put("operateTime", task.getOperateTime()); row.put("remark", workflowTaskRemark(task, analysisParticipants)); return row; }

    /** RCA 历史弹窗需要业务角色文案；保留任务表原始 remark，避免影响通用流程的追加办理人判重和权限逻辑。 */
    private String workflowTaskRemark(SysWorkflowTask task, JSONArray analysisParticipants)
    {
        if (!isAnalysisWorkflowTask(task)) return task.getRemark();
        JSONObject participant = analysisParticipant(analysisParticipants, task.getAssigneeUserId());
        if (participant == null) return REMARK_NODE_ASSIGNEE;
        return Boolean.TRUE.equals(participant.getBoolean("lead")) ? REMARK_LEAD_ANALYST : REMARK_ANALYST;
    }

    private boolean isAnalysisWorkflowTask(SysWorkflowTask task)
    {
        return task != null && (NODE_ANALYSIS.equals(task.getNodeCode()) || NODE_ANALYSIS_NAME.equals(task.getNodeName()));
    }

    private JSONObject analysisParticipant(JSONArray rows, Long userId)
    {
        if (rows == null || userId == null) return null;
        for (int i = 0; i < rows.size(); i++)
        {
            JSONObject row = rows.getJSONObject(i);
            if (userId.equals(row.getLong("analystUserId"))) return row;
        }
        return null;
    }

    private JSONArray yesNoOptions() { JSONArray rows = new JSONArray(); rows.add(new JSONObject().fluentPut("label", "否").fluentPut("value", 0).fluentPut("default", true).fluentPut("order", 0)); rows.add(new JSONObject().fluentPut("label", "是").fluentPut("value", 1).fluentPut("default", false).fluentPut("order", 1)); return rows; }
    private String firstSheetName(byte[] workbookBytes) throws Exception { try (Workbook workbook = WorkbookFactory.create(new ByteArrayInputStream(workbookBytes))) { return workbook.getNumberOfSheets() == 0 ? "Sheet1" : workbook.getSheetAt(0).getSheetName(); } }
    private JSONObject importFailureResult(String fileName, int total, JSONArray errors, String errorFileName, String remark) { JSONObject result = new JSONObject(); result.put("fileName", fileName); result.put("total", total); result.put("success", 0); result.put("failedCount", total); result.put("skipped", 0); result.put("failed", true); result.put("errors", errors); result.put("errorFileName", errorFileName); result.put("remark", remark); result.put("draftOnly", true); return result; }
    private int optionPageSize(int pageSize) { return Math.min(Math.max(pageSize, 1), 100); }
    private long optionOffset(int pageNum, int pageSize) { return (long) Math.max(pageNum - 1, 0) * optionPageSize(pageSize); }
    private List<SfRcaSourcePlanOptionVo> withOptionMeta(List<SfRcaSourcePlanOptionVo> rows) { if (rows == null) return List.of(); for (SfRcaSourcePlanOptionVo row : rows) row.setMeta(new JSONObject().fluentPut("projectName", row.getProjectName()).fluentPut("jobNo", row.getJobNo())); return rows; }
    private JSONArray array(JSONObject object, String key) { if (object == null) return new JSONArray(); JSONArray rows = object.getJSONArray(key); if (rows == null) { rows = new JSONArray(); object.put(key, rows); } return rows; }
    private int requiredInt(JSONObject row, String key, String message) { Integer value = row.getInteger(key); if (value == null) throw new ServiceException(message); return value; }
    private void enrichProgress(SfRcaReport report) { int stage = report.getStage() == null ? 0 : report.getStage(); report.setProgress(SfRcaStage.fromCode(stage).getProgress()); }
    private void requireText(String value, String message) { if (StringUtils.isEmpty(trim(value))) throw new ServiceException(message); }
    private void requireTextareaLength(String value, String fieldName) { if (value != null && value.length() > TEXTAREA_MAX_LENGTH) throw new ServiceException(fieldName + "长度不能超过500个字符"); }
    private void checkBody(SfRcaReport report) { if (report == null) throw new ServiceException("请求参数不能为空"); }
    private String first(String... values) { if (values != null) for (String value : values) if (!StringUtils.isEmpty(trim(value))) return trim(value); return null; }
    private String trimToNull(String value) { String result = trim(value); return StringUtils.isEmpty(result) ? null : result; }
    private String trim(String value) { return value == null ? null : value.trim(); }
}
