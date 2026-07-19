package com.liangyu.system.service.impl;

import java.io.IOException;
import java.io.InputStream;
import java.time.DateTimeException;
import java.time.ZoneId;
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
import jakarta.servlet.http.HttpServletResponse;
import org.apache.commons.lang3.StringUtils;
import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.CellType;
import org.apache.poi.ss.usermodel.DataFormatter;
import org.apache.poi.ss.usermodel.DateUtil;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.ss.usermodel.WorkbookFactory;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;
import com.liangyu.common.config.serializer.FlexibleDateDeserializer;
import com.liangyu.common.core.domain.entity.SysDictData;
import com.liangyu.common.exception.ServiceException;
import com.liangyu.common.exception.UtilException;
import com.liangyu.common.utils.DateUtils;
import com.liangyu.common.utils.file.FileUtils;
import com.liangyu.common.utils.poi.ExcelImportErrorFileUtils;
import com.liangyu.system.domain.SfDictData;
import com.liangyu.system.domain.SfDispatchImportLog;
import com.liangyu.system.domain.SfDispatchImportLogError;
import com.liangyu.system.domain.SfDispatchPlan;
import com.liangyu.system.domain.SfDispatchPlanDetail;
import com.liangyu.system.enums.SfDispatchPlanWitnessStatus;
import com.liangyu.system.mapper.SfDispatchImportLogMapper;
import com.liangyu.system.mapper.SfDispatchPlanMapper;
import com.liangyu.system.service.ISfDictDataService;
import com.liangyu.system.service.ISfDispatchPlanService;
import com.liangyu.system.service.ISysDictTypeService;

/**
 * 生产调度计划 Service 实现。
 *
 * 功能职责：实现生产调度计划查询、建账、复制草稿、软删除、明细维护、Excel 导入和导入日志落库。
 * 输入：页面表单、查询条件、Excel 文件、调度周期、纪要标题和当前操作人。
 * 输出：计划台账、制造作业计划明细、原子导入反馈、错误标注文件和数据库影响行数。
 * 约束：M-03 只维护前序计划数据；五个模板工作表按正式名称或明确别名匹配；
 * 厂内见证计划状态为可编辑的手工标记且默认“-”；计划日期必须为合法日期；
 * 是否监造必须来自系统是否字典。
 *
 * @author codex
 */
@Service
public class SfDispatchPlanServiceImpl implements ISfDispatchPlanService
{
    private static final String MANUFACTURING_SHEET_NAME = "制造作业计划";

    private static final String SUPERVISION_AGREEMENT_HEADER = "监造协议";

    private static final String ACTION_ITEM_SHEET_NAME = "行动项跟踪";

    private static final String EXTERNAL_SERVICE_SHEET_KEY = "外部服务";

    private static final String EQUIPMENT_REPAIR_SHEET_KEY = "设备修理";

    private static final String STAFF_CAPABILITY_SHEET_KEY = "人员能力";

    private static final String WORK_AREA_DICT = "work_area";

    private static final String YES_NO_DICT = "sys_yes_no";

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

    @Autowired
    private ISysDictTypeService sysDictTypeService;

