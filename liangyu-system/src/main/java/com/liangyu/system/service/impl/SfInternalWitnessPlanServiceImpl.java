package com.liangyu.system.service.impl;

import com.liangyu.system.utils.WorkflowNodeActions;

import java.nio.charset.StandardCharsets;
import com.liangyu.common.utils.security.BusinessIntegrity;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Calendar;
import java.util.Comparator;
import java.util.Date;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import com.liangyu.system.utils.NuclearWitnessSequence;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import com.alibaba.fastjson2.JSON;
import com.alibaba.fastjson2.JSONArray;
import com.alibaba.fastjson2.JSONObject;
import com.liangyu.common.constant.HttpStatus;
import com.liangyu.common.core.domain.entity.SysUser;
import com.liangyu.common.enums.BusinessTextMode;
import com.liangyu.common.exception.ServiceException;
import com.liangyu.common.utils.DateUtils;
import com.liangyu.common.utils.StringUtils;
import com.liangyu.common.utils.poi.CurrentViewExcelExporter;
import com.liangyu.common.utils.text.BusinessTextNormalizer;
import com.liangyu.system.domain.SfDictData;
import com.liangyu.system.domain.SfInternalWitnessPlan;
import com.liangyu.system.domain.SfWorkAreaStaff;
import com.liangyu.system.domain.SfWorkAreaStaffUser;
import com.liangyu.system.domain.SfSupervisionAgreement;
import com.liangyu.system.domain.SfWitnessPointTemplate;
import com.liangyu.system.domain.SysWorkflowInstance;
import com.liangyu.system.domain.SysWorkflowTask;
import com.liangyu.system.domain.dto.SfInternalWitnessAgreementCreateRequest;
import com.liangyu.system.domain.dto.SfInternalWitnessBackTemplateRequest;
import com.liangyu.system.domain.dto.SfInternalWitnessNuclearCreateRequest;
import com.liangyu.system.domain.dto.SfInternalWitnessNuclearJobsValidateRequest;
import com.liangyu.system.domain.dto.SfInternalWitnessPlanIssueRequest;
import com.liangyu.system.domain.vo.CurrentViewExportScope;
import com.liangyu.system.domain.vo.ExportViewColumn;
import com.liangyu.system.enums.BusinessFormKey;
import com.liangyu.system.enums.WorkflowOperatorStrategy;
import com.liangyu.system.enums.BusinessYesNo;
import com.liangyu.system.domain.vo.SfInternalWitnessBackTemplateResult;
import com.liangyu.system.domain.vo.SfInternalWitnessPlanCurrentViewExportRequest;
import com.liangyu.system.enums.NuclearQualityPlanStatus;
import com.liangyu.system.enums.SfAgreementMatchedPlanSourceType;
import com.liangyu.system.enums.SfDispatchPlanWitnessStatus;
import com.liangyu.system.enums.SfInternalWitnessMatchStatus;
import com.liangyu.system.enums.SfInternalWitnessPointType;
import com.liangyu.system.enums.SfInternalWitnessPlanSourceType;
import com.liangyu.system.enums.SfInternalWitnessPlanStatus;
import com.liangyu.system.enums.WorkflowAction;
import com.liangyu.system.enums.WorkflowInstanceStatus;
import com.liangyu.system.enums.WorkflowNodeType;
import com.liangyu.system.enums.WorkflowSignMode;
import com.liangyu.system.mapper.SfDispatchPlanMapper;
import com.liangyu.system.mapper.SfInternalWitnessPlanMapper;
import com.liangyu.system.mapper.SfNuclearQualityPlanMapper;
import com.liangyu.system.mapper.SfRcaReportMapper;
import com.liangyu.system.domain.SfNuclearQualityPlan;
import com.liangyu.system.mapper.SfSupervisionAgreementMapper;
import com.liangyu.system.mapper.SfWitnessPointTemplateMapper;
import com.liangyu.system.mapper.SfWitnessNoticeMapper;
import com.liangyu.system.mapper.SfWorkContactMapper;
import com.liangyu.system.mapper.SfWorkAreaStaffMapper;
import com.liangyu.system.mapper.SysUserMapper;
import com.liangyu.system.mapper.SysWorkflowTaskMapper;
import com.liangyu.system.service.ISfDictDataService;
import com.liangyu.system.service.ISfDocumentArchiveService;
import com.liangyu.system.service.ISfInternalWitnessPlanService;
import com.liangyu.system.service.ISfSupervisionAgreementService;
import com.liangyu.system.service.ISysNotificationService;
import com.liangyu.system.service.ISysWorkflowInstanceService;
import com.liangyu.system.utils.JobNoCapacityParser;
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
    /** 就绪前初始化类型解析元数据，不读取或保留任何业务记录。 */
    @jakarta.annotation.PostConstruct
    public void initializeListReadMetadata()
    {
        for (Class<?> type : List.of(SfInternalWitnessPlan.class, SfDictData.class, SysWorkflowInstance.class, SysWorkflowTask.class,
                com.liangyu.system.domain.SysWorkflowConfig.class, com.liangyu.system.domain.SysWorkflowConfigSnapshot.class,
                com.liangyu.system.domain.SysWorkflowLog.class))
            JSON.parseObject("{}", type, com.alibaba.fastjson2.JSONReader.Feature.SupportSmartMatch);
    }

    @Autowired
    private ISfDocumentArchiveService documentArchiveService;
    private static final Integer FORM_KEY = BusinessFormKey.INTERNAL_WITNESS_PLAN.code();
    private static final int TASK_RECORD_TYPE = 0;
    private static final int NOTICE_RECORD_TYPE = 2;
    private static final int TASK_STATUS_PENDING = 0;
    private static final int TASK_STATUS_DONE = 1;
    private static final String SECTION_AREA_CONFIRM = "area_confirm";
    private static final String SECTION_NOTICE_READY = "notice_ready";

    @Autowired
    private ISysNotificationService notificationService;
    private static final String SOURCE_OPTION_UNMATCHED_LABEL = "无见证点";
    private static final String AGREEMENT_TEMPLATE_SOURCE_LABEL = "见证点模板";
    private static final String PLAN_BASIS_DICT = "agreement_status";
    private static final String WORK_AREA_DICT = "work_area";
    private static final String WITNESS_POINT_DICT = "witness_point";
    private static final String PLAN_PROCESS_DICT = "plan_process";
    private static final String BACK_TEMPLATE_SKIP = "skip";
    private static final String BACK_TEMPLATE_OVERWRITE = "overwrite";
    private static final String BACK_RESULT_CREATE = "create";
    private static final String BACK_RESULT_OVERWRITE = "overwrite";
    private static final String BACK_RESULT_SKIP = "skip";
    private static final String BACK_RESULT_FAILED = "failed";
    private static final String DUPLICATE_CONFIRM_MESSAGE = "系统中已存在相同的厂内见证计划，是否确定创建？";

    @Autowired
    private CurrentViewExportColumnTitleResolver currentViewExportColumnTitleResolver;

    @Autowired
    private SfInternalWitnessPlanMapper internalWitnessPlanMapper;

    @Autowired
    private SfNuclearQualityPlanMapper nuclearQualityPlanMapper;

    @Autowired
    private SfWitnessNoticeMapper witnessNoticeMapper;

    @Autowired
    private SfWorkContactMapper workContactMapper;

    @Autowired
    private SfRcaReportMapper rcaReportMapper;

    @Autowired
    private SfWorkAreaStaffMapper workAreaStaffMapper;

    @Autowired
    private SysWorkflowTaskMapper workflowTaskMapper;

    @Autowired
    private SfDispatchPlanMapper dispatchPlanMapper;

    @Autowired
    private SfWitnessPointTemplateMapper witnessPointTemplateMapper;

    @Autowired
    private SfSupervisionAgreementMapper supervisionAgreementMapper;

    /** 厂内见证计划工号变化会改变监造协议的见证计划分解情况。 */
    @Autowired
    private ISfSupervisionAgreementService supervisionAgreementService;

    @Autowired
    private SysUserMapper sysUserMapper;

    @Autowired
    private ISfDictDataService dictDataService;

    @Autowired
    private ISysWorkflowInstanceService workflowInstanceService;

    @Override
    public Map<String, Object> selectInternalWitnessPlanMeta()
    {
        Map<String, Object> meta = new LinkedHashMap<>();
        meta.put("menuId", BusinessFormKey.INTERNAL_WITNESS_PLAN.legacyMenuId());
        meta.put("dictTypes", Map.of(
                "planBasis", PLAN_BASIS_DICT,
                "planProcess", PLAN_PROCESS_DICT,
                "witnessPoint", WITNESS_POINT_DICT,
                "workArea", WORK_AREA_DICT));
        meta.put("sourceTypeOptions", SfInternalWitnessPlanSourceType.options());
        meta.put("planStatusOptions", SfInternalWitnessPlanStatus.options());
        meta.put("matchStatusOptions", SfInternalWitnessMatchStatus.options());
        meta.put("planBasisOptions", dictOptions(PLAN_BASIS_DICT, true));
        meta.put("planProcessOptions", dictOptions(PLAN_PROCESS_DICT, false));
        meta.put("witnessPointOptions", dictOptions(WITNESS_POINT_DICT, false));
        meta.put("witnessPointTypeOptions", SfInternalWitnessPointType.options());
        meta.put("yesNoOptions", BusinessYesNo.options());
        meta.put("defaultNoticeDays", 0);
        meta.put("defaultWitnessPointType", SfInternalWitnessPointType.W.getValue());
        // 是否核电的选项与手工建点默认值由后端统一提供，前端不维护是/否文案。
        meta.put("defaultIsNuclear", BusinessYesNo.NO.getCode());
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
        // 调用方若已启动 PageHelper，主列表查询必须先于任何字典查询执行。
        List<SfInternalWitnessPlan> list = internalWitnessPlanMapper.selectInternalWitnessPlanList(plan);
        enrichNoticeSummaries(list);
        return fillInternalWitnessPlanList(list, loadPlanDictionaryContext());
    }

    @Override
    public List<SfInternalWitnessPlan> selectInternalWitnessPlanList(SfInternalWitnessPlan plan, Long userId)
    {
        // 主查询先消费分页上下文；展示信息随后按当前页一次读取，不影响既有导出读取路径。
        List<SfInternalWitnessPlan> list = internalWitnessPlanMapper.selectInternalWitnessPlanList(plan);
        // 办理、撤回沿用原判权，共用本次批量读取的流程事实；不跨请求缓存，保留原分页对象。
        List<Long> instanceIds = userId == null ? List.of()
                : list.stream().map(SfInternalWitnessPlan::getWorkflowInstanceId).filter(Objects::nonNull).distinct().toList();
        JSONObject context = fillListReadContext(list, instanceIds, userId);
        return workflowInstanceService.withWorkflowReadSnapshot(instanceIds, context.getString("workflow"), () -> {
            workflowInstanceService.fillWorkflowListPermissions(FORM_KEY, list, userId,
                    SfInternalWitnessPlan::getWorkflowInstanceId,
                    row -> row.getPlanStatus() == null || !List.of(SfInternalWitnessPlanStatus.TO_ISSUE.getCode(),
                            SfInternalWitnessPlanStatus.LEGACY_CONFIRMING.getCode(),
                            SfInternalWitnessPlanStatus.NOTICE_READY.getCode()).contains(row.getPlanStatus()),
                    SfInternalWitnessPlan::setCanOperate);
            for (SfInternalWitnessPlan item : list)
            {
                enrichWithdrawPermission(item, userId);
            }
            return list;
        });
    }

    /** 列表查询复用请求级字典快照，避免按计划逐行重复读取字典。 */
    private List<SfInternalWitnessPlan> selectInternalWitnessPlanList(SfInternalWitnessPlan plan,
            PlanDictionaryContext dictionaries)
    {
        List<SfInternalWitnessPlan> list = internalWitnessPlanMapper.selectInternalWitnessPlanList(plan);
        enrichNoticeSummaries(list);
        return fillInternalWitnessPlanList(list, dictionaries);
    }

    /** 使用一次加载的字典快照补齐已查询列表，避免重新执行主列表查询。 */
    private List<SfInternalWitnessPlan> fillInternalWitnessPlanList(List<SfInternalWitnessPlan> list,
            PlanDictionaryContext dictionaries)
    {
        fillNuclearPlanRevisions(list);
        fillOwnerDisplayNames(list);
        for (SfInternalWitnessPlan item : list)
        {
            fillDisplayLabels(item, dictionaries);
        }
        return list;
    }

    /** 原来源 ID 固定指向创建时版本；当前页一次查询，避免核电升版后串用最新版或逐行读取。 */
    private void fillNuclearPlanRevisions(List<SfInternalWitnessPlan> plans)
    {
        List<Long> sourceIds = plans.stream()
                .filter(plan -> Objects.equals(plan.getSourceType(), SfInternalWitnessPlanSourceType.NUCLEAR_PLAN.getCode()))
                .map(SfInternalWitnessPlan::getSourcePlanId).filter(Objects::nonNull).distinct().toList();
        Map<Long, String> revisions = new HashMap<>();
        if (!sourceIds.isEmpty())
        {
            for (SfInternalWitnessPlan source : internalWitnessPlanMapper.selectNuclearPlanRevisions(sourceIds))
                revisions.put(source.getSourcePlanId(), source.getNuclearPlanRevision());
        }
        fillNuclearPlanRevisions(plans, revisions);
    }

    private void fillNuclearPlanRevisions(List<SfInternalWitnessPlan> plans, Map<Long, String> revisions)
    {
        for (SfInternalWitnessPlan plan : plans)
            plan.setNuclearPlanRevision(Objects.equals(plan.getSourceType(), SfInternalWitnessPlanSourceType.NUCLEAR_PLAN.getCode())
                    ? revisions.get(plan.getSourcePlanId()) : null);
    }

    /** 一次补齐当前页通知摘要，避免列表逐行查询见证通知。 */
    private void enrichNoticeSummaries(List<SfInternalWitnessPlan> plans)
    {
        enrichNoticeSummaries(plans, witnessNoticeMapper::selectInternalPlanNoticeSummaries);
    }

    private void enrichNoticeSummaries(List<SfInternalWitnessPlan> plans,
            java.util.function.Function<List<Long>, List<SfInternalWitnessPlan>> summaries)
    {
        if (plans == null || plans.isEmpty())
        {
            return;
        }
        List<Long> planIds = new ArrayList<>();
        Map<Long, SfInternalWitnessPlan> plansById = new HashMap<>();
        for (SfInternalWitnessPlan plan : plans)
        {
            plan.setHasNoticeHistory(false);
            plan.setHasOngoingNotice(false);
            // 通知全部删除后，执行类状态不能继续伪装成仍有通知。
            if (!Objects.equals(plan.getPlanStatus(), SfInternalWitnessPlanStatus.MANUALLY_CLOSED.getCode())
                    && (Objects.equals(plan.getPlanStatus(), SfInternalWitnessPlanStatus.WAIT_EXECUTION.getCode())
                    || Objects.equals(plan.getPlanStatus(), SfInternalWitnessPlanStatus.EXECUTING.getCode())
                    || Objects.equals(plan.getPlanStatus(), SfInternalWitnessPlanStatus.NOTICE_COMPLETED.getCode())))
            {
                plan.setPlanStatus(SfInternalWitnessPlanStatus.NOTICE_READY.getCode());
            }
            if (plan.getPlanId() != null)
            {
                planIds.add(plan.getPlanId());
                plansById.put(plan.getPlanId(), plan);
            }
        }
        if (planIds.isEmpty())
        {
            return;
        }
        for (SfInternalWitnessPlan summary : summaries.apply(planIds))
        {
            SfInternalWitnessPlan plan = plansById.get(summary.getPlanId());
            if (plan == null)
            {
                continue;
            }
            plan.setLatestNoticeId(summary.getLatestNoticeId());
            plan.setLatestNoticeNo(summary.getLatestNoticeNo());
            plan.setHasNoticeHistory(Boolean.TRUE.equals(summary.getHasNoticeHistory()));
            plan.setHasOngoingNotice(Boolean.TRUE.equals(summary.getHasOngoingNotice()));
            if (summary.getPlanStatus() != null
                    && !Objects.equals(plan.getPlanStatus(), SfInternalWitnessPlanStatus.MANUALLY_CLOSED.getCode()))
            {
                plan.setPlanStatus(summary.getPlanStatus());
            }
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
            query.setIsNuclear(request.getIsNuclear());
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
        registry.put("jobNo", registeredColumn("jobNo", "项目工号", 150, SfInternalWitnessPlan::getJobNo));
        registry.put("capacityMw", registeredColumn("capacityMw", "容量值", 110,
            plan -> plan.getCapacityMw() == null ? "未分类" : plan.getCapacityMw() + "MW"));
        registry.put("projectName", registeredColumn("projectName", "项目名称", 140,
            SfInternalWitnessPlan::getProjectName));
        registry.put("productType", registeredColumn("productType", "产品类型", 130,
            SfInternalWitnessPlan::getProductType));
        registry.put("planBasis", registeredColumn("planBasis", "计划依据类型", 130,
            plan -> dictLabel(planBasisLabels, plan.getPlanBasis())));
        registry.put("componentName", registeredColumn("componentName", "部件名称", 160,
            SfInternalWitnessPlan::getComponentName));
        registry.put("planProcessValue", registeredColumn("planProcessValue", "工序名称", 180,
            plan -> firstNotBlank(plan.getPlanProcessName(), dictLabel(processLabels, planProcessValue(plan)))));
        registry.put("witnessPointValue", registeredColumn("witnessPointValue", "见证点", 320,
            plan -> firstNotBlank(plan.getWitnessPointName(), dictLabel(witnessPointLabels, witnessPointValue(plan)))));
        registry.put("witnessPointType", registeredColumn("witnessPointType", "控制点", 100,
            SfInternalWitnessPlan::getWitnessPointType));
        registry.put("sourcePointName", registeredColumn("sourcePointName", "客户来源", 180,
            SfInternalWitnessPlan::getSourcePointName));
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
        registry.put("nuclearPlanRevision", registeredColumn("nuclearPlanRevision", "核电质量计划版本", 160,
            plan -> org.apache.commons.lang3.StringUtils.defaultIfBlank(plan.getNuclearPlanRevision(), "-")));
        registry.put("planStatus", registeredColumn("planStatus", "状态", 140,
            SfInternalWitnessPlan::getPlanStatusLabel));
        registry.put("workAreaValue", registeredColumn("workAreaValue", "工区", 130,
            plan -> org.apache.commons.lang3.StringUtils.defaultIfBlank(plan.getWorkAreaName(), plan.getWorkAreaValue())));
        registry.put("planFinishDate", registeredColumn("planFinishDate", "计划完工日期", 140,
            plan -> formatExportDate(plan.getPlanFinishDate())));
        registry.put("isAb", registeredColumn("isAb", "是否A/B类", 110,
            plan -> org.apache.commons.lang3.StringUtils.defaultIfBlank(plan.getIsAbLabel(),
                Integer.valueOf(1).equals(plan.getIsAb()) ? "是" : "否")));
        registry.put("isNuclear", registeredColumn("isNuclear", "是否核电", 110,
            plan -> org.apache.commons.lang3.StringUtils.defaultIfBlank(plan.getIsNuclearLabel(),
                yesNoLabel(plan.getIsNuclear()))));
        registry.put("serialNo", registeredColumn("serialNo", "序号", 100, SfInternalWitnessPlan::getSerialNo));
        registry.put("witnessNoticeDate", registeredColumn("witnessNoticeDate", "见证通知日期", 150,
            plan -> formatExportDate(plan.getWitnessNoticeDate())));
        registry.put("linkedNoticeNo", registeredColumn("linkedNoticeNo", "关联通知单号", 180,
            SfInternalWitnessPlan::getLinkedNoticeNo));
        registry.put("linkedWorkOrderNo", registeredColumn("linkedWorkOrderNo", "关联工作联系单", 180,
            SfInternalWitnessPlan::getLinkedWorkOrderNo));
        registry.put("reason", registeredColumn("reason", "原因", 220, SfInternalWitnessPlan::getReason));
        registry.put("remark", registeredColumn("remark", "备注", 240, SfInternalWitnessPlan::getRemark));
        registry.put("onlineFlowFlag", registeredColumn("onlineFlowFlag", "线上流程", 110,
            plan -> org.apache.commons.lang3.StringUtils.defaultIfBlank(plan.getOnlineFlowLabel(),
                Integer.valueOf(1).equals(plan.getOnlineFlowFlag()) ? "是" : "否")));
        CurrentViewAuditColumns.register("plan-internal-witness-plan", registry, sysUserMapper);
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
            case "capacityMw" -> Comparator.comparing(SfInternalWitnessPlan::getCapacityMw,
                Comparator.nullsLast(Integer::compareTo));
            case "projectName" -> Comparator.comparing(SfInternalWitnessPlan::getProjectName,
                Comparator.nullsLast(String::compareTo));
            case "productType" -> Comparator.comparing(SfInternalWitnessPlan::getProductType,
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
            case "sourcePointName" -> Comparator.comparing(SfInternalWitnessPlan::getSourcePointName,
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
            case "isNuclear" -> Comparator.comparing(SfInternalWitnessPlan::getIsNuclear,
                Comparator.nullsLast(Integer::compareTo));
            case "workAreaValue" -> Comparator.comparing(SfInternalWitnessPlan::getWorkAreaValue,
                Comparator.nullsLast(String::compareTo));
            case "planFinishDate" -> Comparator.comparing(SfInternalWitnessPlan::getPlanFinishDate,
                Comparator.nullsLast(Date::compareTo));
            case "isAb" -> Comparator.comparing(SfInternalWitnessPlan::getIsAb,
                Comparator.nullsLast(Integer::compareTo));
            case "serialNo" -> Comparator.comparing(SfInternalWitnessPlan::getSerialNo,
                Comparator.nullsLast(String::compareTo));
            case "witnessNoticeDate" -> Comparator.comparing(SfInternalWitnessPlan::getWitnessNoticeDate,
                Comparator.nullsLast(Date::compareTo));
            case "linkedNoticeNo" -> Comparator.comparing(SfInternalWitnessPlan::getLinkedNoticeNo,
                Comparator.nullsLast(String::compareTo));
            case "linkedWorkOrderNo" -> Comparator.comparing(SfInternalWitnessPlan::getLinkedWorkOrderNo,
                Comparator.nullsLast(String::compareTo));
            case "reason" -> Comparator.comparing(SfInternalWitnessPlan::getReason,
                Comparator.nullsLast(String::compareTo));
            case "onlineFlowFlag" -> Comparator.comparing(SfInternalWitnessPlan::getOnlineFlowFlag,
                Comparator.nullsLast(Integer::compareTo));
            case "remark" -> Comparator.comparing(SfInternalWitnessPlan::getRemark,
                Comparator.nullsLast(String::compareTo));
            case "createBy" -> Comparator.comparing(SfInternalWitnessPlan::getCreateBy,
                Comparator.nullsLast(String::compareTo));
            case "createTime" -> Comparator.comparing(SfInternalWitnessPlan::getCreateTime,
                Comparator.nullsLast(Date::compareTo));
            case "updateBy" -> Comparator.comparing(SfInternalWitnessPlan::getUpdateBy,
                Comparator.nullsLast(String::compareTo));
            case "updateTime" -> Comparator.comparing(SfInternalWitnessPlan::getUpdateTime,
                Comparator.nullsLast(Date::compareTo));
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
            enrichNoticeSummaries(List.of(plan));
            JSONObject context = JSON.parseObject(internalWitnessPlanMapper.selectDetailReadContext(planId,
                    WORK_AREA_DICT, PLAN_PROCESS_DICT, WITNESS_POINT_DICT));
            plan.setLinkedNotices(readLinkedRows(context, "notices"));
            plan.setLinkedWorkContacts(readLinkedRows(context, "contacts"));
            plan.setLinkedRcas(readLinkedRows(context, "rcas"));
            fillDisplayLabels(plan, new PlanDictionaryContext(readDictionaryRows(context, "workAreas"),
                    readDictionaryRows(context, "planProcesses"), readDictionaryRows(context, "witnessPoints")));
            fillOwnerDisplayNames(List.of(plan));
        }
        if (plan != null && plan.getWorkflowInstanceId() != null)
        {
            // 只在本次完整响应中共享刚写入的流程事实，下一请求仍重新读库。
            workflowInstanceService.withWorkflowReadSnapshot(List.of(plan.getWorkflowInstanceId()), () -> {
                enrichWorkflowSummary(plan, userId);
                return plan;
            });
        }
        else enrichWorkflowSummary(plan, userId);
        if (plan != null && Objects.equals(plan.getPlanStatus(), SfInternalWitnessPlanStatus.TO_ISSUE.getCode()))
        {
            enrichIssueAssignees(plan);
        }
        return plan;
    }

    /** JSON 仅作为本次查询载体；保持原 Map 查询的 bigint 类型、空值省略和顺序。 */
    private List<Map<String, Object>> readLinkedRows(JSONObject context, String key)
    {
        List<Map<String, Object>> rows = new ArrayList<>();
        for (JSONObject row : context.getJSONArray(key).toJavaList(JSONObject.class))
        {
            row.values().removeIf(Objects::isNull);
            for (String idField : List.of("noticeId", "contactId", "reportId"))
                if (row.containsKey(idField)) row.put(idField, row.getLong(idField));
            rows.add(row);
        }
        return rows;
    }

    /** 按原字典 Mapper 的数据库列名映射，启用和删除条件仍在 SQL 中统一校验。 */
    private List<SfDictData> readDictionaryRows(JSONObject context, String key)
    {
        return JSON.parseArray(context.getJSONArray(key).toJSONString(), SfDictData.class,
                com.alibaba.fastjson2.JSONReader.Feature.SupportSmartMatch);
    }

    /**
     * 下达只提交首节点；下一节点办理人由冻结快照解析，工区人员仅追加只读通知。
     */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public SfInternalWitnessPlan issueInternalWitnessPlan(Long planId, SfInternalWitnessPlanIssueRequest request,
            String operName,
            Long userId, boolean hasDraftSubmitPermission)
    {
        issueInternalWitnessPlanByIds(new Long[] {planId}, request, operName, userId, hasDraftSubmitPermission);
        return selectInternalWitnessPlanById(planId, userId);
    }

    /** 已锁定的计划逐项复验；批量调用省去被丢弃的详情，通知在整批写入后统一同步。 */
    private SfInternalWitnessPlan issueLockedInternalWitnessPlan(SfInternalWitnessPlan current,
            SfInternalWitnessPlanIssueRequest request, String operName, Long userId,
            boolean hasDraftSubmitPermission, boolean returnDetail)
    {
        Long planId = current.getPlanId();
        requireStatus(current, SfInternalWitnessPlanStatus.TO_ISSUE);
        List<Long> noticeUserIds = resolveIssueNoticeUserIds(request, current.getWorkAreaValue());
        List<SfWorkAreaStaffUser> workAreaUsers = noticeUserIds.isEmpty() ? List.of() : issueWorkAreaUsers(current);
        if (!workAreaUserIds(workAreaUsers).containsAll(noticeUserIds))
        {
            throw new ServiceException("通知人员必须来自该工区设置中的人员");
        }
        SysWorkflowInstance instance = workflowInstanceService.withLockedWorkflowInstance(FORM_KEY,
                current.getWorkflowInstanceId(), userId, () -> advanceIssueWorkflow(current, request, operName,
                        userId, hasDraftSubmitPermission));
        requireCurrentNodePendingTasks(instance);
        createIssueNoticeTasks(instance, noticeUserIds, workAreaUsers);
        applyWorkflow(current, instance);
        updateWorkflowState(current, operName, false);
        if (!returnDetail) return current;
        notificationService.syncInternalWitnessPlan(planId);
        return selectInternalWitnessPlanById(planId, userId);
    }

    /** 首次发起和冻结实例下达共用原授权规则；集中流程写入完成后再核验下一节点待办。 */
    private SysWorkflowInstance advanceIssueWorkflow(SfInternalWitnessPlan current,
            SfInternalWitnessPlanIssueRequest request, String operName, Long userId, boolean hasDraftSubmitPermission)
    {
        Long planId = current.getPlanId();
        SysWorkflowInstance instance = workflowInstanceService.selectWorkflowInstanceByBusiness(FORM_KEY, planId);
        if (instance == null)
        {
            requireCanIssue(null, userId, hasDraftSubmitPermission);
            instance = workflowInstanceService.startWorkflowInstance(FORM_KEY, planId, current.getJobNo(), operName);
        }
        else if (Integer.valueOf(WorkflowInstanceStatus.CANCELLED.getCode()).equals(instance.getInstanceStatus()))
        {
            requireCanIssue(null, userId, hasDraftSubmitPermission);
            instance = workflowInstanceService.restartWorkflowInstance(FORM_KEY, planId, current.getJobNo(), operName,
                    Map.of());
        }
        else
        {
            if (!Integer.valueOf(WorkflowInstanceStatus.RUNNING.getCode()).equals(instance.getInstanceStatus())
                    || !isInitialNode(instance))
            {
                throw new ServiceException("当前厂内见证计划不能下达");
            }
            requireCanIssue(instance, userId, hasDraftSubmitPermission);
        }
        int nodeIndex = currentNodeIndex(instance);
        instance = workflowInstanceService.advanceWorkflowInstance(instance.getInstanceId(), nodeIndex,
                WorkflowAction.SUBMIT.getCode(), userId, operName,
                request == null ? null : request.getWorkflowOpinion(), operName);
        return instance;
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public int issueInternalWitnessPlanByIds(Long[] planIds, SfInternalWitnessPlanIssueRequest request,
            String operName, Long userId,
            boolean hasDraftSubmitPermission)
    {
        requireIds(planIds, "请选择要下达的厂内见证计划");
        if (java.util.Arrays.stream(planIds).anyMatch(id -> id == null || id <= 0))
            throw new ServiceException("厂内见证计划ID无效，请刷新后重试");
        List<Long> ids = java.util.Arrays.stream(planIds).distinct().sorted().toList();
        if (ids.size() != planIds.length) throw new ServiceException("所选计划包含重复ID");
        SfInternalWitnessPlan anchor = requireExisting(ids.get(0));
        if (anchor.getBatchId() != null)
        {
            List<Long> members = internalWitnessPlanMapper.selectBatchPlans(anchor.getBatchId()).stream()
                    .map(SfInternalWitnessPlan::getPlanId).sorted().toList();
            if (ids.size() != 1 && !ids.equals(members))
                throw new ServiceException("已有批次必须完整下达，不能拆分或跨批合并");
            ids = members;
        }
        lockNuclearSources(ids);
        List<SfInternalWitnessPlan> plans = new java.util.ArrayList<>();
        for (Long id : ids) plans.add(requireLockedExisting(id));
        String batchId = anchor.getBatchId();
        for (SfInternalWitnessPlan plan : plans)
        {
            requireStatus(plan, SfInternalWitnessPlanStatus.TO_ISSUE);
            if (!java.util.Objects.equals(batchId, plan.getBatchId()))
                throw new ServiceException("不能合并不同批次或将新计划加入已有批次");
        }
        Map<Long, String> issueSequences = requireNuclearIssueOrder(plans);
        plans.sort(Comparator.comparing(plan -> issueSequences.get(plan.getPlanId()), NuclearWitnessSequence::compareForDisplay));
        com.liangyu.system.utils.WitnessNoticeBatchRules.requireSamePlans(plans);
        if (plans.size() > 1 && batchId == null)
        {
            batchId = java.util.UUID.randomUUID().toString();
            for (SfInternalWitnessPlan plan : plans)
                if (internalWitnessPlanMapper.assignBatch(plan.getPlanId(), batchId) != 1)
                    throw new ServiceException("计划批次已变化，请刷新后重试");
        }
        return com.liangyu.system.utils.WitnessNoticeBatchContext.run(() -> {
            java.util.function.Supplier<Integer> issue = () -> {
                for (SfInternalWitnessPlan plan : plans)
                {
                    try { issueLockedInternalWitnessPlan(plan, request, operName, userId, hasDraftSubmitPermission, false); }
                    catch (ServiceException error)
                    { throw new ServiceException("厂内计划【" + plan.getPlanId() + "】" + error.getMessage()); }
                }
                return plans.size();
            };
            // 已有实例一次锁定、读取并落下流程事实；首次启动沿用原路径。
            int count = plans.stream().allMatch(plan -> plan.getWorkflowInstanceId() != null)
                    ? workflowInstanceService.withInternalWitnessPlanWriteBatch(
                            plans.stream().map(SfInternalWitnessPlan::getWorkflowInstanceId).toList(), userId, issue)
                    : issue.get();
            notificationService.syncInternalWitnessPlans(plans.stream().map(SfInternalWitnessPlan::getPlanId).toList());
            return count;
        });
    }

    /**
     * 查询下达通知可选质量员远程候选。
     *
     * 约束：候选范围只来自当前启用的工区人员配置，不影响流程节点办理人。
     */
    @Override
    public List<Map<String, Object>> selectIssueAssigneeOptions(String workArea, String keyword,
            String selectedValue, Integer pageNum, Integer pageSize)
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
        Map<Long, SfWorkAreaStaffUser> candidates = new LinkedHashMap<>();
        for (SfWorkAreaStaffUser user : issueWorkAreaUsers(plan))
        {
            if (user != null && user.getUserId() != null
                    && (selectedIds.contains(user.getUserId()) || matchesIssueAssigneeKeyword(user, normalizedKeyword)))
            {
                candidates.putIfAbsent(user.getUserId(), user);
            }
        }
        List<SfWorkAreaStaffUser> sorted = new ArrayList<>(candidates.values());
        sorted.sort((left, right) -> {
            int selectedCompare = Boolean.compare(!selectedIds.contains(left.getUserId()),
                    !selectedIds.contains(right.getUserId()));
            if (selectedCompare != 0)
            {
                return selectedCompare;
            }
            int rankCompare = Integer.compare(issueAssigneeRank(left, normalizedKeyword),
                    issueAssigneeRank(right, normalizedKeyword));
            return rankCompare != 0 ? rankCompare : Long.compare(left.getUserId(), right.getUserId());
        });
        int size = OptionSearchUtils.normalizePageSize(pageSize);
        long offset = OptionSearchUtils.pageOffset(pageNum, pageSize);
        int from = offset >= sorted.size() ? sorted.size() : (int) offset;
        int to = Math.min(from + size, sorted.size());
        return sorted.subList(from, to).stream().map(this::toIssueAssigneeOption).toList();
    }

    /** 旧四节点实例继续按自身冻结快照办理，新三节点配置不会进入本入口。 */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public SfInternalWitnessPlan confirmInternalWitnessPlan(Long planId, SfInternalWitnessPlan request, String operName,
            Long userId)
    {
        SfInternalWitnessPlan current = requireLockedExisting(planId);
        boolean writeWitnessDate = request != null && request.getPlannedWitnessDate() != null;
        // 旧四节点实例仍按自身冻结节点和原办理权限推进，只复用同事务的锁定事实。
        SysWorkflowInstance instance = workflowInstanceService.withLockedWorkflowInstance(FORM_KEY,
                current.getWorkflowInstanceId(), userId, () -> {
            requireLegacyConfirmStatus(current);
            SysWorkflowInstance active = requireWorkflowInstance(current);
            if (!isAreaConfirmNode(active))
            {
                throw new ServiceException("当前流程节点不是待确认节点");
            }
            requireCurrentAssignee(active, userId);
            if (writeWitnessDate)
            {
                current.setPlannedWitnessDate(request.getPlannedWitnessDate());
                current.setNoticeDate(calculateNoticeDate(current.getPlannedWitnessDate(), current.getNoticeDays()));
            }
            return workflowInstanceService.advanceWorkflowInstance(active.getInstanceId(),
                    currentNodeIndex(active), WorkflowAction.SUBMIT.getCode(), userId, operName,
                    request == null ? null : request.getWorkflowOpinion(), operName);
        });
        requireCurrentNodePendingTasks(instance);
        applyWorkflow(current, instance);
        updateWorkflowState(current, operName, writeWitnessDate);
        notificationService.syncInternalWitnessPlan(planId);
        return selectInternalWitnessPlanById(planId, userId);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public SfInternalWitnessPlan rejectInternalWitnessPlan(Long planId, SfInternalWitnessPlan request, String operName,
            Long userId)
    {
        String opinion = StringUtils.trimToEmpty(request == null ? null : request.getWorkflowOpinion());
        if (StringUtils.isBlank(opinion))
        {
            throw new ServiceException("驳回原因不能为空");
        }
        SfInternalWitnessPlan current = requireLockedExisting(planId);
        // 驳回资格由冻结流程动作和当前办理人决定，不再按业务状态枚举额外限制。
        if (Objects.equals(current.getPlanStatus(), SfInternalWitnessPlanStatus.MANUALLY_CLOSED.getCode())
                || Objects.equals(current.getPlanStatus(), SfInternalWitnessPlanStatus.LEGACY_CANCELLED.getCode()))
        {
            throw new ServiceException("厂内见证计划已关闭或取消，不能驳回");
        }
        boolean writeWitnessDate = workflowInstanceService.withLockedWorkflowInstance(FORM_KEY,
                current.getWorkflowInstanceId(), userId, () -> {
            SysWorkflowInstance active = requireWorkflowInstance(current);
            requireCurrentAssignee(active, userId);
            int nodeIndex = currentNodeIndex(active);
            if (nodeIndex <= 0)
            {
                throw new ServiceException("当前节点不能驳回");
            }
            boolean writeDate = isAreaConfirmNode(active) && request != null
                    && request.getPlannedWitnessDate() != null;
            if (writeDate)
            {
                current.setPlannedWitnessDate(request.getPlannedWitnessDate());
                current.setNoticeDate(calculateNoticeDate(current.getPlannedWitnessDate(), current.getNoticeDays()));
            }
            SysWorkflowInstance instance = workflowInstanceService.rollbackWorkflowInstance(active.getInstanceId(),
                    nodeIndex, nodeIndex - 1, WorkflowAction.REJECT.getCode(), userId, operName, opinion, operName);
            applyWorkflow(current, instance);
            return writeDate;
        });
        updateWorkflowState(current, operName, writeWitnessDate);
        notificationService.syncInternalWitnessPlan(planId);
        return selectInternalWitnessPlanById(planId, userId);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public SfInternalWitnessPlan rollbackInternalWitnessPlan(Long planId, SfInternalWitnessPlan request,
            String operName, Long userId)
    {
        String targetNodeCode = StringUtils.trimToEmpty(
                request == null ? null : request.getRollbackTargetNodeCode());
        if (StringUtils.isBlank(targetNodeCode))
        {
            throw new ServiceException("请选择回退节点");
        }
        SfInternalWitnessPlan current = requireLockedExisting(planId);
        requireNodeActionStatus(current);
        SysWorkflowInstance instance = workflowInstanceService.withLockedWorkflowInstance(FORM_KEY,
                current.getWorkflowInstanceId(), userId, () -> {
            SysWorkflowInstance active = requireWorkflowInstance(current);
            requireCurrentAssignee(active, userId);
            return workflowInstanceService.rollbackWorkflowInstance(active.getInstanceId(),
                    currentNodeIndex(active), targetNodeCode, userId, operName,
                    request == null ? null : request.getWorkflowOpinion(), operName);
        });
        applyWorkflow(current, instance);
        updateWorkflowState(current, operName, false);
        notificationService.syncInternalWitnessPlan(planId);
        return selectInternalWitnessPlanById(planId, userId);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public int withdrawInternalWitnessPlanByIds(Long[] planIds, String operName, Long userId)
    {
        requireIds(planIds, "请选择要撤回的厂内见证计划");
        lockNuclearSources(Arrays.asList(planIds));
        int rows = 0;
        for (Long planId : planIds)
        {
            SfInternalWitnessPlan current = requireLockedExisting(planId);
            requireNodeActionStatus(current);
            SysWorkflowInstance active = requireWorkflowInstance(current);
            SysWorkflowInstance instance = workflowInstanceService.withdrawWorkflowInstance(active.getInstanceId(),
                    userId, operName, operName);
            applyWorkflow(current, instance);
            updateWorkflowState(current, operName, false);
            notificationService.syncInternalWitnessPlan(planId);
            rows++;
        }
        return rows;
    }

    @Override
    // 历史聚合在本次查询内复用实例读取，保留任务、日志、沟通记录的原有校验。
    @Transactional(propagation = Propagation.SUPPORTS, readOnly = true)
    public JSONObject selectWorkflowHistory(Long planId)
    {
        SfInternalWitnessPlan plan = requireExisting(planId);
        JSONObject result = new JSONObject();
        JSONArray rounds = new JSONArray();
        result.put("rounds", rounds);
        if (plan.getWorkflowInstanceId() == null)
        {
            result.put("logs", List.of());
            result.put("messages", List.of());
            return result;
        }
        SysWorkflowInstance instance = workflowInstanceService.selectWorkflowInstanceById(plan.getWorkflowInstanceId());
        if (instance == null)
        {
            throw new ServiceException("流程实例不存在");
        }
        result.put("instanceStartTime", instance.getCreateTime());
        result.put("instanceEndTime", instance.getUpdateTime());
        result.put("logs", workflowInstanceService.selectWorkflowLogsByInstanceId(instance.getInstanceId()));
        result.put("messages", workflowInstanceService.selectWorkflowMessagesByInstanceId(instance.getInstanceId(), null));
        Map<Integer, JSONObject> grouped = new LinkedHashMap<>();
        List<SysWorkflowTask> tasks = workflowInstanceService.selectWorkflowTaskHistory(instance.getInstanceId());
        for (SysWorkflowTask task : tasks == null ? List.<SysWorkflowTask>of() : tasks)
        {
            JSONObject round = grouped.computeIfAbsent(task.getNodeRound(), ignored -> workflowRound(task));
            round.getJSONArray("tasks").add(workflowTask(task));
        }
        rounds.addAll(grouped.values());
        return result;
    }

    @Override
    public SfInternalWitnessPlan copyInternalWitnessPlan(Long planId)
    {
        // 只准备前端可编辑草稿，不写库，也不复制来源、流程、关联单据和审计状态。
        SfInternalWitnessPlan source = requireExisting(planId);
        SfInternalWitnessPlan copy = new SfInternalWitnessPlan();
        copy.setSourceType(SfInternalWitnessPlanSourceType.MANUAL.getCode());
        copy.setTemplateId(source.getTemplateId());
        copy.setJobNo(source.getJobNo());
        copy.setProjectName(source.getProjectName());
        copy.setProductType(source.getProductType());
        copy.setPlanBasis(source.getPlanBasis());
        copy.setComponentName(source.getComponentName());
        copy.setPlanProcessValue(source.getPlanProcessValue());
        copy.setPlanProcessName(source.getPlanProcessName());
        copy.setWitnessPointValue(source.getWitnessPointValue());
        copy.setWitnessPointName(source.getWitnessPointName());
        copy.setWitnessPointType(SfInternalWitnessPointType.W.getValue());
        copy.setSourcePointName(source.getSourcePointName());
        copy.setPlannedWitnessDate(source.getPlannedWitnessDate());
        copy.setNoticeDays(source.getNoticeDays());
        copy.setOwnerUserId(source.getOwnerUserId());
        copy.setOwnerName(source.getOwnerName());
        copy.setIsAb(source.getIsAb());
        copy.setIsNuclear(source.getIsNuclear());
        copy.setWorkAreaValue(source.getWorkAreaValue());
        copy.setWorkAreaName(source.getWorkAreaName());
        copy.setMatchOffset(source.getMatchOffset());
        copy.setOnlineFlowFlag(source.getOnlineFlowFlag());
        copy.setResponsibleAreaJson(source.getResponsibleAreaJson());
        copy.setReason(source.getReason());
        copy.setAttachmentJson(source.getAttachmentJson());
        copy.setRemark(source.getRemark());
        fillOwnerDisplayNames(List.of(copy));
        return copy;
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public int insertInternalWitnessPlan(SfInternalWitnessPlan plan, String operName)
    {
        prepareForSave(plan, operName, true);
        if (hasDuplicatePlan(plan))
        {
            throw new ServiceException("厂内见证计划已存在，请勿重复创建");
        }
        plan.setActiveKey(buildActiveKey(plan));
        try
        {
            return insertPreparedPlan(plan, false);
        }
        catch (DuplicateKeyException e)
        {
            throw new ServiceException("厂内见证计划已存在，请勿重复创建");
        }
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public int insertInternalWitnessPlan(SfInternalWitnessPlan plan, String operName, boolean confirmDuplicate)
    {
        prepareForSave(plan, operName, true);
        if (!confirmDuplicate && hasDuplicatePlan(plan))
        {
            throw duplicateConflict();
        }
        plan.setActiveKey(confirmDuplicate ? buildSaltedActiveKey(plan) : buildActiveKey(plan));
        return insertPreparedPlan(plan, !confirmDuplicate);
    }

    private int insertPreparedPlan(SfInternalWitnessPlan plan, boolean translateDuplicateConflict)
    {
        int rows;
        try
        {
            rows = internalWitnessPlanMapper.insertInternalWitnessPlan(plan);
        }
        catch (DuplicateKeyException e)
        {
            if (translateDuplicateConflict)
            {
                throw duplicateConflict();
            }
            throw e;
        }
        if (rows > 0)
        {
            documentArchiveService.afterInternalPlanSaved(plan.getPlanId(), null, plan.getAttachmentJson(), true,
                    plan.getCreateBy());
            notificationService.syncInternalWitnessPlan(plan.getPlanId());
            supervisionAgreementService.refreshDecomposeStatusByJobNos(Arrays.asList(plan.getJobNo()));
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
        plan.setSerialNo(current.getSerialNo());
        // 普通编辑不得覆盖由历史流程引用和见证通知联动维护的服务端状态。
        plan.setPlanStatus(current.getPlanStatus());
        plan.setWorkflowInstanceId(current.getWorkflowInstanceId());
        plan.setSourceType(current.getSourceType());
        if (!Objects.equals(current.getSourceType(), SfInternalWitnessPlanSourceType.MANUAL.getCode()))
        {
            // 自动来源的产品类型是创建时快照，编辑接口不得改写；历史空值也保持为空。
            plan.setProductType(current.getProductType());
        }
        String currentDuplicateKey = buildActiveKey(current);
        String currentActiveKey = current.getActiveKey();
        prepareForSave(plan, operName, false, current.getWitnessPointType());
        if (Objects.equals(currentDuplicateKey, buildActiveKey(plan)))
        {
            // 已确认重复创建或历史同点计划可以维护非判重字段，保留各自唯一键。
            plan.setActiveKey(currentActiveKey);
        }
        else if (hasOtherDuplicatePlan(plan, plan.getPlanId()))
        {
            throw new ServiceException("厂内见证计划已存在，请勿重复创建");
        }
        int rows;
        try
        {
            rows = internalWitnessPlanMapper.updateInternalWitnessPlan(plan);
        }
        catch (DuplicateKeyException e)
        {
            throw new ServiceException("厂内见证计划已存在，请勿重复创建");
        }
        if (rows > 0)
        {
            documentArchiveService.afterInternalPlanSaved(plan.getPlanId(), current.getAttachmentJson(),
                    plan.getAttachmentJson(), false, operName);
            notificationService.syncInternalWitnessPlan(plan.getPlanId());
            supervisionAgreementService.refreshDecomposeStatusByJobNos(
                Arrays.asList(current.getJobNo(), plan.getJobNo()));
        }
        return rows;
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public int deleteInternalWitnessPlanByIds(Long[] planIds, String operName)
    {
        requireIds(planIds, "请选择要删除的厂内见证计划");
        lockNuclearSources(Arrays.asList(planIds));
        List<Long> draftWorkflowInstanceIds = new ArrayList<>();
        Set<String> affectedJobNos = new HashSet<>();
        for (Long planId : planIds)
        {
            SfInternalWitnessPlan plan = requireLockedExisting(planId);
            if (plan.getBatchId() != null && !new HashSet<>(java.util.Arrays.asList(planIds)).containsAll(
                    internalWitnessPlanMapper.selectBatchPlans(plan.getBatchId()).stream().map(SfInternalWitnessPlan::getPlanId).toList()))
                throw new ServiceException("固定批次不允许删除部分计划，请选择完整批次");
            validateDeleteState(plan, draftWorkflowInstanceIds);
            affectedJobNos.add(plan.getJobNo());
        }
        deleteDraftWorkflowInstances(draftWorkflowInstanceIds);
        int rows = internalWitnessPlanMapper.softDeleteInternalWitnessPlanByIds(planIds, operName);
        for (Long planId : planIds)
        {
            notificationService.syncInternalWitnessPlan(planId);
        }
        supervisionAgreementService.refreshDecomposeStatusByJobNos(affectedJobNos);
        return rows;
    }

    /**
     * 手工关闭前先锁定并校验整批计划，所有记录通过后再统一写状态，避免部分关闭。
     */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public int manuallyCloseInternalWitnessPlanByIds(Long[] planIds, String operName)
    {
        requireIds(planIds, "请选择要手工关闭的厂内见证计划");
        List<Long> normalizedIds = Arrays.stream(planIds).peek(planId -> {
            if (planId == null || planId <= 0)
            {
                throw new ServiceException("厂内见证计划ID必须为正整数");
            }
        }).distinct().sorted().toList();
        lockNuclearSources(normalizedIds);
        List<SfInternalWitnessPlan> plans = new ArrayList<>();
        for (Long planId : normalizedIds)
        {
            SfInternalWitnessPlan plan = requireLockedExisting(planId);
            String label = internalWitnessPlanDeleteLabel(plan);
            if (!Objects.equals(plan.getPlanStatus(), SfInternalWitnessPlanStatus.NOTICE_COMPLETED.getCode()))
            {
                throw new ServiceException(label + "当前状态不是“见证通知已完成”，不能手工关闭");
            }
            if (witnessNoticeMapper.selectLatestWitnessNoticeByInternalPlanId(planId) == null)
            {
                throw new ServiceException(label + "没有有效见证通知单，不能手工关闭");
            }
            if (witnessNoticeMapper.countNonTerminalWitnessNoticesByInternalPlanId(planId) > 0)
            {
                throw new ServiceException(label + "仍有未完成或未取消的见证通知单，不能手工关闭");
            }
            plans.add(plan);
        }

        Set<String> affectedJobNos = new LinkedHashSet<>();
        for (SfInternalWitnessPlan plan : plans)
        {
            SfInternalWitnessPlan state = new SfInternalWitnessPlan();
            state.setPlanId(plan.getPlanId());
            state.setWorkflowInstanceId(plan.getWorkflowInstanceId());
            state.setPlanStatus(SfInternalWitnessPlanStatus.MANUALLY_CLOSED.getCode());
            state.setUpdateBy(operName);
            if (internalWitnessPlanMapper.updateWorkflowState(state) <= 0)
            {
                throw new ServiceException(internalWitnessPlanDeleteLabel(plan) + "手工关闭失败，请刷新后重试");
            }
            affectedJobNos.add(StringUtils.trimToEmpty(plan.getJobNo()));
            notificationService.syncInternalWitnessPlan(plan.getPlanId());
        }
        for (String jobNo : affectedJobNos)
        {
            if (StringUtils.isNotBlank(jobNo))
            {
                SfInternalWitnessPlan source = plans.stream()
                        .filter(plan -> jobNo.equals(StringUtils.trimToEmpty(plan.getJobNo())))
                        .findFirst().orElseThrow();
                notificationService.notifyInternalWitnessJobManuallyClosed(jobNo, source.getPlanId(), operName);
            }
        }
        return plans.size();
    }

    private void validateDeleteState(SfInternalWitnessPlan plan, List<Long> draftWorkflowInstanceIds)
    {
        Integer status = plan.getPlanStatus();
        String label = internalWitnessPlanDeleteLabel(plan);
        SfInternalWitnessPlanStatus businessStatus = SfInternalWitnessPlanStatus.fromCode(status);
        if (businessStatus == null)
        {
            throw new ServiceException(label + (status == null ? "业务状态缺失" : "业务状态未知（" + status + "）") + "，不能删除");
        }
        if (Objects.equals(status, SfInternalWitnessPlanStatus.TO_ISSUE.getCode()))
        {
            requireNoActiveWitnessNotice(plan.getPlanId(), "删除");
            if (plan.getWorkflowInstanceId() == null)
            {
                return;
            }
            SysWorkflowInstance instance = workflowInstanceService.selectWorkflowInstanceById(plan.getWorkflowInstanceId());
            if (isRunningFirstNode(instance))
            {
                draftWorkflowInstanceIds.add(plan.getWorkflowInstanceId());
                return;
            }
        }
        if (Objects.equals(status, SfInternalWitnessPlanStatus.NOTICE_READY.getCode())
                && plan.getWorkflowInstanceId() == null)
        {
            requireNoOngoingWitnessNotice(plan.getPlanId(), "删除");
            return;
        }
        if (Objects.equals(status, SfInternalWitnessPlanStatus.NOTICE_COMPLETED.getCode()))
        {
            return;
        }
        throw new ServiceException(label + "业务状态为“" + businessStatus.getLabel() + "”，不能删除");
    }

    private void deleteDraftWorkflowInstances(List<Long> workflowInstanceIds)
    {
        if (!workflowInstanceIds.isEmpty())
        {
            workflowInstanceService.deleteWorkflowInstanceByIds(workflowInstanceIds.toArray(Long[]::new));
        }
    }

    private boolean isRunningFirstNode(SysWorkflowInstance instance)
    {
        return instance != null
                && Integer.valueOf(WorkflowInstanceStatus.RUNNING.getCode()).equals(instance.getInstanceStatus())
                && (instance.getCurrentNodeIndex() == null || instance.getCurrentNodeIndex() <= 0);
    }

    private String internalWitnessPlanDeleteLabel(SfInternalWitnessPlan plan)
    {
        String number = StringUtils.isEmpty(plan.getJobNo()) ? "ID=" + plan.getPlanId()
                : "工号=" + plan.getJobNo() + "，ID=" + plan.getPlanId();
        return "厂内见证计划【" + number + "】";
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public int updateAttachmentJson(Long planId, String attachmentJson, String operName)
    {
        if (planId == null)
        {
            throw new ServiceException("请选择要管理附件的厂内见证计划");
        }
        SfInternalWitnessPlan plan = requireLockedExisting(planId);
        if (Objects.equals(plan.getPlanStatus(), SfInternalWitnessPlanStatus.MANUALLY_CLOSED.getCode()))
        {
            throw new ServiceException("手工关闭的厂内见证计划不能修改附件");
        }
        int rows = internalWitnessPlanMapper.updateAttachmentJson(planId, attachmentJson, operName);
        if (rows > 0)
            documentArchiveService.afterInternalPlanSaved(planId, plan.getAttachmentJson(), attachmentJson, false,
                    operName);
        return rows;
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
            if (Objects.equals(plan.getPlanStatus(), SfInternalWitnessPlanStatus.MANUALLY_CLOSED.getCode()))
            {
                addBackTemplateRow(result, plan, null, BACK_RESULT_FAILED, "不可反存", "手工关闭的厂内见证计划不能反存模板");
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
        Map<List<String>, BackTemplateCandidate> candidates = new LinkedHashMap<>();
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

    private List<String> backTemplateKey(SfWitnessPointTemplate template)
    {
        return List.of(text(template.getProductType()), String.valueOf(template.getIsNuclear()),
                text(template.getWorkAreaValue()), text(template.getComponentName()),
                text(template.getWitnessPointValue()), text(template.getPlanProcessValue()));
    }

    private SfWitnessPointTemplate buildBackTemplate(String productType, SfInternalWitnessPlan plan, DictSnapshot workArea)
    {
        SfWitnessPointTemplate template = new SfWitnessPointTemplate();
        template.setProductType(productType);
        // 回写模板以计划上的是否核电为准；升级前未回填的空值仍按“核电计划来源即核电”兜底。
        template.setIsNuclear(plan.getIsNuclear() != null ? plan.getIsNuclear()
                : plan.getSourceType() != null && plan.getSourceType() == 0 ? 1 : 0);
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
            missing.add("部件名称");
        }
        if (StringUtils.isBlank(template.getWitnessPointValue()))
        {
            missing.add("见证点");
        }
        if (StringUtils.isBlank(template.getPlanProcessValue()))
        {
            missing.add("工序名称");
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
    public int createFromNuclearPlans(SfInternalWitnessNuclearCreateRequest request, String operName)
    {
        int rows = 0;
        for (SfInternalWitnessPlan plan : buildNuclearCreatePlans(request))
        {
            rows += insertInternalWitnessPlan(plan, operName);
        }
        return rows;
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public int createFromNuclearPlans(SfInternalWitnessNuclearCreateRequest request, String operName,
            boolean confirmDuplicate)
    {
        return insertPlanBatch(buildNuclearCreatePlans(request), operName, confirmDuplicate);
    }

    /** 预校验只读重查当前计划与协议；创建仍独立重查，避免把预校验当作写入凭据。 */
    @Override
    public void validateNuclearTargetJobs(SfInternalWitnessNuclearJobsValidateRequest request)
    {
        if (request == null || request.getSourcePlanId() == null)
        {
            throw new ServiceException("请选择核电质量计划");
        }
        List<String> jobNos = normalizeRequiredTexts(request.getJobNos(), "请指定工号");
        SfInternalWitnessPlan snapshot = requireNuclearSourceSnapshot(request.getSourcePlanId());
        validateNuclearTargetAgreements(jobNos, StringUtils.trimToEmpty(snapshot.getProductType()));
    }

    private List<SfInternalWitnessPlan> buildNuclearCreatePlans(SfInternalWitnessNuclearCreateRequest request)
    {
        if (request == null || request.getSelectedCandidateKeys() == null)
            return buildNuclearCandidates(request, false);
        List<String> keys = normalizeRequiredTexts(request.getSelectedCandidateKeys(), "请勾选要创建的见证计划");
        Map<String, SfInternalWitnessPlan> candidates = buildNuclearCandidates(request, true).stream()
                .collect(java.util.stream.Collectors.toMap(SfInternalWitnessPlan::getCandidateKey,
                        Function.identity(), (left, right) -> left, LinkedHashMap::new));
        List<SfInternalWitnessPlan> selected = new ArrayList<>();
        for (String key : keys)
        {
            SfInternalWitnessPlan candidate = candidates.get(key);
            if (candidate == null)
                throw new ServiceException("创建预览候选已变化，请刷新预览后重新勾选");
            selected.add(candidate);
        }
        return selected;
    }

    @Override
    public List<SfInternalWitnessPlan> previewNuclearPlans(SfInternalWitnessNuclearCreateRequest request)
    {
        return buildNuclearCandidates(request, true);
    }

    /** 预览与所选创建共用重建过程；旧请求保持原来的一点一工号语义。 */
    private List<SfInternalWitnessPlan> buildNuclearCandidates(SfInternalWitnessNuclearCreateRequest request,
            boolean matchDates)
    {
        if (request == null || request.getSourcePlanId() == null)
        {
            throw new ServiceException("请选择核电质量计划");
        }
        List<String> selectedKeys = normalizeRequiredTexts(request.getSourceRowKeys(), "请选择要创建的见证点");
        List<String> jobNos = normalizeRequiredTexts(request.getJobNos(), "请指定工号");
        Map<String, SfInternalWitnessPlan> candidates = selectNuclearPointOptions(request.getSourcePlanId()).stream()
                .collect(java.util.stream.Collectors.toMap(SfInternalWitnessPlan::getSourceRowKey,
                        Function.identity(), (left, right) -> left, LinkedHashMap::new));
        List<SfInternalWitnessPlan> selected = new ArrayList<>();
        for (String sourceRowKey : selectedKeys)
        {
            SfInternalWitnessPlan candidate = candidates.get(sourceRowKey);
            if (candidate == null)
            {
                throw new ServiceException("核电质量计划候选点已变化，请返回上一步重新选择");
            }
            if (StringUtils.length(candidate.getRemark()) > 500)
            {
                throw new ServiceException("备注长度不能超过500个字符");
            }
            selected.add(candidate);
        }

        selected.sort(Comparator.comparing(SfInternalWitnessPlan::getSerialNo, NuclearWitnessSequence::compareForDisplay));
        String productType = StringUtils.trimToEmpty(selected.get(0).getProductType());
        Map<String, SfSupervisionAgreement> agreements = validateNuclearTargetAgreements(jobNos, productType);
        List<SfInternalWitnessPlan> plans = new ArrayList<>();
        for (String jobNo : jobNos)
        {
            SfSupervisionAgreement agreement = agreements.get(jobNo);
            List<SfInternalWitnessPlan> sourceRows = matchDates
                    ? internalWitnessPlanMapper.selectAgreementRelatedPlanRows(jobNo) : List.of();
            for (SfInternalWitnessPlan candidate : selected)
            {
                boolean matched = false;
                for (SfInternalWitnessPlan sourceRow : sourceRows == null ? List.<SfInternalWitnessPlan>of() : sourceRows)
                {
                    if (candidate.getTemplateId() != null && matchesRelatedPlanSource(jobNo, productType,
                            candidate.getWorkAreaValue(), candidate.getComponentName(), candidate.getPlanProcessValue(), sourceRow))
                    {
                        SfInternalWitnessPlan plan = copyNuclearCandidate(candidate, agreement);
                        applyMatchedPlanDates(plan, sourceRow, candidate.getMatchOffset());
                        plan.setCandidateKey(nuclearCandidateKey(candidate, jobNo, sourceRow));
                        plans.add(plan);
                        matched = true;
                    }
                }
                if (!matched)
                {
                    SfInternalWitnessPlan plan = copyNuclearCandidate(candidate, agreement);
                    plan.setCandidateKey(nuclearCandidateKey(candidate, jobNo, null));
                    plans.add(plan);
                }
            }
        }
        return plans;
    }

    /** 日期来源身份只进入预览标识；持久化仍引用原核电计划和核电见证点。 */
    private String nuclearCandidateKey(SfInternalWitnessPlan candidate, String jobNo, SfInternalWitnessPlan sourceRow)
    {
        return BusinessIntegrity.sign("internal-plan-candidate-v1", JSONArray.of(jobNo, candidate.getSourceRowKey(),
                sourceRow == null ? null : sourceRow.getMatchedPlanSourceType(),
                sourceRow == null ? null : sourceRow.getSourcePlanId(),
                sourceRow == null ? null : sourceRow.getSourceDetailId()).toJSONString());
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public int createFromAgreement(SfInternalWitnessAgreementCreateRequest request, String operName)
    {
        int rows = 0;
        for (SfInternalWitnessPlan plan : buildAgreementCreatePlans(request))
        {
            rows += insertInternalWitnessPlan(plan, operName);
        }
        return rows;
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public int createFromAgreement(SfInternalWitnessAgreementCreateRequest request, String operName,
            boolean confirmDuplicate)
    {
        return insertPlanBatch(buildAgreementCreatePlans(request), operName, confirmDuplicate);
    }

    private List<SfInternalWitnessPlan> buildAgreementCreatePlans(SfInternalWitnessAgreementCreateRequest request)
    {
        if (request == null || request.getAgreementId() == null)
        {
            throw new ServiceException("请选择监造协议");
        }
        List<String> sourceRowKeys = normalizeRequiredTexts(request.getSourceRowKeys(), "请选择要创建的见证点");
        Map<String, SfInternalWitnessPlan> candidates = selectAgreementPointOptions(request.getAgreementId()).stream()
                .filter(item -> StringUtils.isNotBlank(item.getSourceRowKey()))
                .collect(java.util.stream.Collectors.toMap(SfInternalWitnessPlan::getSourceRowKey,
                        Function.identity(), (left, right) -> left, LinkedHashMap::new));
        List<SfInternalWitnessPlan> plans = new ArrayList<>();
        for (String sourceRowKey : sourceRowKeys)
        {
            SfInternalWitnessPlan candidate = candidates.get(sourceRowKey);
            if (candidate == null)
            {
                throw new ServiceException("监造协议候选见证点已变化，请重新选择");
            }
            plans.add(candidate);
        }
        return plans;
    }

    /** 先规范化并检查完整批次，再统一写入，避免部分成功后才发现重复。 */
    private int insertPlanBatch(List<SfInternalWitnessPlan> plans, String operName, boolean confirmDuplicate)
    {
        if (plans.isEmpty()) return 0;
        for (SfInternalWitnessPlan plan : plans) prepareForSave(plan, operName, true);
        List<String> jobs = plans.stream().map(SfInternalWitnessPlan::getJobNo).distinct().toList();
        List<SfInternalWitnessPlan> existing = plans.size() == 1
                ? internalWitnessPlanMapper.selectActiveInternalWitnessPlansByJobNo(jobs.get(0))
                : internalWitnessPlanMapper.selectActiveInternalWitnessPlansByJobNos(jobs);
        Set<String> duplicateKeys = new HashSet<>();
        for (SfInternalWitnessPlan row : existing == null ? List.<SfInternalWitnessPlan>of() : existing)
            duplicateKeys.add(buildActiveKey(row));
        boolean duplicateFound = false;
        for (SfInternalWitnessPlan plan : plans) duplicateFound |= !duplicateKeys.add(buildActiveKey(plan));
        if (duplicateFound && !confirmDuplicate) throw duplicateConflict();
        for (SfInternalWitnessPlan plan : plans)
            plan.setActiveKey(confirmDuplicate ? buildSaltedActiveKey(plan) : buildActiveKey(plan));
        if (plans.size() == 1) return insertPreparedPlan(plans.get(0), !confirmDuplicate);
        List<SfInternalWitnessPlan> inserted;
        try { inserted = internalWitnessPlanMapper.insertInternalWitnessPlans(plans); }
        catch (DuplicateKeyException error)
        {
            if (!confirmDuplicate) throw duplicateConflict();
            throw error;
        }
        Map<String, Long> ids = inserted.stream().collect(java.util.stream.Collectors.toMap(
                SfInternalWitnessPlan::getActiveKey, SfInternalWitnessPlan::getPlanId));
        if (ids.size() != plans.size()) throw new ServiceException("厂内见证计划批量写入失败");
        for (SfInternalWitnessPlan plan : plans) plan.setPlanId(ids.get(plan.getActiveKey()));
        for (SfInternalWitnessPlan plan : plans)
            documentArchiveService.afterInternalPlanSaved(plan.getPlanId(), null, plan.getAttachmentJson(), true, operName);
        // 全部计划已真实写入后再集中计算通知和协议分解状态，异常仍回滚整个业务事务。
        notificationService.syncInternalWitnessPlans(plans.stream().map(SfInternalWitnessPlan::getPlanId).toList());
        supervisionAgreementService.refreshDecomposeStatusByJobNos(jobs);
        return plans.size();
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
        return selectNuclearPlanOptions(filter, pageNum, pageSize, null);
    }

    @Override
    public List<Map<String, Object>> selectNuclearProjectOptions(String filter, Integer pageNum, Integer pageSize)
    {
        return internalWitnessPlanMapper.selectNuclearProjectOptions(OptionSearchUtils.normalizeFilter(filter),
                NuclearQualityPlanStatus.COMPLETED.getCode(), OptionSearchUtils.normalizePageSize(pageSize),
                OptionSearchUtils.pageOffset(pageNum, pageSize));
    }

    @Override
    public List<SfInternalWitnessPlan> selectNuclearPlanOptions(String filter, Integer pageNum, Integer pageSize,
            String projectName)
    {
        List<SfInternalWitnessPlan> plans = internalWitnessPlanMapper.selectNuclearPlanOptions(filter,
                NuclearQualityPlanStatus.COMPLETED.getCode(), OptionSearchUtils.normalizePageSize(pageSize),
                OptionSearchUtils.pageOffset(pageNum, pageSize), projectName);
        plans.forEach(this::fillNuclearPlanMatchLabel);
        return plans;
    }

    /** 核电计划下拉仅按 B、II 列标记是否存在可选 W/H。 */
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
                "notificationPoint2")
                || hasNuclearSelectablePoint(parseFormRows(formJson, "qualityRows"), "pointB");
    }

    private boolean hasNuclearSelectablePoint(JSONArray rows, String... pointKeys)
    {
        for (int i = 0; i < rows.size(); i++)
        {
            JSONObject row = rows.getJSONObject(i);
            for (String pointKey : pointKeys)
            {
                if (!extractNuclearCandidateTypes(row.getString(pointKey)).isEmpty())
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
        SfInternalWitnessPlan snapshot = requireNuclearSourceSnapshot(sourcePlanId);
        return nuclearPointOptions(snapshot);
    }

    /** 已有引用可读取原历史版本，不能复用只接受最新版的新建来源校验。 */
    private List<SfInternalWitnessPlan> nuclearPointOptions(SfInternalWitnessPlan snapshot)
    {
        return nuclearPointOptions(snapshot, internalWitnessPlanMapper.selectNuclearPlanFormJson(snapshot.getSourcePlanId()));
    }

    private List<SfInternalWitnessPlan> nuclearPointOptions(SfInternalWitnessPlan snapshot, String formJson)
    {
        NuclearWitnessSequence.validateSource(formJson, true);
        String productType = StringUtils.trimToEmpty(snapshot.getProductType());
        List<SfInternalWitnessPlan> values = new ArrayList<>();
        Map<String, List<SfWitnessPointTemplate>> templateCache = new LinkedHashMap<>();
        JSONArray processRows = parseFormRows(formJson, "processRows");
        for (int i = 0; i < processRows.size(); i++)
        {
            JSONObject row = processRows.getJSONObject(i);
            addNuclearPoints(values, snapshot, productType, row, i, "processRows",
                    templateCache,
                    "notificationPoint2", "II", "desc");
        }
        JSONArray qualityRows = parseFormRows(formJson, "qualityRows");
        for (int i = 0; i < qualityRows.size(); i++)
        {
            JSONObject row = qualityRows.getJSONObject(i);
            addNuclearPoints(values, snapshot, productType, row, i, "qualityRows",
                    templateCache,
                    "pointB", "B", "procedure");
        }
        values.sort(Comparator.comparing(SfInternalWitnessPlan::getSerialNo, NuclearWitnessSequence::compareForDisplay));
        return values;
    }

    @Override
    public List<Map<String, Object>> selectAgreementRecordOptions(String filter, Integer pageNum, Integer pageSize)
    {
        return supervisionAgreementMapper.selectAgreementRecordOptions(OptionSearchUtils.normalizeFilter(filter),
                OptionSearchUtils.normalizePageSize(pageSize), OptionSearchUtils.pageOffset(pageNum, pageSize));
    }

    @Override
    public List<SfInternalWitnessPlan> selectAgreementPointOptions(Long agreementId)
    {
        SfSupervisionAgreement agreement = requireAgreementById(agreementId);
        // 监造协议工号允许为空，但厂内见证计划工号必填，空工号协议不能作为生成来源。
        if (StringUtils.isBlank(agreement.getFactoryJobNoCapacity()))
        {
            throw new ServiceException("监造协议未维护厂内工号及容量，请先补填");
        }
        String productType = StringUtils.trimToEmpty(agreement.getProductType());
        if (StringUtils.isBlank(productType))
        {
            throw new ServiceException("监造协议未维护产品类型，请先补选");
        }
        // 产品类型可能来自客户资料，先按业务文本规则定位数据库中的原始产品类型，再精确查询模板。
        List<SfWitnessPointTemplate> templates = selectAgreementTemplates(productType);
        if (templates == null || templates.isEmpty())
        {
            throw new ServiceException("监造协议产品类型[" + productType + "]已无有效见证点模板");
        }
        // 先按工号读取两个计划来源，再在内存按业务文本归一化结果匹配，避免客户符号和空格差异漏数。
        List<SfInternalWitnessPlan> sourceRows = internalWitnessPlanMapper.selectAgreementRelatedPlanRows(
                StringUtils.trimToEmpty(agreement.getFactoryJobNoCapacity()));
        // 候选数量随匹配结果增长，字典按类型在本次请求内只查一次，避免逐候选回库。
        Map<String, List<SfDictData>> dictCache = new HashMap<>();
        List<SfInternalWitnessPlan> points = new ArrayList<>();
        Set<Long> matchedTemplateIds = new HashSet<>();
        for (SfInternalWitnessPlan sourceRow : sourceRows == null ? List.<SfInternalWitnessPlan>of() : sourceRows)
        {
            for (SfWitnessPointTemplate template : templates)
            {
                if (matchesAgreementPlanSource(agreement, template, sourceRow))
                {
                    points.add(buildAgreementCandidate(agreement, template, sourceRow, dictCache));
                    matchedTemplateIds.add(template.getTemplateId());
                }
            }
        }
        // 计划匹配只负责补充来源和日期；未匹配模板仍须作为空日期候选供用户建点。
        for (SfWitnessPointTemplate template : templates)
        {
            if (!matchedTemplateIds.contains(template.getTemplateId()))
            {
                points.add(buildUnmatchedAgreementCandidate(agreement, template, dictCache));
            }
        }
        fillOwnerDisplayNames(points);
        return points;
    }

    private List<SfWitnessPointTemplate> selectAgreementTemplates(String productType)
    {
        List<String> storedProductTypes = witnessPointTemplateMapper.selectActiveTemplateProductTypes();
        if (storedProductTypes == null || storedProductTypes.isEmpty())
        {
            return List.of();
        }
        return storedProductTypes.stream()
                .filter(stored -> sameRequiredBusinessText(productType, stored))
                .distinct()
                .flatMap(stored -> witnessPointTemplateMapper.selectTemplatesByProductType(stored).stream())
                .toList();
    }

    @Override
    public List<SfInternalWitnessPlan> selectDispatchJobOptions(String filter, Integer pageNum, Integer pageSize)
    {
        List<SfInternalWitnessPlan> jobs = internalWitnessPlanMapper.selectDispatchJobOptions(filter,
                OptionSearchUtils.normalizePageSize(pageSize), OptionSearchUtils.pageOffset(pageNum, pageSize));
        jobs.forEach(plan -> applyAgreementPrimaryOwner(plan, plan.getOwnerName()));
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
        points.forEach(plan -> applyAgreementPrimaryOwner(plan, plan.getOwnerName()));
        fillOwnerDisplayNames(points);
        return points;
    }

    @Override
    public List<Map<String, Object>> selectJobOptions(String filter, Integer pageNum, Integer pageSize)
    {
        return internalWitnessPlanMapper.selectJobOptions(OptionSearchUtils.normalizeFilter(filter),
                OptionSearchUtils.normalizePageSize(pageSize), OptionSearchUtils.pageOffset(pageNum, pageSize));
    }

    @Override
    public List<Map<String, Object>> selectAgreementJobOptions(String filter, Integer pageNum, Integer pageSize,
            String productType)
    {
        // 显式空类型不能退化成不限制类型的查询；未传参数的旧调用仍保持兼容。
        if (productType != null && StringUtils.isBlank(productType))
        {
            return List.of();
        }
        return supervisionAgreementMapper.selectAgreementJobOptions(OptionSearchUtils.normalizeFilter(filter),
                OptionSearchUtils.normalizePageSize(pageSize), OptionSearchUtils.pageOffset(pageNum, pageSize),
                productType == null ? null : productType.trim());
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
            fillOwner(option, row.getCreateUserId(), row.getCreateBy());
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

    /** 同源写操作按来源ID先锁质量计划，再锁见证计划，串行化创建、编辑和下达/撤回。 */
    private void lockNuclearSources(List<Long> ids)
    {
        ids.stream().filter(Objects::nonNull).map(internalWitnessPlanMapper::selectInternalWitnessPlanById)
                .filter(Objects::nonNull).filter(row -> Integer.valueOf(0).equals(row.getSourceType()))
                .map(SfInternalWitnessPlan::getSourcePlanId).filter(Objects::nonNull).distinct().sorted()
                .forEach(sourceId -> nuclearQualityPlanMapper.selectNuclearQualityPlanByIdForUpdate(sourceId));
    }

    /** 在任何批次及流程写入前检查完整前序；旧记录不回填字段，始终使用原来源版本。 */
    private Map<Long, String> requireNuclearIssueOrder(List<SfInternalWitnessPlan> plans)
    {
        Map<Long, String> sequences = new LinkedHashMap<>();
        Map<Long, List<SfInternalWitnessPlan>> bySource = plans.stream()
                .filter(plan -> Integer.valueOf(0).equals(plan.getSourceType()))
                .collect(java.util.stream.Collectors.groupingBy(plan -> {
                    if (plan.getSourcePlanId() == null) throw new ServiceException("核电计划缺少来源，不能下达");
                    return plan.getSourcePlanId();
                }, LinkedHashMap::new, java.util.stream.Collectors.toList()));
        for (var entry : bySource.entrySet())
        {
            SfInternalWitnessPlan snapshot = internalWitnessPlanMapper.selectNuclearPlanSnapshot(entry.getKey());
            if (snapshot == null) throw new ServiceException("原核电质量计划不存在，不能下达");
            String formJson = internalWitnessPlanMapper.selectNuclearPlanFormJson(entry.getKey());
            List<SfInternalWitnessPlan> candidates = nuclearPointOptions(snapshot, formJson);
            for (String job : entry.getValue().stream().map(SfInternalWitnessPlan::getJobNo).distinct().toList())
            {
                List<SfInternalWitnessPlan> selected = entry.getValue().stream().filter(plan -> Objects.equals(job, plan.getJobNo())).toList();
                List<SfInternalWitnessPlan> existing = internalWitnessPlanMapper.selectNuclearSequencePlans(entry.getKey(), job);
                sequences.putAll(NuclearWitnessSequence.requireOrder(selected, candidates, existing, formJson));
            }
        }
        return sequences;
    }

    private SfInternalWitnessPlan requireLockedExisting(Long planId)
    {
        if (planId == null)
        {
            throw new ServiceException("Please select an internal witness plan");
        }
        lockNuclearSources(List.of(planId));
        SfInternalWitnessPlan plan = internalWitnessPlanMapper.selectInternalWitnessPlanByIdForUpdate(planId);
        if (plan == null)
        {
            throw new ServiceException("Internal witness plan does not exist");
        }
        return plan;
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
        if (status == SfInternalWitnessPlanStatus.TO_ISSUE
                || status == SfInternalWitnessPlanStatus.LEGACY_CONFIRMING
                || status == SfInternalWitnessPlanStatus.NOTICE_READY
                || status == SfInternalWitnessPlanStatus.NOTICE_COMPLETED)
        {
            if (status == SfInternalWitnessPlanStatus.NOTICE_READY
                    || status == SfInternalWitnessPlanStatus.NOTICE_COMPLETED)
            {
                requireNoOngoingWitnessNotice(plan.getPlanId(), "编辑");
            }
            return;
        }
        if (status == SfInternalWitnessPlanStatus.WAIT_EXECUTION || status == SfInternalWitnessPlanStatus.EXECUTING)
        {
            throw new ServiceException("厂内见证计划已发起见证通知单，不能直接编辑");
        }
        throw new ServiceException("厂内见证计划已终态，不能直接编辑");
    }

    private void requireNoActiveWitnessNotice(Long planId, String action)
    {
        if (witnessNoticeMapper.selectActiveWitnessNoticeByInternalPlanId(planId) != null)
        {
            throw new ServiceException("厂内见证计划已关联有效见证通知单，不能" + action);
        }
    }

    private void requireNoOngoingWitnessNotice(Long planId, String action)
    {
        if (witnessNoticeMapper.selectOngoingWitnessNoticeByInternalPlanId(planId) != null)
        {
            throw new ServiceException("厂内见证计划已有进行中的见证通知单，不能" + action);
        }
    }

    private void requireStatus(SfInternalWitnessPlan plan, SfInternalWitnessPlanStatus status)
    {
        if (plan == null || !Objects.equals(plan.getPlanStatus(), status.getCode()))
        {
            throw new ServiceException("当前厂内见证计划状态不能执行该操作");
        }
    }

    /** 旧冻结流程允许用历史编码1继续办理；状态已归一的旧节点则使用当前编码2。 */
    private void requireLegacyConfirmStatus(SfInternalWitnessPlan plan)
    {
        Integer status = plan == null ? null : plan.getPlanStatus();
        if (!Objects.equals(status, SfInternalWitnessPlanStatus.LEGACY_CONFIRMING.getCode())
                && !Objects.equals(status, SfInternalWitnessPlanStatus.NOTICE_READY.getCode()))
        {
            throw new ServiceException("当前厂内见证计划状态不能执行该操作");
        }
    }

    /** 驳回、回退和撤回只属于旧冻结确认节点或当前待发通知单人工节点。 */
    private void requireNodeActionStatus(SfInternalWitnessPlan plan)
    {
        Integer status = plan == null ? null : plan.getPlanStatus();
        if (!Objects.equals(status, SfInternalWitnessPlanStatus.LEGACY_CONFIRMING.getCode())
                && !Objects.equals(status, SfInternalWitnessPlanStatus.NOTICE_READY.getCode()))
        {
            throw new ServiceException("当前厂内见证计划状态不能执行该操作");
        }
    }

    private SysWorkflowInstance requireWorkflowInstance(SfInternalWitnessPlan plan)
    {
        SysWorkflowInstance instance = plan == null || plan.getWorkflowInstanceId() == null ? null
                : workflowInstanceService.selectWorkflowInstanceById(plan.getWorkflowInstanceId());
        if (instance == null)
        {
            throw new ServiceException("流程实例不存在");
        }
        if (!Integer.valueOf(WorkflowInstanceStatus.RUNNING.getCode()).equals(instance.getInstanceStatus()))
        {
            throw new ServiceException("流程实例已结束，不能执行该操作");
        }
        return instance;
    }

    private void requireCurrentAssignee(SysWorkflowInstance instance, Long userId)
    {
        if (userId == null || !workflowInstanceService.isCurrentAssignee(FORM_KEY, instance.getInstanceId(), userId))
        {
            throw new ServiceException("当前用户不是该节点办理人，不能执行该操作");
        }
    }

    private void requireCanIssue(SysWorkflowInstance instance, Long userId, boolean hasDraftSubmitPermission)
    {
        // 首节点明确人员或所有人策略均由流程判权；仅旧无办理人配置兼容新增/编辑权限。
        if (userId == null)
        {
            throw new ServiceException("当前用户没有办理人权限，不能下达");
        }
        if (instance != null && hasCurrentPendingWorkflowTasks(instance))
        {
            requireCurrentAssignee(instance, userId);
            return;
        }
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
        if (instance == null || instance.getCurrentNodeRound() == null)
        {
            return false;
        }
        List<SysWorkflowTask> tasks = workflowInstanceService.selectWorkflowTaskHistory(instance.getInstanceId());
        return tasks != null && tasks.stream().anyMatch(task ->
                Objects.equals(task.getNodeRound(), instance.getCurrentNodeRound())
                        && Objects.equals(task.getRecordType(), TASK_RECORD_TYPE)
                        && Objects.equals(task.getTaskStatus(), TASK_STATUS_PENDING));
    }

    /** 下达和旧确认只有在下一人工节点真实生成待办后才写回业务状态。 */
    private void requireCurrentNodePendingTasks(SysWorkflowInstance instance)
    {
        if (instance == null || Integer.valueOf(WorkflowInstanceStatus.COMPLETED.getCode()).equals(instance.getInstanceStatus()))
        {
            return;
        }
        // 单条推进已集中写入，直接核对真实待办数；批次回调在统一落库前使用同一锁定上下文。
        boolean hasPending = com.liangyu.system.utils.WitnessNoticeBatchContext.active()
                ? hasCurrentPendingWorkflowTasks(instance)
                : workflowTaskMapper.countPendingWorkflowTasks(instance.getInstanceId(), instance.getCurrentNodeRound(),
                        TASK_RECORD_TYPE, TASK_STATUS_PENDING) > 0;
        if (!hasPending)
        {
            throw new ServiceException("流程进入「" + StringUtils.defaultString(instance.getCurrentNodeName())
                    + "」后未生成办理待办，请检查该节点办理人配置");
        }
    }

    private void applyWorkflow(SfInternalWitnessPlan plan, SysWorkflowInstance instance)
    {
        plan.setWorkflowInstanceId(instance.getInstanceId());
        plan.setCurrentNodeCode(instance.getCurrentNodeCode());
        plan.setCurrentNodeName(instance.getCurrentNodeName());
        plan.setCurrentNodeType(instance.getCurrentNodeType());
        plan.setCurrentAssigneeName(instance.getCurrentAssigneeName());
        if (plan.getPlanStatus() == null || plan.getPlanStatus() <= SfInternalWitnessPlanStatus.NOTICE_READY.getCode())
        {
            plan.setPlanStatus(statusByWorkflow(instance));
        }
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

    /** 旧确认节点保留内部路由编码，标签和筛选统一归入“待发通知单”。 */
    private int statusByWorkflow(SysWorkflowInstance instance)
    {
        if (Integer.valueOf(WorkflowInstanceStatus.COMPLETED.getCode()).equals(instance.getInstanceStatus()))
        {
            return SfInternalWitnessPlanStatus.WAIT_EXECUTION.getCode();
        }
        JSONObject node = currentNode(instance);
        if (nodeHasSection(node, SECTION_AREA_CONFIRM))
        {
            return SfInternalWitnessPlanStatus.LEGACY_CONFIRMING.getCode();
        }
        if (nodeHasSection(node, SECTION_NOTICE_READY)
                || nodeHasAction(node, WorkflowAction.GENERATE_NOTICE.getCode()))
        {
            return SfInternalWitnessPlanStatus.NOTICE_READY.getCode();
        }
        return currentNodeIndex(instance) <= 0
                ? SfInternalWitnessPlanStatus.TO_ISSUE.getCode()
                : SfInternalWitnessPlanStatus.NOTICE_READY.getCode();
    }

    private boolean isInitialNode(SysWorkflowInstance instance)
    {
        return currentNodeIndex(instance) <= 0 && !isAreaConfirmNode(instance) && !isNoticeReadyNode(instance);
    }

    private boolean isAreaConfirmNode(SysWorkflowInstance instance)
    {
        return nodeHasSection(currentNode(instance), SECTION_AREA_CONFIRM);
    }

    private boolean isNoticeReadyNode(SysWorkflowInstance instance)
    {
        JSONObject node = currentNode(instance);
        return nodeHasSection(node, SECTION_NOTICE_READY)
                || nodeHasAction(node, WorkflowAction.GENERATE_NOTICE.getCode());
    }

    private int currentNodeIndex(SysWorkflowInstance instance)
    {
        return instance == null || instance.getCurrentNodeIndex() == null ? 0 : instance.getCurrentNodeIndex();
    }

    private JSONObject currentNode(SysWorkflowInstance instance)
    {
        JSONArray nodes = readNodes(instance == null ? null : instance.getConfigSnapshot());
        int index = currentNodeIndex(instance);
        return index >= 0 && index < nodes.size() ? nodes.getJSONObject(index) : new JSONObject();
    }

    private boolean nodeHasSection(JSONObject node, String sectionKey)
    {
        JSONArray keys = node == null ? null : node.getJSONArray("sectionKeys");
        if (keys == null)
        {
            return false;
        }
        for (int i = 0; i < keys.size(); i++)
        {
            if (sectionKey.equals(keys.getString(i)))
            {
                return true;
            }
        }
        return false;
    }

    private boolean nodeHasAction(JSONObject node, String action)
    {
        JSONArray actions = node == null ? null : node.getJSONArray("actions");
        return actions != null && actions.stream().anyMatch(action::equals);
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
            item.put("sectionKeys", node.getJSONArray("sectionKeys"));
            item.put("submitButtonText", node.getString("submitButtonText"));
            item.put("allowReject", WorkflowNodeActions.canReject(nodes, i));
            item.put("rollbackRule", node.get("rollbackRule"));
            result.add(item);
        }
        return result;
    }

    private String nodeCode(JSONObject node, int index)
    {
        String code = StringUtils.trimToEmpty(node == null ? null : node.getString("nodeCode"));
        if (StringUtils.isBlank(code))
        {
            code = StringUtils.trimToEmpty(node == null ? null : node.getString("code"));
        }
        return StringUtils.defaultIfEmpty(code, "NODE_" + (index + 1));
    }

    private boolean firstNodeHasAssignees(JSONArray nodes)
    {
        if (nodes == null || nodes.isEmpty())
        {
            return false;
        }
        JSONObject first = nodes.getJSONObject(0);
        // 元数据与首节点办理判权一致，所有人的空快照名单不代表未配置授权。
        if (first.get("operatorStrategy") != null
                && WorkflowOperatorStrategy.fromValue(first.get("operatorStrategy")) == WorkflowOperatorStrategy.ALL) return true;
        JSONArray assignees = first.getJSONArray("assignees");
        return assignees != null && !assignees.isEmpty();
    }

    private void enrichWorkflowSummary(SfInternalWitnessPlan plan, Long userId)
    {
        // 已启动记录始终读取实例冻结快照，未启动草稿才读取当前启用配置。
        if (plan == null)
        {
            return;
        }
        try
        {
            SysWorkflowInstance instance = plan.getWorkflowInstanceId() == null ? null
                    : workflowInstanceService.selectWorkflowInstanceById(plan.getWorkflowInstanceId());
            JSONArray nodes = instance == null ? readEnabledNodesOrEmpty() : readNodes(instance.getConfigSnapshot());
            plan.setWorkflowNodes(workflowNodes(nodes));
            if (instance != null)
            {
                applyWorkflow(plan, instance);
                enrichWorkflowButtons(plan, nodes, currentNodeIndex(instance));
                enrichCurrentTasks(plan, instance);
                plan.setCanOperate(userId != null && workflowInstanceService.isCurrentAssignee(FORM_KEY,
                        instance.getInstanceId(), userId));
                plan.setCanWithdraw(userId != null
                        && workflowInstanceService.canWithdrawWorkflowInstance(instance.getInstanceId(), userId));
            }
            else
            {
                enrichWorkflowButtons(plan, nodes, 0);
                plan.setCanOperate(userId != null && workflowInstanceService.isFirstNodeAssignee(FORM_KEY, userId));
                plan.setCanWithdraw(false);
            }
            plan.setCanReject(Boolean.TRUE.equals(plan.getCanReject()) && Boolean.TRUE.equals(plan.getCanOperate()));
        }
        catch (ServiceException ignored)
        {
            plan.setCanOperate(false);
            plan.setCanReject(false);
            plan.setCanWithdraw(false);
        }
    }

    /** 待下达详情默认带出当前启用工区配置中的全部人员，空配置返回空数组。 */
    private void enrichIssueAssignees(SfInternalWitnessPlan plan)
    {
        List<SfWorkAreaStaffUser> users = issueWorkAreaUsers(plan);
        List<Long> defaultIds = workAreaUserIds(users);
        plan.setDefaultIssueAssigneeUserIds(defaultIds);
        plan.setIssueAssigneeOptions(assigneeOptions(users));
    }

    /**
     * 下达通知写入通知型任务；记录只授予查看和阅读能力，不进入节点办理统计。
     */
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
            if (user != null && user.getUserId() != null)
            {
                usersById.putIfAbsent(user.getUserId(), user);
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

    /** 以锁定后的计划工区解析批量分组；未传分组时兼容单条通知人员字段。 */
    private List<Long> resolveIssueNoticeUserIds(SfInternalWitnessPlanIssueRequest request, String workAreaValue)
    {
        if (request == null || request.getGroups() == null || request.getGroups().isEmpty())
        {
            return normalizeIssueNoticeUserIds(request == null ? null : request.getNoticeUserIds());
        }
        Map<String, List<Long>> byWorkArea = new LinkedHashMap<>();
        for (SfInternalWitnessPlanIssueRequest.IssueGroup group : request.getGroups())
        {
            if (group == null)
            {
                continue;
            }
            String key = StringUtils.trimToEmpty(group.getWorkAreaValue());
            if (byWorkArea.putIfAbsent(key, normalizeIssueNoticeUserIds(group.getNoticeUserIds())) != null)
            {
                throw new ServiceException("同一工区不能重复提交通知人员");
            }
        }
        return byWorkArea.getOrDefault(StringUtils.trimToEmpty(workAreaValue), List.of());
    }

    private List<Long> normalizeIssueNoticeUserIds(List<Long> values)
    {
        LinkedHashSet<Long> normalized = new LinkedHashSet<>();
        for (Long value : values == null ? List.<Long>of() : values)
        {
            if (value != null)
            {
                normalized.add(value);
            }
        }
        return new ArrayList<>(normalized);
    }

    private List<SfWorkAreaStaffUser> issueWorkAreaUsers(SfInternalWitnessPlan plan)
    {
        if (plan == null || StringUtils.isBlank(plan.getWorkAreaValue()))
        {
            return List.of();
        }
        SfWorkAreaStaff config = workAreaStaffMapper.selectWorkAreaStaffByWorkArea(
                StringUtils.trimToEmpty(plan.getWorkAreaValue()));
        if (config == null || !"0".equals(config.getStatus()) || config.getConfigId() == null)
        {
            return List.of();
        }
        List<SfWorkAreaStaffUser> users = workAreaStaffMapper.selectWorkAreaStaffUsersByConfigId(config.getConfigId());
        return users == null ? List.of() : users;
    }

    private List<Long> workAreaUserIds(List<SfWorkAreaStaffUser> users)
    {
        LinkedHashSet<Long> values = new LinkedHashSet<>();
        for (SfWorkAreaStaffUser user : users == null ? List.<SfWorkAreaStaffUser>of() : users)
        {
            if (user != null && user.getUserId() != null)
            {
                values.add(user.getUserId());
            }
        }
        return new ArrayList<>(values);
    }

    private JSONArray assigneeOptions(List<SfWorkAreaStaffUser> users)
    {
        JSONArray options = new JSONArray();
        for (SfWorkAreaStaffUser user : users == null ? List.<SfWorkAreaStaffUser>of() : users)
        {
            if (user == null || user.getUserId() == null)
            {
                continue;
            }
            JSONObject option = new JSONObject();
            option.put("value", user.getUserId());
            option.put("label", firstNotBlank(user.getNickName(), user.getUserName(),
                    String.valueOf(user.getUserId())));
            options.add(option);
        }
        return options;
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
        for (String value : List.of(optionText(user.getNickName()), optionText(user.getUserName())))
        {
            if (keyword.equals(value))
            {
                return 0;
            }
            if (value.startsWith(keyword))
            {
                return 1;
            }
        }
        return 2;
    }

    private String optionText(String value)
    {
        return OptionSearchUtils.normalizeKeyword(value);
    }

    private Map<String, Object> toIssueAssigneeOption(SfWorkAreaStaffUser user)
    {
        return option(firstNotBlank(user.getNickName(), user.getUserName(), String.valueOf(user.getUserId())),
                user.getUserId());
    }

    private void enrichWithdrawPermission(SfInternalWitnessPlan plan, Long userId)
    {
        if (plan == null || plan.getWorkflowInstanceId() == null || userId == null)
        {
            if (plan != null)
            {
                plan.setCanWithdraw(false);
            }
            return;
        }
        plan.setCanWithdraw(workflowInstanceService.canWithdrawWorkflowInstance(plan.getWorkflowInstanceId(), userId));
    }

    private void enrichWorkflowButtons(SfInternalWitnessPlan plan, JSONArray nodes, int nodeIndex)
    {
        if (nodeIndex < 0 || nodeIndex >= nodes.size())
        {
            plan.setCanReject(false);
            return;
        }
        JSONObject node = nodes.getJSONObject(nodeIndex);
        plan.setCurrentNodeCode(nodeCode(node, nodeIndex));
        plan.setCurrentNodeName(StringUtils.defaultIfEmpty(plan.getCurrentNodeName(), node.getString("name")));
        WorkflowNodeType nodeType = WorkflowNodeType.fromValue(node.get("type"));
        plan.setCurrentNodeType(nodeType.getCode());
        if (WorkflowNodeType.END == nodeType)
        {
            plan.setCanReject(false);
            return;
        }
        plan.setSignMode(WorkflowSignMode.fromCode(node.getInteger("signMode"), node.getString("name")).getCode());
        plan.setCanReject(WorkflowNodeActions.canReject(nodes, nodeIndex));
        plan.setSubmitButtonText(StringUtils.defaultIfBlank(node.getString("submitButtonText"), "提交"));
    }

    private void enrichCurrentTasks(SfInternalWitnessPlan plan, SysWorkflowInstance instance)
    {
        List<Long> pendingIds = new ArrayList<>();
        int completed = 0;
        int total = 0;
        List<SysWorkflowTask> tasks = workflowInstanceService.selectWorkflowTaskHistory(instance.getInstanceId());
        for (SysWorkflowTask task : tasks == null ? List.<SysWorkflowTask>of() : tasks)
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
            else if (Objects.equals(task.getTaskStatus(), TASK_STATUS_PENDING) && task.getAssigneeUserId() != null)
            {
                pendingIds.add(task.getAssigneeUserId());
            }
        }
        plan.setCurrentAssigneeIds(pendingIds);
        plan.setCompletedAssigneeCount(completed);
        plan.setTotalAssigneeCount(total);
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

    /** 同页展示值来自一次实时 SQL，字典和版本仍复用原查询片段，不读取或缓存其它页业务。 */
    private JSONObject fillListReadContext(List<SfInternalWitnessPlan> plans, List<Long> instanceIds, Long userId)
    {
        List<Long> sourceIds = plans.stream()
                .filter(plan -> Objects.equals(plan.getSourceType(), SfInternalWitnessPlanSourceType.NUCLEAR_PLAN.getCode()))
                .map(SfInternalWitnessPlan::getSourcePlanId).filter(Objects::nonNull).distinct().toList();
        JSONObject context = JSON.parseObject(internalWitnessPlanMapper.selectListReadContext(
                WORK_AREA_DICT, PLAN_PROCESS_DICT, WITNESS_POINT_DICT, new ArrayList<>(ownerUserIds(plans)), sourceIds,
                plans.stream().map(SfInternalWitnessPlan::getPlanId).filter(Objects::nonNull).distinct().toList(), instanceIds,
                FORM_KEY, BusinessFormKey.INTERNAL_WITNESS_PLAN.legacyMenuId(), userId));
        enrichNoticeSummaries(plans, ids -> JSON.parseArray(context.getJSONArray("notices").toJSONString(),
                SfInternalWitnessPlan.class, com.alibaba.fastjson2.JSONReader.Feature.SupportSmartMatch));
        Map<Long, String> revisions = new HashMap<>();
        for (Object value : context.getJSONArray("revisions"))
        {
            JSONObject row = (JSONObject) value;
            revisions.put(row.getLong("source_plan_id"), row.getString("nuclear_plan_revision"));
        }
        Map<Long, String> owners = new LinkedHashMap<>();
        for (Object value : context.getJSONArray("owners"))
        {
            JSONObject row = (JSONObject) value;
            if (row.getLong("userId") != null && StringUtils.isNotBlank(row.getString("nickName")))
                owners.put(row.getLong("userId"), row.getString("nickName"));
        }
        fillNuclearPlanRevisions(plans, revisions);
        fillOwnerDisplayNames(plans, owners);
        PlanDictionaryContext dictionaries = new PlanDictionaryContext(readDictionaryRows(context, "workAreas"),
                readDictionaryRows(context, "planProcesses"), readDictionaryRows(context, "witnessPoints"));
        for (SfInternalWitnessPlan plan : plans) fillDisplayLabels(plan, dictionaries);
        return context;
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

    private void fillOwner(Map<String, Object> option, Long createUserId, String createBy)
    {
        if (StringUtils.isBlank(createBy))
        {
            option.put("ownerName", "");
            return;
        }
        SysUser user = createUserId == null
                ? sysUserMapper.selectUserByUserName(createBy)
                : sysUserMapper.selectUserById(createUserId);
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
        // 缓存同工号查询结果；null 也是有效的“未取到协议状态”结果。
        Map<String, Integer> planBasisByJobNo = new LinkedHashMap<>();
        Map<String, Integer> isNuclearByJobNo = new LinkedHashMap<>();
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
            plan.setIsNuclear(BusinessYesNo.defaultNo(selectAgreementIsNuclearByJobNo(plan.getJobNo(), isNuclearByJobNo)));
            fillAgreementOwnerName(plan, ownerNameByJobNo);
        }
        try { return insertPlanBatch(plans, operName, false); }
        catch (ServiceException error)
        {
            // 调度来源保持原重复创建错误文案，不把现有入口变成重复确认交互。
            if (DUPLICATE_CONFIRM_MESSAGE.equals(error.getMessage()))
                throw new ServiceException("厂内见证计划已存在，请勿重复创建");
            throw error;
        }
    }

    /** 规范化必填文本集合；去空白去重后仍为空则整批阻断。 */
    private List<String> normalizeRequiredTexts(List<String> values, String emptyMessage)
    {
        LinkedHashSet<String> normalized = new LinkedHashSet<>();
        for (String value : values == null ? List.<String>of() : values)
        {
            String text = StringUtils.trimToEmpty(value);
            if (StringUtils.isNotBlank(text))
            {
                normalized.add(text);
            }
        }
        if (normalized.isEmpty())
        {
            throw new ServiceException(emptyMessage);
        }
        return new ArrayList<>(normalized);
    }

    /** 核电批量创建先一次性校验所有工号，任何异常都在写入前汇总返回。 */
    private Map<String, SfSupervisionAgreement> validateNuclearTargetAgreements(List<String> jobNos,
            String nuclearProductType)
    {
        Map<String, SfSupervisionAgreement> agreements = new LinkedHashMap<>();
        List<String> issues = new ArrayList<>();
        for (String jobNo : jobNos)
        {
            List<SfSupervisionAgreement> matches = supervisionAgreementMapper.selectSupervisionAgreementsByJobNo(jobNo);
            if (matches == null || matches.isEmpty())
            {
                issues.add(jobNo + "：未找到有效监造协议，请先维护");
                continue;
            }
            if (matches.size() > 1)
            {
                issues.add(jobNo + "：存在多条有效监造协议，请先清理重复数据");
                continue;
            }
            SfSupervisionAgreement agreement = matches.get(0);
            String agreementProductType = StringUtils.trimToEmpty(agreement.getProductType());
            if (StringUtils.isBlank(agreementProductType))
            {
                issues.add(jobNo + "：监造协议未维护产品类型");
                continue;
            }
            if (!nuclearProductType.equals(agreementProductType))
            {
                issues.add(jobNo + "：核电质量计划产品类型[" + nuclearProductType
                        + "]与监造协议产品类型[" + agreementProductType + "]不一致");
                continue;
            }
            agreements.put(jobNo, agreement);
        }
        if (!issues.isEmpty())
        {
            throw new ServiceException("以下工号校验失败：" + String.join("；", issues));
        }
        return agreements;
    }

    /** 将服务端重建的核电候选与目标监造协议快照合并，不保存两个来源之间的关联字段。 */
    private SfInternalWitnessPlan copyNuclearCandidate(SfInternalWitnessPlan source,
            SfSupervisionAgreement agreement)
    {
        SfInternalWitnessPlan plan = new SfInternalWitnessPlan();
        plan.setSourceType(SfInternalWitnessPlanSourceType.NUCLEAR_PLAN.getCode());
        plan.setSourcePlanId(source.getSourcePlanId());
        plan.setSourceRowKey(source.getSourceRowKey());
        plan.setSerialNo(source.getSerialNo());
        plan.setNuclearPlanRevision(source.getNuclearPlanRevision());
        // 从核电质量计划选取的见证点默认是核电，创建后仍可在编辑页修改。
        plan.setIsNuclear(BusinessYesNo.YES.getCode());
        plan.setTemplateId(source.getTemplateId());
        plan.setJobNo(agreement.getFactoryJobNoCapacity());
        plan.setProjectName(agreement.getProjectName());
        plan.setProductType(source.getProductType());
        plan.setPlanBasis(agreement.getAgreementStatus());
        applyAgreementPrimaryOwner(plan, agreement.getOwnerNames());
        plan.setComponentName(source.getComponentName());
        plan.setPlanProcessValue(source.getPlanProcessValue());
        plan.setPlanProcessName(source.getPlanProcessName());
        plan.setWitnessPointValue(source.getWitnessPointValue());
        plan.setWitnessPointName(source.getWitnessPointName());
        plan.setWitnessPointType(source.getWitnessPointType());
        plan.setSourcePointName(source.getSourcePointName());
        plan.setSourcePointType(source.getSourcePointType());
        plan.setBasisFileNo(source.getBasisFileNo());
        plan.setVersion(source.getVersion());
        plan.setRecordNo(source.getRecordNo());
        plan.setWorkAreaValue(source.getWorkAreaValue());
        plan.setWorkAreaName(source.getWorkAreaName());
        plan.setMatchOffset(source.getMatchOffset());
        plan.setMatchStatus(source.getMatchStatus() != null ? source.getMatchStatus()
                : SfInternalWitnessMatchStatus.MATCHED.getCode());
        plan.setRemark(source.getRemark());
        return plan;
    }

    /** 读取指定有效协议的候选生成字段，缺失时拒绝继续生成；不带附件等大字段以减少传输。 */
    private SfSupervisionAgreement requireAgreementById(Long agreementId)
    {
        if (agreementId == null)
        {
            throw new ServiceException("请选择监造协议");
        }
        SfSupervisionAgreement agreement = supervisionAgreementMapper.selectAgreementCandidateSourceById(agreementId);
        if (agreement == null)
        {
            throw new ServiceException("监造协议不存在或已删除");
        }
        return agreement;
    }

    /** 使用产品类型前再次确认模板仍有效，历史空值必须先回原模块补选。 */
    private String requireActiveProductType(String productType, String sourceLabel)
    {
        String value = StringUtils.trimToEmpty(productType);
        if (StringUtils.isBlank(value))
        {
            throw new ServiceException(sourceLabel + "未维护产品类型，请先补选");
        }
        if (witnessPointTemplateMapper.countActiveTemplatesByProductType(value) <= 0)
        {
            throw new ServiceException(sourceLabel + "产品类型[" + value + "]已无有效见证点模板");
        }
        return value;
    }

    /** 工号保持精确匹配；客户可编辑业务字段忽略空白及中英文符号差异。 */
    private boolean matchesAgreementPlanSource(SfSupervisionAgreement agreement,
            SfWitnessPointTemplate template, SfInternalWitnessPlan sourceRow)
    {
        return sameRequiredBusinessText(agreement.getProductType(), template.getProductType())
                && matchesRelatedPlanSource(agreement.getFactoryJobNoCapacity(), agreement.getProductType(),
                        template.getWorkAreaValue(), template.getComponentName(), template.getPlanProcessValue(), sourceRow);
    }

    private boolean matchesRelatedPlanSource(String jobNo, String productType, String workArea,
            String componentName, String processValue, SfInternalWitnessPlan sourceRow)
    {
        return sameRequiredText(jobNo, sourceRow.getJobNo())
                && sameRequiredBusinessText(productType, sourceRow.getProductType())
                && sameRequiredBusinessText(workArea, sourceRow.getWorkAreaValue())
                && sameRequiredBusinessText(componentName, sourceRow.getComponentName())
                && sameRequiredBusinessText(processValue, sourceRow.getPlanProcessValue());
    }

    private boolean sameRequiredText(String left, String right)
    {
        String normalizedLeft = StringUtils.trimToEmpty(left);
        String normalizedRight = StringUtils.trimToEmpty(right);
        return StringUtils.isNotBlank(normalizedLeft) && normalizedLeft.equals(normalizedRight);
    }

    private boolean sameRequiredBusinessText(String left, String right)
    {
        String normalizedLeft = normalizeBusinessMatchText(left);
        String normalizedRight = normalizeBusinessMatchText(right);
        return StringUtils.isNotBlank(normalizedLeft) && normalizedLeft.equals(normalizedRight);
    }

    /** 仅生成比较键，不改写客户原始值；NFKC 统一全半角，额外统一常见中文标点并移除全部空白。 */
    private String normalizeBusinessMatchText(String value)
    {
        return BusinessTextNormalizer.normalize(StringUtils.trimToEmpty(value), BusinessTextMode.COMPACT);
    }

    /** 由协议、当前模板和实际计划明细构造一条可独立勾选、可直接持久化的快照候选。 */
    private SfInternalWitnessPlan buildAgreementCandidate(SfSupervisionAgreement agreement,
            SfWitnessPointTemplate template, SfInternalWitnessPlan sourceRow,
            Map<String, List<SfDictData>> dictCache)
    {
        SfAgreementMatchedPlanSourceType matchedSource = SfAgreementMatchedPlanSourceType
                .fromCode(sourceRow.getMatchedPlanSourceType());
        if (matchedSource == null || sourceRow.getSourcePlanId() == null || sourceRow.getSourceDetailId() == null)
        {
            throw new ServiceException("关联计划明细来源无效，请联系管理员");
        }
        SfInternalWitnessPlan plan = buildAgreementTemplateCandidate(agreement, template, dictCache);
        plan.setSourceDetailId(sourceRow.getSourceDetailId());
        plan.setSourceRowKey("agreement:" + agreement.getAgreementId() + ":" + matchedSource.getKey() + ":"
                + sourceRow.getSourcePlanId() + ":" + sourceRow.getSourceDetailId() + ":template:"
                + template.getTemplateId());
        applyMatchedPlanDates(plan, sourceRow, template.getMatchOffset());
        plan.setMatchStatus(SfInternalWitnessMatchStatus.MATCHED.getCode());
        return plan;
    }

    /** 核电、协议入口统一使用调度完工/部套件开工日期与模板自然日偏移。 */
    private void applyMatchedPlanDates(SfInternalWitnessPlan plan, SfInternalWitnessPlan sourceRow, Integer offset)
    {
        SfAgreementMatchedPlanSourceType matchedSource = SfAgreementMatchedPlanSourceType
                .fromCode(sourceRow.getMatchedPlanSourceType());
        if (matchedSource == null)
            throw new ServiceException("关联计划明细来源无效，请联系管理员");
        plan.setMatchedPlanSourceType(matchedSource.getCode());
        plan.setMatchedPlanSourceLabel(matchedSource.getLabel());
        plan.setPlanStartDate(sourceRow.getPlanStartDate());
        plan.setPlanFinishDate(sourceRow.getPlanFinishDate());
        Date witnessBaseDate = matchedSource == SfAgreementMatchedPlanSourceType.COMPONENT_PLAN
                ? sourceRow.getPlanStartDate()
                : sourceRow.getPlanFinishDate();
        plan.setMatchedPlanBaseDate(witnessBaseDate);
        plan.setPlannedWitnessDate(addNaturalDays(witnessBaseDate, offset));
    }

    /** 未匹配计划的模板仍生成稳定候选，来源明细和日期保持为空。 */
    private SfInternalWitnessPlan buildUnmatchedAgreementCandidate(SfSupervisionAgreement agreement,
            SfWitnessPointTemplate template, Map<String, List<SfDictData>> dictCache)
    {
        SfInternalWitnessPlan plan = buildAgreementTemplateCandidate(agreement, template, dictCache);
        plan.setSourceRowKey("agreement:" + agreement.getAgreementId() + ":unmatched:template:"
                + template.getTemplateId());
        plan.setMatchedPlanSourceLabel(AGREEMENT_TEMPLATE_SOURCE_LABEL);
        plan.setMatchStatus(SfInternalWitnessMatchStatus.UNMATCHED.getCode());
        return plan;
    }

    /** 组合协议与模板快照，供已匹配和未匹配候选复用。 */
    private SfInternalWitnessPlan buildAgreementTemplateCandidate(SfSupervisionAgreement agreement,
            SfWitnessPointTemplate template, Map<String, List<SfDictData>> dictCache)
    {
        SfInternalWitnessPlan plan = new SfInternalWitnessPlan();
        plan.setSourceType(SfInternalWitnessPlanSourceType.SUPERVISION_AGREEMENT.getCode());
        plan.setSourcePlanId(agreement.getAgreementId());
        plan.setJobNo(agreement.getFactoryJobNoCapacity());
        plan.setProjectName(agreement.getProjectName());
        plan.setPlanBasis(agreement.getAgreementStatus());
        // 是否核电以协议台账上用户维护的值为准，不再由签订情况推断。
        plan.setIsNuclear(BusinessYesNo.defaultNo(agreement.getIsNuclear()));
        applyAgreementPrimaryOwner(plan, agreement.getOwnerNames());
        plan.setProductType(agreement.getProductType());
        applyTemplateSnapshot(plan, template, dictCache);
        return plan;
    }

    /** 复制模板业务字段，生成后续不随模板变化的厂内计划快照。 */
    private void applyTemplateSnapshot(SfInternalWitnessPlan plan, SfWitnessPointTemplate template)
    {
        applyTemplateSnapshot(plan, template, new HashMap<>());
    }

    /** 同上；批量构造候选时由调用方共享字典缓存，使每类字典在一次请求内最多查询一次。 */
    private void applyTemplateSnapshot(SfInternalWitnessPlan plan, SfWitnessPointTemplate template,
            Map<String, List<SfDictData>> dictCache)
    {
        plan.setTemplateId(template.getTemplateId());
        plan.setComponentName(StringUtils.trimToEmpty(template.getComponentName()));
        plan.setPlanProcessValue(StringUtils.trimToEmpty(template.getPlanProcessValue()));
        plan.setPlanProcessName(templateDictName(dictCache, PLAN_PROCESS_DICT,
                template.getPlanProcessName(), template.getPlanProcessValue()));
        plan.setWitnessPointValue(StringUtils.trimToEmpty(template.getWitnessPointValue()));
        plan.setWitnessPointName(templateDictName(dictCache, WITNESS_POINT_DICT,
                template.getWitnessPointName(), template.getWitnessPointValue()));
        plan.setWorkAreaValue(StringUtils.trimToEmpty(template.getWorkAreaValue()));
        plan.setWorkAreaName(templateDictName(dictCache, WORK_AREA_DICT,
                template.getWorkAreaName(), template.getWorkAreaValue()));
        plan.setMatchOffset(template.getMatchOffset() == null ? 0 : template.getMatchOffset());
    }

    /**
     * 模板已保存名称快照时直接使用，不再回查字典；仅缺名称时按字典类型懒加载一次并缓存，
     * 回退顺序与原 firstNotBlank(名称, 字典名称, 编码) 保持一致。
     */
    private String templateDictName(Map<String, List<SfDictData>> dictCache, String dictType,
            String name, String value)
    {
        if (StringUtils.isNotBlank(name))
        {
            return name;
        }
        List<SfDictData> dictRows = dictCache.computeIfAbsent(dictType, type -> {
            List<SfDictData> rows = dictDataService.selectDictDataByDictType(type);
            return rows == null ? List.of() : rows;
        });
        SfDictData data = findEnabledDictData(dictRows, value);
        return firstNotBlank(data == null ? "" : StringUtils.trimToEmpty(data.getDictLabel()), value);
    }

    /** 协议候选见证日期按调度完工日期或部套件开工日期加模板修正自然日计算。 */
    private Date addNaturalDays(Date baseDate, Integer days)
    {
        if (baseDate == null)
        {
            return null;
        }
        Calendar calendar = Calendar.getInstance();
        calendar.setTime(baseDate);
        calendar.add(Calendar.DAY_OF_MONTH, days == null ? 0 : days);
        return calendar.getTime();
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

    /** 与签订情况同口径按工号取协议的是否核电；同批同工号只查一次，null 表示未找到协议。 */
    private Integer selectAgreementIsNuclearByJobNo(String jobNo, Map<String, Integer> cache)
    {
        String trimmedJobNo = StringUtils.trimToEmpty(jobNo);
        if (StringUtils.isBlank(trimmedJobNo))
        {
            return null;
        }
        return cache.computeIfAbsent(trimmedJobNo, supervisionAgreementMapper::selectAgreementIsNuclearByJobNo);
    }

    /** 来源创建时优先使用候选携带的协议负责人，否则按工号补取，并统一固化A角快照。 */
    private void fillAgreementOwnerName(SfInternalWitnessPlan plan, Map<String, String> cache)
    {
        if (plan == null)
        {
            return;
        }
        String agreementOwnerNames = plan.getOwnerName();
        if (StringUtils.isNotBlank(agreementOwnerNames))
        {
            applyAgreementPrimaryOwner(plan, agreementOwnerNames);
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
        applyAgreementPrimaryOwner(plan, cache.get(trimmedJobNo));
    }

    /** 协议负责人按维护顺序取首位A角，同时固化通知所需用户ID；不向B角或后续人员回退。 */
    private void applyAgreementPrimaryOwner(SfInternalWitnessPlan plan, String agreementOwnerNames)
    {
        if (plan == null)
        {
            return;
        }
        String primaryOwner = "";
        for (String part : StringUtils.trimToEmpty(agreementOwnerNames).split("/"))
        {
            if (StringUtils.isNotBlank(part))
            {
                primaryOwner = part.trim();
                break;
            }
        }
        plan.setOwnerName(primaryOwner);
        plan.setOwnerUserId(ownerId(primaryOwner));
    }

    /** 选点与工号预校验共享来源可用性和产品类型校验，不依赖是否存在匹配模板。 */
    private SfInternalWitnessPlan requireNuclearSourceSnapshot(Long sourcePlanId)
    {
        requireAvailableNuclearSource(sourcePlanId, false);
        SfInternalWitnessPlan snapshot = internalWitnessPlanMapper.selectNuclearPlanSnapshot(sourcePlanId);
        if (snapshot == null)
        {
            throw new ServiceException("核电质量计划不存在或已删除");
        }
        if (StringUtils.isBlank(StringUtils.trimToEmpty(snapshot.getProductType())))
        {
            throw new ServiceException("核电质量计划未维护产品类型，请先补选");
        }
        return snapshot;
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
        prepareForSave(plan, operName, insert, null);
    }

    /** 保存前统一处理见证类型；编辑时仅允许保留原历史值或改为 W/H/R。 */
    private void prepareForSave(SfInternalWitnessPlan plan, String operName, boolean insert,
            String currentWitnessPointType)
    {
        if (plan == null)
        {
            throw new ServiceException("厂内见证计划数据不能为空");
        }
        if (plan.getSourceType() == null)
        {
            plan.setSourceType(SfInternalWitnessPlanSourceType.MANUAL.getCode());
        }
        if (insert)
        {
            // 所有新建入口共用来源校验，避免重复确认或批量创建绕过历史版本保护。
            if (Objects.equals(plan.getSourceType(), SfInternalWitnessPlanSourceType.MANUAL.getCode())
                    && (plan.getSourcePlanId() != null || plan.getSourceDetailId() != null
                        || StringUtils.isNotBlank(plan.getSourceRowKey())))
                throw new ServiceException("手工计划不能携带来源计划引用");
            if (Objects.equals(plan.getSourceType(), SfInternalWitnessPlanSourceType.NUCLEAR_PLAN.getCode()))
            {
                requireAvailableNuclearSource(plan.getSourcePlanId(), true);
                plan.setSerialNo(NuclearWitnessSequence.resolveInternal(
                        internalWitnessPlanMapper.selectNuclearPlanFormJson(plan.getSourcePlanId()),
                        plan.getSourcePlanId(), plan.getSourceRowKey(), plan.getSerialNo()));
            }
            else plan.setSerialNo(null);
        }
        if (SfInternalWitnessPlanSourceType.fromCode(plan.getSourceType()) == null)
        {
            throw new ServiceException("来源类型只能为0、1、2或3");
        }
        String submittedWitnessPointType = plan.getWitnessPointType();
        if (!insert && submittedWitnessPointType == null)
        {
            plan.setWitnessPointType(currentWitnessPointType);
        }
        trimSnapshot(plan);
        // 容量是工号的持久化派生值，所有新增和编辑入口必须在同一保存边界同步重算。
        plan.setCapacityMw(JobNoCapacityParser.parse(plan.getJobNo()));
        normalizeWitnessPointTypeForSave(plan, insert, currentWitnessPointType,
                submittedWitnessPointType);
        if (Objects.equals(plan.getSourceType(), SfInternalWitnessPlanSourceType.MANUAL.getCode()))
        {
            plan.setProductType(requireActiveProductType(plan.getProductType(), "手工建点"));
        }
        boolean isUnmatchedNuclear = Objects.equals(plan.getSourceType(), SfInternalWitnessPlanSourceType.NUCLEAR_PLAN.getCode())
                && (Objects.equals(plan.getMatchStatus(), SfInternalWitnessMatchStatus.UNMATCHED.getCode())
                        || plan.getTemplateId() == null);
        ensurePlanDictionarySnapshots(plan,
                !isUnmatchedNuclear && Objects.equals(plan.getSourceType(), SfInternalWitnessPlanSourceType.NUCLEAR_PLAN.getCode()));
        if (StringUtils.isBlank(plan.getJobNo()))
        {
            throw new ServiceException("项目工号不能为空");
        }
        if (!isUnmatchedNuclear && StringUtils.isBlank(plan.getWitnessPointValue()))
        {
            throw new ServiceException("见证点不能为空");
        }
        if (insert)
        {
            plan.setPlanStatus(SfInternalWitnessPlanStatus.TO_ISSUE.getCode());
            plan.setWorkflowInstanceId(null);
        }
        if (plan.getMatchStatus() == null)
        {
            plan.setMatchStatus(plan.getSourceType() == SfInternalWitnessPlanSourceType.MANUAL.getCode()
                    ? SfInternalWitnessMatchStatus.MANUAL.getCode() : SfInternalWitnessMatchStatus.MATCHED.getCode());
        }
        plan.setNoticeDays(plan.getNoticeDays() == null ? 0 : plan.getNoticeDays());
        plan.setNoticeDate(calculateNoticeDate(plan.getPlannedWitnessDate(), plan.getNoticeDays()));
        plan.setIsAb(plan.getIsAb() == null ? 0 : plan.getIsAb());
        // 任何来源都允许手工修改是否核电；未传按否，0/1 以外的值拒绝落库。
        if (plan.getIsNuclear() != null && BusinessYesNo.parseCode(plan.getIsNuclear()) == null)
        {
            throw new ServiceException("是否核电只能为0或1");
        }
        plan.setIsNuclear(BusinessYesNo.defaultNo(plan.getIsNuclear()));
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

    /** 新增和编辑统一校验业务是/否编码，空值按后端默认“否”落库。 */
    private Integer normalizeBusinessYesNo(Object input, String fieldName)
    {
        Integer code = BusinessYesNo.parseCode(input);
        if (code != null)
        {
            return code;
        }
        if (input == null || StringUtils.isBlank(String.valueOf(input)))
        {
            return BusinessYesNo.NO.getCode();
        }
        throw new ServiceException(fieldName + "只能为0或1");
    }

    private String businessYesNoLabel(Object input)
    {
        Integer code = BusinessYesNo.parseCode(input);
        if (Objects.equals(code, BusinessYesNo.YES.getCode()))
        {
            return BusinessYesNo.YES.getLabel();
        }
        return Objects.equals(code, BusinessYesNo.NO.getCode()) ? BusinessYesNo.NO.getLabel() : "";
    }

    /** 新建按来源应用默认值，编辑仅允许保留历史来源值或切换到 W/H/R。 */
    private void normalizeWitnessPointTypeForSave(SfInternalWitnessPlan plan, boolean insert,
            String currentWitnessPointType, String submittedWitnessPointType)
    {
        if (!insert && submittedWitnessPointType != null
                && StringUtils.isBlank(submittedWitnessPointType))
        {
            throw new ServiceException("见证类型不能为空");
        }
        String pointType = plan.getWitnessPointType();
        if (StringUtils.isBlank(pointType))
        {
            plan.setWitnessPointType(SfInternalWitnessPointType.W.getValue());
            return;
        }
        if (insert)
        {
            boolean sourceMayKeepOriginal = Objects.equals(plan.getSourceType(),
                    SfInternalWitnessPlanSourceType.NUCLEAR_PLAN.getCode())
                    || Objects.equals(plan.getSourceType(),
                            SfInternalWitnessPlanSourceType.SUPERVISION_AGREEMENT.getCode());
            if (!sourceMayKeepOriginal && !SfInternalWitnessPointType.isEditableValue(pointType))
            {
                throw new ServiceException("见证类型只能选择W、H或R");
            }
            return;
        }
        String currentValue = normalizeNuclearPointType(currentWitnessPointType);
        if (!SfInternalWitnessPointType.isEditableValue(pointType)
                && !Objects.equals(pointType, currentValue))
        {
            throw new ServiceException("见证类型只能保留原历史值，或修改为W、H或R");
        }
    }

    private void trimSnapshot(SfInternalWitnessPlan plan)
    {
        plan.setJobNo(StringUtils.trimToEmpty(plan.getJobNo()));
        plan.setProjectName(StringUtils.trimToEmpty(plan.getProjectName()));
        plan.setProductType(StringUtils.trimToEmpty(plan.getProductType()));
        plan.setComponentName(StringUtils.trimToEmpty(plan.getComponentName()));
        plan.setPlanProcessValue(StringUtils.trimToEmpty(plan.getPlanProcessValue()));
        plan.setPlanProcessName(StringUtils.trimToEmpty(plan.getPlanProcessName()));
        plan.setWitnessPointValue(StringUtils.trimToEmpty(plan.getWitnessPointValue()));
        plan.setWitnessPointName(StringUtils.trimToEmpty(plan.getWitnessPointName()));
        plan.setWitnessPointType(normalizeNuclearPointType(firstNotBlank(plan.getWitnessPointType(), plan.getSourcePointType())));
        plan.setSourcePointName(normalizeSourcePointCode(plan.getSourcePointName()));
        plan.setOwnerName(StringUtils.trimToEmpty(plan.getOwnerName()));
        plan.setWorkAreaValue(StringUtils.trimToEmpty(plan.getWorkAreaValue()));
        plan.setWorkAreaName(StringUtils.trimToEmpty(plan.getWorkAreaName()));
        plan.setSerialNo(StringUtils.trimToNull(plan.getSerialNo()));
    }

    /** 仅收敛已确认的客户来源快照格式，异常历史文本保持原样，避免误截断。 */
    private String normalizeSourcePointCode(String sourcePointName)
    {
        String value = StringUtils.trimToEmpty(sourcePointName);
        int separator = value.indexOf('/');
        String code = StringUtils.trimToEmpty(separator < 0 ? value : value.substring(0, separator));
        return "A".equals(code) || "B".equals(code) || "C".equals(code)
                || "I".equals(code) || "II".equals(code) ? code : value;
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
        DictSnapshot process = resolvePlanSnapshot(PLAN_PROCESS_DICT, processInput, plan.getPlanProcessName(), "工序名称", strict);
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
        // 核电工序名称来自所选模板；字典仅规范稳定值，不能改写预览中的名称或补回空工序。
        if (!Objects.equals(plan.getSourceType(), SfInternalWitnessPlanSourceType.NUCLEAR_PLAN.getCode()))
        {
            plan.setPlanProcessName(snapshot.name());
        }
    }

    private void applyWitnessPointSnapshot(SfInternalWitnessPlan plan, DictSnapshot snapshot)
    {
        plan.setWitnessPointValue(snapshot.value());
        // 核电见证点名称是原始工序文本，保存及回显均保留该快照。
        if (!Objects.equals(plan.getSourceType(), SfInternalWitnessPlanSourceType.NUCLEAR_PLAN.getCode()))
        {
            plan.setWitnessPointName(snapshot.name());
        }
    }

    private boolean hasDuplicatePlan(SfInternalWitnessPlan plan)
    {
        return hasOtherDuplicatePlan(plan, null);
    }

    private boolean hasOtherDuplicatePlan(SfInternalWitnessPlan plan, Long selfId)
    {
        List<SfInternalWitnessPlan> duplicates = internalWitnessPlanMapper
                .selectActiveInternalWitnessPlansByJobNo(plan.getJobNo());
        String duplicateKey = buildActiveKey(plan);
        return duplicates != null && duplicates.stream()
                .anyMatch(duplicate -> !Objects.equals(duplicate.getPlanId(), selfId)
                        && Objects.equals(buildActiveKey(duplicate), duplicateKey));
    }

    private ServiceException duplicateConflict()
    {
        return new ServiceException(DUPLICATE_CONFIRM_MESSAGE, HttpStatus.CONFLICT);
    }

    /**
     * 四个判重字段统一生成未删除记录唯一键，供数据库并发兜底。
     * 核电未匹配点按工号和来源标识判重，避免未完善字段冲突。
     */
    private String buildActiveKey(SfInternalWitnessPlan plan)
    {
        boolean isUnmatchedNuclear = Objects.equals(plan.getSourceType(), SfInternalWitnessPlanSourceType.NUCLEAR_PLAN.getCode())
                && (Objects.equals(plan.getMatchStatus(), SfInternalWitnessMatchStatus.UNMATCHED.getCode())
                        || plan.getTemplateId() == null);
        if (isUnmatchedNuclear && StringUtils.isNotBlank(plan.getSourceRowKey()))
        {
            return planIntegrityKey(String.join("\u001f", normalizeDuplicateKeyPart(plan.getJobNo()),
                    "nuclear_unmatched",
                    normalizeDuplicateKeyPart(plan.getSourceRowKey())));
        }
        return planIntegrityKey(String.join("\u001f", normalizeDuplicateKeyPart(plan.getJobNo()),
                normalizeDuplicateKeyPart(plan.getPlanProcessValue()),
                normalizeDuplicateKeyPart(plan.getComponentName()),
                normalizeDuplicateKeyPart(plan.getWitnessPointValue())));
    }

    private String buildSaltedActiveKey(SfInternalWitnessPlan plan)
    {
        return BusinessIntegrity.planKey("internal-plan-confirmed-duplicate-v1", buildActiveKey(plan), UUID.randomUUID().toString());
    }

    private String normalizeDuplicateKeyPart(String value)
    {
        return normalizeBusinessMatchText(value).toLowerCase(Locale.ROOT);
    }

    /**
     * 按 B、II 列的实际控制点和匹配模板展开核电 W/H 候选，C 列仅用于 B 候选的业主备注。
     */
    private void addNuclearPoints(List<SfInternalWitnessPlan> values, SfInternalWitnessPlan snapshot,
            String productType, JSONObject row, int rowIndex, String rowGroup,
            Map<String, List<SfWitnessPointTemplate>> templateCache, String pointKey, String sourceCode,
            String processKey)
    {
        List<String> pointTypes = extractNuclearCandidateTypes(row.getString(pointKey));
        if (pointTypes.isEmpty())
        {
            return;
        }
        String remark = nuclearCandidateRemark(row, sourceCode);
        String process = StringUtils.trimToEmpty(firstText(row, processKey, "processName", "process",
                "processContent", "processDescription", "procedureName", "operationName",
                "工序名称", "工序描述", "制造工序/物料"));
        String componentName = StringUtils.trimToEmpty(snapshot.getComponentName());
        List<SfWitnessPointTemplate> templates = StringUtils.isAnyBlank(productType, componentName, process)
                ? List.of()
                : templateCache.computeIfAbsent(process,
                        key -> witnessPointTemplateMapper.selectNuclearTemplatesByProductTypeAndProcess(productType, componentName, key));
        String rowIdentity = StringUtils.defaultIfBlank(firstText(row, "id", "key", "no"),
                String.valueOf(rowIndex + 1));
        if (templates != null && !templates.isEmpty())
        {
            for (String pointType : pointTypes)
            {
                for (SfWitnessPointTemplate template : templates)
                {
                    SfInternalWitnessPlan plan = new SfInternalWitnessPlan();
                    plan.setSerialNo(NuclearWitnessSequence.text(row.getString("no")));
                    plan.setSourceType(SfInternalWitnessPlanSourceType.NUCLEAR_PLAN.getCode());
                    plan.setSourcePlanId(snapshot.getSourcePlanId());
                    plan.setNuclearPlanRevision(snapshot.getNuclearPlanRevision());
                    plan.setProjectName(snapshot.getProjectName());
                    plan.setProductType(productType);
                    plan.setSourceRowKey(String.join(":", text(snapshot.getSourcePlanId()), rowGroup,
                            rowIdentity, sourceCode, text(template.getTemplateId()), pointType));
                    applyTemplateSnapshot(plan, template);
                    // 部件始终是来源计划正文的名称快照，不由模板覆盖。
                    plan.setComponentName(componentName);
                    plan.setWitnessPointName(process);
                    plan.setWitnessPointType(pointType);
                    plan.setSourcePointType(pointType);
                    plan.setSourcePointName(sourceCode);
                    plan.setBasisFileNo(firstText(row, "appDocNo", "docNo", "basisFileNo"));
                    plan.setVersion(firstText(row, "appRev", "docRev", "version", "rev"));
                    plan.setRecordNo(firstText(row, "recordNo"));
                    plan.setRemark(remark);
                    plan.setMatchStatus(SfInternalWitnessMatchStatus.MATCHED.getCode());
                    values.add(plan);
                }
            }
            return;
        }
        // 未匹配见证点模板时，仍提取质量计划中的 H、W 见证点供客户选点创建计划
        for (String pointType : pointTypes)
        {
            SfInternalWitnessPlan plan = new SfInternalWitnessPlan();
            plan.setSerialNo(NuclearWitnessSequence.text(row.getString("no")));
            plan.setSourceType(SfInternalWitnessPlanSourceType.NUCLEAR_PLAN.getCode());
            plan.setSourcePlanId(snapshot.getSourcePlanId());
            plan.setNuclearPlanRevision(snapshot.getNuclearPlanRevision());
            plan.setProjectName(snapshot.getProjectName());
            plan.setProductType(productType);
            plan.setSourceRowKey(String.join(":", text(snapshot.getSourcePlanId()), rowGroup,
                    rowIdentity, sourceCode, "unmatched", pointType));
            plan.setTemplateId(null);
            plan.setComponentName(componentName);
            plan.setPlanProcessValue("");
            plan.setPlanProcessName("");
            plan.setWitnessPointValue("");
            plan.setWitnessPointName(process);
            plan.setWitnessPointType(pointType);
            plan.setSourcePointType(pointType);
            plan.setSourcePointName(sourceCode);
            plan.setBasisFileNo(firstText(row, "appDocNo", "docNo", "basisFileNo"));
            plan.setVersion(firstText(row, "appRev", "docRev", "version", "rev"));
            plan.setRecordNo(firstText(row, "recordNo"));
            plan.setRemark(remark);
            plan.setMatchStatus(SfInternalWitnessMatchStatus.UNMATCHED.getCode());
            values.add(plan);
        }
    }

    /** 同一行 C 有 W/H 时为 B 候选追加业主标记；保留原备注且不重复追加，创建时校验总长度。 */
    private String nuclearCandidateRemark(JSONObject row, String sourceCode)
    {
        String remark = firstText(row, "annotation", "remark");
        if ("B".equals(sourceCode) && !extractNuclearCandidateTypes(row.getString("pointC")).isEmpty()
                && !remark.contains("业主见证点"))
        {
            return StringUtils.isBlank(remark) ? "业主见证点" : remark + "；业主见证点";
        }
        return remark;
    }

    /** 从任意单元格文本中按出现顺序拆出独立 W/H/R，忽略空值和占位符。 */
    private List<String> extractWitnessTypes(String value)
    {
        LinkedHashSet<String> values = new LinkedHashSet<>();
        for (char item : StringUtils.trimToEmpty(value).toUpperCase().toCharArray())
        {
            if (item == 'W' || item == 'H' || item == 'R')
            {
                values.add(String.valueOf(item));
            }
        }
        return new ArrayList<>(values);
    }

    /** 核电来源候选只接受 W/H，避免模板匹配成功时把 R 类型重新带入列表。 */
    private List<String> extractNuclearCandidateTypes(String value)
    {
        return extractWitnessTypes(value).stream()
                .filter(item -> "W".equals(item) || "H".equals(item))
                .toList();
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

    /** 保存阶段规范化质量控制点串，并拒绝无法识别的新编码。 */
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
                throw new ServiceException("见证类型格式无效");
            }
        }
        if (pointType.length() > 10)
        {
            throw new ServiceException("见证类型长度不能超过10个字符");
        }
        if (extractWitnessTypes(pointType).isEmpty())
        {
            throw new ServiceException("见证类型格式无效");
        }
        return pointType;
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
        Set<Long> ids = ownerUserIds(plans);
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
        fillOwnerDisplayNames(plans, nickNames);
    }

    private Set<Long> ownerUserIds(List<SfInternalWitnessPlan> plans)
    {
        Set<Long> ids = new LinkedHashSet<>();
        for (SfInternalWitnessPlan plan : plans)
            for (String part : StringUtils.trimToEmpty(plan.getOwnerName()).split("/"))
            {
                Long id = ownerId(part.trim());
                if (id != null) ids.add(id);
            }
        return ids;
    }

    private void fillOwnerDisplayNames(List<SfInternalWitnessPlan> plans, Map<Long, String> nickNames)
    {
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
        SfInternalWitnessMatchStatus match = SfInternalWitnessMatchStatus.fromCode(plan.getMatchStatus());
        plan.setPlanStatusLabel(status == null ? "" : status.getLabel());
        plan.setMatchStatusLabel(match == null ? "" : match.getLabel());
        plan.setIsAbLabel(Objects.equals(plan.getIsAb(), 1) ? "是" : "否");
        plan.setIsNuclearLabel(yesNoLabel(plan.getIsNuclear()));
        plan.setOnlineFlowLabel(Objects.equals(plan.getOnlineFlowFlag(), 1) ? "是" : "否");
        plan.setResponsibleAreaLabel(StringUtils.defaultString(plan.getResponsibleAreaJson()));
    }

    /** 是/否展示文本取自 BusinessYesNo，与 meta 下发的选项保持同一文案；空值展示为空。 */
    private static String yesNoLabel(Integer value)
    {
        Integer code = BusinessYesNo.parseCode(value);
        return java.util.Arrays.stream(BusinessYesNo.values()).filter(item -> item.getCode().equals(code))
                .map(BusinessYesNo::getLabel).findFirst().orElse("");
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

    private String planIntegrityKey(String value)
    {
        return BusinessIntegrity.planKey("internal-plan-key-v1", value);
    }
}
