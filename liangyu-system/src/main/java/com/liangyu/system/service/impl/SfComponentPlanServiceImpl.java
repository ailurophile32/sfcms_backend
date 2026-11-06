package com.liangyu.system.service.impl;

import com.liangyu.system.mapper.SysUserMapper;

import java.io.IOException;
import java.io.UnsupportedEncodingException;
import java.time.YearMonth;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.Date;
import java.util.HashMap;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.LinkedHashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;
import jakarta.servlet.http.HttpServletResponse;
import org.apache.commons.lang3.StringUtils;
import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.CellType;
import org.apache.poi.ss.usermodel.DataFormatter;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.multipart.MultipartFile;
import com.liangyu.common.constant.HttpStatus;
import com.liangyu.common.exception.ServiceException;
import com.liangyu.common.exception.UtilException;
import com.liangyu.common.utils.DateUtils;
import com.liangyu.common.utils.file.FileUtils;
import com.liangyu.common.utils.poi.ExcelImportErrorFileUtils;
import com.liangyu.common.utils.poi.ExcelImportErrorFileUtils.ErrorDetail;
import com.liangyu.common.utils.poi.ExcelImportErrorFileUtils.ErrorMark;
import com.liangyu.common.utils.poi.ExcelImportErrorFileUtils.ImportSummary;
import com.liangyu.common.utils.poi.CurrentViewExcelExporter;
import com.liangyu.common.utils.poi.ExcelUtil;
import com.liangyu.common.utils.text.BusinessTextNormalizer;
import com.liangyu.system.domain.SfComponentPlan;
import com.liangyu.system.domain.SfComponentPlanDetail;
import com.liangyu.system.domain.SfDictData;
import com.liangyu.system.domain.vo.CurrentViewExportScope;
import com.liangyu.system.domain.vo.ExportViewColumn;
import com.liangyu.system.domain.vo.SfComponentPlanCurrentViewExportRequest;
import com.liangyu.system.domain.vo.SfComponentPlanExportRequest;
import com.liangyu.system.domain.vo.SfComponentPlanExportVo;
import com.liangyu.system.mapper.SfComponentPlanMapper;
import com.liangyu.system.service.ISfComponentPlanService;
import com.liangyu.system.service.ISfDictDataService;
import com.liangyu.system.utils.SfImportDictResolver;

/**
 * 部套件计划 Service 实现。
 *
 * 功能职责：实现部套件月计划查询、备注维护、明细维护、Excel 导入和统计同步。
 * 输入：页面表单、查询条件、Excel 文件和当前操作人。
 * 输出：计划台账、工序明细、导入反馈或数据库影响行数。
 * 约束：所有明细变更必须在同一事务内刷新月计划统计，工区必须来自业务字典。
 *
 * @author codex
 */
@Service
public class SfComponentPlanServiceImpl implements ISfComponentPlanService
{
    @org.springframework.beans.factory.annotation.Autowired
    private com.liangyu.system.service.impl.SfImportTemplateService importTemplateService;

    /** 导入模板版本，模板表头或结构变化时提升，文件名随之变为 {业务名}导入模板_v{版本}.xlsx。 */
    private static final int IMPORT_TEMPLATE_VERSION = 2;

    private static final String SHEET_NAME = "部套件计划";

    private static final String WORK_AREA_DICT = "work_area";

    private static final String PLAN_PROCESS_DICT = "plan_process";

    private static final String PLAN_MONTH_API_FORMAT = "yyyy-MM";

    private static final String PLAN_MONTH_PICKER_FORMAT = "YYYY-MM";

    private static final String PLAN_MONTH_DISPLAY_FORMAT = "YYYY年MM月";

    private static final DateTimeFormatter PLAN_MONTH_FORMATTER = DateTimeFormatter.ofPattern("uuuu-MM");

    private static final DateTimeFormatter PLAN_MONTH_EXPORT_FORMATTER = DateTimeFormatter.ofPattern("uuuu年MM月");

    private static final int MAX_ERROR_ROWS = 50;

    private static final Map<String, List<String>> IMPORT_HEADERS = createImportHeaders();

    // 原始部套件表没有产品类型；产品类型和参考图号均可整列省略。
    private static final Set<String> REQUIRED_IMPORT_FIELDS = IMPORT_HEADERS.keySet().stream()
        .filter(field -> !"refDrawingNo".equals(field) && !"productType".equals(field)).collect(Collectors.toSet());

    private static final Map<String, String> IMPORT_HEADER_COMMENTS = createImportHeaderComments();

    @Autowired
    private com.liangyu.system.mapper.SfPlanImportSyncMapper planImportSyncMapper;

    @Autowired
    private CurrentViewExportColumnTitleResolver currentViewExportColumnTitleResolver;

    @Autowired
    private SysUserMapper auditUserMapper;

    @Autowired
    private SfComponentPlanMapper componentPlanMapper;

    @Autowired
    private ISfDictDataService dictDataService;

    @Autowired
    private PlatformTransactionManager transactionManager;

    /**
     * 查询部套件计划元数据。
     *
     * @return 年月格式、Excel schema 和字典类型
     */
    @Override
    public Map<String, Object> selectComponentPlanMeta()
    {
        Map<String, Object> planMonthFormat = new LinkedHashMap<>();
        planMonthFormat.put("api", PLAN_MONTH_API_FORMAT);
        planMonthFormat.put("picker", PLAN_MONTH_PICKER_FORMAT);
        planMonthFormat.put("display", PLAN_MONTH_DISPLAY_FORMAT);

        Map<String, Object> excel = new LinkedHashMap<>();
        excel.put("sheetName", SHEET_NAME);
        excel.put("headers", buildHeaderMeta());

        Map<String, Object> meta = new LinkedHashMap<>();
        meta.put("planMonthFormat", planMonthFormat);
        meta.put("excel", excel);
        meta.put("dictTypes", Map.of("workArea", WORK_AREA_DICT));
        return meta;
    }

    /**
     * 构造部套件计划导入字段及标准表头。
     *
     * @return 有序导入表头映射
     */
    private static Map<String, List<String>> createImportHeaders()
    {
        Map<String, List<String>> headers = new LinkedHashMap<>();
        headers.put("jobNo", List.of("项目工号", "工号"));
        headers.put("productType", List.of("产品类型"));
        headers.put("refDrawingNo", List.of("参考图号", "图号"));
        headers.put("componentName", List.of("部件名称", "部件", "名称"));
        headers.put("processName", List.of("工序名称", "工序简述", "工序", "作业计划工序"));
        headers.put("startDate", List.of("开工日期"));
        headers.put("finishDate", List.of("完工日期"));
        headers.put("workArea", List.of("工区", "生产工区"));
        return headers;
    }

    /**
     * 将后端导入表头契约转换为前端可消费的元数据。
     *
     * @return 有序表头元数据
     */
    private static Map<String, String> createImportHeaderComments()
    {
        Map<String, String> comments = new LinkedHashMap<>();
        comments.put("jobNo", "必填，填写部套件计划对应工号。");
        comments.put("productType", "选填；原表无需该列，系统按工号从监造协议补齐产品类型。");
        comments.put("refDrawingNo", "选填，填写部套件对应参考图号，最长100个字符；可留空或省略该列。");
        comments.put("componentName", "必填，填写部件名称。");
        comments.put("processName", "必填，仅可填写系统维护的作业计划工序。");
        comments.put("startDate", "必填，填写日期格式 yyyy-MM-dd。");
        comments.put("finishDate", "必填，填写日期格式 yyyy-MM-dd，且不能早于开工日期。");
        comments.put("workArea", "必填，仅可填写系统维护的工区。");
        return comments;
    }

    private List<Map<String, Object>> buildHeaderMeta()
    {
        List<Map<String, Object>> headers = new ArrayList<>();
        for (Map.Entry<String, List<String>> entry : IMPORT_HEADERS.entrySet())
        {
            Map<String, Object> header = new LinkedHashMap<>();
            header.put("field", entry.getKey());
            header.put("label", entry.getValue().get(0));
            header.put("aliases", entry.getValue());
            header.put("required", REQUIRED_IMPORT_FIELDS.contains(entry.getKey()));
            header.put("comment", IMPORT_HEADER_COMMENTS.get(entry.getKey()));
            headers.add(header);
        }
        return headers;
    }

    /**
     * 提取模板下载及文件校验使用的标准表头名称。
     *
     * @return 标准表头名称列表
     */
    private List<String> standardHeaderLabels()
    {
        return IMPORT_HEADERS.values().stream()
            .map(aliases -> aliases.get(0))
            .collect(java.util.stream.Collectors.toList());
    }

    @Override
    public List<SfComponentPlan> selectComponentPlanList(SfComponentPlan plan)
    {
        return componentPlanMapper.selectComponentPlanList(plan);
    }

