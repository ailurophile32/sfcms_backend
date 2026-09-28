package com.liangyu.web.controller.plan;

import com.liangyu.common.annotation.Log;
import com.liangyu.common.constant.HttpStatus;
import com.liangyu.common.core.controller.BaseController;
import com.liangyu.common.core.domain.AjaxResult;
import com.liangyu.common.core.page.PageDomain;
import com.liangyu.common.core.page.TableDataInfo;
import com.liangyu.common.core.page.TableSupport;
import com.liangyu.common.enums.BusinessType;
import com.liangyu.common.exception.ServiceException;
import com.liangyu.common.utils.PageUtils;
import com.liangyu.common.utils.SecurityUtils;
import com.liangyu.system.domain.SfSupplierWitnessPlan;
import com.liangyu.system.domain.dto.SfSupplierWitnessPlanActionRequest;
import com.liangyu.system.domain.vo.SfSupplierWitnessPlanCurrentViewExportRequest;
import com.liangyu.system.service.ISfSupplierWitnessPlanService;
import com.liangyu.system.utils.SfSupplierWitnessPlanOrderBy;
import jakarta.servlet.http.HttpServletResponse;
import java.util.List;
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
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

/** 供方见证计划独立台账、轻量状态动作和导入导出接口。 */
@RestController
@RequestMapping("/planManagement/supplierWitnessPlan")
public class SfSupplierWitnessPlanController extends BaseController
{
    @Autowired
    private ISfSupplierWitnessPlanService supplierWitnessPlanService;

    @PreAuthorize("@ss.hasPermi('planManagement:supplierWitnessPlan:list')")
    @GetMapping("/meta")
    public AjaxResult meta()
    {
        return success(supplierWitnessPlanService.selectMeta());
    }

    @PreAuthorize("@ss.hasPermi('planManagement:supplierWitnessPlan:list')")
    @GetMapping("/list")
    public TableDataInfo list(SfSupplierWitnessPlan query,
            @RequestParam(defaultValue = "false") boolean onlyMine)
    {
        // 创建人来自登录会话，覆盖客户端查询上下文，避免伪造“仅自己”的归属。
        query.getParams().put("ledgerCreator", onlyMine ? getUsername() : null);
        PageDomain page = TableSupport.buildPageRequest();
        PageUtils.startPage(SfSupplierWitnessPlanOrderBy.resolve(page.getOrderByColumn(), page.getIsAsc()));
        List<SfSupplierWitnessPlan> rows = supplierWitnessPlanService.selectList(query);
        return getDataTable(rows);
    }

    @PreAuthorize("@ss.hasPermi('planManagement:supplierWitnessPlan:query')")
    @GetMapping("/{planId}")
    public AjaxResult detail(@PathVariable Long planId)
    {
        return success(supplierWitnessPlanService.selectById(planId));
    }

    @PreAuthorize("@ss.hasPermi('planManagement:supplierWitnessPlan:query')")
    @GetMapping("/{planId}/logs")
    public AjaxResult logs(@PathVariable Long planId)
    {
        return success(supplierWitnessPlanService.selectLogs(planId));
    }

    @Log(title = "供方见证计划", businessType = BusinessType.INSERT)
    @PreAuthorize("@ss.hasPermi('planManagement:supplierWitnessPlan:add')")
    @PostMapping
    public AjaxResult add(@Validated @RequestBody SfSupplierWitnessPlan plan)
    {
        return toAjax(supplierWitnessPlanService.insert(plan, getUsername(), SecurityUtils.getUserId()));
    }

    @Log(title = "供方见证计划复制", businessType = BusinessType.INSERT)
    @PreAuthorize("@ss.hasPermi('planManagement:supplierWitnessPlan:copy')")
    @PostMapping("/copy")
    public AjaxResult copy(@Validated @RequestBody SfSupplierWitnessPlan plan)
    {
        return toAjax(supplierWitnessPlanService.copy(plan, getUsername(), SecurityUtils.getUserId()));
    }

    @Log(title = "供方见证计划", businessType = BusinessType.UPDATE)
    @PreAuthorize("@ss.hasPermi('planManagement:supplierWitnessPlan:edit')")
    @PutMapping
    public AjaxResult edit(@Validated @RequestBody SfSupplierWitnessPlan plan)
    {
        return toAjax(supplierWitnessPlanService.update(plan, getUsername(), SecurityUtils.getUserId()));
    }

    @Log(title = "供方见证计划", businessType = BusinessType.DELETE)
    @PreAuthorize("@ss.hasPermi('planManagement:supplierWitnessPlan:remove')")
    @DeleteMapping("/{planIds}")
    public AjaxResult remove(@PathVariable Long[] planIds)
    {
        return toAjax(supplierWitnessPlanService.delete(planIds, getUsername(), SecurityUtils.getUserId()));
    }

