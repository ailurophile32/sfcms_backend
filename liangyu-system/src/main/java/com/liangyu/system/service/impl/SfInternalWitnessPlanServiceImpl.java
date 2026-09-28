package com.liangyu.system.service.impl;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Comparator;
import java.util.Date;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.Function;
import java.util.function.Supplier;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DeadlockLoserDataAccessException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;
import com.alibaba.fastjson2.JSON;
import com.alibaba.fastjson2.JSONArray;
import com.alibaba.fastjson2.JSONObject;
import com.liangyu.common.constant.HttpStatus;
import com.liangyu.common.core.domain.entity.SysUser;
import com.liangyu.common.exception.ServiceException;
import com.liangyu.common.utils.DateUtils;
import com.liangyu.common.utils.StringUtils;
import com.liangyu.common.utils.poi.CurrentViewExcelExporter;
import com.liangyu.system.domain.SfDictData;
import com.liangyu.system.domain.SfInternalWitnessPlan;
import com.liangyu.system.domain.SfWorkAreaStaff;
import com.liangyu.system.domain.SfWorkAreaStaffUser;
import com.liangyu.system.domain.SfWitnessPointTemplate;
import com.liangyu.system.domain.dto.SfInternalWitnessBackTemplateRequest;
import com.liangyu.system.domain.vo.CurrentViewExportScope;
import com.liangyu.system.domain.vo.ExportViewColumn;
import com.liangyu.system.domain.vo.SfInternalWitnessBackTemplateResult;
import com.liangyu.system.domain.vo.SfInternalWitnessPlanCurrentViewExportRequest;
import com.liangyu.system.domain.SysWorkflowInstance;
import com.liangyu.system.domain.SysWorkflowTask;
import com.liangyu.system.enums.BusinessFormKey;
import com.liangyu.system.enums.NuclearQualityPlanStatus;
import com.liangyu.system.enums.SfDispatchPlanWitnessStatus;
import com.liangyu.system.enums.SfInternalWitnessMatchStatus;
import com.liangyu.system.enums.SfInternalWitnessPlanSourceType;
import com.liangyu.system.enums.SfInternalWitnessPlanStatus;
import com.liangyu.system.enums.SfInternalWitnessResult;
import com.liangyu.system.enums.WorkflowAction;
import com.liangyu.system.enums.WorkflowInstanceStatus;
import com.liangyu.system.enums.WorkflowNodeType;
import com.liangyu.system.enums.WorkflowSignMode;
import com.liangyu.system.mapper.SfDispatchPlanMapper;
import com.liangyu.system.mapper.SfInternalWitnessPlanMapper;
import com.liangyu.system.mapper.SfNuclearQualityPlanMapper;
import com.liangyu.system.domain.SfNuclearQualityPlan;
import com.liangyu.system.mapper.SfSupervisionAgreementMapper;
import com.liangyu.system.mapper.SfWorkAreaStaffMapper;
import com.liangyu.system.mapper.SfWitnessPointTemplateMapper;
import com.liangyu.system.mapper.SysUserMapper;
import com.liangyu.system.mapper.SysWorkflowTaskMapper;
import com.liangyu.system.service.ISfDictDataService;
import com.liangyu.system.service.ISfInternalWitnessPlanService;
import com.liangyu.system.service.ISysWorkflowInstanceService;
import com.liangyu.system.service.ISysNotificationService;
import com.liangyu.system.utils.OptionSearchUtils;

/**
 * 厂内见证计划 Service 实现。
 *
 * 功能职责：实现厂内见证计划主表写入、来源快照创建、状态流转、模板反存和候选解析。
 * 输入：手工表单、来源候选快照、计划ID集合和当前操作人。
 * 输出：主表快照数据、状态影响行数或候选行。
 * 约束：列表数据不回查来源表；activeKey 只用于未删除记录唯一性，软删除时清空。
 */
@Service
public class SfInternalWitnessPlanServiceImpl implements ISfInternalWitnessPlanService
{
    @Autowired
    private ISysNotificationService notificationService;
    private static final Integer FORM_KEY = BusinessFormKey.INTERNAL_WITNESS_PLAN.code();
    private static final int NODE_ISSUE = 0;
    private static final int NODE_CONFIRM = 1;
    private static final int NODE_NOTICE = 2;
    private static final int TASK_RECORD_TYPE = 0;
    private static final int NOTICE_RECORD_TYPE = 2;
    private static final String SOURCE_OPTION_UNMATCHED_LABEL = "无见证点";
    private static final int TASK_STATUS_PENDING = 0;
    private static final int TASK_STATUS_DONE = 1;
    private static final int DEADLOCK_RETRY_ATTEMPTS = 3;
    private static final String PLAN_BASIS_DICT = "agreement_status";
    private static final String WITNESS_RESULT_DICT = "internal_witness_result";
    private static final String WORK_AREA_DICT = "work_area";
    private static final String WITNESS_POINT_DICT = "witness_point";
    private static final String PLAN_PROCESS_DICT = "plan_process";
    private static final String BACK_TEMPLATE_SKIP = "skip";
    private static final String BACK_TEMPLATE_OVERWRITE = "overwrite";
    private static final String BACK_RESULT_CREATE = "create";
    private static final String BACK_RESULT_OVERWRITE = "overwrite";
    private static final String BACK_RESULT_SKIP = "skip";
    private static final String BACK_RESULT_FAILED = "failed";

    @Autowired
    private CurrentViewExportColumnTitleResolver currentViewExportColumnTitleResolver;

    @Autowired
    private SfInternalWitnessPlanMapper internalWitnessPlanMapper;

    @Autowired
    private SfNuclearQualityPlanMapper nuclearQualityPlanMapper;

    @Autowired
    private SfDispatchPlanMapper dispatchPlanMapper;

    @Autowired
    private SfWitnessPointTemplateMapper witnessPointTemplateMapper;

    @Autowired
    private SfWorkAreaStaffMapper workAreaStaffMapper;

    @Autowired
    private SfSupervisionAgreementMapper supervisionAgreementMapper;

    @Autowired
    private SysUserMapper sysUserMapper;

    @Autowired
    private SysWorkflowTaskMapper workflowTaskMapper;

    @Autowired
    private TransactionTemplate transactionTemplate;

    @Autowired
    private ISfDictDataService dictDataService;

    @Autowired
    private ISysWorkflowInstanceService workflowInstanceService;

    @Override
    public Map<String, Object> selectInternalWitnessPlanMeta()
    {
        Map<String, Object> meta = new LinkedHashMap<>();
        meta.put("sourceTypeOptions", SfInternalWitnessPlanSourceType.options());
        meta.put("planStatusOptions", SfInternalWitnessPlanStatus.options());
        meta.put("matchStatusOptions", SfInternalWitnessMatchStatus.options());
        meta.put("planBasisOptions", dictOptions(PLAN_BASIS_DICT, true));
        meta.put("planProcessOptions", dictOptions(PLAN_PROCESS_DICT, false));
        meta.put("witnessPointOptions", dictOptions(WITNESS_POINT_DICT, false));
        meta.put("witnessResultOptions", dictOptions(WITNESS_RESULT_DICT, true));
        meta.put("defaultNoticeDays", 0);
        JSONArray nodes = readEnabledNodesOrEmpty();
        meta.put("workflowNodes", workflowNodes(nodes));
        meta.put("firstNodeHasAssignees", firstNodeHasAssignees(nodes));
        return meta;
    }

    @Override
    public Map<String, Object> selectInternalWitnessPlanMeta(Long userId)
    {
        return selectInternalWitnessPlanMeta();
    }

    @Override
    public List<SfInternalWitnessPlan> selectInternalWitnessPlanList(SfInternalWitnessPlan plan)
    {
        // PageHelper 只作用于下一条查询，必须先查台账，再读取展示字典。
        List<SfInternalWitnessPlan> list = internalWitnessPlanMapper.selectInternalWitnessPlanList(plan);
        fillListDisplayLabels(list, loadPlanDictionaryContext());
        return list;
    }

    @Override
    public List<SfInternalWitnessPlan> selectInternalWitnessPlanList(SfInternalWitnessPlan plan, Long userId)
    {
        List<SfInternalWitnessPlan> list = selectInternalWitnessPlanList(plan);
        for (SfInternalWitnessPlan item : list)
        {
            enrichWithdrawPermission(item, userId);
        }
        return list;
    }

    /** 列表查询复用请求级字典快照，避免按计划逐行重复读取字典。 */
    private List<SfInternalWitnessPlan> selectInternalWitnessPlanList(SfInternalWitnessPlan plan,
            PlanDictionaryContext dictionaries)
    {
        List<SfInternalWitnessPlan> list = internalWitnessPlanMapper.selectInternalWitnessPlanList(plan);
        fillListDisplayLabels(list, dictionaries);
        return list;
    }

    /** 原地补齐展示字段，保留 PageHelper 返回对象中的分页总数。 */
    private void fillListDisplayLabels(List<SfInternalWitnessPlan> list, PlanDictionaryContext dictionaries)
    {
        fillOwnerDisplayNames(list);
        for (SfInternalWitnessPlan item : list)
        {
            fillDisplayLabels(item, dictionaries);
        }
    }

    /**
     * 按当前用户提交的受控列表视图导出厂内见证计划。
     *
     * @param response HTTP响应
     * @param request 当前视图、范围、筛选和排序参数
     */
    @Override
    public void exportCurrentView(HttpServletResponse response, SfInternalWitnessPlanCurrentViewExportRequest request)
    {
        validateCurrentViewRequest(request);
        PlanDictionaryContext dictionaries = loadPlanDictionaryContext();
        Map<String, String> planBasisLabels = dictLabelMap(PLAN_BASIS_DICT);
        Map<String, String> processLabels = dictLabelMap(dictionaries.planProcesses());
        Map<String, String> witnessPointLabels = dictLabelMap(dictionaries.witnessPoints());
        List<CurrentViewExcelExporter.Column<SfInternalWitnessPlan>> columns = resolveCurrentViewColumns(
            request.getView().getColumns(), currentViewRegistry(planBasisLabels, processLabels, witnessPointLabels));
        columns = currentViewExportColumnTitleResolver.resolve(
            request.getView().getTableName(), columns);
        List<SfInternalWitnessPlan> rows = resolveCurrentViewPlans(request, dictionaries);
        if (rows.isEmpty())
        {
            throw badRequest(CurrentViewExportScope.ALL.equals(request.getScope())
                ? "当前筛选条件下没有可导出的厂内见证计划" : "请选择要导出的厂内见证计划");
        }
        CurrentViewExcelExporter.export(response, rows, columns, "厂内见证计划当前列表",
            "厂内见证计划当前列表.xlsx");
    }

    private void validateCurrentViewRequest(SfInternalWitnessPlanCurrentViewExportRequest request)
    {
        if (request == null)
        {
            throw badRequest("导出参数不能为空");
        }
        request.assertNoUnknownFields();
        if (request.getScope() == null)
        {
            throw badRequest("导出范围必须为 ALL 或 SELECTED");
        }
        if (request.getView() == null || StringUtils.isBlank(request.getView().getTableName()))
        {
            throw badRequest("当前视图表格标识不能为空");
        }
        if (!"plan-internal-witness-plan".equals(request.getView().getTableName()))
        {
            throw badRequest("当前接口不支持表格标识：" + request.getView().getTableName());
        }
        if (request.getView().getColumns() == null || request.getView().getColumns().isEmpty())
        {
            throw badRequest("当前视图至少保留一个可导出业务列");
        }
        if (StringUtils.isBlank(request.getOrderByColumn()) && StringUtils.isNotBlank(request.getIsAsc()))
        {
            throw badRequest("排序方向必须与排序字段同时提交");
        }
    }

    private List<SfInternalWitnessPlan> resolveCurrentViewPlans(
            SfInternalWitnessPlanCurrentViewExportRequest request, PlanDictionaryContext dictionaries)
    {
        List<SfInternalWitnessPlan> plans;
        if (CurrentViewExportScope.SELECTED.equals(request.getScope()))
        {
            List<Long> selectedIds = normalizeSelectedIds(request.getPlanIds());
            SfInternalWitnessPlan query = new SfInternalWitnessPlan();
            query.getParams().put("exportSummary", Boolean.TRUE);
            query.setPlanIds(selectedIds.toArray(new Long[0]));
            Map<Long, SfInternalWitnessPlan> plansById = new LinkedHashMap<>();
            for (SfInternalWitnessPlan plan : selectInternalWitnessPlanList(query, dictionaries))
            {
                plansById.put(plan.getPlanId(), plan);
            }
            plans = new ArrayList<>();
            for (Long planId : selectedIds)
            {
                SfInternalWitnessPlan plan = plansById.get(planId);
                if (plan == null)
                {
                    throw badRequest("厂内见证计划ID " + planId + " 不存在或已失效");
                }
                plans.add(plan);
            }
        }
        else
        {
            SfInternalWitnessPlan query = new SfInternalWitnessPlan();
            query.getParams().put("exportSummary", Boolean.TRUE);
            query.setSourceType(request.getSourceType());
            query.setPlanStatus(request.getPlanStatus());
            query.setJobNo(StringUtils.trimToNull(request.getJobNo()));
            query.setProjectName(StringUtils.trimToNull(request.getProjectName()));
            query.setWorkAreaValue(StringUtils.trimToNull(request.getWorkAreaValue()));
            query.setOwnerName(StringUtils.trimToNull(request.getOwnerName()));
            query.setFilter(StringUtils.trimToNull(request.getFilter()));
            plans = new ArrayList<>(selectInternalWitnessPlanList(query, dictionaries));
        }
        if (StringUtils.isNotBlank(request.getOrderByColumn()))
        {
            plans.sort(currentViewComparator(request.getOrderByColumn(), request.getIsAsc()));
        }
        return plans;
    }

    private List<Long> normalizeSelectedIds(List<Long> ids)
    {
        if (ids == null || ids.isEmpty())
        {
            throw badRequest("请选择要导出的厂内见证计划");
        }
        LinkedHashSet<Long> normalized = new LinkedHashSet<>();
        for (Long id : ids)
        {
            if (id == null || id <= 0)
            {
                throw badRequest("厂内见证计划ID必须为正整数");
            }
            if (!normalized.add(id))
            {
                throw badRequest("厂内见证计划ID存在重复值：" + id);
            }
        }
        return new ArrayList<>(normalized);
    }

    private Map<String, CurrentViewExcelExporter.Column<SfInternalWitnessPlan>> currentViewRegistry(
            Map<String, String> planBasisLabels, Map<String, String> processLabels,
            Map<String, String> witnessPointLabels)
    {
        Map<String, CurrentViewExcelExporter.Column<SfInternalWitnessPlan>> registry = new LinkedHashMap<>();
        registry.put("jobNo", registeredColumn("jobNo", "工号", 150, SfInternalWitnessPlan::getJobNo));
        registry.put("projectName", registeredColumn("projectName", "项目", 140,
            SfInternalWitnessPlan::getProjectName));
        registry.put("planBasis", registeredColumn("planBasis", "计划依据类型", 130,
            plan -> dictLabel(planBasisLabels, plan.getPlanBasis())));
        registry.put("componentName", registeredColumn("componentName", "部件名称", 160,
            SfInternalWitnessPlan::getComponentName));
        registry.put("planProcessValue", registeredColumn("planProcessValue", "工序", 180,
            plan -> firstNotBlank(plan.getPlanProcessName(), dictLabel(processLabels, planProcessValue(plan)))));
        registry.put("witnessPointValue", registeredColumn("witnessPointValue", "见证点", 320,
            plan -> firstNotBlank(plan.getWitnessPointName(), dictLabel(witnessPointLabels, witnessPointValue(plan)))));
        registry.put("witnessPointType", registeredColumn("witnessPointType", "控制点", 100,
            SfInternalWitnessPlan::getWitnessPointType));
        registry.put("plannedWitnessDate", registeredColumn("plannedWitnessDate", "计划见证日期", 140,
            plan -> formatExportDate(plan.getPlannedWitnessDate())));
        registry.put("noticeDays", registeredColumn("noticeDays", "提前通知天数", 140,
            SfInternalWitnessPlan::getNoticeDays));
        registry.put("noticeDate", registeredColumn("noticeDate", "提前通知日期", 150,
            plan -> formatExportDate(plan.getNoticeDate())));
        registry.put("ownerName", registeredColumn("ownerName", "负责人", 110,
            SfInternalWitnessPlan::getOwnerDisplayName));
        registry.put("sourceType", registeredColumn("sourceType", "来源类型", 110,
            plan -> sourceTypeLabel(plan.getSourceType())));
        registry.put("planStatus", registeredColumn("planStatus", "状态", 140,
            SfInternalWitnessPlan::getPlanStatusLabel));
        return registry;
    }

    private <T> CurrentViewExcelExporter.Column<T> registeredColumn(String key, String title, int width,
            Function<T, Object> extractor)
    {
        return new CurrentViewExcelExporter.Column<>(key, title, width, extractor);
    }