    @Override
    public SfComponentPlan selectComponentPlanById(Long planId)
    {
        return componentPlanMapper.selectComponentPlanById(planId);
    }

    @Override
    public int updateComponentPlan(SfComponentPlan plan)
    {
        if (plan == null || plan.getPlanId() == null)
        {
            throw new ServiceException("计划ID不能为空");
        }
        SfComponentPlan oldPlan = componentPlanMapper.selectComponentPlanById(plan.getPlanId());
        if (oldPlan == null)
        {
            throw new ServiceException("部套件计划不存在");
        }
        SfComponentPlan updatePlan = new SfComponentPlan();
        updatePlan.setPlanId(plan.getPlanId());
        updatePlan.setRemark(plan.getRemark());
        updatePlan.setUpdateBy(plan.getUpdateBy());
        return componentPlanMapper.updateComponentPlan(updatePlan);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public int deleteComponentPlanByIds(Long[] planIds, String operName)
    {
        if (planIds == null || planIds.length == 0)
        {
            throw new ServiceException("请选择要删除的部套件计划");
        }
        for (Long planId : planIds)
        {
            assertPlanNotReferenced(planId);
        }
        componentPlanMapper.softDeleteComponentPlanDetailByPlanIds(planIds, operName);
        return componentPlanMapper.softDeleteComponentPlanByIds(planIds, operName);
    }

    @Override
    public List<SfComponentPlanDetail> selectComponentPlanDetailList(SfComponentPlanDetail detail)
    {
        return componentPlanMapper.selectComponentPlanDetailList(detail);
    }

    /**
     * 合并导出当前筛选范围或所选月度计划的工序明细。
     *
     * 输入：导出范围、筛选与排序条件。
     * 输出：一个包含计划归属列和工序明细的 Excel 工作表。
     * 约束：显式选择按请求顺序导出；全部导出仅采用白名单排序字段，避免用户输入进入 SQL。
     */
    @Override
    public void exportComponentPlan(HttpServletResponse response, SfComponentPlanExportRequest request)
    {
        if (request == null)
        {
            throw new ServiceException("导出参数不能为空");
        }

        List<SfComponentPlan> plans = resolveExportPlans(request);
        if (plans.isEmpty())
        {
            throw new ServiceException(Boolean.TRUE.equals(request.getAll())
                ? "当前筛选条件下没有可导出的部套件计划" : "请选择要导出的部套件计划");
        }

        Map<String, String> workAreaLabels = dictDataService.selectDictDataByDictType(WORK_AREA_DICT).stream()
            .collect(Collectors.toMap(SfDictData::getDictValue, SfDictData::getDictLabel, (left, right) -> left));
        List<SfComponentPlanExportVo> rows = buildExportRows(plans, workAreaLabels);
        try
        {
            FileUtils.setAttachmentResponseHeader(response, "部套件计划明细.xlsx");
        }
        catch (UnsupportedEncodingException e)
        {
            throw new ServiceException("部套件计划导出文件名编码失败");
        }
        new ExcelUtil<>(SfComponentPlanExportVo.class).exportExcel(response, rows, "部套件计划明细");
    }

    private List<SfComponentPlan> resolveExportPlans(SfComponentPlanExportRequest request)
    {
        if (Boolean.TRUE.equals(request.getAll()))
        {
            SfComponentPlan query = new SfComponentPlan();
            query.setPlanMonth(StringUtils.trimToNull(request.getPlanMonth()));
            query.setSourceFileName(StringUtils.trimToNull(request.getSourceFileName()));
            query.setRemark(StringUtils.trimToNull(request.getRemark()));
            query.setFilter(StringUtils.trimToNull(request.getFilter()));
            List<SfComponentPlan> plans = new ArrayList<>(componentPlanMapper.selectComponentPlanList(query));
            plans.sort(exportPlanComparator(request.getOrderByColumn(), request.getIsAsc()));
            return plans;
        }

        List<Long> planIds = new ArrayList<>();
        if (request.getPlanId() != null)
        {
            planIds.addAll(normalizeSelectedIds(List.of(request.getPlanId()), "部套件计划"));
        }
        if (request.getPlanIds() != null && request.getPlanIds().length > 0)
        {
            List<Long> multiplePlanIds = new ArrayList<>();
            for (Long planId : request.getPlanIds())
            {
                multiplePlanIds.add(planId);
            }
            for (Long planId : normalizeSelectedIds(multiplePlanIds, "部套件计划"))
            {
                if (!planIds.contains(planId))
                {
                    planIds.add(planId);
                }
            }
        }
        if (planIds.isEmpty())
        {
            throw badRequest("请选择要导出的部套件计划");
        }

        List<SfComponentPlan> plans = new ArrayList<>();
        for (Long planId : planIds)
        {
            SfComponentPlan plan = componentPlanMapper.selectComponentPlanById(planId);
            if (plan == null)
            {
                throw badRequest("部套件计划ID " + planId + " 不存在或已失效");
            }
            plans.add(plan);
        }
        return plans;
    }

    private Comparator<SfComponentPlan> exportPlanComparator(String orderByColumn, String isAsc)
    {
        Comparator<SfComponentPlan> comparator = switch (StringUtils.trimToEmpty(orderByColumn))
        {
            case "planId" -> Comparator.comparing(SfComponentPlan::getPlanId,
                Comparator.nullsLast(Comparator.naturalOrder()));
            case "planMonth" -> Comparator.comparing(SfComponentPlan::getPlanMonth,
                Comparator.nullsLast(String::compareTo));
            case "sourceFileName" -> Comparator.comparing(SfComponentPlan::getSourceFileName,
                Comparator.nullsLast(String::compareTo));
            case "detailCount" -> Comparator.comparing(SfComponentPlan::getDetailCount,
                Comparator.nullsLast(Comparator.naturalOrder()));
            case "jobNoCount" -> Comparator.comparing(SfComponentPlan::getJobNoCount,
                Comparator.nullsLast(Comparator.naturalOrder()));
            case "updateTime" -> Comparator.comparing(SfComponentPlan::getUpdateTime,
                Comparator.nullsLast(Comparator.naturalOrder()));
            default -> Comparator.comparing(SfComponentPlan::getPlanMonth,
                Comparator.nullsLast(String::compareTo));
        };
        comparator = comparator.thenComparing(SfComponentPlan::getPlanId,
            Comparator.nullsLast(Comparator.naturalOrder()));
        return "ascending".equalsIgnoreCase(isAsc) || "asc".equalsIgnoreCase(isAsc)
            ? comparator : comparator.reversed();
    }

    private List<SfComponentPlanExportVo> buildExportRows(List<SfComponentPlan> plans,
        Map<String, String> workAreaLabels)
    {
        List<SfComponentPlanExportVo> rows = new ArrayList<>();
        for (SfComponentPlan plan : plans)
        {
            SfComponentPlanDetail query = new SfComponentPlanDetail();
            query.setPlanId(plan.getPlanId());
            for (SfComponentPlanDetail detail : componentPlanMapper.selectComponentPlanDetailList(query))
            {
                SfComponentPlanExportVo row = new SfComponentPlanExportVo();
                row.setPlanId(plan.getPlanId());
                row.setPlanMonth(plan.getPlanMonth());
                row.setJobNo(detail.getJobNo());
                row.setProductType(detail.getProductType());
                row.setRefDrawingNo(detail.getRefDrawingNo());
                row.setComponentName(detail.getComponentName());
                row.setProcessName(detail.getProcessName());
                row.setStartDate(detail.getStartDate());
                row.setFinishDate(detail.getFinishDate());
                row.setWorkArea(workAreaLabels.getOrDefault(detail.getWorkArea(), detail.getWorkArea()));
                rows.add(row);
            }
        }
        return rows;
    }

    /**
     * 按当前用户提交的受控列表视图导出部套件计划主表或工序明细。
     *
     * @param response HTTP 响应
     * @param request 当前视图、范围、筛选和排序参数
     */
    @Override
    public void exportCurrentView(HttpServletResponse response, SfComponentPlanCurrentViewExportRequest request)
    {
        validateCurrentViewRequest(request);
        String tableName = request.getView().getTableName();
        if ("plan-component-plan".equals(tableName))
        {
            List<CurrentViewExcelExporter.Column<SfComponentPlan>> columns = resolveCurrentViewColumns(
                request.getView().getColumns(), mainCurrentViewRegistry());
            columns = currentViewExportColumnTitleResolver.resolve(
                request.getView().getTableName(), columns);
            List<SfComponentPlan> rows = resolveCurrentViewPlans(request);
            if (rows.isEmpty())
            {
                throw badRequest(CurrentViewExportScope.ALL.equals(request.getScope())
                    ? "当前筛选条件下没有可导出的部套件计划" : "请选择要导出的部套件计划");
            }
            CurrentViewExcelExporter.export(response, rows, columns, "部套件计划当前列表", "部套件计划当前列表.xlsx");
            return;
        }

        Map<String, String> workAreaLabels = dictDataService.selectDictDataByDictType(WORK_AREA_DICT).stream()
            .collect(Collectors.toMap(SfDictData::getDictValue, SfDictData::getDictLabel,
                (left, right) -> left, LinkedHashMap::new));
        List<CurrentViewExcelExporter.Column<SfComponentPlanDetail>> columns = resolveCurrentViewColumns(
            request.getView().getColumns(), detailCurrentViewRegistry(workAreaLabels));
        columns = currentViewExportColumnTitleResolver.resolve(
            request.getView().getTableName(), columns);
        List<SfComponentPlanDetail> rows = resolveCurrentViewDetails(request);
        if (rows.isEmpty())
        {
            throw badRequest(CurrentViewExportScope.ALL.equals(request.getScope())
                ? "当前筛选条件下没有可导出的部套件计划明细" : "请选择要导出的部套件计划明细");
        }
        CurrentViewExcelExporter.export(response, rows, columns, "部套件计划当前明细", "部套件计划当前明细.xlsx");
    }

    private void validateCurrentViewRequest(SfComponentPlanCurrentViewExportRequest request)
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
        String tableName = request.getView().getTableName();
        if (!"plan-component-plan".equals(tableName)
            && !"plan-component-plan-detail".equals(tableName))
        {
            throw badRequest("当前接口不支持表格标识：" + tableName);
        }
        if (request.getView().getColumns() == null || request.getView().getColumns().isEmpty())
        {
            throw badRequest("当前视图至少保留一个可导出业务列");
        }
    }

