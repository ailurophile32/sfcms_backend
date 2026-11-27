package com.liangyu.system.service.impl;

import com.liangyu.system.mapper.SysUserMapper;

import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.Date;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.Objects;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Function;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import jakarta.servlet.http.HttpServletResponse;
import org.apache.commons.lang3.StringUtils;
import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.DataFormatter;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.ss.usermodel.WorkbookFactory;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.apache.ibatis.exceptions.TooManyResultsException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.multipart.MultipartFile;
import com.liangyu.common.constant.HttpStatus;
import com.liangyu.common.constant.UserConstants;
import com.liangyu.common.core.domain.entity.SysDictData;
import com.liangyu.common.enums.BusinessTextMode;
import com.liangyu.common.exception.ServiceException;
import com.liangyu.common.utils.DateUtils;
import com.liangyu.common.utils.SecurityUtils;
import com.liangyu.common.utils.file.FileUtils;
import com.liangyu.common.utils.poi.ExcelUtil;
import com.liangyu.common.utils.text.BusinessTextNormalizer;
import com.liangyu.common.utils.poi.CurrentViewExcelExporter;
import com.liangyu.system.domain.SfDictData;
import com.liangyu.system.domain.SfDictType;
import com.liangyu.system.domain.SfWitnessPointTemplate;
import com.liangyu.system.domain.vo.CurrentViewExportScope;
import com.liangyu.system.domain.vo.ExportViewColumn;
import com.liangyu.system.domain.vo.SfWitnessPointTemplateCurrentViewExportRequest;
import com.liangyu.system.enums.BusinessYesNo;
import com.liangyu.system.mapper.SfDictTypeMapper;
import com.liangyu.system.mapper.SfWitnessPointTemplateMapper;
import com.liangyu.system.service.ISfDictDataService;
import com.liangyu.system.service.ISfWitnessPointTemplateService;
import com.liangyu.system.service.ISysDictTypeService;
import com.liangyu.system.utils.SfImportDictResolver;
import com.liangyu.system.utils.ImportConfirmationMac;
import com.liangyu.system.utils.OptionSearchUtils;

/**
 * 见证点模板明细 Service 实现。
 *
 * 功能职责：实现见证点模板明细查询、保存、删除和导入校验。
 * 输入：Controller 传入的页面表单、筛选条件、Excel 明细和当前操作人。
 * 输出：模板明细数据、数据库影响行数或导入结果提示。
 * 约束：产品类型、是否核电、工区、部件名称、见证点和作业计划工序必须保持唯一；是否核电来自系统字典；
 * 导入仅在整批校验成功且用户确认后新增本批字典；字典独立提交，明细整批提交。
 *
 * @author codex
 */
@Service
public class SfWitnessPointTemplateServiceImpl implements ISfWitnessPointTemplateService
{
    @org.springframework.beans.factory.annotation.Autowired
    private com.liangyu.system.service.impl.SfImportTemplateService importTemplateService;

    private static final Logger logger = LoggerFactory.getLogger(SfWitnessPointTemplateServiceImpl.class);

    private static final String SHEET_NAME = "见证点模板明细";

    private static final String INSTRUCTION_SHEET_NAME = "填写说明";

    private static final int CURRENT_IMPORT_TEMPLATE_VERSION = 2;

    private static final int LEGACY_IMPORT_TEMPLATE_VERSION = 1;

    private static final Set<Integer> SUPPORTED_IMPORT_TEMPLATE_VERSIONS = Set.of(1, 2);

    private static final String CURRENT_IMPORT_TEMPLATE_UPDATE_DATE = "2026-10-30";

    /** 文件名与模板内“模板版本”共用同一版本号，避免两处版本不一致。 */
    private static final String CURRENT_IMPORT_TEMPLATE_FILE_NAME =
        FileUtils.importTemplateFileName("见证点模板", CURRENT_IMPORT_TEMPLATE_VERSION);

    private static final Pattern IMPORT_TEMPLATE_VERSION_PATTERN =
        Pattern.compile("(?:模板版本|格式版本)\\s*[:：]\\s*[vV]?(\\d+)");

    private static final String WORK_AREA_DICT = "work_area";

    private static final String WITNESS_POINT_DICT = "witness_point";

    private static final String PLAN_PROCESS_DICT = "plan_process";

    private static final long WITNESS_TEMPLATE_MENU_ID = 144L;

    private static final Integer DICT_NOT_DEFAULT = BusinessYesNo.NO.getCode();

    private static final int MIN_MATCH_OFFSET = -30;

    private static final int MAX_MATCH_OFFSET = 30;

    private static final int DEFAULT_MATCH_OFFSET = 0;

    private static final Map<String, List<String>> IMPORT_HEADERS = createImportHeaders();

    private static final Map<String, String> IMPORT_HEADER_COMMENTS = createImportHeaderComments();

    private static final List<String> UNIQUE_FIELDS =
        List.of("productType", "isNuclear", "workAreaValue", "componentName", "witnessPointValue", "planProcessValue");

    @Autowired
    private CurrentViewExportColumnTitleResolver currentViewExportColumnTitleResolver;

    @Autowired
    private SysUserMapper auditUserMapper;

    @Autowired
    private SfWitnessPointTemplateMapper templateMapper;

    @Autowired
    private SfDictTypeMapper dictTypeMapper;

    @Autowired
    private ISfDictDataService dictDataService;

    @Autowired
    private ISysDictTypeService sysDictTypeService;

    @Autowired
    private PlatformTransactionManager transactionManager;

    private final Map<String, ImportConfirmation> importConfirmations = new ConcurrentHashMap<>();
    private final ImportConfirmationMac confirmationMac = new ImportConfirmationMac();

    private static final long CONFIRMATION_TTL_MILLIS = 15 * 60 * 1000L;

    /**
     * 查询见证点模板模块元数据。
     *
     * @return Excel、唯一口径、字典类型、字典选项和数值范围元数据
     */
    @Override
    public Map<String, Object> selectWitnessPointTemplateMeta()
    {
        Map<String, Object> matchOffset = new LinkedHashMap<>();
        matchOffset.put("defaultValue", DEFAULT_MATCH_OFFSET);
        matchOffset.put("min", MIN_MATCH_OFFSET);
        matchOffset.put("max", MAX_MATCH_OFFSET);

        Map<String, Object> dictTypes = new LinkedHashMap<>();
        dictTypes.put("workArea", WORK_AREA_DICT);
        dictTypes.put("witnessPoint", WITNESS_POINT_DICT);
        dictTypes.put("planProcess", PLAN_PROCESS_DICT);

        Map<String, Object> excel = new LinkedHashMap<>();
        excel.put("sheetName", SHEET_NAME);
        excel.put("headers", buildHeaderMeta());
        excel.put("version", CURRENT_IMPORT_TEMPLATE_VERSION);
        excel.put("versionLabel", importTemplateVersionLabel(CURRENT_IMPORT_TEMPLATE_VERSION));
        excel.put("updateDate", CURRENT_IMPORT_TEMPLATE_UPDATE_DATE);
        excel.put("fileName", CURRENT_IMPORT_TEMPLATE_FILE_NAME);
        excel.put("supportedVersions", SUPPORTED_IMPORT_TEMPLATE_VERSIONS.stream()
            .sorted()
            .map(SfWitnessPointTemplateServiceImpl::importTemplateVersionLabel)
            .toList());

        Map<String, List<Map<String, Object>>> options = new LinkedHashMap<>();
        options.put("workArea", new ArrayList<>());
        options.put("witnessPoint", new ArrayList<>());
        options.put("planProcess", new ArrayList<>());
        List<Map<String, Object>> businessOptions = templateMapper.selectWitnessPointTemplateMetaOptions(
            WITNESS_TEMPLATE_MENU_ID, List.of(WORK_AREA_DICT, WITNESS_POINT_DICT, PLAN_PROCESS_DICT));
        for (Map<String, Object> option : businessOptions)
        {
            Object dictType = option.get("dictType");
            if (WORK_AREA_DICT.equals(dictType))
            {
                options.get("workArea").add(option);
            }
            else if (WITNESS_POINT_DICT.equals(dictType))
            {
                options.get("witnessPoint").add(option);
            }
            else if (PLAN_PROCESS_DICT.equals(dictType))
            {
                options.get("planProcess").add(option);
            }
        }
        if (options.get("workArea").isEmpty() || options.get("witnessPoint").isEmpty()
            || options.get("planProcess").isEmpty())
        {
            throw new ServiceException("见证点模板缺少启用的工区、见证点或作业计划工序字典配置");
        }

        Map<String, Object> meta = new LinkedHashMap<>();
        meta.put("menuId", WITNESS_TEMPLATE_MENU_ID);
        meta.put("excel", excel);
        meta.put("uniqueFields", UNIQUE_FIELDS);
        meta.put("matchOffset", matchOffset);
        meta.put("dictTypes", dictTypes);
        meta.put("options", options);
        return meta;
    }

