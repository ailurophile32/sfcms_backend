package com.liangyu.system.service.impl;

import com.liangyu.system.mapper.SysUserMapper;

import java.io.IOException;
import java.io.UnsupportedEncodingException;
import java.time.DateTimeException;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Arrays;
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
import java.util.function.Function;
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
import com.liangyu.common.utils.poi.CurrentViewExcelExporter;
import com.liangyu.common.utils.poi.ExcelUtil;
import com.liangyu.common.utils.text.BusinessTextNormalizer;
import com.liangyu.system.domain.SfDictData;
import com.liangyu.system.domain.SfDispatchImportLog;
import com.liangyu.system.domain.SfDispatchImportLogError;
import com.liangyu.system.domain.SfDispatchPlan;
import com.liangyu.system.domain.SfDispatchPlanDetail;
import com.liangyu.system.domain.vo.CurrentViewExportScope;
import com.liangyu.system.domain.vo.ExportViewColumn;
import com.liangyu.system.domain.vo.SfDispatchImportErrorVo;
import com.liangyu.system.domain.vo.SfDispatchPlanCurrentViewExportRequest;
import com.liangyu.system.domain.vo.SfDispatchPlanExportRequest;
import com.liangyu.system.domain.vo.SfDispatchPlanExportVo;
import com.liangyu.system.enums.SfDispatchImportStatus;
import com.liangyu.system.enums.SfDispatchPlanWitnessStatus;
import com.liangyu.system.mapper.SfDispatchImportLogMapper;
import com.liangyu.system.mapper.SfDispatchPlanMapper;
import com.liangyu.system.service.ISfDictDataService;
import com.liangyu.system.service.ISfDispatchPlanService;
import com.liangyu.system.service.ISfSupervisionAgreementService;
import com.liangyu.system.utils.SfImportDictResolver;

/**
 * 生产调度计划 Service 实现。
 *
 * 功能职责：实现生产调度计划查询、建账、复制草稿、软删除、明细维护、Excel 导入和导入日志落库。
 * 输入：页面表单、查询条件、Excel 文件、调度周期、纪要标题和当前操作人。
 * 输出：计划台账、制造作业计划明细、原子导入反馈、错误标注文件和数据库影响行数。
 * 约束：M-03 只维护前序计划数据；制造作业计划为核心业务表；
 * 厂内见证计划状态为可编辑的手工标记且默认“-”；计划日期必须为合法日期。
 *
 * @author codex
 */
@Service
public class SfDispatchPlanServiceImpl implements ISfDispatchPlanService
{
    @org.springframework.beans.factory.annotation.Autowired
    private com.liangyu.system.service.impl.SfImportTemplateService importTemplateService;

    /** 导入模板版本，模板表头或结构变化时提升，文件名随之变为 {业务名}导入模板_v{版本}.xlsx。 */
    private static final int IMPORT_TEMPLATE_VERSION = 2;

    private static final String MANUFACTURING_SHEET_NAME = "制造作业计划";

    private static final String ACTION_ITEM_SHEET_NAME = "行动项跟踪";

    private static final String LEGACY_ACTION_ITEM_SHEET_NAME = "行动项";

    private static final String EXTERNAL_SERVICE_SHEET_KEY = "外部服务";

    private static final String EQUIPMENT_REPAIR_SHEET_KEY = "设备修理";

    private static final String STAFF_CAPABILITY_SHEET_KEY = "人员能力";

    private static final String WORK_AREA_DICT = "work_area";

    private static final String PLAN_PROCESS_DICT = "plan_process";

    private static final int MAX_ERROR_ROWS = 100;

    private static final Map<String, List<String>> MANUFACTURING_HEADERS = createManufacturingHeaders();

    private static final Map<String, String> MANUFACTURING_HEADER_COMMENTS = createManufacturingHeaderComments();

    private static final List<String> REQUIRED_MANUFACTURING_FIELDS =
        List.of("jobNo", "productionLine", "processName", "workArea", "planStartDate", "planFinishDate");

    private static final Set<String> MANUFACTURING_DATE_FIELDS = Set.of("planStartDate", "planFinishDate");

    private static final Map<String, List<String>> IMPORT_SHEETS = createImportSheets();

    private static final Set<String> REQUIRED_SHEET_NAMES = Set.of();

    @Autowired
    private com.liangyu.system.mapper.SfPlanImportSyncMapper planImportSyncMapper;

    @Autowired
    private CurrentViewExportColumnTitleResolver currentViewExportColumnTitleResolver;

    @Autowired
    private SysUserMapper auditUserMapper;

    @Autowired
    private SfDispatchPlanMapper dispatchPlanMapper;

    @Autowired
    private SfDispatchImportLogMapper importLogMapper;

    @Autowired
    private ISfDictDataService dictDataService;

    /** 制造作业明细工号变化会改变监造协议的见证计划分解情况。 */
    @Autowired
    private ISfSupervisionAgreementService supervisionAgreementService;

