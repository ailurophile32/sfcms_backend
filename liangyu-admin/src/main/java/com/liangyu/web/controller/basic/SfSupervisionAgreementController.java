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
import com.liangyu.common.constant.HttpStatus;
import com.liangyu.common.core.controller.BaseController;
import com.liangyu.common.core.domain.AjaxResult;
import com.liangyu.common.core.page.PageDomain;
import com.liangyu.common.core.page.TableDataInfo;
import com.liangyu.common.core.page.TableSupport;
import com.liangyu.common.enums.BusinessType;
import com.liangyu.common.exception.ServiceException;
import com.liangyu.common.utils.DateUtils;
import com.liangyu.common.utils.ExceptionMessages;
import com.liangyu.common.utils.PageUtils;
import com.liangyu.common.utils.SecurityUtils;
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
import com.liangyu.system.domain.vo.SfSupervisionAgreementCurrentViewExportRequest;
import com.liangyu.system.service.ISfDictDataService;
import com.liangyu.system.service.ISfSupervisionAgreementService;
import com.liangyu.system.service.ISfSupervisionAgreementService.ImportRowContext;
import com.liangyu.system.service.impl.SfImportDictionaryConfirmationService;
import com.liangyu.system.utils.SfBusinessListOrderBy;

/**
 * 监造协议台账控制器。
 *
 * 功能职责：提供基础设置下监造协议台账的分页查询、详情、新建、编辑、删除、导入、导出和风险识别接口。
 * 输入：页面筛选条件、表单 JSON、Excel 文件、台账 ID 和协议联合键列表。
 * 输出：分页表格数据、操作结果、Excel 文件或协议风险识别结果。
 * 约束：接口权限点与菜单 SQL 保持一致，导入覆盖口径由 Service 层统一处理。
 *
 * @author HYH
 */
@RestController
@RequestMapping("/basicSettings/supervisionAgreement")
public class SfSupervisionAgreementController extends BaseController
{
    @org.springframework.beans.factory.annotation.Autowired
    private com.liangyu.system.service.impl.SfImportTemplateService importTemplateService;

    @Autowired
    private SfImportDictionaryConfirmationService importDictionaryConfirmationService;

    /** 导入模板版本，模板表头或结构变化时提升，文件名随之变为 {业务名}导入模板_v{版本}.xlsx。 */
    private static final int IMPORT_TEMPLATE_VERSION = 3;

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

    /** 查询本模块可选的当前有效见证点模板产品类型。 */
    @PreAuthorize("@ss.hasPermi('basicSettings:supervisionAgreement:list')")
    @GetMapping("/product-type-options")
    public AjaxResult productTypeOptions(@RequestParam(required = false) String keyword,
            @RequestParam(required = false) String selectedValue,
            @RequestParam(required = false) Integer pageNum,
            @RequestParam(required = false) Integer pageSize)
    {
        return success(agreementService.selectProductTypeOptions(keyword, selectedValue, pageNum, pageSize));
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
        PageDomain pageDomain = TableSupport.buildPageRequest();
        PageUtils.startPage(SfBusinessListOrderBy.resolveSupervisionAgreement(
            pageDomain.getOrderByColumn(), pageDomain.getIsAsc()));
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
        if (list.isEmpty())
        {
            throw new ServiceException(Boolean.TRUE.equals(request.getAll())
                ? "当前筛选条件下没有可导出的监造协议台账" : "请选择要导出的监造协议台账",
                HttpStatus.BAD_REQUEST);
        }
        fillExportDisplayValues(list);
        ExcelUtil<SfSupervisionAgreement> util = new ExcelUtil<SfSupervisionAgreement>(SfSupervisionAgreement.class);
        util.exportExcel(response, list, "监造协议台账");
    }

    /**
     * 按当前列表最终可见列导出监造协议台账。
     *
     * @param response HTTP响应
     * @param request 强类型当前视图请求
     * @return 参数或文件生成错误；成功时文件已写入响应并返回null
     */
    @Log(title = "监造协议台账当前视图", businessType = BusinessType.EXPORT)
    @PreAuthorize("@ss.hasPermi('basicSettings:supervisionAgreement:export')")
    @PostMapping("/export/current-view")
    public Object exportCurrentView(HttpServletResponse response,
            @RequestBody(required = false) SfSupervisionAgreementCurrentViewExportRequest request)
    {
        try
        {
            if (request == null)
            {
                throw new ServiceException("导出参数不能为空", HttpStatus.BAD_REQUEST);
            }
            request.assertNoUnknownFields();
            agreementService.exportCurrentView(response, request);
            return null;
        }
        catch (ServiceException exception)
        {
            int status = Integer.valueOf(HttpStatus.BAD_REQUEST).equals(exception.getCode())
                ? HttpStatus.BAD_REQUEST : HttpStatus.ERROR;
            response.reset();
            response.setStatus(status);
            return AjaxResult.error(status, exception.getMessage());
        }
    }