    /**
     * 查询生产调度计划元数据。
     *
     * @return 状态选项、Excel schema 和字典类型
     */
    @Override
    public Map<String, Object> selectDispatchPlanMeta()
    {
        Map<String, Object> dictTypes = new LinkedHashMap<>();
        dictTypes.put("isSupervised", YES_NO_DICT);
        dictTypes.put("workArea", WORK_AREA_DICT);

        Map<String, Object> excel = new LinkedHashMap<>();
        excel.put("sheets", buildSheetMeta());

        Map<String, Object> meta = new LinkedHashMap<>();
        meta.put("dictTypes", dictTypes);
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
        FileUtils.setAttachmentResponseHeader(response, "production_schedule_template.xlsx");
        try (Workbook workbook = new XSSFWorkbook())
        {
            for (String sheetName : IMPORT_SHEETS.keySet())
            {
                Sheet sheet = workbook.createSheet(sheetName);
                if (MANUFACTURING_SHEET_NAME.equals(sheetName))
                {
                    Row header = sheet.createRow(0);
                    int columnIndex = 0;
                    for (List<String> aliases : MANUFACTURING_HEADERS.values())
                    {
                        header.createCell(columnIndex++).setCellValue(aliases.get(0));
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
        headers.put("isSupervised", List.of(SUPERVISION_AGREEMENT_HEADER, "是否监造", "监造"));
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
        List<SysDictData> yesNoOptions = details.isEmpty() ? List.of() : loadSystemDicts(YES_NO_DICT, "是否监造");
        Set<Long> submittedDetailIds = new HashSet<>();
        for (SfDispatchPlanDetail detail : details)
        {
            if (detail.getDetailId() == null)
            {
                detail.setPlanId(plan.getPlanId());
                prepareDetailForSave(detail, workAreas, yesNoOptions, true, operName);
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
                prepareDetailForSave(detail, workAreas, yesNoOptions, false, operName);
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
        prepareDetailForSave(detail, loadWorkAreaDicts(), loadSystemDicts(YES_NO_DICT, "是否监造"),
            false, operName);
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

    @Override
    @Transactional(rollbackFor = Exception.class)
    public Map<String, Object> importDispatchPlan(MultipartFile file, String planCycle, String meetingTitle, String operName)
    {
        String normalizedCycle = StringUtils.trimToEmpty(planCycle);
        String normalizedTitle = StringUtils.trimToEmpty(meetingTitle);
        String fileName = getFileName(file);

        List<SfDispatchImportLogError> setupErrors = new ArrayList<>();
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
            return writeImportLog(null, normalizedCycle, normalizedTitle, fileName, 0, 0, 0,
                IMPORT_STATUS_FAILED, "导入参数不完整", setupErrors, operName);
        }
        if (dispatchPlanMapper.selectDispatchPlanByCycleAndTitle(normalizedCycle, normalizedTitle) != null)
        {
            addError(setupErrors, 0, null, "调度周期[" + normalizedCycle + "]、纪要标题[" + normalizedTitle + "]已存在，禁止重复导入");
            return writeImportLog(null, normalizedCycle, normalizedTitle, fileName, 0, 0, 0,
                IMPORT_STATUS_FAILED, "重复导入被禁止", setupErrors, operName);
        }

        ImportParseResult parseResult;
        try
        {
            parseResult = parseImportFile(file);
        }
        catch (ServiceException e)
        {
            addError(setupErrors, 0, null, e.getMessage());
            return writeImportLog(null, normalizedCycle, normalizedTitle, fileName, 0, 0, 0,
                IMPORT_STATUS_FAILED, "文件级校验失败", setupErrors, operName);
        }

        if (!parseResult.errors.isEmpty())
        {
            Map<String, Object> failedResult = writeImportLog(null, normalizedCycle, normalizedTitle, fileName,
                parseResult.totalRows, 0, parseResult.totalRows, IMPORT_STATUS_FAILED,
                "数据校验失败，未导入任何数据；请下载错误文件修改后重新上传", parseResult.errors, operName);
            failedResult.put("errorFileName", parseResult.errorFileName);
            return failedResult;
        }

        if (parseResult.validRows.isEmpty())
        {
            String remark = parseResult.totalRows == 0 ? "制造作业计划无可导入数据" : "制造作业计划无有效数据";
            return writeImportLog(null, normalizedCycle, normalizedTitle, fileName, parseResult.totalRows, 0,
                parseResult.skippedRows, IMPORT_STATUS_FAILED, remark, parseResult.errors, operName);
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
            parseResult.validRows.size(), 0, IMPORT_STATUS_SUCCESS, null, parseResult.errors, operName);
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
        List<SysDictData> yesNoOptions = loadSystemDicts(YES_NO_DICT, "是否监造");
        for (SfDispatchPlanDetail detail : plan.getDetails())
        {
            detail.setPlanId(plan.getPlanId());
            prepareDetailForSave(detail, workAreas, yesNoOptions, true, operName);
            dispatchPlanMapper.insertDispatchPlanDetail(detail);
        }
    }

    private void prepareDetailForSave(SfDispatchPlanDetail detail, List<SfDictData> workAreas,
        List<SysDictData> yesNoOptions, boolean create, String operName)
    {
        normalizeDetail(detail);
        detail.setIsSupervised(normalizeSupervised(detail.getIsSupervised(), yesNoOptions));
        detail.setWorkArea(matchWorkArea(detail.getWorkArea(), workAreas));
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

    private ImportParseResult parseImportFile(MultipartFile file)
    {
        validateImportFile(file);
        ImportParseResult result = new ImportParseResult();
        List<SfDictData> workAreas = loadWorkAreaDicts();
        List<SysDictData> yesNoOptions = loadSystemDicts(YES_NO_DICT, "是否监造");
        try (InputStream inputStream = file.getInputStream(); Workbook workbook = WorkbookFactory.create(inputStream))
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

            Map<String, Integer> header = findHeader(manufacturingSheet);
            if (header.isEmpty())
            {
                throw new ServiceException("导入失败：制造作业计划表头需包含"
                    + String.join("、", requiredManufacturingHeaderLabels()));
            }
            Set<String> importKeys = new HashSet<>();
            int startRow = header.get("_row") + 1;
            for (int i = startRow; i <= manufacturingSheet.getLastRowNum(); i++)
            {
                Row row = manufacturingSheet.getRow(i);
                if (row == null || isBusinessRowBlank(row, header))
                {
                    continue;
                }
                result.totalRows++;
                String jobNo = readText(row, header.get("jobNo"));
                ImportRowParseResult rowResult = parseDetailRow(row, header, workAreas, yesNoOptions);
                if (!rowResult.hasErrors())
                {
                    String key = buildDetailKey(rowResult.detail);
                    if (!importKeys.add(key))
                    {
                        rowResult.addError(header.get("jobNo"), "文件内存在重复制造作业计划明细");
                    }
                }
                if (rowResult.hasErrors())
                {
                    result.skippedRows++;
                    addError(result.errors, i + 1, jobNo, rowResult.errorReason());
                    result.addErrorCells(manufacturingSheet.getSheetName(), i, rowResult.errorColumns());
                }
                else
                {
                    result.validRows.add(rowResult.detail);
                }
            }
            if (!result.errorCells.isEmpty())
            {
                try
                {
                    result.errorFileName = ExcelImportErrorFileUtils.markAndSave(
                        workbook, getFileName(file), result.errorCells);
                }
                catch (UtilException e)
                {
                    throw new ServiceException(e.getMessage());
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
                String text = normalizeHeader(formatter.formatCellValue(row.getCell(j)));
                putHeader(header, text, j);
            }
            if (header.keySet().containsAll(requiredManufacturingHeaderFields()))
            {
                header.put("_row", i);
                return header;
            }
        }
        return new HashMap<>();
    }

    private void putHeader(Map<String, Integer> header, String text, int columnIndex)
    {
        for (Map.Entry<String, List<String>> entry : MANUFACTURING_HEADERS.entrySet())
        {
            if (entry.getValue().contains(text))
            {
                if (SUPERVISION_AGREEMENT_HEADER.equals(text))
                {
                    // 同时存在新旧表头时以“监造协议”为准，避免把“否”等旧列值误判为存在协议。
                    header.put(entry.getKey(), columnIndex);
                    header.put(SUPERVISION_AGREEMENT_HEADER, columnIndex);
                }
                else
                {
                    header.putIfAbsent(entry.getKey(), columnIndex);
                }
                return;
            }
        }
    }

    private ImportRowParseResult parseDetailRow(Row row, Map<String, Integer> header, List<SfDictData> workAreas,
        List<SysDictData> yesNoOptions)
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
            result.addError(header.get("planStartDate"), e.getMessage());
        }
        try
        {
            detail.setPlanFinishDate(readDate(row, header.get("planFinishDate"), "计划完工日期"));
        }
        catch (ServiceException e)
        {
            result.addError(header.get("planFinishDate"), e.getMessage());
        }
        String supervisedText = readText(row, header.get("isSupervised"));
        if (header.containsKey(SUPERVISION_AGREEMENT_HEADER))
        {
            // “监造协议”记录协议存在性而非 Y/N，按业务确认仅以是否为空转换。
            supervisedText = StringUtils.isBlank(supervisedText) ? "否" : "是";
        }
        try
        {
            detail.setIsSupervised(normalizeSupervised(supervisedText, yesNoOptions));
        }
        catch (ServiceException e)
        {
            result.addError(header.get("isSupervised"), e.getMessage());
        }
        try
        {
            detail.setWorkArea(matchWorkArea(readText(row, header.get("workArea")), workAreas));
        }
        catch (ServiceException e)
        {
            result.addError(header.get("workArea"), e.getMessage());
        }
        detail.setWitnessPlanStatus(SfDispatchPlanDetail.WITNESS_PLAN_STATUS_UNLINKED);
        normalizeDetail(detail);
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
            result.addError(header.get("jobNo"), "工号不能为空");
        }
        if (StringUtils.isBlank(detail.getProcessName()))
        {
            result.addError(header.get("processName"), "工序不能为空");
        }
        if (detail.getPlanStartDate() == null && !result.hasError(header.get("planStartDate")))
        {
            result.addError(header.get("planStartDate"), "计划开始日期不能为空");
        }
        if (detail.getPlanFinishDate() == null && !result.hasError(header.get("planFinishDate")))
        {
            result.addError(header.get("planFinishDate"), "计划完工日期不能为空");
        }
        if (detail.getPlanStartDate() != null && detail.getPlanFinishDate() != null
            && detail.getPlanFinishDate().before(detail.getPlanStartDate()))
        {
            result.addError(header.get("planFinishDate"), "计划完工日期不能早于计划开始日期");
        }
        if (StringUtils.isBlank(detail.getIsSupervised()) && !result.hasError(header.get("isSupervised")))
        {
            result.addError(header.get("isSupervised"), "是否监造不能为空");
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
            if (DateUtil.isCellDateFormatted(cell))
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
        if (StringUtils.isBlank(detail.getIsSupervised()))
        {
            throw new ServiceException("是否监造不能为空");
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
     * 按系统是否字典规范化“是否监造”。
     *
     * @param value 页面或 Excel 输入的字典标签/存储值
     * @param yesNoOptions 启用的系统是否字典项
     * @return 字典存储值
     */
    private String normalizeSupervised(String value, List<SysDictData> yesNoOptions)
    {
        String text = StringUtils.trimToEmpty(value);
        if (StringUtils.isBlank(text))
        {
            return "";
        }
        for (SysDictData option : yesNoOptions)
        {
            if (text.equalsIgnoreCase(StringUtils.defaultString(option.getDictValue()))
                || text.equals(StringUtils.defaultString(option.getDictLabel())))
            {
                return option.getDictValue();
            }
        }
        throw new ServiceException("是否监造[" + text + "]在系统字典中不存在或已停用");
    }

    private List<SfDictData> loadWorkAreaDicts()
    {
        List<SfDictData> workAreas = dictDataService.selectDictDataByDictType(WORK_AREA_DICT);
        return workAreas == null ? new ArrayList<>() : workAreas;
    }

    /**
     * 加载启用的系统字典项。
     *
     * @param dictType 系统字典类型
     * @param fieldName 业务字段名称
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

    private Map<String, Object> writeImportLog(Long planId, String planCycle, String meetingTitle, String fileName,
            int totalRows, int successRows, int skippedRows, String status, String remark,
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
        result.put("skipped", skippedRows);
        result.put("errors", errors == null ? List.of() : errors);
        result.put("errorCount", errors == null ? 0 : errors.size());
        result.put("status", status);
        result.put("failed", IMPORT_STATUS_FAILED.equals(status));
        result.put("statusLabel", importStatusLabel(status));
        result.put("logId", log.getLogId());
        result.put("fileName", log.getFileName());
        result.put("remark", log.getRemark());
        return result;
    }

    /**
     * 检查调度计划是否已被下游业务引用。
     *
     * 输入：生产调度计划ID。
     * 输出：无返回；被引用时抛出业务异常。
     * 约束：ponytail: M-08 厂内见证计划引用表落地后在此补充真实查询。
     */
    private void assertPlanNotReferenced(Long planId)
    {
    }

    /**
     * 检查制造作业计划明细是否已被下游业务引用。
     *
     * 输入：生产调度计划明细ID。
     * 输出：无返回；被引用时抛出业务异常。
     * 约束：ponytail: M-08 厂内见证计划引用表落地后在此补充真实查询。
     */
    private void assertDetailNotReferenced(Long detailId)
    {
    }

    private static class ImportParseResult
    {
        private int totalRows;

        private int skippedRows;

        private int actionItemCount;

        private int externalServiceCount;

        private int equipmentRepairCount;

        private int staffCapabilityCount;

        private String errorFileName;

        private final List<SfDispatchPlanDetail> validRows = new ArrayList<>();

        private final List<SfDispatchImportLogError> errors = new ArrayList<>();

        private final Map<String, Map<Integer, Set<Integer>>> errorCells = new LinkedHashMap<>();

        private void addErrorCells(String sheetName, int rowIndex, Set<Integer> columns)
        {
            errorCells.computeIfAbsent(sheetName, ignored -> new LinkedHashMap<>())
                .computeIfAbsent(rowIndex, ignored -> new LinkedHashSet<>())
                .addAll(columns);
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

        private final Map<Integer, List<String>> errors = new LinkedHashMap<>();

        private void addError(Integer columnIndex, String reason)
        {
            int safeColumnIndex = columnIndex == null ? -1 : columnIndex;
            List<String> reasons = errors.computeIfAbsent(safeColumnIndex, ignored -> new ArrayList<>());
            if (StringUtils.isNotBlank(reason) && !reasons.contains(reason))
            {
                reasons.add(reason);
            }
        }

        private boolean hasError(Integer columnIndex)
        {
            return errors.containsKey(columnIndex == null ? -1 : columnIndex);
        }

        private boolean hasErrors()
        {
            return !errors.isEmpty();
        }

        private Set<Integer> errorColumns()
        {
            Set<Integer> columns = new LinkedHashSet<>();
            for (Integer column : errors.keySet())
            {
                if (column >= 0)
                {
                    columns.add(column);
                }
            }
            return columns;
        }

        private String errorReason()
        {
            Set<String> reasons = new LinkedHashSet<>();
            for (List<String> columnReasons : errors.values())
            {
                reasons.addAll(columnReasons);
            }
            return String.join("；", reasons);
        }
    }
}
