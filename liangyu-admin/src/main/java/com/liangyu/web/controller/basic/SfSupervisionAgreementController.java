package com.liangyu.web.controller.basic;

import java.util.Collections;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.io.ByteArrayInputStream;
import jakarta.servlet.http.HttpServletResponse;
import org.apache.commons.lang3.StringUtils;
import org.apache.poi.ss.usermodel.DataFormatter;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.ss.usermodel.WorkbookFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;
import com.liangyu.common.annotation.Log;
import com.liangyu.common.config.LiangYuConfig;
import com.liangyu.common.core.controller.BaseController;
import com.liangyu.common.core.domain.AjaxResult;
import com.liangyu.common.core.page.TableDataInfo;
import com.liangyu.common.enums.BusinessType;
import com.liangyu.common.utils.DateUtils;
import com.liangyu.common.utils.file.FileUploadUtils;
import com.liangyu.common.utils.file.FileUtils;
import com.liangyu.common.utils.file.MimeTypeUtils;
import com.liangyu.common.utils.poi.ExcelImportErrorFileUtils;
import com.liangyu.common.utils.poi.ExcelImportErrorFileUtils.ErrorDetail;
import com.liangyu.common.utils.poi.ExcelImportErrorFileUtils.ImportSummary;
import com.liangyu.common.utils.poi.ExcelUtil;
import com.liangyu.framework.config.ServerConfig;
import com.liangyu.system.domain.SfDictData;
import com.liangyu.system.domain.SfSupervisionAgreement;
import com.liangyu.system.domain.vo.SfSupervisionAgreementExportRequest;
import com.liangyu.system.enums.SfSupervisionAgreementDecomposeStatus;
import com.liangyu.system.service.ISfDictDataService;
import com.liangyu.system.service.ISfSupervisionAgreementService;
import com.liangyu.system.service.ISfSupervisionAgreementService.ImportRowContext;

/**
 * 监造协议台账控制器。
 *
 * 功能职责：提供基础设置下监造协议台账的分页查询、详情、新建、编辑、删除、导入、导出和风险识别接口。
 * 输入：页面筛选条件、表单 JSON、Excel 文件、台账 ID 和协议联合键列表。
 * 输出：分页表格数据、操作结果、Excel 文件或协议风险识别结果。
 * 约束：接口权限点与菜单 SQL 保持一致，导入覆盖口径由 Service 层统一处理。
 *
 * @author codex
 */
@RestController
@RequestMapping("/basicSettings/supervisionAgreement")
public class SfSupervisionAgreementController extends BaseController
{
    private static final String SUPERVISOR_PARTY_DICT = "supervisor_party";

    @Autowired
    private ISfSupervisionAgreementService agreementService;

    @Autowired
    private ISfDictDataService dictDataService;

    @Autowired
    private ServerConfig serverConfig;

    /**
     * 查询监造协议模块元数据。
     *
     * @return 字典类型和附件策略
     */
    @PreAuthorize("@ss.hasPermi('basicSettings:supervisionAgreement:list')")
    @GetMapping("/meta")
    public AjaxResult meta()
    {
        return success(agreementService.selectSupervisionAgreementMeta());
    }

    /**
     * 查询监造协议台账列表。
     *
     * @param agreement 查询条件
     * @return 分页后的监造协议台账列表
     */
    @PreAuthorize("@ss.hasPermi('basicSettings:supervisionAgreement:list')")
    @GetMapping("/list")
    public TableDataInfo list(SfSupervisionAgreement agreement)
    {
        startPage();
        List<SfSupervisionAgreement> list = agreementService.selectSupervisionAgreementList(agreement);
        return getDataTable(list);
    }

    /**
     * 导出监造协议台账。
     *
     * @param response HTTP 响应
     * @param agreement 查询条件
     */
    @Log(title = "监造协议台账", businessType = BusinessType.EXPORT)
    @PreAuthorize("@ss.hasPermi('basicSettings:supervisionAgreement:export')")
    @PostMapping("/export")
    public void export(HttpServletResponse response, SfSupervisionAgreementExportRequest request)
    {
        List<SfSupervisionAgreement> list = resolveExportList(request);
        fillExportDictLabels(list);
        ExcelUtil<SfSupervisionAgreement> util = new ExcelUtil<SfSupervisionAgreement>(SfSupervisionAgreement.class);
        util.exportExcel(response, list, "监造协议台账");
    }

