package com.liangyu.web.controller.system;

import java.io.IOException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.validation.annotation.Validated;
import jakarta.validation.groups.Default;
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
import com.liangyu.common.core.controller.BaseController;
import com.liangyu.common.core.domain.AjaxResult;
import com.liangyu.common.core.page.TableDataInfo;
import com.liangyu.common.enums.BusinessType;
import com.liangyu.common.exception.ServiceException;
import com.liangyu.common.utils.poi.ExcelImportErrorFileUtils;
import com.liangyu.common.utils.poi.ExcelImportErrorFileUtils.ErrorDetail;
import com.liangyu.common.utils.poi.ExcelImportErrorFileUtils.ImportSummary;
import com.liangyu.system.domain.SfDictData;
import com.liangyu.system.utils.DictionaryItems;
import com.liangyu.system.service.ISfDictDataService;
import com.liangyu.system.service.ISfDictTypeService;
import com.liangyu.system.domain.dto.SfBusinessDictDataBatchRequest;
import com.liangyu.common.utils.SecurityUtils;
import org.springframework.security.access.AccessDeniedException;

/**
 * 业务数据字典项。
 */
@RestController
@RequestMapping("/system/business-dict/data")
public class SfDictDataController extends BaseController
{
    @Autowired
    private ISfDictDataService dictDataService;

    @Autowired
    private ISfDictTypeService dictTypeService;

    /**
     * 将 Excel 中的新选项原子追加到当前字典，存储值与排序由系统生成。
     * @param dictId 当前编辑字典编号，文件不能覆盖该归属
     * @param file 单 Sheet 的 .xlsx 文件
     * @return 新增数或可定位的整批失败结果
     */
    @PreAuthorize("@ss.hasPermi('system:businessDict:import')")
    @Log(title = "业务数据字典项", businessType = BusinessType.IMPORT)
    @PostMapping("/importData")
    public AjaxResult importData(@RequestParam Long dictId, @RequestParam MultipartFile file) throws IOException
    {
        if (dictId == null || dictTypeService.selectDictTypeById(dictId) == null)
            return error("字典不存在");
        if (file == null || file.isEmpty() || file.getSize() > SfDictDataImportSupport.MAX_BYTES
                || file.getOriginalFilename() == null
                || !file.getOriginalFilename().toLowerCase(java.util.Locale.ROOT).endsWith(".xlsx"))
            return error("仅支持不超过5MB的 .xlsx 文件");
        byte[] bytes = file.getBytes();
        if (bytes.length < 4 || bytes[0] != 'P' || bytes[1] != 'K')
            return error("文件内容不是有效的 .xlsx 工作簿");
        try
        {
            if (SfDictDataImportSupport.hasUnsafeParts(bytes))
                return error("文件包含不安全内容或解压后过大，不能导入");
        }
        catch (IOException e)
        {
            return error("文件内容不是有效的 .xlsx 工作簿");
        }
        SfDictDataImportSupport.ParseResult parsed;
        try
        {
            parsed = SfDictDataImportSupport.parse(bytes);
        }
        catch (Exception e)
        {
            return error("Excel 文件无法解析，请使用导入模板");
        }
        List<ErrorDetail> errors = new ArrayList<>(parsed.errors());
        if (!errors.isEmpty())
            return AjaxResult.error("导入校验未通过，整批未导入",
                failureResult(bytes, file.getOriginalFilename(), parsed.items().size(), errors));
        try
        {
            int created = dictTypeService.importDictItems(dictId, parsed.items(), getUsername());
            return success().put("data", Map.of("total", created, "success", created,
                "created", created, "failedCount", 0, "failed", false));
        }
        catch (ServiceException e)
        {
            return AjaxResult.error(e.getMessage(), failureResult(bytes, file.getOriginalFilename(),
                parsed.items().size(), e.getCause() instanceof DictionaryItems.DuplicateException duplicate
                    ? duplicateErrors(parsed, duplicate)
                    : ExcelImportErrorFileUtils.errorDetailsFromMessage(e.getMessage())));
        }
    }