    private List<SfComponentPlan> resolveCurrentViewPlans(SfComponentPlanCurrentViewExportRequest request)
    {
        if (CurrentViewExportScope.SELECTED.equals(request.getScope()))
        {
            List<Long> planIds = normalizeSelectedIds(request.getPlanIds(), "部套件计划");
            SfComponentPlan query = new SfComponentPlan();
            query.getParams().put("exportPlanIds", planIds);
            Map<Long, SfComponentPlan> plansById = new LinkedHashMap<>();
            for (SfComponentPlan plan : componentPlanMapper.selectComponentPlanList(query))
            {
                plansById.put(plan.getPlanId(), plan);
            }
            List<SfComponentPlan> plans = new ArrayList<>();
            for (Long planId : planIds)
            {
                SfComponentPlan plan = plansById.get(planId);
                if (plan == null)
                {
                    throw badRequest("部套件计划ID " + planId + " 不存在或已失效");
                }
                plans.add(plan);
            }
            if (StringUtils.isNotBlank(request.getOrderByColumn()))
            {
                plans.sort(currentViewPlanComparator(request.getOrderByColumn(), request.getIsAsc()));
            }
            return plans;
        }

        SfComponentPlan query = new SfComponentPlan();
        query.setPlanMonth(StringUtils.trimToNull(request.getPlanMonth()));
        query.setSourceFileName(StringUtils.trimToNull(request.getSourceFileName()));
        query.setRemark(StringUtils.trimToNull(request.getRemark()));
        query.setFilter(StringUtils.trimToNull(request.getFilter()));
        List<SfComponentPlan> plans = new ArrayList<>(componentPlanMapper.selectComponentPlanList(query));
        if (StringUtils.isNotBlank(request.getOrderByColumn()))
        {
            plans.sort(currentViewPlanComparator(request.getOrderByColumn(), request.getIsAsc()));
        }
        return plans;
    }

    private List<SfComponentPlanDetail> resolveCurrentViewDetails(SfComponentPlanCurrentViewExportRequest request)
    {
        Long planId = request.getPlanId();
        if (planId == null || planId <= 0 || componentPlanMapper.selectComponentPlanById(planId) == null)
        {
            throw badRequest("部套件计划不存在或已失效");
        }
        if (CurrentViewExportScope.SELECTED.equals(request.getScope()))
        {
            List<Long> detailIds = normalizeSelectedIds(request.getDetailIds(), "部套件计划明细");
            SfComponentPlanDetail query = new SfComponentPlanDetail();
            query.getParams().put("exportDetailIds", detailIds);
            // 所选导出复用列表 SQL 排序，避免勾选顺序覆盖默认日期顺序。
            com.liangyu.system.utils.PlanDetailFilters.order(
                request.getOrderByColumn(), request.getIsAsc(), query.getParams(), false);
            Map<Long, SfComponentPlanDetail> detailsById = new LinkedHashMap<>();
            for (SfComponentPlanDetail detail : componentPlanMapper.selectComponentPlanDetailList(query))
            {
                detailsById.put(detail.getDetailId(), detail);
            }
            for (Long detailId : detailIds)
            {
                SfComponentPlanDetail detail = detailsById.get(detailId);
                if (detail == null)
                {
                    throw badRequest("部套件计划明细ID " + detailId + " 不存在或已失效");
                }
                if (!Objects.equals(planId, detail.getPlanId()))
                {
                    throw badRequest("部套件计划明细ID " + detailId + " 不属于当前部套件计划");
                }
            }
            return new ArrayList<>(detailsById.values());
        }

        SfComponentPlanDetail query = new SfComponentPlanDetail();
        query.setPlanId(planId);
        query.setJobNo(StringUtils.trimToNull(request.getJobNo()));
        query.setProductType(StringUtils.trimToNull(request.getProductType()));
        query.setRefDrawingNo(StringUtils.trimToNull(request.getRefDrawingNo()));
        query.setComponentName(StringUtils.trimToNull(request.getComponentName()));
        query.setProcessName(StringUtils.trimToNull(request.getProcessName()));
        query.setWorkArea(StringUtils.trimToNull(request.getWorkArea()));
        query.setFilter(StringUtils.trimToNull(request.getFilter()));
        com.liangyu.system.utils.PlanDetailFilters.apply(request.getColumnFilters(), query.getParams(), false, null);
        com.liangyu.system.utils.PlanDetailFilters.order(request.getOrderByColumn(), request.getIsAsc(), query.getParams(), false);
        List<SfComponentPlanDetail> details = new ArrayList<>(componentPlanMapper.selectComponentPlanDetailList(query));
        return details;
    }

    private List<Long> normalizeSelectedIds(List<Long> ids, String businessName)
    {
        if (ids == null || ids.isEmpty())
        {
            throw badRequest("请选择要导出的" + businessName);
        }
        LinkedHashSet<Long> normalized = new LinkedHashSet<>();
        for (Long id : ids)
        {
            if (id == null || id <= 0)
            {
                throw badRequest(businessName + "ID必须为正整数");
            }
            if (!normalized.add(id))
            {
                throw badRequest(businessName + "ID存在重复值：" + id);
            }
        }
        return new ArrayList<>(normalized);
    }

    private Map<String, CurrentViewExcelExporter.Column<SfComponentPlan>> mainCurrentViewRegistry()
    {
        Map<String, CurrentViewExcelExporter.Column<SfComponentPlan>> registry = new LinkedHashMap<>();
        registry.put("planMonth", registeredColumn("planMonth", "计划年月", 150,
            plan -> formatPlanMonth(plan.getPlanMonth())));
        registry.put("detailCount", registeredColumn("detailCount", "明细条数", 120,
            SfComponentPlan::getDetailCount));
        registry.put("jobNoCount", registeredColumn("jobNoCount", "工号数", 120,
            SfComponentPlan::getJobNoCount));
        registry.put("sourceFileName", registeredColumn("sourceFileName", "来源文件", 260,
            SfComponentPlan::getSourceFileName));
        registry.put("remark", registeredColumn("remark", "备注", 200, SfComponentPlan::getRemark));
        registry.put("updateTime", registeredColumn("updateTime", "更新时间", 180,
            plan -> formatDate(plan.getUpdateTime(), "yyyy-MM-dd HH:mm:ss")));
        registry.put("createTime", registeredColumn("createTime", "创建时间", 180,
            plan -> formatDate(plan.getCreateTime(), "yyyy-MM-dd HH:mm:ss")));
        CurrentViewAuditColumns.register("plan-component-plan", registry, auditUserMapper);
        return registry;
    }