    @Log(title = "供方见证计划下达", businessType = BusinessType.UPDATE)
    @PreAuthorize("@ss.hasPermi('planManagement:supplierWitnessPlan:issue')")
    @PostMapping("/issue")
    public AjaxResult issue(@RequestBody SfSupplierWitnessPlanActionRequest request)
    {
        return toAjax(supplierWitnessPlanService.issue(request, getUsername(), SecurityUtils.getUserId()));
    }

    @Log(title = "供方见证计划确认", businessType = BusinessType.UPDATE)
    @PreAuthorize("@ss.hasPermi('planManagement:supplierWitnessPlan:confirm')")
    @PostMapping("/confirm")
    public AjaxResult confirm(@RequestBody SfSupplierWitnessPlanActionRequest request)
    {
        return toAjax(supplierWitnessPlanService.confirm(request, getUsername(), SecurityUtils.getUserId()));
    }

    @Log(title = "供方见证计划退回", businessType = BusinessType.UPDATE)
    @PreAuthorize("@ss.hasPermi('planManagement:supplierWitnessPlan:reject')")
    @PostMapping("/reject")
    public AjaxResult reject(@RequestBody SfSupplierWitnessPlanActionRequest request)
    {
        return toAjax(supplierWitnessPlanService.reject(request, getUsername(), SecurityUtils.getUserId()));
    }

    @PreAuthorize("@ss.hasAnyPermi('planManagement:supplierWitnessPlan:query,planManagement:supplierWitnessPlan:add,planManagement:supplierWitnessPlan:edit')")
    @GetMapping("/template/component-options")
    public AjaxResult components(@RequestParam(required = false) String keyword,
            @RequestParam(required = false) String selectedValue, @RequestParam(required = false) Integer pageNum,
            @RequestParam(required = false) Integer pageSize)
    {
        return success(supplierWitnessPlanService.selectComponentOptions(keyword, selectedValue, pageNum, pageSize));
    }

    @PreAuthorize("@ss.hasAnyPermi('planManagement:supplierWitnessPlan:query,planManagement:supplierWitnessPlan:add,planManagement:supplierWitnessPlan:edit')")
    @GetMapping("/template/process-options")
    public AjaxResult processes(@RequestParam String componentName, @RequestParam(required = false) String keyword,
            @RequestParam(required = false) String selectedValue, @RequestParam(required = false) Integer pageNum,
            @RequestParam(required = false) Integer pageSize)
    {
        return success(supplierWitnessPlanService.selectProcessOptions(componentName, keyword, selectedValue,
                pageNum, pageSize));
    }

    @PreAuthorize("@ss.hasAnyPermi('planManagement:supplierWitnessPlan:list,planManagement:supplierWitnessPlan:query,planManagement:supplierWitnessPlan:add,planManagement:supplierWitnessPlan:edit')")
    @GetMapping("/template/witness-point-options")
    public AjaxResult witnessPoints(@RequestParam(required = false) String componentName,
            @RequestParam(required = false) String planProcess, @RequestParam(required = false) String keyword,
            @RequestParam(required = false) String selectedValue, @RequestParam(required = false) Integer pageNum,
            @RequestParam(required = false) Integer pageSize)
    {
        return success(supplierWitnessPlanService.selectWitnessPointOptions(componentName, planProcess, keyword,
                selectedValue, pageNum, pageSize));
    }

    @PreAuthorize("@ss.hasPermi('planManagement:supplierWitnessPlan:import')")
    @GetMapping("/importTemplate")
    public void importTemplate(HttpServletResponse response)
    {
        supplierWitnessPlanService.writeImportTemplate(response);
    }

    @Log(title = "供方见证计划导入", businessType = BusinessType.IMPORT)
    @PreAuthorize("@ss.hasPermi('planManagement:supplierWitnessPlan:import')")
    @PostMapping("/importData")
    public AjaxResult importData(@RequestPart("file") MultipartFile file)
    {
        return success(supplierWitnessPlanService.importData(file, getUsername(), SecurityUtils.getUserId()));
    }

    @Log(title = "供方见证计划导出", businessType = BusinessType.EXPORT)
    @PreAuthorize("@ss.hasPermi('planManagement:supplierWitnessPlan:export')")
    @PostMapping("/export")
    public Object export(HttpServletResponse response,
            @RequestBody(required = false) SfSupplierWitnessPlanCurrentViewExportRequest request)
    {
        try
        {
            supplierWitnessPlanService.exportCurrentView(response, request);
            return null;
        }
        catch (ServiceException e)
        {
            int status = Integer.valueOf(HttpStatus.BAD_REQUEST).equals(e.getCode()) ? HttpStatus.BAD_REQUEST : HttpStatus.ERROR;
            response.reset();
            response.setStatus(status);
            return AjaxResult.error(status, e.getMessage());
        }
    }
}