    /**
     * 将导出范围转换为台账集合。
     *
     * 输入：全部导出的筛选条件或所选台账 ID。
     * 输出：用于单个 Excel 文件的台账集合。
     * 约束：所选导出保持用户选择顺序；非法、重复或不存在ID均整次失败。
     */
    private List<SfSupervisionAgreement> resolveExportList(SfSupervisionAgreementExportRequest request)
    {
        if (request == null)
        {
            throw new ServiceException("导出参数不能为空", HttpStatus.BAD_REQUEST);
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
            throw new ServiceException("请选择要导出的监造协议台账", HttpStatus.BAD_REQUEST);
        }
        List<Long> selectedIds = new ArrayList<>();
        java.util.Set<Long> seen = new java.util.LinkedHashSet<>();
        for (Long agreementId : request.getAgreementIds())
        {
            if (agreementId == null || agreementId <= 0)
            {
                throw new ServiceException("监造协议台账ID必须为正整数", HttpStatus.BAD_REQUEST);
            }
            if (!seen.add(agreementId))
            {
                throw new ServiceException("监造协议台账ID存在重复值：" + agreementId,
                    HttpStatus.BAD_REQUEST);
            }
            selectedIds.add(agreementId);
        }
        Map<Long, SfSupervisionAgreement> agreementsById = new LinkedHashMap<>();
        for (SfSupervisionAgreement agreement : agreementService.selectSupervisionAgreementByIds(selectedIds))
        {
            agreementsById.put(agreement.getAgreementId(), agreement);
        }
        List<SfSupervisionAgreement> list = new ArrayList<>();
        for (Long agreementId : selectedIds)
        {
            SfSupervisionAgreement agreement = agreementsById.get(agreementId);
            if (agreement == null)
            {
                throw new ServiceException("监造协议台账ID " + agreementId + " 不存在或已失效",
                    HttpStatus.BAD_REQUEST);
            }
            list.add(agreement);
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
        @RequestParam(value = "overwriteExisting", defaultValue = "false") boolean overwriteExisting,
        @RequestParam(value = "confirmationToken", required = false) String confirmationToken)
    {
        return importDictionaryConfirmationService.execute("agreement", file, confirmationToken,
            String.valueOf(overwriteExisting), getUsername(), SecurityUtils.getUserId(),
            () -> executeAgreementImport(file, overwriteExisting));
    }

    private AjaxResult executeAgreementImport(MultipartFile file, boolean overwriteExisting)
    {
        byte[] workbookBytes;
        try
        {
            workbookBytes = file.getBytes();
        }
        catch (Exception e)
        {
            return AjaxResult.error("读取导入文件失败，请重新选择完整文件");
        }
        try
        {
            ExcelUtil<SfSupervisionAgreement> util = new ExcelUtil<SfSupervisionAgreement>(SfSupervisionAgreement.class);
            Map<String, String> statusValues = new LinkedHashMap<>();
            List<SfDictData> statuses = dictDataService.selectDictDataByDictType("agreement_status");
            if (statuses != null) for (SfDictData status : statuses)
            {
                if (!"0".equals(status.getStatus())) continue;
                String label = StringUtils.trimToEmpty(status.getDictLabel());
                String oldValue = statusValues.putIfAbsent(label, status.getDictValue());
                if (oldValue != null)
                {
                    throw new ServiceException("监造协议/ITP/MQCP签订情况显示名称[" + label
                        + "]对应多个启用字典项，请先维护唯一显示名称");
                }
            }
            util.setImportValueMapping("agreementStatus", statusValues);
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
            logger.error("监造协议导入失败", e);
            String message = ExceptionMessages.importMessage(e);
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
        util.importTemplateExcel(response, "监造协议台账", "监造协议台账", IMPORT_TEMPLATE_VERSION, workbook -> importTemplateService.decorate(workbook, "agreement"));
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
     * 导出前补齐完整台账的人员和字典显示值。
     *
     * @param list 待导出的监造协议台账
     * 约束：分解状态保留编码交给 @Excel 转换，避免中文标签被二次转换为空。
     */
    private void fillExportDisplayValues(List<SfSupervisionAgreement> list)
    {
        List<SfDictData> supervisorParties = dictDataService.selectDictDataByDictType(SUPERVISOR_PARTY_DICT);
        for (SfSupervisionAgreement item : list)
        {
            item.setSupervisorParty(toDictLabel(supervisorParties, item.getSupervisorParty()));
            item.setSupervisors(StringUtils.defaultIfBlank(item.getSupervisorNames(), item.getSupervisors()));
            item.setOwnerNames(StringUtils.defaultIfBlank(item.getOwnerDisplayNames(), item.getOwnerNames()));
            item.setDecomposeStatus(StringUtils.defaultIfBlank(item.getDecomposeStatus(), "0"));
        }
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
            int failed = total;
            result.put("failedCount", failed);
            result.put("errorCount", details.size());
            result.put("errorRowCount", ExcelImportErrorFileUtils.countErrorRows(details));
            result.put("errorFileName", ExcelImportErrorFileUtils.markAndSaveDetails(workbookBytes,
                originalFilename, new ImportSummary(total, success, failed, 0, null, message, null, null),
                details));
            result.put("errorWorkbookMode", hasCellMarks(details) ? "row_marked" : "file_summary");
        }
        catch (Exception e)
        {
            logger.error("监造协议导入错误文件生成失败", e);
            result.put("message", message + "；错误文件生成失败，请联系管理员");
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