    /** 查询当前菜单全部启用工序，按已选值、搜索匹配度、当前产品已关联优先及字典原序分页返回。 */
    @Override
    public List<Map<String, Object>> selectProductProcessOptions(String productType, String keyword, Integer pageNum,
            Integer pageSize, String selectedValue)
    {
        String productKey = OptionSearchUtils.normalizeKeyword(productType);
        if (productKey.isEmpty())
        {
            throw new ServiceException("产品类型不能为空");
        }
        Set<String> associatedProcessValues = templateMapper.selectActiveTemplateProductTypes().stream()
            .filter(stored -> productKey.equals(OptionSearchUtils.normalizeKeyword(stored)))
            .distinct()
            .flatMap(stored -> templateMapper.selectTemplatesByProductType(stored).stream())
            .map(SfWitnessPointTemplate::getPlanProcessValue)
            .filter(StringUtils::isNotBlank)
            .collect(Collectors.toSet());
        String search = OptionSearchUtils.normalizeKeyword(keyword).toLowerCase(Locale.ROOT);
        Set<String> seen = new HashSet<>();
        int size = OptionSearchUtils.normalizePageSize(pageSize == null ? 50 : pageSize);
        return templateMapper.selectWitnessPointTemplateMetaOptions(WITNESS_TEMPLATE_MENU_ID, List.of(PLAN_PROCESS_DICT))
            .stream()
            .filter(option -> seen.add(Objects.toString(option.get("dictValue"), "")))
            .map(option -> Map.<String, Object>of("label", Objects.toString(option.get("dictLabel"), ""),
                "value", Objects.toString(option.get("dictValue"), "")))
            .filter(option -> processSearchRank(option, search) < 3)
            .sorted(Comparator.<Map<String, Object>>comparingInt(option -> option.get("value").equals(selectedValue) ? 0 : 1)
                .thenComparingInt(option -> processSearchRank(option, search))
                .thenComparingInt(option -> associatedProcessValues.contains(option.get("value")) ? 0 : 1))
            .skip(OptionSearchUtils.pageOffset(pageNum, size))
            .limit(size)
            .toList();
    }

    /** 空搜索不过滤；有搜索词时依次按名称或编码完全、前缀、包含匹配排序，同级再按产品关联与字典顺序。 */
    private int processSearchRank(Map<String, Object> option, String search)
    {
        if (search.isEmpty())
        {
            return 0;
        }
        int rank = 3;
        for (String key : List.of("label", "value"))
        {
            String text = OptionSearchUtils.normalizeKeyword(option.get(key).toString()).toLowerCase(Locale.ROOT);
            rank = Math.min(rank, text.equals(search) ? 0 : text.startsWith(search) ? 1 : text.contains(search) ? 2 : 3);
        }
        return rank;
    }

    /**
     * 下载与导入解析共用 schema 的 Excel 模板。
     *
     * @param response HTTP 响应
     * @throws IOException 文件写出异常
     */
    @Override
    public void writeImportTemplate(HttpServletResponse response) throws IOException
    {
        response.setContentType("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet");
        FileUtils.setImportTemplateResponseHeader(response, "见证点模板", CURRENT_IMPORT_TEMPLATE_VERSION);
        try (Workbook workbook = new XSSFWorkbook())
        {
            Sheet sheet = workbook.createSheet(SHEET_NAME);
            Row header = sheet.createRow(0);
            int columnIndex = 0;
            for (Map.Entry<String, List<String>> entry : IMPORT_HEADERS.entrySet())
            {
                Cell cell = header.createCell(columnIndex++);
                cell.setCellValue(entry.getValue().get(0));
                ExcelUtil.addCellComment(cell, IMPORT_HEADER_COMMENTS.get(entry.getKey()));
            }
            importTemplateService.decorate(workbook, "witness");
            writeImportTemplateVersion(workbook);
            workbook.write(response.getOutputStream());
        }
    }

    /**
     * 查询见证点模板明细列表。
     *
     * @param template 查询条件
     * @return 见证点模板明细列表
     */
    @Override
    public List<SfWitnessPointTemplate> selectWitnessPointTemplateList(SfWitnessPointTemplate template)
    {
        // PageHelper 只作用于下一条查询，先查模板再加载字典，保留原分页对象和总数。
        List<SfWitnessPointTemplate> rows = templateMapper.selectWitnessPointTemplateList(template);
        ExportLabelContext labels = loadExportLabelContext();
        rows.forEach(row -> fillTemplateNames(row, labels));
        return rows;
    }

    /** 查询列表时复用同一份字典快照，避免按行重复访问三类业务字典。 */
    private List<SfWitnessPointTemplate> selectWitnessPointTemplateList(SfWitnessPointTemplate template,
            ExportLabelContext labels)
    {
        List<SfWitnessPointTemplate> rows = templateMapper.selectWitnessPointTemplateList(template);
        rows.forEach(row -> fillTemplateNames(row, labels));
        return rows;
    }

    /**
     * 按见证点模板当前可见列导出全部匹配或所选记录。
     *
     * @param query 数据库筛选载体
     * @param response HTTP响应
     * @param request 当前视图、范围、筛选和排序参数
     */
    @Override
    public void exportCurrentView(SfWitnessPointTemplate query, HttpServletResponse response,
            SfWitnessPointTemplateCurrentViewExportRequest request)
    {
        validateCurrentViewRequest(request);
        ExportLabelContext labels = loadExportLabelContext();
        List<CurrentViewExcelExporter.Column<SfWitnessPointTemplate>> columns = resolveCurrentViewColumns(
            request.getView().getColumns(), currentViewRegistry(labels));
        columns = currentViewExportColumnTitleResolver.resolve(
            request.getView().getTableName(), columns);
        List<SfWitnessPointTemplate> rows = resolveCurrentViewTemplates(query, request, labels);
        if (rows.isEmpty())
        {
            throw badRequest(CurrentViewExportScope.ALL.equals(request.getScope())
                ? "当前筛选条件下没有可导出的见证点模板" : "请选择要导出的见证点模板");
        }
        CurrentViewExcelExporter.export(response, rows, columns, "见证点模板当前列表",
            "见证点模板当前列表.xlsx");
    }