    private <T> List<CurrentViewExcelExporter.Column<T>> resolveCurrentViewColumns(
            List<ExportViewColumn> requested, Map<String, CurrentViewExcelExporter.Column<T>> registry)
    {
        List<CurrentViewExcelExporter.Column<T>> resolved = new ArrayList<>();
        Set<String> seen = new HashSet<>();
        for (ExportViewColumn requestColumn : requested)
        {
            if (requestColumn == null || StringUtils.isBlank(requestColumn.getColumnKey()))
            {
                throw badRequest("当前视图存在空列标识");
            }
            String columnKey = requestColumn.getColumnKey().trim();
            if (!seen.add(columnKey))
            {
                throw badRequest("当前视图存在重复列：" + columnKey);
            }
            CurrentViewExcelExporter.Column<T> registered = registry.get(columnKey);
            if (registered == null)
            {
                throw badRequest("当前视图包含未注册或不可导出的列：" + columnKey);
            }
            Integer requestedWidth = requestColumn.getWidth();
            if (requestedWidth != null && (requestedWidth < 80 || requestedWidth > 2000))
            {
                throw badRequest("列宽必须在80到2000像素之间：" + columnKey);
            }
            int width = requestedWidth == null ? registered.width() : requestedWidth;
            resolved.add(new CurrentViewExcelExporter.Column<>(registered.key(), registered.title(), width,
                registered.valueExtractor()));
        }
        return resolved;
    }

    private Comparator<SfInternalWitnessPlan> currentViewComparator(String orderByColumn, String isAsc)
    {
        Comparator<SfInternalWitnessPlan> comparator = switch (StringUtils.defaultString(orderByColumn))
        {
            case "jobNo" -> Comparator.comparing(SfInternalWitnessPlan::getJobNo,
                Comparator.nullsLast(String::compareTo));
            case "projectName" -> Comparator.comparing(SfInternalWitnessPlan::getProjectName,
                Comparator.nullsLast(String::compareTo));
            case "planBasis" -> Comparator.comparing(SfInternalWitnessPlan::getPlanBasis,
                Comparator.nullsLast(Integer::compareTo));
            case "componentName" -> Comparator.comparing(SfInternalWitnessPlan::getComponentName,
                Comparator.nullsLast(String::compareTo));
            case "planProcessValue" -> Comparator.comparing(SfInternalWitnessPlan::getPlanProcessValue,
                Comparator.nullsLast(String::compareTo));
            case "witnessPointValue" -> Comparator.comparing(SfInternalWitnessPlan::getWitnessPointValue,
                Comparator.nullsLast(String::compareTo));
            case "witnessPointType" -> Comparator.comparing(SfInternalWitnessPlan::getWitnessPointType,
                Comparator.nullsLast(String::compareTo));
            case "plannedWitnessDate" -> Comparator.comparing(SfInternalWitnessPlan::getPlannedWitnessDate,
                Comparator.nullsLast(Date::compareTo));
            case "noticeDays" -> Comparator.comparing(SfInternalWitnessPlan::getNoticeDays,
                Comparator.nullsLast(Integer::compareTo));
            case "noticeDate" -> Comparator.comparing(SfInternalWitnessPlan::getNoticeDate,
                Comparator.nullsLast(Date::compareTo));
            case "ownerName" -> Comparator.comparing(SfInternalWitnessPlan::getOwnerName,
                Comparator.nullsLast(String::compareTo));
            case "sourceType" -> Comparator.comparing(SfInternalWitnessPlan::getSourceType,
                Comparator.nullsLast(Integer::compareTo));
            case "planStatus" -> Comparator.comparing(SfInternalWitnessPlan::getPlanStatus,
                Comparator.nullsLast(Integer::compareTo));
            default -> throw badRequest("当前列表不支持排序字段：" + orderByColumn);
        };
        if (isDescending(isAsc))
        {
            comparator = comparator.reversed();
        }
        else if (StringUtils.isNotBlank(isAsc) && !"ascending".equalsIgnoreCase(isAsc)
                && !"asc".equalsIgnoreCase(isAsc))
        {
            throw badRequest("当前列表不支持排序方向：" + isAsc);
        }
        return comparator.thenComparing(SfInternalWitnessPlan::getPlanId, Comparator.nullsLast(Long::compareTo));
    }

    private boolean isDescending(String isAsc)
    {
        return "descending".equalsIgnoreCase(isAsc) || "desc".equalsIgnoreCase(isAsc);
    }

    private String formatExportDate(Date value)
    {
        return value == null ? "" : DateUtils.parseDateToStr("yyyy-MM-dd", value);
    }

    private String dictLabel(Map<String, String> labels, Object value)
    {
        String key = value == null ? "" : String.valueOf(value);
        return labels.getOrDefault(key, key);
    }

    private String sourceTypeLabel(Integer sourceType)
    {
        SfInternalWitnessPlanSourceType type = SfInternalWitnessPlanSourceType.fromCode(sourceType);
        return type == null ? text(sourceType) : type.getLabel();
    }

    private ServiceException badRequest(String message)
    {
        return new ServiceException(message, HttpStatus.BAD_REQUEST);
    }

    @Override
    public SfInternalWitnessPlan selectInternalWitnessPlanById(Long planId)
    {
        return selectInternalWitnessPlanById(planId, null);
    }

    @Override
    public SfInternalWitnessPlan selectInternalWitnessPlanById(Long planId, Long userId)
    {
        SfInternalWitnessPlan plan = internalWitnessPlanMapper.selectInternalWitnessPlanById(planId);
        if (plan != null)
        {
            fillOwnerDisplayNames(List.of(plan));
        }
        fillDisplayLabels(plan);
        enrichWorkflowSummary(plan, userId);
        return plan;
    }

    @Override
    public SfInternalWitnessPlan issueInternalWitnessPlan(Long planId, SfInternalWitnessPlan request, String operName,
            Long userId, boolean hasDraftSubmitPermission)
    {
        boolean aggregateEnabled = false;
        return executeIssueWithDeadlockRetry(() -> executeIssueTransaction(
                () -> issueInternalWitnessPlanInTransaction(planId, request, operName, userId,
                        hasDraftSubmitPermission, aggregateEnabled, null)));
    }