    private Map<String, CurrentViewExcelExporter.Column<SfComponentPlanDetail>> detailCurrentViewRegistry(
        Map<String, String> workAreaLabels)
    {
        Map<String, CurrentViewExcelExporter.Column<SfComponentPlanDetail>> registry = new LinkedHashMap<>();
        registry.put("jobNo", registeredColumn("jobNo", "项目工号", 160, SfComponentPlanDetail::getJobNo));
        registry.put("productType", registeredColumn("productType", "产品类型", 160,
            SfComponentPlanDetail::getProductType));
        registry.put("refDrawingNo", registeredColumn("refDrawingNo", "参考图号", 180,
            SfComponentPlanDetail::getRefDrawingNo));
        registry.put("componentName", registeredColumn("componentName", "部件名称", 180,
            SfComponentPlanDetail::getComponentName));
        registry.put("processName", registeredColumn("processName", "工序名称", 260,
            SfComponentPlanDetail::getProcessName));
        registry.put("startDate", registeredColumn("startDate", "开工日期", 140,
            detail -> formatDate(detail.getStartDate(), "yyyy-MM-dd")));
        registry.put("finishDate", registeredColumn("finishDate", "完工日期", 140,
            detail -> formatDate(detail.getFinishDate(), "yyyy-MM-dd")));
        registry.put("workArea", registeredColumn("workArea", "工区", 140,
            // 历史展示名称可直接保留；无法解析的内部编码不得写入用户文件。
            detail -> workAreaLabels.getOrDefault(detail.getWorkArea(),
                workAreaLabels.containsValue(detail.getWorkArea()) ? detail.getWorkArea() : "")));
        registry.put("remark", registeredColumn("remark", "备注", 240, SfComponentPlanDetail::getRemark));
        registry.put("updateTime", registeredColumn("updateTime", "更新时间", 180,
            detail -> formatDate(detail.getUpdateTime(), "yyyy-MM-dd HH:mm:ss")));
        registry.put("createTime", registeredColumn("createTime", "创建时间", 180,
            detail -> formatDate(detail.getCreateTime(), "yyyy-MM-dd HH:mm:ss")));
        return registry;
    }

    private <T> CurrentViewExcelExporter.Column<T> registeredColumn(String key, String title, int width,
        Function<T, Object> extractor)
    {
        return new CurrentViewExcelExporter.Column<>(key, title, width, extractor);
    }

    private <T> List<CurrentViewExcelExporter.Column<T>> resolveCurrentViewColumns(List<ExportViewColumn> requested,
        Map<String, CurrentViewExcelExporter.Column<T>> registry)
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

    private Comparator<SfComponentPlan> currentViewPlanComparator(String orderByColumn, String isAsc)
    {
        Comparator<SfComponentPlan> comparator = switch (StringUtils.defaultString(orderByColumn))
        {
            case "planMonth" -> Comparator.comparing(SfComponentPlan::getPlanMonth,
                Comparator.nullsLast(String::compareTo));
            case "detailCount" -> Comparator.comparing(SfComponentPlan::getDetailCount,
                Comparator.nullsLast(Integer::compareTo));
            case "jobNoCount" -> Comparator.comparing(SfComponentPlan::getJobNoCount,
                Comparator.nullsLast(Integer::compareTo));
            case "sourceFileName" -> Comparator.comparing(SfComponentPlan::getSourceFileName,
                Comparator.nullsLast(String::compareTo));
            case "remark" -> Comparator.comparing(SfComponentPlan::getRemark,
                Comparator.nullsLast(String::compareTo));
            case "updateTime" -> Comparator.comparing(SfComponentPlan::getUpdateTime,
                Comparator.nullsLast(Date::compareTo));
            case "createTime" -> Comparator.comparing(SfComponentPlan::getCreateTime,
                Comparator.nullsLast(Date::compareTo));
            case "createBy" -> Comparator.comparing(SfComponentPlan::getCreateBy,
                Comparator.nullsLast(String::compareTo));
            case "updateBy" -> Comparator.comparing(SfComponentPlan::getUpdateBy,
                Comparator.nullsLast(String::compareTo));
            default -> throw badRequest("当前主列表不支持排序字段：" + orderByColumn);
        };
        if (isDescending(isAsc))
        {
            comparator = comparator.reversed();
        }
        return comparator.thenComparing(SfComponentPlan::getPlanId, Comparator.nullsLast(Long::compareTo));
    }

    private Comparator<SfComponentPlanDetail> currentViewDetailComparator(String orderByColumn, String isAsc)
    {
        Comparator<SfComponentPlanDetail> comparator = switch (StringUtils.defaultString(orderByColumn))
        {
            case "jobNo" -> Comparator.comparing(SfComponentPlanDetail::getJobNo,
                Comparator.nullsLast(String::compareTo));
            case "productType" -> Comparator.comparing(SfComponentPlanDetail::getProductType,
                Comparator.nullsLast(String::compareTo));
            case "refDrawingNo" -> Comparator.comparing(SfComponentPlanDetail::getRefDrawingNo,
                Comparator.nullsLast(String::compareTo));
            case "componentName" -> Comparator.comparing(SfComponentPlanDetail::getComponentName,
                Comparator.nullsLast(String::compareTo));
            case "processName" -> Comparator.comparing(SfComponentPlanDetail::getProcessName,
                Comparator.nullsLast(String::compareTo));
            case "startDate" -> Comparator.comparing(SfComponentPlanDetail::getStartDate,
                Comparator.nullsLast(Date::compareTo));
            case "finishDate" -> Comparator.comparing(SfComponentPlanDetail::getFinishDate,
                Comparator.nullsLast(Date::compareTo));
            case "workArea" -> Comparator.comparing(SfComponentPlanDetail::getWorkArea,
                Comparator.nullsLast(String::compareTo));
            case "remark" -> Comparator.comparing(SfComponentPlanDetail::getRemark,
                Comparator.nullsLast(String::compareTo));
            case "updateTime" -> Comparator.comparing(SfComponentPlanDetail::getUpdateTime,
                Comparator.nullsLast(Date::compareTo));
            case "createTime" -> Comparator.comparing(SfComponentPlanDetail::getCreateTime,
                Comparator.nullsLast(Date::compareTo));
            default -> throw badRequest("当前明细不支持排序字段：" + orderByColumn);
        };
        if (isDescending(isAsc))
        {
            comparator = comparator.reversed();
        }
        return comparator.thenComparing(SfComponentPlanDetail::getDetailId, Comparator.nullsLast(Long::compareTo));
    }

    private boolean isDescending(String isAsc)
    {
        return "descending".equalsIgnoreCase(isAsc) || "desc".equalsIgnoreCase(isAsc);
    }

    private String formatDate(Date value, String pattern)
    {
        return value == null ? "" : DateUtils.parseDateToStr(pattern, value);
    }

    private String formatPlanMonth(String planMonth)
    {
        if (StringUtils.isBlank(planMonth))
        {
            return "";
        }
        try
        {
            return YearMonth.parse(planMonth, PLAN_MONTH_FORMATTER).format(PLAN_MONTH_EXPORT_FORMATTER);
        }
        catch (DateTimeParseException exception)
        {
            return planMonth;
        }
    }

    private ServiceException badRequest(String message)
    {
        return new ServiceException(message, HttpStatus.BAD_REQUEST);
    }