    /** 模板与文件校验口径由同一解析器维护。 */
    @PreAuthorize("@ss.hasPermi('system:businessDict:import')")
    @PostMapping("/importTemplate")
    public void importTemplate(@RequestParam Long dictId, HttpServletResponse response) throws IOException
    {
        var dict = dictTypeService.selectDictTypeById(dictId);
        if (dict == null)
        {
            response.sendError(HttpServletResponse.SC_NOT_FOUND, "字典不存在");
            return;
        }
        SfDictDataImportSupport.writeTemplate(response, dict.getDictName());
    }

    /** 原始行号由解析器保留；按冲突内容映射，空行和已存在项不能偏移 Excel 行号。 */
    private List<ErrorDetail> duplicateErrors(SfDictDataImportSupport.ParseResult parsed,
            DictionaryItems.DuplicateException exception)
    {
        Map<String, List<Integer>> labelRows = new LinkedHashMap<>();
        for (int index = 0; index < parsed.items().size(); index++)
            labelRows.computeIfAbsent(parsed.items().get(index).getDictLabel(), ignored -> new ArrayList<>())
                .add(parsed.rowNumbers().get(index));
        Map<String, DictionaryItems.Conflict> conflicts = new LinkedHashMap<>();
        for (DictionaryItems.Conflict conflict : exception.getConflicts())
            conflicts.putIfAbsent(conflict.field() + ":" + conflict.value(), conflict);
        List<ErrorDetail> errors = new ArrayList<>();
        for (DictionaryItems.Conflict conflict : conflicts.values())
        {
            List<Integer> rows = "dictLabel".equals(conflict.field()) ? labelRows.get(conflict.value()) : null;
            if (rows == null || rows.isEmpty())
                errors.add(new ErrorDetail(null, null, null, conflict.message()));
            else
                for (Integer row : rows)
                    errors.add(new ErrorDetail(parsed.sheetName(), row, "显示名称", parsed.labelColumn(), conflict.message()));
        }
        return errors;
    }

    private Map<String, Object> failureResult(byte[] bytes, String filename, int total, List<ErrorDetail> errors)
    {
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("total", total);
        result.put("success", 0);
        result.put("failed", true);
        result.put("failedCount", total);
        result.put("errorCount", errors.size());
        result.put("errorRowCount", ExcelImportErrorFileUtils.countErrorRows(errors));
        result.put("errors", errors);
        result.put("message", errors.isEmpty() ? "导入校验未通过，整批未导入"
            : errors.stream().limit(20).map(ErrorDetail::message).collect(java.util.stream.Collectors.joining("\n")));
        try
        {
            result.put("errorFileName", ExcelImportErrorFileUtils.markAndSaveDetails(bytes, filename,
                new ImportSummary(total, 0, total, 0, null, "导入校验未通过", null, null), errors));
            result.put("errorWorkbookMode", errors.stream().anyMatch(error -> error.rowNumber() != null)
                ? "row_marked" : "file_summary");
        }
        catch (Exception e)
        {
            result.put("message", "导入校验未通过，错误文件生成失败：" + e.getMessage());
        }
        return result;
    }

