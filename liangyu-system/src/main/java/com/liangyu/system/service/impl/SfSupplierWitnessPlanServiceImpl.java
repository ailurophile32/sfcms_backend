package com.liangyu.system.service.impl;

import com.alibaba.fastjson2.JSON;
import com.liangyu.system.mapper.SysUserMapper;

import com.liangyu.common.constant.HttpStatus;
import com.liangyu.common.enums.BusinessTextMode;
import com.liangyu.common.exception.ServiceException;
import com.liangyu.common.exception.UtilException;
import com.liangyu.common.utils.DateUtils;
import com.liangyu.common.utils.StringUtils;
import com.liangyu.common.utils.file.FileUtils;
import com.liangyu.common.utils.poi.CurrentViewExcelExporter;
import com.liangyu.common.utils.poi.ExcelImportErrorFileUtils;
import com.liangyu.common.utils.poi.ExcelImportErrorFileUtils.ErrorDetail;
import com.liangyu.common.utils.poi.ExcelImportErrorFileUtils.ErrorMark;
import com.liangyu.common.utils.poi.ExcelImportErrorFileUtils.ImportSummary;
import com.liangyu.common.utils.poi.ExcelUtil;
import com.liangyu.common.utils.text.BusinessTextNormalizer;
import com.liangyu.common.core.domain.entity.SysMenu;
import com.liangyu.system.domain.SfDictData;
import com.liangyu.system.domain.SfSupplierWitnessPlan;
import com.liangyu.system.domain.SfSupplierWitnessPlanLog;
import com.liangyu.system.domain.SfWitnessNotice;
import com.liangyu.system.domain.vo.CurrentViewExportScope;
import com.liangyu.system.domain.vo.ExportViewColumn;
import com.liangyu.system.domain.vo.SfSupplierWitnessPlanCurrentViewExportRequest;
import com.liangyu.system.enums.BusinessYesNo;
import com.liangyu.system.enums.SfInternalWitnessResult;
import com.liangyu.system.enums.SfSupplierWitnessPlanAction;
import com.liangyu.system.enums.SfSupplierWitnessPlanStatus;
import com.liangyu.system.mapper.SfSupervisionAgreementMapper;
import com.liangyu.system.mapper.SfSupplierWitnessPlanMapper;
import com.liangyu.system.mapper.SysMenuMapper;
import com.liangyu.system.service.ISfDictDataService;
import com.liangyu.system.service.ISfSupplierWitnessPlanService;
import com.liangyu.system.service.ISysNotificationService;
import com.liangyu.system.utils.OptionSearchUtils;
import com.liangyu.system.utils.SfImportDictResolver;
import jakarta.servlet.http.HttpServletResponse;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import com.liangyu.common.utils.security.BusinessIntegrity;
import java.text.ParseException;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Comparator;
import java.util.Date;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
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
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

/**
 * 供方见证计划服务。
 *
 * 职责：维护独立台账、原子 Excel 导入以及见证通知双向状态同步。
 * 边界：新计划直接进入待发通知单；历史待下达/待确认记录仅展示，不再参与编辑或流转。
 */
@Service
public class SfSupplierWitnessPlanServiceImpl implements ISfSupplierWitnessPlanService
{
    /** 导入模板版本，模板表头或结构变化时提升，文件名随之变为 {业务名}导入模板_v{版本}.xlsx。 */
    private static final int IMPORT_TEMPLATE_VERSION = 2;

    private static final String TABLE_NAME = "plan-supplier-witness-plan";
    private static final String SHEET_NAME = "供方见证计划";
    private static final int MAX_NOTICE_DAYS = 365;
    private static final String LIST_PERMISSION = "planManagement:supplierWitnessPlan:list";
    private static final String PROCESS_DICT = "plan_process";
    private static final String WITNESS_POINT_DICT = "witness_point";
    private static final List<String> IMPORT_HEADERS = List.of("项目工号", "项目名称", "计划依据类型", "部件名称", "工序名称",
            "见证点", "计划见证日期", "提前通知天数", "提前通知日期", "负责人", "见证结果", "备注", "供方名称",
            "供方联系人", "供方联系电话", "监理单位", "监理方代表", "监理联系电话", "采购条线负责人", "产品入库日期",
            "是否已上MQCP平台");
    private static final Set<String> REQUIRED_HEADERS = Set.of("项目工号", "部件名称", "见证点");
    private static final Set<String> DATE_HEADERS = Set.of("计划见证日期", "提前通知日期", "产品入库日期");
    private static final String COPY_JOB_NO_SUFFIX = "_副本";
    private static final String DUPLICATE_CONFIRM_MESSAGE = "系统中已存在相同的供方见证计划，是否确定创建？";

    @Autowired
    private SfSupplierWitnessPlanMapper supplierWitnessPlanMapper;

    @Autowired
    private SfSupervisionAgreementMapper supervisionAgreementMapper;

    @Autowired
    private CurrentViewExportColumnTitleResolver currentViewExportColumnTitleResolver;

    @Autowired
    private SysUserMapper auditUserMapper;

    @Autowired
    private ISfDictDataService dictDataService;

    @Autowired
    private SysMenuMapper menuMapper;

    @Autowired
    private ISysNotificationService notificationService;

    @Autowired
    private SfImportTemplateService importTemplateService;

    @Override
    public Map<String, Object> selectMeta()
    {
        Map<String, Object> meta = new LinkedHashMap<>();
        meta.put("menuId", supplierWitnessPlanMenuId());
        meta.put("dictTypes", Map.of("planProcess", PROCESS_DICT, "witnessPoint", WITNESS_POINT_DICT));
        meta.put("planStatusOptions", SfSupplierWitnessPlanStatus.options());
        meta.put("witnessResultOptions", SfInternalWitnessResult.options());
        meta.put("planBasisOptions", planBasisOptions());
        meta.put("yesNoOptions", options(new Object[][] { { "否", 0 }, { "是", 1 } }));
        meta.put("defaultNoticeDays", 0);
        return meta;
    }

    @Override
    public List<SfSupplierWitnessPlan> selectList(SfSupplierWitnessPlan query)
    {
        normalizeQuery(query);
        List<SfSupplierWitnessPlan> rows = supplierWitnessPlanMapper.selectSupplierWitnessPlanList(query);
        Map<String, String> processLabels = dictLabelMap(PROCESS_DICT);
        Map<String, String> witnessPointLabels = dictLabelMap(WITNESS_POINT_DICT);
        rows.forEach(plan -> fillLabels(plan, processLabels, witnessPointLabels));
        return rows;
    }

    @Override
    public SfSupplierWitnessPlan selectById(Long planId)
    {
        SfSupplierWitnessPlan plan = supplierWitnessPlanMapper.selectSupplierWitnessPlanById(planId);
        if (plan == null)
        {
            throw new ServiceException("供方见证计划不存在或已删除");
        }
        plan.setLinkedWorkContacts(supplierWitnessPlanMapper.selectLinkedWorkContacts(planId));
        fillLabels(plan);
        return plan;
    }

