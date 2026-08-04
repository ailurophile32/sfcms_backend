package com.liangyu.web.controller.basic;

import java.io.IOException;
import java.util.List;
import java.util.Map;
import jakarta.servlet.http.HttpServletResponse;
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
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;
import com.liangyu.common.annotation.Log;
import com.liangyu.common.core.controller.BaseController;
import com.liangyu.common.core.domain.AjaxResult;
import com.liangyu.common.core.page.TableDataInfo;
import com.liangyu.common.enums.BusinessType;
import com.liangyu.common.utils.poi.ExcelImportErrorFileUtils;
import com.liangyu.common.utils.poi.ExcelImportErrorFileUtils.ErrorDetail;
import com.liangyu.common.utils.poi.ExcelImportErrorFileUtils.ImportSummary;
import com.liangyu.common.utils.poi.ExcelUtil;
import com.liangyu.system.domain.SfDictData;
import com.liangyu.system.domain.SfWitnessPointTemplate;
import com.liangyu.system.service.ISfDictDataService;
import com.liangyu.system.service.ISfWitnessPointTemplateService;

/**
 * 见证点模板明细控制器。
 *
 * 功能职责：提供基础设置下见证点模板明细的分页查询、详情、新建、编辑、删除、导入和导出接口。
 * 输入：页面筛选条件、表单 JSON、Excel 文件和模板明细 ID。
 * 输出：分页表格数据、操作结果或 Excel 文件。
 * 约束：接口权限点与菜单 SQL 保持一致，唯一口径校验由 Service 层统一处理。
 *
 * @author codex
 */
@RestController
@RequestMapping("/basicSettings/witnessTemplate")
public class SfWitnessPointTemplateController extends BaseController
{
    private static final String WORK_AREA_DICT = "work_area";

    private static final String WITNESS_POINT_DICT = "witness_point";

    private static final String PLAN_PROCESS_DICT = "plan_process";

    @Autowired
    private ISfWitnessPointTemplateService templateService;

    @Autowired
    private ISfDictDataService dictDataService;

    /**
     * 查询见证点模板模块元数据。
     *
     * @return Excel、唯一口径、字典和数值范围元数据
     */
    @PreAuthorize("@ss.hasPermi('basicSettings:witnessTemplate:list')")
    @GetMapping("/meta")
    public AjaxResult meta()
    {
        return success(templateService.selectWitnessPointTemplateMeta());
    }

    /**
     * 查询见证点模板明细列表。
     *
     * @param template 查询条件
     * @return 分页后的见证点模板明细列表
     */
    @PreAuthorize("@ss.hasPermi('basicSettings:witnessTemplate:list')")
    @GetMapping("/list")
    public TableDataInfo list(SfWitnessPointTemplate template)
    {
        startPage();
        List<SfWitnessPointTemplate> list = templateService.selectWitnessPointTemplateList(template);
        return getDataTable(list);
    }

    /**
     * 导出见证点模板明细。
     *
     * @param response HTTP 响应
     * @param template 查询条件
     */
    @Log(title = "见证点模板", businessType = BusinessType.EXPORT)
    @PreAuthorize("@ss.hasPermi('basicSettings:witnessTemplate:export')")
    @PostMapping("/export")
    public void export(HttpServletResponse response, SfWitnessPointTemplate template)
    {
        List<SfWitnessPointTemplate> list = templateService.selectWitnessPointTemplateList(template);
        fillExportDictLabels(list);
        ExcelUtil<SfWitnessPointTemplate> util = new ExcelUtil<SfWitnessPointTemplate>(SfWitnessPointTemplate.class);
        util.exportExcel(response, list, "见证点模板明细");
    }

    /**
     * 导入见证点模板明细。
     *
     * @param file Excel 文件
     * @return 导入结果
     * @throws Exception Excel 解析异常
     */
    @Log(title = "见证点模板", businessType = BusinessType.IMPORT)
    @PreAuthorize("@ss.hasPermi('basicSettings:witnessTemplate:import')")
    @PostMapping("/importData")
    public AjaxResult importData(MultipartFile file) throws Exception
    {
        Map<String, Object> result = templateService.importWitnessPointTemplate(file, getUsername());
        attachImportErrorFile(result, file, "见证点模板导入存在错误，请修正后重新导入。");
        return success(result);
    }