    @Override
    public SfComponentPlanDetail selectComponentPlanDetailById(Long detailId)
    {
        return componentPlanMapper.selectComponentPlanDetailById(detailId);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public int updateComponentPlanDetail(SfComponentPlanDetail detail, String operName)
    {
        if (detail == null || detail.getDetailId() == null)
        {
            throw new ServiceException("明细ID不能为空");
        }
        SfComponentPlanDetail oldDetail = componentPlanMapper.selectComponentPlanDetailById(detail.getDetailId());
        if (oldDetail == null)
        {
            throw new ServiceException("部套件计划明细不存在");
        }
        assertDetailNotReferenced(detail.getDetailId());
        detail.setPlanId(oldDetail.getPlanId());
        detail.setWorkArea(matchWorkArea(detail.getWorkArea(), loadWorkAreaDicts()));
        if (StringUtils.equals(StringUtils.trim(detail.getProcessName()), StringUtils.trim(oldDetail.getProcessName())))
        {
            // 历史工序可能已停用；未修改工序时保留原值，避免阻断其他字段的正常维护。
            detail.setProcessValue(oldDetail.getProcessValue());
            detail.setProcessName(oldDetail.getProcessName());
        }
        else
        {
            SfDictData matchedProcess = matchPlanProcessDict(detail.getProcessName(), loadPlanProcessDicts());
            detail.setProcessValue(matchedProcess.getDictValue());
            detail.setProcessName(matchedProcess.getDictLabel());
        }
        normalizeDetail(detail);
        validateDetail(detail);
        if (!checkDetailUnique(detail))
        {
            throw new ServiceException("保存失败：" + buildDetailDuplicateReason(detail));
        }
        detail.setUpdateBy(operName);
        int rows = componentPlanMapper.updateComponentPlanDetail(detail);
        componentPlanMapper.refreshComponentPlanStats(oldDetail.getPlanId(), operName);
        return rows;
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public int deleteComponentPlanDetailByIds(Long[] detailIds, String operName)
    {
        if (detailIds == null || detailIds.length == 0)
        {
            throw new ServiceException("请选择要删除的部套件计划明细");
        }
        Set<Long> planIds = new LinkedHashSet<>();
        for (Long detailId : detailIds)
        {
            SfComponentPlanDetail detail = componentPlanMapper.selectComponentPlanDetailById(detailId);
            if (detail != null)
            {
                assertDetailNotReferenced(detailId);
                planIds.add(detail.getPlanId());
            }
        }
        int rows = componentPlanMapper.softDeleteComponentPlanDetailByIds(detailIds, operName);
        for (Long planId : planIds)
        {
            componentPlanMapper.refreshComponentPlanStats(planId, operName);
        }
        return rows;
    }

    /** 只校验文件并生成原文件错误标注；不创建或恢复月计划。 */
    public Map<String, Object> prepareConfirmedImport(MultipartFile file, String planMonth)
    {
        normalizePlanMonth(planMonth);
        validateImportFile(file);
        byte[] bytes = readWorkbookBytes(file);
        ImportParseResult parsed = parseImportFile(bytes, loadImportDicts(WORK_AREA_DICT, "工区"),
            loadImportDicts(PLAN_PROCESS_DICT, "工序名称"));
        Map<String, Object> result = new java.util.LinkedHashMap<>();
        result.put("total", parsed.totalRows);
        if (parsed.skippedRows > 0 || parsed.validRows.isEmpty())
        {
            result.put("failed", true);
            result.put("success", 0);
            result.put("failedCount", parsed.totalRows);
            result.put("errorCount", Math.max(1, parsed.skippedRows));
            result.put("errorRowCount", parsed.skippedRows);
            result.put("errors", parsed.errors);
            result.put("message", parsed.totalRows == 0 ? "部套件计划工作表无可导入数据" : "数据校验失败，本批未导入");
            attachErrorFile(result, bytes, file.getOriginalFilename(), parsed.errorMarks, parsed.totalRows, 0, parsed.totalRows, 0);
        }
        else result.put("rows", parsed.validRows);
        return result;
    }

    /** 每次确认均创建独立计划，即使计划年月相同也不覆盖旧明细。 */
    public Map<String, Object> saveConfirmedImport(List<SfComponentPlanDetail> details, String planMonth,
        String fileName, String operName)
    {
        SfComponentPlan plan = new SfComponentPlan();
        plan.setPlanMonth(normalizePlanMonth(planMonth));
        plan.setSourceFileName(fileName);
        plan.setImportedFlag(1);
        plan.setCreateBy(operName);
        if (componentPlanMapper.insertComponentPlan(plan) != 1) throw new ServiceException("计划保存失败");
        for (int offset = 0; offset < details.size(); offset += 500)
        {
            List<SfComponentPlanDetail> batch = details.subList(offset, Math.min(offset + 500, details.size()));
            if (planImportSyncMapper.insertComponentRows(batch, plan.getPlanId(), operName) != batch.size())
                throw new ServiceException("计划明细未完整保存，本批已回滚");
        }
        componentPlanMapper.refreshComponentPlanStats(plan.getPlanId(), operName);
        Map<String, Object> result = new java.util.LinkedHashMap<>();
        result.put("planId", plan.getPlanId());
        result.put("total", details.size());
        result.put("success", details.size());
        result.put("failed", false);
        result.put("errorCount", 0);
        return result;
    }

    @Override
    public Map<String, Object> importComponentPlan(MultipartFile file, String planMonth, boolean replace, String operName)
    {
        String normalizedMonth = normalizePlanMonth(planMonth);
        validateImportFile(file);
        byte[] workbookBytes = readWorkbookBytes(file);
        ImportParseResult parseResult;
        try
        {
            parseResult = parseImportFile(workbookBytes, loadImportDicts(WORK_AREA_DICT, "工区"),
                loadImportDicts(PLAN_PROCESS_DICT, "工序名称"));
        }
        catch (ServiceException e)
        {
            Map<String, Object> failedResult = new HashMap<>();
            List<Map<String, Object>> errors = new ArrayList<>();
            addError(errors, -1, e.getMessage());
            failedResult.put("total", 0);
            failedResult.put("success", 0);
            failedResult.put("skipped", 0);
            failedResult.put("errorCount", 1);
            failedResult.put("failed", true);
            failedResult.put("errors", errors);
            attachErrorFile(failedResult, workbookBytes, file.getOriginalFilename(), List.of(), 0, 0, 0, 0);
            return failedResult;
        }
        Map<String, Object> result = new HashMap<>();
        result.put("total", parseResult.totalRows);
        result.put("errors", parseResult.errors);
        if (parseResult.validRows.isEmpty())
        {
            result.put("success", 0);
            result.put("skipped", parseResult.skippedRows);
            result.put("errorCount", parseResult.skippedRows);
            result.put("errorRowCount", parseResult.skippedRows);
            result.put("failed", true);
            result.put("failedCount", parseResult.totalRows);
            attachErrorFile(result, workbookBytes, file.getOriginalFilename(), parseResult.errorMarks,
                parseResult.totalRows, 0, 0, parseResult.skippedRows);
            return result;
        }
        if (parseResult.skippedRows > 0)
        {
            result.put("success", 0);
            result.put("skipped", 0);
            // 失败总数取真实跳过行数，不受接口 errors 的 MAX_ERROR_ROWS 上限影响
            result.put("errorCount", parseResult.skippedRows);
            result.put("errorRowCount", parseResult.skippedRows);
            result.put("failed", true);
            result.put("failedCount", parseResult.totalRows);
            attachErrorFile(result, workbookBytes, file.getOriginalFilename(), parseResult.errorMarks,
                parseResult.totalRows, 0, parseResult.totalRows, 0);
            return result;
        }

        if (!replace)
        {
            SfComponentPlan existingPlan = componentPlanMapper.selectComponentPlanByMonthForRestore(normalizedMonth);
            collectExistingDetailConflicts(existingPlan, parseResult);
            if (parseResult.skippedRows > 0)
            {
                result.put("success", 0);
                result.put("skipped", 0);
                // 失败总数取真实跳过行数，不受接口 errors 的 MAX_ERROR_ROWS 上限影响
                result.put("errorCount", parseResult.skippedRows);
            result.put("errorRowCount", parseResult.skippedRows);
                result.put("failed", true);
                result.put("failedCount", parseResult.totalRows);
                attachErrorFile(result, workbookBytes, file.getOriginalFilename(), parseResult.errorMarks,
                    parseResult.totalRows, 0, parseResult.totalRows, 0);
                return result;
            }
        }

        try
        {
            int success = new TransactionTemplate(transactionManager).execute(status ->
                writeImportedPlan(parseResult, normalizedMonth, replace, file.getOriginalFilename(), operName));
            result.put("success", success);
            result.put("failed", false);
            result.put("failedCount", 0);
            result.put("skipped", 0);
            result.put("errorCount", 0);
        }
        catch (Exception e)
        {
            String reason = e instanceof ServiceException ? e.getMessage() : "写入失败，请重新导入完整文件";
            if (parseResult.errors.isEmpty()) addError(parseResult.errors, -1, reason);
            result.put("success", 0);
            result.put("failed", true);
            result.put("failedCount", parseResult.totalRows);
            result.put("skipped", 0);
            result.put("errorRowCount", parseResult.skippedRows);
            result.put("errorCount", parseResult.errors.size());
            result.put("message", "本批业务数据已回滚；" + reason);
            attachErrorFile(result, workbookBytes, file.getOriginalFilename(), parseResult.errorMarks,
                parseResult.totalRows, 0, parseResult.totalRows, 0);
        }
        return result;
    }

    /** 在单一事务中建立/恢复月计划、替换明细和刷新统计，任一步失败均回滚。 */
    private int writeImportedPlan(ImportParseResult parseResult, String normalizedMonth, boolean replace,
        String originalFilename, String operName)
    {
        SfComponentPlan plan = ensurePlan(normalizedMonth, originalFilename, operName);
        if (replace)
        {
            assertPlanNotReferenced(plan.getPlanId());
            componentPlanMapper.softDeleteComponentPlanDetailByPlanId(plan.getPlanId(), operName);
        }

        int successRows = 0;
        for (SfComponentPlanDetail detail : parseResult.validRows)
        {
            detail.setPlanId(plan.getPlanId());
            SfComponentPlanDetail existed = componentPlanMapper.selectComponentPlanDetailByUniqueKeyForRestore(detail);
            if (existed != null && "0".equals(existed.getDelFlag()))
            {
                parseResult.skippedRows++;
                String reason = buildDetailDuplicateReason(detail);
                ImportRowLocation location = parseResult.validRowLocations.get(detail);
                addError(parseResult.errors, location == null ? -1 : location.rowIndex + 1, reason);
                if (location != null)
                {
                    parseResult.errorMarks.add(location.toErrorMark(reason));
                }
                throw new ServiceException(reason);
            }
            int affectedRows;
            if (existed == null)
            {
                detail.setCreateBy(operName);
                affectedRows = componentPlanMapper.insertComponentPlanDetail(detail);
            }
            else
            {
                detail.setDetailId(existed.getDetailId());
                detail.setUpdateBy(operName);
                affectedRows = componentPlanMapper.restoreComponentPlanDetail(detail);
            }
            if (affectedRows <= 0)
            {
                parseResult.skippedRows++;
                String reason = "明细状态已变化，请重新导入：" + buildDetailDuplicateReason(detail);
                ImportRowLocation location = parseResult.validRowLocations.get(detail);
                addError(parseResult.errors, location == null ? -1 : location.rowIndex + 1, reason);
                if (location != null)
                {
                    parseResult.errorMarks.add(location.toErrorMark(reason));
                }
                throw new ServiceException(reason);
            }
            successRows++;
        }
        if (successRows > 0)
        {
            refreshPlanAfterImport(plan, originalFilename, operName);
        }
        return successRows;
    }

    private void collectExistingDetailConflicts(SfComponentPlan plan, ImportParseResult parseResult)
    {
        if (plan == null || !"0".equals(plan.getDelFlag()))
        {
            return;
        }
        for (SfComponentPlanDetail detail : parseResult.validRows)
        {
            detail.setPlanId(plan.getPlanId());
            SfComponentPlanDetail existed = componentPlanMapper.selectComponentPlanDetailByUniqueKeyForRestore(detail);
            if (existed == null || !"0".equals(existed.getDelFlag()))
            {
                continue;
            }
            parseResult.skippedRows++;
            String reason = buildDetailDuplicateReason(detail);
            ImportRowLocation location = parseResult.validRowLocations.get(detail);
            addError(parseResult.errors, location == null ? -1 : location.rowIndex + 1, reason);
            if (location != null)
            {
                parseResult.errorMarks.add(location.toErrorMark(reason));
            }
        }
    }

    /**
     * 下载与当前解析器 Sheet 名和表头一致的部套件计划导入模板。
     *
     * @param response HTTP 响应
     */
    @Override
    public void writeImportTemplate(HttpServletResponse response)
    {
        try (Workbook workbook = new XSSFWorkbook())
        {
            Sheet sheet = workbook.createSheet(SHEET_NAME);
            org.apache.poi.ss.usermodel.CellStyle dateStyle = workbook.createCellStyle();
            dateStyle.setDataFormat(workbook.getCreationHelper().createDataFormat().getFormat("yyyy-MM-dd"));
            List<String> headers = standardHeaderLabels();
            Row headerRow = sheet.createRow(0);
            int columnIndex = 0;
            for (Map.Entry<String, List<String>> entry : IMPORT_HEADERS.entrySet())
            {
                Cell cell = headerRow.createCell(columnIndex);
                cell.setCellValue(entry.getValue().get(0));
                ExcelUtil.addCellComment(cell, IMPORT_HEADER_COMMENTS.get(entry.getKey()));
                sheet.setColumnWidth(columnIndex, 20 * 256);
                if (Set.of("startDate", "finishDate").contains(entry.getKey()))
                {
                    sheet.setDefaultColumnStyle(columnIndex, dateStyle);
                }
                columnIndex++;
            }
            response.setContentType("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet");
            FileUtils.setImportTemplateResponseHeader(response, "部套件计划", IMPORT_TEMPLATE_VERSION);
            importTemplateService.decorate(workbook, "component");
            workbook.write(response.getOutputStream());
        }
        catch (IOException e)
        {
            throw new ServiceException("部套件计划导入模板下载失败");
        }
    }

    /**
     * Read the already validated upload bytes for parsing and error marking.
     *
     * @param file Excel upload file
     * @return original workbook bytes
     */
    private byte[] readWorkbookBytes(MultipartFile file)
    {
        try
        {
            return file.getBytes();
        }
        catch (IOException e)
        {
            throw new ServiceException("导入失败：文件读取失败，请重新上传");
        }
    }

    /**
     * 为包含错误的导入结果生成可下载的错误工作簿。
     *
     * 输入：导入结果、原始工作簿及错误坐标。
     * 输出：在结果中补充错误文件名和标注模式。
     * 约束：错误文件生成失败不得覆盖原始导入错误信息。
     * 为什么按 errorMarks 生成明细：接口返回的 errors 受 MAX_ERROR_ROWS 上限截断（仅用于控制响应体大小），
     *      而 errorMarks 收集了全部出错行坐标；有行级坐标时优先用它生成错误明细页，保证下载文件可核对
     *      全部出错行，而不是只有前 50 条；文件级致命错误没有行坐标，退回用 errors 中的文件级说明生成明细。
     */
    private void attachErrorFile(Map<String, Object> result, byte[] workbookBytes, String originalFilename,
        List<ErrorMark> errorMarks, int total, int success, int failed, int skipped)
    {
        try
        {
            ImportSummary summary = new ImportSummary(total, success, failed, skipped, null);
            String errorFileName;
            if (errorMarks != null && !errorMarks.isEmpty())
            {
                errorFileName = ExcelImportErrorFileUtils.markAndSave(workbookBytes, originalFilename,
                    errorMarks, summary);
            }
            else
            {
                List<ErrorDetail> errorDetails = ExcelImportErrorFileUtils.errorDetailsFrom(result.get("errors"));
                errorFileName = ExcelImportErrorFileUtils.markAndSave(workbookBytes, originalFilename,
                    errorMarks, summary, errorDetails);
            }
            result.put("errorFileName", errorFileName);
            result.put("errorWorkbookMode", errorMarks.isEmpty() ? "file_summary" : "row_marked");
        }
        catch (UtilException e)
        {
            result.put("message", "错误文件生成失败：" + e.getMessage());
        }
    }

    private SfComponentPlan ensurePlan(String planMonth, String fileName, String operName)
    {
        SfComponentPlan plan = componentPlanMapper.selectComponentPlanByMonthForRestore(planMonth);
        if (plan != null)
        {
            if (!"0".equals(plan.getDelFlag()))
            {
                componentPlanMapper.restoreComponentPlan(plan.getPlanId(), fileName, operName);
                plan.setDelFlag("0");
                plan.setSourceFileName(fileName);
            }
            return plan;
        }
        SfComponentPlan newPlan = new SfComponentPlan();
        newPlan.setPlanMonth(planMonth);
        newPlan.setSourceFileName(fileName);
        newPlan.setCreateBy(operName);
        newPlan.setDetailCount(0);
        newPlan.setJobNoCount(0);
        componentPlanMapper.insertComponentPlan(newPlan);
        return newPlan;
    }

    private void refreshPlanAfterImport(SfComponentPlan plan, String fileName, String operName)
    {
        SfComponentPlan updatePlan = new SfComponentPlan();
        updatePlan.setPlanId(plan.getPlanId());
        updatePlan.setSourceFileName(fileName);
        updatePlan.setRemark(plan.getRemark());
        updatePlan.setUpdateBy(operName);
        componentPlanMapper.updateComponentPlan(updatePlan);
        componentPlanMapper.refreshComponentPlanStats(plan.getPlanId(), operName);
    }

    private ImportParseResult parseImportFile(byte[] workbookBytes, List<SfDictData> workAreas,
        List<SfDictData> planProcesses)
    {
        ImportParseResult result = new ImportParseResult();
        try (var source = SfImportTemplateService.openImportWorkbook(workbookBytes))
        {
            Workbook workbook = source.workbook();
            Sheet sheet = workbook.getSheet(SHEET_NAME);
            if (sheet == null)
            {
                throw new ServiceException("导入失败：缺少“部套件计划”工作表，请更换正确模板文件");
            }
            Map<String, Integer> header = findHeader(sheet);
            if (!header.keySet().containsAll(REQUIRED_IMPORT_FIELDS))
            {
                List<String> missingHeaders = IMPORT_HEADERS.entrySet().stream()
                    .filter(entry -> REQUIRED_IMPORT_FIELDS.contains(entry.getKey())
                        && !header.containsKey(entry.getKey()))
                    .map(entry -> entry.getValue().get(0))
                    .toList();
                throw new ServiceException("导入失败：缺少必填表头：" + String.join("、", missingHeaders));
            }
            Set<String> importKeys = new HashSet<>();
            int startRow = header.get("_row") + 1;
            int headerRowIndex = header.get("_row");
            int originalLastColumnIndex = Math.max(sheet.getRow(headerRowIndex).getLastCellNum() - 1, 0);
            for (int i = startRow; i <= sheet.getLastRowNum(); i++)
            {
                Row row = sheet.getRow(i);
                if (row == null || isBusinessRowBlank(row, header))
                {
                    continue;
                }
                result.totalRows++;
                try
                {
                    SfComponentPlanDetail detail = readDetail(row, header, workAreas, planProcesses);
                    normalizeDetail(detail);
                    validateDetail(detail, true);
                    String key = buildDetailKey(detail);
                    if (!importKeys.add(key))
                    {
                        throw new ServiceException("文件内存在重复明细：" + buildDetailDuplicateReason(detail));
                    }
                    detail.getParams().put("importRowNumber", i + 1);
                    result.validRows.add(detail);
                    result.validRowLocations.put(detail, new ImportRowLocation(sheet.getSheetName(), i,
                        headerRowIndex, originalLastColumnIndex, header.get("jobNo")));
                }
                catch (ServiceException e)
                {
                    result.skippedRows++;
                    int columnIndex = resolveErrorColumnIndex(e.getMessage(), header);
                    String originalName = new DataFormatter().formatCellValue(sheet.getRow(headerRowIndex).getCell(columnIndex));
                    String standardName = IMPORT_HEADERS.entrySet().stream()
                        .filter(entry -> java.util.Objects.equals(header.get(entry.getKey()), columnIndex))
                        .map(entry -> entry.getValue().get(0)).findFirst().orElse(originalName);
                    String reason = originalName.equals(standardName) ? e.getMessage()
                        : originalName + "（统一名称：" + standardName + "）：" + e.getMessage();
                    addError(result.errors, i + 1, reason);
                    result.errorMarks.add(new ErrorMark(sheet.getSheetName(), i,
                        columnIndex, headerRowIndex, originalLastColumnIndex, reason));
                }
            }
        }
        catch (ServiceException e)
        {
            throw e;
        }
        catch (Exception e)
        {
            throw new ServiceException("导入失败：文件格式不支持或内容无法解析，请更换正确模板文件");
        }
        return result;
    }

    /**
     * 根据当前校验错误定位最可能需要修正的导入列。
     *
     * 输入：行级校验原因和表头列索引。
     * 输出：POI 零基列号。
     * 约束：跨字段错误默认定位工号列，错误说明列保留完整修正原因。
     */
    private int resolveErrorColumnIndex(String reason, Map<String, Integer> header)
    {
        String columnKey = StringUtils.startsWith(reason, "产品类型") ? "productType"
            : StringUtils.startsWith(reason, "参考图号") ? "refDrawingNo"
                : StringUtils.startsWith(reason, "部件名称") ? "componentName"
                : StringUtils.startsWith(reason, "工序名称") ? "processName"
                : StringUtils.startsWith(reason, "开工日期") ? "startDate"
                    : StringUtils.startsWith(reason, "完工日期") ? "finishDate"
                        : StringUtils.startsWith(reason, "工区") ? "workArea" : "jobNo";
        return header.get(columnKey);
    }

    private void validateImportFile(MultipartFile file)
    {
        if (file == null || file.isEmpty())
        {
            throw new ServiceException("导入失败：请选择部套件计划 Excel 文件");
        }
        String fileName = StringUtils.defaultString(file.getOriginalFilename()).toLowerCase();
        if (!fileName.endsWith(".xlsx") && !fileName.endsWith(".xls"))
        {
            throw new ServiceException("导入失败：仅支持 .xlsx 或 .xls 文件");
        }
    }

    private Map<String, Integer> findHeader(Sheet sheet)
    {
        DataFormatter formatter = new DataFormatter();
        // 未命中完整表头时保留识别字段最多的一行，调用方才能准确提示缺失的产品类型等列。
        Map<String, Integer> bestMatch = new HashMap<>();
        for (int i = 0; i <= Math.min(sheet.getLastRowNum(), 9); i++)
        {
            Row row = sheet.getRow(i);
            if (row == null)
            {
                continue;
            }
            Map<String, Integer> header = new HashMap<>();
            for (int j = 0; j < row.getLastCellNum(); j++)
            {
                String text = normalizeHeader(formatter.formatCellValue(row.getCell(j)));
                for (Map.Entry<String, List<String>> entry : IMPORT_HEADERS.entrySet())
                {
                    if (entry.getValue().contains(text))
                    {
                        if (header.putIfAbsent(entry.getKey(), j) != null)
                        {
                            throw new ServiceException("导入表头重复：" + text + "（统一名称：" + entry.getValue().get(0) + "）");
                        }
                        break;
                    }
                }
            }
            if (header.keySet().containsAll(REQUIRED_IMPORT_FIELDS))
            {
                header.put("_row", i);
                return header;
            }
            if (header.size() > bestMatch.size())
            {
                bestMatch = header;
            }
        }
        return bestMatch;
    }

    private SfComponentPlanDetail readDetail(Row row, Map<String, Integer> header, List<SfDictData> workAreas,
        List<SfDictData> planProcesses)
    {
        SfComponentPlanDetail detail = new SfComponentPlanDetail();
        detail.setJobNo(readText(row, header.get("jobNo")));
        detail.setProductType(readText(row, header.get("productType")));
        detail.setRefDrawingNo(readText(row, header.get("refDrawingNo")));
        detail.setComponentName(readText(row, header.get("componentName")));
        SfDictData matchedProcess = SfImportDictResolver.resolveItemByLabel(
            readText(row, header.get("processName")), planProcesses, "工序名称", false);
        detail.setProcessValue(matchedProcess.getDictValue());
        detail.setProcessName(matchedProcess.getDictLabel());
        detail.setStartDate(readDate(row, header.get("startDate"), "开工日期"));
        detail.setFinishDate(readDate(row, header.get("finishDate"), "完工日期"));
        detail.setWorkArea(SfImportDictResolver.resolveValueByLabel(
            readText(row, header.get("workArea")), workAreas, "工区", true));
        return detail;
    }

    private boolean isBusinessRowBlank(Row row, Map<String, Integer> header)
    {
        return StringUtils.isAllBlank(
            readText(row, header.get("jobNo")),
            readText(row, header.get("productType")),
            readText(row, header.get("refDrawingNo")),
            readText(row, header.get("componentName")),
            readText(row, header.get("processName")),
            readText(row, header.get("startDate")),
            readText(row, header.get("finishDate")),
            readText(row, header.get("workArea")));
    }

    private String readText(Row row, Integer columnIndex)
    {
        if (columnIndex == null)
        {
            return "";
        }
        Cell cell = row.getCell(columnIndex);
        if (cell == null)
        {
            return "";
        }
        // 文本单元格与 DataFormatter 输出一致，避免逐格构造格式化器拖慢数千行文件。
        if (cell.getCellType() == CellType.STRING)
            return StringUtils.trimToEmpty(cell.getStringCellValue());
        if (ExcelUtil.isDateCell(cell))
        {
            return DateUtils.dateTime(cell.getDateCellValue());
        }
        if (cell.getCellType() == CellType.NUMERIC && ExcelUtil.isLocalizedBuiltinDateFormat(cell))
        {
            return String.valueOf(cell.getNumericCellValue());
        }
        return StringUtils.trimToEmpty(new DataFormatter().formatCellValue(cell));
    }

    private Date readDate(Row row, Integer columnIndex, String columnName)
    {
        if (columnIndex == null)
        {
            return null;
        }
        Cell cell = row.getCell(columnIndex);
        if (cell == null)
        {
            return null;
        }
        if (ExcelUtil.isDateCell(cell))
        {
            return cell.getDateCellValue();
        }
        String text = readText(row, columnIndex);
        if (StringUtils.isBlank(text))
        {
            return null;
        }
        Date date = DateUtils.parseDate(text);
        if (date == null)
        {
            throw new ServiceException(columnName + "格式不正确");
        }
        return date;
    }

    private void normalizeDetail(SfComponentPlanDetail detail)
    {
        BusinessTextNormalizer.normalizeBean(detail);
        detail.setJobNo(StringUtils.trimToEmpty(detail.getJobNo()));
        detail.setProductType(StringUtils.trimToEmpty(detail.getProductType()));
        // 选填图号仍以空字符串落库，保持 NOT NULL 列及现有唯一键的判重语义。
        detail.setRefDrawingNo(StringUtils.trimToEmpty(detail.getRefDrawingNo()));
        detail.setComponentName(StringUtils.trimToEmpty(detail.getComponentName()));
        detail.setProcessName(StringUtils.trimToEmpty(detail.getProcessName()));
        detail.setStartDate(normalizeDate(detail.getStartDate()));
        detail.setFinishDate(normalizeDate(detail.getFinishDate()));
        detail.setWorkArea(StringUtils.trimToEmpty(detail.getWorkArea()));
    }

    /**
     * 将数据库 DATE 字段统一归一化到日精度。
     *
     * @param value 接口或 Excel 解析得到的日期
     * @return 去除时分秒后的日期；输入为空时返回空
     */
    private Date normalizeDate(Date value)
    {
        return value == null ? null : DateUtils.dateTime("yyyy-MM-dd", formatDate(value, "yyyy-MM-dd"));
    }

    private void validateDetail(SfComponentPlanDetail detail)
    {
        validateDetail(detail, false);
    }

    /** 原始文件允许缺产品类型；普通手工编辑仍保留原有完整校验。 */
    private void validateDetail(SfComponentPlanDetail detail, boolean importRow)
    {
        if (!importRow && StringUtils.isBlank(detail.getProductType()))
            throw new ServiceException("产品类型不能为空");
        if (StringUtils.isBlank(detail.getJobNo()))
        {
            throw new ServiceException("项目工号不能为空");
        }
        if (detail.getProductType().length() > 100)
        {
            throw new ServiceException("产品类型长度不能超过100个字符");
        }
        if (detail.getRefDrawingNo().length() > 100)
        {
            throw new ServiceException("参考图号长度不能超过100个字符");
        }
        if (StringUtils.isBlank(detail.getComponentName()))
        {
            throw new ServiceException("部件不能为空");
        }
        if (StringUtils.isBlank(detail.getProcessName()))
        {
            throw new ServiceException("工序不能为空");
        }
        if (detail.getStartDate() == null)
        {
            throw new ServiceException("开工日期不能为空");
        }
        if (detail.getFinishDate() == null)
        {
            throw new ServiceException("完工日期不能为空");
        }
        if (StringUtils.isBlank(detail.getWorkArea()))
        {
            throw new ServiceException("工区不能为空");
        }
        if (detail.getFinishDate().before(detail.getStartDate()))
        {
            throw new ServiceException("完工日期不能早于开工日期");
        }
    }

    /**
     * 构造与数据库唯一索引一致的明细重复提示。
     *
     * @param detail 已归一化且完成必填校验的明细
     * @return 面向导入和编辑场景的重复原因
     */
    private String buildDetailDuplicateReason(SfComponentPlanDetail detail)
    {
        return "工号[" + detail.getJobNo() + "]、参考图号[" + detail.getRefDrawingNo() + "]、部件["
            + detail.getComponentName() + "]、工序简述[" + detail.getProcessName() + "]、开工日期["
            + formatDate(detail.getStartDate(), "yyyy-MM-dd") + "]已存在";
    }

    private boolean checkDetailUnique(SfComponentPlanDetail detail)
    {
        SfComponentPlanDetail existed = componentPlanMapper.selectComponentPlanDetailByUniqueKeyForRestore(detail);
        if (existed == null)
        {
            return true;
        }
        return detail.getDetailId() != null && detail.getDetailId().equals(existed.getDetailId());
    }

    /** 导入只使用当前部套件计划菜单授权的启用字典项。 */
    private List<SfDictData> loadImportDicts(String dictType, String fieldName)
    {
        List<SfDictData> items = importTemplateService.importDictionaryItems("component", dictType);
        if (items.isEmpty())
        {
            throw new ServiceException(fieldName + "字典未配置、未启用或未授权给部套件计划菜单");
        }
        return items;
    }

    private List<SfDictData> loadWorkAreaDicts()
    {
        List<SfDictData> workAreas = dictDataService.selectDictDataByDictType(WORK_AREA_DICT);
        if (workAreas == null || workAreas.isEmpty())
        {
            throw new ServiceException("工区字典未维护，请先在业务数据字典维护 work_area");
        }
        return workAreas;
    }

    private List<SfDictData> loadPlanProcessDicts()
    {
        List<SfDictData> planProcesses = dictDataService.selectDictDataByDictType(PLAN_PROCESS_DICT);
        if (planProcesses == null || planProcesses.isEmpty())
        {
            throw new ServiceException("工序名称字典未维护，请先在业务数据字典维护 plan_process");
        }
        return planProcesses;
    }

    private SfDictData matchPlanProcessDict(String input, List<SfDictData> planProcesses)
    {
        String value = StringUtils.trimToEmpty(input);
        for (SfDictData planProcess : planProcesses)
        {
            if ("0".equals(planProcess.getStatus()) && value.equalsIgnoreCase(planProcess.getDictValue()))
            {
                return planProcess;
            }
        }
        for (SfDictData planProcess : planProcesses)
        {
            if ("0".equals(planProcess.getStatus()) && value.equals(planProcess.getDictLabel()))
            {
                return planProcess;
            }
        }
        throw new ServiceException("工序名称[" + value + "]在数据字典中不存在或已停用，请先维护 plan_process");
    }

    private String matchWorkArea(String input, List<SfDictData> workAreas)
    {
        String value = StringUtils.trimToEmpty(input);
        if (StringUtils.isBlank(value))
        {
            return "";
        }
        for (SfDictData dict : workAreas)
        {
            if (value.equalsIgnoreCase(StringUtils.defaultString(dict.getDictValue())))
            {
                return dict.getDictValue();
            }
        }
        for (SfDictData dict : workAreas)
        {
            if (value.equals(StringUtils.defaultString(dict.getDictLabel())))
            {
                return dict.getDictValue();
            }
        }
        throw new ServiceException("工区[" + value + "]在数据字典中不存在或已停用，请先维护工区字典");
    }

    private String normalizePlanMonth(String planMonth)
    {
        String value = StringUtils.trimToEmpty(planMonth);
        try
        {
            return YearMonth.parse(value, PLAN_MONTH_FORMATTER).format(PLAN_MONTH_FORMATTER);
        }
        catch (DateTimeParseException e)
        {
            throw new ServiceException("计划年月格式不正确，请使用 " + PLAN_MONTH_API_FORMAT);
        }
    }

    private String normalizeHeader(String text)
    {
        return StringUtils.defaultString(text).replaceAll("\\s+", "");
    }

    private String buildDetailKey(SfComponentPlanDetail detail)
    {
        return com.alibaba.fastjson2.JSON.toJSONString(List.of(detail.getJobNo(), detail.getComponentName(),
            detail.getProcessValue(), detail.getWorkArea()));
    }

    private void addError(List<Map<String, Object>> errors, int rowNumber, String reason)
    {
        if (errors.size() >= MAX_ERROR_ROWS)
        {
            return;
        }
        Map<String, Object> error = new HashMap<>();
        if (rowNumber > 0)
        {
            error.put("rowNumber", rowNumber);
        }
        error.put("reason", reason);
        errors.add(error);
    }

    /**
     * 检查月计划是否已被下游业务引用。
     *
     * 输入：部套件计划ID。
     * 输出：无返回；被引用时抛出业务异常。
     * 约束：ponytail: 当前厂内见证计划引用表尚未落地，后续接入时在此补充真实查询。
     */
    private void assertPlanNotReferenced(Long planId)
    {
    }

    /**
     * 检查工序明细是否已被下游业务引用。
     *
     * 输入：部套件计划明细ID。
     * 输出：无返回；被引用时抛出业务异常。
     * 约束：ponytail: 当前厂内见证计划引用表尚未落地，后续接入时在此补充真实查询。
     */
    private void assertDetailNotReferenced(Long detailId)
    {
    }

    private static class ImportParseResult
    {
        private int totalRows;

        private int skippedRows;

        private final List<SfComponentPlanDetail> validRows = new ArrayList<>();

        private final Map<SfComponentPlanDetail, ImportRowLocation> validRowLocations = new IdentityHashMap<>();

        private final List<Map<String, Object>> errors = new ArrayList<>();

        private final List<ErrorMark> errorMarks = new ArrayList<>();
    }

    /**
     * 记录通过解析但可能在入库校验阶段失败的来源行坐标。
     *
     * 输入：工作表、行和表头位置。
     * 输出：可生成错误标注的坐标对象。
     * 约束：入库重复错误统一定位工号列，避免丢失可下载错误文件。
     */
    private static class ImportRowLocation
    {
        private final String sheetName;

        private final int rowIndex;

        private final int headerRowIndex;

        private final int originalLastColumnIndex;

        private final int columnIndex;

        private ImportRowLocation(String sheetName, int rowIndex, int headerRowIndex, int originalLastColumnIndex,
            int columnIndex)
        {
            this.sheetName = sheetName;
            this.rowIndex = rowIndex;
            this.headerRowIndex = headerRowIndex;
            this.originalLastColumnIndex = originalLastColumnIndex;
            this.columnIndex = columnIndex;
        }

        private ErrorMark toErrorMark(String message)
        {
            return new ErrorMark(sheetName, rowIndex, columnIndex, headerRowIndex, originalLastColumnIndex, message);
        }
    }
}
