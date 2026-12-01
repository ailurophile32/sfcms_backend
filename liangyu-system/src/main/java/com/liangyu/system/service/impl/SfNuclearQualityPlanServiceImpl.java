package com.liangyu.system.service.impl;

import com.liangyu.system.utils.WorkflowNodeActions;
import com.liangyu.system.utils.SupplierBusinessScope;
import com.liangyu.system.utils.NuclearQualityPlanCoverFields;
import com.liangyu.system.utils.NuclearQualityPlanCoverWord;
import com.liangyu.system.utils.NuclearQualityPlanWorkflowSignatures;
import com.liangyu.system.utils.NuclearQualityPlanRevision;
import com.liangyu.system.utils.NuclearQualityPlanWordContent;

import com.alibaba.fastjson2.JSON;
import com.alibaba.fastjson2.JSONArray;
import com.liangyu.common.utils.file.FileUploadUtils;
import com.liangyu.common.utils.file.LimitedStreams;
import com.alibaba.fastjson2.JSONObject;
import com.liangyu.common.constant.HttpStatus;
import com.liangyu.common.enums.BusinessTextMode;
import com.liangyu.common.exception.ServiceException;
import com.liangyu.common.utils.DateUtils;
import com.liangyu.common.utils.StringUtils;
import com.liangyu.common.utils.SecurityUtils;
import com.liangyu.common.utils.poi.CurrentViewExcelExporter;
import com.liangyu.common.utils.text.BusinessTextNormalizer;
import com.liangyu.system.domain.SfNuclearQualityPlan;
import com.liangyu.system.domain.vo.SfNuclearQualityPlanUpgradeRequest;
import com.liangyu.system.domain.SfNuclearQualityPlanEditRecord;
import com.liangyu.system.mapper.SfNuclearQualityPlanEditRecordMapper;
import com.liangyu.system.utils.SfNuclearQualityPlanSnapshot;
import com.liangyu.system.utils.NuclearQualityPlanDdp;
import com.liangyu.system.utils.NuclearQualityPlanFlowImage;
import com.liangyu.system.domain.SfCnncQualityPlanChange;
import com.liangyu.system.domain.SysWorkflowInstance;
import com.liangyu.system.utils.WorkflowHistoryRoundSupport;
import com.liangyu.system.utils.WorkflowBusinessFormAudit;
import com.liangyu.system.domain.SysWorkflowTask;
import com.liangyu.system.domain.vo.CurrentViewExportScope;
import com.liangyu.system.domain.vo.ExportViewColumn;
import com.liangyu.system.domain.vo.SfNuclearQualityPlanCurrentViewExportRequest;
import com.liangyu.system.domain.vo.SfNuclearQualityPlanExportVo;
import com.liangyu.system.enums.NuclearQualityPlanStage;
import com.liangyu.system.enums.NuclearQualityPlanStatus;
import com.liangyu.system.enums.NuclearQualityPlanDisplayStatus;
import com.liangyu.system.enums.NuclearTemplateType;
import com.liangyu.system.enums.WorkflowAction;
import com.liangyu.system.enums.WorkflowInstanceStatus;
import com.liangyu.system.enums.WorkflowNodeType;
import com.liangyu.system.enums.WorkflowSignMode;
import com.liangyu.system.enums.BusinessFormKey;
import com.liangyu.system.mapper.SfNuclearQualityPlanMapper;
import com.liangyu.system.mapper.SfWitnessPointTemplateMapper;
import com.liangyu.system.service.ISfNuclearQualityPlanService;
import com.liangyu.system.service.ISysFormCodeService;
import com.liangyu.system.service.ISysWorkflowInstanceService;
import com.liangyu.system.utils.OptionSearchUtils;
import org.apache.poi.hwpf.HWPFDocument;
import org.apache.poi.poifs.filesystem.FileMagic;
import org.apache.poi.hwpf.usermodel.*;
import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.DataFormatter;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.ss.usermodel.WorkbookFactory;
import org.apache.poi.xwpf.usermodel.XWPFDocument;
import org.apache.poi.xwpf.usermodel.XWPFTable;
import org.apache.poi.xwpf.usermodel.XWPFTableCell;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;
import jakarta.servlet.http.HttpServletResponse;

import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Date;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.Function;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 核电质量计划实现：维护模板表单、阶段校验和文件导入，并将流转委托通用流程服务。
 * 业务状态/阶段与流程实例在同一事务更新，避免业务单和待办状态不一致。
 */
@Service
public class SfNuclearQualityPlanServiceImpl implements ISfNuclearQualityPlanService
{
    private static final Integer FORM_KEY = BusinessFormKey.NUCLEAR_QUALITY_PLAN.code();
    private static final int TEMPLATE_CGN = NuclearTemplateType.CGN.getCode();
    private static final int TEMPLATE_CNNC = NuclearTemplateType.CNNC.getCode();
    private static final int STATUS_DRAFT = NuclearQualityPlanStatus.DRAFT.getCode();
    private static final int STATUS_EDITING = NuclearQualityPlanStatus.PREPARING.getCode();
    private static final int STATUS_APPROVING = NuclearQualityPlanStatus.APPROVING.getCode();
    private static final int STATUS_COMPLETED = NuclearQualityPlanStatus.COMPLETED.getCode();
    private static final int STATUS_CLOSED = NuclearQualityPlanStatus.CLOSED.getCode();
    private static final int STATUS_TERMINATED = NuclearQualityPlanStatus.TERMINATED.getCode();
    private static final int STAGE_IMPORT_DISTRIBUTION = NuclearQualityPlanStage.IMPORT_DISTRIBUTION.getCode();
    private static final int STAGE_PROCESS_PREPARATION = NuclearQualityPlanStage.PROCESS_PREPARATION.getCode();
    private static final int STAGE_PROCESS_INTERNAL_REVIEW = NuclearQualityPlanStage.PROCESS_INTERNAL_REVIEW.getCode();
    private static final int STAGE_PROCESS_INTERNAL_APPROVAL = NuclearQualityPlanStage.PROCESS_INTERNAL_APPROVAL.getCode();
    private static final int STAGE_QUALITY_COUNTERSIGN = NuclearQualityPlanStage.QUALITY_COUNTERSIGN.getCode();
    private static final int STAGE_COMPLETED = NuclearQualityPlanStage.COMPLETED.getCode();
    private static final String NODE_PROCESS_INTERNAL_REVIEW = "PROCESS_INTERNAL_REVIEW";
    private static final String NODE_PROCESS_INTERNAL_APPROVAL = "PROCESS_INTERNAL_APPROVAL";
    private static final String NODE_QUALITY_COUNTERSIGN = "QUALITY_COUNTERSIGN";
    private static final String COVER_DRAFTED_BY = "draftedBy";
    private static final String COVER_CHECKED_BY = "checkedBy";
    private static final String COVER_REVIEWED_BY = "reviewedBy";
    private static final String COVER_APPROVED_BY = "approvedBy";
    private static final Pattern CNNC_UNIT_PATTERN = Pattern.compile("\\d+\\s*号");
    private static final Pattern CGN_SEQUENCE_PATTERN = Pattern.compile("\\d+(?:[.．。]\\d+)*");
    private static final int CNNC_QUALITY_ROW_WIDTH = 13;
    private static final Set<String> IMPORT_POINT_VALUES = Set.of("R", "W", "H");
    private static final String[] CNNC_HEADER_STOP_LABELS = new String[] {
            "机组号", "质量计划编号", "核安全等级", "版本", "质保等级", "规范等级", "图号", "内部编号",
            "零部件名称", "零部件材料", "符号说明"
    };

    @Autowired
    private CurrentViewExportColumnTitleResolver currentViewExportColumnTitleResolver;

    @Autowired
    private SfNuclearQualityPlanMapper planMapper;

    @Autowired
    private com.liangyu.system.mapper.SysUserMapper signatureUserMapper;

    @Autowired
    private SfNuclearQualityPlanEditRecordMapper editRecordMapper;

    @Autowired
    private SfWitnessPointTemplateMapper witnessPointTemplateMapper;

    @Autowired
    private ISysFormCodeService formCodeService;

    @Autowired
    private ISysWorkflowInstanceService workflowInstanceService;

    @Override
    public List<SfNuclearQualityPlan> selectNuclearQualityPlanList(SfNuclearQualityPlan plan,
            String currentUsername)
    {
        normalizeQuery(plan);
        plan.setPlanScope(SupplierBusinessScope.scope());
        plan.getParams().put("currentUsername", trimToNull(currentUsername));
        plan.getParams().remove("currentUserId");
        List<SfNuclearQualityPlan> rows = planMapper.selectNuclearQualityPlanList(plan);
        enrichChangeSummaries(rows);
        if (!rows.isEmpty()) fillListPermissions(rows, SecurityUtils.getUserId());
        return rows;
    }

    @Override
    public List<SfNuclearQualityPlan> selectNuclearQualityPlanList(SfNuclearQualityPlan plan, Long currentUserId)
    {
        normalizeQuery(plan);
        plan.setPlanScope(SupplierBusinessScope.scope());
        plan.getParams().put("currentUserId", currentUserId);
        plan.getParams().remove("currentUsername");
        List<SfNuclearQualityPlan> rows = planMapper.selectNuclearQualityPlanList(plan);
        enrichChangeSummaries(rows);
        fillListPermissions(rows, currentUserId);
        return rows;
    }

    /** 保留列表投影并批量计算办理资格；旧版只允许继续已有实例，不能发起新流程。 */
    private void fillListPermissions(List<SfNuclearQualityPlan> rows, Long userId)
    {
        if (SupplierBusinessScope.supplier()) { rows.forEach(row -> row.setCanOperate(false)); return; }
        workflowInstanceService.fillWorkflowListPermissions(FORM_KEY, rows, userId,
                SfNuclearQualityPlan::getWorkflowInstanceId,
                row -> (row.getHistorical() && row.getWorkflowInstanceId() == null)
                        || NuclearQualityPlanStatus.terminalStatuses().contains(row.getStatus()),
                SfNuclearQualityPlan::setCanOperate);
    }

    /**
     * 一次批量查询当前结果集的有效中核变更单，避免列表逐行访问数据库。
     * 广核计划不参与查询，响应固定保持 null / “-”。
     */
    private void enrichChangeSummaries(List<SfNuclearQualityPlan> plans)
    {
        if (plans == null || plans.isEmpty())
        {
            return;
        }
        if (SupplierBusinessScope.supplier()) { plans.forEach(plan -> plan.setHasChange(null)); return; }
        List<Long> cnncPlanIds = plans.stream()
                .filter(plan -> plan != null && Integer.valueOf(TEMPLATE_CNNC).equals(plan.getTemplateType()))
                .map(SfNuclearQualityPlan::getPlanId)
                .filter(java.util.Objects::nonNull)
                .distinct()
                .toList();
        Map<Long, List<SfNuclearQualityPlan.RelatedChange>> changesByPlan = new HashMap<>();
        if (!cnncPlanIds.isEmpty())
        {
            List<SfCnncQualityPlanChange> links = planMapper.selectNuclearQualityPlanChangeLinks(
                    cnncPlanIds.toArray(Long[]::new));
            if (links != null)
            {
                for (SfCnncQualityPlanChange link : links)
                {
                    if (link == null || link.getSourcePlanId() == null || link.getChangeId() == null
                            || StringUtils.isBlank(link.getChangeNo()))
                    {
                        continue;
                    }
                    changesByPlan.computeIfAbsent(link.getSourcePlanId(), key -> new ArrayList<>())
                            .add(new SfNuclearQualityPlan.RelatedChange(link.getChangeId(), link.getChangeNo()));
                }
            }
        }
        for (SfNuclearQualityPlan plan : plans)
        {
            if (plan == null || !Integer.valueOf(TEMPLATE_CNNC).equals(plan.getTemplateType()))
            {
                if (plan != null)
                {
                    plan.setHasChange(null);
                    plan.setRelatedChanges(List.of());
                }
                continue;
            }
            List<SfNuclearQualityPlan.RelatedChange> related = changesByPlan.getOrDefault(
                    plan.getPlanId(), List.of());
            plan.setRelatedChanges(related);
            plan.setHasChange(related.isEmpty() ? 0 : 1);
        }
    }

    @Override
    public List<SfNuclearQualityPlanExportVo> selectNuclearQualityPlanExportList(SfNuclearQualityPlan plan,
            String currentUsername)
    {
        List<SfNuclearQualityPlanExportVo> rows = new ArrayList<>();
        for (SfNuclearQualityPlan item : selectNuclearQualityPlanList(plan, currentUsername))
        {
            SfNuclearQualityPlanExportVo row = new SfNuclearQualityPlanExportVo();
            row.setTemplateType(templateLabel(item.getTemplateType()));
            row.setProjectName(item.getProjectName());
            row.setPlanNo(item.getPlanNo());
            row.setSubject(item.getSubject());
            row.setRevision(item.getRevision());
            row.setStatus(item.getDisplayStatusLabel());
            row.setUpdateTime(item.getUpdateTime() == null ? item.getCreateTime() : item.getUpdateTime());
            rows.add(row);
        }
        return rows;
    }

    /**
     * 按核电质量计划当前可见列导出全部匹配或所选记录。
     *
     * @param response HTTP响应
     * @param request 当前视图、范围、筛选和排序参数
     */
    @Override
    public void exportCurrentView(HttpServletResponse response, SfNuclearQualityPlanCurrentViewExportRequest request,
            String currentUsername)
    {
        exportCurrentView(response, request, currentUsername, null);
    }

    @Override
    public void exportCurrentView(HttpServletResponse response, SfNuclearQualityPlanCurrentViewExportRequest request,
            Long currentUserId)
    {
        exportCurrentView(response, request, null, currentUserId);
    }

    private void exportCurrentView(HttpServletResponse response, SfNuclearQualityPlanCurrentViewExportRequest request,
            String currentUsername, Long currentUserId)
    {
        validateCurrentViewRequest(request);
        List<CurrentViewExcelExporter.Column<SfNuclearQualityPlan>> columns = resolveCurrentViewColumns(
            request.getView().getColumns(), currentViewRegistry());
        columns = currentViewExportColumnTitleResolver.resolve(
            request.getView().getTableName(), columns);
        List<SfNuclearQualityPlan> rows = resolveCurrentViewPlans(request, currentUsername, currentUserId);
        if (rows.isEmpty())
        {
            throw badRequest(CurrentViewExportScope.ALL.equals(request.getScope())
                ? "当前筛选条件下没有可导出的核电质量计划" : "请选择要导出的核电质量计划");
        }
        CurrentViewExcelExporter.export(response, rows, columns, "核电质量计划当前列表",
            "核电质量计划当前列表.xlsx");
    }

