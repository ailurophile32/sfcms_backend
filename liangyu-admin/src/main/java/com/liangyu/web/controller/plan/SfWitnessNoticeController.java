package com.liangyu.web.controller.plan;

import com.github.pagehelper.PageHelper;
import com.liangyu.common.annotation.Log;
import com.liangyu.common.core.controller.BaseController;
import com.liangyu.common.core.domain.AjaxResult;
import com.liangyu.common.core.page.PageDomain;
import com.liangyu.common.core.page.TableDataInfo;
import com.liangyu.common.core.page.TableSupport;
import com.liangyu.common.enums.BusinessType;
import com.liangyu.common.utils.PageUtils;
import com.liangyu.common.utils.SecurityUtils;
import com.liangyu.common.utils.poi.ExcelUtil;
import com.liangyu.framework.web.service.PermissionService;
import com.liangyu.system.domain.SfInternalWitnessPlan;
import com.liangyu.system.domain.SfWitnessNotice;
import com.liangyu.system.domain.vo.SfWitnessNoticeExportVo;
import com.liangyu.system.service.ISfWitnessNoticeService;
import com.liangyu.system.utils.SfWitnessNoticeOrderBy;
import jakarta.servlet.http.HttpServletResponse;
import java.util.List;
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

@RestController
@RequestMapping("/planManagement/witnessNotice")
public class SfWitnessNoticeController extends BaseController
{
    @Autowired
    private ISfWitnessNoticeService witnessNoticeService;

    @Autowired
    private PermissionService permissionService;

    @PreAuthorize("@ss.hasPermi('planManagement:witnessNotice:query') or @workflowDynamicPermissionService.hasWorkflowViewPermission(T(com.liangyu.system.enums.BusinessFormKey).WITNESS_NOTICE.code())")
    @GetMapping("/meta")
    public AjaxResult meta(@RequestParam(defaultValue = "false") boolean includeWorkflow)
    {
        return success(witnessNoticeService.selectWitnessNoticeMeta(includeWorkflow, SecurityUtils.getUserId()));
    }

    @PreAuthorize("@ss.hasPermi('planManagement:witnessNotice:query') or @workflowDynamicPermissionService.hasWorkflowViewPermission(T(com.liangyu.system.enums.BusinessFormKey).WITNESS_NOTICE.code())")
    @GetMapping("/list")
    public TableDataInfo list(SfWitnessNotice notice)
    {
        startWitnessNoticeListPage();
        List<SfWitnessNotice> list = witnessNoticeService.selectWitnessNoticeList(notice);
        return getDataTable(list);
    }

    @PreAuthorize("@ss.hasPermi('planManagement:witnessNotice:add') or @workflowDynamicPermissionService.hasWorkflowStartPermission(T(com.liangyu.system.enums.BusinessFormKey).WITNESS_NOTICE.code())")
    @GetMapping("/candidate-plans")
    public TableDataInfo candidatePlans(SfInternalWitnessPlan plan,
            @RequestParam(defaultValue = "1") Integer pageNum,
            @RequestParam(defaultValue = "20") Integer pageSize)
    {
        boolean unpaged = Integer.valueOf(-1).equals(pageNum) || Integer.valueOf(-1).equals(pageSize);
        if (!unpaged)
        {
            int safePageNum = pageNum == null ? 1 : Math.max(pageNum, 1);
            int safePageSize = pageSize == null ? 20 : Math.min(Math.max(pageSize, 1), 20);
            PageHelper.startPage(safePageNum, safePageSize).setReasonable(true);
        }
        return getDataTable(witnessNoticeService.selectCandidateInternalWitnessPlanList(plan));
    }

    @PreAuthorize("@ss.hasPermi('planManagement:witnessNotice:query') or @workflowDynamicPermissionService.hasWorkflowViewPermission(T(com.liangyu.system.enums.BusinessFormKey).WITNESS_NOTICE.code())")
    @GetMapping("/{noticeId}")
    public AjaxResult getInfo(@PathVariable Long noticeId)
    {
        return success(witnessNoticeService.selectWitnessNoticeById(noticeId, SecurityUtils.getUserId()));
    }