    private SfInternalWitnessPlan issueInternalWitnessPlanInTransaction(Long planId, SfInternalWitnessPlan request,
            String operName, Long userId, boolean hasDraftSubmitPermission,
            boolean aggregateEnabled, List<IssueNotificationContext> aggregateCollector)
    {
        SfInternalWitnessPlan current = requireLockedExisting(planId);
        if (!Objects.equals(current.getPlanStatus(), SfInternalWitnessPlanStatus.TO_ISSUE.getCode()))
        {
            throw new ServiceException("Current internal witness plan cannot be issued");
        }
        SysWorkflowInstance existed = current.getWorkflowInstanceId() == null ? null
                : workflowInstanceService.selectWorkflowInstanceById(current.getWorkflowInstanceId());
        boolean cancelled = existed != null
                && Integer.valueOf(WorkflowInstanceStatus.CANCELLED.getCode()).equals(existed.getInstanceStatus());
        boolean runningIssueNode = existed != null
                && Integer.valueOf(WorkflowInstanceStatus.RUNNING.getCode()).equals(existed.getInstanceStatus())
                && (existed.getCurrentNodeIndex() == null || existed.getCurrentNodeIndex() <= NODE_ISSUE);
        if (existed != null && !cancelled && !runningIssueNode)
        {
            throw new ServiceException("Current internal witness plan cannot be issued");
        }
        requireCanIssue(existed, userId, hasDraftSubmitPermission);
        // 工区设置只限定下达通知接收人；流程审批办理人始终来自实例冻结快照。
        List<SfWorkAreaStaffUser> workAreaUsers = issueWorkAreaUsers(current);
        List<Long> allowedIds = workAreaUserIds(workAreaUsers);
        if (allowedIds.isEmpty())
        {
            throw new ServiceException("该工区未维护可用质检员，请先在工区设置中维护");
        }
        List<Long> noticeUserIds = request == null ? List.of() : issueNoticeUserIds(request);
        if (noticeUserIds.isEmpty())
        {
            noticeUserIds = defaultIssueAssigneeIds(current, readEnabledNodes(), workAreaUsers);
        }
        if (!allowedIds.containsAll(noticeUserIds))
        {
            throw new ServiceException("通知人员必须来自该工区设置中的人员");
        }
        if (noticeUserIds.isEmpty())
        {
            throw new ServiceException("请选择通知工区质量员");
        }
        String opinion = request == null ? null : request.getWorkflowOpinion();
        SysWorkflowInstance instance;
        if (existed == null)
        {
            instance = workflowInstanceService.startWorkflowInstance(FORM_KEY, current.getPlanId(), current.getJobNo(), operName);
        }
        else if (cancelled)
        {
            instance = workflowInstanceService.restartWorkflowInstance(FORM_KEY, current.getPlanId(), current.getJobNo(), operName,
                    Map.of());
        }
        else
        {
            // 首节点是发起态，已有运行中首节点实例时复用它并直接提交到下一节点。
            instance = existed;
        }
        instance = workflowInstanceService.advanceWorkflowInstance(instance.getInstanceId(), NODE_ISSUE, "submit",
                userId, operName, opinion, operName);
        requireIssueNextNodePendingTasks(instance);
        if (!aggregateEnabled && notificationService.isRuleEnabled("IWP_AREA_CONFIRM_LEAD"))
        {
            createIssueNoticeTasks(instance, noticeUserIds, workAreaUsers);
        }
        notificationService.scheduleAreaConfirmTasks(instance.getInstanceId(), instance.getCurrentNodeRound(),
                current.getNoticeDate());
        applyWorkflow(current, instance);
        current.setUpdateBy(operName);
        updateWorkflowState(current, operName);
        notificationService.syncInternalWitnessPlan(planId);
        if (aggregateEnabled)
        {
            IssueNotificationContext aggregate = new IssueNotificationContext(current.getJobNo(), planId,
                    instance.getCurrentNodeRound() == null ? 0 : instance.getCurrentNodeRound(), noticeUserIds);
            if (aggregateCollector == null)
            {
                notificationService.publishJobAggregate(aggregate.jobNo(), List.of(aggregate.planId()),
                        aggregate.nodeRound(), aggregate.recipientUserIds(), operName);
            }
            else
            {
                aggregateCollector.add(aggregate);
            }
        }
        return selectInternalWitnessPlanById(planId, userId);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public SfInternalWitnessPlan confirmInternalWitnessPlan(Long planId, SfInternalWitnessPlan request, String operName,
            Long userId)
    {
        SfInternalWitnessPlan current = requireLockedExisting(planId);
        requireStatus(current, SfInternalWitnessPlanStatus.ISSUED_CONFIRMING);
        // 工区确认允许校正计划见证日期，并同步提前通知日期。
        boolean writeWitnessDate = request != null && request.getPlannedWitnessDate() != null;
        if (writeWitnessDate)
        {
            current.setPlannedWitnessDate(request.getPlannedWitnessDate());
            current.setNoticeDate(calculateNoticeDate(current.getPlannedWitnessDate(), current.getNoticeDays()));
        }
        SysWorkflowInstance active = requireWorkflowInstance(current);
        requireCurrentNodeHasAssignees(active, userId);
        int nodeIndex = active.getCurrentNodeIndex() == null ? NODE_CONFIRM : active.getCurrentNodeIndex();
        SysWorkflowInstance instance = workflowInstanceService.advanceWorkflowInstance(active.getInstanceId(), nodeIndex,
                "submit", userId, operName, request == null ? null : request.getWorkflowOpinion(), operName);
        applyWorkflow(current, instance);
        current.setUpdateBy(operName);
        updateWorkflowState(current, operName, writeWitnessDate);
        notificationService.syncInternalWitnessPlan(planId);
        return selectInternalWitnessPlanById(planId, userId);
    }

    /** 当前办理人驳回计划；仅确认节点可随原因保存日期，日期与流程回退在同一事务内写入。 */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public SfInternalWitnessPlan rejectInternalWitnessPlan(Long planId, SfInternalWitnessPlan request, String operName,
            Long userId)
    {
        String opinion = request == null ? null : StringUtils.trimToEmpty(request.getWorkflowOpinion());
        if (StringUtils.isBlank(opinion))
        {
            throw new ServiceException("Reject reason is required");
        }
        SfInternalWitnessPlan current = requireLockedExisting(planId);
        requireNodeActionStatus(current);
        SysWorkflowInstance active = requireWorkflowInstance(current);
        requireCurrentNodeHasAssignees(active, userId);
        int nodeIndex = active.getCurrentNodeIndex() == null ? NODE_CONFIRM : active.getCurrentNodeIndex();
        if (nodeIndex <= NODE_ISSUE)
        {
            throw new ServiceException("Current node cannot be rejected");
        }
        // 列表直接驳回不传日期，后续节点也不能借驳回覆盖已确认的日期。
        boolean writeWitnessDate = nodeIndex == NODE_CONFIRM && request.getPlannedWitnessDate() != null;
        if (writeWitnessDate)
        {
            current.setPlannedWitnessDate(request.getPlannedWitnessDate());
            current.setNoticeDate(calculateNoticeDate(current.getPlannedWitnessDate(), current.getNoticeDays()));
        }
        SysWorkflowInstance instance = workflowInstanceService.rollbackWorkflowInstance(active.getInstanceId(),
                nodeIndex, nodeIndex - 1, "reject", userId, operName, opinion, operName);
        applyWorkflow(current, instance);
        current.setUpdateBy(operName);
        updateWorkflowState(current, operName, writeWitnessDate);
        notificationService.syncInternalWitnessPlan(planId);
        return selectInternalWitnessPlanById(planId, userId);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public SfInternalWitnessPlan rollbackInternalWitnessPlan(Long planId, SfInternalWitnessPlan request, String operName,
            Long userId)
    {
        String opinion = request == null ? null : StringUtils.trimToEmpty(request.getWorkflowOpinion());
        SfInternalWitnessPlan current = requireLockedExisting(planId);
        requireNodeActionStatus(current);
        SysWorkflowInstance active = requireWorkflowInstance(current);
        requireCurrentNodeHasAssignees(active, userId);
        int nodeIndex = active.getCurrentNodeIndex() == null ? NODE_CONFIRM : active.getCurrentNodeIndex();
        SysWorkflowInstance instance = workflowInstanceService.rollbackWorkflowInstance(active.getInstanceId(),
                nodeIndex, request == null ? null : request.getRollbackTargetNodeCode(), userId, operName, opinion, operName);
        applyWorkflow(current, instance);
        current.setUpdateBy(operName);
        updateWorkflowState(current, operName);
        notificationService.syncInternalWitnessPlan(planId);
        return selectInternalWitnessPlanById(planId, userId);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public SfInternalWitnessPlan generateInternalWitnessNotice(Long planId, SfInternalWitnessPlan request,
            String operName, Long userId)
    {
        SfInternalWitnessPlan current = requireLockedExisting(planId);
        requireStatus(current, SfInternalWitnessPlanStatus.NOTICE_READY);
        SysWorkflowInstance active = requireWorkflowInstance(current);
        requireCurrentNodeHasAssignees(active, userId);
        int nodeIndex = active.getCurrentNodeIndex() == null ? NODE_NOTICE : active.getCurrentNodeIndex();
        if (nodeIndex != NODE_NOTICE)
        {
            throw new ServiceException("Current workflow node cannot generate notice");
        }
        // 节点3“建通知单”必须由见证通知创建接口完成，避免只推进计划流程却没有通知单事实记录。
        throw new ServiceException("请通过见证通知管理创建见证通知单");
    }

    @Override
    public JSONObject selectWorkflowHistory(Long planId)
    {
        SfInternalWitnessPlan plan = requireExisting(planId);
        JSONObject result = new JSONObject();
        JSONArray rounds = new JSONArray();
        result.put("rounds", rounds);
        if (plan.getWorkflowInstanceId() == null)
        {
            return result;
        }
        SysWorkflowInstance instance = workflowInstanceService.selectWorkflowInstanceById(plan.getWorkflowInstanceId());
        if (instance == null)
        {
            throw new ServiceException("Workflow instance does not exist");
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

    @Override
    @Transactional(rollbackFor = Exception.class)
    public int insertInternalWitnessPlan(SfInternalWitnessPlan plan, String operName)
    {
        if (plan != null && (plan.getSourceType() == null
                || Objects.equals(plan.getSourceType(), SfInternalWitnessPlanSourceType.MANUAL.getCode()))
                && (plan.getSourcePlanId() != null || plan.getSourceDetailId() != null
                    || StringUtils.isNotBlank(plan.getSourceRowKey())))
            throw new ServiceException("手工计划不能携带来源计划引用");
        if (plan != null && Objects.equals(plan.getSourceType(), SfInternalWitnessPlanSourceType.NUCLEAR_PLAN.getCode()))
            requireAvailableNuclearSource(plan.getSourcePlanId(), true);
        prepareForSave(plan, operName, true);
        assertActiveKeyAvailable(plan);
        int rows = internalWitnessPlanMapper.insertInternalWitnessPlan(plan);
        if (rows > 0)
        {
            notificationService.syncInternalWitnessPlan(plan.getPlanId());
        }
        return rows;
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public int updateInternalWitnessPlan(SfInternalWitnessPlan plan, String operName)
    {
        if (plan == null || plan.getPlanId() == null)
        {
            throw new ServiceException("请选择要编辑的厂内见证计划");
        }
        SfInternalWitnessPlan current = requireLockedExisting(plan.getPlanId());
        requireEditableForUpdate(current);
        // 已存在的来源引用保持稳定，质量计划升版后仍按原来源办理。
        plan.setSourceType(current.getSourceType());
        plan.setSourcePlanId(current.getSourcePlanId());
        plan.setSourceDetailId(current.getSourceDetailId());
        plan.setSourceRowKey(current.getSourceRowKey());
        // 普通编辑不得覆盖由工作流和见证通知联动维护的服务端状态。
        plan.setPlanStatus(current.getPlanStatus());
        plan.setWorkflowInstanceId(current.getWorkflowInstanceId());
        prepareForSave(plan, operName, false);
        SfInternalWitnessPlan existed = internalWitnessPlanMapper.selectInternalWitnessPlanByActiveKey(plan.getActiveKey());
        if (existed != null && !Objects.equals(existed.getPlanId(), plan.getPlanId()))
        {
            throw new ServiceException("厂内见证计划已存在，请勿重复创建");
        }
        int rows = internalWitnessPlanMapper.updateInternalWitnessPlan(plan);
        if (rows > 0)
        {
            notificationService.syncInternalWitnessPlan(plan.getPlanId());
        }
        return rows;
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public int deleteInternalWitnessPlanByIds(Long[] planIds, String operName)
    {
        requireIds(planIds, "请选择要删除的厂内见证计划");
        for (Long planId : planIds)
        {
            SfInternalWitnessPlan plan = requireLockedExisting(planId);
            validateDeleteState(plan);
        }
        int rows = internalWitnessPlanMapper.softDeleteInternalWitnessPlanByIds(planIds, operName);
        for (Long planId : planIds)
        {
            notificationService.syncInternalWitnessPlan(planId);
        }
        return rows;
    }

    private void validateDeleteState(SfInternalWitnessPlan plan)
    {
        Integer status = plan.getPlanStatus();
        String label = internalWitnessPlanDeleteLabel(plan);
        SfInternalWitnessPlanStatus businessStatus = SfInternalWitnessPlanStatus.fromCode(status);
        if (businessStatus == null)
        {
            throw new ServiceException(label + (status == null ? "业务状态缺失" : "业务状态未知（" + status + "）") + "，不能删除");
        }
        if (Objects.equals(status, SfInternalWitnessPlanStatus.TO_ISSUE.getCode())
                && plan.getWorkflowInstanceId() == null)
        {
            return;
        }
        if (plan.getWorkflowInstanceId() == null)
        {
            throw new ServiceException(label + "缺少流程实例（业务状态：“" + businessStatus.getLabel() + "”），不能删除");
        }
        SysWorkflowInstance instance = workflowInstanceService.selectWorkflowInstanceById(plan.getWorkflowInstanceId());
        if (instance == null)
        {
            throw new ServiceException(label + "流程实例“" + plan.getWorkflowInstanceId() + "”不存在，不能删除");
        }
        Integer workflowStatus = instance.getInstanceStatus();
        if (workflowStatus == null)
        {
            throw new ServiceException(label + "流程状态缺失，不能删除");
        }
        if (workflowStatus == WorkflowInstanceStatus.COMPLETED.getCode())
        {
            if (Objects.equals(status, SfInternalWitnessPlanStatus.EXECUTION_DONE.getCode()))
            {
                return;
            }
            if (Objects.equals(status, SfInternalWitnessPlanStatus.WAIT_EXECUTION.getCode()))
            {
                throw new ServiceException(label + "流程虽已完成，但业务仍处于“待执行”，不能删除");
            }
            if (Objects.equals(status, SfInternalWitnessPlanStatus.EXECUTING.getCode()))
            {
                throw new ServiceException(label + "流程虽已完成，但业务仍处于“执行中”，不能删除");
            }
            throw new ServiceException(label + "业务状态“" + businessStatus.getLabel()
                    + "”与流程状态“已完成”不一致，不能删除");
        }
        if (workflowStatus == WorkflowInstanceStatus.TERMINATED.getCode()
                && Objects.equals(status, SfInternalWitnessPlanStatus.CANCELLED.getCode()))
        {
            return;
        }
        if (workflowStatus == WorkflowInstanceStatus.RUNNING.getCode())
        {
            throw new ServiceException(label + "流程仍在运行（业务状态：“" + businessStatus.getLabel() + "”），不能删除");
        }
        if (workflowStatus == WorkflowInstanceStatus.REJECTED.getCode())
        {
            throw new ServiceException(label + "流程处于退回处理中，不能删除");
        }
        if (workflowStatus == WorkflowInstanceStatus.CANCELLED.getCode())
        {
            throw new ServiceException(label + "流程已撤回或被系统取消，不能删除");
        }
        if (workflowStatus == WorkflowInstanceStatus.TERMINATED.getCode())
        {
            throw new ServiceException(label + "业务状态“" + businessStatus.getLabel()
                    + "”与流程状态“管理员终止”不一致，不能删除");
        }
        throw new ServiceException(label + "流程状态未知（" + workflowStatus + "），不能删除");
    }

    private String internalWitnessPlanDeleteLabel(SfInternalWitnessPlan plan)
    {
        String number = StringUtils.isEmpty(plan.getJobNo()) ? "ID=" + plan.getPlanId()
                : "工号=" + plan.getJobNo() + "，ID=" + plan.getPlanId();
        return "厂内见证计划【" + number + "】";
    }

    @Override
    public int issueInternalWitnessPlanByIds(Long[] planIds, String operName, Long userId,
            boolean hasDraftSubmitPermission)
    {
        requireIds(planIds, "请选择要下达的厂内见证计划");
        return executeIssueWithDeadlockRetry(() -> executeIssueTransaction(
                () -> issueInternalWitnessPlanByIdsInTransaction(planIds, operName, userId,
                        hasDraftSubmitPermission)));
    }

    private int issueInternalWitnessPlanByIdsInTransaction(Long[] planIds, String operName, Long userId,
            boolean hasDraftSubmitPermission)
    {
        int rows = 0;
        List<IssueNotificationContext> aggregates = new ArrayList<>();
        boolean aggregateEnabled = false;
        for (Long planId : planIds)
        {
            issueInternalWitnessPlanInTransaction(planId, new SfInternalWitnessPlan(), operName, userId,
                    hasDraftSubmitPermission, aggregateEnabled, aggregates);
            rows++;
        }
        Map<AggregateNotificationKey, List<Long>> groupedPlanIds = new LinkedHashMap<>();
        for (IssueNotificationContext aggregate : aggregates)
        {
            for (Long recipientUserId : aggregate.recipientUserIds())
            {
                AggregateNotificationKey key = new AggregateNotificationKey(aggregate.jobNo(),
                        aggregate.nodeRound(), recipientUserId);
                groupedPlanIds.computeIfAbsent(key, ignored -> new ArrayList<>()).add(aggregate.planId());
            }
        }
        groupedPlanIds.forEach((key, ids) -> notificationService.publishJobAggregate(key.jobNo(), ids,
                key.nodeRound(), List.of(key.recipientUserId()), operName));
        return rows;
    }

    private record IssueNotificationContext(String jobNo, Long planId, int nodeRound,
            List<Long> recipientUserIds)
    {
    }

    private record AggregateNotificationKey(String jobNo, int nodeRound, Long recipientUserId)
    {
    }

    private <T> T executeIssueWithDeadlockRetry(Supplier<T> action)
    {
        // MySQL 死锁会回滚整笔事务；必须在事务边界外重试，不能只重放失败的 insert。
        for (int attempt = 1; ; attempt++)
        {
            try
            {
                return action.get();
            }
            catch (DeadlockLoserDataAccessException ex)
            {
                if (attempt >= DEADLOCK_RETRY_ATTEMPTS)
                {
                    throw ex;
                }
            }
        }
    }

    private <T> T executeIssueTransaction(Supplier<T> action)
    {
        if (transactionTemplate == null)
        {
            // 直接构造 service 的单元测试没有 Spring 事务模板，保持原有纯 mock 执行路径。
            return action.get();
        }
        return transactionTemplate.execute(status -> action.get());
    }

    @Override
    public int confirmInternalWitnessPlanByIds(Long[] planIds, String operName)
    {
        requireIds(planIds, "请选择要确认的厂内见证计划");
        int rows = internalWitnessPlanMapper.updatePlanStatusByIds(planIds,
                SfInternalWitnessPlanStatus.NOTICE_READY.getCode(), operName);
        for (Long planId : planIds)
        {
            notificationService.syncInternalWitnessPlan(planId);
        }
        return rows;
    }

    @Override
    public int withdrawInternalWitnessPlanByIds(Long[] planIds, String operName, Long userId)
    {
        requireIds(planIds, "请选择要撤回的厂内见证计划");
        int rows = 0;
        for (Long planId : planIds)
        {
            SfInternalWitnessPlan current = requireLockedExisting(planId);
            requireNodeActionStatus(current);
            SysWorkflowInstance active = requireWorkflowInstance(current);
            if (!Integer.valueOf(WorkflowInstanceStatus.RUNNING.getCode()).equals(active.getInstanceStatus()))
            {
                throw new ServiceException("流程实例已结束，不能撤回");
            }
            SysWorkflowInstance instance = workflowInstanceService.withdrawWorkflowInstance(active.getInstanceId(), userId,
                    operName, operName);
            applyWorkflow(current, instance);
            current.setUpdateBy(operName);
            updateWorkflowState(current, operName);
            notificationService.syncInternalWitnessPlan(planId);
            rows++;
        }
        return rows;
    }

    @Override
    public int updateAttachmentJson(Long planId, String attachmentJson, String operName)
    {
        if (planId == null)
        {
            throw new ServiceException("请选择要管理附件的厂内见证计划");
        }
        return internalWitnessPlanMapper.updateAttachmentJson(planId, attachmentJson, operName);
    }

    @Override
    public SfInternalWitnessBackTemplateResult previewBackToWitnessTemplate(SfInternalWitnessBackTemplateRequest request)
    {
        return buildBackTemplateResult(request, false, null);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public SfInternalWitnessBackTemplateResult backToWitnessTemplate(SfInternalWitnessBackTemplateRequest request,
            String operName)
    {
        return buildBackTemplateResult(request, true, operName);
    }

    /**
     * 反存预检与确认共用同一分类口径，避免预检显示和实际写入结果不一致。
     */
    private SfInternalWitnessBackTemplateResult buildBackTemplateResult(SfInternalWitnessBackTemplateRequest request,
            boolean write, String operName)
    {
        Long[] planIds = request == null ? null : request.getPlanIds();
        requireIds(planIds, "请选择要反存到见证点模板的厂内见证计划");
        String productType = StringUtils.trimToEmpty(request.getProductType());
        String conflictMode = StringUtils.defaultIfBlank(request.getConflictMode(), BACK_TEMPLATE_OVERWRITE);
        if (!BACK_TEMPLATE_SKIP.equals(conflictMode) && !BACK_TEMPLATE_OVERWRITE.equals(conflictMode))
        {
            throw new ServiceException("冲突处理方式无效");
        }
        List<SfInternalWitnessPlan> sourcePlans = new ArrayList<>();
        SfInternalWitnessBackTemplateResult result = new SfInternalWitnessBackTemplateResult();
        for (Long planId : planIds)
        {
            SfInternalWitnessPlan plan = internalWitnessPlanMapper.selectInternalWitnessPlanById(planId);
            if (plan == null)
            {
                addBackTemplateRow(result, null, null, BACK_RESULT_FAILED, "不可反存", "厂内见证计划不存在");
                result.setFailed(result.getFailed() + 1);
                continue;
            }
            sourcePlans.add(plan);
        }
        productType = resolveBackTemplateProductType(productType, sourcePlans);
        if (StringUtils.isBlank(productType))
        {
            throw new ServiceException("请选择产品类型");
        }
        for (BackTemplateCandidate candidate : buildBackTemplateCandidates(request, sourcePlans, productType))
        {
            appendBackTemplateRow(result, candidate.plan(), candidate.template(), conflictMode, planIds, write, operName);
        }
        result.setTotal(result.getRows().size());
        return result;
    }

    private void appendBackTemplateRow(SfInternalWitnessBackTemplateResult result, SfInternalWitnessPlan plan,
            SfWitnessPointTemplate template, String conflictMode, Long[] planIds, boolean write, String operName)
    {
        SfInternalWitnessBackTemplateResult.Row row = addBackTemplateRow(result, plan, template,
                BACK_RESULT_FAILED, "不可反存", "");
        String missing = missingBackTemplateField(template);
        if (StringUtils.isNotBlank(missing))
        {
            row.setMessage("缺少" + missing);
            result.setFailed(result.getFailed() + 1);
            return;
        }
        SfWitnessPointTemplate existed = witnessPointTemplateMapper.selectWitnessPointTemplateByMatchKey(template);
        if (existed == null)
        {
            row.setResult(BACK_RESULT_CREATE);
            row.setResultLabel("新增");
            row.setMessage("见证点模板中没有相同口径");
            if (write)
            {
                template.setCreateBy(operName);
                if (witnessPointTemplateMapper.insertWitnessPointTemplate(template) <= 0)
                {
                    throw new ServiceException("反存见证点模板新增失败");
                }
                row.setTemplateId(template.getTemplateId());
            }
            result.setCreated(result.getCreated() + 1);
            return;
        }
        row.setTemplateId(existed.getTemplateId());
        if (isSameBackTemplate(template, existed))
        {
            row.setResult(BACK_RESULT_SKIP);
            row.setResultLabel("跳过");
            row.setMessage("目标见证点模板完全一致");
            result.setSkipped(result.getSkipped() + 1);
            return;
        }
        if (existed.getTemplateId() != null
                && internalWitnessPlanMapper.countActivePlansByTemplateIdExcluding(existed.getTemplateId(), planIds) > 0)
        {
            row.setResult(BACK_RESULT_FAILED);
            row.setResultLabel("不可反存");
            row.setMessage("目标见证点模板已被其他见证计划使用");
            result.setFailed(result.getFailed() + 1);
            return;
        }
        if (BACK_TEMPLATE_SKIP.equals(conflictMode))
        {
            row.setResult(BACK_RESULT_SKIP);
            row.setResultLabel("跳过");
            row.setMessage("目标见证点模板已存在且冲突处理为跳过");
            result.setSkipped(result.getSkipped() + 1);
            return;
        }
        row.setResult(BACK_RESULT_OVERWRITE);
        row.setResultLabel("覆盖");
        row.setMessage("目标见证点模板已存在且字段不一致");
        if (write)
        {
            template.setTemplateId(existed.getTemplateId());
            template.setUpdateBy(operName);
            if (witnessPointTemplateMapper.updateWitnessPointTemplate(template) <= 0)
            {
                throw new ServiceException("反存见证点模板覆盖失败");
            }
        }
        result.setOverwritten(result.getOverwritten() + 1);
    }

    /**
     * 核电来源允许不手工选产品类型，但只能在同一核电质量计划内自动解析，避免混批反存串错模板口径。
     */
    private String resolveBackTemplateProductType(String requestedProductType, List<SfInternalWitnessPlan> plans)
    {
        if (StringUtils.isNotBlank(requestedProductType))
        {
            return StringUtils.trimToEmpty(requestedProductType);
        }
        Long sourcePlanId = null;
        for (SfInternalWitnessPlan plan : plans)
        {
            if (plan == null || !Objects.equals(plan.getSourceType(), SfInternalWitnessPlanSourceType.NUCLEAR_PLAN.getCode())
                    || plan.getSourcePlanId() == null)
            {
                return "";
            }
            if (sourcePlanId == null)
            {
                sourcePlanId = plan.getSourcePlanId();
            }
            else if (!Objects.equals(sourcePlanId, plan.getSourcePlanId()))
            {
                return "";
            }
        }
        return sourcePlanId == null ? "" : extractNuclearProductType(internalWitnessPlanMapper.selectNuclearPlanFormJson(sourcePlanId));
    }

    /**
     * 反存模板先按最终匹配口径去重；同一工序的 H/W/R 来源行只生成一条模板。
     */
    private List<BackTemplateCandidate> buildBackTemplateCandidates(SfInternalWitnessBackTemplateRequest request,
            List<SfInternalWitnessPlan> plans, String productType)
    {
        Map<String, BackTemplateCandidate> candidates = new LinkedHashMap<>();
        List<DictSnapshot> enabledWorkAreas = Boolean.TRUE.equals(request.getExpandWorkAreasFromDict())
                ? enabledWorkAreaValues() : List.of();
        for (SfInternalWitnessPlan plan : plans)
        {
            ensurePlanDictionarySnapshots(plan, false);
            for (DictSnapshot workArea : backTemplateWorkAreas(request, plan, enabledWorkAreas))
            {
                SfWitnessPointTemplate template = buildBackTemplate(productType, plan, workArea);
                candidates.putIfAbsent(backTemplateKey(template), new BackTemplateCandidate(plan, template));
            }
        }
        return new ArrayList<>(candidates.values());
    }

    private List<DictSnapshot> backTemplateWorkAreas(SfInternalWitnessBackTemplateRequest request, SfInternalWitnessPlan plan,
            List<DictSnapshot> enabledWorkAreas)
    {
        String workArea = workAreaValue(plan);
        boolean expandNuclearWorkArea = Boolean.TRUE.equals(request.getExpandWorkAreasFromDict())
                && Objects.equals(plan.getSourceType(), SfInternalWitnessPlanSourceType.NUCLEAR_PLAN.getCode())
                && StringUtils.isBlank(workArea);
        if (expandNuclearWorkArea && !enabledWorkAreas.isEmpty())
        {
            return enabledWorkAreas;
        }
        return List.of(new DictSnapshot(workArea, firstNotBlank(plan.getWorkAreaName(), dictName(WORK_AREA_DICT, workArea), workArea)));
    }

    private List<DictSnapshot> enabledWorkAreaValues()
    {
        List<DictSnapshot> values = new ArrayList<>();
        List<SfDictData> dictRows = dictDataService.selectDictDataByDictType(WORK_AREA_DICT);
        for (SfDictData data : dictRows == null ? List.<SfDictData>of() : dictRows)
        {
            String value = data == null ? "" : StringUtils.trimToEmpty(data.getDictValue());
            if (StringUtils.isNotBlank(value) && (data.getStatus() == null || "0".equals(data.getStatus())))
            {
                values.add(new DictSnapshot(value, StringUtils.trimToEmpty(data.getDictLabel())));
            }
        }
        return values;
    }

    private String backTemplateKey(SfWitnessPointTemplate template)
    {
        return String.join("|", text(template.getProductType()), text(template.getWorkAreaValue()),
                text(template.getComponentName()), text(template.getPlanProcessValue()));
    }

    private SfWitnessPointTemplate buildBackTemplate(String productType, SfInternalWitnessPlan plan, DictSnapshot workArea)
    {
        SfWitnessPointTemplate template = new SfWitnessPointTemplate();
        template.setProductType(productType);
        template.setIsNuclear(plan.getSourceType() != null && plan.getSourceType() == 0 ? 1 : 0);
        template.setWorkAreaValue(StringUtils.trimToEmpty(workArea.value()));
        template.setWorkAreaName(StringUtils.trimToEmpty(workArea.name()));
        template.setComponentName(StringUtils.trimToEmpty(plan.getComponentName()));
        template.setPlanProcessValue(planProcessValue(plan));
        template.setPlanProcessName(firstNotBlank(plan.getPlanProcessName(),
                dictName(PLAN_PROCESS_DICT, template.getPlanProcessValue()), template.getPlanProcessValue()));
        template.setWitnessPointValue(witnessPointValue(plan));
        template.setWitnessPointName(templateWitnessPointName(plan));
        template.setMatchOffset(plan.getMatchOffset() == null ? 0 : plan.getMatchOffset());
        normalizeTemplateStandardFields(template);
        return template;
    }

    private record BackTemplateCandidate(SfInternalWitnessPlan plan, SfWitnessPointTemplate template)
    {
    }

    private String missingBackTemplateField(SfWitnessPointTemplate template)
    {
        List<String> missing = new ArrayList<>();
        if (StringUtils.isBlank(template.getWorkAreaValue()))
        {
            missing.add("工区");
        }
        if (StringUtils.isBlank(template.getComponentName()))
        {
            missing.add("部件");
        }
        if (StringUtils.isBlank(template.getWitnessPointValue()))
        {
            missing.add("见证点");
        }
        if (StringUtils.isBlank(template.getPlanProcessValue()))
        {
            missing.add("工序");
        }
        return String.join("、", missing);
    }

    private boolean isSameBackTemplate(SfWitnessPointTemplate source, SfWitnessPointTemplate target)
    {
        return Objects.equals(source.getIsNuclear(), target.getIsNuclear())
                && Objects.equals(source.getWorkAreaValue(), target.getWorkAreaValue())
                && Objects.equals(source.getWorkAreaName(), target.getWorkAreaName())
                && Objects.equals(source.getComponentName(), target.getComponentName())
                && Objects.equals(source.getWitnessPointValue(), target.getWitnessPointValue())
                && Objects.equals(source.getWitnessPointName(), target.getWitnessPointName())
                && Objects.equals(source.getPlanProcessValue(), target.getPlanProcessValue())
                && Objects.equals(source.getPlanProcessName(), target.getPlanProcessName())
                && Objects.equals(source.getMatchOffset(), target.getMatchOffset());
    }

    private SfInternalWitnessBackTemplateResult.Row addBackTemplateRow(SfInternalWitnessBackTemplateResult result,
            SfInternalWitnessPlan plan, SfWitnessPointTemplate template, String rowResult, String resultLabel,
            String message)
    {
        SfInternalWitnessBackTemplateResult.Row row = new SfInternalWitnessBackTemplateResult.Row();
        row.setPlanId(plan == null ? null : plan.getPlanId());
        row.setProductType(template == null ? null : template.getProductType());
        row.setWorkAreaValue(template == null ? null : template.getWorkAreaValue());
        row.setWorkAreaName(template == null ? null : template.getWorkAreaName());
        row.setComponentName(template == null ? null : template.getComponentName());
        row.setWitnessPointValue(template == null ? null : template.getWitnessPointValue());
        row.setWitnessPointName(template == null ? null : template.getWitnessPointName());
        row.setPlanProcessValue(template == null ? null : template.getPlanProcessValue());
        row.setPlanProcessName(template == null ? null : template.getPlanProcessName());
        row.setMatchOffset(template == null ? null : template.getMatchOffset());
        row.setResult(rowResult);
        row.setResultLabel(resultLabel);
        row.setMessage(message);
        result.getRows().add(row);
        return row;
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public int createFromNuclearPlans(List<SfInternalWitnessPlan> plans, String operName)
    {
        return insertSourcePlans(plans, operName, SfInternalWitnessPlanSourceType.NUCLEAR_PLAN.getCode());
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public int createFromDispatchPlans(List<SfInternalWitnessPlan> plans, String operName)
    {
        int rows = insertSourcePlans(plans, operName, SfInternalWitnessPlanSourceType.DISPATCH_PLAN.getCode());
        List<Long> detailIds = plans == null ? List.of() : plans.stream()
                .map(SfInternalWitnessPlan::getSourceDetailId).filter(Objects::nonNull).distinct().toList();
        if (!detailIds.isEmpty())
        {
            dispatchPlanMapper.updateWitnessPlanStatusByDetailIds(detailIds.toArray(Long[]::new),
                    SfDispatchPlanWitnessStatus.CREATED.getCode(), operName);
        }
        return rows;
    }

    @Override
    public List<SfInternalWitnessPlan> selectNuclearPlanOptions(String filter, Integer pageNum, Integer pageSize)
    {
        List<SfInternalWitnessPlan> plans = internalWitnessPlanMapper.selectNuclearPlanOptions(filter,
                NuclearQualityPlanStatus.COMPLETED.getCode(), OptionSearchUtils.normalizePageSize(pageSize),
                OptionSearchUtils.pageOffset(pageNum, pageSize));
        plans.forEach(this::fillNuclearPlanMatchLabel);
        return plans;
    }

    /** 核电计划下拉只标记没有 R/W/H 候选点的计划，普通计划不增加展示标签。 */
    private void fillNuclearPlanMatchLabel(SfInternalWitnessPlan plan)
    {
        if (plan == null)
        {
            return;
        }
        boolean hasSelectablePoint = hasNuclearSelectablePoint(plan.getSourceFormJson());
        plan.setSourceFormJson(null);
        if (hasSelectablePoint)
        {
            plan.setMatchStatus(SfInternalWitnessMatchStatus.MATCHED.getCode());
            return;
        }
        plan.setMatchStatus(SfInternalWitnessMatchStatus.UNMATCHED.getCode());
        plan.setMatchStatusLabel(SOURCE_OPTION_UNMATCHED_LABEL);
    }

    /** 与核电见证点列表解析保持同一口径，避免下拉标签和下一步候选表判断不一致。 */
    private boolean hasNuclearSelectablePoint(String formJson)
    {
        return hasNuclearSelectablePoint(parseFormRows(formJson, "processRows"),
                "notificationPoint1", "notificationPoint2")
                || hasNuclearSelectablePoint(parseFormRows(formJson, "qualityRows"), "pointA", "pointB", "pointC");
    }

    private boolean hasNuclearSelectablePoint(JSONArray rows, String... pointKeys)
    {
        for (int i = 0; i < rows.size(); i++)
        {
            JSONObject row = rows.getJSONObject(i);
            for (String pointKey : pointKeys)
            {
                if (StringUtils.isNotBlank(normalizeWitnessPoint(row.getString(pointKey))))
                {
                    return true;
                }
            }
        }
        return false;
    }

    @Override
    public List<SfInternalWitnessPlan> selectNuclearPointOptions(Long sourcePlanId)
    {
        if (sourcePlanId == null)
        {
            return List.of();
        }
        requireAvailableNuclearSource(sourcePlanId, false);
        SfInternalWitnessPlan snapshot = internalWitnessPlanMapper.selectNuclearPlanSnapshot(sourcePlanId);
        String formJson = internalWitnessPlanMapper.selectNuclearPlanFormJson(sourcePlanId);
        String componentName = extractNuclearComponentName(formJson);
        List<SfInternalWitnessPlan> values = new ArrayList<>();
        JSONArray processRows = parseFormRows(formJson, "processRows");
        for (int i = 0; i < processRows.size(); i++)
        {
            JSONObject row = processRows.getJSONObject(i);
            addNuclearPoint(values, snapshot, componentName, row, i, "processRows",
                    new String[] { "notificationPoint1", "notificationPoint2" },
                    new String[] { "通知点I", "通知点II" }, "desc");
        }
        JSONArray qualityRows = parseFormRows(formJson, "qualityRows");
        for (int i = 0; i < qualityRows.size(); i++)
        {
            JSONObject row = qualityRows.getJSONObject(i);
            addNuclearPoint(values, snapshot, componentName, row, i, "qualityRows",
                    new String[] { "pointA", "pointB", "pointC" },
                    new String[] { "A点", "B点", "C点" }, "procedure");
        }
        return values;
    }

    @Override
    public List<SfInternalWitnessPlan> selectDispatchJobOptions(String filter, Integer pageNum, Integer pageSize)
    {
        List<SfInternalWitnessPlan> jobs = internalWitnessPlanMapper.selectDispatchJobOptions(filter,
                OptionSearchUtils.normalizePageSize(pageSize), OptionSearchUtils.pageOffset(pageNum, pageSize));
        fillOwnerDisplayNames(jobs);
        jobs.forEach(this::fillDispatchJobMatchLabel);
        return jobs;
    }

    /** 调度工号下拉只标记没有可选见证点的工号，匹配项保持原下拉文案干净。 */
    private void fillDispatchJobMatchLabel(SfInternalWitnessPlan plan)
    {
        if (plan == null || !Objects.equals(plan.getMatchStatus(), SfInternalWitnessMatchStatus.UNMATCHED.getCode()))
        {
            return;
        }
        plan.setMatchStatusLabel(SOURCE_OPTION_UNMATCHED_LABEL);
    }

    @Override
    public List<SfInternalWitnessPlan> selectDispatchPointOptions(String jobNo)
    {
        if (StringUtils.isBlank(jobNo))
        {
            return List.of();
        }
        List<SfInternalWitnessPlan> points = internalWitnessPlanMapper.selectDispatchPointOptions(jobNo);
        fillOwnerDisplayNames(points);
        return points;
    }

    @Override
    public List<Map<String, Object>> selectJobOptions(String filter, Integer pageNum, Integer pageSize)
    {
        return internalWitnessPlanMapper.selectJobOptions(StringUtils.trimToEmpty(filter),
                OptionSearchUtils.normalizePageSize(pageSize), OptionSearchUtils.pageOffset(pageNum, pageSize));
    }

    @Override
    public List<Map<String, Object>> selectAgreementJobOptions(String filter, Integer pageNum, Integer pageSize)
    {
        return supervisionAgreementMapper.selectAgreementJobOptions(StringUtils.trimToEmpty(filter),
                OptionSearchUtils.normalizePageSize(pageSize), OptionSearchUtils.pageOffset(pageNum, pageSize));
    }

    @Override
    public String selectAgreementProjectName(String jobNo)
    {
        if (StringUtils.isBlank(jobNo))
        {
            return "";
        }
        return StringUtils.defaultString(supervisionAgreementMapper.selectProjectNameByJobNo(jobNo.trim()));
    }

    @Override
    public List<Map<String, Object>> selectTemplateWorkAreaOptions()
    {
        List<Map<String, Object>> options = new ArrayList<>();
        Set<String> values = new LinkedHashSet<>();
        for (SfWitnessPointTemplate row : witnessPointTemplateMapper.selectTemplateWorkAreaOptions())
        {
            String workArea = StringUtils.trimToEmpty(row.getWorkAreaValue());
            appendWorkAreaOption(options, values, workArea,
                    firstNotBlank(row.getWorkAreaName(), dictName(WORK_AREA_DICT, workArea), workArea));
        }
        for (Map<String, Object> option : dictOptions(WORK_AREA_DICT, false))
        {
            appendWorkAreaOption(options, values, StringUtils.trimToEmpty(Objects.toString(option.get("value"), "")),
                    StringUtils.trimToEmpty(Objects.toString(option.get("label"), "")));
        }
        return options;
    }

    @Override
    public List<Map<String, Object>> selectTemplateProductTypeOptions(String keyword, String selectedValue,
            Integer pageNum, Integer pageSize)
    {
        return witnessPointTemplateMapper.selectTemplateProductTypeOptions(
                OptionSearchUtils.normalizeKeyword(keyword), StringUtils.trimToEmpty(selectedValue),
                OptionSearchUtils.normalizePageSize(pageSize), OptionSearchUtils.pageOffset(pageNum, pageSize));
    }

    @Override
    public List<Map<String, Object>> selectTemplateComponentTree()
    {
        return selectTemplateComponentTree(null, null, null, null);
    }

    @Override
    public List<Map<String, Object>> selectTemplateComponentTree(String keyword, String selectedValue,
            Integer pageNum, Integer pageSize)
    {
        Map<String, Map<String, Object>> tree = new LinkedHashMap<>();
        for (SfWitnessPointTemplate row : witnessPointTemplateMapper.selectTemplateComponentOptions(
                OptionSearchUtils.normalizeKeyword(keyword), StringUtils.trimToEmpty(selectedValue),
                OptionSearchUtils.normalizePageSize(pageSize), OptionSearchUtils.pageOffset(pageNum, pageSize)))
        {
            String workArea = StringUtils.trimToEmpty(row.getWorkAreaValue());
            String workAreaName = firstNotBlank(row.getWorkAreaName(), dictName(WORK_AREA_DICT, workArea), workArea);
            String componentName = row.getComponentName();
            Map<String, Object> parent = tree.computeIfAbsent(workArea, value -> {
                Map<String, Object> item = option(workAreaName, value);
                item.put("workAreaValue", value);
                item.put("workAreaName", workAreaName);
                item.put("children", new ArrayList<Map<String, Object>>());
                return item;
            });
            @SuppressWarnings("unchecked")
            List<Map<String, Object>> children = (List<Map<String, Object>>) parent.get("children");
            Map<String, Object> child = option(componentName, componentName);
            child.put("templateId", row.getTemplateId());
            children.add(child);
        }
        return new ArrayList<>(tree.values());
    }

    @Override
    public List<Map<String, Object>> selectTemplateProcessOptions(String workArea, String componentName)
    {
        if (StringUtils.isBlank(workArea) || StringUtils.isBlank(componentName))
        {
            return List.of();
        }
        Map<String, String> processLabels = dictLabelMap(PLAN_PROCESS_DICT);
        return witnessPointTemplateMapper.selectTemplateProcessOptions(workArea, componentName).stream()
                .map(row -> {
                    String planProcess = StringUtils.trimToEmpty(row.getPlanProcessValue());
                    Map<String, Object> option = option(firstNotBlank(row.getPlanProcessName(),
                                    dictLabel(processLabels, planProcess), planProcess), planProcess);
                    option.put("templateId", row.getTemplateId());
                    option.put("planProcessValue", planProcess);
                    option.put("planProcessName", firstNotBlank(row.getPlanProcessName(), dictLabel(processLabels, planProcess)));
                    return option;
                }).toList();
    }

    /** 按部件聚合模板工序，并把工区作为选项标签和唯一值的一部分返回。 */
    @Override
    public List<Map<String, Object>> selectTemplateProcessOptionsByComponent(String componentName, String workArea)
    {
        return selectTemplateProcessOptionsByComponent(componentName, workArea, null, null, null, null);
    }

    @Override
    public List<Map<String, Object>> selectTemplateProcessOptionsByComponent(String componentName, String workArea,
            String keyword, String selectedValue, Integer pageNum, Integer pageSize)
    {
        if (StringUtils.isBlank(componentName))
        {
            return List.of();
        }
        Map<String, String> processLabels = dictLabelMap(PLAN_PROCESS_DICT);
        Map<String, String> workAreaLabels = dictLabelMap(WORK_AREA_DICT);
        List<String> optionValues = matchingDictValues(processLabels, keyword);
        if (optionValues != null && optionValues.isEmpty() && StringUtils.isBlank(selectedValue))
        {
            return List.of();
        }
        return witnessPointTemplateMapper.selectTemplateProcessOptionsByComponent(componentName, workArea,
                optionValues, StringUtils.trimToEmpty(selectedValue),
                OptionSearchUtils.normalizePageSize(pageSize), OptionSearchUtils.pageOffset(pageNum, pageSize)).stream()
                .map(row -> {
                    String rowWorkArea = StringUtils.trimToEmpty(row.getWorkAreaValue());
                    String rowProcess = StringUtils.trimToEmpty(row.getPlanProcessValue());
                    String rowWorkAreaName = firstNotBlank(row.getWorkAreaName(), dictLabel(workAreaLabels, rowWorkArea));
                    String rowProcessName = firstNotBlank(row.getPlanProcessName(), dictLabel(processLabels, rowProcess));
                    Map<String, Object> option = option(rowProcessName, rowWorkArea + "::" + rowProcess);
                    option.put("planProcessValue", rowProcess);
                    option.put("planProcessName", rowProcessName);
                    option.put("workAreaValue", rowWorkArea);
                    option.put("workAreaName", rowWorkAreaName);
                    option.put("workAreaLabel", rowWorkAreaName);
                    option.put("sourceLabel", rowWorkArea);
                    option.put("templateId", row.getTemplateId());
                    option.put("matchOffset", row.getMatchOffset() == null ? 0 : row.getMatchOffset());
                    return option;
                }).toList();
    }

    @Override
    public List<Map<String, Object>> selectTemplateWitnessPointOptions(String workArea, String componentName,
            String planProcess)
    {
        return selectTemplateWitnessPointOptions(workArea, componentName, planProcess, null, null, null, null);
    }

    @Override
    public List<Map<String, Object>> selectTemplateWitnessPointOptions(String workArea, String componentName,
            String planProcess, String keyword, String selectedValue, Integer pageNum, Integer pageSize)
    {
        if (StringUtils.isBlank(componentName) || StringUtils.isBlank(planProcess))
        {
            return List.of();
        }
        Map<String, String> witnessPointLabels = dictLabelMap(WITNESS_POINT_DICT);
        List<String> optionValues = matchingDictValues(witnessPointLabels, keyword);
        if (optionValues != null && optionValues.isEmpty() && StringUtils.isBlank(selectedValue))
        {
            return List.of();
        }
        List<Map<String, Object>> options = new ArrayList<>();
        for (SfWitnessPointTemplate row : witnessPointTemplateMapper.selectTemplateWitnessPointOptions(
                workArea, componentName, planProcess, optionValues, StringUtils.trimToEmpty(selectedValue),
                OptionSearchUtils.normalizePageSize(pageSize), OptionSearchUtils.pageOffset(pageNum, pageSize)))
        {
            String rowWorkArea = StringUtils.trimToEmpty(row.getWorkAreaValue());
            String rowProcess = StringUtils.trimToEmpty(row.getPlanProcessValue());
            String rowWitness = StringUtils.trimToEmpty(row.getWitnessPointValue());
            String rowWitnessName = firstNotBlank(row.getWitnessPointName(), dictLabel(witnessPointLabels, rowWitness));
            Map<String, Object> option = option(rowWitnessName, rowWitness);
            option.put("templateId", row.getTemplateId());
            option.put("planProcessValue", rowProcess);
            option.put("planProcessName", firstNotBlank(row.getPlanProcessName(), dictName(PLAN_PROCESS_DICT, rowProcess)));
            option.put("witnessPointValue", rowWitness);
            option.put("witnessPointName", rowWitnessName);
            option.put("workAreaValue", rowWorkArea);
            option.put("workAreaName", firstNotBlank(row.getWorkAreaName(), dictName(WORK_AREA_DICT, rowWorkArea)));
            option.put("componentName", row.getComponentName());
            option.put("matchOffset", row.getMatchOffset());
            option.put("createBy", row.getCreateBy());
            fillOwner(option, row.getCreateBy());
            options.add(option);
        }
        return options;
    }

    private SfInternalWitnessPlan requireExisting(Long planId)
    {
        if (planId == null)
        {
            throw new ServiceException("Internal witness plan ID cannot be empty");
        }
        SfInternalWitnessPlan plan = internalWitnessPlanMapper.selectInternalWitnessPlanById(planId);
        if (plan == null)
        {
            throw new ServiceException("Internal witness plan does not exist");
        }
        return plan;
    }

    private SfInternalWitnessPlan requireLockedExisting(Long planId)
    {
        if (planId == null)
        {
            throw new ServiceException("Please select an internal witness plan");
        }
        SfInternalWitnessPlan plan = internalWitnessPlanMapper.selectInternalWitnessPlanByIdForUpdate(planId);
        if (plan == null)
        {
            throw new ServiceException("Internal witness plan does not exist");
        }
        return plan;
    }

    private void requireStatus(SfInternalWitnessPlan plan, SfInternalWitnessPlanStatus status)
    {
        if (!Objects.equals(plan.getPlanStatus(), status.getCode()))
        {
            throw new ServiceException("Current internal witness plan status cannot perform this action");
        }
    }

    /**
     * 使用加锁后的数据库状态校验普通编辑，避免旧页面或伪造请求绕过通知单生成后的只读边界。
     */
    private void requireEditableForUpdate(SfInternalWitnessPlan plan)
    {
        SfInternalWitnessPlanStatus status = SfInternalWitnessPlanStatus.fromCode(
                plan == null ? null : plan.getPlanStatus());
        if (status == null)
        {
            throw new ServiceException("厂内见证计划状态异常，不能直接编辑");
        }
        switch (status)
        {
            case TO_ISSUE, ISSUED_CONFIRMING, NOTICE_READY:
                return;
            case WAIT_EXECUTION, EXECUTING:
                throw new ServiceException("厂内见证计划已发起见证通知单，不能直接编辑");
            case EXECUTION_DONE, CANCELLED:
                throw new ServiceException("厂内见证计划已终态，不能直接编辑");
            default:
                throw new ServiceException("厂内见证计划状态异常，不能直接编辑");
        }
    }

    /** 驳回、回退、撤回按当前人工节点配置展示，厂内计划只允许在待确认和待发通知单阶段执行。 */
    private void requireNodeActionStatus(SfInternalWitnessPlan plan)
    {
        Integer status = plan.getPlanStatus();
        if (!Objects.equals(status, SfInternalWitnessPlanStatus.ISSUED_CONFIRMING.getCode())
                && !Objects.equals(status, SfInternalWitnessPlanStatus.NOTICE_READY.getCode()))
        {
            throw new ServiceException("Current internal witness plan status cannot perform this action");
        }
    }

    private SysWorkflowInstance requireWorkflowInstance(SfInternalWitnessPlan plan)
    {
        if (plan.getWorkflowInstanceId() == null)
        {
            throw new ServiceException("Workflow instance does not exist");
        }
        SysWorkflowInstance instance = workflowInstanceService.selectWorkflowInstanceById(plan.getWorkflowInstanceId());
        if (instance == null)
        {
            throw new ServiceException("Workflow instance does not exist");
        }
        return instance;
    }

    private void applyWorkflow(SfInternalWitnessPlan plan, SysWorkflowInstance instance)
    {
        plan.setWorkflowInstanceId(instance.getInstanceId());
        plan.setCurrentNodeCode(instance.getCurrentNodeCode());
        plan.setCurrentNodeName(instance.getCurrentNodeName());
        plan.setCurrentNodeType(instance.getCurrentNodeType());
        plan.setCurrentAssigneeName(instance.getCurrentAssigneeName());
        plan.setPlanStatus(statusByWorkflow(instance));
    }

    private void updateWorkflowState(SfInternalWitnessPlan plan, String operName)
    {
        updateWorkflowState(plan, operName, false);
    }

    private void updateWorkflowState(SfInternalWitnessPlan plan, String operName, boolean writeWitnessDate)
    {
        SfInternalWitnessPlan state = new SfInternalWitnessPlan();
        state.setPlanId(plan.getPlanId());
        state.setWorkflowInstanceId(plan.getWorkflowInstanceId());
        state.setPlanStatus(plan.getPlanStatus());
        state.setUpdateBy(operName);
        if (writeWitnessDate)
        {
            state.setPlannedWitnessDate(plan.getPlannedWitnessDate());
            state.setNoticeDate(plan.getNoticeDate());
        }
        if (internalWitnessPlanMapper.updateWorkflowState(state) <= 0)
        {
            throw new ServiceException("厂内见证计划流程状态写回失败");
        }
    }

    private int statusByWorkflow(SysWorkflowInstance instance)
    {
        if (Integer.valueOf(WorkflowInstanceStatus.COMPLETED.getCode()).equals(instance.getInstanceStatus()))
        {
            // 建通知单只代表通知流程已发起，现场执行完成由见证通知审核关闭回写。
            return SfInternalWitnessPlanStatus.WAIT_EXECUTION.getCode();
        }
        int index = instance.getCurrentNodeIndex() == null ? NODE_ISSUE : instance.getCurrentNodeIndex();
        if (index <= NODE_ISSUE)
        {
            return SfInternalWitnessPlanStatus.TO_ISSUE.getCode();
        }
        if (index == NODE_CONFIRM)
        {
            return SfInternalWitnessPlanStatus.ISSUED_CONFIRMING.getCode();
        }
        return SfInternalWitnessPlanStatus.NOTICE_READY.getCode();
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

    private void enrichWorkflowSummary(SfInternalWitnessPlan plan, Long userId)
    {
        if (plan == null)
        {
            return;
        }
        SysWorkflowInstance activeInstance = null;
        try
        {
            if (plan.getWorkflowInstanceId() == null)
            {
                JSONArray nodes = readEnabledNodes();
                plan.setWorkflowNodes(workflowNodes(nodes));
                enrichWorkflowButtons(plan, nodes, NODE_ISSUE);
                enrichIssueAssignees(plan, nodes);
            }
            else
            {
                SysWorkflowInstance instance = workflowInstanceService.selectWorkflowInstanceById(plan.getWorkflowInstanceId());
                activeInstance = instance;
                if (instance != null)
                {
                    if (Integer.valueOf(WorkflowInstanceStatus.CANCELLED.getCode()).equals(instance.getInstanceStatus()))
                    {
                        JSONArray nodes = readEnabledNodes();
                        plan.setPlanStatus(SfInternalWitnessPlanStatus.TO_ISSUE.getCode());
                        plan.setWorkflowNodes(workflowNodes(nodes));
                        enrichWorkflowButtons(plan, nodes, NODE_ISSUE);
                        enrichIssueAssignees(plan, nodes);
                    }
                    else
                    {
                        applyWorkflow(plan, instance);
                        JSONArray nodes = readNodes(instance.getConfigSnapshot());
                        plan.setWorkflowNodes(workflowNodes(nodes));
                        int nodeIndex = instance.getCurrentNodeIndex() == null ? NODE_ISSUE : instance.getCurrentNodeIndex();
                        enrichWorkflowButtons(plan, nodes, nodeIndex);
                        if (Objects.equals(plan.getPlanStatus(), SfInternalWitnessPlanStatus.TO_ISSUE.getCode()))
                        {
                            enrichIssueAssignees(plan, nodes);
                        }
                        enrichCurrentTasks(plan, instance);
                    }
                }
                else if (Objects.equals(plan.getPlanStatus(), SfInternalWitnessPlanStatus.TO_ISSUE.getCode()))
                {
                    JSONArray nodes = readEnabledNodes();
                    plan.setWorkflowNodes(workflowNodes(nodes));
                    enrichWorkflowButtons(plan, nodes, NODE_ISSUE);
                    enrichIssueAssignees(plan, nodes);
                }
            }
            plan.setCanOperate(canOperate(plan, userId));
            plan.setCanReject(canReject(plan, userId));
            plan.setCanWithdraw(canWithdraw(plan, activeInstance, userId));
        }
        catch (ServiceException ignored)
        {
            plan.setCanOperate(false);
            plan.setCanReject(false);
            plan.setCanWithdraw(false);
        }
    }

    /** Exposes the one allowed withdraw actor for list rows without granting full node-operation rights. */
    private void enrichWithdrawPermission(SfInternalWitnessPlan plan, Long userId)
    {
        if (plan == null || plan.getWorkflowInstanceId() == null)
        {
            if (plan != null)
            {
                plan.setCanWithdraw(false);
            }
            return;
        }
        try
        {
            SysWorkflowInstance instance = workflowInstanceService.selectWorkflowInstanceById(plan.getWorkflowInstanceId());
            plan.setCanWithdraw(canWithdraw(plan, instance, userId));
        }
        catch (ServiceException ignored)
        {
            plan.setCanWithdraw(false);
        }
    }

    /**
     * 待下达状态无论是否已有流程实例，都需要回填弹窗里的工区质量员候选和默认通知人。
     */
    private void enrichIssueAssignees(SfInternalWitnessPlan plan, JSONArray nodes)
    {
        List<SfWorkAreaStaffUser> workAreaUsers = issueWorkAreaUsers(plan);
        List<Long> defaultIds = defaultIssueAssigneeIds(plan, nodes, workAreaUsers);
        plan.setDefaultIssueAssigneeUserIds(defaultIds);
        plan.setIssueAssigneeOptions(assigneeOptions(workAreaUsers, defaultIds));
    }

    private JSONArray readEnabledNodes()
    {
        return readNodes(workflowInstanceService.ensureEnabledWorkflowSnapshot(FORM_KEY, null).getConfigSnapshot());
    }

    private JSONArray readEnabledNodesOrEmpty()
    {
        try
        {
            return readEnabledNodes();
        }
        catch (ServiceException ignored)
        {
            return new JSONArray();
        }
    }

    private JSONArray readNodes(String configJson)
    {
        if (StringUtils.isBlank(configJson))
        {
            return new JSONArray();
        }
        JSONObject root = JSON.parseObject(configJson);
        JSONArray nodes = root == null ? null : root.getJSONArray("nodes");
        return nodes == null ? new JSONArray() : nodes;
    }

    private JSONArray workflowNodes(JSONArray nodes)
    {
        JSONArray result = new JSONArray();
        for (int i = 0; i < nodes.size(); i++)
        {
            JSONObject node = nodes.getJSONObject(i);
            JSONObject item = new JSONObject();
            item.put("nodeIndex", i);
            item.put("nodeCode", nodeCode(node, i));
            item.put("name", StringUtils.defaultString(node.getString("name")));
            item.put("nodeName", StringUtils.defaultString(node.getString("name")));
            item.put("type", WorkflowNodeType.fromValue(node.get("type")).getCode());
            item.put("nodeType", WorkflowNodeType.fromValue(node.get("type")).getCode());
            item.put("role", StringUtils.defaultString(node.getString("role")));
            item.put("stage", i + 1);
            item.put("actions", node.getJSONArray("actions"));
            item.put("submitButtonText", node.getString("submitButtonText"));
            item.put("allowReject", Boolean.TRUE.equals(node.getBoolean("allowReject")));
            item.put("rollbackRule", node.get("rollbackRule"));
            result.add(item);
        }
        return result;
    }

    private void enrichWorkflowButtons(SfInternalWitnessPlan plan, JSONArray nodes, int nodeIndex)
    {
        if (nodeIndex < 0 || nodeIndex >= nodes.size())
        {
            plan.setCanReject(false);
            plan.setSubmitButtonText("Submit");
            return;
        }
        JSONObject node = nodes.getJSONObject(nodeIndex);
        plan.setCurrentNodeCode(nodeCode(node, nodeIndex));
        plan.setCurrentNodeName(StringUtils.defaultIfEmpty(plan.getCurrentNodeName(), node.getString("name")));
        WorkflowNodeType nodeType = WorkflowNodeType.fromValue(node.get("type"));
        plan.setCurrentNodeType(nodeType.getCode());
        // 结束节点按流程配置不保存 signMode，也不展示退回/提交类动作。
        if (WorkflowNodeType.END == nodeType)
        {
            plan.setCanReject(false);
            plan.setSubmitButtonText("Submit");
            return;
        }
        plan.setSignMode(WorkflowSignMode.fromCode(node.getInteger("signMode")).getCode());
        plan.setCanReject(Boolean.TRUE.equals(node.getBoolean("allowReject")));
        String text = StringUtils.trimToEmpty(node.getString("submitButtonText"));
        plan.setSubmitButtonText(StringUtils.isBlank(text) ? "Submit" : text);
    }

    private void enrichCurrentTasks(SfInternalWitnessPlan plan, SysWorkflowInstance instance)
    {
        List<Long> pendingIds = new ArrayList<>();
        int completed = 0;
        int total = 0;
        List<SysWorkflowTask> tasks = workflowInstanceService.selectWorkflowTaskHistory(instance.getInstanceId());
        if (tasks != null)
        {
            for (SysWorkflowTask task : tasks)
            {
                if (!Objects.equals(task.getNodeRound(), instance.getCurrentNodeRound())
                        || !Objects.equals(task.getRecordType(), TASK_RECORD_TYPE)
                        || WorkflowAction.TRANSFER.getCode().equals(task.getActionCode()))
                {
                    continue;
                }
                total++;
                if (Objects.equals(task.getTaskStatus(), TASK_STATUS_DONE))
                {
                    completed++;
                }
                else if (Objects.equals(task.getTaskStatus(), TASK_STATUS_PENDING)
                        && task.getAssigneeUserId() != null)
                {
                    pendingIds.add(task.getAssigneeUserId());
                }
            }
        }
        plan.setCurrentAssigneeIds(pendingIds);
        plan.setCompletedAssigneeCount(completed);
        plan.setTotalAssigneeCount(total);
    }

    private boolean canOperate(SfInternalWitnessPlan plan, Long userId)
    {
        if (userId == null)
        {
            return false;
        }
        if (Objects.equals(plan.getPlanStatus(), SfInternalWitnessPlanStatus.TO_ISSUE.getCode()))
        {
            SysWorkflowInstance instance = plan.getWorkflowInstanceId() == null ? null
                    : workflowInstanceService.selectWorkflowInstanceById(plan.getWorkflowInstanceId());
            if (hasCurrentPendingWorkflowTasks(instance))
            {
                return workflowInstanceService.isCurrentAssignee(FORM_KEY, instance.getInstanceId(), userId);
            }
            return canCreateIssue(userId);
        }
        return workflowInstanceService.isCurrentAssignee(FORM_KEY, plan.getWorkflowInstanceId(), userId);
    }

    private boolean canCreateIssue(Long userId)
    {
        return userId != null && workflowInstanceService.isFirstNodeAssignee(FORM_KEY, userId);
    }

    private void requireCanIssue(SysWorkflowInstance instance, Long userId, boolean hasDraftSubmitPermission)
    {
        if (userId == null)
        {
            throw new ServiceException("当前用户没有办理人权限，不能下达");
        }
        if (hasCurrentPendingWorkflowTasks(instance))
        {
            // 撤回回到首节点后已有真实待办，必须按实例当前轮次办理人判断，不能再按最新流程配置重算。
            if (!workflowInstanceService.isCurrentAssignee(FORM_KEY, instance.getInstanceId(), userId))
            {
                throw new ServiceException("当前用户没有办理人权限，不能下达");
            }
            return;
        }
        // 首次下达没有真实首节点待办：有配置办理人认配置，无办理人才认新增/编辑菜单兜底。
        if (workflowInstanceService.hasFirstNodeAssignees(FORM_KEY))
        {
            if (!workflowInstanceService.isFirstNodeAssignee(FORM_KEY, userId))
            {
                throw new ServiceException("当前用户没有办理人权限，不能下达");
            }
            return;
        }
        if (!hasDraftSubmitPermission)
        {
            throw new ServiceException("当前用户没有办理人权限，不能下达");
        }
    }

    private boolean hasCurrentPendingWorkflowTasks(SysWorkflowInstance instance)
    {
        if (instance == null || instance.getInstanceId() == null || instance.getCurrentNodeRound() == null)
        {
            return false;
        }
        List<SysWorkflowTask> tasks = workflowInstanceService.selectWorkflowTaskHistory(instance.getInstanceId());
        if (tasks == null)
        {
            return false;
        }
        for (SysWorkflowTask task : tasks)
        {
            if (Objects.equals(task.getNodeRound(), instance.getCurrentNodeRound())
                    && Objects.equals(task.getRecordType(), TASK_RECORD_TYPE)
                    && Objects.equals(task.getTaskStatus(), TASK_STATUS_PENDING))
            {
                return true;
            }
        }
        return false;
    }

    private boolean firstNodeHasAssignees(JSONArray nodes)
    {
        return nodes != null && !nodes.isEmpty() && hasAssignees(nodes.getJSONObject(NODE_ISSUE));
    }

    private boolean hasAssignees(JSONObject node)
    {
        JSONArray assignees = node == null ? null : node.getJSONArray("assignees");
        return assignees != null && !assignees.isEmpty();
    }

    private void requireIssueNextNodePendingTasks(SysWorkflowInstance instance)
    {
        // 下达完成后必须已经为“待确认”等非结束节点生成办理待办，否则业务状态不能先行推进。
        if (instance == null || instance.getInstanceId() == null || instance.getCurrentNodeRound() == null
                || Integer.valueOf(WorkflowInstanceStatus.COMPLETED.getCode()).equals(instance.getInstanceStatus()))
        {
            return;
        }
        List<SysWorkflowTask> tasks = workflowTaskMapper.selectPendingWorkflowTasks(instance.getInstanceId(),
                instance.getCurrentNodeRound(), TASK_RECORD_TYPE, TASK_STATUS_PENDING);
        if (tasks == null || tasks.isEmpty())
        {
            throw new ServiceException("厂内见证计划下达后未生成「" + instance.getCurrentNodeName()
                    + "」办理待办，请检查该节点办理人配置");
        }
    }

    private void requireCurrentNodeHasAssignees(SysWorkflowInstance instance, Long userId)
    {
        // 已启动后的确认、退回和建通知单不能再用菜单权限补位。
        JSONArray nodes = readNodes(instance.getConfigSnapshot());
        int index = instance.getCurrentNodeIndex() == null ? 0 : instance.getCurrentNodeIndex();
        boolean canOperate = workflowInstanceService.isCurrentAssignee(FORM_KEY, instance.getInstanceId(), userId);
        if (index >= 0 && index < nodes.size() && !hasAssignees(nodes.getJSONObject(index)) && !canOperate)
        {
            throw new ServiceException("当前流程节点未配置办理人，不能提交");
        }
        if (!canOperate)
        {
            throw new ServiceException("当前用户没有办理人权限，不能提交");
        }
    }

    private boolean canReject(SfInternalWitnessPlan plan, Long userId)
    {
        return Boolean.TRUE.equals(plan.getCanReject()) && plan.getWorkflowInstanceId() != null && canOperate(plan, userId);
    }

    private boolean canWithdraw(SfInternalWitnessPlan plan, SysWorkflowInstance instance, Long userId)
    {
        return plan != null && instance != null
                && workflowInstanceService.canWithdrawWorkflowInstance(instance.getInstanceId(), userId);
    }

    private List<Long> defaultIssueAssigneeIds(SfInternalWitnessPlan plan, JSONArray nodes)
    {
        return defaultIssueAssigneeIds(plan, nodes, issueWorkAreaUsers(plan));
    }

    /**
     * 查询下达通知可选质量员远程候选。
     * 输入：工区、搜索词、当前已选用户和分页参数。
     * 输出：当前工区配置人员中的分页候选项。
     * 约束：仅改变下拉加载方式，不扩大下达通知可选人员范围。
     */
    @Override
    public List<Map<String, Object>> selectIssueAssigneeOptions(String workArea, String keyword, String selectedValue,
            Integer pageNum, Integer pageSize)
    {
        String normalizedWorkArea = StringUtils.trimToEmpty(workArea);
        if (StringUtils.isBlank(normalizedWorkArea))
        {
            return List.of();
        }
        SfInternalWitnessPlan plan = new SfInternalWitnessPlan();
        plan.setWorkAreaValue(normalizedWorkArea);
        List<Long> selectedIds = OptionSearchUtils.parseIds(selectedValue);
        String normalizedKeyword = OptionSearchUtils.normalizeKeyword(keyword);
        List<SfWorkAreaStaffUser> candidates = new ArrayList<>();
        Map<Long, SfWorkAreaStaffUser> seen = new LinkedHashMap<>();
        for (SfWorkAreaStaffUser user : issueWorkAreaUsers(plan))
        {
            Long userId = user.getUserId();
            if (userId == null || seen.containsKey(userId))
            {
                continue;
            }
            if (selectedIds.contains(userId) || matchesIssueAssigneeKeyword(user, normalizedKeyword))
            {
                seen.put(userId, user);
                candidates.add(user);
            }
        }
        candidates.sort((left, right) -> {
            int selectedCompare = Boolean.compare(!selectedIds.contains(left.getUserId()),
                    !selectedIds.contains(right.getUserId()));
            if (selectedCompare != 0)
            {
                return selectedCompare;
            }
            int rankCompare = Integer.compare(issueAssigneeRank(left, normalizedKeyword),
                    issueAssigneeRank(right, normalizedKeyword));
            if (rankCompare != 0)
            {
                return rankCompare;
            }
            return Long.compare(left.getUserId(), right.getUserId());
        });
        int size = OptionSearchUtils.normalizePageSize(pageSize);
        long offset = OptionSearchUtils.pageOffset(pageNum, pageSize);
        int from = offset >= candidates.size() ? candidates.size() : (int) offset;
        int to = Math.min(from + size, candidates.size());
        return candidates.subList(from, to).stream().map(this::toIssueAssigneeOption).toList();
    }

    private boolean matchesIssueAssigneeKeyword(SfWorkAreaStaffUser user, String keyword)
    {
        if (StringUtils.isBlank(keyword))
        {
            return true;
        }
        return optionText(user.getNickName()).contains(keyword) || optionText(user.getUserName()).contains(keyword)
                || optionText(user.getDeptName()).contains(keyword);
    }

    private int issueAssigneeRank(SfWorkAreaStaffUser user, String keyword)
    {
        if (StringUtils.isBlank(keyword))
        {
            return 0;
        }
        for (String text : List.of(optionText(user.getNickName()), optionText(user.getUserName())))
        {
            if (keyword.equals(text))
            {
                return 0;
            }
            if (text.startsWith(keyword))
            {
                return 1;
            }
        }
        return 2;
    }

    private String optionText(String value)
    {
        return StringUtils.trimToEmpty(value);
    }

    private Map<String, Object> toIssueAssigneeOption(SfWorkAreaStaffUser user)
    {
        Map<String, Object> option = new LinkedHashMap<>();
        Long userId = user.getUserId();
        option.put("value", userId);
        option.put("label", firstNotBlank(user.getNickName(), user.getUserName(), String.valueOf(userId)));
        return option;
    }

    private List<Long> defaultIssueAssigneeIds(SfInternalWitnessPlan plan, JSONArray nodes,
            List<SfWorkAreaStaffUser> workAreaUsers)
    {
        if (nodes == null || nodes.size() <= NODE_CONFIRM)
        {
            return List.of();
        }
        List<Long> allWorkAreaIds = workAreaUserIds(workAreaUsers);
        if (allWorkAreaIds.isEmpty())
        {
            return List.of();
        }
        JSONObject node = nodes.getJSONObject(NODE_CONFIRM);
        JSONArray rules = node.getJSONArray("operatorRules");
        String workArea = StringUtils.trimToEmpty(plan.getWorkAreaValue());
        if (rules != null && StringUtils.isNotBlank(workArea))
        {
            for (int i = 0; i < rules.size(); i++)
            {
                JSONObject rule = rules.getJSONObject(i);
                if (workArea.equals(StringUtils.trimToEmpty(rule.getString("scope"))))
                {
                    List<Long> matchedIds = matchIssueDefaultIds(rule, workAreaUsers, allWorkAreaIds);
                    if (!matchedIds.isEmpty())
                    {
                        return matchedIds;
                    }
                    return allWorkAreaIds;
                }
            }
        }
        return allWorkAreaIds;
    }

    private List<Long> matchIssueDefaultIds(JSONObject rule, List<SfWorkAreaStaffUser> workAreaUsers,
            List<Long> allWorkAreaIds)
    {
        List<Long> result = new ArrayList<>();
        for (Long userId : toLongList(rule.getJSONArray("staffIds")))
        {
            if (allWorkAreaIds.contains(userId) && !result.contains(userId))
            {
                result.add(userId);
            }
        }
        JSONArray names = rule.getJSONArray("staff");
        if (names != null)
        {
            for (int i = 0; i < names.size(); i++)
            {
                String name = StringUtils.trimToEmpty(names.getString(i));
                for (SfWorkAreaStaffUser user : workAreaUsers)
                {
                    if (sameUserName(name, user) && user.getUserId() != null && !result.contains(user.getUserId()))
                    {
                        result.add(user.getUserId());
                    }
                }
            }
        }
        return result;
    }

    private boolean sameUserName(String name, SfWorkAreaStaffUser user)
    {
        return StringUtils.isNotBlank(name)
                && (name.equals(StringUtils.trimToEmpty(user.getNickName()))
                        || name.equals(StringUtils.trimToEmpty(user.getUserName())));
    }

    private JSONArray assigneeOptions(List<SfWorkAreaStaffUser> users)
    {
        return assigneeOptions(users, List.of());
    }

    private JSONArray assigneeOptions(List<SfWorkAreaStaffUser> users, List<Long> allowedIds)
    {
        JSONArray options = new JSONArray();
        for (SfWorkAreaStaffUser user : users)
        {
            Long userId = user.getUserId();
            if (userId == null)
            {
                continue;
            }
            if (allowedIds != null && !allowedIds.isEmpty() && !allowedIds.contains(userId))
            {
                continue;
            }
            JSONObject option = new JSONObject();
            option.put("value", userId);
            option.put("label", firstNotBlank(user.getNickName(), user.getUserName(),
                    String.valueOf(userId)));
            options.add(option);
        }
        return options;
    }

    /** 下达通知写入通知型任务，不参与当前节点办理人匹配和会签/或签流转。 */
    private void createIssueNoticeTasks(SysWorkflowInstance instance, List<Long> noticeUserIds,
            List<SfWorkAreaStaffUser> workAreaUsers)
    {
        if (instance == null || noticeUserIds == null || noticeUserIds.isEmpty())
        {
            return;
        }
        Map<Long, SfWorkAreaStaffUser> usersById = new LinkedHashMap<>();
        for (SfWorkAreaStaffUser user : workAreaUsers)
        {
            if (user.getUserId() != null)
            {
                usersById.put(user.getUserId(), user);
            }
        }
        List<SysWorkflowTask> tasks = new ArrayList<>();
        for (Long userId : noticeUserIds)
        {
            SfWorkAreaStaffUser user = usersById.get(userId);
            if (user == null)
            {
                continue;
            }
            SysWorkflowTask task = new SysWorkflowTask();
            task.setInstanceId(instance.getInstanceId());
            task.setRecordType(NOTICE_RECORD_TYPE);
            task.setNodeRound(instance.getCurrentNodeRound());
            task.setNodeIndex(instance.getCurrentNodeIndex());
            task.setNodeCode(instance.getCurrentNodeCode());
            task.setNodeName(instance.getCurrentNodeName());
            task.setSignMode(WorkflowSignMode.OR_SIGN.getCode());
            task.setAssigneeUserId(userId);
            task.setAssigneeUserName(firstNotBlank(user.getNickName(), user.getUserName(), String.valueOf(userId)));
            task.setTaskStatus(TASK_STATUS_PENDING);
            task.setActionCode("issueNotice");
            task.setFormKey(instance.getFormKey());
            task.setRemark("下达通知");
            task.setDelFlag("0");
            tasks.add(task);
        }
        if (!tasks.isEmpty())
        {
            workflowTaskMapper.insertWorkflowTasks(tasks);
        }
    }

    private List<SfWorkAreaStaffUser> issueWorkAreaUsers(SfInternalWitnessPlan plan)
    {
        if (plan == null || StringUtils.isBlank(plan.getWorkAreaValue()))
        {
            return List.of();
        }
        SfWorkAreaStaff config = workAreaStaffMapper.selectWorkAreaStaffByWorkArea(StringUtils.trimToEmpty(plan.getWorkAreaValue()));
        if (config == null || !"0".equals(config.getStatus()) || config.getConfigId() == null)
        {
            return List.of();
        }
        return workAreaStaffMapper.selectWorkAreaStaffUsersByConfigId(config.getConfigId());
    }

    private List<Long> workAreaUserIds(List<SfWorkAreaStaffUser> users)
    {
        List<Long> values = new ArrayList<>();
        if (users == null)
        {
            return values;
        }
        for (SfWorkAreaStaffUser user : users)
        {
            Long userId = user.getUserId();
            if (userId != null && !values.contains(userId))
            {
                values.add(userId);
            }
        }
        return values;
    }

    private List<Long> toLongList(JSONArray values)
    {
        List<Long> result = new ArrayList<>();
        if (values == null)
        {
            return result;
        }
        for (int i = 0; i < values.size(); i++)
        {
            Long value = values.getLong(i);
            if (value != null && !result.contains(value))
            {
                result.add(value);
            }
        }
        return result;
    }

    private List<Long> normalizeIds(List<Long> values)
    {
        List<Long> result = new ArrayList<>();
        if (values == null)
        {
            return result;
        }
        for (Long value : values)
        {
            if (value != null && !result.contains(value))
            {
                result.add(value);
            }
        }
        return result;
    }

    private List<Long> issueNoticeUserIds(SfInternalWitnessPlan request)
    {
        // 新契约明确下达弹窗选择的是通知接收人；旧字段只作为历史调用兼容，不参与流程办理人解析。
        List<Long> noticeIds = normalizeIds(request.getNoticeUserIds());
        return noticeIds.isEmpty() ? normalizeIds(request.getNextAssigneeUserIds()) : noticeIds;
    }

    private String nodeCode(JSONObject node, int index)
    {
        return StringUtils.defaultIfEmpty(StringUtils.trimToEmpty(node.getString("code")), "NODE_" + (index + 1));
    }

    private String firstNotBlank(String... values)
    {
        for (String value : values)
        {
            if (StringUtils.isNotBlank(value))
            {
                return value;
            }
        }
        return "";
    }

    private List<Map<String, Object>> dictOptions(String dictType, boolean digital)
    {
        List<Map<String, Object>> options = new ArrayList<>();
        for (SfDictData data : dictDataService.selectDictDataByDictType(dictType))
        {
            Object value = digital ? parseDigitalDictValue(data.getDictValue()) : data.getDictValue();
            if (value == null)
            {
                // 兼容历史文本字典值，数字字段展示只返回可落库的编码选项。
                continue;
            }
            Map<String, Object> option = option(data.getDictLabel(), value);
            option.put("listClass", data.getListClass());
            options.add(option);
        }
        return options;
    }

    private Integer parseDigitalDictValue(String value)
    {
        try
        {
            return Integer.valueOf(value);
        }
        catch (NumberFormatException e)
        {
            return null;
        }
    }

    private Map<String, String> dictLabelMap(String dictType)
    {
        return dictLabelMap(dictDataService.selectDictDataByDictType(dictType));
    }

    private Map<String, String> dictLabelMap(List<SfDictData> dictRows)
    {
        Map<String, String> labels = new LinkedHashMap<>();
        for (SfDictData data : dictRows == null ? List.<SfDictData>of() : dictRows)
        {
            if (data != null)
            {
                labels.put(data.getDictValue(), data.getDictLabel());
            }
        }
        return labels;
    }

    /** 一次加载列表展示所需的工区、工序和见证点字典。 */
    private PlanDictionaryContext loadPlanDictionaryContext()
    {
        return new PlanDictionaryContext(
            safeDictRows(dictDataService.selectDictDataByDictType(WORK_AREA_DICT)),
            safeDictRows(dictDataService.selectDictDataByDictType(PLAN_PROCESS_DICT)),
            safeDictRows(dictDataService.selectDictDataByDictType(WITNESS_POINT_DICT)));
    }

    private List<SfDictData> safeDictRows(List<SfDictData> dictRows)
    {
        return dictRows == null ? List.of() : dictRows;
    }

    /** 将用户输入同时匹配字典存储值和展示名称；空关键词用 null 表示不追加 SQL 过滤。 */
    private List<String> matchingDictValues(Map<String, String> labels, String keyword)
    {
        String normalizedKeyword = OptionSearchUtils.normalizeKeyword(keyword);
        if (StringUtils.isBlank(normalizedKeyword))
        {
            return null;
        }
        return labels.entrySet().stream()
                .filter(entry -> OptionSearchUtils.normalizeKeyword(entry.getKey()).contains(normalizedKeyword)
                        || OptionSearchUtils.normalizeKeyword(entry.getValue()).contains(normalizedKeyword))
                .map(Map.Entry::getKey).toList();
    }

    private String dictLabel(Map<String, String> labels, String value)
    {
        return labels.getOrDefault(value, value);
    }

    private Map<String, Object> option(Object label, Object value)
    {
        Map<String, Object> option = new LinkedHashMap<>();
        option.put("label", label);
        option.put("value", value);
        return option;
    }

    /** 厂内见证计划工区下拉需要同时覆盖有效字典和模板快照，保证历史/模板值能回显。 */
    private void appendWorkAreaOption(List<Map<String, Object>> options, Set<String> values, String value, String label)
    {
        if (StringUtils.isBlank(value) || !values.add(value))
        {
            return;
        }
        String name = firstNotBlank(label, value);
        Map<String, Object> option = option(name, value);
        option.put("workAreaValue", value);
        option.put("workAreaName", name);
        option.put("workAreaLabel", name);
        options.add(option);
    }

    private void fillOwner(Map<String, Object> option, String createBy)
    {
        if (StringUtils.isBlank(createBy))
        {
            option.put("ownerName", "");
            return;
        }
        SysUser user = sysUserMapper.selectUserByUserName(createBy);
        if (user == null)
        {
            option.put("ownerName", createBy);
            return;
        }
        option.put("ownerUserId", user.getUserId());
        option.put("ownerName", firstNotBlank(user.getNickName(), user.getUserName(), createBy));
    }

    private int insertSourcePlans(List<SfInternalWitnessPlan> plans, String operName, int sourceType)
    {
        if (plans == null || plans.isEmpty())
        {
            throw new ServiceException("请选择要创建的见证点");
        }
        int rows = 0;
        // 缓存同工号查询结果；null 也是有效的“未取到协议状态”结果。
        Map<String, Integer> planBasisByJobNo = new LinkedHashMap<>();
        Map<String, String> ownerNameByJobNo = new LinkedHashMap<>();
        for (SfInternalWitnessPlan plan : plans)
        {
            plan.setSourceType(sourceType);
            if (sourceType != SfInternalWitnessPlanSourceType.DISPATCH_PLAN.getCode()
                    && sourceType != SfInternalWitnessPlanSourceType.NUCLEAR_PLAN.getCode())
            {
                resetSourceTemplateRelation(plan);
            }
            plan.setPlanBasis(selectAgreementStatusByJobNo(plan.getJobNo(), planBasisByJobNo));
            fillAgreementOwnerName(plan, ownerNameByJobNo);
            rows += insertInternalWitnessPlan(plan, operName);
        }
        return rows;
    }

    /**
     * 非调度来源只保留来源快照，模板关联后续编辑再配置。
     */
    private void resetSourceTemplateRelation(SfInternalWitnessPlan plan)
    {
        plan.setTemplateId(null);
        plan.setMatchStatus(SfInternalWitnessMatchStatus.UNMATCHED.getCode());
    }

    private Integer selectAgreementStatusByJobNo(String jobNo, Map<String, Integer> cache)
    {
        String trimmedJobNo = StringUtils.trimToEmpty(jobNo);
        if (StringUtils.isBlank(trimmedJobNo))
        {
            return null;
        }
        if (!cache.containsKey(trimmedJobNo))
        {
            cache.put(trimmedJobNo, supervisionAgreementMapper.selectAgreementStatusByJobNo(trimmedJobNo));
        }
        return cache.get(trimmedJobNo);
    }

    /** 来源创建未带负责人时，按工号补监造协议台账负责人快照。 */
    private void fillAgreementOwnerName(SfInternalWitnessPlan plan, Map<String, String> cache)
    {
        if (plan == null || StringUtils.isNotBlank(plan.getOwnerName()))
        {
            return;
        }
        String trimmedJobNo = StringUtils.trimToEmpty(plan.getJobNo());
        if (StringUtils.isBlank(trimmedJobNo))
        {
            return;
        }
        if (!cache.containsKey(trimmedJobNo))
        {
            cache.put(trimmedJobNo, internalWitnessPlanMapper.selectAgreementOwnerNameByJobNo(trimmedJobNo));
        }
        plan.setOwnerName(StringUtils.trimToEmpty(cache.get(trimmedJobNo)));
    }

    /** 新引用与升版锁定同一来源行，避免校验后才被升版的竞态；已有引用不走此入口。 */
    private void requireAvailableNuclearSource(Long sourcePlanId, boolean lock)
    {
        SfNuclearQualityPlan source = sourcePlanId == null ? null : lock
                ? nuclearQualityPlanMapper.selectNuclearQualityPlanByIdForUpdate(sourcePlanId)
                : nuclearQualityPlanMapper.selectNuclearQualityPlanById(sourcePlanId);
        if (source == null || !source.getCanUpgrade())
            throw new ServiceException("请选择已完成审批的最新版核电质量计划");
    }

    private void prepareForSave(SfInternalWitnessPlan plan, String operName, boolean insert)
    {
        if (plan == null)
        {
            throw new ServiceException("厂内见证计划数据不能为空");
        }
        if (plan.getSourceType() == null)
        {
            plan.setSourceType(SfInternalWitnessPlanSourceType.MANUAL.getCode());
        }
        if (SfInternalWitnessPlanSourceType.fromCode(plan.getSourceType()) == null)
        {
            throw new ServiceException("来源类型只能为0、1或2");
        }
        trimSnapshot(plan);
        ensurePlanDictionarySnapshots(plan,
                Objects.equals(plan.getSourceType(), SfInternalWitnessPlanSourceType.NUCLEAR_PLAN.getCode()));
        if (StringUtils.isBlank(plan.getJobNo()))
        {
            throw new ServiceException("工号不能为空");
        }
        boolean nuclearSource = Objects.equals(plan.getSourceType(), SfInternalWitnessPlanSourceType.NUCLEAR_PLAN.getCode());
        if (insert && nuclearSource)
        {
            applyNuclearTemplateWitnessPoint(plan);
            plan.setMatchStatus(StringUtils.isBlank(plan.getWitnessPointValue())
                    ? SfInternalWitnessMatchStatus.UNMATCHED.getCode() : SfInternalWitnessMatchStatus.MATCHED.getCode());
        }
        if (StringUtils.isBlank(plan.getWitnessPointValue())
                && (!insert || plan.getSourceType() == SfInternalWitnessPlanSourceType.MANUAL.getCode()))
        {
            throw new ServiceException("见证点不能为空");
        }
        if (plan.getPlanStatus() == null)
        {
            plan.setPlanStatus(SfInternalWitnessPlanStatus.TO_ISSUE.getCode());
        }
        if (plan.getMatchStatus() == null)
        {
            plan.setMatchStatus(plan.getSourceType() == SfInternalWitnessPlanSourceType.MANUAL.getCode()
                    ? SfInternalWitnessMatchStatus.MANUAL.getCode() : SfInternalWitnessMatchStatus.MATCHED.getCode());
        }
        plan.setNoticeDays(plan.getNoticeDays() == null ? 0 : plan.getNoticeDays());
        plan.setNoticeDate(calculateNoticeDate(plan.getPlannedWitnessDate(), plan.getNoticeDays()));
        plan.setIsAb(plan.getIsAb() == null ? 0 : plan.getIsAb());
        plan.setMatchOffset(plan.getMatchOffset() == null ? 0 : plan.getMatchOffset());
        plan.setOnlineFlowFlag(plan.getOnlineFlowFlag() == null ? 1 : plan.getOnlineFlowFlag());
        plan.setActiveKey(buildActiveKey(plan));
        if (insert)
        {
            plan.setCreateBy(operName);
        }
        else
        {
            plan.setUpdateBy(operName);
        }
    }

    private void trimSnapshot(SfInternalWitnessPlan plan)
    {
        plan.setJobNo(StringUtils.trimToEmpty(plan.getJobNo()));
        plan.setProjectName(StringUtils.trimToEmpty(plan.getProjectName()));
        plan.setComponentName(StringUtils.trimToEmpty(plan.getComponentName()));
        plan.setPlanProcessValue(StringUtils.trimToEmpty(plan.getPlanProcessValue()));
        plan.setPlanProcessName(StringUtils.trimToEmpty(plan.getPlanProcessName()));
        plan.setWitnessPointValue(StringUtils.trimToEmpty(plan.getWitnessPointValue()));
        plan.setWitnessPointName(StringUtils.trimToEmpty(plan.getWitnessPointName()));
        plan.setWitnessPointType(normalizeNuclearPointType(firstNotBlank(plan.getWitnessPointType(), plan.getSourcePointType())));
        plan.setOwnerName(StringUtils.trimToEmpty(plan.getOwnerName()));
        plan.setWorkAreaValue(StringUtils.trimToEmpty(plan.getWorkAreaValue()));
        plan.setWorkAreaName(StringUtils.trimToEmpty(plan.getWorkAreaName()));
    }

    private void ensurePlanDictionarySnapshots(SfInternalWitnessPlan plan, boolean strict)
    {
        boolean nuclearSource = Objects.equals(plan.getSourceType(), SfInternalWitnessPlanSourceType.NUCLEAR_PLAN.getCode());
        String workAreaInput = plan.getWorkAreaValue();
        String processInput = plan.getPlanProcessValue();
        String witnessInput = plan.getWitnessPointValue();
        DictSnapshot workArea = resolvePlanSnapshot(WORK_AREA_DICT, workAreaInput,
                plan.getWorkAreaName(), "工区", strict && StringUtils.isNotBlank(workAreaInput));
        applyWorkAreaSnapshot(plan, workArea);
        DictSnapshot process = resolvePlanSnapshot(PLAN_PROCESS_DICT, processInput, plan.getPlanProcessName(), "工序", strict);
        applyPlanProcessSnapshot(plan, process);
        boolean witnessStrict = strict && (!nuclearSource || StringUtils.isNotBlank(witnessInput));
        DictSnapshot witness = resolvePlanSnapshot(WITNESS_POINT_DICT, witnessInput, plan.getWitnessPointName(),
                "见证点", witnessStrict);
        applyWitnessPointSnapshot(plan, witness);
    }

    /** 列表展示使用已经批量加载的字典，不在每行解析时访问数据库。 */
    private void ensurePlanDictionarySnapshots(SfInternalWitnessPlan plan, PlanDictionaryContext dictionaries)
    {
        String workAreaInput = plan.getWorkAreaValue();
        String processInput = plan.getPlanProcessValue();
        String witnessInput = plan.getWitnessPointValue();
        applyWorkAreaSnapshot(plan, resolvePlanSnapshot(workAreaInput, plan.getWorkAreaName(),
            dictionaries.workAreas()));
        applyPlanProcessSnapshot(plan, resolvePlanSnapshot(processInput, plan.getPlanProcessName(),
            dictionaries.planProcesses()));
        applyWitnessPointSnapshot(plan, resolvePlanSnapshot(witnessInput, plan.getWitnessPointName(),
            dictionaries.witnessPoints()));
    }

    private DictSnapshot resolvePlanSnapshot(String input, String snapshotName, List<SfDictData> dictRows)
    {
        String raw = StringUtils.trimToEmpty(input);
        if (StringUtils.isBlank(raw))
        {
            return new DictSnapshot("", StringUtils.trimToEmpty(snapshotName));
        }
        SfDictData matched = findEnabledDictData(dictRows, raw);
        return matched == null
            ? new DictSnapshot(raw, firstNotBlank(snapshotName, raw))
            : new DictSnapshot(StringUtils.trimToEmpty(matched.getDictValue()),
                StringUtils.trimToEmpty(matched.getDictLabel()));
    }

    private DictSnapshot resolvePlanSnapshot(String dictType, String input, String snapshotName, String fieldName,
            boolean strict)
    {
        String raw = StringUtils.trimToEmpty(input);
        if (StringUtils.isBlank(raw))
        {
            if (strict)
            {
                throw new ServiceException(fieldName + "不能为空");
            }
            return new DictSnapshot("", StringUtils.trimToEmpty(snapshotName));
        }
        SfDictData matched = findEnabledDictData(dictType, raw);
        if (matched != null)
        {
            return new DictSnapshot(StringUtils.trimToEmpty(matched.getDictValue()), StringUtils.trimToEmpty(matched.getDictLabel()));
        }
        if (strict)
        {
            throw new ServiceException(fieldName + "[" + raw + "]在数据字典中不存在或已停用");
        }
        return new DictSnapshot(raw, firstNotBlank(snapshotName, raw));
    }

    private SfDictData findEnabledDictData(String dictType, String input)
    {
        return findEnabledDictData(dictDataService.selectDictDataByDictType(dictType), input);
    }

    private SfDictData findEnabledDictData(List<SfDictData> dictRows, String input)
    {
        String raw = StringUtils.trimToEmpty(input);
        if (StringUtils.isBlank(raw))
        {
            return null;
        }
        for (SfDictData data : dictRows == null ? List.<SfDictData>of() : dictRows)
        {
            if (data == null || (data.getStatus() != null && !"0".equals(data.getStatus())))
            {
                continue;
            }
            if (raw.equalsIgnoreCase(StringUtils.trimToEmpty(data.getDictValue())))
            {
                return data;
            }
        }
        for (SfDictData data : dictRows == null ? List.<SfDictData>of() : dictRows)
        {
            if (data == null || (data.getStatus() != null && !"0".equals(data.getStatus())))
            {
                continue;
            }
            String value = StringUtils.trimToEmpty(data.getDictValue());
            String label = StringUtils.trimToEmpty(data.getDictLabel());
            if (raw.equals(label))
            {
                return data;
            }
        }
        return null;
    }

    private String dictName(String dictType, String value)
    {
        SfDictData data = findEnabledDictData(dictType, value);
        return data == null ? "" : StringUtils.trimToEmpty(data.getDictLabel());
    }

    private void applyWorkAreaSnapshot(SfInternalWitnessPlan plan, DictSnapshot snapshot)
    {
        plan.setWorkAreaValue(snapshot.value());
        plan.setWorkAreaName(snapshot.name());
    }

    private void applyPlanProcessSnapshot(SfInternalWitnessPlan plan, DictSnapshot snapshot)
    {
        plan.setPlanProcessValue(snapshot.value());
        plan.setPlanProcessName(snapshot.name());
    }

    private void applyWitnessPointSnapshot(SfInternalWitnessPlan plan, DictSnapshot snapshot)
    {
        plan.setWitnessPointValue(snapshot.value());
        plan.setWitnessPointName(snapshot.name());
    }

    private void assertActiveKeyAvailable(SfInternalWitnessPlan plan)
    {
        if (internalWitnessPlanMapper.selectInternalWitnessPlanByActiveKey(plan.getActiveKey()) != null)
        {
            throw new ServiceException("厂内见证计划已存在，请勿重复创建");
        }
    }

    /**
     * 构造未删除记录唯一键，确保三个来源各自按已确认口径防重。
     */
    private String buildActiveKey(SfInternalWitnessPlan plan)
    {
        String raw;
        if (plan.getSourceType() == SfInternalWitnessPlanSourceType.NUCLEAR_PLAN.getCode())
        {
            raw = String.join("|", "0", text(plan.getSourcePlanId()), text(plan.getSourceRowKey()),
                    text(plan.getJobNo()), text(plan.getPlanProcessValue()), text(plan.getWitnessPointType()));
        }
        else if (plan.getSourceType() == SfInternalWitnessPlanSourceType.DISPATCH_PLAN.getCode())
        {
            raw = String.join("|", "1", text(plan.getSourceDetailId()), text(plan.getJobNo()),
                    text(plan.getPlanProcessValue()), text(plan.getWitnessPointValue()));
        }
        else
        {
            raw = String.join("|", "2", text(plan.getJobNo()), text(plan.getProjectName()),
                    text(plan.getComponentName()), text(plan.getPlanProcessValue()), text(plan.getWitnessPointValue()),
                    text(plan.getPlannedWitnessDate()));
        }
        return sha256(raw);
    }

    /**
     * 核电质量计划按明细行生成厂内见证候选，A/B/C 或 I/II 的列位用合并控制点串保留下来。
     */
    private void addNuclearPoint(List<SfInternalWitnessPlan> values, SfInternalWitnessPlan snapshot,
            String componentName, JSONObject row, int rowIndex, String rowGroup, String[] pointKeys,
            String[] pointNames, String processKey)
    {
        String pointType = buildNuclearPointType(row, pointKeys);
        if (!hasNuclearWitnessPoint(pointType))
        {
            return;
        }
        String process = firstText(row, processKey, "processName", "process", "processContent",
                "processDescription", "procedureName", "operationName", "工序名称", "工序描述", "制造工序/物料");
        DictSnapshot processSnapshot = resolvePlanSnapshot(PLAN_PROCESS_DICT, process, "", "工序", true);
        SfInternalWitnessPlan plan = new SfInternalWitnessPlan();
        if (snapshot != null)
        {
            plan.setSourcePlanId(snapshot.getSourcePlanId());
            plan.setProjectName(snapshot.getProjectName());
            plan.setJobNo(snapshot.getJobNo());
            plan.setPlanBasis(snapshot.getPlanBasis());
        }
        plan.setSourceType(SfInternalWitnessPlanSourceType.NUCLEAR_PLAN.getCode());
        plan.setSourceRowKey(rowGroup + ":" + StringUtils.defaultIfBlank(firstText(row, "id", "key", "no"),
                String.valueOf(rowIndex + 1)));
        plan.setComponentName(componentName);
        applyPlanProcessSnapshot(plan, processSnapshot);
        plan.setWitnessPointType(pointType);
        plan.setSourcePointName(String.join("/", pointNames));
        plan.setSourcePointType(pointType);
        applyNuclearTemplateWitnessPoint(plan);
        plan.setBasisFileNo(firstText(row, "appDocNo", "docNo", "basisFileNo"));
        plan.setVersion(firstText(row, "appRev", "docRev", "version", "rev"));
        plan.setRecordNo(firstText(row, "recordNo"));
        plan.setRemark(firstText(row, "annotation", "remark"));
        plan.setMatchStatus(StringUtils.isBlank(plan.getWitnessPointValue())
                ? SfInternalWitnessMatchStatus.UNMATCHED.getCode() : SfInternalWitnessMatchStatus.MATCHED.getCode());
        values.add(plan);
    }

    /**
     * 质量计划来源创建时，见证点和工区只允许来自当前部件与工序下的唯一模板命中。
     */
    private void applyNuclearTemplateWitnessPoint(SfInternalWitnessPlan plan)
    {
        if (plan == null)
        {
            return;
        }
        plan.setTemplateId(null);
        plan.setWitnessPointValue("");
        plan.setWitnessPointName("");
        plan.setWorkAreaValue("");
        plan.setWorkAreaName("");
        plan.setMatchOffset(null);
        String componentName = StringUtils.trimToEmpty(plan.getComponentName());
        String processValue = StringUtils.trimToEmpty(plan.getPlanProcessValue());
        String processName = StringUtils.trimToEmpty(plan.getPlanProcessName());
        if (StringUtils.isBlank(componentName) || (StringUtils.isBlank(processValue) && StringUtils.isBlank(processName)))
        {
            return;
        }
        SfWitnessPointTemplate template = uniqueNuclearTemplateWitnessPoint(
                witnessPointTemplateMapper.selectTemplateWitnessPointCandidatesByComponentProcess(
                        componentName, processValue, processName));
        if (template == null)
        {
            return;
        }
        String witnessValue = StringUtils.trimToEmpty(template.getWitnessPointValue());
        if (StringUtils.isBlank(witnessValue))
        {
            return;
        }
        plan.setTemplateId(template.getTemplateId());
        // 核电质量计划只提供工序名，稳定的工序 value 以唯一命中的模板快照为准。
        String templateProcessValue = StringUtils.trimToEmpty(template.getPlanProcessValue());
        plan.setPlanProcessValue(templateProcessValue);
        plan.setPlanProcessName(firstNotBlank(template.getPlanProcessName(), dictName(PLAN_PROCESS_DICT, templateProcessValue),
                plan.getPlanProcessName(), templateProcessValue));
        plan.setWitnessPointValue(witnessValue);
        plan.setWitnessPointName(firstNotBlank(template.getWitnessPointName(), dictName(WITNESS_POINT_DICT, witnessValue),
                witnessValue));
        String workAreaValue = StringUtils.trimToEmpty(template.getWorkAreaValue());
        plan.setWorkAreaValue(workAreaValue);
        plan.setWorkAreaName(firstNotBlank(template.getWorkAreaName(), dictName(WORK_AREA_DICT, workAreaValue),
                workAreaValue));
        if (template.getMatchOffset() != null)
        {
            plan.setMatchOffset(template.getMatchOffset());
        }
    }

    private SfWitnessPointTemplate uniqueNuclearTemplateWitnessPoint(List<SfWitnessPointTemplate> templates)
    {
        if (templates == null || templates.isEmpty())
        {
            return null;
        }
        SfWitnessPointTemplate matched = null;
        int validCount = 0;
        for (SfWitnessPointTemplate template : templates)
        {
            String value = template == null ? "" : StringUtils.trimToEmpty(template.getWitnessPointValue());
            if (StringUtils.isBlank(value) || StringUtils.isBlank(StringUtils.trimToEmpty(template.getWorkAreaValue())))
            {
                continue;
            }
            validCount++;
            if (validCount > 1)
            {
                return null;
            }
            matched = template;
        }
        return matched;
    }

    private String buildNuclearPointType(JSONObject row, String... pointKeys)
    {
        StringBuilder pointType = new StringBuilder();
        for (String pointKey : pointKeys)
        {
            String value = normalizeWitnessPoint(row.getString(pointKey));
            pointType.append(StringUtils.defaultIfBlank(value, "-"));
        }
        return pointType.toString();
    }

    private boolean hasNuclearWitnessPoint(String pointType)
    {
        return StringUtils.containsAny(pointType, "R", "W", "H");
    }

    private String extractNuclearComponentName(String formJson)
    {
        return firstNuclearFormText(formJson, "componentName", "component", "partName");
    }

    private String extractNuclearProductType(String formJson)
    {
        return firstNuclearFormText(formJson, "subject", "productType", "product_type");
    }

    private String firstNuclearFormText(String formJson, String... keys)
    {
        if (StringUtils.isBlank(formJson))
        {
            return "";
        }
        JSONObject root = JSON.parseObject(formJson);
        String value = firstText(root, keys);
        if (StringUtils.isNotBlank(value))
        {
            return value;
        }
        JSONObject data = root.getJSONObject("data");
        return data == null ? "" : firstText(data, keys);
    }

    private String normalizeWitnessPoint(String value)
    {
        String point = StringUtils.trimToEmpty(value).toUpperCase();
        return "R".equals(point) || "W".equals(point) || "H".equals(point) ? point : "";
    }

    /** 保存阶段规范化质量控制点串；空列占位符不能被清掉。 */
    private String normalizeNuclearPointType(String value)
    {
        String pointType = StringUtils.trimToEmpty(value).toUpperCase();
        if (StringUtils.isBlank(pointType))
        {
            return "";
        }
        for (int i = 0; i < pointType.length(); i++)
        {
            char point = pointType.charAt(i);
            if (point != 'R' && point != 'W' && point != 'H' && point != '-')
            {
                return normalizeWitnessPoint(pointType);
            }
        }
        return hasNuclearWitnessPoint(pointType) ? pointType : "";
    }

    private JSONArray parseFormRows(String formJson, String key)
    {
        if (StringUtils.isBlank(formJson))
        {
            return new JSONArray();
        }
        JSONObject root = JSON.parseObject(formJson);
        JSONArray rows = root.getJSONArray(key);
        if (rows != null)
        {
            return rows;
        }
        JSONObject data = root.getJSONObject("data");
        rows = data == null ? null : data.getJSONArray(key);
        return rows == null ? new JSONArray() : rows;
    }

    private String firstText(JSONObject row, String... keys)
    {
        for (String key : keys)
        {
            String value = row.getString(key);
            if (StringUtils.isNotBlank(value))
            {
                return value;
            }
        }
        return "";
    }

    private Date calculateNoticeDate(Date plannedDate, Integer noticeDays)
    {
        if (plannedDate == null)
        {
            return null;
        }
        Calendar calendar = Calendar.getInstance();
        calendar.setTime(plannedDate);
        calendar.add(Calendar.DAY_OF_MONTH, -Math.max(noticeDays == null ? 0 : noticeDays, 0));
        return calendar.getTime();
    }

    /** 只翻译展示字段，ownerName 保留原始ID供创建和编辑原样提交。 */
    private void fillOwnerDisplayNames(List<SfInternalWitnessPlan> plans)
    {
        Set<Long> ids = new LinkedHashSet<>();
        for (SfInternalWitnessPlan plan : plans)
        {
            for (String part : StringUtils.trimToEmpty(plan.getOwnerName()).split("/"))
            {
                Long id = ownerId(part.trim());
                if (id != null)
                {
                    ids.add(id);
                }
            }
        }
        Map<Long, String> nickNames = new LinkedHashMap<>();
        if (!ids.isEmpty())
        {
            List<SysUser> users = sysUserMapper.selectWorkflowAssignees(new ArrayList<>(ids));
            if (users != null)
            {
                for (SysUser user : users)
                {
                    if (user.getUserId() != null && StringUtils.isNotBlank(user.getNickName()))
                    {
                        nickNames.put(user.getUserId(), user.getNickName());
                    }
                }
            }
        }
        for (SfInternalWitnessPlan plan : plans)
        {
            List<String> labels = new ArrayList<>();
            for (String part : StringUtils.trimToEmpty(plan.getOwnerName()).split("/"))
            {
                String token = part.trim();
                if (StringUtils.isBlank(token))
                {
                    continue;
                }
                Long id = ownerId(token);
                labels.add(id == null ? token : nickNames.getOrDefault(id, token));
            }
            plan.setOwnerDisplayName(String.join("/", labels));
        }
    }

    /** 数字超出 Long 范围时仍按旧文本显示，避免读取列表失败。 */
    private Long ownerId(String token)
    {
        if (!token.matches("\\d+"))
        {
            return null;
        }
        try
        {
            return Long.valueOf(token);
        }
        catch (NumberFormatException ex)
        {
            return null;
        }
    }

    private void fillDisplayLabels(SfInternalWitnessPlan plan)
    {
        fillDisplayLabels(plan, loadPlanDictionaryContext());
    }

    private void fillDisplayLabels(SfInternalWitnessPlan plan, PlanDictionaryContext dictionaries)
    {
        if (plan == null)
        {
            return;
        }
        ensurePlanDictionarySnapshots(plan, dictionaries);
        SfInternalWitnessPlanStatus status = SfInternalWitnessPlanStatus.fromCode(plan.getPlanStatus());
        SfInternalWitnessResult result = SfInternalWitnessResult.fromCode(plan.getWitnessResult());
        SfInternalWitnessMatchStatus match = SfInternalWitnessMatchStatus.fromCode(plan.getMatchStatus());
        plan.setPlanStatusLabel(status == null ? "" : status.getLabel());
        plan.setWitnessResultLabel(result == null ? "" : result.getLabel());
        plan.setMatchStatusLabel(match == null ? "" : match.getLabel());
        plan.setIsAbLabel(Objects.equals(plan.getIsAb(), 1) ? "是" : "否");
        plan.setOnlineFlowLabel(Objects.equals(plan.getOnlineFlowFlag(), 1) ? "是" : "否");
        plan.setResponsibleAreaLabel(StringUtils.defaultString(plan.getResponsibleAreaJson()));
    }

    private String workAreaValue(SfInternalWitnessPlan plan)
    {
        return plan == null ? "" : StringUtils.trimToEmpty(plan.getWorkAreaValue());
    }

    private String planProcessValue(SfInternalWitnessPlan plan)
    {
        return plan == null ? "" : StringUtils.trimToEmpty(plan.getPlanProcessValue());
    }

    private String witnessPointValue(SfInternalWitnessPlan plan)
    {
        return plan == null ? "" : StringUtils.trimToEmpty(plan.getWitnessPointValue());
    }

    private String templateWitnessPointName(SfInternalWitnessPlan plan)
    {
        String value = witnessPointValue(plan);
        return firstNotBlank(plan == null ? "" : plan.getWitnessPointName(),
                dictName(WITNESS_POINT_DICT, value), value);
    }

    private void normalizeTemplateStandardFields(SfWitnessPointTemplate template)
    {
        if (template == null)
        {
            return;
        }
        String workAreaValue = StringUtils.trimToEmpty(template.getWorkAreaValue());
        String planProcessValue = StringUtils.trimToEmpty(template.getPlanProcessValue());
        String witnessPointValue = StringUtils.trimToEmpty(template.getWitnessPointValue());
        template.setWorkAreaValue(workAreaValue);
        template.setWorkAreaName(firstNotBlank(template.getWorkAreaName(), dictName(WORK_AREA_DICT, workAreaValue), workAreaValue));
        template.setPlanProcessValue(planProcessValue);
        template.setPlanProcessName(firstNotBlank(template.getPlanProcessName(),
                dictName(PLAN_PROCESS_DICT, planProcessValue), planProcessValue));
        template.setWitnessPointValue(witnessPointValue);
        template.setWitnessPointName(firstNotBlank(template.getWitnessPointName(),
                dictName(WITNESS_POINT_DICT, witnessPointValue), witnessPointValue));
    }

    private record DictSnapshot(String value, String name)
    {
    }

    /** 厂内计划列表单次请求共用的三类业务字典。 */
    private record PlanDictionaryContext(List<SfDictData> workAreas, List<SfDictData> planProcesses,
        List<SfDictData> witnessPoints)
    {
    }

    private void requireIds(Long[] ids, String message)
    {
        if (ids == null || ids.length == 0)
        {
            throw new ServiceException(message);
        }
    }

    private String text(Object value)
    {
        return value == null ? "" : String.valueOf(value);
    }

    private String sha256(String value)
    {
        try
        {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            byte[] bytes = digest.digest(value.getBytes(StandardCharsets.UTF_8));
            StringBuilder builder = new StringBuilder();
            for (byte b : bytes)
            {
                builder.append(String.format("%02x", b));
            }
            return builder.toString();
        }
        catch (NoSuchAlgorithmException e)
        {
            throw new IllegalStateException("SHA-256 not available", e);
        }
    }
}