    /**
     * 将导出范围转换为台账集合。
     *
     * 输入：全部导出的筛选条件或所选台账 ID。
     * 输出：用于单个 Excel 文件的台账集合。
     * 约束：所选导出按用户选择顺序去重；不存在或已删除记录不纳入结果。
     */
    private List<SfSupervisionAgreement> resolveExportList(SfSupervisionAgreementExportRequest request)
    {
        if (request == null)
        {
            return Collections.emptyList();
        }
        if (Boolean.TRUE.equals(request.getAll()))
        {
            SfSupervisionAgreement query = new SfSupervisionAgreement();
            query.setFactoryJobNoCapacity(request.getFactoryJobNoCapacity());
            query.setProjectName(request.getProjectName());
            query.setAgreementStatus(request.getAgreementStatus());
            query.setSupervisorParty(request.getSupervisorParty());
            query.setOwnerNames(request.getOwnerNames());
            query.setHasAbWitness(request.getHasAbWitness());
            query.setFilter(request.getFilter());
            return agreementService.selectSupervisionAgreementList(query);
        }

        if (request.getAgreementIds() == null || request.getAgreementIds().length == 0)
        {
            return Collections.emptyList();
        }
        List<SfSupervisionAgreement> list = new java.util.ArrayList<>();
        java.util.Set<Long> ids = new java.util.LinkedHashSet<>();
        Collections.addAll(ids, request.getAgreementIds());
        for (Long agreementId : ids)
        {
            if (agreementId == null)
            {
                continue;
            }
            SfSupervisionAgreement agreement = agreementService.selectSupervisionAgreementById(agreementId);
            if (agreement != null)
            {
                list.add(agreement);
            }
        }
        return list;
    }

    /**
     * 导入监造协议台账。
     *
     * @param file Excel 文件
     * @param overwriteExisting 是否覆盖已存在联合键
     * @return 导入结果
     * @throws Exception Excel 解析异常
     */
    @Log(title = "监造协议台账", businessType = BusinessType.IMPORT)
    @PreAuthorize("@ss.hasPermi('basicSettings:supervisionAgreement:import')")
    @PostMapping("/importData")
    public AjaxResult importData(MultipartFile file,
        @RequestParam(value = "overwriteExisting", defaultValue = "false") boolean overwriteExisting) throws Exception
    {
        byte[] workbookBytes = file.getBytes();
        try
        {
            ExcelUtil<SfSupervisionAgreement> util = new ExcelUtil<SfSupervisionAgreement>(SfSupervisionAgreement.class);
            List<SfSupervisionAgreement> agreementList = util.importExcel(new ByteArrayInputStream(workbookBytes));
            List<ImportRowContext> rowContexts = readImportRowContexts(workbookBytes);
            Map<String, Object> result =
                agreementService.importSupervisionAgreement(agreementList, overwriteExisting, getUsername(), rowContexts);
            Object failed = result.get("failed");
            if (failed instanceof Number && ((Number) failed).intValue() > 0)
            {
                attachImportErrorFile(result, workbookBytes, file.getOriginalFilename(),
                    "导入失败，请按错误标注修正后重新导入");
                return AjaxResult.error("导入失败，请按错误标注修正后重新导入", result);
            }
            return AjaxResult.success("导入成功", result);
        }
        catch (Exception e)
        {
            String message = e.getMessage() == null ? "导入模板校验失败" : e.getMessage();
            Map<String, Object> result = importTemplateErrorResult(workbookBytes, file.getOriginalFilename(), message);
            return AjaxResult.error(message, result);
        }
    }

    /**
     * 下载监造协议台账导入模板。
     *
     * @param response HTTP 响应
     */
    @PreAuthorize("@ss.hasPermi('basicSettings:supervisionAgreement:import')")
    @PostMapping("/importTemplate")
    public void importTemplate(HttpServletResponse response)
    {
        ExcelUtil<SfSupervisionAgreement> util = new ExcelUtil<SfSupervisionAgreement>(SfSupervisionAgreement.class);
        util.importTemplateExcel(response, "监造协议台账");
    }

