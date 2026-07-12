package com.liangyu.system.service.impl;

import java.io.InputStream;
import java.util.ArrayList;
import java.util.Date;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import org.apache.commons.lang3.StringUtils;
import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.CellType;
import org.apache.poi.ss.usermodel.DataFormatter;
import org.apache.poi.ss.usermodel.DateUtil;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.ss.usermodel.WorkbookFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;
import com.liangyu.common.exception.ServiceException;
import com.liangyu.common.utils.DateUtils;
import com.liangyu.system.domain.SfDictData;
import com.liangyu.system.domain.SfDispatchImportLog;
import com.liangyu.system.domain.SfDispatchImportLogError;
import com.liangyu.system.domain.SfDispatchPlan;
import com.liangyu.system.domain.SfDispatchPlanDetail;
import com.liangyu.system.mapper.SfDispatchImportLogMapper;
import com.liangyu.system.mapper.SfDispatchPlanMapper;
import com.liangyu.system.service.ISfDictDataService;
import com.liangyu.system.service.ISfDispatchPlanService;

/**
 * 生产调度计划 Service 实现。
 *
 * 功能职责：实现生产调度计划查询、建账、复制草稿、软删除、明细维护、Excel 导入和导入日志落库。
 * 输入：页面表单、查询条件、Excel 文件、调度周期、纪要标题和当前操作人。
 * 输出：计划台账、制造作业计划明细、导入反馈和数据库影响行数。
 * 约束：M-03 只维护前序计划数据，厂内见证计划状态只读且默认未关联。
 *
 * @author codex
 */
@Service
public class SfDispatchPlanServiceImpl implements ISfDispatchPlanService
{
    private static final String MANUFACTURING_SHEET_NAME = "制造作业计划";

    private static final String ACTION_ITEM_SHEET_KEY = "行动项";

    private static final String EXTERNAL_SERVICE_SHEET_KEY = "外部服务";

    private static final String EQUIPMENT_REPAIR_SHEET_KEY = "设备修理";

    private static final String STAFF_CAPABILITY_SHEET_KEY = "人员能力";

    private static final String WORK_AREA_DICT = "work_area";

    private static final String IMPORT_STATUS_SUCCESS = "0";

    private static final String IMPORT_STATUS_PARTIAL = "1";

    private static final String IMPORT_STATUS_FAILED = "2";

    private static final String WITNESS_STATUS_UNLINKED = "0";

    private static final int MAX_ERROR_ROWS = 100;

    @Autowired
    private SfDispatchPlanMapper dispatchPlanMapper;

    @Autowired
    private SfDispatchImportLogMapper importLogMapper;

    @Autowired
    private ISfDictDataService dictDataService;

    @Override
    public List<SfDispatchPlan> selectDispatchPlanList(SfDispatchPlan plan)
    {
        return dispatchPlanMapper.selectDispatchPlanList(plan);
    }