    /** 校验核电质量计划当前视图的结构、表格标识、筛选枚举和排序参数。 */
    private void validateCurrentViewRequest(SfNuclearQualityPlanCurrentViewExportRequest request)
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
        if (request.getView() == null || StringUtils.isBlank(trimToNull(request.getView().getTableName())))
        {
            throw badRequest("当前视图表格标识不能为空");
        }
        if (!(SupplierBusinessScope.supplier() ? "plan-supplier-nuclear-quality-plan" : "plan-nuclear-quality-plan").equals(request.getView().getTableName().trim()))
        {
            throw badRequest("当前接口不支持表格标识：" + request.getView().getTableName());
        }
        if (request.getView().getColumns() == null || request.getView().getColumns().isEmpty())
        {
            throw badRequest("当前视图至少保留一个可导出业务列");
        }
        if (request.getTemplateType() != null
                && request.getTemplateType() != TEMPLATE_CGN && request.getTemplateType() != TEMPLATE_CNNC)
        {
            throw badRequest("模板筛选值只能为0或1");
        }
        if (request.getStatus() != null
                && (request.getStatus() < STATUS_DRAFT || request.getStatus() > STATUS_TERMINATED))
        {
            throw badRequest("状态筛选值不正确");
        }
        if (StringUtils.isBlank(trimToNull(request.getOrderByColumn()))
                && StringUtils.isNotBlank(trimToNull(request.getIsAsc())))
        {
            throw badRequest("排序方向必须与排序字段同时提交");
        }
    }

    /** 按全部或所选范围查询核电质量计划，并保留数据库当前列表排序。 */
    private List<SfNuclearQualityPlan> resolveCurrentViewPlans(SfNuclearQualityPlanCurrentViewExportRequest request,
            String currentUsername, Long currentUserId)
    {
        SfNuclearQualityPlan query = new SfNuclearQualityPlan();
        query.getParams().put("exportSummary", Boolean.TRUE);
        List<Long> selectedIds = List.of();
        if (CurrentViewExportScope.SELECTED.equals(request.getScope()))
        {
            selectedIds = normalizeSelectedPlanIds(request.getPlanIds());
            query.setPlanIds(selectedIds.toArray(Long[]::new));
        }
        else
        {
            query.setTemplateType(request.getTemplateType());
            query.setProductType(trimToNull(request.getProductType()));
            query.setProjectName(trimToNull(request.getProjectName()));
            query.setPlanTitle(trimToNull(request.getPlanTitle()));
            query.setPlanNo(trimToNull(request.getPlanNo()));
            query.setSubject(trimToNull(request.getSubject()));
            query.setStatus(request.getStatus());
            query.setDisplayStatus(request.getDisplayStatus());
            query.setFilter(trimToNull(request.getFilter()));
        }
        applyCurrentViewOrder(query, request.getOrderByColumn(), request.getIsAsc());

        List<SfNuclearQualityPlan> queried = currentUserId == null
                ? selectNuclearQualityPlanList(query, currentUsername)
                : selectNuclearQualityPlanList(query, currentUserId);
        List<SfNuclearQualityPlan> plans = queried == null ? new ArrayList<>() : new ArrayList<>(queried);
        if (CurrentViewExportScope.SELECTED.equals(request.getScope()))
        {
            Set<Long> foundPlanIds = new HashSet<>();
            for (SfNuclearQualityPlan plan : plans)
            {
                if (plan != null && plan.getPlanId() != null)
                {
                    foundPlanIds.add(plan.getPlanId());
                }
            }
            for (Long planId : selectedIds)
            {
                if (!foundPlanIds.contains(planId))
                {
                    throw badRequest("核电质量计划ID " + planId + " 不存在或不可导出");
                }
            }
        }
        return plans;
    }

    /** 校验当前列表排序字段和方向，并写入仅供 Mapper 使用的固定白名单参数。 */
    private void applyCurrentViewOrder(SfNuclearQualityPlan query, String orderByColumn, String isAsc)
    {
        String requestedColumn = trimToNull(orderByColumn);
        if (requestedColumn == null || SupplierBusinessScope.supplier() && "productType".equals(requestedColumn))
        {
            return;
        }
        String normalizedColumn = switch (requestedColumn)
        {
            case "template", "templateType" -> "templateType";
            case "productType", "projectName", "planTitle", "planNo", "subject", "revision", "status", "updateTime",
                    "hasChange", "relatedChangeNo", "currentNodeName", "currentAssigneeName", "stage",
                    "createBy", "createTime", "remark", "updateBy" ->
                requestedColumn;
            default -> throw badRequest("当前列表不支持排序字段：" + orderByColumn);
        };

        String direction = trimToNull(isAsc);
        boolean descending = "descending".equalsIgnoreCase(direction) || "desc".equalsIgnoreCase(direction);
        if (direction != null && !descending && !"ascending".equalsIgnoreCase(direction)
                && !"asc".equalsIgnoreCase(direction))
        {
            throw badRequest("当前列表不支持排序方向：" + isAsc);
        }
        query.getParams().put("exportOrderByColumn", normalizedColumn);
        query.getParams().put("exportDescending", descending);
    }

    /** 校验所选核电质量计划ID，任一非法或重复值都会终止整次导出。 */
    private List<Long> normalizeSelectedPlanIds(List<Long> planIds)
    {
        if (planIds == null || planIds.isEmpty())
        {
            throw badRequest("请选择要导出的核电质量计划");
        }
        LinkedHashSet<Long> normalized = new LinkedHashSet<>();
        for (Long planId : planIds)
        {
            if (planId == null || planId <= 0)
            {
                throw badRequest("核电质量计划ID必须为正整数");
            }
            if (!normalized.add(planId))
            {
                throw badRequest("核电质量计划ID存在重复值：" + planId);
            }
        }
        return new ArrayList<>(normalized);
    }

    /** 注册核电质量计划当前列表允许导出的业务列及页面显示值。 */
    private Map<String, CurrentViewExcelExporter.Column<SfNuclearQualityPlan>> currentViewRegistry()
    {
        Map<String, CurrentViewExcelExporter.Column<SfNuclearQualityPlan>> registry = new LinkedHashMap<>();
        registry.put("template", registeredColumn("template", "模板", 90,
            plan -> templateLabel(plan.getTemplateType())));
        if (!SupplierBusinessScope.supplier())
            registry.put("productType", registeredColumn("productType", "产品类型", 140,
                SfNuclearQualityPlan::getProductType));
        registry.put("projectName", registeredColumn("projectName", "项目名称", 180,
            SfNuclearQualityPlan::getProjectName));
        registry.put("planTitle", registeredColumn("planTitle", "计划名称", 260,
            SfNuclearQualityPlan::getPlanTitle));
        registry.put("planNo", registeredColumn("planNo", "质量计划编号", 180,
            SfNuclearQualityPlan::getPlanNo));
        registry.put("subject", registeredColumn("subject", "制造工序/物料", 220,
            SfNuclearQualityPlan::getSubject));
        registry.put("revision", registeredColumn("revision", "版本 Rev", 120,
            SfNuclearQualityPlan::getRevision));
        registry.put("status", registeredColumn("status", "状态", 150,
            SfNuclearQualityPlan::getDisplayStatusLabel));
        registry.put("updateTime", registeredColumn("updateTime", "更新时间", 180,
            plan -> formatCurrentViewDate(displayUpdateTime(plan))));
        registry.put("hasChange", registeredColumn("hasChange", "是否有变更", 120,
            SfNuclearQualityPlan::getHasChangeLabel));
        registry.put("relatedChangeNo", registeredColumn("relatedChangeNo", "关联变更单号", 300,
            SfNuclearQualityPlan::getRelatedChangeNo));
        registry.put("currentNodeName", registeredColumn("currentNodeName", "当前节点", 180,
            SfNuclearQualityPlan::getCurrentNodeName));
        registry.put("currentAssigneeName", registeredColumn("currentAssigneeName", "当前办理人", 150,
            SfNuclearQualityPlan::getCurrentAssigneeName));
        registry.put("stage", registeredColumn("stage", "流程阶段", 110,
            SfNuclearQualityPlan::getStage));
        registry.put("createBy", registeredColumn("createBy", "创建人", 130,
            SfNuclearQualityPlan::getCreateBy));
        registry.put("createTime", registeredColumn("createTime", "创建时间", 180,
            plan -> formatCurrentViewDate(plan.getCreateTime())));
        registry.put("remark", registeredColumn("remark", "备注", 240,
            SfNuclearQualityPlan::getRemark));
        registry.put("updateBy", registeredColumn("updateBy", "更新人", 130,
            SfNuclearQualityPlan::getUpdateBy));
        return registry;
    }

    /** 创建服务端固定标题、默认宽度和值提取函数绑定的注册列。 */
    private <T> CurrentViewExcelExporter.Column<T> registeredColumn(String key, String title, int width,
            Function<T, Object> extractor)
    {
        return new CurrentViewExcelExporter.Column<>(key, title, width, extractor);
    }

    /** 按前端最终列顺序解析白名单列，并校验重复列和列宽。 */
    private <T> List<CurrentViewExcelExporter.Column<T>> resolveCurrentViewColumns(
            List<ExportViewColumn> requested, Map<String, CurrentViewExcelExporter.Column<T>> registry)
    {
        List<CurrentViewExcelExporter.Column<T>> resolved = new ArrayList<>();
        Set<String> seen = new HashSet<>();
        for (ExportViewColumn requestColumn : requested)
        {
            if (requestColumn == null || StringUtils.isBlank(trimToNull(requestColumn.getColumnKey())))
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

    /** 返回列表显示使用的更新时间，未更新时回退创建时间。 */
    private Date displayUpdateTime(SfNuclearQualityPlan plan)
    {
        return plan.getUpdateTime() == null ? plan.getCreateTime() : plan.getUpdateTime();
    }

    /** 将更新时间转换为页面和固定导出沿用的格式。 */
    private String formatCurrentViewDate(Date value)
    {
        return value == null ? "-" : DateUtils.parseDateToStr("yyyy-MM-dd HH:mm:ss", value);
    }

    /** 创建统一的HTTP 400导出参数异常。 */
    private ServiceException badRequest(String message)
    {
        return new ServiceException(message, HttpStatus.BAD_REQUEST);
    }

    @Override
    public SfNuclearQualityPlan selectNuclearQualityPlanById(Long planId, Long userId, String currentUsername)
    {
        SfNuclearQualityPlan plan = requireExisting(planId);
        assertDraftVisible(plan, userId, currentUsername);
        return enrichNuclearQualityPlanDetail(plan, userId);
    }

    /** 保留详情同源的草稿归属校验，避免只读子资源先计算办理、撤回和终止权限。 */
    @Override
    public void checkNuclearQualityPlanReadAccess(Long planId, Long userId, String currentUsername)
    {
        assertDraftVisible(requireExisting(planId), userId, currentUsername);
    }

    /** 补充详情派生信息；流程动作已在变更前完成授权，不在返回新状态时重复做草稿读权限判断。 */
    private SfNuclearQualityPlan enrichNuclearQualityPlanDetail(SfNuclearQualityPlan plan, Long userId)
    {
        if (plan.getWorkflowInstanceId() == null) return enrichNuclearQualityPlanView(plan, userId);
        // 只在写入完成后的响应组装中加载当前事实，不能把推进前的读取用于新节点回显。
        return workflowInstanceService.withWorkflowReadSnapshot(List.of(plan.getWorkflowInstanceId()),
                () -> enrichNuclearQualityPlanView(plan, userId));
    }

    /** 同一份当前实例、任务和日志用于完整详情与动作权限计算。 */
    private SfNuclearQualityPlan enrichNuclearQualityPlanView(SfNuclearQualityPlan plan, Long userId)
    {
        NuclearQualityPlanRevision.apply(plan);
        if (Integer.valueOf(1).equals(plan.getPlanScope()))
        {
            boolean referenced = planMapper.countSupplierPlanReferences(plan.getPlanId()) > 0;
            plan.setSourceDefinitionLocked(referenced);
            plan.setSourceDefinitionLockedReason(referenced
                    ? com.liangyu.system.utils.SupplierNuclearSourceProtection.REASON : null);
            plan.setCanOperate(false); plan.setCanEditBody(false); plan.setCanTerminate(false);
            plan.setCanWithdraw(false); plan.setCanReject(false); plan.setWorkflowNodes(new JSONArray());
            return plan;
        }
        enrichChangeSummaries(List.of(plan));
        enrichWorkflowSummary(plan);
        plan.setCanOperate(canOperate(plan, userId));
        plan.setCanEditBody(Boolean.TRUE.equals(plan.getCanOperate()) && isBodyEditApproval(plan));
        plan.setCanTerminate(canTerminate(plan, userId));
        plan.setCanWithdraw(canWithdraw(plan, userId));
        if (isHistoricalReadOnly(plan))
        {
            plan.setCanOperate(false);
            plan.setCanEditBody(false);
            plan.setCanTerminate(false);
            plan.setCanWithdraw(false);
            plan.setCanReject(false);
        }
        return plan;
    }

    private SfNuclearQualityPlan selectNuclearQualityPlanOperationResult(Long planId, Long userId)
    {
        return enrichNuclearQualityPlanDetail(requireExisting(planId), userId);
    }

    /** 草稿只允许创建人读取，非草稿继续沿用既有流程和菜单权限。 */
    private void assertDraftVisible(SfNuclearQualityPlan plan, Long currentUserId, String currentUsername)
    {
        if (Integer.valueOf(STATUS_DRAFT).equals(plan.getStatus())
                && !isCreator(plan, currentUserId, currentUsername))
        {
            throw new ServiceException("无权查看该核电质量计划草稿");
        }
    }

    /** 用户ID优先；仅为未迁移存量数据保留账号比较。 */
    private boolean isCreator(SfNuclearQualityPlan plan, Long currentUserId, String currentUsername)
    {
        if (plan.getCreateUserId() != null || currentUserId != null)
        {
            return Objects.equals(plan.getCreateUserId(), currentUserId);
        }
        return Objects.equals(plan.getCreateBy(), trimToNull(currentUsername));
    }

    @Override
    public List<SfNuclearQualityPlanEditRecord> selectEditRecords(Long planId)
    {
        return editRecordMapper.selectEditRecords(planId);
    }

    @Override
    public SfNuclearQualityPlanEditRecord selectEditRecord(Long planId, Long recordId)
    {
        requireExisting(planId);
        SfNuclearQualityPlanEditRecord record = editRecordMapper.selectEditRecord(planId, recordId);
        if (record == null) throw new ServiceException("修改记录不存在或不属于当前质量计划");
        return record;
    }

    private String templateLabel(Integer code)
    {
        if (code == null)
        {
            return "";
        }
        try
        {
            return NuclearTemplateType.fromCode(code).getLabel();
        }
        catch (IllegalArgumentException e)
        {
            return String.valueOf(code);
        }
    }

    private String statusLabel(Integer code)
    {
        if (code == null)
        {
            return "";
        }
        try
        {
            return NuclearQualityPlanStatus.fromCode(code).getLabel();
        }
        catch (IllegalArgumentException e)
        {
            return String.valueOf(code);
        }
    }

    @Override
    // 历史聚合在本次查询内复用实例读取，保留任务、日志、沟通记录的原有校验。
    @Transactional(propagation = Propagation.SUPPORTS, readOnly = true)
    public JSONObject selectWorkflowHistory(Long planId)
    {
        SfNuclearQualityPlan plan = requireExisting(planId);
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
            throw new ServiceException("流程实例不存在");
        }
        result.put("instanceStartTime", instance.getCreateTime());
        result.put("instanceEndTime", Integer.valueOf(1).equals(instance.getInstanceStatus())
                || Integer.valueOf(3).equals(instance.getInstanceStatus())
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
        WorkflowHistoryRoundSupport.applySignModes(grouped.values(), instance, tasks);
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

    private void enrichWorkflowSummary(SfNuclearQualityPlan plan)
    {
        // 列表只返回当前节点摘要；完整任务和日志仅在用户打开流程记录时查询。
        if (plan.getWorkflowInstanceId() == null)
        {
            JSONArray nodes = readEnabledNodesOrEmpty();
            plan.setWorkflowNodes(workflowNodes(nodes));
            enrichWorkflowButtons(plan, nodes, (plan.getStage() == null ? STAGE_IMPORT_DISTRIBUTION : plan.getStage()) - 1);
            plan.setCanWithdraw(false);
            plan.setCompletedAssigneeCount(0);
            plan.setTotalAssigneeCount(0);
            return;
        }
        SysWorkflowInstance instance = workflowInstanceService.selectWorkflowInstanceById(plan.getWorkflowInstanceId());
        if (instance == null)
        {
            return;
        }
        plan.setCurrentNodeCode(instance.getCurrentNodeCode());
        plan.setCurrentNodeName(instance.getCurrentNodeName());
        plan.setCurrentAssigneeName(instance.getCurrentAssigneeName());
        JSONArray nodes = readNodes(instance.getConfigSnapshot());
        plan.setWorkflowNodes(workflowNodes(nodes));
        int nodeIndex = instance.getCurrentNodeIndex() == null ? 0 : instance.getCurrentNodeIndex();
        enrichWorkflowButtons(plan, nodes, nodeIndex);
        List<Long> pendingIds = new ArrayList<>();
        int completed = 0;
        int total = 0;
        List<SysWorkflowTask> tasks = workflowInstanceService.selectWorkflowTaskHistory(instance.getInstanceId());
        if (tasks != null)
        {
            for (SysWorkflowTask task : tasks)
            {
                if (!Integer.valueOf(instance.getCurrentNodeRound()).equals(task.getNodeRound())
                        || !Integer.valueOf(0).equals(task.getRecordType())
                        || WorkflowAction.TRANSFER.getCode().equals(task.getActionCode()))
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
        plan.setCurrentAssigneeIds(pendingIds);
        plan.setCompletedAssigneeCount(completed);
        plan.setTotalAssigneeCount(total);
    }

    private void enrichWorkflowButtons(SfNuclearQualityPlan plan, JSONArray nodes, int nodeIndex)
    {
        // 按实例冻结快照计算按钮，避免前端硬编码节点语义或读取最新配置影响旧流程。
        if (nodeIndex < 0 || nodeIndex >= nodes.size())
        {
            plan.setCanReject(false);
            plan.setSubmitButtonText("提交");
            return;
        }
        JSONObject node = nodes.getJSONObject(nodeIndex);
        WorkflowNodeType nodeType = WorkflowNodeType.fromValue(node.get("type"));
        plan.setCurrentNodeType(nodeType.getCode());
        if (StringUtils.isEmpty(plan.getCurrentNodeName()))
        {
            plan.setCurrentNodeName(trim(node.getString("name")));
        }
        // 结束节点按流程配置不保存 signMode，也不展示退回/提交类动作。
        if (WorkflowNodeType.END == nodeType)
        {
            plan.setCanReject(false);
            plan.setSubmitButtonText("提交");
            return;
        }
        plan.setSignMode(WorkflowSignMode.fromCode(node.getInteger("signMode"), node.getString("name")).getCode());
        plan.setCanReject(WorkflowNodeActions.canReject(nodes, nodeIndex));
        plan.setSubmitButtonText(submitButtonText(nodes, nodeIndex, node));
    }

    private String submitButtonText(JSONArray nodes, int nodeIndex, JSONObject node)
    {
        String configured = trim(node.getString("submitButtonText"));
        if (!StringUtils.isEmpty(configured))
        {
            return configured;
        }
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
        return StringUtils.isEmpty(nextName) ? "提交" : "分发至" + nextName;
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
            // 查询停用流程时保留业务数据，流程节点按空配置展示。
            return new JSONArray();
        }
    }

    @Override
    public JSONObject selectNuclearQualityPlanOptions(Long userId)
    {
        JSONObject data = new JSONObject();
        data.put("templateOptions", NuclearTemplateType.options());
        data.put("statusOptions", SupplierBusinessScope.supplier() ? optionArray(new Object[][] {{ "已入库", 3 }}) : NuclearQualityPlanStatus.options());
        data.put("displayStatusOptions", SupplierBusinessScope.supplier() ? optionArray(new Object[][] {{ "已入库", 6 }}) : NuclearQualityPlanDisplayStatus.options());
        data.put("terminalStatuses", NuclearQualityPlanStatus.terminalStatuses());
        data.put("deleteCandidateStatuses", NuclearQualityPlanStatus.deleteCandidateStatuses());
        JSONArray nodes = new JSONArray();
        boolean workflowEnabled = false;
        try
        {
            if (!SupplierBusinessScope.supplier()) {
                nodes = readNodes(workflowInstanceService.ensureEnabledWorkflowSnapshot(FORM_KEY, null).getConfigSnapshot());
                workflowEnabled = true;
            }
        }
        catch (ServiceException exception)
        {
            // 列表筛选仍可读取，但必须向页面保留流程不可用的具体原因，不能伪装成正常空配置。
            data.put("workflowUnavailableReason", exception.getMessage());
        }
        data.put("workflowNodes", workflowNodes(nodes));
        data.put("stageOptions", stageOptions(nodes));
        data.put("noticePointOptions", optionArray(new Object[][] {
                { "R", "R" },
                { "W", "W" },
                { "H", "H" }
        }));
        data.put("qualityControlPointOptions", optionArray(new Object[][] {
                { "R", "R" },
                { "W", "W" },
                { "H", "H" }
        }));
        data.put("qaGradeOptions", optionArray(new Object[][] {
                { "Q1", "Q1" },
                { "Q2", "Q2" },
                { "Q3", "Q3" },
                { "NA", "NA" }
        }));
        data.put("nuclearSafetyClassOptions", optionArray(new Object[][] {
                { "NC", "NC" },
                { "1E", "1E" },
                { "非核级", "非核级" }
        }));
        data.put("specGradeOptions", optionArray(new Object[][] {
                { "S1", "S1" },
                { "S2", "S2" },
                { "S3", "S3" },
                { "NA", "NA" }
        }));
        data.put("supplier", SupplierBusinessScope.supplier());
        data.put("initialCanOperate", SupplierBusinessScope.supplier() || workflowEnabled && canStartWorkflow(userId));
        data.put("firstNodeHasAssignees", workflowEnabled && workflowInstanceService.hasFirstNodeAssignees(FORM_KEY));
        return data;
    }

    /** 模块内远程查询产品类型，数据源只取当前有效见证点模板。 */
    @Override
    public List<Map<String, Object>> selectProductTypeOptions(String keyword, String selectedValue, Integer pageNum,
            Integer pageSize)
    {
        if (SupplierBusinessScope.supplier()) return List.of();
        return witnessPointTemplateMapper.selectTemplateProductTypeOptions(
                OptionSearchUtils.normalizeKeyword(keyword), trim(selectedValue),
                OptionSearchUtils.normalizePageSize(pageSize), OptionSearchUtils.pageOffset(pageNum, pageSize));
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public SfNuclearQualityPlan insertNuclearQualityPlan(SfNuclearQualityPlan plan, String operName,
            Long userId)
    {
        checkBody(plan);
        plan.setPlanScope(SupplierBusinessScope.scope());
        NuclearQualityPlanDdp.initialize(plan);
        // 系统模板、自动编号及签字不算用户内容，避免空白暂存占用编号和生成空记录。
        if (!hasDraftContent(plan)) throw new ServiceException("暂无可暂存的内容");
        // 版本身份只允许由独立升版事务创建，不能由普通新增请求伪造。
        plan.setVersionRootId(null);
        plan.setPreviousPlanId(null);
        plan.setNextPlanId(null);
        plan.setWorkflowInstanceId(null);
        if (!SupplierBusinessScope.supplier())
        {
            JSONObject form = readForm(plan.getFormJson());
            SfNuclearQualityPlanSnapshot.COVER_SIGNATURES.forEach(formData(form)::remove);
            form.put("review", new JSONObject());
            plan.setFormJson(form.toJSONString());
        }
        plan.setCompletionMode(0);
        plan.setManualCompletedBy(null);
        plan.setManualCompletedName(null);
        plan.setManualCompletedAt(null);
        // 新建只保存业务草稿，不提前创建流程实例。
        if (plan.getStage() != null && plan.getStage() != STAGE_IMPORT_DISTRIBUTION)
        {
            throw new ServiceException("新增质量计划的流程阶段只能为1");
        }
        normalize(plan);
        applySignatureImport(plan, null);
        if (StringUtils.isEmpty(plan.getPlanNo()))
        {
            plan.setPlanNo(formCodeService.nextCode(BusinessFormKey.NUCLEAR_QUALITY_PLAN.code(), operName));
            normalize(plan);
        }
        ensurePlanUnique(plan);
        if (SupplierBusinessScope.supplier()) validateSupplierRegistration(plan);
        plan.setStatus(SupplierBusinessScope.supplier() ? STATUS_COMPLETED : STATUS_DRAFT);
        plan.setStage(SupplierBusinessScope.supplier() ? 6 : STAGE_IMPORT_DISTRIBUTION);
        plan.setDelFlag("0");
        plan.setCreateBy(operName);
        planMapper.insertNuclearQualityPlan(plan);
        return selectNuclearQualityPlanById(plan.getPlanId(), userId, operName);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public int updateNuclearQualityPlan(SfNuclearQualityPlan plan, String operName, Long userId)
    {
        // 已进入流程的业务单只能由当前节点办理人按阶段规则修改。
        checkBody(plan);
        plan.setPlanScope(SupplierBusinessScope.scope());
        SfNuclearQualityPlan old = requireLockedExisting(plan.getPlanId());
        requireEditableVersion(old);
        requireExpectedStage(old, plan);
        if (isFinished(old) && !old.getCanDirectEdit())
        {
            throw new ServiceException("质量计划已完成，不能修改");
        }
        if (old.getWorkflowInstanceId() != null)
        {
            requireCanOperate(old, userId, "编辑");
        }
        mergeStableFields(plan, old);
        normalize(plan);
        protectReferencedWitnessSource(old, plan);
        if (SupplierBusinessScope.supplier()) validateSupplierRegistration(plan);
        ensurePlanUnique(plan);
        plan.setUpdateBy(operName);
        int rows = planMapper.updateNuclearQualityPlan(plan);
        if (rows > 0)
        {
            appendBodyEditRecord(old, plan, operName, userId);
            if (old.getWorkflowInstanceId() != null) recordFormChange(WorkflowBusinessFormAudit.capture(old), requireLockedExisting(plan.getPlanId()),
                    userId, operName, "暂存");
        }
        return rows;
    }

    /** 仅返回可编辑的内存草稿，不持有写锁、不写版本关联或流程数据。 */
    @Override
    public SfNuclearQualityPlan prepareNuclearQualityPlanUpgrade(Long planId, String operName, Long userId)
    {
        SfNuclearQualityPlan old = requireExisting(planId);
        requireUpgradeable(old, operName, userId);
        SfNuclearQualityPlan draft = buildUpgradeDraft(old);
        // 固定技术标识只用于编辑中的本次记录，保存时替换为服务端正式记录。
        draft.setFormJson(upgradeFormJson(old, old.getRevision(), "", "", true, true));
        NuclearQualityPlanDdp.initialize(draft);
        return draft;
    }

    /** 读取与保存复用资格校验；保存时调用者必须持有来源版本行锁。 */
    private void requireUpgradeable(SfNuclearQualityPlan old, String operName, Long userId)
    {
        if (old.getHistorical()) throw new ServiceException("仅最新版质量计划可以升版");
        if (!old.getCanUpgrade()) throw new ServiceException("仅已完成的质量计划可以升版");
        assertDraftVisible(old, userId, operName);
    }

    /** 仅复制业务字段，版本身份、流程和审计信息始终由服务端另行设置。 */
    private SfNuclearQualityPlan buildUpgradeDraft(SfNuclearQualityPlan source)
    {
        SfNuclearQualityPlan draft = new SfNuclearQualityPlan();
        draft.setPlanScope(source.getPlanScope());
        draft.setTemplateType(source.getTemplateType());
        draft.setProductType(SupplierBusinessScope.supplier() ? "" : source.getProductType());
        draft.setProjectName(source.getProjectName());
        draft.setPlanTitle(source.getPlanTitle());
        draft.setPlanNo(source.getPlanNo());
        draft.setSubject(source.getSubject());
        draft.setRevision(source.getRevision());
        draft.setFormJson(source.getFormJson());
        draft.setAttachmentJson(source.getAttachmentJson());
        draft.setRemark(source.getRemark());
        draft.setStatus(STATUS_DRAFT);
        draft.setStage(STAGE_IMPORT_DISTRIBUTION);
        return draft;
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public SfNuclearQualityPlan upgradeNuclearQualityPlan(Long planId,
            SfNuclearQualityPlanUpgradeRequest request, String operName, String operatorDisplayName, Long userId)
    {
        SfNuclearQualityPlan old = requireLockedExisting(planId);
        // 在版本行锁内复核资格；旧版优先保留原提示，避免过期页面创建后继版本。
        requireUpgradeable(old, operName, userId);
        String revision = request == null ? null : trimToNull(request.getRevision());
        String reason = request == null ? null : trimToNull(request.getChangeReason());
        if (revision == null || revision.length() > 50) throw new ServiceException("新版本号必填且不能超过50个字符");
        if (reason == null) throw new ServiceException("请填写升版原因");
        if (reason.length() > 2000) throw new ServiceException("升版原因不能超过2000个字符");
        SfNuclearQualityPlan next = buildUpgradeDraft(request.getDraft() == null ? old : request.getDraft());
        // 客户端仅能编辑业务内容，不得改变来源模板、流程或版本链身份。
        next.setPlanScope(old.getPlanScope());
        next.setTemplateType(old.getTemplateType());
        next.setVersionRootId(old.getVersionRootId() == null ? old.getPlanId() : old.getVersionRootId());
        next.setPreviousPlanId(old.getPlanId());
        next.setRevision(revision);
        if (revision.equalsIgnoreCase(StringUtils.trim(old.getRevision())) || planMapper.countVersionRevision(next) > 0)
            throw new ServiceException("同一质量计划的版本号不能重复");
        next.setFormJson(upgradeFormJson(next, revision, reason,
                first(operatorDisplayName, operName), false, request.getDraft() == null));
        if (request.getDraft() != null) normalize(next);
        if (request.getDraft() != null)
        {
            next.setSignatureImport(request.getDraft().getSignatureImport());
            applySignatureImport(next, null);
        }
        next.setPlanScope(old.getPlanScope());
        if (SupplierBusinessScope.supplier()) validateSupplierRegistration(next);
        NuclearQualityPlanDdp.initialize(next);
        next.setStatus(SupplierBusinessScope.supplier() ? STATUS_COMPLETED : STATUS_DRAFT);
        next.setStage(SupplierBusinessScope.supplier() ? 6 : STAGE_IMPORT_DISTRIBUTION);
        next.setDelFlag("0");
        next.setCreateBy(operName);
        ensurePlanUnique(next);
        planMapper.insertNuclearQualityPlan(next);
        old.setVersionRootId(next.getVersionRootId());
        old.setNextPlanId(next.getPlanId());
        if (planMapper.linkNextVersion(old) != 1) throw new ServiceException("计划已升版，请刷新后重试");
        return selectNuclearQualityPlanById(next.getPlanId(), userId, operName);
    }

    @Override
    public List<SfNuclearQualityPlan> selectVersionHistory(Long planId, Long userId)
    {
        return selectVersionHistory(planId, userId, null);
    }

    @Override
    public List<SfNuclearQualityPlan> selectVersionHistory(Long planId, Long userId,
            com.liangyu.common.core.page.PageDomain page)
    {
        // 校验必须先于 startPage，否则详情查询会抢走分页并卡在 JSON SQL 的 COUNT 解析中。
        requireExisting(planId);
        List<SfNuclearQualityPlan> rows;
        if (page == null)
        {
            rows = planMapper.selectVersionHistory(planId);
        }
        else
        {
            SfNuclearQualityPlan query = new SfNuclearQualityPlan();
            query.setPlanId(planId);
            query.getParams().put("historyOrderBy", com.liangyu.system.utils.SfNuclearQualityPlanOrderBy
                    .resolveVersionOrderBy(page.getOrderByColumn(), page.getIsAsc()));
            // 排序交给 Mapper 固定分支，PageHelper 仅追加 LIMIT/OFFSET，不解析正文版次表达式。
            com.github.pagehelper.PageHelper.startPage(page.getPageNum(), page.getPageSize())
                    .setReasonable(page.getReasonable());
            rows = planMapper.selectVersionHistoryPage(query);
        }
        fillListPermissions(rows, userId);
        return rows;
    }

    @Override
    public SfNuclearQualityPlan copyNuclearQualityPlan(Long planId, String operName, Long userId)
    {
        // 只准备前端可编辑草稿，不生成编号、不写库、不产生流程或审计痕迹。
        SfNuclearQualityPlan old = requireExisting(planId);
        assertDraftVisible(old, userId, operName);
        SfNuclearQualityPlan copy = new SfNuclearQualityPlan();
        copy.setTemplateType(old.getTemplateType());
        copy.setProductType(SupplierBusinessScope.supplier() ? "" : old.getProductType());
        copy.setProjectName(old.getProjectName());
        copy.setPlanTitle(StringUtils.defaultString(old.getPlanTitle()) + " - 副本");
        copy.setSubject(old.getSubject());
        copy.setRevision(old.getRevision());
        copy.setFormJson(copyFormJson(old, null, copy.getPlanTitle()));
        copy.setPlanScope(old.getPlanScope());
        NuclearQualityPlanDdp.initialize(copy);
        copy.setAttachmentJson(old.getAttachmentJson());
        copy.setRemark(old.getRemark());
        return copy;
    }

    /** 预检只在内存合并当前输入，不暂存，不创建流程或办理人。 */
    @Override
    @Transactional(readOnly = true)
    public void checkManualComplete(Long planId, SfNuclearQualityPlan incoming, String operName, Long userId)
    {
        SfNuclearQualityPlan current = requireExisting(planId);
        requireManualComplete(current, operName, userId);
        prepareManualCompletion(current, incoming);
    }

    private void requireManualComplete(SfNuclearQualityPlan current, String operName, Long userId)
    {
        if (SupplierBusinessScope.supplier()) throw new ServiceException("供方核电质量计划不支持手动完成");
        assertDraftVisible(current, userId, operName);
        if (!current.getCanManualComplete()) throw new ServiceException(current.getManualCompleteDisabledReason());
    }

    private SfNuclearQualityPlan prepareManualCompletion(SfNuclearQualityPlan current, SfNuclearQualityPlan incoming)
    {
        requireExpectedStage(current, incoming);
        SfNuclearQualityPlan candidate = incoming == null ? current : incoming;
        if (incoming != null)
        {
            incoming.setPlanId(current.getPlanId());
            mergeStableFields(incoming, current);
            // 手动完成不允许通过请求切换模板或伪造流程/版本身份。
            incoming.setTemplateType(current.getTemplateType());
            normalize(incoming);
            protectReferencedWitnessSource(current, incoming);
        }
        validateCurrentStageSubmission(current, candidate);
        return candidate;
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public SfNuclearQualityPlan manualComplete(Long planId, SfNuclearQualityPlan incoming, String operName,
            String operatorDisplayName, Long userId)
    {
        SfNuclearQualityPlan current = requireLockedExisting(planId);
        requireManualComplete(current, operName, userId);
        SfNuclearQualityPlan candidate = prepareManualCompletion(current, incoming);
        candidate.setUpdateBy(operName);
        if (incoming != null && planMapper.updateNuclearQualityPlan(candidate) != 1)
            throw new ServiceException("质量计划保存失败，请刷新后重试");
        candidate.setManualCompletedBy(userId);
        candidate.setManualCompletedName(first(operatorDisplayName, operName));
        if (planMapper.manualCompleteNuclearQualityPlan(candidate) != 1)
            throw new ServiceException("质量计划状态已变化，请刷新后重试");
        return selectNuclearQualityPlanById(planId, userId, operName);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public SfNuclearQualityPlan submitNuclearQualityPlan(Long planId, SfNuclearQualityPlan plan, String operName,
            String operatorDisplayName, Long userId, boolean hasDraftSubmitPermission)
    {
        if (SupplierBusinessScope.supplier()) throw new ServiceException("供方核电质量计划无需流程");
        SfNuclearQualityPlan current = requireLockedExisting(planId);
        requireExpectedStage(current, plan);
        SfNuclearQualityPlan updated = workflowInstanceService.withLockedWorkflowInstance(FORM_KEY,
                current.getWorkflowInstanceId(), userId, () -> submitLockedNuclearQualityPlan(current, plan, operName,
                        operatorDisplayName, userId, hasDraftSubmitPermission));
        // 写入上下文返回后，批量任务和日志已落库，读快照已退出；此时才能生成本次签批。
        refreshWorkflowSignatures(updated);
        planMapper.updateNuclearQualityPlan(updated);
        return selectNuclearQualityPlanById(updated.getPlanId(), userId, operName);
    }

    /** 业务与流程事实已锁定；保存、留痕和流转沿用原校验，完整响应在写入完成后另行组装。 */
    private SfNuclearQualityPlan submitLockedNuclearQualityPlan(SfNuclearQualityPlan current, SfNuclearQualityPlan plan, String operName,
            String operatorDisplayName, Long userId, boolean hasDraftSubmitPermission)
    {
        // 首次提交创建实例，后续提交只推进现有实例；两条路径共用阶段并发校验。
        String workflowOpinion = plan == null ? null : plan.getWorkflowOpinion();
        List<Long> additionalTargetAssigneeIds = plan == null ? null : plan.getAdditionalTargetAssigneeIds();
        requireCanOperate(current, userId, "提交/审批", hasDraftSubmitPermission);
        current = saveIncoming(current, plan, operName, userId, true, "提交");
        int stage = current.getStage() == null ? STAGE_IMPORT_DISTRIBUTION : current.getStage();
        JSONObject form = readForm(current.getFormJson());
        String nodeCode = currentNodeCode(current);
        if (stage == STAGE_IMPORT_DISTRIBUTION)
        {
            SysWorkflowInstance instance;
            if (current.getWorkflowInstanceId() == null)
            {
                instance = workflowInstanceService.startWorkflowInstance(
                        FORM_KEY, current.getPlanId(), current.getPlanNo(), operName);
            }
            else
            {
                instance = requireWorkflowInstance(current);
            }
            int nodeIndex = instance.getCurrentNodeIndex() == null ? 0 : instance.getCurrentNodeIndex();
            instance = workflowInstanceService.advanceWorkflowInstance(instance.getInstanceId(), nodeIndex, "submit",
                    userId, operName, workflowOpinion, operName, additionalTargetAssigneeIds);
            applyWorkflow(current, instance);
        }
        else if (stage == STAGE_PROCESS_PREPARATION)
        {
            SysWorkflowInstance instance = workflowInstanceService.advanceWorkflowInstance(
                    requireInstanceId(current), stage - 1, "submit", userId, operName, workflowOpinion, operName,
                    additionalTargetAssigneeIds);
            applyWorkflow(current, instance);
        }
        else if (isProcessInternalReviewNode(stage, nodeCode))
        {
            String reviewOpinion = validateProcessInternalReview(form);
            recordReviewOperator(current, form, "checkedBy", "checkedAt", userId, operatorDisplayName, operName);
            SysWorkflowInstance instance = workflowInstanceService.advanceWorkflowInstance(
                    requireInstanceId(current), stage - 1, "submit", userId, operName,
                    first(workflowOpinion, reviewOpinion), operName,
                    additionalTargetAssigneeIds);
            applyWorkflow(current, instance);
        }
        else if (isProcessInternalApprovalNode(stage, nodeCode))
        {
            String approvalOpinion = validateProcessInternalApproval(form);
            recordReviewOperator(current, form, "approvedBy", "approvedAt", userId, operatorDisplayName, operName);
            SysWorkflowInstance instance = workflowInstanceService.advanceWorkflowInstance(
                    requireInstanceId(current), stage - 1, "submit", userId, operName,
                    first(workflowOpinion, approvalOpinion), operName,
                    additionalTargetAssigneeIds);
            applyWorkflow(current, instance);
        }
        else if (isQualityCountersignNode(stage, nodeCode))
        {
            String qualityOpinion = validateQualityReview(form);
            recordReviewOperator(current, form, "qcBy", "qcAt", userId, operatorDisplayName, operName);
            SysWorkflowInstance instance = workflowInstanceService.advanceWorkflowInstance(
                    requireInstanceId(current), stage - 1, "submit", userId, operName,
                    first(workflowOpinion, qualityOpinion), operName,
                    additionalTargetAssigneeIds);
            applyWorkflow(current, instance);
        }
        else
        {
            throw new ServiceException("质量计划已完成，不能重复提交");
        }
        current.setUpdateBy(operName);
        return current;
    }

    @Override
    public JSONObject previewNuclearQualityPlanSubmit(Long planId, Long userId, boolean hasDraftSubmitPermission,
            String currentUsername)
    {
        if (SupplierBusinessScope.supplier()) throw new ServiceException("供方核电质量计划无需流程");
        SfNuclearQualityPlan current = requireExisting(planId);
        assertDraftVisible(current, userId, currentUsername);
        if (isFinished(current))
        {
            throw new ServiceException("质量计划已完成，不能继续办理");
        }
        requireCanOperate(current, userId, "提交/审批", hasDraftSubmitPermission);
        return workflowInstanceService.previewSubmit(FORM_KEY, current.getPlanId(), userId);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public SfNuclearQualityPlan rejectNuclearQualityPlan(Long planId, SfNuclearQualityPlan plan, String operName,
            Long userId)
    {
        if (SupplierBusinessScope.supplier()) throw new ServiceException("供方核电质量计划无需流程");
        SfNuclearQualityPlan current = requireLockedExisting(planId);
        requireExpectedStage(current, plan);
        SfNuclearQualityPlan updated = workflowInstanceService.withLockedWorkflowInstance(FORM_KEY,
                current.getWorkflowInstanceId(), userId, () -> rejectLockedNuclearQualityPlan(current, plan, operName, userId));
        refreshWorkflowSignatures(updated, true);
        planMapper.updateNuclearQualityPlan(updated);
        return selectNuclearQualityPlanOperationResult(updated.getPlanId(), userId);
    }

    /** 业务与流程事实已锁定；保存、留痕和流转沿用原校验，完整响应在写入完成后另行组装。 */
    private SfNuclearQualityPlan rejectLockedNuclearQualityPlan(SfNuclearQualityPlan current, SfNuclearQualityPlan plan, String operName, Long userId)
    {
        // 先锁定业务单并保存意见，再由通用流程服务退回上一节点。
        String workflowOpinion = plan == null ? null : plan.getWorkflowOpinion();
        requireCanOperate(current, userId, "退回");
        current = saveIncoming(current, plan, operName, userId, false, "退回");
        SysWorkflowInstance active = requireWorkflowInstance(current);
        int nodeIndex = active.getCurrentNodeIndex() == null ? 0 : active.getCurrentNodeIndex();
        SysWorkflowInstance instance = workflowInstanceService.rollbackWorkflowInstance(
                active.getInstanceId(), nodeIndex, nodeIndex - 1, "reject", userId, operName, workflowOpinion, operName);
        applyWorkflow(current, instance);
        current.setUpdateBy(operName);
        return current;
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public SfNuclearQualityPlan rollbackNuclearQualityPlan(Long planId, SfNuclearQualityPlan plan, String operName,
            Long userId)
    {
        if (SupplierBusinessScope.supplier()) throw new ServiceException("供方核电质量计划无需流程");
        SfNuclearQualityPlan current = requireLockedExisting(planId);
        requireExpectedStage(current, plan);
        SfNuclearQualityPlan updated = workflowInstanceService.withLockedWorkflowInstance(FORM_KEY,
                current.getWorkflowInstanceId(), userId, () -> rollbackLockedNuclearQualityPlan(current, plan, operName, userId));
        refreshWorkflowSignatures(updated, true);
        planMapper.updateNuclearQualityPlan(updated);
        return selectNuclearQualityPlanOperationResult(updated.getPlanId(), userId);
    }

    /** 业务与流程事实已锁定；保存、留痕和流转沿用原校验，完整响应在写入完成后另行组装。 */
    private SfNuclearQualityPlan rollbackLockedNuclearQualityPlan(SfNuclearQualityPlan current, SfNuclearQualityPlan plan, String operName, Long userId)
    {
        String workflowOpinion = plan == null ? null : plan.getWorkflowOpinion();
        requireCanOperate(current, userId, "回退");
        current = saveIncoming(current, plan, operName, userId, false, "回退");
        int nodeIndex = (current.getStage() == null ? STAGE_IMPORT_DISTRIBUTION : current.getStage()) - 1;
        SysWorkflowInstance instance = workflowInstanceService.rollbackWorkflowInstance(
                requireInstanceId(current), nodeIndex, plan == null ? null : plan.getRollbackTargetNodeCode(),
                userId, operName, workflowOpinion, operName);
        applyWorkflow(current, instance);
        current.setUpdateBy(operName);
        return current;
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public SfNuclearQualityPlan withdrawNuclearQualityPlan(Long planId, SfNuclearQualityPlan plan, String operName,
            Long userId)
    {
        if (SupplierBusinessScope.supplier()) throw new ServiceException("供方核电质量计划无需流程");
        SfNuclearQualityPlan current = requireLockedExisting(planId);
        requireEditableVersion(current);
        requireExpectedStage(current, plan);
        SysWorkflowInstance instance = workflowInstanceService.withdrawWorkflowInstance(
                requireInstanceId(current), userId, operName, operName);
        applyWorkflow(current, instance);
        refreshWorkflowSignatures(current, true);
        current.setUpdateBy(operName);
        planMapper.updateNuclearQualityPlan(current);
        return selectNuclearQualityPlanOperationResult(current.getPlanId(), userId);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public SfNuclearQualityPlan terminateNuclearQualityPlan(Long planId, SfNuclearQualityPlan plan, String operName,
            Long userId)
    {
        if (SupplierBusinessScope.supplier()) throw new ServiceException("供方核电质量计划无需流程");
        // 业务状态和通用流程实例一起落库，避免列表显示仍在流转但待办已取消。
        String reason = plan == null ? null : plan.getWorkflowOpinion();
        SfNuclearQualityPlan current = requireLockedExisting(planId);
        requireEditableVersion(current);
        if (current.getWorkflowInstanceId() == null)
        {
            throw new ServiceException("流程实例不存在，不能终止");
        }
        if (isFinished(current))
        {
            throw new ServiceException("质量计划已结束，不能终止");
        }
        workflowInstanceService.terminateWorkflowInstance(current.getWorkflowInstanceId(), userId, operName, reason, operName);
        current.setStatus(STATUS_TERMINATED);
        current.setUpdateBy(operName);
        planMapper.updateNuclearQualityPlan(current);
        return selectNuclearQualityPlanById(current.getPlanId(), userId, operName);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public int deleteNuclearQualityPlanByIds(Long[] planIds)
    {
        if (planIds == null || planIds.length == 0)
        {
            throw new ServiceException("请选择要删除的质量计划");
        }
        List<Long> draftWorkflowInstanceIds = new ArrayList<>();
        for (Long planId : planIds)
        {
            requireDeletableNuclearQualityPlan(requireLockedExisting(planId), draftWorkflowInstanceIds);
        }
        deleteDraftWorkflowInstances(draftWorkflowInstanceIds);
        return planMapper.deleteNuclearQualityPlanByIds(planIds);
    }

    private void requireDeletableNuclearQualityPlan(SfNuclearQualityPlan plan, List<Long> draftWorkflowInstanceIds)
    {
        if (plan.getVersionRootId() != null) throw new ServiceException("已形成版本关联的质量计划不能删除");
        if (Integer.valueOf(1).equals(plan.getPlanScope()))
        {
            if (planMapper.countSupplierPlanReferences(plan.getPlanId()) > 0)
                throw new ServiceException("供方质量计划已被见证计划引用，不能删除");
            return;
        }
        if (planMapper.hasInternalWitnessReferences(plan.getPlanId()))
            throw new ServiceException("原质量计划已被厂内见证计划引用，不能删除");
        String number = StringUtils.isEmpty(plan.getPlanNo()) ? "ID=" + plan.getPlanId() : plan.getPlanNo();
        String label = "核电质量计划【" + number + "】";
        Integer status = plan.getStatus();
        if (status == null)
        {
            throw new ServiceException(label + "业务状态缺失，不能删除");
        }
        try
        {
            NuclearQualityPlanStatus.fromCode(status);
        }
        catch (IllegalArgumentException e)
        {
            throw new ServiceException(label + "业务状态未知（" + status + "），不能删除");
        }
        if (Integer.valueOf(STATUS_DRAFT).equals(status) && plan.getWorkflowInstanceId() == null)
        {
            return;
        }
        if (Integer.valueOf(STATUS_CLOSED).equals(status))
        {
            throw new ServiceException(label + "业务状态为“已关闭”，当前流程没有可验证的完结映射，不能删除");
        }
        if (plan.isManuallyCompleted() && Integer.valueOf(STATUS_COMPLETED).equals(status)
                && plan.getWorkflowInstanceId() == null) return;
        String businessStatus = statusLabel(status);
        if (plan.getWorkflowInstanceId() == null)
        {
            throw new ServiceException(label + "缺少流程实例（业务状态：“" + businessStatus + "”），不能删除");
        }
        SysWorkflowInstance instance = workflowInstanceService.selectWorkflowInstanceById(plan.getWorkflowInstanceId());
        if (instance == null)
        {
            throw new ServiceException(label + "流程实例“" + plan.getWorkflowInstanceId() + "”不存在，不能删除");
        }
        Integer workflowStatus = instance.getInstanceStatus();
        if (Integer.valueOf(STATUS_DRAFT).equals(status) && isRunningFirstNode(instance))
        {
            draftWorkflowInstanceIds.add(instance.getInstanceId());
            return;
        }
        if (Integer.valueOf(STATUS_COMPLETED).equals(status)
                && Integer.valueOf(WorkflowInstanceStatus.COMPLETED.getCode()).equals(workflowStatus))
        {
            return;
        }
        if (Integer.valueOf(STATUS_TERMINATED).equals(status)
                && Integer.valueOf(WorkflowInstanceStatus.TERMINATED.getCode()).equals(workflowStatus))
        {
            return;
        }
        throw new ServiceException(nuclearQualityPlanDeleteBlockedReason(label, businessStatus, workflowStatus));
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

    private String nuclearQualityPlanDeleteBlockedReason(String label, String businessStatus, Integer workflowStatus)
    {
        if (workflowStatus == null)
        {
            return label + "流程状态缺失，不能删除";
        }
        if (Integer.valueOf(WorkflowInstanceStatus.RUNNING.getCode()).equals(workflowStatus))
        {
            return label + "流程仍在运行（业务状态：“" + businessStatus + "”），不能删除";
        }
        if (Integer.valueOf(WorkflowInstanceStatus.REJECTED.getCode()).equals(workflowStatus))
        {
            return label + "流程处于退回处理中，不能删除";
        }
        if (Integer.valueOf(WorkflowInstanceStatus.CANCELLED.getCode()).equals(workflowStatus))
        {
            return label + "流程已撤回或被系统取消，不能删除";
        }
        if (Integer.valueOf(WorkflowInstanceStatus.COMPLETED.getCode()).equals(workflowStatus))
        {
            return label + "业务状态“" + businessStatus + "”与流程状态“已完成”不一致，不能删除";
        }
        if (Integer.valueOf(WorkflowInstanceStatus.TERMINATED.getCode()).equals(workflowStatus))
        {
            return label + "业务状态“" + businessStatus + "”与流程状态“管理员终止”不一致，不能删除";
        }
        return label + "流程状态未知（" + workflowStatus + "），不能删除";
    }

    @Override
    public JSONObject importProcessRows(MultipartFile file, Integer templateType)
    {
        Integer template = normalizeTemplate(templateType);
        validateImportFile(file);
        JSONArray rows = readImportRows(file, template);
        if (rows.isEmpty())
        {
            throw new ServiceException("导入失败：未识别到工序明细");
        }
        if (Integer.valueOf(TEMPLATE_CGN).equals(template))
        {
            validateCgnProcessRows(rows, true);
        }
        else if (Integer.valueOf(TEMPLATE_CNNC).equals(template))
        {
            validateCnncQualityRows(rows, true);
        }
        JSONObject result = new JSONObject();
        result.put("templateType", template);
        result.put(Integer.valueOf(TEMPLATE_CGN).equals(template) ? "processRows" : "qualityRows", rows);
        result.put("total", rows.size());
        result.put("fileName", file.getOriginalFilename());
        return result;
    }

    @Override
    public JSONObject importCgnProcessRows(MultipartFile file)
    {
        validateCgnImportFile(file);
        if (SupplierBusinessScope.supplier()) return com.liangyu.system.utils.NuclearQualityPlanFlowImport.enrich(importSupplierWord(file, false), file);
        JSONObject result = readCgnImport(file);
        if (result.getJSONArray("processRows").isEmpty())
        {
            throw new ServiceException("导入失败：未识别到广核质量计划明细");
        }
        validateCgnProcessRows(result.getJSONArray("processRows"), true);
        return com.liangyu.system.utils.NuclearQualityPlanFlowImport.enrich(result, file);
    }

    @Override
    public JSONObject importCnncProcessRows(MultipartFile file)
    {
        validateCnncImportFile(file);
        if (SupplierBusinessScope.supplier()) return com.liangyu.system.utils.NuclearQualityPlanFlowImport.enrich(importSupplierWord(file, true), file);
        JSONObject result = readCnncImport(file);
        if (result.getJSONArray("qualityRows").isEmpty())
        {
            throw new ServiceException("导入失败：未识别到中核质量计划明细");
        }
        validateCnncQualityRows(result.getJSONArray("qualityRows"), true);
        return com.liangyu.system.utils.NuclearQualityPlanFlowImport.enrich(result, file);
    }

    /** 列表导入依据正文表头识别模板，不依赖文件名。 */
    public JSONObject previewSupplierWord(MultipartFile file)
    {
        if (!SupplierBusinessScope.supplier()) throw new ServiceException("仅供方入口支持该导入");
        validateCgnImportFile(file);
        if (file.getSize() > 10L * 1024 * 1024) throw new ServiceException("Word文件不能超过10MB");
        return importSupplierWord(file, null);
    }

    private JSONObject importSupplierWord(MultipartFile file, Boolean cnnc)
    {
        try
        {
            byte[] original = file.getBytes();
            if (FileMagic.valueOf(original) == FileMagic.OOXML)
            {
                byte[] cleaned = com.liangyu.system.utils.SupplierNuclearWordSource.clean(original);
                file = new com.liangyu.system.utils.SupplierNuclearWordSource.File(file, cleaned);
            }
            else if (FileMagic.valueOf(original) == FileMagic.OLE2)
                com.liangyu.system.utils.SupplierNuclearWordSource.validateLegacy(original);
            List<List<List<String>>> tables = readWordTables(file);
            if (tables.size() > 100) throw new ServiceException("Word表格不能超过100张");
            if (cnnc == null)
            {
                boolean hasCnnc = tables.stream().flatMap(List::stream).anyMatch(row -> String.join("", row).contains("工序名称") && String.join("", row).contains("序号"));
                boolean hasCgn = tables.stream().flatMap(List::stream).anyMatch(row -> String.join("", row).contains("工序描述") && String.join("", row).contains("序号"));
                if (hasCnnc == hasCgn) throw new ServiceException("未识别到唯一的中核或广核工序表，请上传完整质量计划，独立封面暂不支持导入");
                cnnc = hasCnnc;
            }
            NuclearQualityPlanWordContent.validateType(tables, cnnc);
            JSONObject result = com.liangyu.system.utils.SupplierNuclearWordRows.read(tables, cnnc);
            NuclearQualityPlanWordContent.enrich(result, file, cnnc, tables);
            if (result.getIntValue("total") > 5000) throw new ServiceException("Word工序不能超过5000条");
            JSONObject data = result.getJSONObject("data");
            for (List<List<String>> table : tables)
            {
                if (cnnc) fillCnncData(data, table); else fillCgnData(data, table);
                if (!cnnc && isCgnModificationTable(table)) result.put("modRows", readCgnModificationRows(table));
            }
            data.putAll(NuclearQualityPlanCoverFields.read(file, cnnc, tables));
            data.putAll(com.liangyu.system.utils.NuclearQualityPlanDocumentFields.read(tables, cnnc));
            result.put("templateType", cnnc ? TEMPLATE_CNNC : TEMPLATE_CGN);
            result.put("fileName", file.getOriginalFilename());
            if (!java.util.Arrays.equals(original, file.getBytes()))
                result.put("sanitizedSourceBase64", java.util.Base64.getEncoder().encodeToString(file.getBytes()));
            return result;
        }
        catch (ServiceException exception) { throw exception; }
        catch (Exception exception) { throw new ServiceException("供方Word模板无法解析，请检查文件格式和表格结构"); }
    }

    private SfNuclearQualityPlan saveIncoming(SfNuclearQualityPlan current, SfNuclearQualityPlan incoming, String operName, Long userId,
            boolean validateSubmit, String source)
    {
        // 只合并本次页面输入，流程身份、状态和阶段始终保留服务端锁定值。
        if (isFinished(current))
        {
            throw new ServiceException("质量计划已完成，不能继续办理");
        }
        if (incoming != null)
        {
            incoming.setPlanId(current.getPlanId());
            mergeStableFields(incoming, current);
            normalize(incoming);
            protectReferencedWitnessSource(current, incoming);
        }
        // 无请求正文时也校验已保存草稿，不能通过先暂存、再空请求提交绕过当前节点必填。
        if (validateSubmit) validateCurrentStageSubmission(current, incoming == null ? current : incoming);
        if (incoming != null)
        {
            ensurePlanUnique(incoming);
            // 唯一性和必填校验仍执行；正文逐字段完全相同时，复用已持锁的当次数据库行。
            // 后面的流程状态更新仍正常写库，真实修改也继续走原保存和审计路径。
            if (sameIncomingContent(current, incoming)) return current;
            incoming.setUpdateBy(operName);
            if (planMapper.updateNuclearQualityPlan(incoming) <= 0)
                throw new ServiceException("质量计划保存失败，请刷新后重试");
            if (current.getWorkflowInstanceId() != null) recordFormChange(WorkflowBusinessFormAudit.capture(current), requireLockedExisting(current.getPlanId()),
                    userId, operName, source);
            appendBodyEditRecord(current, incoming, operName, userId);
            current = requireExisting(current.getPlanId());
        }
        return current;
    }

    /** 只跳过内容完全相同的中间保存，不能忽略 JSON 内的签名、行顺序或其它业务字段。 */
    private boolean sameIncomingContent(SfNuclearQualityPlan current, SfNuclearQualityPlan incoming)
    {
        return Objects.equals(current.getTemplateType(), incoming.getTemplateType())
                && (SupplierBusinessScope.supplier() || Objects.equals(current.getProductType(), incoming.getProductType()))
                && Objects.equals(current.getProjectName(), incoming.getProjectName())
                && Objects.equals(current.getPlanTitle(), incoming.getPlanTitle())
                && Objects.equals(current.getPlanNo(), incoming.getPlanNo())
                && Objects.equals(current.getSubject(), incoming.getSubject())
                && Objects.equals(current.getRevision(), incoming.getRevision())
                && Objects.equals(current.getFormJson(), incoming.getFormJson())
                && Objects.equals(current.getAttachmentJson(), incoming.getAttachmentJson())
                && Objects.equals(current.getRemark(), incoming.getRemark());
    }

    private boolean canStartWorkflow(Long userId)
    {
        if (userId == null)
        {
            return false;
        }
        try
        {
            return workflowInstanceService.isFirstNodeAssignee(FORM_KEY, userId);
        }
        catch (ServiceException ignored)
        {
            return false;
        }
    }

    private boolean canStartWorkflow(Long userId, boolean hasDraftSubmitPermission)
    {
        // 首节点无办理人时才退回菜单新增/编辑权限；有办理人仍严格按节点办理人。
        if (userId == null)
        {
            return false;
        }
        return workflowInstanceService.hasFirstNodeAssignees(FORM_KEY)
                ? workflowInstanceService.isFirstNodeAssignee(FORM_KEY, userId)
                : hasDraftSubmitPermission;
    }

    private boolean canOperate(SfNuclearQualityPlan plan, Long userId)
    {
        if (isFinished(plan) || isHistoricalReadOnly(plan))
        {
            return false;
        }
        try
        {
            if (plan.getWorkflowInstanceId() == null)
            {
                return canStartWorkflow(userId);
            }
            return workflowInstanceService.isCurrentAssignee(FORM_KEY, plan.getWorkflowInstanceId(), userId);
        }
        catch (ServiceException ignored)
        {
            return false;
        }
    }

    private boolean canTerminate(SfNuclearQualityPlan plan, Long userId)
    {
        if (plan == null || plan.getWorkflowInstanceId() == null)
        {
            return false;
        }
        try
        {
            SysWorkflowInstance instance = workflowInstanceService.selectWorkflowInstanceByBusiness(
                    FORM_KEY, plan.getPlanId());
            return isMiddleWorkflowNode(instance)
                    && workflowInstanceService.isWorkflowManager(FORM_KEY, userId);
        }
        catch (ServiceException ignored)
        {
            return false;
        }
    }

    private boolean canWithdraw(SfNuclearQualityPlan plan, Long userId)
    {
        return plan != null && plan.getWorkflowInstanceId() != null
                && workflowInstanceService.canWithdrawWorkflowInstance(plan.getWorkflowInstanceId(), userId);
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

    private void requireCanOperate(SfNuclearQualityPlan plan, Long userId, String operation)
    {
        requireCanOperate(plan, userId, operation, false);
    }

    private void requireCanOperate(SfNuclearQualityPlan plan, Long userId, String operation,
            boolean hasDraftSubmitPermission)
    {
        requireEditableVersion(plan);
        if (plan.getWorkflowInstanceId() == null)
        {
            if (!canStartWorkflow(userId, hasDraftSubmitPermission))
            {
                throw new ServiceException("当前用户没有办理人权限，不能" + operation);
            }
            return;
        }
        boolean canOperate = workflowInstanceService.isCurrentAssignee(FORM_KEY, plan.getWorkflowInstanceId(), userId);
        if (!canOperate && !currentNodeHasAssignees(plan))
        {
            throw new ServiceException("当前流程节点未配置办理人，不能提交");
        }
        if (!canOperate)
        {
            throw new ServiceException("当前用户没有办理人权限，不能" + operation);
        }
    }

    private boolean currentNodeHasAssignees(SfNuclearQualityPlan plan)
    {
        // 已启动流程不再使用菜单权限兜底，当前节点缺办理人必须直接阻断流转。
        SysWorkflowInstance instance = workflowInstanceService.selectWorkflowInstanceById(plan.getWorkflowInstanceId());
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

    private void mergeStableFields(SfNuclearQualityPlan target, SfNuclearQualityPlan old)
    {
        target.setCompletionMode(old.getCompletionMode());
        target.setManualCompletedBy(old.getManualCompletedBy());
        target.setManualCompletedName(old.getManualCompletedName());
        target.setManualCompletedAt(old.getManualCompletedAt());
        // fastjson默认序列化省略null；合并前记录显式删除，避免后续部分正文合并将旧图恢复。
        JSONObject requestedForm = readForm(target.getFormJson());
        boolean clearFlowImage = requestedForm.containsKey(NuclearQualityPlanFlowImage.FIELD)
                && requestedForm.get(NuclearQualityPlanFlowImage.FIELD) == null;
        target.setVersionRootId(old.getVersionRootId());
        target.setPreviousPlanId(old.getPreviousPlanId());
        target.setNextPlanId(old.getNextPlanId());
        target.setStage(old.getStage());
        target.setPlanScope(old.getPlanScope());
        target.setStatus(old.getStatus());
        target.setWorkflowInstanceId(old.getWorkflowInstanceId());
        target.setDelFlag(old.getDelFlag());
        // 旧流程可继续填报正文，但不能借保存修改版本链中已经确定的版次。
        if (old.getHistorical())
        {
            target.setRevision(old.getRevision());
        }
        // 省略字段表示沿用服务端快照；显式空串、{} / [] 才表示清空相应内容。
        if (target.getProductType() == null) target.setProductType(old.getProductType());
        if (target.getFormJson() == null) target.setFormJson(old.getFormJson());
        else
        {
            JSONObject incomingForm = readForm(target.getFormJson());
            // 部分正文请求只替换明确携带的区域；整个 {} 保留原有的显式清空语义。
            if (!incomingForm.isEmpty())
            {
                JSONObject merged = readForm(old.getFormJson());
                merged.putAll(incomingForm);
                target.setFormJson(merged.toJSONString());
            }
        }
        if (old.getHistorical())
        {
            JSONObject form = readForm(target.getFormJson());
            JSONObject data = formData(form);
            if (Integer.valueOf(TEMPLATE_CGN).equals(old.getTemplateType()))
            {
                data.put("qualityPlanRev", old.getRevision());
                data.put("coverRev", old.getRevision());
            }
            else
            {
                data.put("rev", old.getRevision());
                // 中核版次由末条升版记录回显，保留原记录以免正文与版本链身份不一致。
                form.put("revisionRows", readForm(old.getFormJson()).getJSONArray("revisionRows"));
            }
            target.setFormJson(form.toJSONString());
        }
        if (target.getAttachmentJson() == null) target.setAttachmentJson(old.getAttachmentJson());
        if (old.getWorkflowInstanceId() != null)
        {
            target.setTemplateType(old.getTemplateType());
        }
        if (!SupplierBusinessScope.supplier()) preserveWorkflowSignatures(target, old);
        else
        {
            JSONObject incoming = readForm(target.getFormJson());
            JSONObject data = formData(incoming);
            JSONObject records = data.getJSONObject(NuclearQualityPlanWorkflowSignatures.RECORDS);
            JSONObject previous = formData(readForm(old.getFormJson()));
            if (records != null)
            {
                records = new JSONObject(records);
                String[] prefixes = {"drafted", Integer.valueOf(TEMPLATE_CNNC).equals(target.getTemplateType()) ? "reviewed" : "checked", "approved",
                        Integer.valueOf(TEMPLATE_CNNC).equals(target.getTemplateType()) ? "qc" : "reviewed"};
                String[] codes = {NuclearQualityPlanWorkflowSignatures.PREPARATION, NuclearQualityPlanWorkflowSignatures.REVIEW,
                        NuclearQualityPlanWorkflowSignatures.APPROVAL, NuclearQualityPlanWorkflowSignatures.COUNTERSIGN};
                for (int i = 0; i < prefixes.length; i++)
                    if (!java.util.Objects.equals(data.get(prefixes[i] + "By"), previous.get(prefixes[i] + "By"))
                            || !java.util.Objects.equals(data.get(prefixes[i] + "Date"), previous.get(prefixes[i] + "Date"))) records.remove(codes[i]);
                data.put(NuclearQualityPlanWorkflowSignatures.RECORDS, records);
            }
            data.put(NuclearQualityPlanWorkflowSignatures.RECORDS, NuclearQualityPlanWorkflowSignatures.supplierRecords(data,
                    Integer.valueOf(TEMPLATE_CNNC).equals(target.getTemplateType())));
            target.setFormJson(incoming.toJSONString());
        }
        if (StringUtils.isEmpty(target.getPlanNo()))
        {
            target.setPlanNo(old.getPlanNo());
        }
        if (NuclearQualityPlanDdp.factory(old)) NuclearQualityPlanDdp.preserve(target, old, canEditDdp(old));
        NuclearQualityPlanFlowImage.preserve(target, old, !old.getHistorical()
                && (!NuclearQualityPlanDdp.factory(old) || canEditDdp(old)), clearFlowImage);
        applySignatureImport(target, old);
    }

    /** 导入身份是显式业务补丁；普通正文仍不可覆盖实际签字，ID始终由本次服务端查询产生。 */
    private void applySignatureImport(SfNuclearQualityPlan plan, SfNuclearQualityPlan old)
    {
        if (plan.getSignatureImport() == null) return;
        if (SupplierBusinessScope.supplier() || !Integer.valueOf(TEMPLATE_CNNC).equals(plan.getTemplateType()))
            throw new ServiceException("只有厂内中核模板支持导入签字人员");
        if (!SecurityUtils.hasPermi("planManagement:nuclearQualityPlan:import")) throw new ServiceException("暂无导入权限");
        if (old != null && (isFinished(old) || !canEditDdp(old))) throw new ServiceException("当前单据不可导入签字人员");
        JSONObject imported = com.liangyu.system.utils.CnncImportedSignatures.resolve(plan.getSignatureImport(),
                signatureUserMapper::selectSignatureUsersByDisplayNames);
        JSONObject form = readForm(plan.getFormJson());
        com.liangyu.system.utils.CnncImportedSignatures.apply(formData(form), imported);
        plan.setFormJson(form.toJSONString());
        plan.setSignatureImport(null);
    }

    /** 与正文填报节点、开放正文编辑的审批节点保持一致；历史说明页只读。 */
    private boolean canEditDdp(SfNuclearQualityPlan plan)
    {
        if (plan.getHistorical()) return false;
        if (plan.getWorkflowInstanceId() == null) return true;
        if (isBodyEditApproval(plan)) return true;
        SysWorkflowInstance instance = requireWorkflowInstance(plan);
        JSONArray nodes = readNodes(instance.getConfigSnapshot());
        int index = instance.getCurrentNodeIndex() == null ? 0 : instance.getCurrentNodeIndex();
        if (index < 0 || index >= nodes.size()) return false;
        return WorkflowNodeType.FILL == WorkflowNodeType.fromValue(nodes.getJSONObject(index).get("type"))
                || "PROCESS_PREPARATION".equalsIgnoreCase(instance.getCurrentNodeCode())
                || "工艺编制".equals(instance.getCurrentNodeName());
    }

    /** 只为本次开放的审批节点追加内容留痕；调用者已完成当前待办鉴权并持有业务行锁。 */
    private void appendBodyEditRecord(SfNuclearQualityPlan before, SfNuclearQualityPlan after,
            String operName, Long userId)
    {
        if (before.getWorkflowInstanceId() == null || !isBodyEditApproval(before)) return;
        JSONObject previous = SfNuclearQualityPlanSnapshot.capture(before);
        JSONObject next = SfNuclearQualityPlanSnapshot.capture(after);
        if (previous.equals(next)) return;
        SysWorkflowInstance instance = requireWorkflowInstance(before);
        SfNuclearQualityPlanEditRecord record = new SfNuclearQualityPlanEditRecord();
        record.setPlanId(before.getPlanId());
        record.setWorkflowInstanceId(before.getWorkflowInstanceId());
        record.setNodeCode(StringUtils.defaultString(instance.getCurrentNodeCode()));
        record.setNodeName(StringUtils.defaultString(instance.getCurrentNodeName()));
        record.setOperatorUserId(userId);
        String nickname = SecurityUtils.getLoginUser().getUser().getNickName();
        record.setOperatorUserName(first(nickname, operName));
        record.setBeforeSnapshotJson(previous.toJSONString());
        record.setAfterSnapshotJson(next.toJSONString());
        if (editRecordMapper.insertEditRecord(record) != 1)
        {
            throw new ServiceException("修改记录保存失败，请重试");
        }
    }

    /** 节点语义沿用现有审批流程判断，返回给前端作为前置字段编辑授权。 */
    private boolean isBodyEditApproval(SfNuclearQualityPlan plan)
    {
        int stage = plan.getStage() == null ? STAGE_IMPORT_DISTRIBUTION : plan.getStage();
        String nodeCode = currentNodeCode(plan);
        return isProcessInternalReviewNode(stage, nodeCode)
                || isProcessInternalApprovalNode(stage, nodeCode)
                || isQualityCountersignNode(stage, nodeCode);
    }

    /** 开放正文编辑时仍保护流程签字；只接受当前审批节点的意见，避免修改历史审批事实。 */
    private void preserveWorkflowSignatures(SfNuclearQualityPlan incoming, SfNuclearQualityPlan current)
    {
        JSONObject oldForm = readForm(current.getFormJson());
        JSONObject newForm = readForm(incoming.getFormJson());
        JSONObject oldData = formData(oldForm);
        JSONObject newData = formData(newForm);
        for (String key : SfNuclearQualityPlanSnapshot.COVER_SIGNATURES)
        {
            newData.remove(key);
            if (oldData.containsKey(key)) newData.put(key, oldData.get(key));
        }
        JSONObject oldReview = oldForm.getJSONObject("review");
        JSONObject newReview = newForm.getJSONObject("review");
        JSONObject preserved = oldReview == null ? new JSONObject() : new JSONObject(oldReview);
        int stage = current.getStage() == null ? STAGE_IMPORT_DISTRIBUTION : current.getStage();
        String nodeCode = currentNodeCode(current);
        String opinionKey = isProcessInternalReviewNode(stage, nodeCode) ? "checkedOpinion"
                : isProcessInternalApprovalNode(stage, nodeCode) ? "approvedOpinion"
                : isQualityCountersignNode(stage, nodeCode) ? "qcOpinion" : null;
        if (opinionKey != null && newReview != null && newReview.containsKey(opinionKey))
        {
            preserved.put(opinionKey, newReview.get(opinionKey));
        }
        newForm.put("review", preserved);
        incoming.setFormJson(newForm.toJSONString());
    }

    private void normalizeQuery(SfNuclearQualityPlan plan)
    {
        if (plan == null)
        {
            return;
        }
        if (plan.getTemplateType() != null)
        {
            plan.setTemplateType(normalizeTemplate(plan.getTemplateType()));
        }
        validateStatus(plan.getStatus());
        if (plan.getDisplayStatus() != null)
        {
            try
            {
                NuclearQualityPlanDisplayStatus.fromCode(plan.getDisplayStatus());
            }
            catch (IllegalArgumentException e)
            {
                throw badRequest("办理状态筛选值不正确");
            }
        }
        plan.setProjectName(trimToNull(plan.getProjectName()));
        plan.setProductType(SupplierBusinessScope.supplier() ? null : trimToNull(plan.getProductType()));
        plan.setPlanTitle(trimToNull(plan.getPlanTitle()));
        plan.setPlanNo(trimToNull(plan.getPlanNo()));
        plan.setSubject(trimToNull(plan.getSubject()));
        plan.setFilter(trimToNull(plan.getFilter()));
        plan.getParams().put("filterStatusCodes", NuclearQualityPlanDisplayStatus.matchingCodes(plan.getFilter()));
    }

    private void normalize(SfNuclearQualityPlan plan)
    {
        BusinessTextNormalizer.normalizeBean(plan);
        plan.setTemplateType(normalizeTemplate(plan.getTemplateType()));
        // 供方不再维护产品类型；厂内继续校验。历史供方值由更新 Mapper 保留。
        plan.setProductType(SupplierBusinessScope.supplier() ? "" : trim(plan.getProductType()));
        if (!SupplierBusinessScope.supplier()) validateProductType(plan.getProductType());
        JSONObject form = readForm(plan.getFormJson());
        if (!SupplierBusinessScope.supplier())
            com.liangyu.system.utils.NuclearWitnessSequence.validateSource(form.toJSONString(), false);
        NuclearQualityPlanFlowImage.read(form);
        JSONObject data = form.getJSONObject("data");
        if (data == null)
        {
            data = new JSONObject();
            form.put("data", data);
        }
        if (!StringUtils.isEmpty(plan.getPlanNo()))
        {
            data.put("qualityPlanNo", plan.getPlanNo());
            if (Integer.valueOf(TEMPLATE_CGN).equals(plan.getTemplateType()) && StringUtils.isEmpty(data.getString("internalFileNo")))
            {
                data.put("internalFileNo", plan.getPlanNo());
            }
            if (Integer.valueOf(TEMPLATE_CNNC).equals(plan.getTemplateType()))
            {
                if (StringUtils.isEmpty(data.getString("fileNo")))
                {
                    data.put("fileNo", plan.getPlanNo());
                }
                if (StringUtils.isEmpty(data.getString("internalNo")))
                {
                    data.put("internalNo", plan.getPlanNo());
                }
            }
        }
        plan.setProjectName(first(plan.getProjectName(), data.getString("projectName")));
        // 工程文件编码只属于广核；草稿允许空，但任何写入都不能超过接口约定长度。
        if (Integer.valueOf(TEMPLATE_CGN).equals(plan.getTemplateType()))
        {
            String engineeringCode = StringUtils.trimToEmpty(data.getString("engineeringFileCode"));
            if (engineeringCode.length() > 120) throw new ServiceException("工程文件编码长度不能超过120个字符");
            data.put("engineeringFileCode", engineeringCode);
        }
        plan.setPlanTitle(first(plan.getPlanTitle(), data.getString("planTitle")));
        plan.setPlanNo(first(plan.getPlanNo(), data.getString("qualityPlanNo"), data.getString("internalFileNo"),
                data.getString("internalNo"), data.getString("fileNo")));
        plan.setSubject(Integer.valueOf(TEMPLATE_CGN).equals(plan.getTemplateType())
                ? first(plan.getSubject(), data.getString("process"))
                : first(plan.getSubject(), data.getString("materialName"), data.getString("partName"), data.getString("equipmentName")));
        String revision = NuclearQualityPlanRevision.resolve(plan.getTemplateType(), form.toJSONString(), plan.getRevision());
        plan.setRevision(trimToNull(revision));
        if (Integer.valueOf(TEMPLATE_CGN).equals(plan.getTemplateType()))
        {
            data.put("coverRev", revision);
            data.put("qualityPlanRev", revision);
        }
        else data.put("rev", revision);
        // 两种模板的草稿均可留空项目名称；数据库非空列用空串保存，提交时仍按空值校验。
        plan.setProjectName(StringUtils.defaultString(plan.getProjectName()));
        validateDraftPointValues(plan, form);
        if (SupplierBusinessScope.supplier())
        {
            data.put(NuclearQualityPlanWorkflowSignatures.RECORDS, NuclearQualityPlanWorkflowSignatures.supplierRecords(data,
                    Integer.valueOf(TEMPLATE_CNNC).equals(plan.getTemplateType())));
            for (String group : List.of("processRows", "qualityRows"))
            {
                JSONArray rows = form.getJSONArray(group);
                if (rows == null) continue;
                for (int i = 0; i < rows.size(); i++)
                    for (String key : List.of("notificationPoint3", "notificationPoint4", "pointD"))
                    {
                        String value = rows.getJSONObject(i).getString(key);
                        if (value != null && !value.isBlank() && !value.matches("[RWHrwh]+"))
                            throw new ServiceException("第" + (i + 1) + "行控制点只能填写R、W、H");
                    }
            }
        }
        // 本次导入补丁只允许走实体显式入口，不能作为正文JSON在重开后重复提交。
        form.remove("signatureImport");
        plan.setFormJson(JSON.toJSONString(form));
        plan.setStatus(plan.getStatus() == null ? STATUS_DRAFT : plan.getStatus());
        validateStatus(plan.getStatus());
        plan.setStage(plan.getStage() == null ? STAGE_IMPORT_DISTRIBUTION : plan.getStage());
        plan.setAttachmentJson(readAttachments(plan.getAttachmentJson()).toJSONString());
    }

    /** 保存与流程提交共用：引用版本只能改非身份字段，导入覆盖同样受服务端保护。 */
    private void protectReferencedWitnessSource(SfNuclearQualityPlan old, SfNuclearQualityPlan incoming)
    {
        if (Integer.valueOf(1).equals(old.getPlanScope()))
        {
            List<String> changed = com.liangyu.system.utils.SupplierNuclearSourceProtection.changedFields(old, incoming);
            if (!changed.isEmpty() && planMapper.countSupplierPlanReferences(old.getPlanId()) > 0)
                throw new ServiceException("已被供方见证计划引用，不能修改" + String.join("、", changed) + "，请升版后修改");
            return;
        }
        if (!Integer.valueOf(0).equals(old.getPlanScope()) || old.getPlanId() == null) return;
        boolean changed = !Objects.equals(old.getTemplateType(), incoming.getTemplateType())
                || !Objects.equals(StringUtils.trimToEmpty(old.getProductType()), StringUtils.trimToEmpty(incoming.getProductType()))
                || !com.liangyu.system.utils.NuclearWitnessSequence.sourceDefinition(old.getFormJson()).equals(
                        com.liangyu.system.utils.NuclearWitnessSequence.sourceDefinition(incoming.getFormJson()));
        if (changed && planMapper.hasInternalWitnessReferences(old.getPlanId()))
            throw new ServiceException("原质量计划已被厂内见证计划引用，不能修改工序序号、工序及控制要求，请升版后修改");
    }

    /** 草稿允许空产品类型；有值时只接受当前有效模板产品类型，不查询或关联监造协议。 */
    private void validateProductType(String productType)
    {
        if (StringUtils.isEmpty(productType))
        {
            return;
        }
        if (productType.length() > 100) throw new ServiceException("产品类型长度不能超过100个字符");
        if (!SupplierBusinessScope.supplier() && witnessPointTemplateMapper.countActiveTemplatesByProductType(productType) <= 0)
        {
            throw new ServiceException("产品类型[" + productType + "]在当前有效见证点模板中不存在");
        }
    }

    private Integer normalizeTemplate(Integer value)
    {
        if (value == null)
        {
            return TEMPLATE_CGN;
        }
        if (value != TEMPLATE_CGN && value != TEMPLATE_CNNC)
        {
            throw new ServiceException("模板类型不正确");
        }
        return value;
    }

    private void validateStatus(Integer status)
    {
        if (status != null && (status < STATUS_DRAFT || status > STATUS_TERMINATED))
        {
            throw new ServiceException("质量计划状态不正确");
        }
    }

    private void validateProjectAndPlanNo(SfNuclearQualityPlan plan)
    {
        if (StringUtils.isBlank(plan.getProjectName()))
        {
            throw new ServiceException("请填写项目名称");
        }
        if (StringUtils.isBlank(plan.getPlanNo()))
        {
            throw new ServiceException("请先填写质量计划编号");
        }
    }

    /** 按服务端当前节点校验提交内容；正文开放的审批节点也必须恢复完整性，未来节点意见不提前要求。 */
    private void validateCurrentStageSubmission(SfNuclearQualityPlan current, SfNuclearQualityPlan candidate)
    {
        int stage = current.getStage() == null ? STAGE_IMPORT_DISTRIBUTION : current.getStage();
        // 节点1提交到节点2前必须完整；历史版本与旧计划仍由受控标记决定是否豁免。
        if (NuclearQualityPlanDdp.factory(current) && (stage == STAGE_IMPORT_DISTRIBUTION || canEditDdp(current)))
            NuclearQualityPlanDdp.validateSubmission(candidate);
        JSONObject form = readForm(candidate.getFormJson());
        if (Integer.valueOf(TEMPLATE_CGN).equals(candidate.getTemplateType())
                && (form.getJSONObject("data") == null
                    || StringUtils.isBlank(form.getJSONObject("data").getString("engineeringFileCode"))))
            throw new ServiceException("请填写工程文件编码");
        if (stage == STAGE_IMPORT_DISTRIBUTION || isBodyEditApproval(current))
        {
            validateProjectAndPlanNo(candidate);
            if (StringUtils.isBlank(candidate.getPlanTitle())) throw new ServiceException("请填写计划名称");
            if (StringUtils.isBlank(candidate.getProductType())) throw new ServiceException("产品类型不能为空");
            validateProductType(candidate.getProductType());
            if (StringUtils.isBlank(candidate.getRevision())) throw new ServiceException("请填写版本");
            ensurePlanUnique(candidate);
            validateProcessRows(candidate, form);
        }
        else if (stage == STAGE_PROCESS_PREPARATION)
        {
            validateProcessRows(candidate, form);
        }
    }

    private void ensurePlanUnique(SfNuclearQualityPlan plan)
    {
        // ponytail: 供方写入共用事务锁；导入吞吐量需要提升时再改为按业务键加锁。
        if (SupplierBusinessScope.supplier()) planMapper.lockSupplierImport();
        if (plan.getVersionRootId() != null)
        {
            // 升版链身份继续受保护，草稿可暂时清空业务版本；有值时仍检查长度和系列内唯一性。
            if (plan.getRevision() != null && plan.getRevision().length() > 50)
                throw new ServiceException("版本号不能超过50个字符");
            if (!StringUtils.isBlank(plan.getRevision()) && planMapper.countVersionRevision(plan) > 0)
                throw new ServiceException("同一质量计划的版本号不能重复");
        }
        if (StringUtils.isEmpty(plan.getProjectName()) || StringUtils.isEmpty(plan.getPlanNo())
                || StringUtils.isEmpty(plan.getRevision()))
        {
            return;
        }

        SfNuclearQualityPlan existed = planMapper.selectNuclearQualityPlanByUniqueKey(plan);
        if (existed != null && (plan.getPlanId() == null || !plan.getPlanId().equals(existed.getPlanId())))
        {
            throw new ServiceException("质量计划编号已存在：同一项目、同一版本下不可重复");
        }
    }

    private void validateProcessRows(SfNuclearQualityPlan plan, JSONObject form)
    {
        // 不同模板共用入口，但质量计划明细和评审字段按模板分别校验。
        JSONArray rows = Integer.valueOf(TEMPLATE_CGN).equals(plan.getTemplateType()) ? form.getJSONArray("processRows") : form.getJSONArray("qualityRows");
        if (rows == null)
        {
            throw new ServiceException("请至少填写一条工序/质量控制点");
        }
        if (Integer.valueOf(TEMPLATE_CGN).equals(plan.getTemplateType()))
        {
            validateCgnProcessRows(rows, false);
            return;
        }
        if (Integer.valueOf(TEMPLATE_CNNC).equals(plan.getTemplateType()))
        {
            validateCnncQualityRows(rows, false);
            return;
        }
        throw new ServiceException("请至少填写一条工序/质量控制点");
    }

    private void validateProcessReview(JSONObject form)
    {
        validateProcessInternalReview(form);
        validateProcessInternalApproval(form);
    }

    private String validateProcessInternalReview(JSONObject form)
    {
        return requireReviewOpinion(form, "checkedOpinion", "请填写审核意见");
    }

    private String validateProcessInternalApproval(JSONObject form)
    {
        return requireReviewOpinion(form, "approvedOpinion", "请填写批准意见");
    }

    private String currentNodeCode(SfNuclearQualityPlan plan)
    {
        return trim(plan == null ? null : plan.getCurrentNodeCode());
    }

    private boolean isProcessInternalReviewNode(int stage, String nodeCode)
    {
        return NODE_PROCESS_INTERNAL_REVIEW.equals(nodeCode)
                || (StringUtils.isEmpty(nodeCode) && stage == STAGE_PROCESS_INTERNAL_REVIEW);
    }

    private boolean isProcessInternalApprovalNode(int stage, String nodeCode)
    {
        return NODE_PROCESS_INTERNAL_APPROVAL.equals(nodeCode)
                || (StringUtils.isEmpty(nodeCode) && stage == STAGE_PROCESS_INTERNAL_APPROVAL);
    }

    private boolean isQualityCountersignNode(int stage, String nodeCode)
    {
        return NODE_QUALITY_COUNTERSIGN.equals(nodeCode)
                || (StringUtils.isEmpty(nodeCode) && stage == STAGE_QUALITY_COUNTERSIGN);
    }

    private String validateQualityReview(JSONObject form)
    {
        return requireReviewOpinion(form, "qcOpinion", "请填写质控会签意见");
    }

    private String requireReviewOpinion(JSONObject form, String opinionKey, String message)
    {
        // 提交预览只采集意见；签字人和签字时间在提交事务中按真实办理人另行回填。
        JSONObject review = form.getJSONObject("review");
        String opinion = review == null ? null : trim(review.getString(opinionKey));
        if (StringUtils.isEmpty(opinion))
        {
            throw new ServiceException(message);
        }
        return opinion;
    }

    private JSONObject review(JSONObject form)
    {
        JSONObject review = form.getJSONObject("review");
        if (review == null)
        {
            throw new ServiceException("请填写评审意见");
        }
        return review;
    }

    private JSONObject readForm(String formJson)
    {
        if (StringUtils.isEmpty(formJson))
        {
            return new JSONObject();
        }
        try
        {
            JSONObject form = JSON.parseObject(formJson);
            if (form == null) throw new IllegalArgumentException();
            NuclearQualityPlanDdp.validateStructure(form);
            // 正文只接受对象和对象数组，格式损坏须显式报错，不能作为空内容或在后续回填时丢弃。
            if (form.get("data") != null && !(form.get("data") instanceof JSONObject)) throw new IllegalArgumentException();
            if (form.get("review") != null && !(form.get("review") instanceof JSONObject)) throw new IllegalArgumentException();
            for (String key : List.of("modRows", "processRows", "revisionRows", "qualityRows"))
            {
                Object value = form.get(key);
                if (value == null) continue;
                if (!(value instanceof JSONArray rows)) throw new IllegalArgumentException();
                for (Object row : rows) if (!(row instanceof JSONObject)) throw new IllegalArgumentException();
            }
            return form;
        }
        catch (Exception e)
        {
            throw new ServiceException("质量计划正文格式不正确");
        }
    }

    /** 新增前只计可编辑业务内容，完整保留半填行；系统流程快照不参与空白判定。 */
    private boolean hasDraftContent(SfNuclearQualityPlan plan)
    {
        if (first(SupplierBusinessScope.supplier() ? null : plan.getProductType(), plan.getProjectName(), plan.getPlanTitle(), plan.getSubject(),
                plan.getRevision(), plan.getRemark()) != null) return true;
        JSONObject form = readForm(plan.getFormJson());
        JSONObject data = form.getJSONObject("data");
        if (data != null)
        {
            for (Map.Entry<String, Object> entry : data.entrySet())
            {
                boolean signature = false;
                for (String key : SfNuclearQualityPlanSnapshot.COVER_SIGNATURES)
                {
                    if (key.equals(entry.getKey())) signature = true;
                }
                if (!signature && hasDraftValue(entry.getValue())) return true;
            }
        }
        if (NuclearQualityPlanDdp.factory(plan) && hasDraftValue(form.get(NuclearQualityPlanDdp.CONTENT))) return true;
        if (hasDraftValue(form.get(NuclearQualityPlanFlowImage.FIELD))) return true;
        for (String key : List.of("modRows", "processRows", "revisionRows", "qualityRows"))
        {
            if (hasDraftValue(form.getJSONArray(key))) return true;
        }
        return !readAttachments(plan.getAttachmentJson()).isEmpty();
    }

    /** 只判断是否填写，不裁剪数组或替换原值，避免暂存时丢失半填明细。 */
    private boolean hasDraftValue(Object value)
    {
        if (value instanceof Map<?, ?> values) return values.entrySet().stream()
                .filter(entry -> !Set.of("id", "key").contains(entry.getKey()))
                .anyMatch(entry -> hasDraftValue(entry.getValue()));
        if (value instanceof Iterable<?> values)
        {
            for (Object item : values) if (hasDraftValue(item)) return true;
            return false;
        }
        return value != null && !StringUtils.isEmpty(trim(String.valueOf(value)));
    }

    /** 附件仍按既有 JSON 数组保存，格式错误须在写库前明确拒绝。 */
    private JSONArray readAttachments(String attachmentJson)
    {
        if (StringUtils.isBlank(attachmentJson)) return new JSONArray();
        try
        {
            JSONArray attachments = JSON.parseArray(attachmentJson);
            if (attachments == null) throw new IllegalArgumentException();
            return attachments;
        }
        catch (Exception e)
        {
            throw new ServiceException("质量计划附件格式不正确");
        }
    }

    /** 草稿不检查行必填，但已填写控制点必须合法；只校验，绝不删除空行或半填行。 */
    private void validateDraftPointValues(SfNuclearQualityPlan plan, JSONObject form)
    {
        boolean cgn = Integer.valueOf(TEMPLATE_CGN).equals(plan.getTemplateType());
        JSONArray rows = form.getJSONArray(cgn ? "processRows" : "qualityRows");
        if (rows == null) return;
        List<String> errors = new ArrayList<>();
        for (int i = 0; i < rows.size(); i++)
        {
            JSONObject row = rows.getJSONObject(i);
            if (row == null) throw new ServiceException("质量计划明细格式不正确");
            if (cgn)
            {
                addImportPointValueError(errors, row, i, "notificationPoint1", "通知点I");
                addImportPointValueError(errors, row, i, "notificationPoint2", "通知点II");
            }
            else
            {
                addImportPointValueError(errors, row, i, "pointA", "质量控制点A");
                addImportPointValueError(errors, row, i, "pointB", "质量控制点B");
                addImportPointValueError(errors, row, i, "pointC", "质量控制点C");
            }
        }
        if (!errors.isEmpty()) throw new ServiceException(formatQualityValidationMessage(errors, false));
    }

    private void validateImportFile(MultipartFile file)
    {
        if (file == null || file.isEmpty())
        {
            throw new ServiceException("导入失败：请选择工艺 Excel 文件");
        }
        if (file.getSize() > FileUploadUtils.DEFAULT_MAX_SIZE)
            throw new ServiceException("导入失败：文件大小不能超过10MB");
        String fileName = StringUtils.defaultString(file.getOriginalFilename()).toLowerCase();
        if (!fileName.endsWith(".xlsx") && !fileName.endsWith(".xls") && !fileName.endsWith(".csv"))
        {
            throw new ServiceException("导入失败：仅支持 .xlsx / .xls / .csv 文件");
        }
    }

    private void validateCgnImportFile(MultipartFile file)
    {
        if (file == null || file.isEmpty())
        {
            throw new ServiceException("导入失败：请选择广核质量计划模板文件");
        }
        if (file.getSize() > FileUploadUtils.DEFAULT_MAX_SIZE)
            throw new ServiceException("导入失败：文件大小不能超过10MB");
        String fileName = StringUtils.defaultString(file.getOriginalFilename()).toLowerCase();
        if (!fileName.endsWith(".xlsx") && !fileName.endsWith(".xls") && !fileName.endsWith(".csv")
                && !fileName.endsWith(".doc") && !fileName.endsWith(".docx"))
        {
            throw new ServiceException("导入失败：仅支持 .doc / .docx / .xlsx / .xls / .csv 文件");
        }
    }

    private void validateCnncImportFile(MultipartFile file)
    {
        if (file == null || file.isEmpty())
        {
            throw new ServiceException("导入失败：请选择中核质量计划 Word 模板文件");
        }
        if (file.getSize() > FileUploadUtils.DEFAULT_MAX_SIZE)
            throw new ServiceException("导入失败：文件大小不能超过10MB");
        String fileName = StringUtils.defaultString(file.getOriginalFilename()).toLowerCase();
        if (!fileName.endsWith(".doc") && !fileName.endsWith(".docx"))
        {
            throw new ServiceException("导入失败：仅支持 .doc / .docx 文件");
        }
    }

    private JSONObject readCgnImport(MultipartFile file)
    {
        String fileName = StringUtils.defaultString(file.getOriginalFilename()).toLowerCase();
        try
        {
            if (fileName.endsWith(".doc") || fileName.endsWith(".docx"))
            {
                return readCgnWordImport(file, fileName);
            }
            return buildCgnImportResult(file, readImportRows(file, TEMPLATE_CGN), null, null);
        }
        catch (ServiceException e)
        {
            throw e;
        }
        catch (Exception e)
        {
            throw new ServiceException("导入失败：广核模板文件格式不支持或内容无法解析");
        }
    }

    private JSONObject readCgnWordImport(MultipartFile file, String fileName) throws Exception
    {
        List<List<List<String>>> tables = readWordTables(file);
        NuclearQualityPlanWordContent.validateType(tables, false);
        JSONObject data = new JSONObject();
        JSONArray modRows = new JSONArray();
        JSONArray processRows = new JSONArray();
        for (List<List<String>> table : tables)
        {
            // 老版广核 Word 模板会把明细拆成多个连续表格，导入时保留原表序号。
            fillCgnData(data, table);
            if (isCgnModificationTable(table))
            {
                modRows = readCgnModificationRows(table);
            }
            if (isCgnProcessTable(table))
            {
                processRows.addAll(readCgnProcessRows(table));
            }
        }
        // 导入允许元数据为空；提交和完整导出分别按真实必填规则检查。
        data.putAll(NuclearQualityPlanCoverFields.read(file, false, tables));
        data.putAll(com.liangyu.system.utils.NuclearQualityPlanDocumentFields.read(tables, false));
        JSONObject result = buildCgnImportResult(file, processRows, data, modRows);
        NuclearQualityPlanWordContent.enrich(result, file, false, tables);
        return result;
    }

    private JSONObject readCnncImport(MultipartFile file)
    {
        String fileName = StringUtils.defaultString(file.getOriginalFilename()).toLowerCase();
        try
        {
            return readCnncWordImport(file, fileName);
        }
        catch (ServiceException e)
        {
            throw e;
        }
        catch (Exception e)
        {
            throw new ServiceException("导入失败：中核模板文件格式不支持或内容无法解析");
        }
    }

    private JSONObject readCnncWordImport(MultipartFile file, String fileName) throws Exception
    {
        // 中核 Word 模板明细可能跨多个表格，导入时保留原表序号。
        List<List<List<String>>> tables = readWordTables(file);
        NuclearQualityPlanWordContent.validateType(tables, true);
        JSONObject data = new JSONObject();
        JSONArray qualityRows = new JSONArray();
        for (List<List<String>> table : tables)
        {
            fillCnncData(data, table);
            if (isCnncProcessTable(table))
            {
                qualityRows.addAll(readCnncQualityRows(table));
            }
        }
        // 导入允许元数据为空；封面和明细的同名字段按具体槽位独立读取。
        data.putAll(NuclearQualityPlanCoverFields.read(file, true, tables));
        data.putAll(com.liangyu.system.utils.NuclearQualityPlanDocumentFields.read(tables, true));
        JSONObject result = new JSONObject();
        result.put("templateType", TEMPLATE_CNNC);
        result.put("data", data);
        result.put("qualityRows", qualityRows);
        result.put("total", qualityRows.size());
        result.put("fileName", file.getOriginalFilename());
        NuclearQualityPlanWordContent.enrich(result, file, true, tables);
        JSONObject signatures = com.liangyu.system.utils.CnncImportedSignatures.read(tables,
                NuclearQualityPlanRevision.resolve(TEMPLATE_CNNC, result.toJSONString(), null));
        signatures = com.liangyu.system.utils.CnncImportedSignatures.resolve(signatures, names -> signatureUserMapper.selectSignatureUsersByDisplayNames(names));
        result.put("signatureImport", signatures);
        JSONObject display = new JSONObject();
        com.liangyu.system.utils.CnncImportedSignatures.apply(display, signatures);
        data.putAll(display);
        return result;
    }

    /** 根据实际文件内容识别，兼容 DOCX 被另存为 .doc 后缀的现有模板。 */
    private List<List<List<String>>> readWordTables(MultipartFile file) throws Exception
    {
        FileMagic magic = FileMagic.valueOf(file.getBytes());
        if (magic == FileMagic.OOXML)
        {
            NuclearQualityPlanCoverWord.validateSource(file.getBytes());
            return readDocxTables(file);
        }
        if (magic == FileMagic.OLE2) return readDocTables(file);
        throw new ServiceException("导入失败：文件内容不是有效的 Word 文档");
    }

    private List<List<List<String>>> readDocTables(MultipartFile file) throws Exception
    {
        List<List<List<String>>> tables = new ArrayList<>();
        try (InputStream inputStream = file.getInputStream(); HWPFDocument document = new HWPFDocument(inputStream))
        {
            if (SupplierBusinessScope.supplier())
            {
                var fields = java.util.regex.Pattern.compile("\\u0013([^\\u0014\\u0015]*)").matcher(document.getRange().text());
                while (fields.find()) com.liangyu.system.utils.SupplierNuclearWordSource.validateFields(fields.group(1));
            }
            Range range = document.getRange();
            TableIterator iterator = new TableIterator(range);
            while (iterator.hasNext())
            {
                Table table = iterator.next();
                List<List<String>> rows = new ArrayList<>();
                for (int i = 0; i < table.numRows(); i++)
                {
                    TableRow row = table.getRow(i);
                    List<String> cells = new ArrayList<>();
                    for (int j = 0; j < row.numCells(); j++)
                    {
                        TableCell cell = row.getCell(j);
                        cells.add(cleanWordText(cell.text()));
                    }
                    rows.add(cells);
                }
                tables.add(rows);
            }
        }
        return tables;
    }

    private List<List<List<String>>> readDocxTables(MultipartFile file) throws Exception
    {
        List<List<List<String>>> tables = new ArrayList<>();
        try (InputStream inputStream = file.getInputStream(); XWPFDocument document = new XWPFDocument(inputStream))
        {
            for (XWPFTable table : document.getTables())
            {
                List<List<String>> rows = new ArrayList<>();
                table.getRows().forEach(row -> {
                    List<String> cells = new ArrayList<>();
                    for (XWPFTableCell cell : row.getTableCells())
                    {
                        cells.add(cleanWordText(cell.getText()));
                    }
                    rows.add(cells);
                });
                tables.add(rows);
            }
        }
        return tables;
    }

    private JSONObject buildCgnImportResult(MultipartFile file, JSONArray rows, JSONObject data, JSONArray modRows)
    {
        JSONObject result = new JSONObject();
        result.put("templateType", TEMPLATE_CGN);
        result.put("processRows", rows);
        result.put("total", rows.size());
        result.put("fileName", file.getOriginalFilename());
        if (data != null && !data.isEmpty())
        {
            result.put("data", data);
        }
        if (modRows != null && !modRows.isEmpty())
        {
            result.put("modRows", modRows);
        }
        return result;
    }

    private void fillCgnData(JSONObject data, List<List<String>> table)
    {
        for (List<String> row : table)
        {
            List<String> cells = cleanCells(row);
            putNextValue(data, cells, "process", "制造工序", "Process");
            putNextValue(data, cells, "jobNo", "工号", "Job No.");
            String internalNo = findLabelValue(cells, "质量计划内部文件编号", "内部文件编号");
            if (!StringUtils.isEmpty(internalNo))
            {
                data.put("internalFileNo", internalNo);
                data.put("qualityPlanNo", internalNo);
            }
            // 模板历史版本区不是本次系统版次；尤其不能将相邻“日期 Date”表头当成版本。
            putNextValue(data, cells, "planTitle", "质量计划名称", "质量计划Quality");
        }
    }

    private void putNextValue(JSONObject data, List<String> cells, String key, String... labels)
    {
        String value = findLabelValue(cells, labels);
        putImportValue(data, key, value);
    }

    private void putImportValue(JSONObject data, String key, String value)
    {
        if (StringUtils.isEmpty(value))
        {
            return;
        }
        String existing = data.getString(key);
        if (StringUtils.isEmpty(existing) || (isImportPlaceholder(existing) && !isImportPlaceholder(value)))
        {
            data.put(key, value);
        }
    }

    private boolean isImportPlaceholder(String value)
    {
        return cleanWordText(value).matches("(?i)x+");
    }

    private String findLabelValue(List<String> cells, String... labels)
    {
        for (int i = 0; i < cells.size(); i++)
        {
            String cell = trim(cells.get(i));
            String normalizedCell = normalizeHeader(cell);
            for (String label : labels)
            {
                // 标签必须位于单元格开头，避免填写说明中的“工号”等字样被误识别为字段。
                if (normalizedCell.startsWith(normalizeHeader(label)))
                {
                    String inline = valueAfterColon(cell);
                    if (!StringUtils.isEmpty(inline))
                    {
                        return inline;
                    }
                    int valueIndex = i + 1;
                    if (valueIndex < cells.size())
                    {
                        String value = trim(cells.get(valueIndex));
                        if (!StringUtils.isEmpty(value) && !looksLikeLabel(value))
                        {
                            return value;
                        }
                    }
                }
            }
        }
        return "";
    }

    private String valueAfterColon(String value)
    {
        int index = Math.max(value.lastIndexOf(':'), value.lastIndexOf('：'));
        return index >= 0 && index + 1 < value.length() ? trim(value.substring(index + 1)) : "";
    }

    private boolean looksLikeLabel(String value)
    {
        String text = normalizeHeader(value);
        for (String label : List.of("质量计划内部文件编号", "制造工序", "工号", "版本", "质量计划名称", "Process", "Job No.", "Rev"))
        {
            if (text.startsWith(normalizeHeader(label)))
            {
                return true;
            }
        }
        return false;
    }

    private void fillCnncData(JSONObject data, List<List<String>> table)
    {
        for (List<String> row : table)
        {
            List<String> cells = compactCells(row);
            putCnncMachineUnits(data, cells);
            putCnncValue(data, cells, "nuclearSafetyClass", "核安全等级");
            putCnncValue(data, cells, "qapGradeTable", "质保等级");
            putCnncValue(data, cells, "specGrade", "规范等级");
            putCnncValue(data, cells, "componentName", "零部件名称");
            putCnncValue(data, cells, "componentMaterial", "零部件材料");
            putCnncValue(data, cells, "tableDrawingNo", "图号");
            putCnncValue(data, cells, "tableInternalNo", "内部编号");
        }
    }

    private void putCnncMachineUnits(JSONObject data, List<String> cells)
    {
        JSONArray existing = data.getJSONArray("tableUnits");
        if (existing != null && !existing.isEmpty())
        {
            return;
        }
        JSONArray units = extractCnncMachineUnits(findCnncMachineUnitValue(cells));
        if (!units.isEmpty())
        {
            data.put("tableUnits", units);
        }
    }

    private void putCnncValue(JSONObject data, List<String> cells, String key, String label)
    {
        String value = findCnncLabelValue(cells, label);
        putImportValue(data, key, value);
    }

    private String findCnncLabelValue(List<String> cells, String label)
    {
        // 中核模板可能把多个“标签：值”塞进同一格，取值时要截到下一个已知标签前。
        for (int i = 0; i < cells.size(); i++)
        {
            String cell = cleanWordText(cells.get(i));
            if (!matches(normalizeHeader(cell), label))
            {
                continue;
            }
            String inline = valueAfterLabel(cell, label);
            if (!StringUtils.isEmpty(inline))
            {
                return inline;
            }
            for (int j = i + 1; j < cells.size(); j++)
            {
                String value = cleanWordText(cells.get(j));
                if (!StringUtils.isEmpty(value) && !looksLikeCnncLabel(value))
                {
                    return value;
                }
            }
        }
        return "";
    }

    private String findCnncMachineUnitValue(List<String> cells)
    {
        // 机组号的复选框和值在 Word 中可能拆成多格，连续收集到下一个字段标签前再提取合法机组号。
        for (int i = 0; i < cells.size(); i++)
        {
            String cell = cleanWordText(cells.get(i));
            if (!matches(normalizeHeader(cell), "机组号"))
            {
                continue;
            }
            List<String> parts = new ArrayList<>();
            String inline = valueAfterLabel(cell, "机组号");
            if (!StringUtils.isEmpty(inline))
            {
                parts.add(inline);
            }
            for (int j = i + 1; j < cells.size(); j++)
            {
                String value = cleanWordText(cells.get(j));
                if (StringUtils.isEmpty(value))
                {
                    continue;
                }
                if (looksLikeCnncLabel(value))
                {
                    break;
                }
                parts.add(value);
            }
            return String.join(" ", parts);
        }
        return "";
    }

    private String valueAfterLabel(String value, String label)
    {
        String text = cleanWordText(value);
        int index = text.indexOf(label);
        if (index < 0)
        {
            return "";
        }
        String tail = text.substring(index + label.length()).replaceFirst("^[\\s:：]+", "");
        int stop = nextCnncLabelIndex(tail, label);
        return cleanWordText(stop >= 0 ? tail.substring(0, stop) : tail);
    }

    private int nextCnncLabelIndex(String value, String currentLabel)
    {
        int next = -1;
        for (String label : CNNC_HEADER_STOP_LABELS)
        {
            if (label.equals(currentLabel))
            {
                continue;
            }
            int index = value.indexOf(label);
            if (index >= 0 && (next < 0 || index < next))
            {
                next = index;
            }
        }
        return next;
    }

    private boolean looksLikeCnncLabel(String value)
    {
        String text = normalizeHeader(value);
        for (String label : CNNC_HEADER_STOP_LABELS)
        {
            if (matches(text, label))
            {
                return true;
            }
        }
        return false;
    }

    private JSONArray extractCnncMachineUnits(String value)
    {
        JSONArray units = new JSONArray();
        Matcher matcher = CNNC_UNIT_PATTERN.matcher(cleanWordText(value));
        while (matcher.find())
        {
            String unit = cleanWordText(matcher.group()).replace(" ", "");
            if (!units.contains(unit))
            {
                units.add(unit);
            }
        }
        return units;
    }

    private boolean isCgnModificationTable(List<List<String>> table)
    {
        String text = normalizeHeader(flatten(table));
        return (matches(text, "文件修改记录", "修改记录") || text.contains("modification"))
                && (matches(text, "修改范围", "修改内容") || text.contains("modificationobservation"));
    }

    private JSONArray readCgnModificationRows(List<List<String>> table)
    {
        JSONArray rows = new JSONArray();
        boolean afterHeader = false;
        for (List<String> row : table)
        {
            // 修改记录按原列位置读取，空日期/章节不能导致后续内容错列。
            List<String> cells = cleanCells(row);
            String text = normalizeHeader(String.join("", cells));
            if (!afterHeader)
            {
                afterHeader = matches(text, "版本", "Rev") && matches(text, "修改范围", "修改内容");
                continue;
            }
            if (cells.isEmpty() || StringUtils.isEmpty(cells.get(0)))
            {
                continue;
            }
            JSONObject item = new JSONObject();
            item.put("rev", get(cells, 0));
            item.put("date", get(cells, 1));
            item.put("section", get(cells, 2));
            item.put("page", get(cells, 3));
            item.put("scope", get(cells, 4));
            rows.add(item);
        }
        return rows;
    }

    private boolean isCgnProcessTable(List<List<String>> table)
    {
        String text = normalizeHeader(flatten(table));
        return (matches(text, "序号", "SL.No") || text.contains("sl.no"))
                && (matches(text, "工序描述", "Procedure Description") || text.contains("proceduredescription"))
                && (matches(text, "适用文件", "Applicable Document") || text.contains("applicabledocument"));
    }

    private JSONArray readCgnProcessRows(List<List<String>> table)
    {
        JSONArray rows = new JSONArray();
        int startRow = findCgnDetailStartRow(table);
        if (startRow < 0)
        {
            return rows;
        }
        for (int i = startRow; i < table.size(); i++)
        {
            List<String> sourceRow = table.get(i);
            List<String> cells = cleanCells(sourceRow);
            if (!isCgnWordDataRow(cells))
            {
                continue;
            }
            JSONObject row = buildCgnProcessRow(cells);
            if (!isImportRowBlank(row, TEMPLATE_CGN))
            {
                rows.add(row);
            }
        }
        return rows;
    }

    private int findCgnDetailStartRow(List<List<String>> table)
    {
        for (int i = 0; i < table.size(); i++)
        {
            String text = normalizeHeader(String.join("", cleanCells(table.get(i))));
            if ((matches(text, "序号", "SL.No") || text.contains("sl.no"))
                    && (matches(text, "工序描述", "Procedure Description") || text.contains("proceduredescription"))
                    && (matches(text, "适用文件", "Applicable Document") || text.contains("applicabledocument")))
            {
                return i + 1;
            }
        }
        return -1;
    }

    private boolean isCgnSubHeaderRow(List<String> cells)
    {
        String first = cells.stream().map(this::normalizeHeader).filter(cell -> !cell.isBlank()).findFirst().orElse("");
        if (cells.size() <= 4 && (first.equals("工号") || first.startsWith(normalizeHeader("工号Job No."))
                || first.startsWith(normalizeHeader("质量计划Quality Plan")))) return true;
        // 只识别表头单元格本身；业务工序中出现“日期/序号/文件号”等文字不能使整行被丢弃。
        return List.of("文件号", "Document No.", "文件号Document No.", "版本", "Rev", "版本Rev",
                "通知点", "Notification point", "见证", "Witness", "上发厂代表", "客户方代表", "供方代表", "客户代表",
                "签名", "Signature", "日期", "Date", "签名Signature和日期Date", "Ⅰ", "Ⅱ", "I", "II")
                .stream().map(this::normalizeHeader).anyMatch(first::equals);
    }

    private JSONObject buildCgnProcessRow(List<String> cells)
    {
        List<String> normalized = normalizeCgnProcessCells(cells);
        JSONObject row = new JSONObject();
        row.put("no", get(normalized, 0));
        row.put("desc", get(normalized, 1));
        row.put("appDocNo", get(normalized, 2));
        row.put("appRev", get(normalized, 3));
        row.put("operator", get(normalized, 4));
        boolean dualNotification = normalized.size() > 10;
        row.put("notificationPoint1", get(normalized, 5));
        row.put("notificationPoint2", dualNotification ? get(normalized, 6) : "");
        int offset = dualNotification ? 1 : 0;
        row.put("witnessI", get(normalized, 6 + offset));
        row.put("witnessII", get(normalized, 7 + offset));
        row.put("recordNo", get(normalized, 8 + offset));
        row.put("annotation", get(normalized, 9 + offset));
        return row;
    }

    private List<String> normalizeCgnProcessCells(List<String> cells)
    {
        // 已确认的新模板有11个实际单元格；保留空列，不能把缺少序号/描述的草稿内容向左错移。
        if (cells.size() == 11) return new ArrayList<>(cells);
        int firstContentIndex = -1;
        for (int i = 0; i < cells.size(); i++)
        {
            if (!StringUtils.isEmpty(trim(cells.get(i))))
            {
                firstContentIndex = i;
                break;
            }
        }
        if (firstContentIndex < 0)
        {
            return new ArrayList<>();
        }
        List<String> normalized = new ArrayList<>(cells.subList(firstContentIndex, cells.size()));
        if (!isCgnSequenceNo(get(normalized, 0)))
        {
            // Word 可能省略空序号格或在行首保留空占位，需从首个业务内容重建列位。
            normalized.add(0, "");
        }
        return normalized;
    }

    private boolean isCgnSequenceNo(String value)
    {
        String text = trim(value).replaceAll("\\s+", "");
        return !StringUtils.isEmpty(text) && CGN_SEQUENCE_PATTERN.matcher(text).matches();
    }

    private boolean isCnncProcessTable(List<List<String>> table)
    {
        String text = normalizeHeader(flatten(table));
        return matches(text, "序号")
                && matches(text, "工序名称")
                && matches(text, "作业依据文件", "文件编号")
                && matches(text, "质量控制点")
                && matches(text, "实施情况", "签字盖章日期");
    }

    private JSONArray readCnncQualityRows(List<List<String>> table)
    {
        JSONArray rows = new JSONArray();
        int startRow = findCnncDetailStartRow(table);
        if (startRow < 0)
        {
            return rows;
        }
        for (int i = startRow; i < table.size(); i++)
        {
            List<String> sourceRow = table.get(i);
            List<String> cells = cleanCells(sourceRow);
            if (!isCnncWordDataRow(cells))
            {
                continue;
            }
            JSONObject row = buildCnncQualityRow(cells);
            if (!isImportRowBlank(row, TEMPLATE_CNNC))
            {
                rows.add(row);
            }
        }
        return rows;
    }

    private int findCnncDetailStartRow(List<List<String>> table)
    {
        for (int i = 0; i < table.size(); i++)
        {
            String text = normalizeHeader(String.join("", cleanCells(table.get(i))));
            if (matches(text, "序号", "工序名称", "作业依据文件", "质量控制点"))
            {
                // 中核 Word 表格在明细主表头后还有一行“文件编号/版本/A/B/C”子表头。
                return i + 2;
            }
        }
        return -1;
    }

    private JSONObject buildCnncQualityRow(List<String> cells)
    {
        List<String> normalized = normalizeCnncQualityCells(cells);
        JSONObject row = new JSONObject();
        row.put("no", get(normalized, 0));
        row.put("procedure", get(normalized, 1));
        row.put("docNo", get(normalized, 2));
        row.put("docRev", get(normalized, 3));
        row.put("pointA", get(normalized, 4));
        row.put("pointB", get(normalized, 5));
        row.put("pointC", get(normalized, 6));
        row.put("operator", get(normalized, 7));
        row.put("implA", get(normalized, 8));
        row.put("implB", get(normalized, 9));
        row.put("implC", get(normalized, 10));
        row.put("recordNo", get(normalized, 11));
        row.put("remark", get(normalized, 12));
        return row;
    }

    private List<String> normalizeCnncQualityCells(List<String> cells)
    {
        List<String> normalized = new ArrayList<>(cells);
        // 少数 Word 合并列会在“作业依据文件”分组前保留空占位，先补齐文件编号真实列位。
        while (normalized.size() > CNNC_QUALITY_ROW_WIDTH && StringUtils.isEmpty(get(normalized, 2)))
        {
            normalized.remove(2);
        }
        return normalized;
    }

    private void validateCgnProcessRows(JSONArray rows, boolean importMode)
    {
        // 广核模板按整行内容判定有效行，文件号不强制，通知点仅在填写时校验编码。
        List<String> errors = new ArrayList<>();
        int detailCount = 0;
        for (int i = 0; i < rows.size(); i++)
        {
            JSONObject row = rows.getJSONObject(i);
            if (isImportRowBlank(row, TEMPLATE_CGN))
            {
                continue;
            }
            detailCount++;
            if (!importMode)
            {
                addRequiredImportRowError(errors, row, i, "no", "序号");
                addRequiredImportRowError(errors, row, i, "desc", "工序描述");
            }
            addImportPointValueError(errors, row, i, "notificationPoint1", "通知点I");
            addImportPointValueError(errors, row, i, "notificationPoint2", "通知点II");
        }
        if (detailCount == 0)
        {
            throw new ServiceException("请至少填写一条工序/质量控制点");
        }
        if (!errors.isEmpty())
        {
            throw new ServiceException(formatQualityValidationMessage(errors, importMode));
        }
    }

    private void validateCnncQualityRows(JSONArray rows, boolean importMode)
    {
        // 中核模板的文件编号和 A/B/C 控制点都可空；控制点填写时才校验固定编码。
        List<String> errors = new ArrayList<>();
        int detailCount = 0;
        for (int i = 0; i < rows.size(); i++)
        {
            JSONObject row = rows.getJSONObject(i);
            if (isImportRowBlank(row, TEMPLATE_CNNC))
            {
                continue;
            }
            detailCount++;
            if (!importMode)
            {
                addRequiredImportRowError(errors, row, i, "no", "序号");
                addRequiredImportRowError(errors, row, i, "procedure", "工序名称");
            }
            addImportPointValueError(errors, row, i, "pointA", "质量控制点A");
            addImportPointValueError(errors, row, i, "pointB", "质量控制点B");
            addImportPointValueError(errors, row, i, "pointC", "质量控制点C");
        }
        if (detailCount == 0)
        {
            throw new ServiceException("请至少填写一条工序/质量控制点");
        }
        if (!errors.isEmpty())
        {
            throw new ServiceException(formatQualityValidationMessage(errors, importMode));
        }
    }

    private void addRequiredImportRowError(List<String> errors, JSONObject row, int index, String key, String label)
    {
        if (StringUtils.isEmpty(trim(row.getString(key))))
        {
            errors.add("第" + (index + 1) + "行 " + label + "不能为空");
        }
    }

    private void addImportPointValueError(List<String> errors, JSONObject row, int index, String key, String label)
    {
        String value = trim(row.getString(key));
        if (!StringUtils.isEmpty(value) && !isImportPointValue(value))
        {
            errors.add("第" + (index + 1) + "行 " + label + "只能填R、W、H之一");
        }
    }

    private boolean isImportPointValue(String value)
    {
        return IMPORT_POINT_VALUES.contains(trim(value));
    }

    private String formatQualityValidationMessage(List<String> errors, boolean importMode)
    {
        // 导入和保存共用行校验，但用户引导文案需要区分下一步动作。
        int limit = 5;
        List<String> displayed = errors.size() > limit ? errors.subList(0, limit) : errors;
        String suffix = errors.size() > limit ? "\n还有 " + (errors.size() - limit) + " 条错误" : "";
        String heading = importMode ? "导入数据格式不正确，请修改表格后重新导入" : "质量计划明细格式不正确";
        return heading + "\n" + String.join("\n", displayed) + suffix;
    }

    private List<String> cleanCells(List<String> cells)
    {
        // 广核明细按固定列位置映射，空单元格必须保留，否则通知点会左移到文件号。
        List<String> cleaned = new ArrayList<>();
        for (String cell : cells)
        {
            cleaned.add(cleanWordText(cell));
        }
        return cleaned;
    }

    private boolean isCgnWordDataRow(List<String> cells)
    {
        if (cells.isEmpty())
        {
            return false;
        }
        String first = normalizeHeader(cells.get(0));
        if (first.equals("序号") || first.equals(normalizeHeader("SL.No")) || first.equals(normalizeHeader("序号SL.No")))
        {
            return false;
        }
        if (isCgnSubHeaderRow(cells))
        {
            return false;
        }
        // 随附广核模板预印了多行序号，除此之外全空的是占位行；半填业务行仍进入原必填校验。
        if (cells.get(0).matches("\\d+") && cells.stream().skip(1).allMatch(cell -> trim(cell).isEmpty())) return false;
        // 广核明细按整行是否有业务内容判定有效，序号为空也要保留列位并进入必填校验。
        return cells.stream().anyMatch(cell -> !StringUtils.isEmpty(trim(cell)));
    }

    private boolean isCnncWordDataRow(List<String> cells)
    {
        if (cells.size() < 2)
        {
            return false;
        }
        String all = normalizeHeader(String.join("", cells));
        if (matches(all, "序号", "工序名称", "作业依据文件", "质量控制点", "实施情况")
                || matches(all, "文件编号", "版本", "操作者")
                || matches(all, "符号说明"))
        {
            return false;
        }
        // 中核明细按整行是否有业务内容判定有效，序号为空也要保留列位并进入必填校验。
        return cells.stream().anyMatch(cell -> !StringUtils.isEmpty(trim(cell)));
    }

    private List<String> compactCells(List<String> cells)
    {
        List<String> compacted = new ArrayList<>();
        String previous = "";
        for (String cell : cells)
        {
            String text = cleanWordText(cell);
            if (!StringUtils.isEmpty(text) && !text.equals(previous))
            {
                compacted.add(text);
                previous = text;
            }
        }
        return compacted;
    }

    private String cleanWordText(String value)
    {
        String cleaned = trim(StringUtils.defaultString(value).replace('\u0007', ' ').replace('\u00A0', ' ')
                .replace('\u3000', ' ').replace('\u200B', ' ').replace('\uFEFF', ' ')
                .replace('\r', ' ').replace('\n', ' ').replace('\t', ' ').replaceAll("\\s+", " "));
        return StringUtils.defaultString(BusinessTextNormalizer.normalize(cleaned, BusinessTextMode.TEXT));
    }

    /** 导入行中的工序、控制点和编号作为匹配键去除空白，其余说明字段保留正文空格。 */
    private String normalizeImportCell(String key, String value)
    {
        boolean compact = Set.of("procedure", "appDocNo", "docNo", "recordNo", "notificationPoint1",
                "notificationPoint2", "witnessI", "witnessII", "pointA", "pointB", "pointC",
                "implA", "implB", "implC").contains(key);
        return StringUtils.defaultString(BusinessTextNormalizer.normalize(value,
                compact ? BusinessTextMode.COMPACT : BusinessTextMode.TEXT));
    }

    private String flatten(List<List<String>> table)
    {
        StringBuilder text = new StringBuilder();
        for (List<String> row : table)
        {
            for (String cell : row)
            {
                text.append(cleanWordText(cell)).append(' ');
            }
        }
        return text.toString();
    }

    private String get(List<String> cells, int index)
    {
        return index >= 0 && index < cells.size() ? trim(cells.get(index)) : "";
    }

    private JSONArray readImportRows(MultipartFile file, Integer templateType)
    {
        // 只按扩展名选择 Excel/CSV 解析器，解析异常统一转换为可展示业务错误。
        String fileName = StringUtils.defaultString(file.getOriginalFilename()).toLowerCase();
        try
        {
            return fileName.endsWith(".csv") ? readCsvRows(file, templateType) : readWorkbookRows(file, templateType);
        }
        catch (ServiceException e)
        {
            throw e;
        }
        catch (Exception e)
        {
            throw new ServiceException("导入失败：文件格式不支持或内容无法解析");
        }
    }

    private JSONArray readWorkbookRows(MultipartFile file, Integer templateType) throws Exception
    {
        try (InputStream inputStream = LimitedStreams.limit(file.getInputStream(), FileUploadUtils.DEFAULT_MAX_SIZE); Workbook workbook = WorkbookFactory.create(inputStream))
        {
            Sheet sheet = workbook.getSheetAt(0);
            Map<String, Integer> header = findImportHeader(sheet, templateType);
            return readRows(sheet, header, templateType);
        }
    }

    private JSONArray readCsvRows(MultipartFile file, Integer templateType) throws Exception
    {
        Map<String, Integer> header = new HashMap<>();
        boolean headerFound = false;
        JSONArray rows = new JSONArray();
        byte[] bytes;
        try (InputStream inputStream = LimitedStreams.limit(file.getInputStream(), FileUploadUtils.DEFAULT_MAX_SIZE))
        {
            bytes = inputStream.readAllBytes();
        }
        String content = new String(bytes, StandardCharsets.UTF_8);
        int length = content.length();
        int lineStart = 0;
        int lineNumber = 0;
        while (lineStart < length)
        {
            int lineEnd = lineStart;
            while (lineEnd < length && content.charAt(lineEnd) != '\n' && content.charAt(lineEnd) != '\r')
            {
                lineEnd++;
            }
            String line = content.substring(lineStart, lineEnd);
            if (lineEnd < length && content.charAt(lineEnd) == '\r'
                    && lineEnd + 1 < length && content.charAt(lineEnd + 1) == '\n')
            {
                lineStart = lineEnd + 2;
            }
            else
            {
                lineStart = lineEnd + 1;
            }
            String[] cells = splitCsvLine(line);
            if (!headerFound)
            {
                if (lineNumber++ >= 20) throw new ServiceException("导入失败：未找到工序明细表头");
                header = findHeader(cells, templateType);
                headerFound = isImportHeaderValid(header, templateType);
                continue;
            }
            JSONObject row = buildImportRow(cells, header, templateType);
            if (!isImportRowBlank(row, templateType)) rows.add(row);
        }
        if (!headerFound) throw new ServiceException("导入失败：未找到工序明细表头");
        return rows;
    }

    private Map<String, Integer> findImportHeader(Sheet sheet, Integer templateType)
    {
        // 表头可能不在首行，扫描有限前置行并通过必需列组合确认真正表头。
        for (int i = 0; i <= Math.min(sheet.getLastRowNum(), 20); i++)
        {
            Row row = sheet.getRow(i);
            if (row == null)
            {
                continue;
            }
            Map<String, Integer> header = new HashMap<>();
            DataFormatter formatter = new DataFormatter();
            for (int j = 0; j < row.getLastCellNum(); j++)
            {
                putImportHeader(header, normalizeHeader(formatter.formatCellValue(row.getCell(j))), j, templateType);
            }
            if (isImportHeaderValid(header, templateType))
            {
                header.put("_row", i);
                return header;
            }
        }
        throw new ServiceException("导入失败：未找到工序明细表头");
    }

    private Map<String, Integer> findHeader(String[] cells, Integer templateType)
    {
        Map<String, Integer> header = new HashMap<>();
        for (int i = 0; i < cells.length; i++)
        {
            putImportHeader(header, normalizeHeader(cells[i]), i, templateType);
        }
        return header;
    }

    private void putImportHeader(Map<String, Integer> header, String text, int index, Integer templateType)
    {
        if (matches(text, "序号", "no"))
        {
            header.put("no", index);
        }
        if (Integer.valueOf(TEMPLATE_CGN).equals(templateType))
        {
            if (matches(text, "工序内容", "工序描述", "工序", "描述"))
            {
                header.put("desc", index);
            }
            else if (matches(text, "适用文件版本", "文件版本", "版次", "版本"))
            {
                header.put("appRev", index);
            }
            else if (matches(text, "适用文件编号", "适用文件", "文件编号"))
            {
                header.put("appDocNo", index);
            }
            else if (matches(text, "操作者", "操作人", "operator"))
            {
                header.put("operator", index);
            }
            else if (matches(text, "通知点ii", "通知点2", "notificationpointii", "notificationpoint2"))
            {
                header.put("notificationPoint2", index);
            }
            else if (matches(text, "通知点i", "通知点1", "通知点", "控制点", "见证点", "notificationpointi", "notificationpoint1", "notificationpoint"))
            {
                header.put("notificationPoint1", index);
            }
            else if (matches(text, "上发厂代表", "一级见证", "见证i", "见证1"))
            {
                header.put("witnessI", index);
            }
            else if (matches(text, "客户方代表", "二级见证", "见证ii", "见证2"))
            {
                header.put("witnessII", index);
            }
            else if (matches(text, "记录报告号", "记录编号", "记录"))
            {
                header.put("recordNo", index);
            }
            else if (matches(text, "备注", "说明"))
            {
                header.put("annotation", index);
            }
            return;
        }
        if (matches(text, "工序名称", "工序内容", "工序描述", "工序", "质量控制点"))
        {
            header.put("procedure", index);
        }
        else if (matches(text, "文件版本", "版次", "版本"))
        {
            header.put("docRev", index);
        }
        else if (matches(text, "文件编号", "适用文件编号", "适用文件"))
        {
            header.put("docNo", index);
        }
        else if (matches(text, "a控制点", "a质量控制点", "甲方控制点", "甲方", "pointa"))
        {
            header.put("pointA", index);
        }
        else if (matches(text, "b控制点", "b质量控制点", "乙方控制点", "乙方", "pointb"))
        {
            header.put("pointB", index);
        }
        else if (matches(text, "c控制点", "c质量控制点", "丙方控制点", "丙方", "pointc"))
        {
            header.put("pointC", index);
        }
        else if (matches(text, "操作者", "操作人", "operator"))
        {
            header.put("operator", index);
        }
        else if (matches(text, "a实施", "实施情况a", "甲方实施", "impla"))
        {
            header.put("implA", index);
        }
        else if (matches(text, "b实施", "实施情况b", "乙方实施", "implb"))
        {
            header.put("implB", index);
        }
        else if (matches(text, "c实施", "实施情况c", "丙方实施", "implc"))
        {
            header.put("implC", index);
        }
        else if (matches(text, "记录编号", "记录"))
        {
            header.put("recordNo", index);
        }
        else if (matches(text, "备注", "说明"))
        {
            header.put("remark", index);
        }
    }

    private JSONArray readRows(Sheet sheet, Map<String, Integer> header, Integer templateType)
    {
        JSONArray rows = new JSONArray();
        int startRow = header.get("_row") + 1;
        for (int i = startRow; i <= sheet.getLastRowNum(); i++)
        {
            Row sheetRow = sheet.getRow(i);
            if (sheetRow == null)
            {
                continue;
            }
            JSONObject row = buildImportRow(sheetRow, header, templateType);
            if (!isImportRowBlank(row, templateType))
            {
                rows.add(row);
            }
        }
        return rows;
    }

    private JSONObject buildImportRow(Row sheetRow, Map<String, Integer> header, Integer templateType)
    {
        JSONObject row = new JSONObject();
        for (String key : importKeys(templateType))
        {
            row.put(key, normalizeImportCell(key, readCell(sheetRow, header.get(key))));
        }
        return row;
    }

    private JSONObject buildImportRow(String[] cells, Map<String, Integer> header, Integer templateType)
    {
        JSONObject row = new JSONObject();
        for (String key : importKeys(templateType))
        {
            Integer index = header.get(key);
            row.put(key, normalizeImportCell(key,
                    index == null || index >= cells.length ? "" : cleanWordText(cells[index])));
        }
        return row;
    }

    private String[] importKeys(Integer templateType)
    {
        return Integer.valueOf(TEMPLATE_CGN).equals(templateType)
                ? new String[] { "no", "desc", "appDocNo", "appRev", "operator", "notificationPoint1", "notificationPoint2", "witnessI", "witnessII", "recordNo", "annotation" }
                : new String[] { "no", "procedure", "docNo", "docRev", "pointA", "pointB", "pointC", "operator", "implA", "implB", "implC", "recordNo", "remark" };
    }

    private boolean isImportHeaderValid(Map<String, Integer> header, Integer templateType)
    {
        return Integer.valueOf(TEMPLATE_CGN).equals(templateType) ? header.containsKey("desc") : header.containsKey("procedure");
    }

    private boolean isImportRowBlank(JSONObject row, Integer templateType)
    {
        return Integer.valueOf(TEMPLATE_CGN).equals(templateType)
                ? StringUtils.isAllBlank(row.getString("no"), row.getString("desc"), row.getString("appDocNo"),
                        row.getString("appRev"), row.getString("operator"), row.getString("notificationPoint1"),
                        row.getString("notificationPoint2"), row.getString("witnessI"), row.getString("witnessII"),
                        row.getString("recordNo"), row.getString("annotation"))
                : StringUtils.isAllBlank(row.getString("no"), row.getString("procedure"), row.getString("docNo"),
                        row.getString("docRev"), row.getString("pointA"), row.getString("pointB"),
                        row.getString("pointC"), row.getString("operator"), row.getString("implA"),
                        row.getString("implB"), row.getString("implC"), row.getString("recordNo"),
                        row.getString("remark"));
    }

    private String readCell(Row row, Integer index)
    {
        if (index == null)
        {
            return "";
        }
        Cell cell = row.getCell(index);
        return cell == null ? "" : cleanWordText(new DataFormatter().formatCellValue(cell));
    }

    private String normalizeHeader(String text)
    {
        return cleanWordText(text).replaceAll("[\\s:：/\\\\（）()\\[\\]【】]", "").toLowerCase();
    }

    private boolean matches(String text, String... aliases)
    {
        for (String alias : aliases)
        {
            String normalized = normalizeHeader(alias);
            if (text.equals(normalized) || text.contains(normalized))
            {
                return true;
            }
        }
        return false;
    }

    private String[] splitCsvLine(String line)
    {
        // 支持引号包裹和双引号转义，避免包含逗号的单元格被错误拆列。
        List<String> cells = new ArrayList<>();
        StringBuilder cell = new StringBuilder();
        boolean quoted = false;
        for (int i = 0; i < line.length(); i++)
        {
            char c = line.charAt(i);
            if (c == '"')
            {
                if (quoted && i + 1 < line.length() && line.charAt(i + 1) == '"')
                {
                    cell.append('"');
                    i++;
                }
                else
                {
                    quoted = !quoted;
                }
            }
            else if (c == ',' && !quoted)
            {
                cells.add(cleanWordText(cell.toString()));
                cell.setLength(0);
            }
            else
            {
                cell.append(c);
            }
        }
        cells.add(cleanWordText(cell.toString()));
        return cells.toArray(new String[0]);
    }

    /** 为新版独立解析正文，保留历史版本表并清除本次重新审批所需的签名事实。 */
    private String copyFormJson(SfNuclearQualityPlan old, String planNo, String planTitle)
    {
        // 复制保留业务内容但重置评审痕迹，并追加新的升版记录。
        JSONObject form = readForm(old.getFormJson());
        JSONObject data = form.getJSONObject("data");
        if (data == null)
        {
            data = new JSONObject();
            form.put("data", data);
        }
        data.put("planTitle", planTitle);
        data.put("qualityPlanNo", planNo);
        if (!Integer.valueOf(1).equals(old.getPlanScope()))
            SfNuclearQualityPlanSnapshot.COVER_SIGNATURES.forEach(data::remove);
        if (Integer.valueOf(TEMPLATE_CGN).equals(old.getTemplateType()))
        {
            data.put("internalFileNo", planNo);
            if (!Integer.valueOf(1).equals(old.getPlanScope()))
            {
                clearCoverOperator(data, COVER_DRAFTED_BY); clearCoverOperator(data, COVER_CHECKED_BY);
                clearCoverOperator(data, COVER_REVIEWED_BY); clearCoverOperator(data, COVER_APPROVED_BY);
            }
        }
        else
        {
            data.put("fileNo", planNo);
            data.put("internalNo", planNo);
        }
        form.put("review", new JSONObject());
        return JSON.toJSONString(form);
    }

    /** 准备时追加临时记录，保存时补全一次；签字不继承，但保留进入编辑页后新填的业务日期。 */
    private String upgradeFormJson(SfNuclearQualityPlan old, String revision, String reason, String operator,
            boolean preparing, boolean resetCoverDate)
    {
        JSONObject form = readForm(old.getFormJson());
        JSONObject data = formData(form);
        String rowsKey = Integer.valueOf(TEMPLATE_CGN).equals(old.getTemplateType()) ? "modRows" : "revisionRows";
        JSONArray rows = form.getJSONArray(rowsKey);
        if (rows == null) { rows = new JSONArray(); form.put(rowsKey, rows); }
        JSONObject row = new JSONObject();
        // 不信任客户端携带的操作人、时间；保留用户填写的更改内容、章节及备注。
        if (!preparing)
        {
            for (int i = rows.size() - 1; i >= 0; i--)
            {
                JSONObject candidate = rows.getJSONObject(i);
                if (candidate != null && "pending-upgrade".equals(candidate.getString("id")))
                {
                    row = candidate;
                    rows.remove(i);
                }
            }
        }
        row.put("id", preparing ? "pending-upgrade" : java.util.UUID.randomUUID().toString());
        row.put("rev", revision);
        row.put("date", preparing ? "" : DateUtils.parseDateToStr("yyyy-MM-dd", DateUtils.getNowDate()));
        row.put("person", operator);
        row.putIfAbsent("content", "");
        row.put("reason", reason);
        if (Integer.valueOf(TEMPLATE_CGN).equals(old.getTemplateType()))
        {
            data.put("qualityPlanRev", revision);
            data.put("coverRev", revision);
            if (resetCoverDate) data.remove("coverDate");
            if (!Integer.valueOf(1).equals(old.getPlanScope()))
            {
                clearCoverOperator(data, COVER_DRAFTED_BY); clearCoverOperator(data, COVER_CHECKED_BY);
                clearCoverOperator(data, COVER_REVIEWED_BY); clearCoverOperator(data, COVER_APPROVED_BY);
            }
            if (StringUtils.isBlank(row.getString("scope")))
                row.put("scope", preparing ? "" : "升版原因：" + reason + "；更改人：" + operator);
            row.putIfAbsent("section", "");
            row.putIfAbsent("page", "");
        }
        else
        {
            data.put("rev", revision);
            row.putIfAbsent("remark", "");
        }
        rows.add(row);
        form.put("review", new JSONObject());
        if (!Integer.valueOf(1).equals(old.getPlanScope()))
            SfNuclearQualityPlanSnapshot.COVER_SIGNATURES.forEach(data::remove);
        return JSON.toJSONString(form);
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

    /**
     * 评审签字事实由流程提交动作回填，避免前端在提交前伪造审核人、批准人或会签人。
     */
    private void recordReviewOperator(SfNuclearQualityPlan plan, JSONObject form, String personKey, String dateKey,
            Long userId, String operatorDisplayName, String operName)
    {
        JSONObject review = review(form);
        review.put(personKey + "Id", userId);
        review.put(personKey, first(operatorDisplayName, operName, userId == null ? null : String.valueOf(userId)));
        review.put(dateKey, DateUtils.parseDateToStr("yyyy-MM-dd HH:mm:ss", DateUtils.getNowDate()));
        plan.setFormJson(JSON.toJSONString(form));
    }

    private void clearCoverOperator(JSONObject data, String nameKey)
    {
        data.remove(nameKey);
        data.remove(nameKey + "Id");
    }

    private void refreshWorkflowSignatures(SfNuclearQualityPlan plan)
    {
        refreshWorkflowSignatures(plan, false);
    }

    /** 中核反向动作清除目标及后续导入身份；普通推进仅覆盖已经产生真实办理事实的节点。 */
    private void refreshWorkflowSignatures(SfNuclearQualityPlan plan, boolean reversal)
    {
        SysWorkflowInstance instance = requireWorkflowInstance(plan);
        var facts = NuclearQualityPlanWorkflowSignatures.resolve(instance,
                        workflowInstanceService.selectWorkflowTaskHistory(instance.getInstanceId()),
                        workflowInstanceService.selectWorkflowLogsByInstanceId(instance.getInstanceId()));
        String before = plan.getFormJson();
        String after = NuclearQualityPlanWorkflowSignatures.persistForm(before, facts, id -> signatureUserMapper.selectUserById(id));
        if (Integer.valueOf(TEMPLATE_CNNC).equals(plan.getTemplateType()))
        {
            JSONObject previous = formData(readForm(before)).getJSONObject(NuclearQualityPlanWorkflowSignatures.RECORDS);
            JSONObject form = readForm(after);
            JSONObject data = formData(form);
            JSONObject records = data.getJSONObject(NuclearQualityPlanWorkflowSignatures.RECORDS);
            JSONArray nodes = readNodes(instance.getConfigSnapshot());
            int target = instance.getCurrentNodeIndex() == null ? 0 : instance.getCurrentNodeIndex();
            for (int i = 0; i < nodes.size(); i++)
            {
                String code = nodes.getJSONObject(i).getString("nodeCode");
                JSONArray old = previous == null ? null : previous.getJSONArray(code);
                if (!facts.containsKey(code) && (!reversal || i < target)
                        && com.liangyu.system.utils.CnncImportedSignatures.isImported(old)) records.put(code, old);
            }
            com.liangyu.system.utils.CnncImportedSignatures.display(data);
            after = form.toJSONString();
        }
        plan.setFormJson(after);
    }

    private void applyWorkflow(SfNuclearQualityPlan plan, SysWorkflowInstance instance)
    {
        // 通用流程节点序号是业务阶段唯一来源，避免页面自行推进状态。
        plan.setWorkflowInstanceId(instance.getInstanceId());
        int index = instance.getCurrentNodeIndex() == null ? 0 : instance.getCurrentNodeIndex();
        int stage = index + 1;
        plan.setStage(stage);
        if (Integer.valueOf(1).equals(instance.getInstanceStatus()))
        {
            plan.setStatus(STATUS_COMPLETED);
        }
        else if (index <= 0)
        {
            plan.setStatus(STATUS_DRAFT);
        }
        else if (stage <= STAGE_PROCESS_PREPARATION)
        {
            plan.setStatus(STATUS_EDITING);
        }
        else
        {
            plan.setStatus(STATUS_APPROVING);
        }
    }

    private Long requireInstanceId(SfNuclearQualityPlan plan)
    {
        if (plan.getWorkflowInstanceId() == null)
        {
            throw new ServiceException("流程实例不存在，请重新分发");
        }
        return plan.getWorkflowInstanceId();
    }

    private SysWorkflowInstance requireWorkflowInstance(SfNuclearQualityPlan plan)
    {
        SysWorkflowInstance instance = workflowInstanceService.selectWorkflowInstanceById(requireInstanceId(plan));
        if (instance == null)
        {
            throw new ServiceException("流程实例不存在，请重新分发");
        }
        return instance;
    }

    private SfNuclearQualityPlan requireExisting(Long planId)
    {
        if (planId == null)
        {
            throw new ServiceException("质量计划ID不能为空");
        }
        SfNuclearQualityPlan plan = planMapper.selectNuclearQualityPlanById(planId);
        if (plan == null)
        {
            throw new ServiceException("质量计划不存在");
        }
        assertScope(plan);
        return NuclearQualityPlanRevision.apply(plan);
    }

    private SfNuclearQualityPlan requireLockedExisting(Long planId)
    {
        if (planId == null)
        {
            throw new ServiceException("核电质量计划ID不能为空");
        }
        SfNuclearQualityPlan plan = planMapper.selectNuclearQualityPlanByIdForUpdate(planId);
        if (plan == null)
        {
            throw new ServiceException("核电质量计划不存在");
        }
        assertScope(plan);
        return NuclearQualityPlanRevision.apply(plan);
    }

    /** 历史标记仅表示已有后继；只锁定无运行实例的旧版，原实例的办理仍走节点权限。 */
    private boolean isHistoricalReadOnly(SfNuclearQualityPlan plan)
    {
        if (!plan.getHistorical()) return false;
        if (plan.getWorkflowInstanceId() == null || isFinished(plan)) return true;
        SysWorkflowInstance instance = workflowInstanceService.selectWorkflowInstanceById(plan.getWorkflowInstanceId());
        return instance == null
                || !Integer.valueOf(WorkflowInstanceStatus.RUNNING.getCode()).equals(instance.getInstanceStatus());
    }

    /** 禁止从旧草稿或已结束旧版发起/恢复流程；运行中的旧流程保留原有写入权限。 */
    private void requireEditableVersion(SfNuclearQualityPlan plan)
    {
        if (isHistoricalReadOnly(plan))
            throw new ServiceException("历史版本仅允许继续运行中的原流程，不能修改或新建流程");
    }

    private void requireExpectedStage(SfNuclearQualityPlan current, SfNuclearQualityPlan incoming)
    {
        // 前端携带的阶段必须与锁定记录一致，用于阻止旧页面覆盖已推进流程。
        if (incoming != null && incoming.getStage() != null
                && !incoming.getStage().equals(current.getStage()))
        {
            throw new ServiceException("当前任务已办理或节点已流转，请刷新后重试");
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

    private JSONArray workflowNodes(JSONArray nodes)
    {
        JSONArray values = new JSONArray();
        for (int i = 0; i < nodes.size(); i++)
        {
            JSONObject source = nodes.getJSONObject(i);
            JSONObject node = new JSONObject();
            String nodeCode = trim(source.getString("nodeCode")).toUpperCase();
            node.put("nodeCode", nodeCode);
            node.put("name", trim(source.getString("name")));
            node.put("type", source.get("type"));
            node.put("role", trim(source.getString("role")));
            node.put("submitButtonText", trim(source.getString("submitButtonText")));
            node.put("stage", i + 1);
            node.put("sectionKeys", source.get("sectionKeys"));
            node.put("actions", source.get("actions"));
            node.put("allowReject", WorkflowNodeActions.canReject(nodes, i));
            node.put("rollbackRule", source.get("rollbackRule"));
            node.put("signMode", source.get("signMode"));
            applyReviewNodeMetadata(node, nodeCode);
            values.add(node);
        }
        return values;
    }

    private void applyReviewNodeMetadata(JSONObject node, String nodeCode)
    {
        // 旧快照没有页面字段映射，响应层按冻结节点编码补齐，避免前端重新定义业务节点。
        if (NODE_PROCESS_INTERNAL_REVIEW.equals(nodeCode))
        {
            putReviewNodeMetadata(node, "review", "checkedOpinion", "checkedBy", "checkedAt",
                    "审核记录", "我的审核", "审核意见", "审核人", "审核日期", "已审核", "待审核");
        }
        else if (NODE_PROCESS_INTERNAL_APPROVAL.equals(nodeCode))
        {
            putReviewNodeMetadata(node, "approval", "approvedOpinion", "approvedBy", "approvedAt",
                    "批准记录", "我的批准", "批准意见", "批准人", "批准日期", "已批准", "待批准");
            node.put("note", "审核与批准信息填写后方可提交质控会签。");
        }
        else if (NODE_QUALITY_COUNTERSIGN.equals(nodeCode))
        {
            putReviewNodeMetadata(node, "quality", "qcOpinion", "qcBy", "qcAt",
                    "会签记录", "我的会签", "会签意见", "会签人", "会签日期", "已会签", "待会签");
        }
    }

    private void putReviewNodeMetadata(JSONObject node, String reviewKey, String opinionKey, String personKey,
            String dateKey, String recordTitle, String myTitle, String opinionLabel, String personLabel,
            String dateLabel, String completeStatus, String pendingStatus)
    {
        node.put("reviewKey", reviewKey);
        node.put("opinionKey", opinionKey);
        node.put("personKey", personKey);
        node.put("dateKey", dateKey);
        node.put("recordTitle", recordTitle);
        node.put("myTitle", myTitle);
        node.put("opinionLabel", opinionLabel);
        node.put("personLabel", personLabel);
        node.put("dateLabel", dateLabel);
        node.put("completeStatus", completeStatus);
        node.put("pendingStatus", pendingStatus);
    }

    private JSONArray stageOptions(JSONArray nodes)
    {
        // 阶段展示名只从当前启用流程节点派生，避免前后端各维护一份节点文案。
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

    private boolean isFinished(SfNuclearQualityPlan plan)
    {
        // 实例存在时不按旧模板的节点数量推断完成，允许配置增加新的办理节点。
        return plan != null && (Integer.valueOf(STATUS_COMPLETED).equals(plan.getStatus())
                || Integer.valueOf(STATUS_CLOSED).equals(plan.getStatus())
                || Integer.valueOf(STATUS_TERMINATED).equals(plan.getStatus())
                || (plan.getWorkflowInstanceId() == null && plan.getStage() != null && plan.getStage() >= STAGE_COMPLETED));
    }


    private void assertScope(SfNuclearQualityPlan plan)
    {
        int scope = plan.getPlanScope() == null ? 0 : plan.getPlanScope();
        if (scope != SupplierBusinessScope.scope()) throw new ServiceException("质量计划不属于当前业务范围");
    }

    private void validateSupplierRegistration(SfNuclearQualityPlan plan)
    {
        validateProjectAndPlanNo(plan);
        if (StringUtils.isBlank(plan.getRevision())) throw new ServiceException("请填写版本号");
        JSONObject form = readForm(plan.getFormJson());
        JSONArray rows = form.getJSONArray(Integer.valueOf(TEMPLATE_CGN).equals(plan.getTemplateType()) ? "processRows" : "qualityRows");
        if (rows == null || rows.isEmpty() || rows.stream().allMatch(value -> "section".equals(((JSONObject) value).getString("rowType"))))
            throw new ServiceException("请至少填写一条工序/质量控制点");
        JSONObject data = formData(form);
        String count = data.getString("participantCount");
        if (count != null && !List.of("2", "3", "4").contains(count)) throw new ServiceException("参与方数量必须为2至4方");
        for (String key : List.of("participant1", "participant2", "participant3", "participant4", "participantA", "participantB", "participantC", "participantD", "draftedBy", "checkedBy", "reviewedBy", "approvedBy"))
            if (data.getString(key) != null && data.getString(key).length() > 500) throw new ServiceException("参与方及签字信息不能超过500个字符");
    }

    private void checkBody(SfNuclearQualityPlan plan)
    {
        if (plan == null)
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

    /** 在业务保存与流程推进之间追加差异；外层事务失败时业务和审计一起回滚，日志归属原节点。 */
    private void recordFormChange(JSONObject before, SfNuclearQualityPlan current, Long userId, String operName, String source)
    {
        if (current.getWorkflowInstanceId() == null) return;
        workflowInstanceService.recordFormSave(current.getWorkflowInstanceId(), userId, operName, source,
                WorkflowBusinessFormAudit.diff(BusinessFormKey.NUCLEAR_QUALITY_PLAN, before, WorkflowBusinessFormAudit.capture(current)));
    }
}