    /**
     * 上传监造协议附件。
     *
     * @param file 协议附件
     * @return 附件访问地址、服务器文件引用、真实大小和服务端上传信息
     * @throws Exception 文件保存异常
     */
    @Log(title = "监造协议附件", businessType = BusinessType.IMPORT)
    @PreAuthorize("@ss.hasAnyPermi('basicSettings:supervisionAgreement:add,basicSettings:supervisionAgreement:edit')")
    @PostMapping("/attachment/upload")
    public AjaxResult uploadAttachment(@RequestParam("file") MultipartFile file) throws Exception
    {
        agreementService.validateAttachmentFile(file);
        FileUploadUtils.UploadedFile uploadedFile = FileUploadUtils
            .uploadOriginalNameWithPreview(LiangYuConfig.getUploadPath(), file, MimeTypeUtils.DEFAULT_ALLOWED_EXTENSION);
        String fileName = uploadedFile.getFileName();
        AjaxResult result = AjaxResult.success();
        result.put("url", serverConfig.getUrl() + fileName);
        result.put("fileName", fileName);
        result.put("previewFileName", uploadedFile.getPreviewFileName());
        result.put("newFileName", FileUtils.getName(fileName));
        result.put("originalFilename", file.getOriginalFilename());
        result.put("size", file.getSize());
        result.put("uploadBy", getUsername());
        result.put("uploadTime", DateUtils.getTime());
        return result;
    }

    /**
     * 根据 ID 查询监造协议台账。
     *
     * @param agreementId 台账 ID
     * @return 监造协议台账详情
     */
    @PreAuthorize("@ss.hasPermi('basicSettings:supervisionAgreement:query')")
    @GetMapping("/{agreementId}")
    public AjaxResult getInfo(@PathVariable Long agreementId)
    {
        return success(agreementService.selectSupervisionAgreementById(agreementId));
    }

    /**
     * 新增监造协议台账。
     *
     * @param agreement 表单数据
     * @return 操作结果
     */
    @Log(title = "监造协议台账", businessType = BusinessType.INSERT)
    @PreAuthorize("@ss.hasPermi('basicSettings:supervisionAgreement:add')")
    @PostMapping
    public AjaxResult add(@Validated @RequestBody SfSupervisionAgreement agreement)
    {
        agreement.setCreateBy(getUsername());
        return toAjax(agreementService.insertSupervisionAgreement(agreement));
    }

    /**
     * 修改监造协议台账。
     *
     * @param agreement 表单数据
     * @return 操作结果
     */
    @Log(title = "监造协议台账", businessType = BusinessType.UPDATE)
    @PreAuthorize("@ss.hasPermi('basicSettings:supervisionAgreement:edit')")
    @PutMapping
    public AjaxResult edit(@Validated @RequestBody SfSupervisionAgreement agreement)
    {
        agreement.setUpdateBy(getUsername());
        return toAjax(agreementService.updateSupervisionAgreement(agreement));
    }

    /**
     * 删除监造协议台账。
     *
     * @param agreementIds 台账 ID 数组
     * @return 操作结果
     */
    @Log(title = "监造协议台账", businessType = BusinessType.DELETE)
    @PreAuthorize("@ss.hasPermi('basicSettings:supervisionAgreement:remove')")
    @DeleteMapping("/{agreementIds}")
    public AjaxResult remove(@PathVariable Long[] agreementIds)
    {
        return toAjax(agreementService.deleteSupervisionAgreementByIds(agreementIds, getUsername()));
    }

    /**
     * 批量查询协议风险。
     *
     * @param agreementKeys 厂内工号及容量和项目名称联合键列表
     * @return 每个联合键的协议风险识别结果
     */
    @Log(title = "监造协议台账", businessType = BusinessType.OTHER)
    @PreAuthorize("@ss.hasPermi('basicSettings:supervisionAgreement:query')")
    @PostMapping("/risks")
    public AjaxResult risks(@RequestBody(required = false) List<SfSupervisionAgreement> agreementKeys)
    {
        return success(agreementService.selectAgreementRisks(
            agreementKeys == null ? Collections.emptyList() : agreementKeys));
    }

    /**
     * 导出前将监理方业务字典和分解状态编码转换为显示标签。
     *
     * @param list 待导出的监造协议台账
     */
    private void fillExportDictLabels(List<SfSupervisionAgreement> list)
    {
        List<SfDictData> supervisorParties = dictDataService.selectDictDataByDictType(SUPERVISOR_PARTY_DICT);
        for (SfSupervisionAgreement item : list)
        {
            item.setSupervisorParty(toDictLabel(supervisorParties, item.getSupervisorParty()));
            item.setDecomposeStatus(toDecomposeStatusLabel(item.getDecomposeStatus()));
        }
    }