    @Override
    public SfDispatchPlan selectDispatchPlanById(Long planId)
    {
        return dispatchPlanMapper.selectDispatchPlanById(planId);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public int insertDispatchPlan(SfDispatchPlan plan, String operName)
    {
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
        return dispatchPlanMapper.updateDispatchPlan(plan);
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
        sourcePlan.setCreateBy(null);
        sourcePlan.setCreateTime(null);
        sourcePlan.setUpdateBy(null);
        sourcePlan.setUpdateTime(null);
        for (SfDispatchPlanDetail detail : sourceDetails)
        {
            detail.setDetailId(null);
            detail.setPlanId(null);
            detail.setWitnessPlanStatus(WITNESS_STATUS_UNLINKED);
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
        prepareDetailForSave(detail, loadWorkAreaDicts(), false, operName);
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

        if (parseResult.validRows.isEmpty())
        {
            String remark = parseResult.totalRows == 0 ? "制造作业计划无可导入数据" : "制造作业计划无有效数据";
            return writeImportLog(null, normalizedCycle, normalizedTitle, fileName, parseResult.totalRows, 0,
                parseResult.skippedRows, IMPORT_STATUS_FAILED, remark, parseResult.errors, operName);
        }

        SfDispatchPlan plan = new SfDispatchPlan();
        plan.setPlanCycle(normalizedCycle);
        plan.setMeetingTitle(normalizedTitle);
        plan.setSourceFileName(fileName);
        plan.setActionItemCount(parseResult.actionItemCount);
        plan.setExternalServiceCount(parseResult.externalServiceCount);
        plan.setEquipmentRepairCount(parseResult.equipmentRepairCount);
        plan.setStaffCapabilityCount(parseResult.staffCapabilityCount);
        plan.setDetails(parseResult.validRows);
        insertDispatchPlan(plan, operName);

        String status = parseResult.errors.isEmpty() ? IMPORT_STATUS_SUCCESS : IMPORT_STATUS_PARTIAL;
        return writeImportLog(plan.getPlanId(), normalizedCycle, normalizedTitle, fileName, parseResult.totalRows,
            parseResult.validRows.size(), parseResult.skippedRows, status, null, parseResult.errors, operName);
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
        for (SfDispatchPlanDetail detail : plan.getDetails())
        {
            detail.setPlanId(plan.getPlanId());
            prepareDetailForSave(detail, workAreas, true, operName);
            dispatchPlanMapper.insertDispatchPlanDetail(detail);
        }
    }

    private void prepareDetailForSave(SfDispatchPlanDetail detail, List<SfDictData> workAreas, boolean create, String operName)
    {
        normalizeDetail(detail);
        detail.setIsSupervised(normalizeSupervised(detail.getIsSupervised()));
        detail.setWorkArea(matchWorkArea(detail.getWorkArea(), workAreas));
        if (create)
        {
            detail.setWitnessPlanStatus(WITNESS_STATUS_UNLINKED);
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
        try (InputStream inputStream = file.getInputStream(); Workbook workbook = WorkbookFactory.create(inputStream))
        {
            Sheet manufacturingSheet = findSheet(workbook, MANUFACTURING_SHEET_NAME);
            if (manufacturingSheet == null)
            {
                throw new ServiceException("导入失败：缺少“制造作业计划”工作表，请更换正确模板文件");
            }
            result.actionItemCount = countSheetBusinessRows(findSheet(workbook, ACTION_ITEM_SHEET_KEY));
            result.externalServiceCount = countSheetBusinessRows(findSheet(workbook, EXTERNAL_SERVICE_SHEET_KEY));
            result.equipmentRepairCount = countSheetBusinessRows(findSheet(workbook, EQUIPMENT_REPAIR_SHEET_KEY));
            result.staffCapabilityCount = countSheetBusinessRows(findSheet(workbook, STAFF_CAPABILITY_SHEET_KEY));

            Map<String, Integer> header = findHeader(manufacturingSheet);
            if (header.isEmpty())
            {
                throw new ServiceException("导入失败：制造作业计划表头需包含工号、工序、计划开始日期、计划完工日期、是否监造");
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
                try
                {
                    SfDispatchPlanDetail detail = readDetail(row, header, workAreas);
                    normalizeDetail(detail);
                    validateDetail(detail);
                    String key = buildDetailKey(detail);
                    if (!importKeys.add(key))
                    {
                        throw new ServiceException("文件内存在重复制造作业计划明细");
                    }
                    result.validRows.add(detail);
                }
                catch (ServiceException e)
                {
                    result.skippedRows++;
                    addError(result.errors, i + 1, jobNo, e.getMessage());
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

    private Sheet findSheet(Workbook workbook, String sheetKey)
    {
        Sheet exactSheet = workbook.getSheet(sheetKey);
        if (exactSheet != null)
        {
            return exactSheet;
        }
        for (int i = 0; i < workbook.getNumberOfSheets(); i++)
        {
            Sheet sheet = workbook.getSheetAt(i);
            if (sheet.getSheetName() != null && sheet.getSheetName().contains(sheetKey))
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
            if (header.keySet().containsAll(List.of("jobNo", "processName", "planStartDate",
                "planFinishDate", "isSupervised")))
            {
                header.put("_row", i);
                return header;
            }
        }
        return new HashMap<>();
    }

    private void putHeader(Map<String, Integer> header, String text, int columnIndex)
    {
        if ("工号".equals(text))
        {
            header.put("jobNo", columnIndex);
        }
        else if ("产品类型".equals(text) || "产品型号".equals(text) || "机型".equals(text))
        {
            header.put("productType", columnIndex);
        }
        else if ("条线".equals(text) || "生产条线".equals(text) || "作业条线".equals(text))
        {
            header.put("productionLine", columnIndex);
        }
        else if ("工序".equals(text) || "工序名称".equals(text) || "具体工序".equals(text))
        {
            header.put("processName", columnIndex);
        }
        else if ("计划开始日期".equals(text) || "计划开始时间".equals(text) || "开始日期".equals(text))
        {
            header.put("planStartDate", columnIndex);
        }
        else if ("计划完工日期".equals(text) || "计划完成日期".equals(text) || "完工日期".equals(text))
        {
            header.put("planFinishDate", columnIndex);
        }
        else if ("是否监造".equals(text) || "监造".equals(text))
        {
            header.put("isSupervised", columnIndex);
        }
        else if ("执行工区".equals(text) || "工区".equals(text) || "责任工区".equals(text))
        {
            header.put("workArea", columnIndex);
        }
    }

    private SfDispatchPlanDetail readDetail(Row row, Map<String, Integer> header, List<SfDictData> workAreas)
    {
        SfDispatchPlanDetail detail = new SfDispatchPlanDetail();
        detail.setJobNo(readText(row, header.get("jobNo")));
        detail.setProductType(readText(row, header.get("productType")));
        detail.setProductionLine(readText(row, header.get("productionLine")));
        detail.setProcessName(readText(row, header.get("processName")));
        detail.setPlanStartDate(readDate(row, header.get("planStartDate"), "计划开始日期"));
        detail.setPlanFinishDate(readDate(row, header.get("planFinishDate"), "计划完工日期"));
        detail.setIsSupervised(normalizeSupervised(readText(row, header.get("isSupervised"))));
        detail.setWorkArea(matchWorkArea(readText(row, header.get("workArea")), workAreas));
        detail.setWitnessPlanStatus(WITNESS_STATUS_UNLINKED);
        return detail;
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
        if (DateUtil.isCellDateFormatted(cell))
        {
            return cell.getDateCellValue();
        }
        if (cell.getCellType() == CellType.NUMERIC && DateUtil.isValidExcelDate(cell.getNumericCellValue()))
        {
            return DateUtil.getJavaDate(cell.getNumericCellValue());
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
        if (detail.getPlanFinishDate().before(detail.getPlanStartDate()))
        {
            throw new ServiceException("计划完工日期不能早于计划开始日期");
        }
    }

    private String normalizeSupervised(String value)
    {
        String text = StringUtils.trimToEmpty(value);
        if (StringUtils.isBlank(text))
        {
            return "";
        }
        if ("Y".equalsIgnoreCase(text) || "YES".equalsIgnoreCase(text) || "1".equals(text)
            || "是".equals(text) || "监造".equals(text))
        {
            return "Y";
        }
        if ("N".equalsIgnoreCase(text) || "NO".equalsIgnoreCase(text) || "0".equals(text)
            || "否".equals(text) || "不监造".equals(text))
        {
            return "N";
        }
        throw new ServiceException("是否监造只能填写是/否或Y/N");
    }

    private List<SfDictData> loadWorkAreaDicts()
    {
        List<SfDictData> workAreas = dictDataService.selectDictDataByDictType(WORK_AREA_DICT);
        return workAreas == null ? new ArrayList<>() : workAreas;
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
            + DateUtils.dateTime(detail.getPlanStartDate()) + "|" + DateUtils.dateTime(detail.getPlanFinishDate()) + "|"
            + StringUtils.defaultString(detail.getWorkArea());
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
        result.put("logId", log.getLogId());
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

        private final List<SfDispatchPlanDetail> validRows = new ArrayList<>();

        private final List<SfDispatchImportLogError> errors = new ArrayList<>();
    }
}