    @Override
    public List<SfSupplierWitnessPlanLog> selectLogs(Long planId)
    {
        selectById(planId);
        List<SfSupplierWitnessPlanLog> rows = supplierWitnessPlanMapper.selectSupplierWitnessPlanLogs(planId);
        for (SfSupplierWitnessPlanLog row : rows)
        {
            row.setActionLabel(SfSupplierWitnessPlanAction.label(row.getActionType()));
            row.setBeforeStatusLabel(statusLabel(row.getBeforeStatus()));
            row.setAfterStatusLabel(statusLabel(row.getAfterStatus()));
        }
        return rows;
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public int insert(SfSupplierWitnessPlan plan, String operName, Long userId)
    {
        return insert(plan, operName, userId, false);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public int insert(SfSupplierWitnessPlan plan, String operName, Long userId, boolean confirmDuplicate)
    {
        return insertNew(plan, operName, userId, SfSupplierWitnessPlanAction.CREATE, confirmDuplicate, true);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public int copy(SfSupplierWitnessPlan plan, String operName, Long userId)
    {
        prepareCopyFields(plan);
        return insertNew(plan, operName, userId, SfSupplierWitnessPlanAction.COPY, false, false);
    }

    private void prepareCopyFields(SfSupplierWitnessPlan plan)
    {
        if (plan == null)
        {
            return;
        }
        plan.setSourcePlanId(null);
        plan.setSourceRowKey(null);
        plan.setSourceSnapshotJson(null);
        plan.setSerialNo(null);
        String jobNo = trim(plan.getJobNo());
        if (StringUtils.isNotEmpty(jobNo))
        {
            plan.setJobNo(jobNo + COPY_JOB_NO_SUFFIX);
        }
    }

    private int insertNew(SfSupplierWitnessPlan plan, String operName, Long userId,
            SfSupplierWitnessPlanAction action, boolean confirmDuplicate, boolean duplicateConfirmationSupported)
    {
        plan.setPlanId(null);
        // 选点来源快照由服务端重建；普通新增和复制已由Controller清空来源。
        var sourceSnapshot = plan.getSourcePlanId() == null || StringUtils.isBlank(plan.getSourceSnapshotJson())
                ? null : JSON.parseObject(plan.getSourceSnapshotJson());
        plan.setSerialNo(com.liangyu.system.utils.NuclearWitnessSequence.text(sourceSnapshot == null ? null : sourceSnapshot.getString("serialNo")));
        plan.setCurrentNoticeId(null);
        plan.setCurrentNoticeNo(null);
        plan.setActualWitnessDate(null);
        plan.setExceptionNote(null);
        prepareBaseFields(plan);
        if (!confirmDuplicate && hasDuplicatePlan(plan, null))
        {
            if (duplicateConfirmationSupported)
            {
                throw duplicateConflict();
            }
            throw duplicatePlanError();
        }
        plan.setActiveKey(confirmDuplicate ? saltedActiveKey(plan) : activeKey(plan));
        plan.setPlanStatus(SfSupplierWitnessPlanStatus.NOTICE_READY.getCode());
        plan.setWitnessResult(defaultInt(plan.getWitnessResult(), SfInternalWitnessResult.NOT_WITNESSED.getCode()));
        plan.setNoticeVersion(0);
        plan.setVersion(0);
        plan.setCreateBy(operName);
        int rows;
        try
        {
            rows = supplierWitnessPlanMapper.insertSupplierWitnessPlan(plan);
        }
        catch (DuplicateKeyException e)
        {
            if (duplicateConfirmationSupported && !confirmDuplicate)
            {
                throw duplicateConflict();
            }
            throw duplicatePlanError();
        }
        appendLog(plan, action, null, plan.getPlanStatus(), null, null, userId, operName);
        notificationService.syncSupplierWitnessPlan(plan.getPlanId());
        return rows;
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public int update(SfSupplierWitnessPlan incoming, String operName, Long userId)
    {
        if (incoming == null || incoming.getPlanId() == null)
        {
            throw new ServiceException("供方见证计划ID不能为空");
        }
        SfSupplierWitnessPlan current = requireLocked(incoming.getPlanId());
        requireVersion(current, incoming.getVersion());
        requireEditable(current);
        String currentDuplicateKey = activeKey(current);
        String currentActiveKey = current.getActiveKey();
        copyEditableFields(current, incoming);
        int beforeStatus = current.getPlanStatus();
        prepareBaseFields(current);
        if (hasDuplicatePlan(current, current.getPlanId()))
        {
            throw duplicatePlanError();
        }
        if (Objects.equals(currentDuplicateKey, activeKey(current)))
        {
            current.setActiveKey(currentActiveKey);
        }
        current.setUpdateBy(operName);
        int rows;
        try
        {
            rows = supplierWitnessPlanMapper.updateSupplierWitnessPlan(current);
        }
        catch (DuplicateKeyException e)
        {
            throw duplicatePlanError();
        }
        requireAffected(rows, "计划已被其他用户修改，请刷新后重试");
        current.setVersion(defaultInt(current.getVersion(), 0) + 1);
        appendLog(current, SfSupplierWitnessPlanAction.UPDATE, beforeStatus, current.getPlanStatus(), null, null,
                userId, operName);
        notificationService.syncSupplierWitnessPlan(current.getPlanId());
        return rows;
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public int delete(Long[] planIds, String operName, Long userId)
    {
        if (planIds == null || planIds.length == 0)
        {
            throw new ServiceException("请选择要删除的供方见证计划");
        }
        List<SfSupplierWitnessPlan> locked = lockDistinct(planIds);
        for (SfSupplierWitnessPlan plan : locked)
        {
            requireEditable(plan);
        }
        for (SfSupplierWitnessPlan plan : locked)
        {
            requireAffected(supplierWitnessPlanMapper.softDeleteSupplierWitnessPlan(plan.getPlanId(), plan.getVersion(),
                    operName), "计划已被其他用户修改，请刷新后重试");
            plan.setVersion(defaultInt(plan.getVersion(), 0) + 1);
            appendLog(plan, SfSupplierWitnessPlanAction.DELETE, plan.getPlanStatus(), plan.getPlanStatus(), null, null,
                    userId, operName);
            notificationService.syncSupplierWitnessPlan(plan.getPlanId());
        }
        return locked.size();
    }

    @Override
    public List<Map<String, Object>> selectComponentOptions(String keyword, String selectedValue, Integer pageNum,
            Integer pageSize)
    {
        return supplierWitnessPlanMapper.selectComponentOptions(OptionSearchUtils.normalizeKeyword(keyword),
                trim(selectedValue), OptionSearchUtils.normalizePageSize(pageSize),
                OptionSearchUtils.pageOffset(pageNum, pageSize));
    }

    @Override
    public List<Map<String, Object>> selectProcessOptions(String componentName, String keyword, String selectedValue,
            Integer pageNum, Integer pageSize)
    {
        if (StringUtils.isBlank(componentName))
        {
            return List.of();
        }
        return supplierWitnessPlanMapper.selectProcessOptions(trim(componentName),
                OptionSearchUtils.normalizeKeyword(keyword), trim(selectedValue),
                OptionSearchUtils.normalizePageSize(pageSize), OptionSearchUtils.pageOffset(pageNum, pageSize));
    }

    @Override
    public List<Map<String, Object>> selectWitnessPointOptions(String componentName, String planProcess,
            String keyword, String selectedValue, Integer pageNum, Integer pageSize)
    {
        return supplierWitnessPlanMapper.selectWitnessPointOptions(trim(componentName), trim(planProcess),
                OptionSearchUtils.normalizeKeyword(keyword), trim(selectedValue),
                OptionSearchUtils.normalizePageSize(pageSize), OptionSearchUtils.pageOffset(pageNum, pageSize));
    }

    @Override
    public void writeImportTemplate(HttpServletResponse response)
    {
        try { writeImportTemplateWorkbook(response); }
        catch (IOException error) { throw new ServiceException("供方见证计划导入模板下载失败"); }
    }

    /** 就绪前运行完整渲染路径并丢弃结果；每次下载仍重新读取有效字典，不复用模板或业务数据。 */
    @jakarta.annotation.PostConstruct
    public void initializeTemplateRuntime()
    {
        try { writeImportTemplateWorkbook(null); }
        catch (IOException error) { throw new IllegalStateException("Excel 运行库初始化失败", error); }
    }

    /** 空响应仅供启动预热，正常下载的表头、实时字典、文件名及关闭规则共用原实现。 */
    private void writeImportTemplateWorkbook(HttpServletResponse response) throws IOException
    {
        try (Workbook workbook = new XSSFWorkbook())
        {
            Sheet sheet = workbook.createSheet(SHEET_NAME);
            org.apache.poi.ss.usermodel.CellStyle dateStyle = workbook.createCellStyle();
            dateStyle.setDataFormat(workbook.getCreationHelper().createDataFormat().getFormat("yyyy-MM-dd"));
            org.apache.poi.ss.usermodel.CellStyle phoneStyle = workbook.createCellStyle();
            phoneStyle.setDataFormat(workbook.getCreationHelper().createDataFormat().getFormat("@"));
            Row header = sheet.createRow(0);
            for (int i = 0; i < IMPORT_HEADERS.size(); i++)
            {
                Cell cell = header.createCell(i);
                String name = IMPORT_HEADERS.get(i);
                cell.setCellValue(REQUIRED_HEADERS.contains(name) ? name + "*" : name);
                sheet.setColumnWidth(i, 20 * 256);
                if ("供方联系电话".equals(name) || "监理联系电话".equals(name))
                {
                    sheet.setDefaultColumnStyle(i, phoneStyle);
                }
                if (DATE_HEADERS.contains(name))
                {
                    sheet.setDefaultColumnStyle(i, dateStyle);
                }
            }
            importTemplateService.decorate(workbook, "supplier");
            if (response != null)
            {
                response.setContentType("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet");
                FileUtils.setImportTemplateResponseHeader(response, "供方见证计划", IMPORT_TEMPLATE_VERSION);
            }
            workbook.write(response == null ? java.io.OutputStream.nullOutputStream() : response.getOutputStream());
        }
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public Map<String, Object> importData(MultipartFile file, String operName, Long userId)
    {
        validateImportFile(file);
        byte[] bytes = readBytes(file);
        ImportParseResult parsed;
        try
        {
            parsed = parseWorkbook(bytes);
            validateImportRows(parsed);
        }
        catch (ServiceException e)
        {
            return fatalImportResult(bytes, file.getOriginalFilename(), e.getMessage());
        }
        if (!parsed.errors.isEmpty())
        {
            return failedImportResult(bytes, file.getOriginalFilename(), parsed);
        }
        int inserted = 0;
        int updated = 0;
        for (ImportRow importRow : parsed.rows)
        {
            SfSupplierWitnessPlan plan = importRow.plan;
            List<SfSupplierWitnessPlan> matches = duplicatePlans(plan);
            if (matches.isEmpty())
            {
                plan.setPlanStatus(SfSupplierWitnessPlanStatus.NOTICE_READY.getCode());
                plan.setVersion(0);
                plan.setNoticeVersion(0);
                plan.setCreateBy(operName);
                supplierWitnessPlanMapper.insertSupplierWitnessPlan(plan);
                appendLog(plan, SfSupplierWitnessPlanAction.IMPORT_CREATE, null, plan.getPlanStatus(),
                        "Excel导入", null, userId, operName);
                notificationService.syncSupplierWitnessPlan(plan.getPlanId());
                inserted++;
            }
            else
            {
                if (matches.size() > 1)
                {
                    throw new ServiceException("存在多条相同供方见证计划，无法确定更新对象，请手工处理");
                }
                SfSupplierWitnessPlan existing = matches.get(0);
                String currentActiveKey = existing.getActiveKey();
                copyEditableFields(existing, plan);
                prepareBaseFields(existing);
                existing.setActiveKey(currentActiveKey);
                existing.setUpdateBy(operName);
                requireAffected(supplierWitnessPlanMapper.updateSupplierWitnessPlan(existing),
                        "计划已被其他用户修改，请重新导入");
                existing.setVersion(defaultInt(existing.getVersion(), 0) + 1);
                appendLog(existing, SfSupplierWitnessPlanAction.IMPORT_UPDATE, existing.getPlanStatus(),
                        existing.getPlanStatus(), "Excel导入", null, userId, operName);
                notificationService.syncSupplierWitnessPlan(existing.getPlanId());
                updated++;
            }
        }
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("total", parsed.rows.size());
        result.put("success", parsed.rows.size());
        result.put("inserted", inserted);
        result.put("updated", updated);
        result.put("skipped", 0);
        result.put("failedCount", 0);
        result.put("failed", false);
        result.put("errors", List.of());
        return result;
    }

    /** 导入写库前完成 label 转 value、业务校验、重复键和现有状态校验，实现真正的整批原子性。 */
    private void validateImportRows(ImportParseResult parsed)
    {
        List<SfDictData> processes = supplierDictItems(PROCESS_DICT);
        List<SfDictData> witnessPoints = supplierDictItems(WITNESS_POINT_DICT);
        Set<String> seen = new HashSet<>();
        for (ImportRow row : parsed.rows)
        {
            try
            {
                row.plan.setPlanProcess(SfImportDictResolver.resolveValueByLabel(row.plan.getPlanProcess(),
                        processes, "工序名称", true));
                row.plan.setWitnessPoint(SfImportDictResolver.resolveValueByLabel(row.plan.getWitnessPoint(),
                        witnessPoints, "见证点", false));
                prepareBaseFields(row.plan);
                if (!seen.add(row.plan.getActiveKey()))
                {
                    row.error("工号、工序、部件名称、见证点在文件内重复", "项目工号");
                }
                List<SfSupplierWitnessPlan> matches = duplicatePlans(row.plan);
                if (matches.size() > 1)
                {
                    row.error("存在多条相同供方见证计划，无法确定更新对象，请手工处理", "项目工号");
                }
                else if (matches.size() == 1
                        && (!Integer.valueOf(SfSupplierWitnessPlanStatus.NOTICE_READY.getCode())
                                .equals(matches.get(0).getPlanStatus())
                                || matches.get(0).getCurrentNoticeId() != null))
                {
                    row.error("匹配计划不是待发通知单状态或存在有效通知，不能导入更新", "项目工号");
                }
            }
            catch (ServiceException e)
            {
                row.error(e.getMessage(), guessColumn(e.getMessage()));
            }
            parsed.errors.addAll(row.errors);
            parsed.marks.addAll(row.marks);
        }
    }

    private ImportParseResult parseWorkbook(byte[] bytes)
    {
        try (Workbook workbook = WorkbookFactory.create(new ByteArrayInputStream(bytes)))
        {
            Sheet sheet = firstBusinessSheet(workbook);
            Header header = findHeader(sheet);
            ImportParseResult result = new ImportParseResult(sheet.getSheetName(), header.rowIndex,
                    header.lastColumnIndex);
            DataFormatter formatter = new DataFormatter();
            for (int rowIndex = header.rowIndex + 1; rowIndex <= sheet.getLastRowNum(); rowIndex++)
            {
                Row excelRow = sheet.getRow(rowIndex);
                if (excelRow == null || isBlankRow(excelRow, header.columns.values(), formatter))
                {
                    continue;
                }
                ImportRow row = new ImportRow(sheet.getSheetName(), rowIndex, header.rowIndex,
                        header.lastColumnIndex, header.columns, header.names);
                SfSupplierWitnessPlan plan = new SfSupplierWitnessPlan();
                plan.setJobNo(text(excelRow, header, "项目工号", formatter));
                plan.setProjectName(text(excelRow, header, "项目名称", formatter));
                plan.setPlanBasis(parseOption(text(excelRow, header, "计划依据类型", formatter),
                        planBasisValues(), row, "计划依据类型"));
                plan.setComponentName(text(excelRow, header, "部件名称", formatter));
                plan.setPlanProcess(text(excelRow, header, "工序名称", formatter));
                plan.setWitnessPoint(text(excelRow, header, "见证点", formatter));
                plan.setPlannedWitnessDate(parseDate(excelRow, header, "计划见证日期", formatter, row));
                plan.setNoticeDays(parseInteger(text(excelRow, header, "提前通知天数", formatter), row,
                        "提前通知天数"));
                plan.setNoticeDate(parseDate(excelRow, header, "提前通知日期", formatter, row));
                plan.setOwnerName(text(excelRow, header, "负责人", formatter));
                plan.setWitnessResult(parseOption(text(excelRow, header, "见证结果", formatter),
                        witnessResultValues(), row, "见证结果"));
                plan.setRemark(text(excelRow, header, "备注", formatter));
                plan.setSupplierName(text(excelRow, header, "供方名称", formatter));
                plan.setSupplierContact(text(excelRow, header, "供方联系人", formatter));
                plan.setSupplierPhone(rawText(excelRow, header, "供方联系电话", formatter));
                plan.setSupervisionUnit(text(excelRow, header, "监理单位", formatter));
                plan.setSupervisionRepresentative(text(excelRow, header, "监理方代表", formatter));
                plan.setSupervisionPhone(rawText(excelRow, header, "监理联系电话", formatter));
                plan.setPurchaseOwnerName(text(excelRow, header, "采购条线负责人", formatter));
                plan.setProductStorageDate(parseDate(excelRow, header, "产品入库日期", formatter, row));
                plan.setMqcpFlag(parseOption(text(excelRow, header, "是否已上MQCP平台", formatter),
                        yesNoValues(), row, "是否已上MQCP平台"));
                BusinessTextNormalizer.normalizeBean(plan);
                row.plan = plan;
                result.rows.add(row);
            }
            if (result.rows.isEmpty())
            {
                throw new ServiceException("导入文件没有可处理的数据行");
            }
            return result;
        }
        catch (ServiceException e)
        {
            throw e;
        }
        catch (Exception e)
        {
            throw new ServiceException("导入文件无法读取，请确认文件未损坏且格式为.xlsx或.xls");
        }
    }

    private Header findHeader(Sheet sheet)
    {
        DataFormatter formatter = new DataFormatter();
        for (int rowIndex = 0; rowIndex <= Math.min(7, sheet.getLastRowNum()); rowIndex++)
        {
            Row row = sheet.getRow(rowIndex);
            if (row == null)
            {
                continue;
            }
            Map<String, Integer> columns = new LinkedHashMap<>();
            Map<String, String> names = new LinkedHashMap<>();
            for (int columnIndex = 0; columnIndex < row.getLastCellNum(); columnIndex++)
            {
                String name = normalizeHeader(formatter.formatCellValue(row.getCell(columnIndex)));
                if (IMPORT_HEADERS.contains(name))
                {
                    names.put(name, formatter.formatCellValue(row.getCell(columnIndex)));
                    if (columns.putIfAbsent(name, columnIndex) != null)
                    {
                        throw new ServiceException("导入表头重复：" + name);
                    }
                }
            }
            if (columns.containsKey("项目工号"))
            {
                List<String> missing = REQUIRED_HEADERS.stream().filter(name -> !columns.containsKey(name)).toList();
                if (!missing.isEmpty())
                {
                    throw new ServiceException("导入表头缺少必填列：" + String.join("、", missing));
                }
                return new Header(rowIndex, Math.max(row.getLastCellNum() - 1, 0), columns, names);
            }
        }
        throw new ServiceException("前8行未找到包含“项目工号”的有效表头");
    }

    @Override
    public void exportCurrentView(HttpServletResponse response, SfSupplierWitnessPlanCurrentViewExportRequest request)
    {
        validateExportRequest(request);
        List<SfSupplierWitnessPlan> rows = resolveExportRows(request);
        if (rows.isEmpty())
        {
            throw badRequest(CurrentViewExportScope.ALL.equals(request.getScope())
                    ? "当前筛选条件下没有可导出的供方见证计划" : "请选择要导出的供方见证计划");
        }
        List<CurrentViewExcelExporter.Column<SfSupplierWitnessPlan>> columns = resolveExportColumns(
                request.getView().getColumns());
        columns = currentViewExportColumnTitleResolver.resolve(request.getView().getTableName(), columns);
        CurrentViewExcelExporter.export(response, rows, columns, "供方见证计划当前列表", "供方见证计划当前列表.xlsx");
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public SfSupplierWitnessPlan requireNoticeReadyForCreate(Long planId)
    {
        SfSupplierWitnessPlan plan = requireLocked(planId);
        if (!Integer.valueOf(SfSupplierWitnessPlanStatus.NOTICE_READY.getCode()).equals(plan.getPlanStatus()))
        {
            throw new ServiceException("请选择待发通知单状态的供方见证计划");
        }
        requireEditable(plan);
        if (plan.getPlannedWitnessDate() == null)
        {
            throw new ServiceException("计划见证日期不能为空");
        }
        validateSupplierDictionaries(plan);
        return plan;
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void bindCreatedNotice(Long planId, Long noticeId, String noticeNo, String operName, Long userId)
    {
        SfSupplierWitnessPlan plan = requireLocked(planId);
        if (plan.getCurrentNoticeId() != null)
        {
            if (Objects.equals(plan.getCurrentNoticeId(), noticeId))
            {
                return;
            }
            throw new ServiceException("该计划已存在有效见证通知单");
        }
        if (!Integer.valueOf(SfSupplierWitnessPlanStatus.NOTICE_READY.getCode()).equals(plan.getPlanStatus()))
        {
            throw new ServiceException("计划状态已变化，请刷新后重试");
        }
        int before = plan.getPlanStatus();
        plan.setCurrentNoticeId(noticeId);
        plan.setCurrentNoticeNo(noticeNo);
        plan.setNoticeVersion(defaultInt(plan.getNoticeVersion(), 0) + 1);
        plan.setPlanStatus(SfSupplierWitnessPlanStatus.WAIT_EXECUTION.getCode());
        plan.setUpdateBy(operName);
        requireAffected(supplierWitnessPlanMapper.updateSupplierWitnessPlanState(plan), "计划状态已变化，请刷新后重试");
        appendLog(plan, SfSupplierWitnessPlanAction.NOTICE_CREATE, before, plan.getPlanStatus(), null, noticeId,
                userId, operName);
        notificationService.syncSupplierWitnessPlan(plan.getPlanId());
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void markNoticeSubmitted(SfWitnessNotice notice, String operName, Long userId)
    {
        syncNoticeStatus(notice, SfSupplierWitnessPlanStatus.EXECUTING, SfSupplierWitnessPlanAction.NOTICE_SUBMIT,
                null, operName, userId, false);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void markNoticeCompleted(SfWitnessNotice notice, String operName, Long userId)
    {
        syncNoticeStatus(notice, SfSupplierWitnessPlanStatus.EXECUTION_DONE,
                SfSupplierWitnessPlanAction.NOTICE_COMPLETE, notice.getRemark(), operName, userId, true);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void invalidateNotice(SfWitnessNotice notice, String reason, String operName, Long userId)
    {
        if (notice == null || notice.getSupplierPlanId() == null)
        {
            return;
        }
        SfSupplierWitnessPlan plan = requireLocked(notice.getSupplierPlanId());
        // 旧通知的迟到终止/删除回调不得释放后来版本的编辑锁。
        if (!matchesCurrentNotice(plan, notice))
        {
            return;
        }
        int before = plan.getPlanStatus();
        plan.setCurrentNoticeId(null);
        plan.setCurrentNoticeNo(null);
        plan.setPlanStatus(SfSupplierWitnessPlanStatus.NOTICE_READY.getCode());
        plan.setActualWitnessDate(null);
        plan.setWitnessResult(SfInternalWitnessResult.NOT_WITNESSED.getCode());
        plan.setExceptionNote(trim(reason));
        plan.setUpdateBy(operName);
        requireAffected(supplierWitnessPlanMapper.updateSupplierWitnessPlanState(plan), "计划状态已变化，请刷新后重试");
        appendLog(plan, SfSupplierWitnessPlanAction.NOTICE_INVALIDATE, before, plan.getPlanStatus(), reason,
                notice.getNoticeId(), userId, operName);
        notificationService.syncSupplierWitnessPlan(plan.getPlanId());
    }

    @Override
    public SfSupplierWitnessPlan requireReissueReady(Long planId)
    {
        SfSupplierWitnessPlan plan = requireLocked(planId);
        if (!Integer.valueOf(SfSupplierWitnessPlanStatus.REISSUE_REQUIRED.getCode()).equals(plan.getPlanStatus()))
            throw new ServiceException("该供方见证计划当前不需要重发通知单");
        return plan;
    }

    @Override
    public void bindReissuedNotice(SfWitnessNotice previous, SfWitnessNotice next, String operator, Long userId)
    {
        SfSupplierWitnessPlan plan = requireReissueReady(previous.getSupplierPlanId());
        if (!Objects.equals(plan.getCurrentNoticeId(), previous.getNoticeId()))
            throw new ServiceException("已有新的见证通知，请刷新后继续填写");
        plan.setCurrentNoticeId(next.getNoticeId());
        plan.setCurrentNoticeNo(next.getNoticeNo());
        plan.setNoticeVersion(defaultInt(plan.getNoticeVersion(), 0) + 1);
        plan.setUpdateBy(operator);
        requireAffected(supplierWitnessPlanMapper.updateSupplierWitnessPlanState(plan), "计划状态已变化，请刷新后重试");
        appendLog(plan, SfSupplierWitnessPlanAction.NOTICE_CREATE, plan.getPlanStatus(), plan.getPlanStatus(),
                "不合格重发通知草稿", next.getNoticeId(), userId, operator);
    }

    @Override
    public void markNoticeUnqualified(SfWitnessNotice notice, String operator, Long userId)
    {
        syncNoticeStatus(notice, SfSupplierWitnessPlanStatus.REISSUE_REQUIRED,
                SfSupplierWitnessPlanAction.NOTICE_COMPLETE, "见证不合格请重发通知单", operator, userId, true);
    }

    @Override
    public void restorePreviousNotice(SfWitnessNotice draft, SfWitnessNotice previous, String operator, Long userId)
    {
        SfSupplierWitnessPlan plan = requireLocked(draft.getSupplierPlanId());
        if (!Objects.equals(plan.getCurrentNoticeId(), draft.getNoticeId())) return;
        int before = plan.getPlanStatus();
        plan.setCurrentNoticeId(previous.getNoticeId());
        plan.setCurrentNoticeNo(previous.getNoticeNo());
        plan.setPlanStatus(SfSupplierWitnessPlanStatus.REISSUE_REQUIRED.getCode());
        plan.setUpdateBy(operator);
        requireAffected(supplierWitnessPlanMapper.updateSupplierWitnessPlanState(plan), "计划状态已变化，请刷新后重试");
        appendLog(plan, SfSupplierWitnessPlanAction.NOTICE_INVALIDATE, before, plan.getPlanStatus(),
                "删除重发草稿，恢复上一通知", draft.getNoticeId(), userId, operator);
        notificationService.syncSupplierWitnessPlan(plan.getPlanId());
    }

    private void syncNoticeStatus(SfWitnessNotice notice, SfSupplierWitnessPlanStatus target,
            SfSupplierWitnessPlanAction action, String opinion, String operName, Long userId, boolean completed)
    {
        if (notice == null || notice.getSupplierPlanId() == null)
        {
            return;
        }
        SfSupplierWitnessPlan plan = requireLocked(notice.getSupplierPlanId());
        if (!matchesCurrentNotice(plan, notice))
        {
            return;
        }
        int before = plan.getPlanStatus();
        plan.setPlanStatus(target.getCode());
        if (completed)
        {
            plan.setActualWitnessDate(notice.getCustomerAttendDate() == null
                    ? notice.getWitnessDate() : notice.getCustomerAttendDate());
            plan.setWitnessResult(notice.getWitnessResult());
            plan.setExceptionNote(trim(opinion));
        }
        plan.setUpdateBy(operName);
        requireAffected(supplierWitnessPlanMapper.updateSupplierWitnessPlanState(plan), "计划状态已变化，请刷新后重试");
        appendLog(plan, action, before, plan.getPlanStatus(), opinion, notice.getNoticeId(), userId, operName);
        notificationService.syncSupplierWitnessPlan(plan.getPlanId());
    }

    private List<SfSupplierWitnessPlan> duplicatePlans(SfSupplierWitnessPlan plan)
    {
        List<SfSupplierWitnessPlan> matches = supplierWitnessPlanMapper
                .selectActiveSupplierWitnessPlansByJobNo(plan.getJobNo());
        if (matches == null)
        {
            return List.of();
        }
        String duplicateKey = activeKey(plan);
        return matches.stream().filter(match -> Objects.equals(activeKey(match), duplicateKey)).toList();
    }

    private boolean hasDuplicatePlan(SfSupplierWitnessPlan plan, Long selfId)
    {
        return duplicatePlans(plan).stream().anyMatch(match -> !Objects.equals(match.getPlanId(), selfId));
    }

    private ServiceException duplicateConflict()
    {
        return new ServiceException(DUPLICATE_CONFIRM_MESSAGE, HttpStatus.CONFLICT);
    }

    private ServiceException duplicatePlanError()
    {
        return new ServiceException("同一工号、工序、部件名称和见证点的供方见证计划已存在");
    }

    /** 规范化并校验可写字段；导入预检需要先生成唯一键，再判断新增或更新。 */
    private void prepareBaseFields(SfSupplierWitnessPlan plan)
    {
        normalize(plan);
        if (StringUtils.isEmpty(plan.getJobNo()))
        {
            throw new ServiceException("项目工号不能为空");
        }
        if (StringUtils.isEmpty(plan.getComponentName()))
        {
            throw new ServiceException("部件名称不能为空");
        }
        if (StringUtils.isEmpty(plan.getWitnessPoint()))
        {
            throw new ServiceException("见证点不能为空");
        }
        if (plan.getNoticeDays() < 0 || plan.getNoticeDays() > MAX_NOTICE_DAYS)
        {
            throw new ServiceException("提前通知天数必须在0到365之间");
        }
        plan.setNoticeDate(calculateNoticeDate(plan.getPlannedWitnessDate(), plan.getNoticeDays()));
        validatePhone(plan.getSupplierPhone(), "供方联系电话");
        validatePhone(plan.getSupervisionPhone(), "监理联系电话");
        validateSupplierDictionaries(plan, true);
        Integer agreementStatus = supervisionAgreementMapper.selectAgreementStatusByJobNo(plan.getJobNo());
        // 是否核电取协议台账上用户维护的值，与厂内见证计划同一口径，不再由签订情况推断。
        if (plan.getIsNuclear() == null) plan.setIsNuclear(BusinessYesNo.defaultNo(
                supervisionAgreementMapper.selectAgreementIsNuclearByJobNo(plan.getJobNo())));
        if (plan.getPlanBasis() == null)
        {
            plan.setPlanBasis(agreementStatus);
        }
        if (StringUtils.isEmpty(plan.getProjectName()))
        {
            plan.setProjectName(trim(supervisionAgreementMapper.selectProjectNameByJobNo(plan.getJobNo())));
        }
        plan.setActiveKey(activeKey(plan));
    }

    /**
     * 通知下发仍要求共用业务字典值；来源原文只在计划保存阶段按快照保留。
     */
    private void validateSupplierDictionaries(SfSupplierWitnessPlan plan)
    {
        validateSupplierDictionaries(plan, false);
    }

    private void validateSupplierDictionaries(SfSupplierWitnessPlan plan, boolean allowSourceText)
    {
        Map<String, String> witnessPoints = dictLabelMap(WITNESS_POINT_DICT);
        if (!witnessPoints.containsKey(trim(plan.getWitnessPoint())) && !(allowSourceText && isSourceTextWitnessPoint(plan)))
        {
            throw new ServiceException("见证点不在见证点字典中，请先维护数据字典");
        }
        if (StringUtils.isNotBlank(plan.getPlanProcess())
                && !dictLabelMap(PROCESS_DICT).containsKey(trim(plan.getPlanProcess())))
        {
            throw new ServiceException("工序不在作业计划工序字典中，请先维护数据字典");
        }
    }

    /** 源快照由选点创建服务生成，普通新增/复制清空来源，编辑仅保留数据库中的原快照。 */
    private boolean isSourceTextWitnessPoint(SfSupplierWitnessPlan plan)
    {
        if (plan.getSourcePlanId() == null || StringUtils.isBlank(plan.getSourceRowKey())
                || StringUtils.isBlank(plan.getWitnessPoint()) || StringUtils.isBlank(plan.getSourceSnapshotJson())) return false;
        try
        {
            var snapshot = JSON.parseObject(plan.getSourceSnapshotJson());
            return snapshot != null && "quality-plan-text".equals(snapshot.getString("witnessPointOrigin"))
                    && snapshot.get("templateId") == null && "unmatched".equals(snapshot.getString("matchStatus"))
                    && Objects.equals(plan.getSourcePlanId(), snapshot.getLong("planId"))
                    && Objects.equals(plan.getSourceRowKey(), snapshot.getString("sourceRowKey"))
                    && Objects.equals(BusinessTextNormalizer.normalize(plan.getWitnessPoint(), BusinessTextNormalizer.resolveMode("witnessPoint")),
                            BusinessTextNormalizer.normalize(snapshot.getString("procedure"), BusinessTextNormalizer.resolveMode("witnessPoint")));
        }
        catch (RuntimeException ignored)
        {
            return false;
        }
    }

    private void normalize(SfSupplierWitnessPlan plan)
    {
        BusinessTextNormalizer.normalizeBean(plan);
        plan.setProductType(trim(plan.getProductType()));
        if (plan.getProductType().length() > 100) throw new ServiceException("产品类型长度不能超过100个字符");
        plan.setJobNo(trim(plan.getJobNo()));
        plan.setProjectName(trim(plan.getProjectName()));
        plan.setComponentName(trim(plan.getComponentName()));
        plan.setPlanProcess(trim(plan.getPlanProcess()));
        plan.setWitnessPoint(trim(plan.getWitnessPoint()));
        plan.setOwnerName(trim(plan.getOwnerName()));
        plan.setSupplierName(trim(plan.getSupplierName()));
        plan.setSupplierContact(trim(plan.getSupplierContact()));
        plan.setSupplierPhone(plan.getSupplierPhone() == null ? "" : plan.getSupplierPhone());
        plan.setSupervisionUnit(trim(plan.getSupervisionUnit()));
        plan.setSupervisionRepresentative(trim(plan.getSupervisionRepresentative()));
        plan.setSupervisionPhone(plan.getSupervisionPhone() == null ? "" : plan.getSupervisionPhone());
        plan.setPurchaseOwnerName(trim(plan.getPurchaseOwnerName()));
        plan.setRemark(trim(plan.getRemark()));
        plan.setNoticeDays(plan.getNoticeDays() == null ? 0 : plan.getNoticeDays());
        plan.setWitnessResult(defaultInt(plan.getWitnessResult(), SfInternalWitnessResult.NOT_WITNESSED.getCode()));
        plan.setMqcpFlag(defaultInt(plan.getMqcpFlag(), 0));
    }

    /** 按计划自身提前自然日重算通知日期，保存后不再受全局默认值追溯覆盖。 */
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

    private void normalizeQuery(SfSupplierWitnessPlan query)
    {
        if (query == null)
        {
            return;
        }
        query.setFilter(trim(query.getFilter()));
        query.setJobNo(trim(query.getJobNo()));
        query.setProjectName(trim(query.getProjectName()));
        query.setComponentName(trim(query.getComponentName()));
        query.setWitnessPoint(trim(query.getWitnessPoint()));
        query.setSupplierName(trim(query.getSupplierName()));
    }

    private void copyEditableFields(SfSupplierWitnessPlan target, SfSupplierWitnessPlan source)
    {
        if (source.getProductType() != null) target.setProductType(source.getProductType());
        if (source.getIsNuclear() != null) target.setIsNuclear(source.getIsNuclear());
        target.setJobNo(source.getJobNo());
        target.setProjectName(source.getProjectName());
        target.setPlanBasis(source.getPlanBasis());
        target.setComponentName(source.getComponentName());
        target.setPlanProcess(source.getPlanProcess());
        target.setWitnessPoint(source.getWitnessPoint());
        target.setPlannedWitnessDate(source.getPlannedWitnessDate());
        target.setNoticeDays(source.getNoticeDays());
        target.setNoticeDate(source.getNoticeDate());
        target.setOwnerName(source.getOwnerName());
        target.setWitnessResult(source.getWitnessResult());
        target.setSupplierName(source.getSupplierName());
        target.setSupplierContact(source.getSupplierContact());
        target.setSupplierPhone(source.getSupplierPhone());
        target.setSupervisionUnit(source.getSupervisionUnit());
        target.setSupervisionRepresentative(source.getSupervisionRepresentative());
        target.setSupervisionPhone(source.getSupervisionPhone());
        target.setPurchaseOwnerName(source.getPurchaseOwnerName());
        target.setProductStorageDate(source.getProductStorageDate());
        target.setMqcpFlag(source.getMqcpFlag());
        target.setRemark(source.getRemark());
    }

    private List<SfSupplierWitnessPlan> lockDistinct(Long[] planIds)
    {
        LinkedHashSet<Long> ids = new LinkedHashSet<>();
        for (Long planId : planIds)
        {
            if (planId == null || planId <= 0 || !ids.add(planId))
            {
                throw new ServiceException("供方见证计划ID必须为不重复的正整数");
            }
        }
        List<SfSupplierWitnessPlan> rows = new ArrayList<>();
        ids.stream().sorted().forEach(planId -> rows.add(requireLocked(planId)));
        return rows;
    }

    private SfSupplierWitnessPlan requireLocked(Long planId)
    {
        SfSupplierWitnessPlan plan = supplierWitnessPlanMapper.selectSupplierWitnessPlanByIdForUpdate(planId);
        if (plan == null)
        {
            throw new ServiceException("供方见证计划不存在或已删除");
        }
        return plan;
    }

    private void requireEditable(SfSupplierWitnessPlan plan)
    {
        if (!Integer.valueOf(SfSupplierWitnessPlanStatus.NOTICE_READY.getCode()).equals(plan.getPlanStatus()))
        {
            throw new ServiceException("当前供方见证计划不是待发通知单状态，不能修改或删除");
        }
        if (plan.getCurrentNoticeId() != null)
        {
            throw new ServiceException("存在有效见证通知单，请先终止或作废通知单后再修改计划");
        }
    }

    private void requireVersion(SfSupplierWitnessPlan current, Integer requested)
    {
        if (requested == null || !Objects.equals(current.getVersion(), requested))
        {
            throw new ServiceException("计划已被其他用户修改，请刷新后重试");
        }
    }

    /** 通知回写必须同时匹配当前通知ID及创建时的计划内容版本。 */
    private boolean matchesCurrentNotice(SfSupplierWitnessPlan plan, SfWitnessNotice notice)
    {
        return Objects.equals(plan.getCurrentNoticeId(), notice.getNoticeId())
                && Objects.equals(plan.getVersion(), notice.getSupplierPlanVersion());
    }

    private void appendLog(SfSupplierWitnessPlan plan, SfSupplierWitnessPlanAction action, Integer before,
            Integer after, String opinion, Long noticeId, Long userId, String operName)
    {
        SfSupplierWitnessPlanLog log = new SfSupplierWitnessPlanLog();
        log.setPlanId(plan.getPlanId());
        log.setActionType(action.getCode());
        log.setBeforeStatus(before);
        log.setAfterStatus(after);
        log.setPlanVersion(defaultInt(plan.getVersion(), 0));
        log.setOpinion(trim(opinion));
        log.setNoticeId(noticeId);
        log.setNoticeVersion(plan.getNoticeVersion());
        log.setOperatorUserId(userId);
        log.setOperatorName(operName);
        supplierWitnessPlanMapper.insertSupplierWitnessPlanLog(log);
    }

    private void fillLabels(SfSupplierWitnessPlan plan)
    {
        fillLabels(plan, dictLabelMap(PROCESS_DICT), dictLabelMap(WITNESS_POINT_DICT));
    }

    private void fillLabels(SfSupplierWitnessPlan plan, Map<String, String> processLabels,
            Map<String, String> witnessPointLabels)
    {
        plan.setPlanProcessLabel(dictLabel(processLabels, plan.getPlanProcess()));
        plan.setWitnessPointLabel(isSourceTextWitnessPoint(plan) ? plan.getWitnessPoint() : dictLabel(witnessPointLabels, plan.getWitnessPoint()));
        plan.setPlanStatusLabel(statusLabel(plan.getPlanStatus()));
        SfInternalWitnessResult result = SfInternalWitnessResult.fromCode(plan.getWitnessResult());
        plan.setWitnessResultLabel(result == null ? "未知" : result.getLabel());
        plan.setMqcpFlagLabel(Integer.valueOf(1).equals(plan.getMqcpFlag()) ? "是" : "否");
        plan.setIsNuclearLabel(Integer.valueOf(1).equals(plan.getIsNuclear()) ? "是" : "否");
        boolean noticeReady = Integer.valueOf(SfSupplierWitnessPlanStatus.NOTICE_READY.getCode())
                .equals(plan.getPlanStatus());
        plan.setEditable(noticeReady && plan.getCurrentNoticeId() == null);
        plan.setReadonlyReason(!noticeReady
                ? "当前供方见证计划不是待发通知单状态，不能修改或删除"
                : plan.getCurrentNoticeId() == null ? null : "存在有效见证通知单，请先终止或作废通知单后再修改计划");
    }

    /** 动态解析页面菜单，避免业务字典接口和部署 SQL 依赖历史菜单 ID。 */
    private Long supplierWitnessPlanMenuId()
    {
        return menuMapper.selectMenuList(new SysMenu()).stream()
                .filter(menu -> "C".equals(menu.getMenuType()))
                .filter(menu -> LIST_PERMISSION.equals(menu.getPerms()))
                .map(SysMenu::getMenuId)
                .findFirst()
                .orElse(null);
    }

    private List<SfDictData> supplierDictItems(String dictType)
    {
        Long menuId = supplierWitnessPlanMenuId();
        if (menuId == null)
        {
            return List.of();
        }
        List<SfDictData> items = dictDataService.selectDictDataByType(menuId, dictType);
        return items == null ? List.of() : items;
    }

    private Map<String, String> dictLabelMap(String dictType)
    {
        Map<String, String> labels = new LinkedHashMap<>();
        for (SfDictData item : supplierDictItems(dictType))
        {
            labels.put(trim(item.getDictValue()), trim(item.getDictLabel()));
        }
        return labels;
    }

    private String dictLabel(Map<String, String> labels, String value)
    {
        String normalized = trim(value);
        return labels.getOrDefault(normalized, normalized);
    }

    private String statusLabel(Integer code)
    {
        SfSupplierWitnessPlanStatus status = SfSupplierWitnessPlanStatus.fromCode(code);
        return status == null ? "未知" : status.getLabel();
    }

    private String activeKey(SfSupplierWitnessPlan plan)
    {
        String raw = String.join("\u001f", normalizeKeyPart(plan.getJobNo()), normalizeKeyPart(plan.getPlanProcess()),
                normalizeKeyPart(plan.getComponentName()), normalizeKeyPart(plan.getWitnessPoint()));
        return BusinessIntegrity.planKey("supplier-plan-key-v1", raw);
    }

    private String normalizeKeyPart(String value)
    {
        return StringUtils.defaultString(BusinessTextNormalizer.normalize(value, BusinessTextMode.COMPACT))
                .toLowerCase(Locale.ROOT);
    }

    private String saltedActiveKey(SfSupplierWitnessPlan plan)
    {
        return BusinessIntegrity.planKey("supplier-plan-confirmed-duplicate-v1", activeKey(plan), UUID.randomUUID().toString());
    }

    /** 联系号码按普通文本处理，只校验存储容量，供手工录入和导入共用。 */
    private void validatePhone(String value, String field)
    {
        if (value != null && value.length() > 50)
        {
            throw new ServiceException(field + "长度不能超过50个字符");
        }
    }

    private void requireAffected(int rows, String message)
    {
        if (rows != 1)
        {
            throw new ServiceException(message);
        }
    }

    private List<Map<String, Object>> options(Object[][] values)
    {
        List<Map<String, Object>> rows = new ArrayList<>();
        for (Object[] value : values)
        {
            Map<String, Object> option = new LinkedHashMap<>();
            option.put("label", value[0]);
            option.put("value", value[1]);
            rows.add(option);
        }
        return rows;
    }

    private void validateImportFile(MultipartFile file)
    {
        if (file == null || file.isEmpty())
        {
            throw new ServiceException("请选择要导入的Excel文件");
        }
        String name = StringUtils.defaultString(file.getOriginalFilename()).toLowerCase();
        if (!name.endsWith(".xlsx") && !name.endsWith(".xls"))
        {
            throw new ServiceException("仅支持.xlsx或.xls文件");
        }
    }

    private byte[] readBytes(MultipartFile file)
    {
        try
        {
            return file.getBytes();
        }
        catch (IOException e)
        {
            throw new ServiceException("导入文件读取失败，请重新上传");
        }
    }

    private Sheet firstBusinessSheet(Workbook workbook)
    {
        for (int i = 0; i < workbook.getNumberOfSheets(); i++)
        {
            Sheet sheet = workbook.getSheetAt(i);
            if (!ExcelImportErrorFileUtils.isManagedSystemSheetName(sheet.getSheetName()))
            {
                return sheet;
            }
        }
        throw new ServiceException("导入文件没有可识别的业务工作表");
    }

    private boolean isBlankRow(Row row, Iterable<Integer> indexes, DataFormatter formatter)
    {
        for (Integer index : indexes)
        {
            if (StringUtils.isNotBlank(formatter.formatCellValue(row.getCell(index))))
            {
                return false;
            }
        }
        return true;
    }

    private String text(Row row, Header header, String name, DataFormatter formatter)
    {
        return trim(rawText(row, header, name, formatter));
    }

    /** 联系号码保留单元格的前导零、空格和符号，避免按数字或普通名称规范化。 */
    private String rawText(Row row, Header header, String name, DataFormatter formatter)
    {
        Integer index = header.columns.get(name);
        return index == null ? "" : formatter.formatCellValue(row.getCell(index));
    }

    private Date parseDate(Row row, Header header, String name, DataFormatter formatter, ImportRow importRow)
    {
        Integer index = header.columns.get(name);
        if (index == null)
        {
            return null;
        }
        Cell cell = row.getCell(index);
        if (cell == null || cell.getCellType() == CellType.BLANK)
        {
            return null;
        }
        if (cell.getCellType() == CellType.NUMERIC && DateUtil.isCellDateFormatted(cell))
        {
            return cell.getDateCellValue();
        }
        String value = trim(formatter.formatCellValue(cell));
        if (StringUtils.isEmpty(value))
        {
            return null;
        }
        for (String pattern : List.of("yyyy-MM-dd", "yyyy/M/d", "yyyy年M月d日"))
        {
            SimpleDateFormat format = new SimpleDateFormat(pattern);
            format.setLenient(false);
            try
            {
                return format.parse(value);
            }
            catch (ParseException ignored)
            {
                // 继续尝试下一个明确格式。
            }
        }
        importRow.error(name + "格式非法，应为yyyy-MM-dd", name);
        return null;
    }

    private Integer parseInteger(String value, ImportRow row, String name)
    {
        if (StringUtils.isEmpty(value))
        {
            return 0;
        }
        try
        {
            return Integer.valueOf(value.replace(".0", ""));
        }
        catch (NumberFormatException e)
        {
            row.error(name + "必须为整数", name);
            return 0;
        }
    }

    private Integer parseOption(String value, Map<String, Integer> values, ImportRow row, String name)
    {
        if (StringUtils.isEmpty(value))
        {
            return null;
        }
        Integer result = values.get(value);
        if (result == null)
        {
            row.error(name + "[" + value + "]不是有效显示名称，可填写："
                    + String.join("、", values.keySet()), name);
        }
        return result;
    }

    private Map<String, Integer> planBasisValues()
    {
        Map<String, Integer> values = new LinkedHashMap<>();
        for (Map<String, Object> option : planBasisOptions())
            values.put((String) option.get("label"), (Integer) option.get("value"));
        return values;
    }

    private List<Map<String, Object>> planBasisOptions()
    {
        List<Map<String, Object>> values = options(new Object[][] {
            { "监造协议已签订", 0 }, { "监造协议待签订", 1 }, { "监造协议洽谈中", 2 }, { "无监造", 3 },
            { "核电MQCP", 4 }, { "项目MPP，由服务事业部负责", 5 }, { "预投工号，事业部负责", 6 }
        });
        List<SfDictData> statuses = dictDataService.selectDictDataByDictType("agreement_status");
        if (statuses != null) for (SfDictData status : statuses)
        {
            String code = StringUtils.trimToEmpty(status.getDictValue());
            if (!code.matches("\\d+")) continue;
            int number;
            try { number = Integer.parseInt(code); }
            catch (NumberFormatException ignored) { continue; }
            if (number < 7) continue;
            values.add(Map.of("label", status.getDictLabel(), "value", number));
        }
        return values;
    }

    private Map<String, Integer> witnessResultValues()
    {
        Map<String, Integer> values = new LinkedHashMap<>();
        for (SfInternalWitnessResult item : SfInternalWitnessResult.values())
        {
            values.put(item.getLabel(), item.getCode());
        }
        return values;
    }

    private Map<String, Integer> yesNoValues()
    {
        return Map.of("否", 0, "是", 1);
    }

    /** 仅在供方菜单内兼容历史表头，保留原工作簿供错误标注和重新导入。 */
    private String normalizeHeader(String value)
    {
        String normalized = trim(value).replace("*", "").replace("＊", "");
        return switch (normalized.replace(" ", ""))
        {
            case "工号" -> "项目工号";
            case "项目" -> "项目名称";
            case "计划依据" -> "计划依据类型";
            case "部件", "见证部件", "见证部件名称" -> "部件名称";
            case "工序", "作业计划工序", "作业工序" -> "工序名称";
            case "通知日期" -> "提前通知日期";
            case "供方", "供方名称（若有）" -> "供方名称";
            case "监造单位" -> "监理单位";
            case "监造代表" -> "监理方代表";
            case "监造联系电话" -> "监理联系电话";
            case "采购负责人" -> "采购条线负责人";
            case "产品入库期" -> "产品入库日期";
            case "是否MQCP" -> "是否已上MQCP平台";
            case "见证状态" -> "见证结果";
            default -> normalized;
        };
    }

    private String guessColumn(String message)
    {
        for (String header : IMPORT_HEADERS)
        {
            if (message != null && message.contains(header))
            {
                return header;
            }
        }
        return "项目工号";
    }

    private Map<String, Object> fatalImportResult(byte[] bytes, String fileName, String message)
    {
        ImportParseResult parsed = new ImportParseResult(SHEET_NAME, 0, 0);
        parsed.errors.add(Map.of("rowNumber", 0, "columnName", "文件", "message", message));
        Map<String, Object> result = failedResultBase(0, parsed.errors);
        try
        {
            result.put("errorFileName", ExcelImportErrorFileUtils.markAndSaveDetails(bytes, fileName,
                    new ImportSummary(0, 0, 0, 0, null, message, "前8行包含工号、部件名称、见证点表头",
                            "请按模板修正后重新导入"),
                    List.of(new ErrorDetail(null, null, "文件", message))));
        }
        catch (UtilException ignored)
        {
            result.put("message", message);
        }
        return result;
    }

    private Map<String, Object> failedImportResult(byte[] bytes, String fileName, ImportParseResult parsed)
    {
        Map<String, Object> result = failedResultBase(parsed.rows.size(), parsed.errors);
        try
        {
            result.put("errorFileName", ExcelImportErrorFileUtils.markAndSave(bytes, fileName, parsed.marks,
                    new ImportSummary(parsed.rows.size(), 0, parsed.rows.size(), 0, null)));
            result.put("errorWorkbookMode", "row_marked");
        }
        catch (UtilException e)
        {
            result.put("message", "错误文件生成失败：" + e.getMessage());
        }
        return result;
    }

    private Map<String, Object> failedResultBase(int total, List<Map<String, Object>> errors)
    {
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("total", total);
        result.put("success", 0);
        result.put("inserted", 0);
        result.put("updated", 0);
        result.put("skipped", 0);
        result.put("failedCount", total);
        result.put("failed", true);
        result.put("errors", errors);
        return result;
    }

    private void validateExportRequest(SfSupplierWitnessPlanCurrentViewExportRequest request)
    {
        if (request == null)
        {
            throw badRequest("导出参数不能为空");
        }
        request.assertNoUnknownFields();
        if (request.getScope() == null || request.getView() == null || !TABLE_NAME.equals(request.getView().getTableName()))
        {
            throw badRequest("导出范围或当前视图表格标识无效");
        }
        if (request.getView().getColumns() == null || request.getView().getColumns().isEmpty())
        {
            throw badRequest("当前视图至少保留一个可导出业务列");
        }
    }

    private List<SfSupplierWitnessPlan> resolveExportRows(SfSupplierWitnessPlanCurrentViewExportRequest request)
    {
        SfSupplierWitnessPlan query = new SfSupplierWitnessPlan();
        if (CurrentViewExportScope.SELECTED.equals(request.getScope()))
        {
            if (request.getPlanIds() == null || request.getPlanIds().isEmpty())
            {
                throw badRequest("请选择要导出的供方见证计划");
            }
            query.setPlanIds(new LinkedHashSet<>(request.getPlanIds()).toArray(Long[]::new));
        }
        else
        {
            query.setFilter(request.getFilter());
            query.setJobNo(request.getJobNo());
            query.setProjectName(request.getProjectName());
            query.setComponentName(request.getComponentName());
            query.setWitnessPoint(request.getWitnessPoint());
            query.setSupplierName(request.getSupplierName());
            query.setPlanStatus(request.getPlanStatus());
        }
        List<SfSupplierWitnessPlan> rows = new ArrayList<>(selectList(query));
        if (StringUtils.isNotBlank(request.getOrderByColumn()))
        {
            Comparator<SfSupplierWitnessPlan> comparator = exportComparator(request.getOrderByColumn());
            if ("descending".equalsIgnoreCase(request.getIsAsc()) || "desc".equalsIgnoreCase(request.getIsAsc()))
            {
                comparator = comparator.reversed();
            }
            rows.sort(comparator);
        }
        return rows;
    }

    private Comparator<SfSupplierWitnessPlan> exportComparator(String field)
    {
        return switch (field)
        {
            case "jobNo" -> Comparator.comparing(SfSupplierWitnessPlan::getJobNo, Comparator.nullsLast(String::compareTo));
            case "projectName" -> Comparator.comparing(SfSupplierWitnessPlan::getProjectName, Comparator.nullsLast(String::compareTo));
            case "componentName" -> Comparator.comparing(SfSupplierWitnessPlan::getComponentName, Comparator.nullsLast(String::compareTo));
            case "witnessPoint" -> Comparator.comparing(SfSupplierWitnessPlan::getWitnessPoint, Comparator.nullsLast(String::compareTo));
            case "plannedWitnessDate" -> Comparator.comparing(SfSupplierWitnessPlan::getPlannedWitnessDate, Comparator.nullsLast(Date::compareTo));
            case "planStatus" -> Comparator.comparing(SfSupplierWitnessPlan::getPlanStatus, Comparator.nullsLast(Integer::compareTo));
            case "planBasis" -> Comparator.comparing(SfSupplierWitnessPlan::getPlanBasis, Comparator.nullsLast(Integer::compareTo));
            case "planProcess" -> Comparator.comparing(SfSupplierWitnessPlan::getPlanProcess, Comparator.nullsLast(String::compareTo));
            case "noticeDays" -> Comparator.comparing(SfSupplierWitnessPlan::getNoticeDays, Comparator.nullsLast(Integer::compareTo));
            case "noticeDate" -> Comparator.comparing(SfSupplierWitnessPlan::getNoticeDate, Comparator.nullsLast(Date::compareTo));
            case "ownerName" -> Comparator.comparing(SfSupplierWitnessPlan::getOwnerName, Comparator.nullsLast(String::compareTo));
            case "supplierName" -> Comparator.comparing(SfSupplierWitnessPlan::getSupplierName, Comparator.nullsLast(String::compareTo));
            case "witnessResult" -> Comparator.comparing(SfSupplierWitnessPlan::getWitnessResult, Comparator.nullsLast(Integer::compareTo));
            case "supplierContact" -> Comparator.comparing(SfSupplierWitnessPlan::getSupplierContact, Comparator.nullsLast(String::compareTo));
            case "supplierPhone" -> Comparator.comparing(SfSupplierWitnessPlan::getSupplierPhone, Comparator.nullsLast(String::compareTo));
            case "supervisionUnit" -> Comparator.comparing(SfSupplierWitnessPlan::getSupervisionUnit, Comparator.nullsLast(String::compareTo));
            case "supervisionRepresentative" -> Comparator.comparing(SfSupplierWitnessPlan::getSupervisionRepresentative, Comparator.nullsLast(String::compareTo));
            case "supervisionPhone" -> Comparator.comparing(SfSupplierWitnessPlan::getSupervisionPhone, Comparator.nullsLast(String::compareTo));
            case "purchaseOwnerName" -> Comparator.comparing(SfSupplierWitnessPlan::getPurchaseOwnerName, Comparator.nullsLast(String::compareTo));
            case "productStorageDate" -> Comparator.comparing(SfSupplierWitnessPlan::getProductStorageDate, Comparator.nullsLast(Date::compareTo));
            case "mqcpFlag" -> Comparator.comparing(SfSupplierWitnessPlan::getMqcpFlag, Comparator.nullsLast(Integer::compareTo));
            case "isNuclear" -> Comparator.comparing(SfSupplierWitnessPlan::getIsNuclear, Comparator.nullsLast(Integer::compareTo));
            case "currentNoticeNo" -> Comparator.comparing(SfSupplierWitnessPlan::getCurrentNoticeNo, Comparator.nullsLast(String::compareTo));
            case "actualWitnessDate" -> Comparator.comparing(SfSupplierWitnessPlan::getActualWitnessDate, Comparator.nullsLast(Date::compareTo));
            case "exceptionNote" -> Comparator.comparing(SfSupplierWitnessPlan::getExceptionNote, Comparator.nullsLast(String::compareTo));
            case "remark" -> Comparator.comparing(SfSupplierWitnessPlan::getRemark, Comparator.nullsLast(String::compareTo));
            case "createBy" -> Comparator.comparing(SfSupplierWitnessPlan::getCreateBy, Comparator.nullsLast(String::compareTo));
            case "createTime" -> Comparator.comparing(SfSupplierWitnessPlan::getCreateTime, Comparator.nullsLast(Date::compareTo));
            case "updateBy" -> Comparator.comparing(SfSupplierWitnessPlan::getUpdateBy, Comparator.nullsLast(String::compareTo));
            case "updateTime" -> Comparator.comparing(SfSupplierWitnessPlan::getUpdateTime, Comparator.nullsLast(Date::compareTo));
            default -> throw badRequest("不支持的排序字段：" + field);
        };
    }

    private List<CurrentViewExcelExporter.Column<SfSupplierWitnessPlan>> resolveExportColumns(List<ExportViewColumn> requested)
    {
        Map<String, CurrentViewExcelExporter.Column<SfSupplierWitnessPlan>> registry = exportRegistry();
        List<CurrentViewExcelExporter.Column<SfSupplierWitnessPlan>> result = new ArrayList<>();
        Set<String> seen = new HashSet<>();
        for (ExportViewColumn column : requested)
        {
            String key = column == null ? "" : trim(column.getColumnKey());
            if (!seen.add(key) || !registry.containsKey(key))
            {
                throw badRequest("当前视图包含重复或不可导出的列：" + key);
            }
            CurrentViewExcelExporter.Column<SfSupplierWitnessPlan> registered = registry.get(key);
            int width = column.getWidth() == null ? registered.width() : column.getWidth();
            if (width < 80 || width > 2000)
            {
                throw badRequest("列宽必须在80到2000像素之间：" + key);
            }
            result.add(new CurrentViewExcelExporter.Column<>(registered.key(), registered.title(), width,
                    registered.valueExtractor()));
        }
        return result;
    }

    private Map<String, CurrentViewExcelExporter.Column<SfSupplierWitnessPlan>> exportRegistry()
    {
        Map<String, CurrentViewExcelExporter.Column<SfSupplierWitnessPlan>> registry = new LinkedHashMap<>();
        register(registry, "jobNo", "项目工号", 150, SfSupplierWitnessPlan::getJobNo);
        register(registry, "projectName", "项目名称", 160, SfSupplierWitnessPlan::getProjectName);
        register(registry, "planBasis", "计划依据类型", 130, SfSupplierWitnessPlan::getPlanBasis);
        register(registry, "componentName", "部件名称", 160, SfSupplierWitnessPlan::getComponentName);
        register(registry, "planProcess", "工序名称", 160, SfSupplierWitnessPlan::getPlanProcessLabel);
        register(registry, "witnessPoint", "见证点", 220, SfSupplierWitnessPlan::getWitnessPointLabel);
        register(registry, "plannedWitnessDate", "计划见证日期", 140,
                plan -> formatDate(plan.getPlannedWitnessDate()));
        register(registry, "noticeDays", "提前通知天数", 140, SfSupplierWitnessPlan::getNoticeDays);
        register(registry, "noticeDate", "提前通知日期", 140, plan -> formatDate(plan.getNoticeDate()));
        register(registry, "ownerName", "负责人", 120, SfSupplierWitnessPlan::getOwnerName);
        register(registry, "witnessResult", "见证结果", 140, SfSupplierWitnessPlan::getWitnessResultLabel);
        register(registry, "supplierName", "供方名称", 180, SfSupplierWitnessPlan::getSupplierName);
        register(registry, "supplierContact", "供方联系人", 130, SfSupplierWitnessPlan::getSupplierContact);
        register(registry, "supplierPhone", "供方联系电话", 150, SfSupplierWitnessPlan::getSupplierPhone);
        register(registry, "supervisionUnit", "监理单位", 180, SfSupplierWitnessPlan::getSupervisionUnit);
        register(registry, "supervisionRepresentative", "监理方代表", 130, SfSupplierWitnessPlan::getSupervisionRepresentative);
        register(registry, "supervisionPhone", "监理联系电话", 150, SfSupplierWitnessPlan::getSupervisionPhone);
        register(registry, "purchaseOwnerName", "采购条线负责人", 150, SfSupplierWitnessPlan::getPurchaseOwnerName);
        register(registry, "productStorageDate", "产品入库日期", 140,
                plan -> formatDate(plan.getProductStorageDate()));
        register(registry, "mqcpFlag", "是否已上MQCP平台", 150, SfSupplierWitnessPlan::getMqcpFlagLabel);
        register(registry, "isNuclear", "是否核电", 110, SfSupplierWitnessPlan::getIsNuclearLabel);
        register(registry, "planStatus", "计划状态", 140, SfSupplierWitnessPlan::getPlanStatusLabel);
        register(registry, "remark", "备注", 220, SfSupplierWitnessPlan::getRemark);
        CurrentViewAuditColumns.register("plan-supplier-witness-plan", registry, auditUserMapper);
        return registry;
    }

    private void register(Map<String, CurrentViewExcelExporter.Column<SfSupplierWitnessPlan>> registry, String key,
            String title, int width, Function<SfSupplierWitnessPlan, Object> extractor)
    {
        registry.put(key, new CurrentViewExcelExporter.Column<>(key, title, width, extractor));
    }

    private ServiceException badRequest(String message)
    {
        return new ServiceException(message, HttpStatus.BAD_REQUEST);
    }

    private int defaultInt(Integer value, int fallback)
    {
        return value == null ? fallback : value;
    }

    private String trim(String value)
    {
        return StringUtils.trimToEmpty(value);
    }

    private String formatDate(Date value)
    {
        return value == null ? "" : DateUtils.parseDateToStr("yyyy-MM-dd", value);
    }

    private record Header(int rowIndex, int lastColumnIndex, Map<String, Integer> columns, Map<String, String> names)
    {
    }

    private static final class ImportParseResult
    {
        private final String sheetName;
        private final int headerRow;
        private final int lastColumn;
        private final List<ImportRow> rows = new ArrayList<>();
        private final List<Map<String, Object>> errors = new ArrayList<>();
        private final List<ErrorMark> marks = new ArrayList<>();

        private ImportParseResult(String sheetName, int headerRow, int lastColumn)
        {
            this.sheetName = sheetName;
            this.headerRow = headerRow;
            this.lastColumn = lastColumn;
        }
    }

    private static final class ImportRow
    {
        private final String sheetName;
        private final int rowIndex;
        private final int headerRow;
        private final int lastColumn;
        private final Map<String, Integer> columns;
        private final Map<String, String> names;
        private final List<Map<String, Object>> errors = new ArrayList<>();
        private final List<ErrorMark> marks = new ArrayList<>();
        private SfSupplierWitnessPlan plan;

        private ImportRow(String sheetName, int rowIndex, int headerRow, int lastColumn,
                Map<String, Integer> columns, Map<String, String> names)
        {
            this.sheetName = sheetName;
            this.rowIndex = rowIndex;
            this.headerRow = headerRow;
            this.lastColumn = lastColumn;
            this.columns = columns;
            this.names = names;
        }

        private void error(String message, String columnName)
        {
            int columnIndex = columns.getOrDefault(columnName, 0);
            String originalName = names.getOrDefault(columnName, columnName);
            if (!columnName.equals(originalName))
            {
                message = originalName + "（统一名称：" + columnName + "）：" + message;
            }
            errors.add(Map.of("rowNumber", rowIndex + 1, "columnName", originalName, "message", message));
            marks.add(new ErrorMark(sheetName, rowIndex, columnIndex, headerRow, lastColumn, message));
        }
    }
}