    /**
     * 下载见证点模板导入模板。
     *
     * @param response HTTP 响应
     */
    @PreAuthorize("@ss.hasPermi('basicSettings:witnessTemplate:import')")
    @PostMapping("/importTemplate")
    public void importTemplate(HttpServletResponse response) throws IOException
    {
        templateService.writeImportTemplate(response);
    }

    /**
     * 根据 ID 查询见证点模板明细。
     *
     * @param templateId 模板明细 ID
     * @return 见证点模板明细详情
     */
    @PreAuthorize("@ss.hasPermi('basicSettings:witnessTemplate:query')")
    @GetMapping("/{templateId}")
    public AjaxResult getInfo(@PathVariable Long templateId)
    {
        return success(templateService.selectWitnessPointTemplateById(templateId));
    }

    /**
     * 新增见证点模板明细。
     *
     * @param template 表单数据
     * @return 操作结果
     */
    @Log(title = "见证点模板", businessType = BusinessType.INSERT)
    @PreAuthorize("@ss.hasPermi('basicSettings:witnessTemplate:add')")
    @PostMapping
    public AjaxResult add(@Validated @RequestBody SfWitnessPointTemplate template)
    {
        template.setCreateBy(getUsername());
        return toAjax(templateService.insertWitnessPointTemplate(template));
    }

    /**
     * 修改见证点模板明细。
     *
     * @param template 表单数据
     * @return 操作结果
     */
    @Log(title = "见证点模板", businessType = BusinessType.UPDATE)
    @PreAuthorize("@ss.hasPermi('basicSettings:witnessTemplate:edit')")
    @PutMapping
    public AjaxResult edit(@Validated @RequestBody SfWitnessPointTemplate template)
    {
        template.setUpdateBy(getUsername());
        return toAjax(templateService.updateWitnessPointTemplate(template));
    }

    /**
     * 删除见证点模板明细。
     *
     * @param templateIds 模板明细 ID 数组
     * @return 操作结果
     */
    @Log(title = "见证点模板", businessType = BusinessType.DELETE)
    @PreAuthorize("@ss.hasPermi('basicSettings:witnessTemplate:remove')")
    @DeleteMapping("/{templateIds}")
    public AjaxResult remove(@PathVariable Long[] templateIds)
    {
        return toAjax(templateService.deleteWitnessPointTemplateByIds(templateIds));
    }

    /**
     * 导出前将业务字典存储值转换为显示名称。
     *
     * @param list 待导出的模板明细列表
     */
    private void fillExportDictLabels(List<SfWitnessPointTemplate> list)
    {
        List<SfDictData> workAreas = dictDataService.selectDictDataByDictType(WORK_AREA_DICT);
        List<SfDictData> witnessPoints = dictDataService.selectDictDataByDictType(WITNESS_POINT_DICT);
        List<SfDictData> planProcesses = dictDataService.selectDictDataByDictType(PLAN_PROCESS_DICT);
        for (SfWitnessPointTemplate item : list)
        {
            item.setWorkArea(toDictLabel(workAreas, item.getWorkArea()));
            item.setWitnessPoint(toDictLabel(witnessPoints, item.getWitnessPoint()));
            item.setPlanProcess(toDictLabel(planProcesses, item.getPlanProcess()));
        }
    }

    /**
     * 根据业务字典项匹配显示名称。
     *
     * @param options 字典项列表
     * @param value 存储值或显示名称
     * @return 匹配到的显示名称，未匹配时返回原值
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
     * 为导入失败结果补充可下载的原文件错误明细副本；生成失败不覆盖原始业务错误。
     */
    private void attachImportErrorFile(Map<String, Object> result, MultipartFile file, String message)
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
            int skipped = intValue(result.get("skipped"));
            int failed = Math.max(details.size(), intValue(result.get("failedCount")));
            result.put("failedCount", failed);
            result.put("errorCount", failed);
            result.put("errorFileName", ExcelImportErrorFileUtils.markAndSaveDetails(file.getBytes(),
                file.getOriginalFilename(), new ImportSummary(total, success, failed, skipped, null,
                    message, null, null), details));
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
