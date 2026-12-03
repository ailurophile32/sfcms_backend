package com.liangyu.web.controller.basic;

import java.io.IOException;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;
import com.liangyu.common.annotation.Log;
import com.liangyu.common.core.controller.BaseController;
import com.liangyu.common.core.domain.AjaxResult;
import com.liangyu.common.core.page.TableDataInfo;
import com.liangyu.common.core.page.TableSupport;
import com.liangyu.common.enums.BusinessType;
import com.liangyu.common.utils.PageUtils;
import com.liangyu.common.utils.file.FileUtils;
import com.liangyu.system.domain.SfStandardProcessTemplate;
import com.liangyu.system.service.impl.SfStandardProcessTemplateService;
import com.liangyu.system.utils.StandardProcessTemplateExcel;

/** 独立标准工序模板库。导入仅需 import 权限，不授予编辑既有记录的能力。 */
@RestController
@RequestMapping("/basicSettings/standardProcessTemplate")
public class SfStandardProcessTemplateController extends BaseController
{
    private static final int IMPORT_TEMPLATE_VERSION = 2;
    private final SfStandardProcessTemplateService service;

    public SfStandardProcessTemplateController(SfStandardProcessTemplateService service) { this.service = service; }

    @PreAuthorize("@ss.hasPermi('basicSettings:standardProcessTemplate:list')")
    @GetMapping("/list")
    public TableDataInfo list(SfStandardProcessTemplate query)
    {
        var page = TableSupport.buildPageRequest();
        PageUtils.startPage("");
        return getDataTable(service.list(query, page.getOrderByColumn(), page.getIsAsc()));
    }

    @PreAuthorize("@ss.hasAnyPermi('basicSettings:standardProcessTemplate:list,basicSettings:standardProcessTemplate:add,basicSettings:standardProcessTemplate:edit')")
    @GetMapping("/meta")
    public AjaxResult meta() { return success(service.meta()); }

    @PreAuthorize("@ss.hasPermi('basicSettings:standardProcessTemplate:query')")
    @GetMapping("/{templateId}")
    public AjaxResult detail(@PathVariable Long templateId) { return success(service.detail(templateId)); }

    @Log(title = "标准工序模板库", businessType = BusinessType.INSERT)
    @PreAuthorize("@ss.hasPermi('basicSettings:standardProcessTemplate:add')")
    @PostMapping
    public AjaxResult add(@RequestBody SfStandardProcessTemplate record)
    {
        return toAjax(service.save(record, false, getUserId(), getUsername()));
    }

    @Log(title = "标准工序模板库", businessType = BusinessType.UPDATE)
    @PreAuthorize("@ss.hasPermi('basicSettings:standardProcessTemplate:edit')")
    @PutMapping
    public AjaxResult edit(@RequestBody SfStandardProcessTemplate record)
    {
        return toAjax(service.save(record, true, getUserId(), getUsername()));
    }

    @Log(title = "标准工序模板库", businessType = BusinessType.DELETE)
    @PreAuthorize("@ss.hasPermi('basicSettings:standardProcessTemplate:remove')")
    @DeleteMapping("/{ids}")
    public AjaxResult remove(@PathVariable Long[] ids) { return toAjax(service.delete(ids, getUserId(), getUsername())); }

    @Log(title = "标准工序模板库", businessType = BusinessType.IMPORT)
    @PreAuthorize("@ss.hasPermi('basicSettings:standardProcessTemplate:import')")
    @PostMapping("/importData")
    public AjaxResult importData(@RequestParam("file") MultipartFile file) throws IOException
    {
        return success(service.importData(file, getUserId(), getUsername()));
    }

    @PreAuthorize("@ss.hasPermi('basicSettings:standardProcessTemplate:import')")
    @PostMapping("/importTemplate")
    public void importTemplate(HttpServletResponse response) throws IOException
    {
        response.setContentType("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet");
        FileUtils.setImportTemplateResponseHeader(response, "标准工序模板库", IMPORT_TEMPLATE_VERSION);
        StandardProcessTemplateExcel.writeTemplate(response.getOutputStream());
    }
}
