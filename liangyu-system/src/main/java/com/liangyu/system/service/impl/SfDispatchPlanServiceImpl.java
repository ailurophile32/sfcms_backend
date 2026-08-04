package com.liangyu.system.service.impl;

import java.io.IOException;
import java.io.UnsupportedEncodingException;
import java.time.DateTimeException;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.Date;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import jakarta.servlet.http.HttpServletResponse;
import org.apache.commons.lang3.StringUtils;
import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.CellType;
import org.apache.poi.ss.usermodel.DataFormatter;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.ss.usermodel.WorkbookFactory;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;
import com.liangyu.common.constant.UserConstants;
import com.liangyu.common.config.serializer.FlexibleDateDeserializer;
import com.liangyu.common.exception.ServiceException;
import com.liangyu.common.exception.UtilException;
import com.liangyu.common.utils.DateUtils;
import com.liangyu.common.utils.file.FileUtils;
import com.liangyu.common.utils.poi.ExcelImportErrorFileUtils;
import com.liangyu.common.utils.poi.ExcelImportErrorFileUtils.ErrorDetail;
import com.liangyu.common.utils.poi.ExcelImportErrorFileUtils.ErrorMark;
import com.liangyu.common.utils.poi.ExcelImportErrorFileUtils.ImportSummary;
import com.liangyu.common.utils.poi.ExcelUtil;
import com.liangyu.system.domain.SfDictData;
import com.liangyu.system.domain.SfDispatchImportLog;
import com.liangyu.system.domain.SfDispatchImportLogError;
import com.liangyu.system.domain.SfDispatchPlan;
import com.liangyu.system.domain.SfDispatchPlanDetail;
import com.liangyu.system.domain.vo.SfDispatchImportErrorVo;
import com.liangyu.system.domain.vo.SfDispatchPlanExportRequest;
import com.liangyu.system.domain.vo.SfDispatchPlanExportVo;
import com.liangyu.system.enums.BusinessYesNo;
import com.liangyu.system.enums.SfDispatchPlanWitnessStatus;
import com.liangyu.system.mapper.SfDispatchImportLogMapper;
import com.liangyu.system.mapper.SfDispatchPlanMapper;
import com.liangyu.system.service.ISfDictDataService;
import com.liangyu.system.service.ISfDispatchPlanService;

/**
 * 生产调度计划 Service 实现。
 *
 * 功能职责：实现生产调度计划查询、建账、复制草稿、软删除、明细维护、Excel 导入和导入日志落库。
 * 输入：页面表单、查询条件、Excel 文件、调度周期、纪要标题和当前操作人。
 * 输出：计划台账、制造作业计划明细、原子导入反馈、错误标注文件和数据库影响行数。
 * 约束：M-03 只维护前序计划数据；五个模板工作表按正式名称或明确别名匹配；
 * 厂内见证计划状态为可编辑的手工标记且默认“-”；计划日期必须为合法日期；
 * 是否监造以 0/1 数值保存。
 *
 * @author codex
 */
@Service
public class SfDispatchPlanServiceImpl implements ISfDispatchPlanService
{
    private static final String MANUFACTURING_SHEET_NAME = "制造作业计划";

    private static final String SUPERVISION_AGREEMENT_HEADER = "是否监造";

    private static final String ACTION_ITEM_SHEET_NAME = "行动项跟踪";

    private static final String EXTERNAL_SERVICE_SHEET_KEY = "外部服务";

    private static final String EQUIPMENT_REPAIR_SHEET_KEY = "设备修理";

    private static final String STAFF_CAPABILITY_SHEET_KEY = "人员能力";

    private static final String WORK_AREA_DICT = "work_area";

    private static final String PLAN_PROCESS_DICT = "plan_process";

    private static final String IMPORT_STATUS_SUCCESS = "0";

    private static final String IMPORT_STATUS_PARTIAL = "1";

    private static final String IMPORT_STATUS_FAILED = "2";

    private static final Map<String, String> IMPORT_STATUS_LABELS = Map.of(
        IMPORT_STATUS_SUCCESS, "成功",
        IMPORT_STATUS_PARTIAL, "部分成功",
        IMPORT_STATUS_FAILED, "失败");

    private static final int MAX_ERROR_ROWS = 100;

    private static final Map<String, List<String>> MANUFACTURING_HEADERS = createManufacturingHeaders();

    private static final List<String> REQUIRED_MANUFACTURING_FIELDS =
        List.of("jobNo", "processName", "planStartDate", "planFinishDate", "isSupervised");

    private static final Map<String, List<String>> IMPORT_SHEETS = createImportSheets();

    private static final Set<String> REQUIRED_SHEET_NAMES = Set.of(ACTION_ITEM_SHEET_NAME);

    @Autowired
    private SfDispatchPlanMapper dispatchPlanMapper;

    @Autowired
    private SfDispatchImportLogMapper importLogMapper;

    @Autowired
    private ISfDictDataService dictDataService;

    /**
     * 查询生产调度计划元数据。
     *
     * @return 状态选项、Excel schema 和字典类型
     */
    @Override
    public Map<String, Object> selectDispatchPlanMeta()
    {
        Map<String, Object> dictTypes = new LinkedHashMap<>();
        dictTypes.put("workArea", WORK_AREA_DICT);

        Map<String, Object> excel = new LinkedHashMap<>();
        excel.put("sheets", buildSheetMeta());

        Map<String, Object> meta = new LinkedHashMap<>();
        meta.put("dictTypes", dictTypes);
        meta.put("isSupervisedOptions", BusinessYesNo.options());
        meta.put("witnessPlanStatusOptions", SfDispatchPlanWitnessStatus.options());
        meta.put("importStatusOptions", List.of(
            option(IMPORT_STATUS_LABELS.get(IMPORT_STATUS_SUCCESS), IMPORT_STATUS_SUCCESS, "success"),
            option(IMPORT_STATUS_LABELS.get(IMPORT_STATUS_PARTIAL), IMPORT_STATUS_PARTIAL, "warning"),
            option(IMPORT_STATUS_LABELS.get(IMPORT_STATUS_FAILED), IMPORT_STATUS_FAILED, "danger")));
        meta.put("excel", excel);
        return meta;
    }

    /**
     * 下载包含五个工作表的导入模板。
     *
     * @param response HTTP 响应
     * @throws IOException 文件写出异常
     */
    @Override
    public void writeImportTemplate(HttpServletResponse response) throws IOException
    {
        response.setContentType("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet");
        FileUtils.setImportTemplateResponseHeader(response, "生产调度计划");
        try (Workbook workbook = new XSSFWorkbook())
        {
            org.apache.poi.ss.usermodel.Font headerFont = workbook.createFont();
            headerFont.setBold(true);
            headerFont.setFontName("Microsoft YaHei");
            headerFont.setColor(org.apache.poi.ss.usermodel.IndexedColors.WHITE.getIndex());
            headerFont.setFontHeightInPoints((short) 11);

            org.apache.poi.ss.usermodel.CellStyle headerStyle = workbook.createCellStyle();
            headerStyle.setFont(headerFont);
            headerStyle.setFillForegroundColor(org.apache.poi.ss.usermodel.IndexedColors.GREY_50_PERCENT.getIndex());
            headerStyle.setFillPattern(org.apache.poi.ss.usermodel.FillPatternType.SOLID_FOREGROUND);
            headerStyle.setAlignment(org.apache.poi.ss.usermodel.HorizontalAlignment.CENTER);
            headerStyle.setVerticalAlignment(org.apache.poi.ss.usermodel.VerticalAlignment.CENTER);
            headerStyle.setBorderLeft(org.apache.poi.ss.usermodel.BorderStyle.THIN);
            headerStyle.setBorderRight(org.apache.poi.ss.usermodel.BorderStyle.THIN);
            headerStyle.setBorderTop(org.apache.poi.ss.usermodel.BorderStyle.THIN);
            headerStyle.setBorderBottom(org.apache.poi.ss.usermodel.BorderStyle.THIN);

            org.apache.poi.ss.usermodel.CellStyle dataStyle = workbook.createCellStyle();
            dataStyle.setBorderLeft(org.apache.poi.ss.usermodel.BorderStyle.THIN);
            dataStyle.setBorderRight(org.apache.poi.ss.usermodel.BorderStyle.THIN);
            dataStyle.setBorderTop(org.apache.poi.ss.usermodel.BorderStyle.THIN);
            dataStyle.setBorderBottom(org.apache.poi.ss.usermodel.BorderStyle.THIN);

            for (String sheetName : IMPORT_SHEETS.keySet())
            {
                Sheet sheet = workbook.createSheet(sheetName);
                sheet.setDisplayGridlines(true);
                if (MANUFACTURING_SHEET_NAME.equals(sheetName))
                {
                    Row header = sheet.createRow(0);
                    header.setHeightInPoints(24);
                    int columnIndex = 0;
                    for (List<String> aliases : MANUFACTURING_HEADERS.values())
                    {
                        Cell cell = header.createCell(columnIndex++);
                        cell.setCellValue(aliases.get(0));
                        cell.setCellStyle(headerStyle);
                    }
                    for (int i = 0; i < columnIndex; i++)
                    {
                        sheet.setColumnWidth(i, 18 * 256);
                    }
                    for (int rowIndex = 1; rowIndex <= 30; rowIndex++)
                    {
                        Row dataRow = sheet.createRow(rowIndex);
                        for (int colIndex = 0; colIndex < columnIndex; colIndex++)
                        {
                            Cell cell = dataRow.createCell(colIndex);
                            cell.setCellStyle(dataStyle);
                        }
                    }
                }
            }
            workbook.write(response.getOutputStream());
        }
    }