    /** 分页增量保存；新增、删除分别校验既有按钮权限，任一失败回滚整批。 */
    @PreAuthorize("@ss.hasPermi('system:businessDict:edit') or @ss.hasPermi('system:businessDict:add') or @ss.hasPermi('system:businessDict:remove')")
    @Log(title = "业务数据字典项批量保存", businessType = BusinessType.UPDATE)
    @PutMapping("/batch")
    public AjaxResult saveBatch(@Validated @RequestBody SfBusinessDictDataBatchRequest request)
    {
        if ((request.getDict() != null || request.getItems().stream().anyMatch(item -> item.getDictCode() != null))
                && !SecurityUtils.hasPermi("system:businessDict:edit"))
        {
            throw new AccessDeniedException("没有修改字典项权限");
        }
        if (request.getItems().stream().anyMatch(item -> item.getDictCode() == null)
                && !SecurityUtils.hasPermi("system:businessDict:add"))
        {
            throw new AccessDeniedException("没有新增字典项权限");
        }
        if (!request.getDeletedCodes().isEmpty() && !SecurityUtils.hasPermi("system:businessDict:remove"))
        {
            throw new AccessDeniedException("没有删除字典项权限");
        }
        dictTypeService.saveDictDataBatch(request, getUsername());
        return success();
    }

    @PreAuthorize("@ss.hasPermi('system:businessDict:list')")
    @GetMapping("/list")
    public AjaxResult list(SfDictData dictData,
            @RequestParam(defaultValue = "false") boolean includeDefaults)
    {
        startPage();
        List<SfDictData> list = dictDataService.selectDictDataList(dictData);
        TableDataInfo page = getDataTable(list);
        AjaxResult result = success().put("rows", page.getRows()).put("total", page.getTotal());
        if (includeDefaults)
        {
            result.put("defaults", dictDataService.selectDictDataDefaults(dictData.getDictId()));
        }
        return result;
    }

    @PreAuthorize("@ss.hasPermi('system:businessDict:query')")
    @GetMapping(value = "/{dictCode}")
    public AjaxResult getInfo(@PathVariable Long dictCode)
    {
        return success(dictDataService.selectDictDataById(dictCode));
    }

    @GetMapping(value = "/type/{menuId}/{dictType}")
    public AjaxResult dictType(@PathVariable Long menuId, @PathVariable String dictType)
    {
        return success(dictDataService.selectDictDataByType(menuId, dictType));
    }

    /** 菜单页大型业务字典远程选项，不要求字典管理权限。 */
    @GetMapping(value = "/options/{menuId}/{dictType}")
    public AjaxResult remoteOptions(@PathVariable Long menuId, @PathVariable String dictType,
            @RequestParam(required = false) String keyword,
            @RequestParam(defaultValue = "1") int pageNum,
            @RequestParam(defaultValue = "20") int pageSize,
            @RequestParam(required = false) String selectedValue)
    {
        return success(dictDataService.selectRemoteDictOptions(menuId, dictType, keyword,
                pageNum, pageSize, selectedValue));
    }

    @GetMapping(value = "/type/{dictType}")
    public AjaxResult dictType(@PathVariable String dictType)
    {
        return success(dictDataService.selectDictDataByDictType(dictType));
    }

    @PreAuthorize("@ss.hasPermi('system:businessDict:add')")
    @Log(title = "业务数据字典项", businessType = BusinessType.INSERT)
    @PostMapping
    public AjaxResult add(@Validated({Default.class, SfDictData.DirectSave.class}) @RequestBody SfDictData dict)
    {
        dict.setCreateBy(getUsername());
        return toAjax(dictDataService.insertDictData(dict));
    }

    @PreAuthorize("@ss.hasPermi('system:businessDict:edit')")
    @Log(title = "业务数据字典项", businessType = BusinessType.UPDATE)
    @PutMapping
    public AjaxResult edit(@Validated({Default.class, SfDictData.DirectSave.class}) @RequestBody SfDictData dict)
    {
        dict.setUpdateBy(getUsername());
        return toAjax(dictDataService.updateDictData(dict));
    }

    @PreAuthorize("@ss.hasPermi('system:businessDict:remove')")
    @Log(title = "业务数据字典项", businessType = BusinessType.DELETE)
    @DeleteMapping("/{dictCodes}")
    public AjaxResult remove(@PathVariable Long[] dictCodes)
    {
        return toAjax(dictDataService.deleteDictDataByIds(dictCodes));
    }
}