    /**
     * 将分解状态编码转换为固定枚举标签，未知值保留原值用于追溯。
     *
     * @param value 分解状态编码
     * @return 枚举标签或原值
     */
    private String toDecomposeStatusLabel(String value)
    {
        SfSupervisionAgreementDecomposeStatus status =
            SfSupervisionAgreementDecomposeStatus.fromCode(value);
        return status == null ? value : status.getLabel();
    }

    /**
     * 将业务字典存储值转换为显示标签，未匹配时保留原值用于追溯。
     *
     * @param options 启用字典项
     * @param value 存储值或历史显示值
     * @return 当前字典标签或原值
     */
    private String toDictLabel(List<SfDictData> options, String value)
    {
        if (value == null || options == null)
        {
            return value;
        }
        for (SfDictData option : options)
        {
            if (value.equals(option.getDictValue()) || value.equals(option.getDictLabel()))
            {
                return option.getDictLabel();
            }
        }
        return value;
    }

    /**
     * 构造模板校验失败结果并补充可下载的“导入错误标注”工作簿。
     */
    private List<ImportRowContext> readImportRowContexts(byte[] workbookBytes) throws Exception
    {
        List<ImportRowContext> contexts = new ArrayList<>();
        try (Workbook workbook = WorkbookFactory.create(new ByteArrayInputStream(workbookBytes)))
        {
            Sheet sheet = workbook.getSheetAt(0);
            DataFormatter formatter = new DataFormatter();
            Row headerRow = sheet.getRow(0);
            Map<String, Integer> columns = new HashMap<>();
            if (headerRow != null)
            {
                for (int i = 0; i < headerRow.getLastCellNum(); i++)
                {
                    String header = normalizeImportHeader(formatter.formatCellValue(headerRow.getCell(i)));
                    if (StringUtils.isNotBlank(header))
                    {
                        columns.put(header, i + 1);
                    }
                }
            }
            for (int i = 1; i <= sheet.getLastRowNum(); i++)
            {
                Row row = sheet.getRow(i);
                if (row != null && hasImportRowText(row, formatter))
                {
                    contexts.add(new ImportRowContext(sheet.getSheetName(), i + 1, columns));
                }
            }
        }
        return contexts;
    }

    private boolean hasImportRowText(Row row, DataFormatter formatter)
    {
        for (int i = 0; i < row.getLastCellNum(); i++)
        {
            if (StringUtils.isNotBlank(formatter.formatCellValue(row.getCell(i))))
            {
                return true;
            }
        }
        return false;
    }

    private String normalizeImportHeader(String text)
    {
        return StringUtils.defaultString(text).replaceAll("\\s+", "");
    }

    private Map<String, Object> importTemplateErrorResult(byte[] workbookBytes, String originalFilename,
        String message)
    {
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("total", 0);
        result.put("success", 0);
        result.put("failed", 1);
        result.put("failedCount", 1);
        result.put("errorCount", 1);
        result.put("errors", List.of(message));
        result.put("message", message);
        attachImportErrorFile(result, workbookBytes, originalFilename, message);
        return result;
    }

    /**
     * 将业务校验错误写回原工作簿副本的“导入错误标注”Sheet。
     */
    private void attachImportErrorFile(Map<String, Object> result, byte[] workbookBytes,
        String originalFilename, String message)
    {
        List<ErrorDetail> details = ExcelImportErrorFileUtils.errorDetailsFrom(result.get("errors"));
        if (details.isEmpty())
        {
            return;
        }
        try
        {
            int total = intValue(result.get("total"));
            int success = intValue(result.get("success"));
            int failed = Math.max(details.size(), intValue(result.get("failed")));
            result.put("failedCount", failed);
            result.put("errorCount", failed);
            result.put("errorFileName", ExcelImportErrorFileUtils.markAndSaveDetails(workbookBytes,
                originalFilename, new ImportSummary(total, success, failed, 0, null, message, null, null),
                details));
            result.put("errorWorkbookMode", hasCellMarks(details) ? "row_marked" : "file_summary");
        }
        catch (Exception e)
        {
            result.put("message", message + "；错误文件生成失败：" + e.getMessage());
        }
    }

    private boolean hasCellMarks(List<ErrorDetail> details)
    {
        return details.stream().anyMatch(detail -> detail != null
            && detail.sheetName() != null && detail.rowNumber() != null && detail.columnIndex() != null);
    }

    private int intValue(Object value)
    {
        return value instanceof Number ? ((Number) value).intValue() : 0;
    }
}