    /**
     * 构造制造作业计划字段、标准表头及历史兼容别名。
     *
     * @return 有序制造作业计划表头映射
     */
    private static Map<String, List<String>> createManufacturingHeaders()
    {
        Map<String, List<String>> headers = new LinkedHashMap<>();
        headers.put("jobNo", List.of("工号"));
        headers.put("productType", List.of("产品类型", "产品型号", "机型"));
        headers.put("productionLine", List.of("条线", "生产条线", "作业条线"));
        headers.put("processName", List.of("工序", "工序名称", "具体工序"));
        headers.put("planStartDate", List.of("计划开始日期", "计划开始时间", "开始日期", "计划开始"));
        headers.put("planFinishDate", List.of("计划完工日期", "计划完成日期", "完工日期"));
        headers.put("isSupervised", List.of(SUPERVISION_AGREEMENT_HEADER, "监造协议", "监造"));
        headers.put("workArea", List.of("执行工区", "工区", "责任工区"));
        return headers;
    }

    /**
     * 构造正式工作表名称及历史兼容别名。
     *
     * @return 正式工作表名称到兼容名称的有序映射
     */
    private static Map<String, List<String>> createImportSheets()
    {
        Map<String, List<String>> sheets = new LinkedHashMap<>();
        sheets.put(MANUFACTURING_SHEET_NAME, List.of(MANUFACTURING_SHEET_NAME));
        sheets.put(ACTION_ITEM_SHEET_NAME, List.of(ACTION_ITEM_SHEET_NAME, "行动项"));
        sheets.put(EXTERNAL_SERVICE_SHEET_KEY, List.of(EXTERNAL_SERVICE_SHEET_KEY));
        sheets.put(EQUIPMENT_REPAIR_SHEET_KEY, List.of(EQUIPMENT_REPAIR_SHEET_KEY));
        sheets.put(STAFF_CAPABILITY_SHEET_KEY, List.of(STAFF_CAPABILITY_SHEET_KEY));
        return sheets;
    }

    /**
     * 将五个工作表契约转换为前端导入说明元数据。
     *
     * @return 有序工作表元数据
     */
    private List<Map<String, Object>> buildSheetMeta()
    {
        List<Map<String, Object>> sheets = new ArrayList<>();
        for (Map.Entry<String, List<String>> entry : IMPORT_SHEETS.entrySet())
        {
            Map<String, Object> sheet = new LinkedHashMap<>();
            sheet.put("name", entry.getKey());
            sheet.put("aliases", entry.getValue());
            sheet.put("required", REQUIRED_SHEET_NAMES.contains(entry.getKey()));
            sheet.put("headers",
                MANUFACTURING_SHEET_NAME.equals(entry.getKey()) ? buildManufacturingHeaderMeta() : List.of());
            sheets.add(sheet);
        }
        return sheets;
    }

    /**
     * 将制造作业计划表头契约转换为前端可消费的元数据。
     *
     * @return 有序制造作业计划表头元数据
     */
    private List<Map<String, Object>> buildManufacturingHeaderMeta()
    {
        List<Map<String, Object>> headers = new ArrayList<>();
        for (Map.Entry<String, List<String>> entry : MANUFACTURING_HEADERS.entrySet())
        {
            Map<String, Object> header = new LinkedHashMap<>();
            header.put("field", entry.getKey());
            header.put("label", entry.getValue().get(0));
            header.put("aliases", entry.getValue());
            header.put("required", REQUIRED_MANUFACTURING_FIELDS.contains(entry.getKey()));
            headers.add(header);
        }
        return headers;
    }

    /**
     * 构造状态元数据选项。
     *
     * @param label 显示文本
     * @param value 存储值
     * @param listClass 标签样式
     * @return 状态选项
     */
    private Map<String, Object> option(String label, String value, String listClass)
    {
        Map<String, Object> option = new LinkedHashMap<>();
        option.put("label", label);
        option.put("value", value);
        option.put("listClass", listClass);
        return option;
    }

    /**
     * 返回制造作业计划必填字段编码。
     *
     * @return 必填字段编码列表
     */
    private List<String> requiredManufacturingHeaderFields()
    {
        return REQUIRED_MANUFACTURING_FIELDS;
    }

    /**
     * 返回制造作业计划必填字段的标准表头名称。
     *
     * @return 必填标准表头列表
     */
    private List<String> requiredManufacturingHeaderLabels()
    {
        return REQUIRED_MANUFACTURING_FIELDS.stream()
            .map(field -> MANUFACTURING_HEADERS.get(field).get(0))
            .collect(java.util.stream.Collectors.toList());
    }

    /**
     * 将导入状态存储值转换为后端统一维护的显示文本。
     *
     * @param status 导入状态存储值
     * @return 导入状态显示文本
     */
    private String importStatusLabel(String status)
    {
        return StringUtils.defaultIfBlank(IMPORT_STATUS_LABELS.get(status), status);
    }

    @Override
    public List<SfDispatchPlan> selectDispatchPlanList(SfDispatchPlan plan)
    {
        return dispatchPlanMapper.selectDispatchPlanList(plan);
    }