    @PreAuthorize("@ss.hasPermi('planManagement:witnessNotice:query') or @workflowDynamicPermissionService.hasWorkflowViewPermission(T(com.liangyu.system.enums.BusinessFormKey).WITNESS_NOTICE.code())")
    @GetMapping("/{noticeId}/workflowHistory")
    public AjaxResult workflowHistory(@PathVariable Long noticeId)
    {
        return success(witnessNoticeService.selectWorkflowHistory(noticeId));
    }

    @Log(title = "见证通知", businessType = BusinessType.INSERT)
    @PreAuthorize("@ss.hasPermi('planManagement:witnessNotice:add') or @workflowDynamicPermissionService.hasWorkflowStartPermission(T(com.liangyu.system.enums.BusinessFormKey).WITNESS_NOTICE.code())")
    @PostMapping("/from-internal-plan/{planId}")
    public AjaxResult createFromInternalPlan(@PathVariable Long planId)
    {
        return success(witnessNoticeService.createFromInternalPlan(planId, getUsername(), SecurityUtils.getUserId()));
    }

    @Log(title = "见证通知", businessType = BusinessType.INSERT)
    @PreAuthorize("@ss.hasPermi('planManagement:witnessNotice:add') or @workflowDynamicPermissionService.hasWorkflowActionPermission(T(com.liangyu.system.enums.BusinessFormKey).INTERNAL_WITNESS_PLAN.code())")
    @PostMapping("/from-internal-plan/{planId}/workflow-task")
    public AjaxResult createFromInternalPlanWorkflowTask(@PathVariable Long planId)
    {
        return success(witnessNoticeService.createFromInternalPlanWorkflowTask(planId, getUsername(),
                SecurityUtils.getUserId()));
    }

    @Log(title = "见证通知", businessType = BusinessType.UPDATE)
    @PreAuthorize("@ss.hasAnyPermi('planManagement:witnessNotice:add,planManagement:witnessNotice:copy,planManagement:witnessNotice:edit,planManagement:witnessNotice:submit') or @workflowDynamicPermissionService.hasWorkflowActionPermission(T(com.liangyu.system.enums.BusinessFormKey).WITNESS_NOTICE.code())")
    @PutMapping("/{noticeId}")
    public AjaxResult edit(@PathVariable Long noticeId, @RequestBody SfWitnessNotice notice)
    {
        notice.setNoticeId(noticeId);
        return toAjax(witnessNoticeService.updateWitnessNotice(notice, getUsername(), SecurityUtils.getUserId(),
                hasDraftMenuPermission()));
    }

    @Log(title = "见证通知复制", businessType = BusinessType.INSERT)
    @PreAuthorize("@ss.hasPermi('planManagement:witnessNotice:copy') or @workflowDynamicPermissionService.hasWorkflowStartPermission(T(com.liangyu.system.enums.BusinessFormKey).WITNESS_NOTICE.code())")
    @PostMapping("/{noticeId}/copy")
    public AjaxResult copy(@PathVariable Long noticeId)
    {
        return success(witnessNoticeService.copyWitnessNotice(noticeId, getUsername(), SecurityUtils.getUserId()));
    }

    @Log(title = "见证通知关联厂内计划", businessType = BusinessType.UPDATE)
    @PreAuthorize("@ss.hasAnyPermi('planManagement:witnessNotice:add,planManagement:witnessNotice:copy,planManagement:witnessNotice:edit,planManagement:witnessNotice:submit') or @workflowDynamicPermissionService.hasWorkflowActionPermission(T(com.liangyu.system.enums.BusinessFormKey).WITNESS_NOTICE.code())")
    @PostMapping("/{noticeId}/internal-plan/{planId}")
    public AjaxResult linkInternalPlan(@PathVariable Long noticeId, @PathVariable Long planId)
    {
        return success(witnessNoticeService.linkInternalWitnessPlan(noticeId, planId, getUsername(),
                SecurityUtils.getUserId(), hasDraftMenuPermission()));
    }