    /** 校验见证点模板当前视图的结构、表格标识、筛选枚举和排序参数。 */
    private void validateCurrentViewRequest(SfWitnessPointTemplateCurrentViewExportRequest request)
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
        if (!"basic-witness-template".equals(request.getView().getTableName().trim()))
        {
            throw badRequest("当前接口不支持表格标识：" + request.getView().getTableName());
        }
        if (request.getView().getColumns() == null || request.getView().getColumns().isEmpty())
        {
            throw badRequest("当前视图至少保留一个可导出业务列");
        }
        if (request.getIsNuclear() != null && request.getIsNuclear() != 0 && request.getIsNuclear() != 1)
        {
            throw badRequest("是否核电筛选值只能为0或1");
        }
        if (StringUtils.isBlank(trimToNull(request.getOrderByColumn()))
                && StringUtils.isNotBlank(trimToNull(request.getIsAsc())))
        {
            throw badRequest("排序方向必须与排序字段同时提交");
        }
    }

    /** 按全部或所选范围批量查询见证点模板，并应用当前显式排序。 */
    private List<SfWitnessPointTemplate> resolveCurrentViewTemplates(SfWitnessPointTemplate query,
            SfWitnessPointTemplateCurrentViewExportRequest request, ExportLabelContext labels)
    {
        SfWitnessPointTemplate effectiveQuery = query == null ? new SfWitnessPointTemplate() : query;
        List<Long> selectedIds = List.of();
        if (CurrentViewExportScope.SELECTED.equals(request.getScope()))
        {
            selectedIds = normalizeSelectedTemplateIds(request.getTemplateIds());
            effectiveQuery.getParams().put("exportTemplateIds", selectedIds);
        }
        else
        {
            effectiveQuery.setProductType(trimToNull(request.getProductType()));
            effectiveQuery.setWorkAreaValue(trimToNull(request.getWorkAreaValue()));
            effectiveQuery.setComponentName(trimToNull(request.getComponentName()));
            effectiveQuery.setWitnessPointValue(trimToNull(request.getWitnessPointValue()));
            effectiveQuery.setIsNuclear(request.getIsNuclear());
            effectiveQuery.setFilter(trimToNull(request.getFilter()));
        }

        List<SfWitnessPointTemplate> queried = selectWitnessPointTemplateList(effectiveQuery, labels);
        List<SfWitnessPointTemplate> templates = queried == null ? new ArrayList<>() : new ArrayList<>(queried);
        if (CurrentViewExportScope.SELECTED.equals(request.getScope()))
        {
            Map<Long, SfWitnessPointTemplate> templatesById = new LinkedHashMap<>();
            for (SfWitnessPointTemplate template : templates)
            {
                if (template != null && template.getTemplateId() != null)
                {
                    templatesById.put(template.getTemplateId(), template);
                }
            }
            templates.clear();
            for (Long templateId : selectedIds)
            {
                SfWitnessPointTemplate template = templatesById.get(templateId);
                if (template == null)
                {
                    throw badRequest("见证点模板ID " + templateId + " 不存在或不可导出");
                }
                templates.add(template);
            }
        }
        if (StringUtils.isNotBlank(trimToNull(request.getOrderByColumn())))
        {
            templates.sort(currentViewComparator(request.getOrderByColumn().trim(), request.getIsAsc(), labels));
        }
        return templates;
    }

    /** 校验所选见证点模板ID，任一非法或重复值都会终止整次导出。 */
    private List<Long> normalizeSelectedTemplateIds(List<Long> templateIds)
    {
        if (templateIds == null || templateIds.isEmpty())
        {
            throw badRequest("请选择要导出的见证点模板");
        }
        LinkedHashSet<Long> normalized = new LinkedHashSet<>();
        for (Long templateId : templateIds)
        {
            if (templateId == null || templateId <= 0)
            {
                throw badRequest("见证点模板ID必须为正整数");
            }
            if (!normalized.add(templateId))
            {
                throw badRequest("见证点模板ID存在重复值：" + templateId);
            }
        }
        return new ArrayList<>(normalized);
    }

    /** 注册见证点模板当前列表允许导出的八个业务列及页面显示值。 */
    private Map<String, CurrentViewExcelExporter.Column<SfWitnessPointTemplate>> currentViewRegistry(
            ExportLabelContext labels)
    {
        Map<String, CurrentViewExcelExporter.Column<SfWitnessPointTemplate>> registry = new LinkedHashMap<>();
        registry.put("productType", registeredColumn("productType", "产品类型", 130,
            SfWitnessPointTemplate::getProductType));
        registry.put("isNuclear", registeredColumn("isNuclear", "是否核电", 100,
            template -> isNuclearLabel(template.getIsNuclear())));
        registry.put("workAreaValue", registeredColumn("workAreaValue", "工区", 120,
            template -> firstNotBlank(template.getWorkAreaName(), dictLabel(labels.workAreas(), template.getWorkAreaValue()))));
        registry.put("componentName", registeredColumn("componentName", "部件名称", 150,
            SfWitnessPointTemplate::getComponentName));
        registry.put("witnessPointValue", registeredColumn("witnessPointValue", "见证点", 190,
            template -> firstNotBlank(template.getWitnessPointName(), dictLabel(labels.witnessPoints(), template.getWitnessPointValue()))));
        registry.put("planProcessValue", registeredColumn("planProcessValue", "工序名称", 220,
            template -> firstNotBlank(template.getPlanProcessName(), dictLabel(labels.planProcesses(), template.getPlanProcessValue()))));
        registry.put("matchOffset", registeredColumn("matchOffset", "匹配修正天数", 100,
            template -> matchOffsetLabel(template.getMatchOffset())));
        registry.put("updateTime", registeredColumn("updateTime", "更新时间", 160,
            template -> formatDate(template.getUpdateTime())));
        registry.put("createTime", registeredColumn("createTime", "创建时间", 180,
            template -> formatDate(template.getCreateTime())));
        registry.put("remark", registeredColumn("remark", "备注", 240,
            SfWitnessPointTemplate::getRemark));
        CurrentViewAuditColumns.register("basic-witness-template", registry, auditUserMapper);
        return registry;
    }

    /** 创建一个代码注册的见证点模板当前视图导出列。 */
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

    /** 按见证点模板当前列表排序白名单构造稳定排序。 */
    private Comparator<SfWitnessPointTemplate> currentViewComparator(String orderByColumn, String isAsc,
            ExportLabelContext labels)
    {
        String direction = trimToNull(isAsc);
        boolean descending = "descending".equalsIgnoreCase(direction) || "desc".equalsIgnoreCase(direction);
        if (direction != null && !descending && !"ascending".equalsIgnoreCase(direction)
                && !"asc".equalsIgnoreCase(direction))
        {
            throw badRequest("当前列表不支持排序方向：" + isAsc);
        }
        Comparator<SfWitnessPointTemplate> comparator = switch (orderByColumn)
        {
            case "productType" -> valueComparator(SfWitnessPointTemplate::getProductType, descending);
            case "isNuclear" -> valueComparator(SfWitnessPointTemplate::getIsNuclear, descending);
            case "workAreaValue" -> valueComparator(
                template -> dictLabel(labels.workAreas(), template.getWorkAreaValue()), descending);
            case "componentName" -> valueComparator(SfWitnessPointTemplate::getComponentName, descending);
            case "witnessPointValue" -> valueComparator(
                template -> dictLabel(labels.witnessPoints(), template.getWitnessPointValue()), descending);
            case "planProcessValue" -> valueComparator(
                template -> dictLabel(labels.planProcesses(), template.getPlanProcessValue()), descending);
            case "matchOffset" -> valueComparator(template -> offsetValue(template.getMatchOffset()), descending);
            case "updateTime" -> valueComparator(SfWitnessPointTemplate::getUpdateTime, descending);
            case "createTime" -> valueComparator(SfWitnessPointTemplate::getCreateTime, descending);
            case "remark" -> valueComparator(SfWitnessPointTemplate::getRemark, descending);
            case "createBy" -> valueComparator(SfWitnessPointTemplate::getCreateBy, descending);
            case "updateBy" -> valueComparator(SfWitnessPointTemplate::getUpdateBy, descending);
            default -> throw badRequest("当前列表不支持排序字段：" + orderByColumn);
        };
        return comparator.thenComparing(SfWitnessPointTemplate::getTemplateId,
            Comparator.nullsLast(Long::compareTo));
    }

    /** 创建空值后置且支持升降序的可比较字段比较器。 */
    private <V extends Comparable<? super V>> Comparator<SfWitnessPointTemplate> valueComparator(
            Function<SfWitnessPointTemplate, V> extractor, boolean descending)
    {
        Comparator<V> valueComparator = Comparator.naturalOrder();
        if (descending)
        {
            valueComparator = valueComparator.reversed();
        }
        return Comparator.comparing(extractor, Comparator.nullsLast(valueComparator));
    }

    /** 一次加载三个业务字典的存储值与显示名称映射。 */
    private ExportLabelContext loadExportLabelContext()
    {
        DictContext workAreas = loadDictContext(WORK_AREA_DICT, "工区");
        DictContext witnessPoints = loadDictContext(WITNESS_POINT_DICT, "见证点");
        DictContext planProcesses = loadDictContext(PLAN_PROCESS_DICT, "工序名称");
        return new ExportLabelContext(dictLabelMap(workAreas.items), dictLabelMap(witnessPoints.items),
            dictLabelMap(planProcesses.items));
    }

    /** 将业务字典列表转换为同时兼容存储值和显示名称的标签映射。 */
    private Map<String, String> dictLabelMap(List<SfDictData> items)
    {
        Map<String, String> labels = new HashMap<>();
        if (items == null)
        {
            return labels;
        }
        for (SfDictData item : items)
        {
            if (item == null || StringUtils.isBlank(item.getDictLabel()))
            {
                continue;
            }
            if (StringUtils.isNotBlank(item.getDictValue()))
            {
                labels.put(item.getDictValue(), item.getDictLabel());
            }
            labels.put(item.getDictLabel(), item.getDictLabel());
        }
        return labels;
    }

    /** 按页面规则读取业务字典显示名称，未匹配时保留原值。 */
    private String dictLabel(Map<String, String> labels, String value)
    {
        String normalized = trimToNull(value);
        return normalized == null ? "" : labels.getOrDefault(normalized, normalized);
    }

    /** 将是否核电编码转换为页面文本。 */
    private String isNuclearLabel(Integer value)
    {
        if (Integer.valueOf(1).equals(value))
        {
            return "是";
        }
        if (Integer.valueOf(0).equals(value))
        {
            return "否";
        }
        return value == null ? "" : String.valueOf(value);
    }

    /** 按已确认的所见即所出规则为匹配修正增加天数单位。 */
    private String matchOffsetLabel(Integer value)
    {
        return offsetValue(value) + " 天";
    }

    /** 页面将空匹配修正显示为零天。 */
    private Integer offsetValue(Integer value)
    {
        return value == null ? DEFAULT_MATCH_OFFSET : value;
    }

    /** 将更新时间转换为页面格式，无时间时显示占位符。 */
    private String formatDate(Date value)
    {
        return value == null ? "-" : DateUtils.parseDateToStr("yyyy-MM-dd HH:mm:ss", value);
    }

    /** 清理查询文本两端空白，空文本不下传数据库。 */
    private String trimToNull(String value)
    {
        if (value == null)
        {
            return null;
        }
        String trimmed = value.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }

    /** 创建统一的HTTP 400业务异常。 */
    private ServiceException badRequest(String message)
    {
        return new ServiceException(message, HttpStatus.BAD_REQUEST);
    }

    /** 见证点模板导出所需的三个业务字典标签映射。 */
    private record ExportLabelContext(Map<String, String> workAreas, Map<String, String> witnessPoints,
        Map<String, String> planProcesses)
    {
    }

    /**
     * 根据ID查询见证点模板明细。
     *
     * @param templateId 模板明细ID
     * @return 见证点模板明细
     */
    @Override
    public SfWitnessPointTemplate selectWitnessPointTemplateById(Long templateId)
    {
        SfWitnessPointTemplate template = templateMapper.selectWitnessPointTemplateById(templateId);
        fillTemplateNames(template);
        return template;
    }

    /**
     * 新增见证点模板明细。
     *
     * @param template 见证点模板明细
     * @return 数据库影响行数
     */
    @Override
    public int insertWitnessPointTemplate(SfWitnessPointTemplate template)
    {
        normalize(template);
        validateTemplate(template);
        if (!checkMatchKeyUnique(template))
        {
            throw new ServiceException("新增失败：产品类型、是否核电、工区、部件名称、见证点和作业计划工序已存在");
        }
        template.setCreateTime(DateUtils.getNowDate());
        template.setCreateUserId(SecurityUtils.getUserId());
        return templateMapper.insertWitnessPointTemplate(template);
    }

    /**
     * 修改见证点模板明细。
     *
     * @param template 见证点模板明细
     * @return 数据库影响行数
     */
    @Override
    public int updateWitnessPointTemplate(SfWitnessPointTemplate template)
    {
        normalize(template);
        validateTemplate(template);
        if (template.getTemplateId() != null)
        {
            assertTemplateNotReferenced(template.getTemplateId());
        }
        if (!checkMatchKeyUnique(template))
        {
            throw new ServiceException("修改失败：产品类型、是否核电、工区、部件名称、见证点和作业计划工序已存在");
        }
        template.setUpdateTime(DateUtils.getNowDate());
        return templateMapper.updateWitnessPointTemplate(template);
    }

    /**
     * 批量删除见证点模板明细。
     *
     * @param templateIds 模板明细ID数组
     * @return 数据库影响行数
     */
    @Override
    public int deleteWitnessPointTemplateByIds(Long[] templateIds)
    {
        return templateMapper.deleteWitnessPointTemplateByIds(templateIds);
    }

    /**
     * 导入见证点模板明细。
     *
     * @param file Excel 文件
     * @param operName 操作人
     * @return 导入结果统计和错误明细
     */
    @Override
    public Map<String, Object> importWitnessPointTemplate(MultipartFile file, String operName)
    {
        return importWitnessPointTemplate(file, operName, null);
    }

    /**
     * 完整校验后签发用户及文件绑定的短期确认；同一确认重复提交只返回既有结果。
     * 缓存沿用当前单实例部署边界，重启或过期后要求全文件重新预校验，不恢复旧确认。
     */
    @Override
    public Map<String, Object> importWitnessPointTemplate(MultipartFile file, String operName, String confirmationToken)
    {
        validateImportFile(file);
        String digest;
        try
        {
            digest = confirmationMac.sign("witness-template-file", file.getBytes());
        }
        catch (Exception e)
        {
            throw new ServiceException("读取导入文件失败，请重新选择完整文件");
        }
        Long userId = SecurityUtils.getUserId();
        importConfirmations.entrySet().removeIf(entry -> entry.getValue().expiresAt < System.currentTimeMillis());
        if (StringUtils.isNotBlank(confirmationToken))
        {
            ImportConfirmation confirmation = importConfirmations.get(confirmationToken);
            if (confirmation == null || !Objects.equals(userId, confirmation.userId)
                || !ImportConfirmationMac.matches(confirmation.digest, digest))
            {
                throw new ServiceException("导入确认已失效或文件已更换，请重新导入完整文件");
            }
            synchronized (confirmation)
            {
                if (confirmation.result != null) return new HashMap<>(confirmation.result);
                Map<String, Object> result = executeImport(file, operName, confirmation, null);
                confirmation.result = new HashMap<>(result);
                return result;
            }
        }
        ImportParseResult parseResult;
        try
        {
            parseResult = parseImportFile(file, operName);
        }
        catch (ServiceException e)
        {
            return failImport(new HashMap<>(Map.of("total", 0, "createdDicts", 0, "createdDictItems", List.of(),
                "errorCount", 1, "failureStage", "validation")), e.getMessage());
        }
        if (parseResult.errors.isEmpty() && !parseResult.pendingDictItems.isEmpty())
        {
            if (importConfirmations.size() >= 1000)
                throw new ServiceException("待确认导入较多，请稍后重新导入完整文件");
            String token = UUID.randomUUID().toString();
            Set<String> pendingKeys = new HashSet<>();
            List<Map<String, Object>> pendingItems = new ArrayList<>();
            for (PendingDictItem item : parseResult.pendingDictItems)
            {
                pendingKeys.add(pendingKey(item));
                Map<String, Object> pending = describeDictItem(item);
                pending.put("rowNumbers", item.rowNumbers);
                pending.put("occurrenceCount", item.rowNumbers.size());
                pendingItems.add(pending);
            }
            importConfirmations.put(token, new ImportConfirmation(userId, digest, pendingKeys));
            return new HashMap<>(Map.of("status", "confirmation_required", "total", parseResult.totalRows,
                "confirmationToken", token, "pendingDictItems", pendingItems));
        }
        return executeImport(file, operName, null, parseResult);
    }

    private Map<String, Object> executeImport(MultipartFile file, String operName, ImportConfirmation confirmation,
        ImportParseResult prechecked)
    {
        Map<String, Object> result = new HashMap<>();
        result.put("total", 0);
        result.put("success", 0);
        result.put("skipped", 0);
        result.put("createdDicts", 0);
        result.put("failureStage", "validation");
        List<Map<String, Object>> createdItems = new ArrayList<>();
        result.put("createdDictItems", createdItems);
        try
        {
            ImportParseResult parsed = prechecked == null ? parseImportFile(file, operName) : prechecked;
            result.put("total", parsed.totalRows);
            result.put("errors", parsed.errors);
            result.put("errorRowCount", parsed.skippedRows);
            result.put("errorCount", parsed.errors.size());
            if (!parsed.errors.isEmpty()) return failImport(result, "校验未通过，请修正后重新导入完整文件");
            if (parsed.totalRows == 0) throw new ServiceException("文件中没有可导入的数据，请填写后重新导入");
            if (!parsed.pendingDictItems.isEmpty() && (confirmation == null ||
                parsed.pendingDictItems.stream().anyMatch(item -> !confirmation.pendingKeys.contains(pendingKey(item)))))
                throw new ServiceException("字典状态已变化，存在尚未确认的新项，请重新导入完整文件");
            TransactionTemplate dictionaryTransaction = new TransactionTemplate(transactionManager);
            dictionaryTransaction.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
            result.put("failureStage", "dictionary");
            for (PendingDictItem pending : parsed.pendingDictItems)
            {
                Map<String, Object> created = dictionaryTransaction.execute(status -> createConfirmedDictItem(pending, operName));
                if (created != null) createdItems.add(created);
                result.put("createdDicts", createdItems.size());
            }
            // 重新读取实际编码和启用状态，不能将预检时暂分配的编码写入业务明细。
            result.put("failureStage", "business");
            ImportParseResult ready = parsed.pendingDictItems.isEmpty() ? parsed : parseImportFile(file, operName);
            if (!ready.errors.isEmpty() || !ready.pendingDictItems.isEmpty())
            {
                result.put("errors", ready.errors);
                result.put("errorRowCount", ready.skippedRows);
                return failImport(result, "字典或模板状态已变化，请重新导入完整文件");
            }
            new TransactionTemplate(transactionManager).executeWithoutResult(status -> {
                for (SfWitnessPointTemplate template : ready.validRows)
                {
                    template.setCreateBy(operName);
                    template.setCreateTime(DateUtils.getNowDate());
                    template.setCreateUserId(SecurityUtils.getUserId());
                    if (templateMapper.insertWitnessPointTemplate(template) <= 0)
                        throw new ServiceException("模板明细未成功写入");
                }
            });
            result.put("success", ready.totalRows);
            result.put("failed", 0);
            result.put("status", "success");
            result.remove("failureStage");
            return result;
        }
        catch (Exception e)
        {
            logger.warn("见证点模板导入失败", e);
            String reason = e instanceof ServiceException ? e.getMessage() : "写入失败，请核对数据后重新导入完整文件";
            return failImport(result, reason);
        }
    }

    private Map<String, Object> failImport(Map<String, Object> result, String reason)
    {
        result.put("status", "failed");
        result.put("success", 0);
        result.put("failed", result.get("total"));
        result.put("failedCount", result.get("total"));
        result.put("message", reason + "；业务明细均未导入，已成功新增的字典项保留。");
        if (!(result.get("errors") instanceof List<?> errors) || errors.isEmpty())
            result.put("errors", List.of(Map.of("reason", reason)));
        return result;
    }

    private String pendingKey(PendingDictItem item)
    {
        return item.dictType + ":" + normalizeText(item.dictData.getDictLabel());
    }

    private Map<String, Object> describeDictItem(PendingDictItem item)
    {
        Map<String, Object> description = new LinkedHashMap<>();
        description.put("dictType", item.dictType);
        description.put("dictName", item.dictName);
        description.put("dictLabel", item.dictData.getDictLabel());
        description.put("dictValue", item.dictData.getDictValue());
        return description;
    }

    private Map<String, Object> createConfirmedDictItem(PendingDictItem item, String operName)
    {
        if (!Set.of(WORK_AREA_DICT, WITNESS_POINT_DICT, PLAN_PROCESS_DICT).contains(item.dictType))
            throw new ServiceException("本次确认不允许新增此字典类型");
        SfDictType locked = dictTypeMapper.selectDictTypeByTypeForUpdate(item.dictType);
        if (locked == null || !UserConstants.DICT_NORMAL.equals(locked.getStatus()))
            throw new ServiceException(item.dictName + "字典类型已停用或不存在");
        DictContext current = loadDictContext(item.dictType, item.dictName);
        SfDictData existing = current.items.stream().filter(candidate -> normalizeText(candidate.getDictLabel())
            .equals(normalizeText(item.dictData.getDictLabel()))).findFirst().orElse(null);
        if (existing != null)
        {
            assertImportDictNotDisabled(item.dictData.getDictLabel(), current, item.dictName);
            return null;
        }
        SfDictData data = item.dictData;
        data.setDictId(current.dictId);
        data.setDictValue(nextDictValue(current.items));
        data.setDictSort(nextDictSort(current.items));
        data.setCreateBy(operName);
        Date now = DateUtils.getNowDate();
        data.setCreateTime(now);
        data.setUpdateTime(now);
        if (dictDataService.insertDictData(data) <= 0)
            throw new ServiceException("新增" + item.dictName + "[" + data.getDictLabel() + "]失败，请重新导入完整文件");
        return describeDictItem(item);
    }

    /**
     * 检查唯一口径是否未被占用。
     *
     * @param template 待检查模板明细
     * @return true 表示唯一，false 表示重复
     */
    @Override
    public boolean checkMatchKeyUnique(SfWitnessPointTemplate template)
    {
        SfWitnessPointTemplate existed = templateMapper.selectWitnessPointTemplateByMatchKey(template);
        if (existed == null)
        {
            return true;
        }
        return template.getTemplateId() != null && template.getTemplateId().equals(existed.getTemplateId());
    }

    /**
     * 规范化输入字段，避免空值、首尾空格和默认值造成重复口径漏判。
     *
     * @param template 待规范化模板明细
     */
    private void normalize(SfWitnessPointTemplate template)
    {
        BusinessTextNormalizer.normalizeBean(template);
        template.setProductType(StringUtils.trimToEmpty(template.getProductType()));
        template.setIsNuclear(normalizeBusinessYesNo(template.getIsNuclear(), "是否核电"));
        template.setWorkAreaValue(StringUtils.trimToEmpty(template.getWorkAreaValue()));
        template.setWorkAreaName(StringUtils.trimToEmpty(template.getWorkAreaName()));
        template.setComponentName(StringUtils.trimToEmpty(template.getComponentName()));
        template.setWitnessPointValue(StringUtils.trimToEmpty(template.getWitnessPointValue()));
        template.setWitnessPointName(StringUtils.trimToEmpty(template.getWitnessPointName()));
        template.setPlanProcessValue(StringUtils.trimToEmpty(template.getPlanProcessValue()));
        template.setPlanProcessName(StringUtils.trimToEmpty(template.getPlanProcessName()));
        if (template.getMatchOffset() == null)
        {
            template.setMatchOffset(DEFAULT_MATCH_OFFSET);
        }
    }

    /**
     * 校验模板明细必填项和匹配修正范围。
     *
     * @param template 待校验模板明细
     */
    private void validateTemplate(SfWitnessPointTemplate template)
    {
        if (StringUtils.isBlank(template.getProductType()))
        {
            throw new ServiceException("产品类型不能为空");
        }
        if (StringUtils.isBlank(template.getWorkAreaValue()))
        {
            throw new ServiceException("工区不能为空");
        }
        DictContext workAreas = loadDictContext(WORK_AREA_DICT, "工区");
        DictContext witnessPoints = loadDictContext(WITNESS_POINT_DICT, "见证点");
        DictContext planProcesses = loadDictContext(PLAN_PROCESS_DICT, "工序名称");
        template.setWorkAreaValue(matchRequiredDictValue(template.getWorkAreaValue(), workAreas, "工区"));
        template.setWorkAreaName(firstNotBlank(template.getWorkAreaName(), dictLabel(workAreas, template.getWorkAreaValue())));
        if (StringUtils.isBlank(template.getComponentName()))
        {
            throw new ServiceException("部件名称不能为空");
        }
        if (StringUtils.isBlank(template.getWitnessPointValue()))
        {
            throw new ServiceException("见证点不能为空");
        }
        if (StringUtils.isBlank(template.getPlanProcessValue()))
        {
            throw new ServiceException("工序名称不能为空");
        }
        template.setIsNuclear(normalizeBusinessYesNo(template.getIsNuclear(), "是否核电"));
        if (template.getMatchOffset() == null)
        {
            throw new ServiceException("匹配修正天数不能为空");
        }
        int offset = template.getMatchOffset();
        if (offset < MIN_MATCH_OFFSET || offset > MAX_MATCH_OFFSET)
        {
            throw new ServiceException("匹配修正天数应在" + MIN_MATCH_OFFSET + "至" + MAX_MATCH_OFFSET + "之间");
        }
        template.setWitnessPointValue(matchRequiredDictValue(template.getWitnessPointValue(), witnessPoints, "见证点"));
        template.setWitnessPointName(firstNotBlank(template.getWitnessPointName(),
            dictLabel(witnessPoints, template.getWitnessPointValue())));
        template.setPlanProcessValue(matchRequiredDictValue(template.getPlanProcessValue(),
            planProcesses, "工序名称"));
        template.setPlanProcessName(firstNotBlank(template.getPlanProcessName(),
            dictLabel(planProcesses, template.getPlanProcessValue())));
    }

    private void fillTemplateNames(SfWitnessPointTemplate template)
    {
        fillTemplateNames(template, loadExportLabelContext());
    }

    /** 使用一次加载的字典标签补齐列表展示快照，已有名称始终优先。 */
    private void fillTemplateNames(SfWitnessPointTemplate template, ExportLabelContext labels)
    {
        if (template == null)
        {
            return;
        }
        normalize(template);
        template.setWorkAreaName(firstNotBlank(template.getWorkAreaName(),
            dictLabel(labels.workAreas(), template.getWorkAreaValue())));
        template.setWitnessPointName(firstNotBlank(template.getWitnessPointName(),
            dictLabel(labels.witnessPoints(), template.getWitnessPointValue())));
        template.setPlanProcessName(firstNotBlank(template.getPlanProcessName(),
            dictLabel(labels.planProcesses(), template.getPlanProcessValue())));
    }

    /**
     * 解析导入文件，聚合行级错误并保留可导入行。
     *
     * @param file Excel 文件
     * @param operName 操作人
     * @return 导入解析结果
     */
    private ImportParseResult parseImportFile(MultipartFile file, String operName)
    {
        validateImportFile(file);
        ImportParseResult result = new ImportParseResult();
        DictContext workAreas = loadDictContext(WORK_AREA_DICT, "工区");
        DictContext witnessPoints = loadDictContext(WITNESS_POINT_DICT, "见证点");
        DictContext planProcesses = loadDictContext(PLAN_PROCESS_DICT, "工序名称");
        Set<List<String>> importMatchKeys = new HashSet<>();
        try (InputStream inputStream = file.getInputStream(); Workbook workbook = WorkbookFactory.create(inputStream))
        {
            int templateVersion = resolveImportTemplateVersion(workbook);
            Sheet sheet = findSheet(workbook);
            Map<String, Integer> header = findHeader(sheet);
            if (header.isEmpty())
            {
                throw new ServiceException("导入失败: 工作表[" + sheet.getSheetName() + "]的表头格式不正确, 请确保包含: "
                    + String.join(", ", standardHeaderLabels()));
            }
            result.headerMap = header;
            int startRow = header.get("_row") + 1;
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
                    SfWitnessPointTemplate template =
                        readImportTemplate(row, header, workAreas, witnessPoints, planProcesses,
                            result, operName, templateVersion);
                    String witnessInput = template.getWitnessPointValue();
                    String witnessValue = resolveImportDictValue(witnessInput, witnessPoints, "见证点", operName, result);
                    template.setWitnessPointValue(witnessValue);
                    template.setWitnessPointName(firstNotBlank(dictLabel(witnessPoints, witnessValue), witnessInput));
                    normalize(template);
                    List<String> matchKey = buildMatchKey(template);
                    if (!importMatchKeys.add(matchKey))
                    {
                        throw new ImportRowException("唯一口径", "文件内存在重复唯一口径");
                    }
                    if (!checkMatchKeyUnique(template))
                    {
                        throw new ImportRowException("唯一口径", "产品类型、是否核电、工区、部件名称、见证点和作业计划工序已存在");
                    }
                    result.validRows.add(template);
                    for (PendingDictItem pending : result.pendingDictItems)
                    {
                        String usedValue = WORK_AREA_DICT.equals(pending.dictType)
                            ? template.getWorkAreaValue()
                            : WITNESS_POINT_DICT.equals(pending.dictType)
                                ? template.getWitnessPointValue() : template.getPlanProcessValue();
                        if (pending.dictData.getDictValue().equals(usedValue)) pending.rowNumbers.add(i + 1);
                    }
                }
                catch (ImportRowException e)
                {
                    result.skippedRows++;
                    Integer columnIndex = findImportColumnIndex(header, e.field);
                    String originalName = columnIndex == null ? e.field : new DataFormatter().formatCellValue(
                        sheet.getRow(header.get("_row")).getCell(columnIndex));
                    String reason = originalName.equals(e.field) ? e.getMessage()
                        : originalName + "（统一名称：" + e.field + "）：" + e.getMessage();
                    addError(result.errors, sheet.getSheetName(), i + 1, e.field, reason, header);
                    result.errors.get(result.errors.size() - 1).put("columnName", originalName);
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
     * 校验导入文件本身是否可解析。
     *
     * @param file Excel 文件
     */
    private void validateImportFile(MultipartFile file)
    {
        if (file == null || file.isEmpty())
        {
            throw new ServiceException("导入失败：请选择见证点模板 Excel 文件");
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
                putHeader(header, normalizeHeader(formatter.formatCellValue(row.getCell(j))), j);
            }
            if (header.keySet().containsAll(IMPORT_HEADERS.keySet()))
            {
                header.put("_row", i);
                return header;
            }
        }
        return new HashMap<>();
    }

    private void putHeader(Map<String, Integer> header, String text, int columnIndex)
    {
        for (Map.Entry<String, List<String>> entry : IMPORT_HEADERS.entrySet())
        {
            if (entry.getValue().contains(text))
            {
                if (header.putIfAbsent(entry.getKey(), columnIndex) != null)
                {
                    throw new ServiceException("导入表头重复：" + text + "（统一名称：" + entry.getValue().get(0) + "）");
                }
                return;
            }
        }
    }

    /**
     * 构造有序 Excel 表头。
     *
     * @return 字段名到标准表头的映射
     */
    private static Map<String, List<String>> createImportHeaders()
    {
        Map<String, List<String>> headers = new LinkedHashMap<>();
        headers.put("productType", List.of("产品类型"));
        headers.put("isNuclear", List.of("是否核电"));
        headers.put("workArea", List.of("工区", "执行工区"));
        headers.put("componentName", List.of("部件名称", "部件", "见证部件", "见证部件名称"));
        headers.put("witnessPoint", List.of("见证点"));
        headers.put("planProcess", List.of("工序名称", "作业计划工序", "工序", "作业工序"));
        headers.put("matchOffset", List.of("匹配修正天数", "匹配修正"));
        return headers;
    }

    /**
     * 构造前端可消费的表头元数据。
     *
     * @return 有序表头元数据
     */
    private static Map<String, String> createImportHeaderComments()
    {
        Map<String, String> comments = new LinkedHashMap<>();
        comments.put("productType", "必填，填写产品类型名称。");
        comments.put("isNuclear", "必填，仅可填写：是、否。");
        comments.put("workArea", "必填，仅可填写系统维护的工区。");
        comments.put("witnessPoint", "必填，仅可填写系统维护的见证点；可手填新名称，整批校验通过并确认后新增。");
        comments.put("planProcess", "必填，仅可填写系统维护的作业计划工序；可手填新名称，整批校验通过并确认后新增。");
        comments.put("matchOffset", "必填，填写-30至30之间的整数，默认0。");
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
            header.put("required", true);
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
        return IMPORT_HEADERS.values().stream().map(aliases -> aliases.get(0)).collect(java.util.stream.Collectors.toList());
    }

    private String normalizeHeader(String text)
    {
        return StringUtils.deleteWhitespace(StringUtils.trimToEmpty(text));
    }

    private SfWitnessPointTemplate readImportTemplate(Row row, Map<String, Integer> header, DictContext workAreas,
        DictContext witnessPoints, DictContext planProcesses,
        ImportParseResult result, String operName, int templateVersion)
    {
        SfWitnessPointTemplate template = new SfWitnessPointTemplate();
        template.setProductType(readRequiredText(row, header.get("productType"), "产品类型"));
        template.setIsNuclear(parseImportBusinessYesNo(
            readRequiredText(row, header.get("isNuclear"), "是否核电"), "是否核电"));
        String workAreaValue = resolveImportDictValue(
            readRequiredText(row, header.get("workArea"), "工区"), workAreas, "工区", operName, result);
        template.setWorkAreaValue(workAreaValue);
        template.setWorkAreaName(dictLabel(workAreas, workAreaValue));
        template.setComponentName(readRequiredText(row, header.get("componentName"), "部件名称"));
        String witnessPoint = readRequiredText(row, header.get("witnessPoint"), "见证点");
        String planProcess = readRequiredText(row, header.get("planProcess"), "工序名称");
        template.setMatchOffset(readRequiredInteger(row, header.get("matchOffset"), "匹配修正天数"));
        assertImportDictNotDisabled(witnessPoint, witnessPoints, "见证点");
        template.setWitnessPointValue(witnessPoint);
        validateImportTemplate(template, templateVersion);
        String planProcessValue = resolveImportDictValue(planProcess, planProcesses, "工序名称", operName, result);
        template.setPlanProcessValue(planProcessValue);
        template.setPlanProcessName(firstNotBlank(dictLabel(planProcesses, planProcessValue), planProcess));
        normalize(template);
        return template;
    }

    /**
     * 校验导入行中由技术契约限定的匹配修正天数范围。
     *
     * @param template 待校验的导入模板行
     */
    private void validateImportTemplate(SfWitnessPointTemplate template, int templateVersion)
    {
        // 下载与逐行校验共用支持范围，确保当前生成的 V2 文件也保留全部业务行校验。
        if (!SUPPORTED_IMPORT_TEMPLATE_VERSIONS.contains(templateVersion))
        {
            throw new ImportRowException("模板版本", "当前系统不支持该模板版本");
        }
        if (template.getMatchOffset() < MIN_MATCH_OFFSET || template.getMatchOffset() > MAX_MATCH_OFFSET)
        {
            throw new ImportRowException("匹配修正天数",
                "匹配修正天数应在" + MIN_MATCH_OFFSET + "至" + MAX_MATCH_OFFSET + "之间");
        }
    }

    /**
     * 将见证点模板的业务版本写入填写说明，确保文件改名后仍可识别校验口径。
     *
     * @param workbook 待下载的模板工作簿
     */
    private void writeImportTemplateVersion(Workbook workbook)
    {
        Sheet instructions = workbook.getSheet(INSTRUCTION_SHEET_NAME);
        if (instructions == null)
        {
            instructions = workbook.createSheet(INSTRUCTION_SHEET_NAME);
        }
        Row row = instructions.getRow(0);
        if (row == null)
        {
            row = instructions.createRow(0);
        }
        Cell title = row.getCell(0);
        if (title == null)
        {
            title = row.createCell(0);
        }
        title.setCellValue("导入说明");
        Cell content = row.getCell(1);
        if (content == null)
        {
            content = row.createCell(1);
        }
        content.setCellValue("模板版本：" + importTemplateVersionLabel(CURRENT_IMPORT_TEMPLATE_VERSION)
            + "；更新日期：" + CURRENT_IMPORT_TEMPLATE_UPDATE_DATE + "；模板结构：固定业务字段");
    }

    /**
     * 从 Excel 内部说明识别版本；历史文件没有版本标记时按现有 V1 列结构继续兼容。
     * 文件名可能带日期或被用户改名，因此不能参与版本判断。
     */
    private int resolveImportTemplateVersion(Workbook workbook)
    {
        Sheet instructions = workbook.getSheet(INSTRUCTION_SHEET_NAME);
        if (instructions == null)
        {
            return LEGACY_IMPORT_TEMPLATE_VERSION;
        }
        DataFormatter formatter = new DataFormatter();
        for (Row row : instructions)
        {
            for (Cell cell : row)
            {
                Matcher matcher = IMPORT_TEMPLATE_VERSION_PATTERN.matcher(formatter.formatCellValue(cell));
                if (!matcher.find())
                {
                    continue;
                }
                int version = Integer.parseInt(matcher.group(1));
                if (!SUPPORTED_IMPORT_TEMPLATE_VERSIONS.contains(version))
                {
                    throw new ServiceException("导入失败：模板版本 " + importTemplateVersionLabel(version)
                        + " 当前不可校验，支持版本："
                        + supportedImportTemplateVersionsText());
                }
                return version;
            }
        }
        return LEGACY_IMPORT_TEMPLATE_VERSION;
    }

    private static String supportedImportTemplateVersionsText()
    {
        return SUPPORTED_IMPORT_TEMPLATE_VERSIONS.stream()
            .sorted()
            .map(SfWitnessPointTemplateServiceImpl::importTemplateVersionLabel)
            .collect(Collectors.joining("、"));
    }

    private static String importTemplateVersionLabel(int version)
    {
        return "V" + version;
    }

    private boolean isBusinessRowBlank(Row row, Map<String, Integer> header)
    {
        return StringUtils.isAllBlank(readText(row, header.get("productType")), readText(row, header.get("isNuclear")),
            readText(row, header.get("workArea")), readText(row, header.get("componentName")),
            readText(row, header.get("witnessPoint")), readText(row, header.get("planProcess")),
            readText(row, header.get("matchOffset")));
    }

    private String readRequiredText(Row row, Integer columnIndex, String fieldName)
    {
        String value = readText(row, columnIndex);
        if (StringUtils.isBlank(value))
        {
            throw new ImportRowException(fieldName, fieldName + "不能为空");
        }
        return value;
    }

    private Integer readRequiredInteger(Row row, Integer columnIndex, String fieldName)
    {
        String value = readRequiredText(row, columnIndex, fieldName);
        if (!value.matches("-?\\d+"))
        {
            throw new ImportRowException(fieldName, fieldName + "必须是整数");
        }
        try
        {
            return Integer.valueOf(value);
        }
        catch (NumberFormatException e)
        {
            throw new ImportRowException(fieldName, fieldName + "超出整数范围");
        }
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
        String rawValue = new DataFormatter().formatCellValue(cell);
        return normalizeText(rawValue);
    }

    /**
     * 规范化普通导入文本；匹配字段在领域对象规范化时进一步移除空白。
     *
     * @param input 原始输入
     * @return 规范化后的文本
     */
    private String normalizeText(String input)
    {
        return StringUtils.defaultString(BusinessTextNormalizer.normalize(input, BusinessTextMode.TEXT));
    }

    /**
     * 智能查找工作表：优先使用标准名称，降级使用第一个工作表。
     *
     * @param workbook Excel 工作簿
     * @return 工作表
     */
    private Sheet findSheet(Workbook workbook)
    {
        Sheet sheet = workbook.getSheet(SHEET_NAME);
        if (sheet == null && workbook.getNumberOfSheets() > 0)
        {
            sheet = workbook.getSheetAt(0);
            logger.info("未找到工作表[{}]，已使用第一个工作表[{}]", SHEET_NAME, sheet.getSheetName());
        }
        if (sheet == null)
        {
            throw new ServiceException("导入失败：Excel 文件中没有可用的工作表");
        }
        return sheet;
    }

    /**
     * 按系统字典匹配页面或导入值。
     *
     * @param input 输入的字典标签或存储值
     * @param items 启用系统字典项
     * @param fieldName 字段名称
     * @param useDefaultWhenBlank 空值时是否读取字典默认项
     * @return 字典存储值
     */
    private String matchSystemDictValue(String input, List<SysDictData> items, String fieldName,
        boolean useDefaultWhenBlank)
    {
        String value = StringUtils.trimToEmpty(input);
        if (StringUtils.isBlank(value) && useDefaultWhenBlank)
        {
            return items.stream()
                .filter(item -> UserConstants.YES.equals(item.getIsDefault()))
                .map(SysDictData::getDictValue)
                .filter(StringUtils::isNotBlank)
                .findFirst()
                .orElseThrow(() -> new ServiceException(fieldName + "字典未配置默认项"));
        }
        for (SysDictData item : items)
        {
            if (value.equalsIgnoreCase(StringUtils.defaultString(item.getDictValue()))
                || value.equals(StringUtils.defaultString(item.getDictLabel())))
            {
                return item.getDictValue();
            }
        }
        throw new ServiceException(fieldName + "[" + value + "]在系统字典中不存在或已停用");
    }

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
        throw new ServiceException(fieldName + "[" + input + "]只能为0、1、是、否、Y或N");
    }

    private String matchImportSystemDictValue(String input, List<SysDictData> items, String fieldName,
        boolean useDefaultWhenBlank)
    {
        try
        {
            return matchSystemDictValue(input, items, fieldName, useDefaultWhenBlank);
        }
        catch (ServiceException e)
        {
            throw new ImportRowException(fieldName, e.getMessage());
        }
    }

    private Integer parseImportBusinessYesNo(String input, String fieldName)
    {
        String label = StringUtils.trimToEmpty(input);
        if ("是".equals(label))
        {
            return BusinessYesNo.YES.getCode();
        }
        if ("否".equals(label))
        {
            return BusinessYesNo.NO.getCode();
        }
        throw new ImportRowException(fieldName, fieldName + "[" + label + "]不是有效显示名称，可填写：是、否");
    }

    private String matchImportRequiredDictValue(String input, DictContext context, String fieldName)
    {
        try
        {
            return SfImportDictResolver.resolveValueByLabel(input, context.items, fieldName, false);
        }
        catch (ServiceException e)
        {
            throw new ImportRowException(fieldName, e.getMessage());
        }
    }

    private void assertImportDictNotDisabled(String input, DictContext context, String fieldName)
    {
        try
        {
            SfImportDictResolver.findActiveItemByLabel(input, context.items, fieldName);
        }
        catch (ServiceException e)
        {
            throw new ImportRowException(fieldName, e.getMessage());
        }
    }

    private String matchRequiredDictValue(String input, DictContext context, String fieldName)
    {
        String value = StringUtils.trimToEmpty(input);
        SfDictData matched = findDictByValue(value, context.items);
        if (matched == null)
        {
            matched = findDict(value, context.items);
        }
        if (matched == null)
        {
            throw new ServiceException(fieldName + "[" + value + "]在数据字典中不存在，请去数据字典进行维护");
        }
        if (!UserConstants.DICT_NORMAL.equals(matched.getStatus()))
        {
            throw new ServiceException(fieldName + "[" + value + "]在数据字典中已被停用，请去数据字典进行维护");
        }
        return matched.getDictValue();
    }

    private String resolveImportDictValue(String input, DictContext context, String fieldName, String operName,
        ImportParseResult result)
    {
        String value = StringUtils.defaultString(BusinessTextNormalizer.normalize(input, BusinessTextMode.COMPACT));
        SfDictData matched;
        try
        {
            matched = SfImportDictResolver.findActiveItemByLabel(value, context.items, fieldName);
        }
        catch (ServiceException e)
        {
            throw new ImportRowException(fieldName, e.getMessage());
        }
        if (matched != null)
        {
            return matched.getDictValue();
        }
        if (SfImportDictResolver.isExistingStoredValue(value, context.items))
        {
            throw new ImportRowException(fieldName, fieldName + "[" + value
                + "]是数据库存储值，请填写对应显示名称");
        }
        SfDictData created = new SfDictData();
        created.setDictId(context.dictId);
        created.setDictLabel(value);
        // 预检占位值不能占用真实数字编码，否则后续同名数字输入会误命中待新增项。
        created.setDictValue("__pending__:" + java.util.UUID.randomUUID());
        created.setDictSort(nextDictSort(context.items));
        created.setStatus(UserConstants.DICT_NORMAL);
        created.setIsDefault(DICT_NOT_DEFAULT);
        created.setCreateBy(operName);
        context.items.add(created);
        result.pendingDictItems.add(new PendingDictItem(context.dictType, fieldName, created));
        return created.getDictValue();
    }

    private SfDictData findDict(String input, List<SfDictData> items)
    {
        String normalizedInput = BusinessTextNormalizer.normalize(input, BusinessTextMode.COMPACT);
        // 名称优先，避免数字名称被另一字典项的存储编码遮蔽。
        for (SfDictData dict : items)
        {
            if (normalizedInput.equals(BusinessTextNormalizer.normalize(
                    StringUtils.defaultString(dict.getDictLabel()), BusinessTextMode.COMPACT)))
                return dict;
        }
        for (SfDictData dict : items)
        {
            if (normalizedInput.equalsIgnoreCase(BusinessTextNormalizer.normalize(
                    StringUtils.defaultString(dict.getDictValue()), BusinessTextMode.COMPACT)))
                return dict;
        }
        return null;
    }
    /**
     * 仅按字典实际存储值查找字典项。
     *
     * @param input 字典实际存储值
     * @param items 候选字典项
     * @return 匹配的字典项；未匹配时返回 null
     */
    private SfDictData findDictByValue(String input, List<SfDictData> items)
    {
        for (SfDictData dict : items)
        {
            if (input.equalsIgnoreCase(StringUtils.defaultString(dict.getDictValue())))
            {
                return dict;
            }
        }
        return null;
    }

    private DictContext loadDictContext(String dictType, String fieldName)
    {
        SfDictType type = requireBusinessDictType(dictType, fieldName);
        SfDictData queryData = new SfDictData();
        queryData.setDictId(type.getDictId());
        List<SfDictData> items = dictDataService.selectDictDataList(queryData);
        return new DictContext(dictType, type.getDictId(), items == null ? new ArrayList<>() : new ArrayList<>(items));
    }

    /**
     * 校验稳定字典类型编码只对应一个启用字典类型。
     *
     * @param dictType 字典类型编码
     * @param fieldName 业务字段名称
     * @return 唯一且启用的字典类型
     */
    private SfDictType requireBusinessDictType(String dictType, String fieldName)
    {
        SfDictType type;
        try
        {
            type = dictTypeMapper.selectDictTypeByType(dictType);
        }
        catch (TooManyResultsException e)
        {
            throw new ServiceException(fieldName + "字典类型编码重复，请合并为一个字典类型后重试");
        }
        if (type == null || !UserConstants.DICT_NORMAL.equals(type.getStatus()))
        {
            throw new ServiceException(fieldName + "字典类型不存在或已停用，请去数据字典进行维护");
        }
        return type;
    }

    /**
     * 加载启用的系统字典项。
     *
     * @param dictType 系统字典类型
     * @param fieldName 字段名称
     * @return 启用字典项
     */
    private List<SysDictData> loadSystemDicts(String dictType, String fieldName)
    {
        List<SysDictData> items = sysDictTypeService.selectDictDataByType(dictType);
        if (items == null || items.isEmpty())
        {
            throw new ServiceException(fieldName + "字典未配置或无启用项");
        }
        return items;
    }

    private String nextDictValue(List<SfDictData> items)
    {
        Set<String> values = new HashSet<>();
        long max = 0;
        for (SfDictData item : items)
        {
            String value = StringUtils.defaultString(item.getDictValue());
            values.add(value);
            if (value.matches("\\d+"))
            {
                try
                {
                    max = Math.max(max, Long.parseLong(value));
                }
                catch (NumberFormatException ignored)
                {
                    continue;
                }
            }
        }
        long next = max + 1;
        while (values.contains(String.valueOf(next)))
        {
            next++;
        }
        return String.valueOf(next);
    }

    private Long nextDictSort(List<SfDictData> items)
    {
        long max = 0;
        for (SfDictData item : items)
        {
            if (item.getDictSort() != null)
            {
                max = Math.max(max, item.getDictSort());
            }
        }
        return max + 1;
    }

    private void addError(List<Map<String, Object>> errors, String sheetName, int rowNumber, String field,
        String reason, Map<String, Integer> header)
    {
        Map<String, Object> error = new HashMap<>();
        error.put("sheetName", sheetName);
        error.put("rowNumber", rowNumber);
        error.put("field", field);
        error.put("columnName", field);
        Integer columnIndex = findImportColumnIndex(header, field);
        if (columnIndex != null)
        {
            error.put("columnIndex", columnIndex + 1);
        }
        error.put("reason", reason);
        errors.add(error);
    }

    private Integer findImportColumnIndex(Map<String, Integer> header, String fieldName)
    {
        if (header == null || StringUtils.isBlank(fieldName))
        {
            return null;
        }
        Integer direct = header.get(fieldName);
        if (direct != null)
        {
            return direct;
        }
        for (Map.Entry<String, List<String>> entry : IMPORT_HEADERS.entrySet())
        {
            if (entry.getValue().contains(fieldName))
            {
                return header.get(entry.getKey());
            }
        }
        return null;
    }

    /**
     * 生成六字段唯一口径，用于导入文件内重复判断。
     *
     * @param template 模板明细
     * @return 按字段顺序排列的唯一口径
     */
    private List<String> buildMatchKey(SfWitnessPointTemplate template)
    {
        return List.of(template.getProductType(), String.valueOf(template.getIsNuclear()), template.getWorkAreaValue(),
            template.getComponentName(), template.getWitnessPointValue(), template.getPlanProcessValue());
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

    private String dictLabel(DictContext context, String dictValue)
    {
        SfDictData matched = findDictByValue(StringUtils.trimToEmpty(dictValue), context.items);
        return matched == null ? "" : StringUtils.trimToEmpty(matched.getDictLabel());
    }

    /**
     * 断言模板明细未被厂内见证计划引用。
     *
     * 输入：模板明细ID。
     * 输出：无返回；被引用时抛出业务异常。
     * 约束：ponytail: 当前厂内见证计划引用表尚未落地，后续接入时在此补充真实查询。
     */
    private void assertTemplateNotReferenced(Long templateId)
    {
    }

    private static class DictContext
    {
        private final String dictType;

        private final Long dictId;

        private final List<SfDictData> items;

        private DictContext(String dictType, Long dictId, List<SfDictData> items)
        {
            this.dictType = dictType;
            this.dictId = dictId;
            this.items = items;
        }
    }

    /**
     * 导入解析阶段待创建的字典项。
     *
     * 输入：稳定字典类型、页面业务名称和已分配编码的字典对象。
     * 输出：供整批校验成功后的统一写入和结果汇总使用。
     * 约束：解析阶段只保存在内存中，不得提前写入数据库。
     */
    private static class PendingDictItem
    {
        private final String dictType;

        private final String dictName;

        private final SfDictData dictData;

        private final List<Integer> rowNumbers = new ArrayList<>();

        private PendingDictItem(String dictType, String dictName, SfDictData dictData)
        {
            this.dictType = dictType;
            this.dictName = dictName;
            this.dictData = dictData;
        }
    }

    private static class ImportConfirmation
    {
        private final Long userId;
        private final String digest;
        private final Set<String> pendingKeys;
        private final long expiresAt = System.currentTimeMillis() + CONFIRMATION_TTL_MILLIS;
        private Map<String, Object> result;

        private ImportConfirmation(Long userId, String digest, Set<String> pendingKeys)
        {
            this.userId = userId;
            this.digest = digest;
            this.pendingKeys = Set.copyOf(pendingKeys);
        }
    }

    private static class ImportParseResult
    {
        private int totalRows;

        private int skippedRows;

        private final List<SfWitnessPointTemplate> validRows = new ArrayList<>();

        private final List<PendingDictItem> pendingDictItems = new ArrayList<>();

        private final List<Map<String, Object>> errors = new ArrayList<>();

        private Map<String, Integer> headerMap;
    }

    private static class ImportRowException extends RuntimeException
    {
        private final String field;

        private ImportRowException(String field, String reason)
        {
            super(reason);
            this.field = field;
        }
    }
}