    /**
     * 查询生产调度计划头信息。
     *
     * @param planId 生产调度计划ID
     * @return 不附带制造作业明细的计划头，明细由分页接口独立查询
     */
    @Override
    public SfDispatchPlan selectDispatchPlanById(Long planId)
    {
        return dispatchPlanMapper.selectDispatchPlanById(planId);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public int insertDispatchPlan(SfDispatchPlan plan, String operName)
    {
        if (plan != null && plan.getMeetingDate() == null)
        {
            plan.setMeetingDate(DateUtils.getNowDate());
        }
        validatePlanForSave(plan);
        assertPlanUnique(plan.getPlanCycle(), plan.getMeetingTitle(), null);
        defaultPlanCounts(plan);
        plan.setCreateBy(operName);
        int rows = dispatchPlanMapper.insertDispatchPlan(plan);
        insertPlanDetails(plan, operName);
        dispatchPlanMapper.refreshDispatchPlanStats(plan.getPlanId(), operName);
        return rows;
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public int updateDispatchPlan(SfDispatchPlan plan, String operName)
    {
        if (plan == null || plan.getPlanId() == null)
        {
            throw new ServiceException("生产调度计划ID不能为空");
        }
        SfDispatchPlan oldPlan = dispatchPlanMapper.selectDispatchPlanById(plan.getPlanId());
        if (oldPlan == null)
        {
            throw new ServiceException("生产调度计划不存在或已删除");
        }
        assertPlanNotReferenced(plan.getPlanId());
        validatePlanForSave(plan);
        assertPlanUnique(plan.getPlanCycle(), plan.getMeetingTitle(), plan.getPlanId());
        plan.setUpdateBy(operName);
        if (plan.getDetails() == null && plan.getDeletedDetailIds() == null)
        {
            return dispatchPlanMapper.updateDispatchPlan(plan);
        }

        List<SfDispatchPlanDetail> details = plan.getDetails() == null ? List.of() : plan.getDetails();
        List<SfDictData> workAreas = details.isEmpty() ? List.of() : loadWorkAreaDicts();
        List<SfDictData> planProcesses = details.isEmpty() ? List.of() : loadPlanProcessDicts();
        Set<Long> submittedDetailIds = new HashSet<>();
        for (SfDispatchPlanDetail detail : details)
        {
            if (detail.getDetailId() == null)
            {
                detail.setPlanId(plan.getPlanId());
                prepareDetailForSave(detail, workAreas, planProcesses, true, operName);
            }
            else
            {
                SfDispatchPlanDetail oldDetail = dispatchPlanMapper.selectDispatchPlanDetailById(detail.getDetailId());
                if (oldDetail == null || !Objects.equals(oldDetail.getPlanId(), plan.getPlanId()))
                {
                    throw new ServiceException("制造作业计划明细不存在或不属于当前计划");
                }
                assertDetailNotReferenced(detail.getDetailId());
                detail.setPlanId(plan.getPlanId());
                if (detail.getWitnessPlanStatus() == null)
                {
                    detail.setWitnessPlanStatus(oldDetail.getWitnessPlanStatus() == null
                        ? SfDispatchPlanDetail.WITNESS_PLAN_STATUS_UNLINKED : oldDetail.getWitnessPlanStatus());
                }
                prepareDetailForSave(detail, workAreas, planProcesses, false, operName);
            }
            if (detail.getDetailId() != null && !submittedDetailIds.add(detail.getDetailId()))
            {
                throw new ServiceException("制造作业计划明细不能重复提交");
            }
        }

        Set<Long> deletedDetailIds = new HashSet<>();
        if (plan.getDeletedDetailIds() != null)
        {
            for (Long detailId : plan.getDeletedDetailIds())
            {
                if (detailId == null || !deletedDetailIds.add(detailId))
                {
                    continue;
                }
                SfDispatchPlanDetail oldDetail = dispatchPlanMapper.selectDispatchPlanDetailById(detailId);
                if (oldDetail == null || !Objects.equals(oldDetail.getPlanId(), plan.getPlanId()))
                {
                    throw new ServiceException("待删除的制造作业计划明细不存在或不属于当前计划");
                }
                if (submittedDetailIds.contains(detailId))
                {
                    throw new ServiceException("制造作业计划明细不能同时修改和删除");
                }
                assertDetailNotReferenced(detailId);
            }
        }

        int rows = dispatchPlanMapper.updateDispatchPlan(plan);
        for (SfDispatchPlanDetail detail : details)
        {
            if (detail.getDetailId() == null)
            {
                dispatchPlanMapper.insertDispatchPlanDetail(detail);
            }
            else
            {
                dispatchPlanMapper.updateDispatchPlanDetail(detail);
            }
        }
        if (!deletedDetailIds.isEmpty())
        {
            dispatchPlanMapper.softDeleteDispatchPlanDetailByIds(deletedDetailIds.toArray(Long[]::new), operName);
        }
        dispatchPlanMapper.refreshDispatchPlanStats(plan.getPlanId(), operName);
        return rows;
    }

    @Override
    public SfDispatchPlan copyDispatchPlan(Long planId)
    {
        SfDispatchPlan sourcePlan = dispatchPlanMapper.selectDispatchPlanById(planId);
        if (sourcePlan == null)
        {
            throw new ServiceException("生产调度计划不存在或已删除");
        }
        SfDispatchPlanDetail query = new SfDispatchPlanDetail();
        query.setPlanId(planId);
        List<SfDispatchPlanDetail> sourceDetails = dispatchPlanMapper.selectDispatchPlanDetailList(query);
        sourcePlan.setPlanId(null);
        sourcePlan.setPlanCycle(null);
        sourcePlan.setMeetingTitle(null);
        sourcePlan.setMeetingDate(DateUtils.getNowDate());
        sourcePlan.setCreateBy(null);
        sourcePlan.setCreateTime(null);
        sourcePlan.setUpdateBy(null);
        sourcePlan.setUpdateTime(null);
        for (SfDispatchPlanDetail detail : sourceDetails)
        {
            detail.setDetailId(null);
            detail.setPlanId(null);
            detail.setWitnessPlanStatus(SfDispatchPlanDetail.WITNESS_PLAN_STATUS_UNLINKED);
            detail.setCreateBy(null);
            detail.setCreateTime(null);
            detail.setUpdateBy(null);
            detail.setUpdateTime(null);
        }
        sourcePlan.setDetails(sourceDetails);
        return sourcePlan;
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public int deleteDispatchPlanByIds(Long[] planIds, String operName)
    {
        if (planIds == null || planIds.length == 0)
        {
            throw new ServiceException("请选择要删除的生产调度计划");
        }
        for (Long planId : planIds)
        {
            assertPlanNotReferenced(planId);
        }
        dispatchPlanMapper.softDeleteDispatchPlanDetailByPlanIds(planIds, operName);
        return dispatchPlanMapper.softDeleteDispatchPlanByIds(planIds, operName);
    }

    @Override
    public List<SfDispatchPlanDetail> selectDispatchPlanDetailList(SfDispatchPlanDetail detail)
    {
        return dispatchPlanMapper.selectDispatchPlanDetailList(detail);
    }

    @Override
    public SfDispatchPlanDetail selectDispatchPlanDetailById(Long detailId)
    {
        return dispatchPlanMapper.selectDispatchPlanDetailById(detailId);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public int updateDispatchPlanDetail(SfDispatchPlanDetail detail, String operName)
    {
        if (detail == null || detail.getDetailId() == null)
        {
            throw new ServiceException("制造作业计划明细ID不能为空");
        }
        SfDispatchPlanDetail oldDetail = dispatchPlanMapper.selectDispatchPlanDetailById(detail.getDetailId());
        if (oldDetail == null)
        {
            throw new ServiceException("制造作业计划明细不存在或已删除");
        }
        assertDetailNotReferenced(detail.getDetailId());
        detail.setPlanId(oldDetail.getPlanId());
        if (detail.getWitnessPlanStatus() == null)
        {
            detail.setWitnessPlanStatus(oldDetail.getWitnessPlanStatus() == null
                ? SfDispatchPlanDetail.WITNESS_PLAN_STATUS_UNLINKED : oldDetail.getWitnessPlanStatus());
        }
        prepareDetailForSave(detail, loadWorkAreaDicts(), loadPlanProcessDicts(), false, operName);
        int rows = dispatchPlanMapper.updateDispatchPlanDetail(detail);
        dispatchPlanMapper.refreshDispatchPlanStats(oldDetail.getPlanId(), operName);
        return rows;
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public int deleteDispatchPlanDetailByIds(Long[] detailIds, String operName)
    {
        if (detailIds == null || detailIds.length == 0)
        {
            throw new ServiceException("请选择要删除的制造作业计划明细");
        }
        Set<Long> planIds = new HashSet<>();
        for (Long detailId : detailIds)
        {
            SfDispatchPlanDetail detail = dispatchPlanMapper.selectDispatchPlanDetailById(detailId);
            if (detail != null)
            {
                assertDetailNotReferenced(detailId);
                planIds.add(detail.getPlanId());
            }
        }
        int rows = dispatchPlanMapper.softDeleteDispatchPlanDetailByIds(detailIds, operName);
        for (Long planId : planIds)
        {
            dispatchPlanMapper.refreshDispatchPlanStats(planId, operName);
        }
        return rows;
    }

    /**
     * 统一导出单计划、多选计划或当前筛选范围，避免前端循环请求产生多个文件和权限口径漂移。
     *
     * @param response HTTP 响应
     * @param request 导出选择与筛选参数
     */
    @Override
    public void exportDispatchPlan(HttpServletResponse response, SfDispatchPlanExportRequest request)
    {
        if (request == null)
        {
            throw new ServiceException("导出参数不能为空");
        }
        List<SfDispatchPlan> selectedPlans = resolveExportPlans(request);
        if (selectedPlans.isEmpty())
        {
            throw new ServiceException(Boolean.TRUE.equals(request.getAll())
                ? "当前筛选条件下没有可导出的生产调度计划" : "请选择要导出的生产调度计划");
        }

        Map<String, String> workAreaLabels = loadWorkAreaDicts().stream()
            .collect(java.util.stream.Collectors.toMap(SfDictData::getDictValue, SfDictData::getDictLabel,
                (left, right) -> left));
        Map<Integer, String> yesNoLabels = Map.of(
            BusinessYesNo.NO.getCode(), BusinessYesNo.NO.getLabel(),
            BusinessYesNo.YES.getCode(), BusinessYesNo.YES.getLabel());
        List<SfDispatchPlanExportVo> rows = buildExportRows(selectedPlans, workAreaLabels, yesNoLabels);
        try
        {
            FileUtils.setAttachmentResponseHeader(response, "生产调度计划明细.xlsx");
        }
        catch (UnsupportedEncodingException e)
        {
            throw new ServiceException("生产调度计划导出文件名编码失败");
        }
        ExcelUtil<SfDispatchPlanExportVo> util = new ExcelUtil<>(SfDispatchPlanExportVo.class);
        util.exportExcel(response, rows, "生产调度计划明细");
    }

    /**
     * 复用既有计划查询，避免为导出新增 SQL；all 场景在内存按页面排序字段稳定排序，显式选择则保留请求顺序。
     */
    private List<SfDispatchPlan> resolveExportPlans(SfDispatchPlanExportRequest request)
    {
        if (Boolean.TRUE.equals(request.getAll()))
        {
            SfDispatchPlan query = new SfDispatchPlan();
            query.setPlanCycle(StringUtils.trimToNull(request.getPlanCycle()));
            query.setMeetingTitle(StringUtils.trimToNull(request.getMeetingTitle()));
            query.setSourceFileName(StringUtils.trimToNull(request.getSourceFileName()));
            query.setFilter(StringUtils.trimToNull(request.getFilter()));
            List<SfDispatchPlan> plans = new ArrayList<>(dispatchPlanMapper.selectDispatchPlanList(query));
            plans.sort(exportPlanComparator(request.getOrderByColumn(), request.getIsAsc()));
            return plans;
        }

        LinkedHashSet<Long> selectedIds = new LinkedHashSet<>();
        addExportIds(selectedIds, request.getPlanId() == null ? null : new Long[] {request.getPlanId()});
        addExportIds(selectedIds, request.getPlanIds());
        addExportIds(selectedIds, request.getIds());
        List<SfDispatchPlan> plans = new ArrayList<>();
        for (Long planId : selectedIds)
        {
            SfDispatchPlan plan = dispatchPlanMapper.selectDispatchPlanById(planId);
            if (plan != null)
            {
                plans.add(plan);
            }
        }
        return plans;
    }

    /**
     * 仅接受页面已有排序字段并在内存排序，既满足全部导出的当前排序，也不向 SQL 透传用户输入。
     */
    private Comparator<SfDispatchPlan> exportPlanComparator(String orderByColumn, String isAsc)
    {
        Comparator<SfDispatchPlan> comparator = switch (StringUtils.trimToEmpty(orderByColumn))
        {
            case "planId" -> Comparator.comparing(SfDispatchPlan::getPlanId,
                Comparator.nullsLast(Comparator.naturalOrder()));
            case "planCycle" -> Comparator.comparing(SfDispatchPlan::getPlanCycle,
                Comparator.nullsLast(String::compareTo));
            case "meetingTitle" -> Comparator.comparing(SfDispatchPlan::getMeetingTitle,
                Comparator.nullsLast(String::compareTo));
            case "meetingDate" -> Comparator.comparing(SfDispatchPlan::getMeetingDate,
                Comparator.nullsLast(Comparator.naturalOrder()));
            case "sourceFileName" -> Comparator.comparing(SfDispatchPlan::getSourceFileName,
                Comparator.nullsLast(String::compareTo));
            case "updateTime" -> Comparator.comparing(SfDispatchPlan::getUpdateTime,
                Comparator.nullsLast(Comparator.naturalOrder()));
            default -> Comparator.comparing(SfDispatchPlan::getCreateTime,
                Comparator.nullsLast(Comparator.naturalOrder()));
        };
        comparator = comparator.thenComparing(SfDispatchPlan::getPlanId,
            Comparator.nullsLast(Comparator.naturalOrder()));
        return "ascending".equalsIgnoreCase(isAsc) || "asc".equalsIgnoreCase(isAsc)
            ? comparator : comparator.reversed();
    }

    /**
     * 复用既有明细查询逐计划组装单 Sheet 行，避免改变 Mapper SQL，同时保留计划来源字段用于追溯。
     */
    private List<SfDispatchPlanExportVo> buildExportRows(List<SfDispatchPlan> plans,
        Map<String, String> workAreaLabels, Map<Integer, String> yesNoLabels)
    {
        List<SfDispatchPlanExportVo> rows = new ArrayList<>();
        Comparator<SfDispatchPlanDetail> detailComparator = Comparator
            .comparing(SfDispatchPlanDetail::getPlanStartDate, Comparator.nullsLast(Comparator.naturalOrder()))
            .thenComparing(SfDispatchPlanDetail::getPlanFinishDate, Comparator.nullsLast(Comparator.naturalOrder()))
            .thenComparing(SfDispatchPlanDetail::getDetailId, Comparator.nullsLast(Comparator.naturalOrder()));
        for (SfDispatchPlan plan : plans)
        {
            SfDispatchPlanDetail query = new SfDispatchPlanDetail();
            query.setPlanId(plan.getPlanId());
            List<SfDispatchPlanDetail> details = new ArrayList<>(dispatchPlanMapper.selectDispatchPlanDetailList(query));
            details.sort(detailComparator);
            for (SfDispatchPlanDetail detail : details)
            {
                SfDispatchPlanExportVo row = new SfDispatchPlanExportVo();
                row.setPlanId(plan.getPlanId());
                row.setPlanCycle(plan.getPlanCycle());
                row.setMeetingTitle(plan.getMeetingTitle());
                row.setMeetingDate(plan.getMeetingDate());
                row.setSourceFileName(plan.getSourceFileName());
                row.setDetailId(detail.getDetailId());
                row.setJobNo(detail.getJobNo());
                row.setProductType(detail.getProductType());
                row.setProductionLine(detail.getProductionLine());
                row.setProcessName(detail.getProcessName());
                row.setPlanStartDate(detail.getPlanStartDate());
                row.setPlanFinishDate(detail.getPlanFinishDate());
                row.setWitnessPlanStatus(detail.getWitnessPlanStatus());
                Integer isSupervised = detail.getIsSupervised();
                row.setIsSupervised(isSupervised == null ? null
                    : yesNoLabels.getOrDefault(isSupervised, String.valueOf(isSupervised)));
                row.setWorkArea(workAreaLabels.getOrDefault(detail.getWorkArea(), detail.getWorkArea()));
                rows.add(row);
            }
        }
        return rows;
    }

    /**
     * planIds 与历史 ids 参数可以同时出现，使用有序集合去重以保持后端参数兼容。
     */
    private void addExportIds(Set<Long> target, Long[] ids)
    {
        if (ids == null)
        {
            return;
        }
        for (Long id : ids)
        {
            if (id != null)
            {
                target.add(id);
            }
        }
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public Map<String, Object> importDispatchPlan(MultipartFile file, String planCycle, String meetingTitle, String operName)
    {
        String normalizedCycle = StringUtils.trimToEmpty(planCycle);
        String normalizedTitle = StringUtils.trimToEmpty(meetingTitle);
        String fileName = getFileName(file);
        List<SfDispatchImportLogError> setupErrors = new ArrayList<>();
        byte[] workbookBytes;
        try
        {
            validateImportFile(file);
            workbookBytes = file.getBytes();
        }
        catch (ServiceException e)
        {
            addError(setupErrors, 0, null, e.getMessage());
            return writeImportLog(null, normalizedCycle, normalizedTitle, fileName, 0, 0, 0, 0,
                IMPORT_STATUS_FAILED, e.getMessage(), setupErrors, operName);
        }
        catch (IOException e)
        {
            addError(setupErrors, 0, null, "导入失败：文件读取失败");
            return writeImportLog(null, normalizedCycle, normalizedTitle, fileName, 0, 0, 0, 0,
                IMPORT_STATUS_FAILED, "文件读取失败", setupErrors, operName);
        }

        if (StringUtils.isBlank(normalizedCycle))
        {
            addError(setupErrors, 0, null, "调度周期不能为空");
        }
        if (StringUtils.isBlank(normalizedTitle))
        {
            addError(setupErrors, 0, null, "纪要标题不能为空");
        }
        if (!setupErrors.isEmpty())
        {
            Map<String, Object> result = writeImportLog(null, normalizedCycle, normalizedTitle, fileName,
                0, 0, 0, 0, IMPORT_STATUS_FAILED, "导入参数不完整", setupErrors, operName);
            attachErrorFile(result, workbookBytes, fileName, List.of(), 0, 0, 0, 0);
            return result;
        }
        if (dispatchPlanMapper.selectDispatchPlanByCycleAndTitle(normalizedCycle, normalizedTitle) != null)
        {
            addError(setupErrors, 0, null, "调度周期[" + normalizedCycle + "]、纪要标题[" + normalizedTitle + "]已存在，禁止重复导入");
            Map<String, Object> result = writeImportLog(null, normalizedCycle, normalizedTitle, fileName,
                0, 0, 0, 0, IMPORT_STATUS_FAILED, "重复导入被禁止", setupErrors, operName);
            attachErrorFile(result, workbookBytes, fileName, List.of(), 0, 0, 0, 0);
            return result;
        }

        ImportParseResult parseResult;
        try
        {
            parseResult = parseImportFile(workbookBytes);
        }
        catch (ServiceException e)
        {
            addError(setupErrors, 0, null, e.getMessage());
            Map<String, Object> result = writeImportLog(null, normalizedCycle, normalizedTitle, fileName,
                0, 0, 0, 0, IMPORT_STATUS_FAILED, e.getMessage(), setupErrors, operName);
            attachErrorFile(result, workbookBytes, fileName, List.of(), 0, 0, 0, 0);
            return result;
        }

        if (!parseResult.responseErrors.isEmpty())
        {
            Map<String, Object> failedResult = writeImportLog(null, normalizedCycle, normalizedTitle, fileName,
                parseResult.totalRows, 0, parseResult.totalRows, 0, IMPORT_STATUS_FAILED,
                "数据校验失败，未导入任何数据；请下载错误文件修改后重新上传", parseResult.logErrors, operName);
            failedResult.put("errors", parseResult.responseErrors);
            failedResult.put("errorCount", parseResult.responseErrors.size());
            attachErrorFile(failedResult, workbookBytes, fileName, parseResult.errorMarks,
                parseResult.totalRows, 0, parseResult.totalRows, 0);
            return failedResult;
        }

        if (parseResult.validRows.isEmpty())
        {
            String remark = parseResult.totalRows == 0 ? "制造作业计划无可导入数据" : "制造作业计划无有效数据";
            Map<String, Object> result = writeImportLog(null, normalizedCycle, normalizedTitle, fileName,
                parseResult.totalRows, 0, 0, 0, IMPORT_STATUS_FAILED, remark, parseResult.logErrors, operName);
            attachErrorFile(result, workbookBytes, fileName, List.of(), parseResult.totalRows, 0, 0, 0);
            return result;
        }

        SfDispatchPlan plan = new SfDispatchPlan();
        plan.setPlanCycle(normalizedCycle);
        plan.setMeetingTitle(normalizedTitle);
        plan.setMeetingDate(DateUtils.getNowDate());
        plan.setSourceFileName(fileName);
        plan.setActionItemCount(parseResult.actionItemCount);
        plan.setExternalServiceCount(parseResult.externalServiceCount);
        plan.setEquipmentRepairCount(parseResult.equipmentRepairCount);
        plan.setStaffCapabilityCount(parseResult.staffCapabilityCount);
        plan.setDetails(parseResult.validRows);
        insertDispatchPlan(plan, operName);

        return writeImportLog(plan.getPlanId(), normalizedCycle, normalizedTitle, fileName, parseResult.totalRows,
            parseResult.validRows.size(), 0, 0, IMPORT_STATUS_SUCCESS, null, parseResult.logErrors, operName);
    }

    /**
     * 在日志ID生成后再制作错误文件，使最终说明 Sheet 能准确记录本次导入日志。
     */
    private void attachErrorFile(Map<String, Object> result, byte[] workbookBytes, String fileName,
        List<ErrorMark> errorMarks, int total, int success, int failed, int skipped)
    {
        try
        {
            Object logIdValue = result.get("logId");
            Long logId = logIdValue instanceof Number ? ((Number) logIdValue).longValue() : null;
            List<ErrorDetail> errorDetails = ExcelImportErrorFileUtils.errorDetailsFrom(result.get("errors"));
            if (errorDetails.isEmpty())
            {
                errorDetails = ExcelImportErrorFileUtils.errorDetailsFrom(result.get("remark"));
            }
            String errorFileName = ExcelImportErrorFileUtils.markAndSave(workbookBytes, fileName, errorMarks,
                new ImportSummary(total, success, failed, skipped, logId), errorDetails);
            result.put("errorFileName", errorFileName);
        }
        catch (UtilException e)
        {
            result.put("message", StringUtils.defaultIfBlank(String.valueOf(result.get("remark")), "导入失败")
                + "；" + e.getMessage());
        }
    }

    private void validatePlanForSave(SfDispatchPlan plan)
    {
        if (plan == null)
        {
            throw new ServiceException("生产调度计划不能为空");
        }
        plan.setPlanCycle(StringUtils.trimToEmpty(plan.getPlanCycle()));
        plan.setMeetingTitle(StringUtils.trimToEmpty(plan.getMeetingTitle()));
        plan.setSourceFileName(StringUtils.trimToNull(plan.getSourceFileName()));
        if (StringUtils.isBlank(plan.getPlanCycle()))
        {
            throw new ServiceException("调度周期不能为空");
        }
        if (StringUtils.isBlank(plan.getMeetingTitle()))
        {
            throw new ServiceException("纪要标题不能为空");
        }
        if (plan.getMeetingDate() == null)
        {
            throw new ServiceException("会议日期不能为空");
        }
    }

    private void assertPlanUnique(String planCycle, String meetingTitle, Long currentPlanId)
    {
        SfDispatchPlan existed = dispatchPlanMapper.selectDispatchPlanByCycleAndTitle(planCycle, meetingTitle);
        if (existed != null && !Objects.equals(existed.getPlanId(), currentPlanId))
        {
            throw new ServiceException("调度周期[" + planCycle + "]、纪要标题[" + meetingTitle + "]已存在");
        }
    }

    private void defaultPlanCounts(SfDispatchPlan plan)
    {
        plan.setManufacturingPlanCount(defaultInt(plan.getManufacturingPlanCount()));
        plan.setActionItemCount(defaultInt(plan.getActionItemCount()));
        plan.setExternalServiceCount(defaultInt(plan.getExternalServiceCount()));
        plan.setEquipmentRepairCount(defaultInt(plan.getEquipmentRepairCount()));
        plan.setStaffCapabilityCount(defaultInt(plan.getStaffCapabilityCount()));
    }

    private Integer defaultInt(Integer value)
    {
        return value == null ? 0 : value;
    }

    private void insertPlanDetails(SfDispatchPlan plan, String operName)
    {
        if (plan.getDetails() == null || plan.getDetails().isEmpty())
        {
            return;
        }
        List<SfDictData> workAreas = loadWorkAreaDicts();
        List<SfDictData> planProcesses = loadPlanProcessDicts();
        for (SfDispatchPlanDetail detail : plan.getDetails())
        {
            detail.setPlanId(plan.getPlanId());
            prepareDetailForSave(detail, workAreas, planProcesses, true, operName);
            dispatchPlanMapper.insertDispatchPlanDetail(detail);
        }
    }

    private void prepareDetailForSave(SfDispatchPlanDetail detail, List<SfDictData> workAreas,
        List<SfDictData> planProcesses,
        boolean create, String operName)
    {
        normalizeDetail(detail);
        detail.setIsSupervised(normalizeSupervised(detail.getIsSupervised()));
        detail.setWorkArea(matchWorkArea(detail.getWorkArea(), workAreas));
        detail.setProcessValue(matchPlanProcessValue(detail.getProcessName(), planProcesses));
        if (create)
        {
            if (detail.getWitnessPlanStatus() == null)
            {
                detail.setWitnessPlanStatus(SfDispatchPlanDetail.WITNESS_PLAN_STATUS_UNLINKED);
            }
            detail.setCreateBy(operName);
        }
        else
        {
            detail.setUpdateBy(operName);
        }
        validateDetail(detail);
    }

    /**
     * 解析原工作簿字节并保留每个具体错误单元格的位置、真实表头和原值。
     */
    private ImportParseResult parseImportFile(byte[] workbookBytes)
    {
        ImportParseResult result = new ImportParseResult();
        List<SfDictData> workAreas = loadWorkAreaDicts();
        List<SfDictData> planProcesses = loadPlanProcessDicts();
        try (Workbook workbook = WorkbookFactory.create(new java.io.ByteArrayInputStream(workbookBytes)))
        {
            Map<String, Sheet> importSheets = new LinkedHashMap<>();
            List<String> missingSheets = new ArrayList<>();
            for (Map.Entry<String, List<String>> entry : IMPORT_SHEETS.entrySet())
            {
                Sheet sheet = findSheet(workbook, entry.getValue());
                if (sheet == null && MANUFACTURING_SHEET_NAME.equals(entry.getKey()))
                {
                    sheet = findManufacturingSheet(workbook);
                }
                if (sheet == null && REQUIRED_SHEET_NAMES.contains(entry.getKey()))
                {
                    missingSheets.add(entry.getKey());
                }
                else if (sheet != null)
                {
                    importSheets.put(entry.getKey(), sheet);
                }
            }
            if (!missingSheets.isEmpty())
            {
                throw new ServiceException("导入失败：缺少工作表“" + String.join("、", missingSheets) + "”，请更换正确模板文件");
            }
            Sheet manufacturingSheet = importSheets.get(MANUFACTURING_SHEET_NAME);
            result.actionItemCount = countSheetBusinessRows(importSheets.get(ACTION_ITEM_SHEET_NAME));
            result.externalServiceCount = countSheetBusinessRows(importSheets.get(EXTERNAL_SERVICE_SHEET_KEY));
            result.equipmentRepairCount = countSheetBusinessRows(importSheets.get(EQUIPMENT_REPAIR_SHEET_KEY));
            result.staffCapabilityCount = countSheetBusinessRows(importSheets.get(STAFF_CAPABILITY_SHEET_KEY));
            if (manufacturingSheet == null)
            {
                return result;
            }

            HeaderInfo header = findHeader(manufacturingSheet);
            if (header == null)
            {
                throw new ServiceException("导入失败：制造作业计划表头需包含"
                    + String.join("、", requiredManufacturingHeaderLabels()));
            }
            Set<String> importKeys = new HashSet<>();
            int startRow = header.rowIndex + 1;
            for (int i = startRow; i <= manufacturingSheet.getLastRowNum(); i++)
            {
                Row row = manufacturingSheet.getRow(i);
                if (row == null || isBusinessRowBlank(row, header.columns))
                {
                    continue;
                }
                result.totalRows++;
                String jobNo = readText(row, header.columns.get("jobNo"));
                ImportRowParseResult rowResult = parseDetailRow(row, header.columns, workAreas, planProcesses);
                if (!rowResult.hasErrors())
                {
                    String key = buildDetailKey(rowResult.detail);
                    if (!importKeys.add(key))
                    {
                        rowResult.addError("jobNo", header.columns.get("jobNo"), "文件内存在重复制造作业计划明细");
                    }
                }
                if (rowResult.hasErrors())
                {
                    addError(result.logErrors, i + 1, jobNo, rowResult.errorReason());
                    for (CellError cellError : rowResult.cellErrors())
                    {
                        SfDispatchImportErrorVo responseError = new SfDispatchImportErrorVo();
                        responseError.setSheetName(manufacturingSheet.getSheetName());
                        responseError.setRowNumber(i + 1);
                        String columnName = StringUtils.defaultIfBlank(
                            header.names.get(cellError.columnKey()), cellError.columnKey());
                        String originalValue = readText(row, cellError.columnIndex());
                        responseError.setColumnIndex(cellError.columnIndex() + 1);
                        responseError.setColumnKey(cellError.columnKey());
                        responseError.setColumnName(columnName);
                        responseError.setOriginalValue(originalValue);
                        responseError.setMessage(cellError.message());
                        responseError.setJobNo(StringUtils.trimToNull(jobNo));
                        responseError.setReason(cellError.message());
                        if (result.responseErrors.size() < MAX_ERROR_ROWS)
                        {
                            result.responseErrors.add(responseError);
                        }
                        result.errorMarks.add(new ErrorMark(manufacturingSheet.getSheetName(), i,
                            cellError.columnIndex(), header.rowIndex, header.lastColumnIndex,
                            buildErrorExplanation(cellError.columnKey(), columnName, originalValue,
                                cellError.message())));
                    }
                }
                else
                {
                    result.validRows.add(rowResult.detail);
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
     * 为什么在错误文件中补齐字段和值：用户需要直接定位并修正原单元格，不能只看到脱离上下文的校验原因。
     */
    private String buildErrorExplanation(String columnKey, String columnName, String originalValue, String reason)
    {
        String valueDescription = StringUtils.isBlank(originalValue)
            ? "当前值为空"
            : "值“" + originalValue + "”";
        String suggestion = ("planStartDate".equals(columnKey) || "planFinishDate".equals(columnKey))
            && StringUtils.contains(reason, "格式不正确")
                ? "，请按 YYYY-MM-DD 填写"
                : "";
        return columnName + "：" + valueDescription + "，" + reason + suggestion;
    }

    private void validateImportFile(MultipartFile file)
    {
        if (file == null || file.isEmpty())
        {
            throw new ServiceException("导入失败：请选择生产调度计划 Excel 文件");
        }
        String fileName = getFileName(file).toLowerCase();
        if (!fileName.endsWith(".xlsx") && !fileName.endsWith(".xls"))
        {
            throw new ServiceException("导入失败：仅支持 .xlsx 或 .xls 文件");
        }
    }

    private Sheet findSheet(Workbook workbook, List<String> sheetAliases)
    {
        for (String sheetAlias : sheetAliases)
        {
            Sheet exactSheet = workbook.getSheet(sheetAlias);
            if (exactSheet != null)
            {
                return exactSheet;
            }
        }
        return null;
    }

    /**
     * 兼容名称为月份、但首行标题明确标识制造作业计划的真实调度会纪要。
     *
     * @param workbook 待解析工作簿
     * @return 匹配的制造作业计划工作表，未匹配时返回 {@code null}
     */
    private Sheet findManufacturingSheet(Workbook workbook)
    {
        DataFormatter formatter = new DataFormatter();
        for (int i = 0; i < workbook.getNumberOfSheets(); i++)
        {
            Sheet sheet = workbook.getSheetAt(i);
            int titleRowIndex = findFirstNonBlankRowIndex(sheet);
            if (titleRowIndex < 0)
            {
                continue;
            }
            Row titleRow = sheet.getRow(titleRowIndex);
            if (titleRow != null
                && normalizeHeader(formatter.formatCellValue(titleRow.getCell(0))).contains(MANUFACTURING_SHEET_NAME))
            {
                return sheet;
            }
        }
        return null;
    }

    private int countSheetBusinessRows(Sheet sheet)
    {
        if (sheet == null)
        {
            return 0;
        }
        int headerRowIndex = findFirstNonBlankRowIndex(sheet);
        if (headerRowIndex < 0)
        {
            return 0;
        }
        int count = 0;
        for (int i = headerRowIndex + 1; i <= sheet.getLastRowNum(); i++)
        {
            if (!isRowBlank(sheet.getRow(i)))
            {
                count++;
            }
        }
        return count;
    }

    private int findFirstNonBlankRowIndex(Sheet sheet)
    {
        for (int i = 0; i <= sheet.getLastRowNum(); i++)
        {
            if (!isRowBlank(sheet.getRow(i)))
            {
                return i;
            }
        }
        return -1;
    }

    private boolean isRowBlank(Row row)
    {
        if (row == null)
        {
            return true;
        }
        DataFormatter formatter = new DataFormatter();
        for (int i = 0; i < row.getLastCellNum(); i++)
        {
            if (StringUtils.isNotBlank(formatter.formatCellValue(row.getCell(i))))
            {
                return false;
            }
        }
        return true;
    }

    /**
     * 定位制造作业表头并保留真实表头文本，结构化错误不能再用标准名称替代用户文件中的实际列名。
     */
    private HeaderInfo findHeader(Sheet sheet)
    {
        DataFormatter formatter = new DataFormatter();
        for (int i = 0; i <= Math.min(sheet.getLastRowNum(), 9); i++)
        {
            Row row = sheet.getRow(i);
            if (row == null)
            {
                continue;
            }
            HeaderInfo header = new HeaderInfo(i, Math.max(row.getLastCellNum() - 1, findSheetLastColumn(sheet)));
            for (int j = 0; j < row.getLastCellNum(); j++)
            {
                String originalText = StringUtils.trimToEmpty(formatter.formatCellValue(row.getCell(j)));
                putHeader(header, normalizeHeader(originalText), originalText, j);
            }
            if (header.columns.keySet().containsAll(requiredManufacturingHeaderFields()))
            {
                return header;
            }
        }
        return null;
    }

    private void putHeader(HeaderInfo header, String text, String originalText, int columnIndex)
    {
        for (Map.Entry<String, List<String>> entry : MANUFACTURING_HEADERS.entrySet())
        {
            if (entry.getValue().contains(text))
            {
                if (SUPERVISION_AGREEMENT_HEADER.equals(text))
                {
                    // 同时存在新旧表头时以“监造协议”为准，避免把“否”等旧列值误判为存在协议。
                    header.columns.put(entry.getKey(), columnIndex);
                    header.columns.put(SUPERVISION_AGREEMENT_HEADER, columnIndex);
                    header.names.put(entry.getKey(), originalText);
                }
                else if (!header.columns.containsKey(entry.getKey()))
                {
                    header.columns.put(entry.getKey(), columnIndex);
                    header.names.put(entry.getKey(), originalText);
                }
                return;
            }
        }
    }

    private int findSheetLastColumn(Sheet sheet)
    {
        int lastColumn = -1;
        for (Row row : sheet)
        {
            lastColumn = Math.max(lastColumn, row.getLastCellNum() - 1);
        }
        return lastColumn;
    }

    private ImportRowParseResult parseDetailRow(Row row, Map<String, Integer> header, List<SfDictData> workAreas,
        List<SfDictData> planProcesses)
    {
        ImportRowParseResult result = new ImportRowParseResult();
        SfDispatchPlanDetail detail = result.detail;
        detail.setJobNo(readText(row, header.get("jobNo")));
        detail.setProductType(readText(row, header.get("productType")));
        detail.setProductionLine(readText(row, header.get("productionLine")));
        detail.setProcessName(readText(row, header.get("processName")));
        try
        {
            detail.setPlanStartDate(readDate(row, header.get("planStartDate"), "计划开始日期"));
        }
        catch (ServiceException e)
        {
            result.addError("planStartDate", header.get("planStartDate"), e.getMessage());
        }
        try
        {
            detail.setPlanFinishDate(readDate(row, header.get("planFinishDate"), "计划完工日期"));
        }
        catch (ServiceException e)
        {
            result.addError("planFinishDate", header.get("planFinishDate"), e.getMessage());
        }
        String supervisedText = readText(row, header.get("isSupervised"));
        if (header.containsKey(SUPERVISION_AGREEMENT_HEADER))
        {
            // “监造协议”记录协议存在性而非 Y/N，按业务确认仅以是否为空转换。
            supervisedText = StringUtils.isBlank(supervisedText) ? "否" : "是";
        }
        try
        {
            detail.setIsSupervised(normalizeSupervised(supervisedText));
        }
        catch (ServiceException e)
        {
            result.addError("isSupervised", header.get("isSupervised"), e.getMessage());
        }
        try
        {
            detail.setWorkArea(matchWorkArea(readText(row, header.get("workArea")), workAreas));
        }
        catch (ServiceException e)
        {
            result.addError("workArea", header.get("workArea"), e.getMessage());
        }
        detail.setWitnessPlanStatus(SfDispatchPlanDetail.WITNESS_PLAN_STATUS_UNLINKED);
        normalizeDetail(detail);
        try
        {
            detail.setProcessValue(matchPlanProcessValue(detail.getProcessName(), planProcesses));
        }
        catch (ServiceException e)
        {
            result.addError("processName", header.get("processName"), e.getMessage());
        }
        validateImportDetail(result, header);
        return result;
    }

    /**
     * 收集导入明细中全部可识别的必填和日期先后错误。
     *
     * @param result 当前行解析结果
     * @param header 字段到零基列号的映射
     */
    private void validateImportDetail(ImportRowParseResult result, Map<String, Integer> header)
    {
        SfDispatchPlanDetail detail = result.detail;
        if (StringUtils.isBlank(detail.getJobNo()))
        {
            result.addError("jobNo", header.get("jobNo"), "工号不能为空");
        }
        if (StringUtils.isBlank(detail.getProcessName()))
        {
            result.addError("processName", header.get("processName"), "工序不能为空");
        }
        if (detail.getPlanStartDate() == null && !result.hasError(header.get("planStartDate")))
        {
            result.addError("planStartDate", header.get("planStartDate"), "计划开始日期不能为空");
        }
        if (detail.getPlanFinishDate() == null && !result.hasError(header.get("planFinishDate")))
        {
            result.addError("planFinishDate", header.get("planFinishDate"), "计划完工日期不能为空");
        }
        if (detail.getPlanStartDate() != null && detail.getPlanFinishDate() != null
            && detail.getPlanFinishDate().before(detail.getPlanStartDate()))
        {
            result.addError("planFinishDate", header.get("planFinishDate"), "计划完工日期不能早于计划开始日期");
        }
        if (detail.getIsSupervised() == null && !result.hasError(header.get("isSupervised")))
        {
            result.addError("isSupervised", header.get("isSupervised"), "是否监造不能为空");
        }
    }

    private boolean isBusinessRowBlank(Row row, Map<String, Integer> header)
    {
        return StringUtils.isAllBlank(
            readText(row, header.get("jobNo")),
            readText(row, header.get("processName")),
            readText(row, header.get("planStartDate")),
            readText(row, header.get("planFinishDate")),
            readText(row, header.get("isSupervised")),
            readText(row, header.get("productType")),
            readText(row, header.get("productionLine")),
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
        if (cell.getCellType() == CellType.NUMERIC)
        {
            if (ExcelUtil.isDateCell(cell))
            {
                return cell.getDateCellValue();
            }
            throw new ServiceException(columnName + "格式不正确");
        }
        String text = readText(row, columnIndex);
        if (StringUtils.isBlank(text))
        {
            return null;
        }
        try
        {
            return FlexibleDateDeserializer.parse(text, ZoneId.systemDefault());
        }
        catch (DateTimeException e)
        {
            throw new ServiceException(columnName + "格式不正确");
        }
    }

    private void normalizeDetail(SfDispatchPlanDetail detail)
    {
        detail.setJobNo(StringUtils.trimToEmpty(detail.getJobNo()));
        detail.setProductType(StringUtils.trimToNull(detail.getProductType()));
        detail.setProductionLine(StringUtils.trimToNull(detail.getProductionLine()));
        detail.setProcessName(StringUtils.trimToEmpty(detail.getProcessName()));
        detail.setProcessValue(StringUtils.trimToEmpty(detail.getProcessValue()));
        detail.setWorkArea(StringUtils.trimToNull(detail.getWorkArea()));
    }

    private void validateDetail(SfDispatchPlanDetail detail)
    {
        if (StringUtils.isBlank(detail.getJobNo()))
        {
            throw new ServiceException("工号不能为空");
        }
        if (StringUtils.isBlank(detail.getProcessName()))
        {
            throw new ServiceException("工序不能为空");
        }
        if (detail.getPlanStartDate() == null)
        {
            throw new ServiceException("计划开始日期不能为空");
        }
        if (detail.getPlanFinishDate() == null)
        {
            throw new ServiceException("计划完工日期不能为空");
        }
        if (BusinessYesNo.parseCode(detail.getIsSupervised()) == null)
        {
            throw new ServiceException("是否监造只能为0或1");
        }
        if (SfDispatchPlanWitnessStatus.fromCode(detail.getWitnessPlanStatus()) == null)
        {
            throw new ServiceException("厂内见证计划状态只能选择“-”或“已创建”");
        }
        if (detail.getPlanFinishDate().before(detail.getPlanStartDate()))
        {
            throw new ServiceException("计划完工日期不能早于计划开始日期");
        }
    }

    /**
     * Normalize “是否监造” to numeric 0/1.
     */
    private Integer normalizeSupervised(Object value)
    {
        Integer code = BusinessYesNo.parseCode(value);
        if (code != null)
        {
            return code;
        }
        if (value == null)
        {
            return BusinessYesNo.NO.getCode();
        }
        String text = StringUtils.trimToEmpty(String.valueOf(value));
        if ("已签订".equals(text))
        {
            return BusinessYesNo.YES.getCode();
        }
        if ("未签订".equals(text))
        {
            return BusinessYesNo.NO.getCode();
        }
        return StringUtils.isBlank(text) ? BusinessYesNo.NO.getCode()
            : throwInvalidSupervised(text);
    }

    private Integer throwInvalidSupervised(String text)
    {
        throw new ServiceException("是否监造[" + text + "]只能为0、1、是、否、Y、N、已签订或未签订");
    }

    private List<SfDictData> loadWorkAreaDicts()
    {
        List<SfDictData> workAreas = dictDataService.selectDictDataByDictType(WORK_AREA_DICT);
        return workAreas == null ? new ArrayList<>() : workAreas;
    }

    private List<SfDictData> loadPlanProcessDicts()
    {
        List<SfDictData> planProcesses = dictDataService.selectDictDataByDictType(PLAN_PROCESS_DICT);
        return planProcesses == null ? new ArrayList<>() : planProcesses;
    }

    private String matchWorkArea(String input, List<SfDictData> workAreas)
    {
        String value = StringUtils.trimToNull(input);
        if (StringUtils.isBlank(value))
        {
            return null;
        }
        for (SfDictData dict : workAreas)
        {
            if (value.equalsIgnoreCase(StringUtils.defaultString(dict.getDictValue())))
            {
                return StringUtils.defaultIfBlank(dict.getDictValue(), dict.getDictLabel());
            }
        }
        for (SfDictData dict : workAreas)
        {
            if (value.equals(StringUtils.defaultString(dict.getDictLabel())))
            {
                return StringUtils.defaultIfBlank(dict.getDictValue(), dict.getDictLabel());
            }
        }
        throw new ServiceException("执行工区[" + value + "]在数据字典中不存在或已停用，请先维护工区字典");
    }

    private String matchPlanProcessValue(String input, List<SfDictData> planProcesses)
    {
        String value = StringUtils.trimToEmpty(input);
        if (StringUtils.isBlank(value))
        {
            return "";
        }
        for (SfDictData dict : planProcesses)
        {
            if (UserConstants.DICT_NORMAL.equals(dict.getStatus())
                && value.equalsIgnoreCase(StringUtils.trimToEmpty(dict.getDictValue())))
            {
                return StringUtils.defaultIfBlank(dict.getDictValue(), dict.getDictLabel());
            }
        }
        for (SfDictData dict : planProcesses)
        {
            if (UserConstants.DICT_NORMAL.equals(dict.getStatus())
                && value.equals(StringUtils.defaultString(dict.getDictLabel())))
            {
                return StringUtils.defaultIfBlank(dict.getDictValue(), dict.getDictLabel());
            }
        }
        String availableValues = planProcesses.stream()
            .filter(dict -> UserConstants.DICT_NORMAL.equals(dict.getStatus()))
            .map(dict -> StringUtils.defaultIfBlank(dict.getDictLabel(), dict.getDictValue()))
            .filter(StringUtils::isNotBlank)
            .distinct()
            .reduce((left, right) -> left + "、" + right)
            .orElse("");
        if (StringUtils.isBlank(availableValues))
        {
            throw new ServiceException("工序字典未维护，请先维护有效 plan_process 字典项");
        }
        throw new ServiceException("工序只能填写：" + availableValues);
    }

    private String normalizeHeader(String text)
    {
        return StringUtils.defaultString(text).replaceAll("\\s+", "");
    }

    private String buildDetailKey(SfDispatchPlanDetail detail)
    {
        return detail.getJobNo() + "|" + StringUtils.defaultString(detail.getProductType()) + "|"
            + StringUtils.defaultString(detail.getProductionLine()) + "|" + detail.getProcessName() + "|"
            + dateKey(detail.getPlanStartDate()) + "|" + dateKey(detail.getPlanFinishDate()) + "|"
            + StringUtils.defaultString(detail.getWorkArea());
    }

    private String dateKey(Date date)
    {
        return date == null ? "" : DateUtils.dateTime(date);
    }

    private String getFileName(MultipartFile file)
    {
        if (file == null)
        {
            return "";
        }
        return StringUtils.defaultIfBlank(file.getOriginalFilename(), "unknown.xlsx");
    }

    private void addError(List<SfDispatchImportLogError> errors, int rowNumber, String jobNo, String reason)
    {
        if (errors.size() >= MAX_ERROR_ROWS)
        {
            return;
        }
        SfDispatchImportLogError error = new SfDispatchImportLogError();
        error.setRowNumber(rowNumber);
        error.setJobNo(StringUtils.trimToNull(jobNo));
        error.setReason(StringUtils.left(reason, 500));
        errors.add(error);
    }

    /**
     * 文件级错误没有可定位单元格，仍返回同一结构并以 0 表示不适用的位置，避免旧前端和新前端解析两套 errors。
     */
    private List<SfDispatchImportErrorVo> toResponseErrors(List<SfDispatchImportLogError> errors)
    {
        if (errors == null || errors.isEmpty())
        {
            return List.of();
        }
        List<SfDispatchImportErrorVo> responseErrors = new ArrayList<>();
        for (SfDispatchImportLogError error : errors)
        {
            SfDispatchImportErrorVo responseError = new SfDispatchImportErrorVo();
            responseError.setSheetName("");
            responseError.setRowNumber(error.getRowNumber() == null ? 0 : error.getRowNumber());
            responseError.setColumnIndex(0);
            responseError.setColumnKey("");
            responseError.setColumnName("");
            responseError.setOriginalValue("");
            responseError.setMessage(error.getReason());
            responseError.setJobNo(error.getJobNo());
            responseError.setReason(error.getReason());
            responseErrors.add(responseError);
        }
        return responseErrors;
    }

    private Map<String, Object> writeImportLog(Long planId, String planCycle, String meetingTitle, String fileName,
            int totalRows, int successRows, int failedRows, int skippedRows, String status, String remark,
            List<SfDispatchImportLogError> errors, String operName)
    {
        SfDispatchImportLog log = new SfDispatchImportLog();
        log.setPlanId(planId);
        log.setPlanCycle(planCycle);
        log.setMeetingTitle(meetingTitle);
        log.setFileName(StringUtils.defaultIfBlank(fileName, "unknown.xlsx"));
        log.setTotalRows(totalRows);
        log.setSuccessRows(successRows);
        log.setSkippedRows(skippedRows);
        log.setErrorCount(errors == null ? 0 : errors.size());
        log.setImportStatus(status);
        log.setOperName(operName);
        log.setImportTime(DateUtils.getNowDate());
        log.setRemark(remark);
        importLogMapper.insertDispatchImportLog(log);
        if (errors != null && !errors.isEmpty())
        {
            for (SfDispatchImportLogError error : errors)
            {
                error.setLogId(log.getLogId());
            }
            importLogMapper.batchInsertDispatchImportLogError(errors);
        }

        Map<String, Object> result = new HashMap<>();
        result.put("total", totalRows);
        result.put("success", successRows);
        result.put("failedCount", failedRows);
        result.put("skipped", skippedRows);
        List<SfDispatchImportErrorVo> responseErrors = toResponseErrors(errors);
        result.put("errors", responseErrors);
        result.put("errorCount", responseErrors.size());
        result.put("status", status);
        result.put("failed", IMPORT_STATUS_FAILED.equals(status));
        result.put("statusLabel", importStatusLabel(status));
        result.put("logId", log.getLogId());
        result.put("fileName", log.getFileName());
        result.put("remark", log.getRemark());
        result.put("message", StringUtils.defaultIfBlank(log.getRemark(), importStatusLabel(status)));
        return result;
    }

    /**
     * 检查调度计划是否已被下游业务引用。
     *
     * 输入：生产调度计划ID。
     * 输出：无返回；被引用时抛出业务异常。
     * 约束：有效厂内见证计划引用期间，不得修改或软删除其来源计划。
     */
    private void assertPlanNotReferenced(Long planId)
    {
        if (planId != null && dispatchPlanMapper.countActiveInternalWitnessPlansBySourcePlanId(planId) > 0)
        {
            throw new ServiceException("生产调度计划已被厂内见证计划引用，不能修改或删除");
        }
    }

    /**
     * 检查制造作业计划明细是否已被下游业务引用。
     *
     * 输入：生产调度计划明细ID。
     * 输出：无返回；被引用时抛出业务异常。
     * 约束：有效厂内见证计划引用期间，不得修改或软删除其来源明细。
     */
    private void assertDetailNotReferenced(Long detailId)
    {
        if (detailId != null && dispatchPlanMapper.countActiveInternalWitnessPlansBySourceDetailId(detailId) > 0)
        {
            throw new ServiceException("制造作业计划明细已被厂内见证计划引用，不能修改或删除");
        }
    }

    private static class ImportParseResult
    {
        private int totalRows;

        private int actionItemCount;

        private int externalServiceCount;

        private int equipmentRepairCount;

        private int staffCapabilityCount;

        private final List<SfDispatchPlanDetail> validRows = new ArrayList<>();

        /** 数据库仍只保存现有行级聚合错误对象。 */
        private final List<SfDispatchImportLogError> logErrors = new ArrayList<>();

        /** 结构化位置仅保留在响应内存模型中。 */
        private final List<SfDispatchImportErrorVo> responseErrors = new ArrayList<>();

        private final List<ErrorMark> errorMarks = new ArrayList<>();
    }

    private static class HeaderInfo
    {
        private final int rowIndex;

        private final int lastColumnIndex;

        private final Map<String, Integer> columns = new HashMap<>();

        private final Map<String, String> names = new HashMap<>();

        private HeaderInfo(int rowIndex, int lastColumnIndex)
        {
            this.rowIndex = rowIndex;
            this.lastColumnIndex = lastColumnIndex;
        }
    }

    /**
     * 单行制造作业计划解析结果。
     *
     * 功能职责：保留解析后的明细及按错误列聚合的全部校验原因。
     * 输入：生产调度导入行的字段转换和校验结果。
     * 输出：有效明细或错误列、错误原因集合。
     * 约束：列号使用 POI 零基坐标，错误原因保持首次发现顺序。
     */
    private static class ImportRowParseResult
    {
        private final SfDispatchPlanDetail detail = new SfDispatchPlanDetail();

        private final List<CellError> errors = new ArrayList<>();

        private void addError(String columnKey, Integer columnIndex, String reason)
        {
            int safeColumnIndex = columnIndex == null ? -1 : columnIndex;
            if (safeColumnIndex < 0 || StringUtils.isBlank(reason))
            {
                return;
            }
            CellError error = new CellError(safeColumnIndex, columnKey, reason);
            if (!errors.contains(error))
            {
                errors.add(error);
            }
        }

        private boolean hasError(Integer columnIndex)
        {
            int safeColumnIndex = columnIndex == null ? -1 : columnIndex;
            return errors.stream().anyMatch(error -> error.columnIndex() == safeColumnIndex);
        }

        private boolean hasErrors()
        {
            return !errors.isEmpty();
        }

        private List<CellError> cellErrors()
        {
            return errors;
        }

        private String errorReason()
        {
            Set<String> reasons = new LinkedHashSet<>();
            errors.forEach(error -> reasons.add(error.message()));
            return String.join("；", reasons);
        }
    }

    private record CellError(int columnIndex, String columnKey, String message)
    {
    }
}
