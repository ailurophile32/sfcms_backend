package com.liangyu.web.controller.plan;

import com.liangyu.common.annotation.Log;
import com.liangyu.common.core.controller.BaseController;
import com.liangyu.common.core.domain.AjaxResult;
import com.liangyu.common.core.page.TableDataInfo;
import com.liangyu.common.enums.BusinessType;
import com.liangyu.common.utils.SecurityUtils;
import com.liangyu.system.domain.SfNuclearQualityPlan;
import com.liangyu.system.service.ISfNuclearQualityPlanService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.access.prepost.PreAuthorize;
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

import java.util.List;

@RestController
@RequestMapping("/planManagement/nuclearQualityPlan")
public class SfNuclearQualityPlanController extends BaseController
{
    @Autowired
    private ISfNuclearQualityPlanService planService;

    @PreAuthorize("@ss.hasPermi('planManagement:nuclearQualityPlan:list')")
    @GetMapping("/list")
    public TableDataInfo list(SfNuclearQualityPlan plan)
    {
        startPage();
        List<SfNuclearQualityPlan> list = planService.selectNuclearQualityPlanList(plan);
        return getDataTable(list);
    }

    @PreAuthorize("@ss.hasPermi('planManagement:nuclearQualityPlan:list')")
    @GetMapping("/options")
    public AjaxResult options()
    {
        return success(planService.selectNuclearQualityPlanOptions());
    }

    @PreAuthorize("@ss.hasPermi('planManagement:nuclearQualityPlan:query')")
    @GetMapping("/{planId}")
    public AjaxResult getInfo(@PathVariable Long planId)
    {
        return success(planService.selectNuclearQualityPlanById(planId, SecurityUtils.getUserId(), SecurityUtils.isAdmin()));
    }

    @PreAuthorize("@ss.hasPermi('planManagement:nuclearQualityPlan:query')")
    @GetMapping("/{planId}/workflowHistory")
    public AjaxResult workflowHistory(@PathVariable Long planId)
    {
        return success(planService.selectWorkflowHistory(planId));
    }

    @Log(title = "核电质量计划", businessType = BusinessType.INSERT)
    @PreAuthorize("@ss.hasPermi('planManagement:nuclearQualityPlan:add')")
    @PostMapping
    public AjaxResult add(@RequestBody SfNuclearQualityPlan plan)
    {
        return success(planService.insertNuclearQualityPlan(plan, getUsername(),
                SecurityUtils.getUserId(), SecurityUtils.isAdmin()));
    }

    @Log(title = "核电质量计划", businessType = BusinessType.UPDATE)
    @PreAuthorize("@ss.hasPermi('planManagement:nuclearQualityPlan:edit')")
    @PutMapping
    public AjaxResult edit(@RequestBody SfNuclearQualityPlan plan)
    {
        return toAjax(planService.updateNuclearQualityPlan(plan, getUsername(), SecurityUtils.getUserId(), SecurityUtils.isAdmin()));
    }

    @Log(title = "核电质量计划复制", businessType = BusinessType.INSERT)
    @PreAuthorize("@ss.hasPermi('planManagement:nuclearQualityPlan:add')")
    @PostMapping("/{planId}/copy")
    public AjaxResult copy(@PathVariable Long planId)
    {
        return success(planService.copyNuclearQualityPlan(planId, getUsername(),
                SecurityUtils.getUserId(), SecurityUtils.isAdmin()));
    }

    @Log(title = "核电质量计划办理", businessType = BusinessType.UPDATE)
    @PreAuthorize("@ss.hasPermi('planManagement:nuclearQualityPlan:edit')")
    @PostMapping("/{planId}/submit")
    public AjaxResult submit(@PathVariable Long planId, @RequestBody(required = false) SfNuclearQualityPlan plan)
    {
        return success(planService.submitNuclearQualityPlan(planId, plan, getUsername(),
                SecurityUtils.getUserId(), SecurityUtils.isAdmin()));
    }

    @Log(title = "核电质量计划退回", businessType = BusinessType.UPDATE)
    @PreAuthorize("@ss.hasPermi('planManagement:nuclearQualityPlan:edit')")
    @PostMapping("/{planId}/reject")
    public AjaxResult reject(@PathVariable Long planId, @RequestBody(required = false) SfNuclearQualityPlan plan)
    {
        return success(planService.rejectNuclearQualityPlan(planId, plan, getUsername(),
                SecurityUtils.getUserId(), SecurityUtils.isAdmin()));
    }

    @Log(title = "核电质量计划明细导入", businessType = BusinessType.IMPORT)
    @PreAuthorize("@ss.hasPermi('planManagement:nuclearQualityPlan:edit')")
    @PostMapping("/importRows")
    public AjaxResult importRows(@RequestParam("file") MultipartFile file,
            @RequestParam("templateType") Integer templateType)
    {
        return success(planService.importProcessRows(file, templateType));
    }

    @Log(title = "核电质量计划", businessType = BusinessType.DELETE)
    @PreAuthorize("@ss.hasPermi('planManagement:nuclearQualityPlan:remove')")
    @DeleteMapping("/{planIds}")
    public AjaxResult remove(@PathVariable Long[] planIds)
    {
        return toAjax(planService.deleteNuclearQualityPlanByIds(planIds));
    }
}