    @Log(title = "见证通知办理", businessType = BusinessType.UPDATE)
    @PreAuthorize("@ss.hasAnyPermi('planManagement:witnessNotice:submit,planManagement:witnessNotice:add,planManagement:witnessNotice:copy,planManagement:witnessNotice:edit') or @workflowDynamicPermissionService.hasWorkflowActionPermission(T(com.liangyu.system.enums.BusinessFormKey).WITNESS_NOTICE.code())")
    @PostMapping("/{noticeId}/submit")
    public AjaxResult submit(@PathVariable Long noticeId, @RequestBody(required = false) SfWitnessNotice notice)
    {
        return success(witnessNoticeService.submitWitnessNotice(noticeId, notice, getUsername(),
                SecurityUtils.getUserId(), hasDraftMenuPermission()));
    }

    /** 保存退回意见，并按实例快照退回上一节点。 */
    @Log(title = "见证通知退回", businessType = BusinessType.UPDATE)
    @PreAuthorize("@ss.hasPermi('planManagement:witnessNotice:submit') or @workflowDynamicPermissionService.hasWorkflowActionPermission(T(com.liangyu.system.enums.BusinessFormKey).WITNESS_NOTICE.code())")
    @PostMapping("/{noticeId}/reject")
    public AjaxResult reject(@PathVariable Long noticeId, @RequestBody(required = false) SfWitnessNotice notice)
    {
        return success(witnessNoticeService.rejectWitnessNotice(noticeId, notice, getUsername(), SecurityUtils.getUserId()));
    }

    @Log(title = "见证通知终止", businessType = BusinessType.UPDATE)
    @PreAuthorize("@workflowDynamicPermissionService.hasWorkflowTerminatePermission(T(com.liangyu.system.enums.BusinessFormKey).WITNESS_NOTICE.code())")
    @PostMapping("/{noticeId}/terminate")
    public AjaxResult terminate(@PathVariable Long noticeId, @RequestBody(required = false) SfWitnessNotice notice)
    {
        return success(witnessNoticeService.terminateWitnessNotice(noticeId, notice, getUsername(), SecurityUtils.getUserId()));
    }

    @PreAuthorize("@ss.hasPermi('planManagement:witnessNotice:print') or @workflowDynamicPermissionService.hasWorkflowViewPermission(T(com.liangyu.system.enums.BusinessFormKey).WITNESS_NOTICE.code())")
    @GetMapping("/{noticeId}/print")
    public AjaxResult print(@PathVariable Long noticeId)
    {
        return success(witnessNoticeService.selectWitnessNoticeById(noticeId, SecurityUtils.getUserId()));
    }

    @Log(title = "见证通知", businessType = BusinessType.EXPORT)
    @PreAuthorize("@ss.hasPermi('planManagement:witnessNotice:export') or @workflowDynamicPermissionService.hasWorkflowActionPermission(T(com.liangyu.system.enums.BusinessFormKey).WITNESS_NOTICE.code())")
    @PostMapping("/export")
    public void export(HttpServletResponse response, SfWitnessNotice notice)
    {
        List<SfWitnessNoticeExportVo> list = witnessNoticeService.selectWitnessNoticeExportList(notice);
        ExcelUtil<SfWitnessNoticeExportVo> util = new ExcelUtil<SfWitnessNoticeExportVo>(SfWitnessNoticeExportVo.class);
        util.exportExcel(response, list, "见证通知");
    }

    @Log(title = "见证通知", businessType = BusinessType.DELETE)
    @PreAuthorize("@ss.hasPermi('planManagement:witnessNotice:remove') or @workflowDynamicPermissionService.hasWorkflowActionPermission(T(com.liangyu.system.enums.BusinessFormKey).WITNESS_NOTICE.code())")
    @DeleteMapping("/{noticeIds}")
    public AjaxResult remove(@PathVariable Long[] noticeIds)
    {
        return toAjax(witnessNoticeService.deleteWitnessNoticeByIds(noticeIds, getUsername()));
    }

    private void startWitnessNoticeListPage()
    {
        PageDomain pageDomain = TableSupport.buildPageRequest();
        String orderBy = SfWitnessNoticeOrderBy.resolveListOrderBy(pageDomain.getOrderByColumn(), pageDomain.getIsAsc());
        PageUtils.startPage(orderBy);
    }

    private boolean hasDraftMenuPermission()
    {
        return permissionService.hasAnyPermi(
                "planManagement:witnessNotice:add,planManagement:witnessNotice:copy,"
                        + "planManagement:witnessNotice:edit,planManagement:witnessNotice:submit");
    }
}