    @Autowired
    private PlatformTransactionManager transactionManager;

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
        meta.put("witnessPlanStatusOptions", SfDispatchPlanWitnessStatus.options());
        meta.put("importStatusOptions", SfDispatchImportStatus.options());
        meta.put("excel", excel);
        return meta;
    }

    /**
     * 下载包含制造作业计划及填写说明的导入模板。
     *
     * @param response HTTP 响应
     * @throws IOException 文件写出异常
     */
    @Override
    public void writeImportTemplate(HttpServletResponse response) throws IOException
    {
        response.setContentType("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet");
        FileUtils.setImportTemplateResponseHeader(response, "生产调度计划", IMPORT_TEMPLATE_VERSION);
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
            org.apache.poi.ss.usermodel.CellStyle dateStyle = workbook.createCellStyle();
            dateStyle.cloneStyleFrom(dataStyle);
            dateStyle.setDataFormat(workbook.getCreationHelper().createDataFormat().getFormat("yyyy-MM-dd"));

            Sheet sheet = workbook.createSheet(java.time.LocalDate.now().getMonthValue() + "月");
            sheet.setDisplayGridlines(true);
            Row header = sheet.createRow(0);
            header.setHeightInPoints(24);
            Set<Integer> dateColumnIndexes = new HashSet<>();
            int columnIndex = 0;
            for (Map.Entry<String, List<String>> entry : MANUFACTURING_HEADERS.entrySet())
            {
                if (MANUFACTURING_DATE_FIELDS.contains(entry.getKey()))
                {
                    dateColumnIndexes.add(columnIndex);
                    sheet.setDefaultColumnStyle(columnIndex, dateStyle);
                }
                Cell cell = header.createCell(columnIndex++);
                cell.setCellValue(entry.getValue().get(0));
                cell.setCellStyle(headerStyle);
                ExcelUtil.addCellComment(cell, MANUFACTURING_HEADER_COMMENTS.get(entry.getKey()));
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
                    cell.setCellStyle(dateColumnIndexes.contains(colIndex) ? dateStyle : dataStyle);
                }
            }
            importTemplateService.decorate(workbook, "dispatch");
            workbook.write(response.getOutputStream());
        }
    }

    /**
     * 构造制造作业计划字段及标准表头。
     *
     * @return 有序制造作业计划表头映射
     */
    private static Map<String, List<String>> createManufacturingHeaders()
    {
        Map<String, List<String>> headers = new LinkedHashMap<>();
        headers.put("jobNo", List.of("项目工号", "工号"));
        headers.put("productType", List.of("产品类型", "机型路线"));
        headers.put("productionLine", List.of("部件名称", "部件", "条线"));
        headers.put("processName", List.of("工序名称", "工序", "作业计划工序"));
        headers.put("planStartDate", List.of("计划开始日期", "计划开始"));
        headers.put("planFinishDate", List.of("计划完工日期", "完工日期", "计划完工", "计划完成日期"));
        headers.put("workArea", List.of("工区", "执行工区"));
        return headers;
    }

    /**
     * 构造正式工作表名称映射。
     *
     * @return 正式工作表名称的有序映射
     */
    private static Map<String, String> createManufacturingHeaderComments()
    {
        Map<String, String> comments = new LinkedHashMap<>();
        comments.put("jobNo", "必填，填写制造作业计划对应工号。");
        comments.put("processName", "选填，仅可填写系统维护的作业计划工序。");
        comments.put("planStartDate", "选填，填写日期格式 yyyy-MM-dd；非日期文字原样保存为计划开始原文。");
        comments.put("planFinishDate", "选填，填写日期格式 yyyy-MM-dd，且不能早于计划开始日期；非日期文字（如“已完工”）原样保存为计划完工原文。");
        comments.put("workArea", "仅可填写系统维护的工区；空白时不绑定执行工区。");
        return comments;
    }

    private static Map<String, List<String>> createImportSheets()
    {
        Map<String, List<String>> sheets = new LinkedHashMap<>();
        sheets.put(MANUFACTURING_SHEET_NAME, List.of(MANUFACTURING_SHEET_NAME));
        sheets.put(ACTION_ITEM_SHEET_NAME, List.of(ACTION_ITEM_SHEET_NAME, LEGACY_ACTION_ITEM_SHEET_NAME));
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
            header.put("comment", MANUFACTURING_HEADER_COMMENTS.get(entry.getKey()));
            headers.add(header);
        }
        return headers;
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
        return StringUtils.defaultIfBlank(SfDispatchImportStatus.labelOf(status), status);
    }

    private String witnessPlanStatusLabel(Integer status)
    {
        if (status == null)
        {
            return null;
        }
        SfDispatchPlanWitnessStatus value = SfDispatchPlanWitnessStatus.fromCode(status);
        return value == null ? String.valueOf(status) : value.getLabel();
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
        plan.setImportedFlag(0);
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
        // 导入允许相同录入日期/标题的独立计划；其后编辑不能再次套用人工新增的唯一性限制。
        if (!Integer.valueOf(1).equals(oldPlan.getImportedFlag()))
            assertPlanUnique(plan.getPlanCycle(), plan.getMeetingTitle(), plan.getPlanId());
        plan.setUpdateBy(operName);
        if (plan.getDetails() == null && plan.getDeletedDetailIds() == null)
        {
            return dispatchPlanMapper.updateDispatchPlan(plan);
        }

        List<SfDispatchPlanDetail> details = plan.getDetails() == null ? List.of() : plan.getDetails();
        // 新增、修改前后及删除明细的工号都可能改变监造协议分解情况。
        Set<String> affectedJobNos = new HashSet<>();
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
                affectedJobNos.add(oldDetail.getJobNo());
                detail.setPlanId(plan.getPlanId());
                if (detail.getWitnessPlanStatus() == null)
                {
                    detail.setWitnessPlanStatus(oldDetail.getWitnessPlanStatus() == null
                        ? SfDispatchPlanWitnessStatus.UNLINKED.getCode() : oldDetail.getWitnessPlanStatus());
                }
                prepareDetailForSave(detail, workAreas, planProcesses, false, operName);
            }
            affectedJobNos.add(detail.getJobNo());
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
                affectedJobNos.add(oldDetail.getJobNo());
            }
        }

        int rows = dispatchPlanMapper.updateDispatchPlan(plan);
        for (SfDispatchPlanDetail detail : details)
        {
            if (detail.getDetailId() == null)
            {
                if (dispatchPlanMapper.insertDispatchPlanDetail(detail) <= 0) throw new ServiceException("调度计划明细未成功写入");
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
        supervisionAgreementService.refreshDecomposeStatusByJobNos(affectedJobNos);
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
            detail.setWitnessPlanStatus(SfDispatchPlanWitnessStatus.UNLINKED.getCode());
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
        Set<String> affectedJobNos = new HashSet<>();
        for (Long planId : planIds)
        {
            assertPlanNotReferenced(planId);
            SfDispatchPlanDetail query = new SfDispatchPlanDetail();
            query.setPlanId(planId);
            dispatchPlanMapper.selectDispatchPlanDetailList(query)
                .forEach(detail -> affectedJobNos.add(detail.getJobNo()));
        }
        dispatchPlanMapper.softDeleteDispatchPlanDetailByPlanIds(planIds, operName);
        int rows = dispatchPlanMapper.softDeleteDispatchPlanByIds(planIds, operName);
        supervisionAgreementService.refreshDecomposeStatusByJobNos(affectedJobNos);
        return rows;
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
                ? SfDispatchPlanWitnessStatus.UNLINKED.getCode() : oldDetail.getWitnessPlanStatus());
        }
        prepareDetailForSave(detail, loadWorkAreaDicts(), loadPlanProcessDicts(), false, operName);
        int rows = dispatchPlanMapper.updateDispatchPlanDetail(detail);
        dispatchPlanMapper.refreshDispatchPlanStats(oldDetail.getPlanId(), operName);
        supervisionAgreementService.refreshDecomposeStatusByJobNos(Arrays.asList(oldDetail.getJobNo(), detail.getJobNo()));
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
        Set<String> affectedJobNos = new HashSet<>();
        for (Long detailId : detailIds)
        {
            SfDispatchPlanDetail detail = dispatchPlanMapper.selectDispatchPlanDetailById(detailId);
            if (detail != null)
            {
                assertDetailNotReferenced(detailId);
                planIds.add(detail.getPlanId());
                affectedJobNos.add(detail.getJobNo());
            }
        }
        int rows = dispatchPlanMapper.softDeleteDispatchPlanDetailByIds(detailIds, operName);
        for (Long planId : planIds)
        {
            dispatchPlanMapper.refreshDispatchPlanStats(planId, operName);
        }
        supervisionAgreementService.refreshDecomposeStatusByJobNos(affectedJobNos);
        return rows;
    }

    /**
     * 按当前用户提交的受控列表视图导出生产调度主表或制造作业计划明细。
     *
     * @param response HTTP 响应
     * @param request 当前视图、范围、筛选和排序参数
     */
    @Override
    public void exportCurrentView(HttpServletResponse response, SfDispatchPlanCurrentViewExportRequest request)
    {
        validateCurrentViewRequest(request);
        String tableName = request.getView().getTableName();
        if ("plan-production-schedule".equals(tableName))
        {
            List<CurrentViewExcelExporter.Column<SfDispatchPlan>> columns = resolveCurrentViewColumns(
                request.getView().getColumns(), mainCurrentViewRegistry());
            columns = currentViewExportColumnTitleResolver.resolve(
                request.getView().getTableName(), columns);
            List<SfDispatchPlan> rows = resolveCurrentViewPlans(request);
            if (rows.isEmpty())
            {
                throw badRequest(CurrentViewExportScope.ALL.equals(request.getScope())
                    ? "当前筛选条件下没有可导出的生产调度计划" : "请选择要导出的生产调度计划");
            }
            CurrentViewExcelExporter.export(response, rows, columns, "生产调度计划当前列表", "生产调度计划当前列表.xlsx");
            return;
        }

        Map<String, String> workAreaLabels = loadWorkAreaDicts().stream()
            .collect(java.util.stream.Collectors.toMap(SfDictData::getDictValue, SfDictData::getDictLabel,
                (left, right) -> left, LinkedHashMap::new));
        List<CurrentViewExcelExporter.Column<SfDispatchPlanDetail>> columns = resolveCurrentViewColumns(
            request.getView().getColumns(), detailCurrentViewRegistry(workAreaLabels));
        columns = currentViewExportColumnTitleResolver.resolve(
            request.getView().getTableName(), columns);
        List<SfDispatchPlanDetail> rows = resolveCurrentViewDetails(request);
        if (rows.isEmpty())
        {
            throw badRequest(CurrentViewExportScope.ALL.equals(request.getScope())
                ? "当前筛选条件下没有可导出的制造作业计划明细" : "请选择要导出的制造作业计划明细");
        }
        CurrentViewExcelExporter.export(response, rows, columns, "制造作业计划当前明细", "制造作业计划当前明细.xlsx");
    }

    /** 校验导出范围、表格标识和非空列快照，拒绝未声明字段与不支持的表格。 */
    private void validateCurrentViewRequest(SfDispatchPlanCurrentViewExportRequest request)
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
        if (!"plan-production-schedule".equals(tableName)
            && !"plan-production-schedule-detail".equals(tableName))
        {
            throw badRequest("当前接口不支持表格标识：" + tableName);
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

    /** 按全部或所选范围读取主列表数据，并应用请求中的受控排序。 */
    private List<SfDispatchPlan> resolveCurrentViewPlans(SfDispatchPlanCurrentViewExportRequest request)
    {
        if (CurrentViewExportScope.SELECTED.equals(request.getScope()))
        {
            List<Long> planIds = normalizeSelectedIds(request.getPlanIds(), "生产调度计划");
            SfDispatchPlan query = new SfDispatchPlan();
            query.getParams().put("exportPlanIds", planIds);
            Map<Long, SfDispatchPlan> plansById = new LinkedHashMap<>();
            for (SfDispatchPlan plan : dispatchPlanMapper.selectDispatchPlanList(query))
            {
                plansById.put(plan.getPlanId(), plan);
            }
            List<SfDispatchPlan> plans = new ArrayList<>();
            for (Long planId : planIds)
            {
                SfDispatchPlan plan = plansById.get(planId);
                if (plan == null)
                {
                    throw badRequest("生产调度计划ID " + planId + " 不存在或已失效");
                }
                plans.add(plan);
            }
            if (StringUtils.isNotBlank(request.getOrderByColumn()))
            {
                plans.sort(currentViewPlanComparator(request.getOrderByColumn(), request.getIsAsc()));
            }
            return plans;
        }

        SfDispatchPlan query = new SfDispatchPlan();
        query.setPlanCycle(StringUtils.trimToNull(request.getPlanCycle()));
        query.setMeetingTitle(StringUtils.trimToNull(request.getMeetingTitle()));
        query.setSourceFileName(StringUtils.trimToNull(request.getSourceFileName()));
        query.setFilter(StringUtils.trimToNull(request.getFilter()));
        List<SfDispatchPlan> plans = new ArrayList<>(dispatchPlanMapper.selectDispatchPlanList(query));
        if (StringUtils.isNotBlank(request.getOrderByColumn()))
        {
            plans.sort(currentViewPlanComparator(request.getOrderByColumn(), request.getIsAsc()));
        }
        return plans;
    }

    /** 按当前计划读取全部或所选明细，并在写文件前完成归属及排序校验。 */
    private List<SfDispatchPlanDetail> resolveCurrentViewDetails(SfDispatchPlanCurrentViewExportRequest request)
    {
        Long planId = request.getPlanId();
        if (planId == null || planId <= 0 || dispatchPlanMapper.selectDispatchPlanById(planId) == null)
        {
            throw badRequest("生产调度计划不存在或已失效");
        }
        if (CurrentViewExportScope.SELECTED.equals(request.getScope()))
        {
            List<Long> detailIds = normalizeSelectedIds(request.getDetailIds(), "制造作业计划明细");
            SfDispatchPlanDetail query = new SfDispatchPlanDetail();
            query.getParams().put("exportDetailIds", detailIds);
            // 所选导出复用列表 SQL 排序，避免勾选顺序覆盖默认日期顺序。
            com.liangyu.system.utils.PlanDetailFilters.order(
                request.getOrderByColumn(), request.getIsAsc(), query.getParams(), true);
            Map<Long, SfDispatchPlanDetail> detailsById = new LinkedHashMap<>();
            for (SfDispatchPlanDetail detail : dispatchPlanMapper.selectDispatchPlanDetailList(query))
            {
                detailsById.put(detail.getDetailId(), detail);
            }
            for (Long detailId : detailIds)
            {
                SfDispatchPlanDetail detail = detailsById.get(detailId);
                if (detail == null)
                {
                    throw badRequest("制造作业计划明细ID " + detailId + " 不存在或已失效");
                }
                if (!Objects.equals(planId, detail.getPlanId()))
                {
                    throw badRequest("制造作业计划明细ID " + detailId + " 不属于当前生产调度计划");
                }
            }
            return new ArrayList<>(detailsById.values());
        }

        SfDispatchPlanDetail query = new SfDispatchPlanDetail();
        query.setPlanId(planId);
        query.setJobNo(StringUtils.trimToNull(request.getJobNo()));
        query.setProductType(StringUtils.trimToNull(request.getProductType()));
        query.setProductionLine(StringUtils.trimToNull(request.getProductionLine()));
        query.setProcessName(StringUtils.trimToNull(request.getProcessName()));
        query.setWitnessPlanStatus(request.getWitnessPlanStatus());
        query.setWorkArea(StringUtils.trimToNull(request.getWorkArea()));
        query.setFilter(StringUtils.trimToNull(request.getFilter()));
        com.liangyu.system.utils.PlanDetailFilters.apply(request.getColumnFilters(), query.getParams(), true, null);
        com.liangyu.system.utils.PlanDetailFilters.order(request.getOrderByColumn(), request.getIsAsc(), query.getParams(), true);
        List<SfDispatchPlanDetail> details = new ArrayList<>(dispatchPlanMapper.selectDispatchPlanDetailList(query));
        return details;
    }

    /** 校验所选主键非空、为正数且不重复，返回保持请求顺序的安全副本。 */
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

    /** 注册生产调度主列表允许导出的字段、服务端标题、默认宽度和值转换。 */
    private Map<String, CurrentViewExcelExporter.Column<SfDispatchPlan>> mainCurrentViewRegistry()
    {
        Map<String, CurrentViewExcelExporter.Column<SfDispatchPlan>> registry = new LinkedHashMap<>();
        registry.put("planCycle", registeredColumn("planCycle", "调度日期", 140, SfDispatchPlan::getPlanCycle));
        registry.put("meetingTitle", registeredColumn("meetingTitle", "纪要标题", 300, SfDispatchPlan::getMeetingTitle));
        registry.put("sourceFileName", registeredColumn("sourceFileName", "来源文件", 240,
            SfDispatchPlan::getSourceFileName));
        registry.put("manufacturingPlanCount", registeredColumn("manufacturingPlanCount", "计划条目", 110,
            SfDispatchPlan::getManufacturingPlanCount));
        registry.put("createTime", registeredColumn("createTime", "导入时间", 180,
            plan -> formatDate(plan.getCreateTime(), "yyyy-MM-dd HH:mm:ss")));
        registry.put("meetingDate", registeredColumn("meetingDate", "会议日期", 140,
            plan -> formatDate(plan.getMeetingDate(), "yyyy-MM-dd")));
        registry.put("remark", registeredColumn("remark", "备注", 240, SfDispatchPlan::getRemark));
        registry.put("updateTime", registeredColumn("updateTime", "更新时间", 180,
            plan -> formatDate(plan.getUpdateTime(), "yyyy-MM-dd HH:mm:ss")));
        CurrentViewAuditColumns.register("plan-production-schedule", registry, auditUserMapper);
        return registry;
    }

    /** 注册制造作业计划明细允许导出的字段、服务端标题、默认宽度和值转换。 */
    private Map<String, CurrentViewExcelExporter.Column<SfDispatchPlanDetail>> detailCurrentViewRegistry(
        Map<String, String> workAreaLabels)
    {
        Map<String, CurrentViewExcelExporter.Column<SfDispatchPlanDetail>> registry = new LinkedHashMap<>();
        registry.put("jobNo", registeredColumn("jobNo", "项目工号", 150, SfDispatchPlanDetail::getJobNo));
        registry.put("productType", registeredColumn("productType", "产品类型", 140,
            SfDispatchPlanDetail::getProductType));
        registry.put("productionLine", registeredColumn("productionLine", "部件名称", 120,
            SfDispatchPlanDetail::getProductionLine));
        registry.put("processName", registeredColumn("processName", "工序名称", 240,
            SfDispatchPlanDetail::getProcessName));
        registry.put("planStartDate", registeredColumn("planStartDate", "计划开始日期", 140,
            detail -> formatDate(detail.getPlanStartDate(), "yyyy-MM-dd")));
        registry.put("planFinishDate", registeredColumn("planFinishDate", "计划完工日期", 240,
            detail -> formatDate(detail.getPlanFinishDate(), "yyyy-MM-dd")));
        registry.put("planStartText", registeredColumn("planStartText", "计划开始原文", 140,
            SfDispatchPlanDetail::getPlanStartText));
        registry.put("planFinishText", registeredColumn("planFinishText", "计划完工原文", 140,
            SfDispatchPlanDetail::getPlanFinishText));
        registry.put("witnessPlanStatus", registeredColumn("witnessPlanStatus", "见证状态", 120,
            detail -> witnessPlanStatusLabel(detail.getWitnessPlanStatus())));
        registry.put("workArea", registeredColumn("workArea", "工区", 140,
            // 历史展示名称可直接保留；无法解析的内部编码不得写入用户文件。
            detail -> workAreaLabels.getOrDefault(detail.getWorkArea(),
                workAreaLabels.containsValue(detail.getWorkArea()) ? detail.getWorkArea() : "")));
        registry.put("remark", registeredColumn("remark", "备注", 240, SfDispatchPlanDetail::getRemark));
        registry.put("updateTime", registeredColumn("updateTime", "更新时间", 180,
            detail -> formatDate(detail.getUpdateTime(), "yyyy-MM-dd HH:mm:ss")));
        registry.put("createTime", registeredColumn("createTime", "创建时间", 180,
            detail -> formatDate(detail.getCreateTime(), "yyyy-MM-dd HH:mm:ss")));
        return registry;
    }

    /** 创建绑定稳定列标识、标题、默认宽度和值提取函数的服务端注册列。 */
    private <T> CurrentViewExcelExporter.Column<T> registeredColumn(String key, String title, int width,
        Function<T, Object> extractor)
    {
        return new CurrentViewExcelExporter.Column<>(key, title, width, extractor);
    }

    /** 按前端最终顺序解析白名单列，并校验空列、重复列、未知列及宽度范围。 */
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

    /** 将主列表允许的排序字段和方向转换为不含动态 SQL 的内存比较器。 */
    private Comparator<SfDispatchPlan> currentViewPlanComparator(String orderByColumn, String isAsc)
    {
        boolean descending = isDescending(isAsc);
        Comparator<SfDispatchPlan> comparator = switch (StringUtils.defaultString(orderByColumn))
        {
            case "planCycle" -> comparingCurrentView(SfDispatchPlan::getPlanCycle, String::compareTo, descending);
            case "meetingTitle" -> comparingCurrentView(SfDispatchPlan::getMeetingTitle, String::compareTo, descending);
            case "sourceFileName" -> comparingCurrentView(SfDispatchPlan::getSourceFileName, String::compareTo, descending);
            case "manufacturingPlanCount" -> comparingCurrentView(SfDispatchPlan::getManufacturingPlanCount,
                Integer::compareTo, descending);
            case "createTime" -> comparingCurrentView(SfDispatchPlan::getCreateTime, Date::compareTo, descending);
            case "meetingDate" -> comparingCurrentView(SfDispatchPlan::getMeetingDate, Date::compareTo, descending);
            case "remark" -> comparingCurrentView(SfDispatchPlan::getRemark, String::compareTo, descending);
            case "updateTime" -> comparingCurrentView(SfDispatchPlan::getUpdateTime, Date::compareTo, descending);
            case "createBy" -> comparingCurrentView(SfDispatchPlan::getCreateBy, String::compareTo, descending);
            case "updateBy" -> comparingCurrentView(SfDispatchPlan::getUpdateBy, String::compareTo, descending);
            default -> throw badRequest("当前主列表不支持排序字段：" + orderByColumn);
        };
        return comparator.thenComparing(SfDispatchPlan::getPlanId, Comparator.nullsLast(Long::compareTo));
    }

    /** 将明细允许的排序字段和方向转换为不含动态 SQL 的内存比较器。 */
    private Comparator<SfDispatchPlanDetail> currentViewDetailComparator(String orderByColumn, String isAsc)
    {
        boolean descending = isDescending(isAsc);
        Comparator<SfDispatchPlanDetail> comparator = switch (StringUtils.defaultString(orderByColumn))
        {
            case "jobNo" -> comparingCurrentView(SfDispatchPlanDetail::getJobNo, String::compareTo, descending);
            case "productType" -> comparingCurrentView(SfDispatchPlanDetail::getProductType, String::compareTo, descending);
            case "productionLine" -> comparingCurrentView(SfDispatchPlanDetail::getProductionLine, String::compareTo, descending);
            case "processName" -> comparingCurrentView(SfDispatchPlanDetail::getProcessName, String::compareTo, descending);
            case "planStartDate" -> comparingCurrentView(SfDispatchPlanDetail::getPlanStartDate, Date::compareTo, descending);
            case "planFinishDate" -> comparingCurrentView(SfDispatchPlanDetail::getPlanFinishDate, Date::compareTo, descending);
            case "planStartText" -> comparingCurrentView(SfDispatchPlanDetail::getPlanStartText, String::compareTo, descending);
            case "planFinishText" -> comparingCurrentView(SfDispatchPlanDetail::getPlanFinishText, String::compareTo, descending);
            case "witnessPlanStatus" -> comparingCurrentView(SfDispatchPlanDetail::getWitnessPlanStatus,
                Integer::compareTo, descending);
            case "workArea" -> comparingCurrentView(SfDispatchPlanDetail::getWorkArea, String::compareTo, descending);
            case "remark" -> comparingCurrentView(SfDispatchPlanDetail::getRemark, String::compareTo, descending);
            case "updateTime" -> comparingCurrentView(SfDispatchPlanDetail::getUpdateTime, Date::compareTo, descending);
            case "createTime" -> comparingCurrentView(SfDispatchPlanDetail::getCreateTime, Date::compareTo, descending);
            default -> throw badRequest("当前明细不支持排序字段：" + orderByColumn);
        };
        return comparator.thenComparing(SfDispatchPlanDetail::getDetailId, Comparator.nullsLast(Long::compareTo));
    }

    /** 创建始终保持空值后置的升降序比较器。 */
    private <T, U> Comparator<T> comparingCurrentView(Function<T, U> extractor, Comparator<U> valueComparator,
        boolean descending)
    {
        Comparator<U> orderedValues = descending ? valueComparator.reversed() : valueComparator;
        return Comparator.comparing(extractor, Comparator.nullsLast(orderedValues));
    }

    /** 校验并解析前端排序方向。 */
    private boolean isDescending(String isAsc)
    {
        String direction = StringUtils.trimToNull(isAsc);
        if (direction == null || "ascending".equalsIgnoreCase(direction) || "asc".equalsIgnoreCase(direction))
        {
            return false;
        }
        if ("descending".equalsIgnoreCase(direction) || "desc".equalsIgnoreCase(direction))
        {
            return true;
        }
        throw badRequest("当前列表不支持排序方向：" + isAsc);
    }

    /** 按给定格式输出日期，空值保持为空字符串。 */
    private String formatDate(Date value, String pattern)
    {
        return value == null ? "" : DateUtils.parseDateToStr(pattern, value);
    }

    /** 创建统一的 HTTP 400 当前视图导出参数异常。 */
    private ServiceException badRequest(String message)
    {
        return new ServiceException(message, HttpStatus.BAD_REQUEST);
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
        List<SfDispatchPlanExportVo> rows = buildExportRows(selectedPlans, workAreaLabels);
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
        Map<String, String> workAreaLabels)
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
                row.setPlanStartText(detail.getPlanStartText());
                row.setPlanFinishText(detail.getPlanFinishText());
                row.setWitnessPlanStatus(witnessPlanStatusLabel(detail.getWitnessPlanStatus()));
                row.setWorkArea(workAreaLabels.getOrDefault(detail.getWorkArea(), detail.getWorkArea()));
                rows.add(row);
            }
        }
        return rows;
    }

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

    /** 只解析、校验完整文件；rows 为内部确认流程使用，失败时保留原文件错误标注。 */
    public Map<String, Object> prepareConfirmedImport(MultipartFile file, String planCycle, String meetingTitle)
    {
        validateImportFile(file);
        SfDispatchPlan header = new SfDispatchPlan();
        header.setPlanCycle(planCycle);
        header.setMeetingTitle(meetingTitle);
        header.setMeetingDate(DateUtils.getNowDate());
        validatePlanForSave(header);
        byte[] bytes;
        try { bytes = file.getBytes(); }
        catch (IOException e) { throw new ServiceException("导入文件读取失败"); }
        ImportParseResult parsed = parseImportFile(bytes);
        Map<String, Object> result = new java.util.LinkedHashMap<>();
        result.put("total", parsed.totalRows);
        if (!parsed.logErrors.isEmpty() || parsed.validRows.isEmpty())
        {
            result.put("failed", true);
            result.put("success", 0);
            result.put("failedCount", parsed.totalRows);
            result.put("errorCount", Math.max(1, parsed.logErrors.size()));
            result.put("errors", parsed.responseErrors);
            result.put("errorRowCount", parsed.errorMarks.stream().map(mark -> mark.rowIndex()).distinct().count());
            result.put("message", parsed.totalRows == 0 ? "月份工作表无可导入数据" : "数据校验失败，本批未导入");
            attachErrorFile(result, bytes, getFileName(file), parsed.errorMarks, parsed.totalRows, 0, parsed.totalRows, 0);
        }
        else result.put("rows", parsed.validRows);
        return result;
    }

    /** 确认后保存全新计划和明细，绕过日期/标题重复限制；外层统一管理业务事务。 */
    public Map<String, Object> saveConfirmedImport(List<SfDispatchPlanDetail> details, String planCycle,
        String meetingTitle, String fileName, String operName)
    {
        SfDispatchPlan plan = new SfDispatchPlan();
        plan.setPlanCycle(planCycle.trim());
        plan.setMeetingTitle(meetingTitle.trim());
        plan.setMeetingDate(DateUtils.getNowDate());
        plan.setSourceFileName(fileName);
        plan.setImportedFlag(1);
        plan.setCreateBy(operName);
        plan.setDetails(details);
        defaultPlanCounts(plan);
        if (dispatchPlanMapper.insertDispatchPlan(plan) != 1) throw new ServiceException("计划保存失败");
        for (int offset = 0; offset < details.size(); offset += 500)
        {
            List<SfDispatchPlanDetail> batch = details.subList(offset, Math.min(offset + 500, details.size()));
            if (planImportSyncMapper.insertDispatchRows(batch, plan.getPlanId(), operName) != batch.size())
                throw new ServiceException("计划明细未完整保存，本批已回滚");
        }
        dispatchPlanMapper.refreshDispatchPlanStats(plan.getPlanId(), operName);
        Map<String, Object> result = writeImportLog(plan.getPlanId(), planCycle, meetingTitle, fileName,
            details.size(), details.size(), 0, 0, SfDispatchImportStatus.SUCCESS.getCode(), null, List.of(), operName);
        result.put("planId", plan.getPlanId());
        return result;
    }

    @Override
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
                SfDispatchImportStatus.FAILED.getCode(), e.getMessage(), setupErrors, operName);
        }
        catch (IOException e)
        {
            addError(setupErrors, 0, null, "导入失败：文件读取失败");
            return writeImportLog(null, normalizedCycle, normalizedTitle, fileName, 0, 0, 0, 0,
                SfDispatchImportStatus.FAILED.getCode(), "文件读取失败", setupErrors, operName);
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
                0, 0, 0, 0, SfDispatchImportStatus.FAILED.getCode(), "导入参数不完整", setupErrors, operName);
            attachErrorFile(result, workbookBytes, fileName, List.of(), 0, 0, 0, 0);
            return result;
        }
        if (dispatchPlanMapper.selectDispatchPlanByCycleAndTitle(normalizedCycle, normalizedTitle) != null)
        {
            addError(setupErrors, 0, null, "调度周期[" + normalizedCycle + "]、纪要标题[" + normalizedTitle + "]已存在，禁止重复导入");
            Map<String, Object> result = writeImportLog(null, normalizedCycle, normalizedTitle, fileName,
                0, 0, 0, 0, SfDispatchImportStatus.FAILED.getCode(), "重复导入被禁止", setupErrors, operName);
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
                0, 0, 0, 0, SfDispatchImportStatus.FAILED.getCode(), e.getMessage(), setupErrors, operName);
            attachErrorFile(result, workbookBytes, fileName, List.of(), 0, 0, 0, 0);
            return result;
        }

        if (!parseResult.responseErrors.isEmpty())
        {
            Map<String, Object> failedResult = writeImportLog(null, normalizedCycle, normalizedTitle, fileName,
                parseResult.totalRows, 0, parseResult.totalRows, 0, SfDispatchImportStatus.FAILED.getCode(),
                "数据校验失败，未导入任何数据；请下载错误文件修改后重新上传", parseResult.logErrors, operName);
            failedResult.put("errors", parseResult.responseErrors);
            failedResult.put("errorCount", parseResult.logErrors.size());
            failedResult.put("errorRowCount", parseResult.errorMarks.stream().map(mark -> mark.sheetName() + ":" + mark.rowIndex()).distinct().count());
            attachErrorFile(failedResult, workbookBytes, fileName, parseResult.errorMarks,
                parseResult.totalRows, 0, parseResult.totalRows, 0);
            return failedResult;
        }

        if (parseResult.validRows.isEmpty())
        {
            String remark = parseResult.totalRows == 0 ? "制造作业计划无可导入数据" : "制造作业计划无有效数据";
            Map<String, Object> result = writeImportLog(null, normalizedCycle, normalizedTitle, fileName,
                parseResult.totalRows, 0, 0, 0, SfDispatchImportStatus.FAILED.getCode(), remark, parseResult.logErrors, operName);
            attachErrorFile(result, workbookBytes, fileName, List.of(), parseResult.totalRows, 0, 0, 0);
            return result;
        }

        SfDispatchPlan plan = new SfDispatchPlan();
        plan.setPlanCycle(normalizedCycle);
        plan.setMeetingTitle(normalizedTitle);
        plan.setMeetingDate(DateUtils.getNowDate());
        plan.setSourceFileName(fileName);
        plan.setDetails(parseResult.validRows);
        try
        {
            return new TransactionTemplate(transactionManager).execute(status -> {
                if (insertDispatchPlan(plan, operName) <= 0) throw new ServiceException("调度计划未成功写入");
                return writeImportLog(plan.getPlanId(), normalizedCycle, normalizedTitle, fileName, parseResult.totalRows,
                    parseResult.validRows.size(), 0, 0, SfDispatchImportStatus.SUCCESS.getCode(), null, parseResult.logErrors, operName);
            });
        }
        catch (Exception e)
        {
            String reason = e instanceof ServiceException ? e.getMessage() : "写入失败，请重新导入完整文件";
            addError(setupErrors, 0, null, reason);
            Map<String, Object> result = writeImportLog(null, normalizedCycle, normalizedTitle, fileName,
                parseResult.totalRows, 0, parseResult.totalRows, 0, SfDispatchImportStatus.FAILED.getCode(),
                "本批业务数据已回滚；" + reason, setupErrors, operName);
            attachErrorFile(result, workbookBytes, fileName, List.of(), parseResult.totalRows, 0, parseResult.totalRows, 0);
            return result;
        }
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
            if (dispatchPlanMapper.insertDispatchPlanDetail(detail) <= 0) throw new ServiceException("调度计划明细未成功写入");
        }
        supervisionAgreementService.refreshDecomposeStatusByJobNos(
            plan.getDetails().stream().map(SfDispatchPlanDetail::getJobNo).toList());
    }

    private void prepareDetailForSave(SfDispatchPlanDetail detail, List<SfDictData> workAreas,
        List<SfDictData> planProcesses,
        boolean create, String operName)
    {
        normalizeDetail(detail);
        detail.setWorkArea(matchWorkArea(detail.getWorkArea(), workAreas));
        detail.setProcessValue(matchPlanProcessValue(detail.getProcessName(), planProcesses));
        if (create)
        {
            if (detail.getWitnessPlanStatus() == null)
            {
                detail.setWitnessPlanStatus(SfDispatchPlanWitnessStatus.UNLINKED.getCode());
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
        List<SfDictData> workAreas = importTemplateService.importDictionaryItems("dispatch", WORK_AREA_DICT);
        List<SfDictData> planProcesses = importTemplateService.importDictionaryItems("dispatch", PLAN_PROCESS_DICT);
        try (var source = SfImportTemplateService.openImportWorkbook(workbookBytes))
        {
            Workbook workbook = source.workbook();
            Sheet manufacturingSheet = locateManufacturingSheet(workbook);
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
                    rowResult.detail.getParams().put("importRowNumber", i + 1);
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

    /** 按工作簿顺序定位第一张月份 Sheet；缺失时返回明确业务错误。 */
    Sheet locateManufacturingSheet(Workbook workbook)
    {
        // 业务约定：按工作簿顺序取第一张月份工作表，与录入的调度日期无关。
        for (int i = 0; i < workbook.getNumberOfSheets(); i++)
        {
            Sheet sheet = workbook.getSheetAt(i);
            if (sheet.getSheetName().trim().matches("(0?[1-9]|1[0-2])月")) return sheet;
        }
        throw new ServiceException("导入失败：缺少月份工作表（如“11月”），请上传正确的生产调度计划文件");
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
                if (header.columns.containsKey(entry.getKey()))
                {
                    throw new ServiceException("导入表头重复：" + originalText + "（统一名称：" + entry.getValue().get(0) + "）");
                }
                else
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
        // 调度会原表常在日期列填“已完工”等文字，识别不了日期时保留原文而不是整行失败。
        try
        {
            detail.setPlanStartDate(readDate(row, header.get("planStartDate"), "计划开始日期"));
        }
        catch (ServiceException e)
        {
            detail.setPlanStartText(readText(row, header.get("planStartDate")));
        }
        try
        {
            detail.setPlanFinishDate(readDate(row, header.get("planFinishDate"), "计划完工日期"));
        }
        catch (ServiceException e)
        {
            detail.setPlanFinishText(readText(row, header.get("planFinishDate")));
        }
        try
        {
            detail.setWorkArea(SfImportDictResolver.resolveValueByLabel(
                readText(row, header.get("workArea")), workAreas, "工区", true));
        }
        catch (ServiceException e)
        {
            result.addError("workArea", header.get("workArea"), e.getMessage());
        }
        detail.setWitnessPlanStatus(SfDispatchPlanWitnessStatus.UNLINKED.getCode());
        normalizeDetail(detail);
        try
        {
            detail.setProcessValue(SfImportDictResolver.resolveValueByLabel(
                detail.getProcessName(), planProcesses, "工序名称", true));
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
            result.addError("jobNo", header.get("jobNo"), "项目工号不能为空");
        }
        if (StringUtils.isBlank(detail.getProductionLine()))
            result.addError("productionLine", header.get("productionLine"), "部件名称不能为空");
        if (StringUtils.isBlank(detail.getWorkArea()) && !result.hasError(header.get("workArea")))
            result.addError("workArea", header.get("workArea"), "工区不能为空");
        if (detail.getPlanStartText().length() > 100)
        {
            result.addError("planStartDate", header.get("planStartDate"), "计划开始原文长度不能超过100个字符");
        }
        if (detail.getPlanFinishText().length() > 100)
        {
            result.addError("planFinishDate", header.get("planFinishDate"), "计划完工原文长度不能超过100个字符");
        }
        if (detail.getPlanStartDate() != null && detail.getPlanFinishDate() != null
            && detail.getPlanFinishDate().before(detail.getPlanStartDate()))
        {
            result.addError("planFinishDate", header.get("planFinishDate"), "计划完工日期不能早于计划开始日期");
        }
    }

    private boolean isBusinessRowBlank(Row row, Map<String, Integer> header)
    {
        return StringUtils.isAllBlank(
            readText(row, header.get("jobNo")),
            readText(row, header.get("processName")),
            readText(row, header.get("planStartDate")),
            readText(row, header.get("planFinishDate")),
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
        BusinessTextNormalizer.normalizeBean(detail);
        detail.setJobNo(StringUtils.trimToEmpty(detail.getJobNo()));
        detail.setProductType(StringUtils.trimToNull(detail.getProductType()));
        detail.setProductionLine(StringUtils.trimToNull(detail.getProductionLine()));
        detail.setProcessName(StringUtils.trimToEmpty(detail.getProcessName()));
        detail.setProcessValue(StringUtils.trimToEmpty(detail.getProcessValue()));
        detail.setPlanStartText(StringUtils.trimToEmpty(detail.getPlanStartText()));
        detail.setPlanFinishText(StringUtils.trimToEmpty(detail.getPlanFinishText()));
        detail.setWorkArea(StringUtils.trimToNull(detail.getWorkArea()));
    }

    private void validateDetail(SfDispatchPlanDetail detail)
    {
        if (StringUtils.isBlank(detail.getJobNo()))
        {
            throw new ServiceException("项目工号不能为空");
        }
        if (detail.getPlanStartText().length() > 100)
        {
            throw new ServiceException("计划开始原文长度不能超过100个字符");
        }
        if (detail.getPlanFinishText().length() > 100)
        {
            throw new ServiceException("计划完工原文长度不能超过100个字符");
        }
        if (SfDispatchPlanWitnessStatus.fromCode(detail.getWitnessPlanStatus()) == null)
        {
            throw new ServiceException("厂内见证计划状态只能选择“-”或“已创建”");
        }
        if (detail.getPlanStartDate() != null && detail.getPlanFinishDate() != null
            && detail.getPlanFinishDate().before(detail.getPlanStartDate()))
        {
            throw new ServiceException("计划完工日期不能早于计划开始日期");
        }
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
        // 与 Excel 解析共用名称规范化规则，避免解析成功后因字典中的空格或全角符号保存失败。
        SfDictData matched = SfImportDictResolver.findActiveItemByLabel(value, planProcesses, "工序名称");
        if (matched != null)
        {
            return StringUtils.defaultIfBlank(matched.getDictValue(), matched.getDictLabel());
        }
        if (planProcesses.stream().noneMatch(dict -> UserConstants.DICT_NORMAL.equals(dict.getStatus())))
        {
            throw new ServiceException("工序字典未维护，请先维护有效 plan_process 字典项");
        }
        throw new ServiceException("工序[" + StringUtils.abbreviate(value, 100)
            + "]在数据字典中不存在或已停用，请重新选择有效工序");
    }

    private String normalizeHeader(String text)
    {
        return StringUtils.defaultString(text).replaceAll("\\s+", "");
    }

    /** 五项唯一键不包含日期；重复行在解析阶段即可标注到原始工作簿。 */
    private String buildDetailKey(SfDispatchPlanDetail detail)
    {
        return com.alibaba.fastjson2.JSON.toJSONString(List.of(detail.getJobNo(),
            StringUtils.defaultString(detail.getProductType()), StringUtils.defaultString(detail.getProductionLine()),
            StringUtils.defaultString(detail.getProcessValue()), StringUtils.defaultString(detail.getWorkArea())).stream()
            .map(value -> BusinessTextNormalizer.normalize(value, com.liangyu.common.enums.BusinessTextMode.COMPACT)).toList());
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
     * 文件级错误没有可定位单元格，仍返回同一结构并以 0 表示不适用的位置。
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
        // 备注列上限为 500 个字符；仅限制持久化摘要，响应仍保留完整原因。
        log.setRemark(remark == null ? null
            : remark.substring(0, remark.offsetByCodePoints(0, Math.min(500, remark.codePointCount(0, remark.length())))));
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
        result.put("failed", SfDispatchImportStatus.FAILED.getCode().equals(status));
        result.put("statusLabel", importStatusLabel(status));
        result.put("logId", log.getLogId());
        result.put("fileName", log.getFileName());
        result.put("remark", remark);
        result.put("message", StringUtils.defaultIfBlank(remark, importStatusLabel(status)));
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
