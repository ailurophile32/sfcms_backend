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
import com.liangyu.framework.web.service.PermissionService;
import com.liangyu.system.domain.SfCnncQualityPlanChange;
import com.liangyu.system.domain.SfNuclearQualityPlan;
import com.liangyu.system.domain.vo.SfCnncQualityPlanChangeCurrentViewExportRequest;
import com.liangyu.system.service.ISfCnncQualityPlanChangeService;
import com.liangyu.system.utils.OptionSearchUtils;
import com.liangyu.system.utils.SfCnncQualityPlanChangeOrderBy;
import com.github.pagehelper.PageHelper;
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
import org.springframework.web.bind.annotation.RestController;

/** 中核质量计划变更单业务接口，流程流转统一委托通用工作流服务。 */
@RestController
@RequestMapping("/planManagement/cnncQualityPlanChange")
public class SfCnncQualityPlanChangeController extends BaseController
{
    @Autowired
    private ISfCnncQualityPlanChangeService changeService;

    @Autowired
    private PermissionService permissionService;

    /** 分页查询变更单列表。 */
    @PreAuthorize("@ss.hasPermi('planManagement:cnncQualityPlanChange:list') or @workflowDynamicPermissionService.hasWorkflowViewPermission(T(com.liangyu.system.enums.BusinessFormKey).CNNC_QUALITY_PLAN_CHANGE.code())")
    @GetMapping("/list")
    public TableDataInfo list(SfCnncQualityPlanChange change)
    {
        startCnncQualityPlanChangeListPage();
        List<SfCnncQualityPlanChange> list = changeService.selectCnncQualityPlanChangeList(change);
        return getDataTable(list);
    }

    private void startCnncQualityPlanChangeListPage()
    {
        PageDomain pageDomain = TableSupport.buildPageRequest();
        String orderBy = SfCnncQualityPlanChangeOrderBy.resolveListOrderBy(
                pageDomain.getOrderByColumn(), pageDomain.getIsAsc());
        PageUtils.startPage(orderBy);
    }

    /** 返回状态、阶段等页面选项。 */
    @PreAuthorize("@ss.hasPermi('planManagement:cnncQualityPlanChange:list') or @workflowDynamicPermissionService.hasWorkflowViewPermission(T(com.liangyu.system.enums.BusinessFormKey).CNNC_QUALITY_PLAN_CHANGE.code())")
    @GetMapping("/options")
    public AjaxResult options(@RequestParam(defaultValue = "false") boolean includeWorkflow)
    {
        return success(changeService.selectCnncQualityPlanChangeOptions(includeWorkflow, SecurityUtils.getUserId()));
    }

    /** 查询可继承的中核质量计划。 */
    @PreAuthorize("@ss.hasPermi('planManagement:cnncQualityPlanChange:add')")
    @GetMapping("/sourcePlans")
    public TableDataInfo sourcePlans(SfNuclearQualityPlan plan,
            @RequestParam(defaultValue = "1") Integer pageNum,
            @RequestParam(defaultValue = "20") Integer pageSize)
    {
        int safePageNum = pageNum == null ? 1 : Math.max(pageNum, 1);
        int safePageSize = OptionSearchUtils.normalizePageSize(pageSize);
        PageHelper.startPage(safePageNum, safePageSize).setReasonable(true);
        List<SfNuclearQualityPlan> list = changeService.selectCnncSourcePlanList(plan);
        return getDataTable(list);
    }

    /** 查询详情并计算当前登录用户的办理权限。 */
    @PreAuthorize("@ss.hasPermi('planManagement:cnncQualityPlanChange:query') or @workflowDynamicPermissionService.hasWorkflowViewPermission(T(com.liangyu.system.enums.BusinessFormKey).CNNC_QUALITY_PLAN_CHANGE.code())")
    @GetMapping("/{changeId}")
    public AjaxResult getInfo(@PathVariable Long changeId)
    {
        return success(changeService.selectCnncQualityPlanChangeById(changeId, SecurityUtils.getUserId()));
    }

    /** 查询任务历史和不可变流程日志。 */
    @PreAuthorize("@ss.hasPermi('planManagement:cnncQualityPlanChange:query') or @workflowDynamicPermissionService.hasWorkflowViewPermission(T(com.liangyu.system.enums.BusinessFormKey).CNNC_QUALITY_PLAN_CHANGE.code())")
    @GetMapping("/{changeId}/workflowHistory")
    public AjaxResult workflowHistory(@PathVariable Long changeId)
    {
        return success(changeService.selectWorkflowHistory(changeId));
    }

    /** 新增中核质量计划变更单草稿。 */
    @Log(title = "中核质量计划变更单", businessType = BusinessType.INSERT)
    @PreAuthorize("@ss.hasPermi('planManagement:cnncQualityPlanChange:add')")
    @PostMapping
    public AjaxResult add(@Validated @RequestBody SfCnncQualityPlanChange change)
    {
        return success(changeService.insertCnncQualityPlanChange(change, getUsername(), SecurityUtils.getUserId()));
    }

    /** 更新当前用户有权编辑的变更单。 */
    @Log(title = "中核质量计划变更单", businessType = BusinessType.UPDATE)
    @PreAuthorize("@ss.hasPermi('planManagement:cnncQualityPlanChange:edit')")
    @PutMapping
    public AjaxResult edit(@Validated @RequestBody SfCnncQualityPlanChange change)
    {
        return toAjax(changeService.updateCnncQualityPlanChange(change, getUsername(), SecurityUtils.getUserId()));
    }

    /** 准备未落库的复制草稿，最终新增仍由新增接口完成。 */
    @PreAuthorize("@ss.hasPermi('planManagement:cnncQualityPlanChange:copy') and @ss.hasPermi('planManagement:cnncQualityPlanChange:add')")
    @GetMapping("/{changeId}/copy")
    public AjaxResult copy(@PathVariable Long changeId)
    {
        return success(changeService.copyCnncQualityPlanChange(changeId, getUsername(), SecurityUtils.getUserId()));
    }

    /** 保存本阶段内容并发起或推进流程。 */
    @Log(title = "中核质量计划变更单办理", businessType = BusinessType.UPDATE)
    @PreAuthorize("@workflowDynamicPermissionService.hasWorkflowActionPermission(T(com.liangyu.system.enums.BusinessFormKey).CNNC_QUALITY_PLAN_CHANGE.code()) or @ss.hasAnyPermi('planManagement:cnncQualityPlanChange:add,planManagement:cnncQualityPlanChange:edit')")
    @PostMapping("/{changeId}/submit")
    public AjaxResult submit(@PathVariable Long changeId,
            @Validated @RequestBody(required = false) SfCnncQualityPlanChange change)
    {
        return success(changeService.submitCnncQualityPlanChange(changeId, change, getUsername(),
                SecurityUtils.getUserId(), hasDraftSubmitPermission()));
    }

    /** 预览提交后将到达的待办节点和办理人。 */
    @PreAuthorize("@workflowDynamicPermissionService.hasWorkflowActionPermission(T(com.liangyu.system.enums.BusinessFormKey).CNNC_QUALITY_PLAN_CHANGE.code()) or @ss.hasAnyPermi('planManagement:cnncQualityPlanChange:add,planManagement:cnncQualityPlanChange:edit')")
    @GetMapping("/{changeId}/submitPreview")
    public AjaxResult submitPreview(@PathVariable Long changeId)
    {
        return success(changeService.previewCnncQualityPlanChangeSubmit(changeId, SecurityUtils.getUserId(),
                hasDraftSubmitPermission()));
    }

    /** 保存必填驳回意见并驳回上一节点。 */
    @Log(title = "中核质量计划变更单驳回", businessType = BusinessType.UPDATE)
    @PreAuthorize("@workflowDynamicPermissionService.hasWorkflowActionPermission(T(com.liangyu.system.enums.BusinessFormKey).CNNC_QUALITY_PLAN_CHANGE.code())")
    @PostMapping("/{changeId}/reject")
    public AjaxResult reject(@PathVariable Long changeId,
            @Validated @RequestBody(required = false) SfCnncQualityPlanChange change)
    {
        return success(changeService.rejectCnncQualityPlanChange(changeId, change, getUsername(), SecurityUtils.getUserId()));
    }

    /** 按流程配置回退到指定历史节点。 */
    @Log(title = "中核质量计划变更单回退", businessType = BusinessType.UPDATE)
    @PreAuthorize("@workflowDynamicPermissionService.hasWorkflowActionPermission(T(com.liangyu.system.enums.BusinessFormKey).CNNC_QUALITY_PLAN_CHANGE.code())")
    @PostMapping("/{changeId}/rollback")
    public AjaxResult rollback(@PathVariable Long changeId,
            @Validated @RequestBody(required = false) SfCnncQualityPlanChange change)
    {
        return success(changeService.rollbackCnncQualityPlanChange(changeId, change, getUsername(),
                SecurityUtils.getUserId()));
    }

    /** 撤回到上一已办理节点，仅上一节点实际办理人可执行。 */
    @Log(title = "中核质量计划变更单撤回", businessType = BusinessType.UPDATE)
    @PreAuthorize("@ss.hasPermi('planManagement:cnncQualityPlanChange:query') or @workflowDynamicPermissionService.hasWorkflowViewPermission(T(com.liangyu.system.enums.BusinessFormKey).CNNC_QUALITY_PLAN_CHANGE.code())")
    @PostMapping("/{changeId}/withdraw")
    public AjaxResult withdraw(@PathVariable Long changeId,
            @Validated @RequestBody(required = false) SfCnncQualityPlanChange change)
    {
        return success(changeService.withdrawCnncQualityPlanChange(changeId, change, getUsername(),
                SecurityUtils.getUserId()));
    }

    /** 流程管理员填写原因后终止运行中的中核质量计划变更流程。 */
    @Log(title = "中核质量计划变更单终止流程", businessType = BusinessType.UPDATE)
    @PreAuthorize("@workflowDynamicPermissionService.hasWorkflowTerminatePermission(T(com.liangyu.system.enums.BusinessFormKey).CNNC_QUALITY_PLAN_CHANGE.code())")
    @PostMapping("/{changeId}/terminate")
    public AjaxResult terminate(@PathVariable Long changeId,
            @Validated @RequestBody(required = false) SfCnncQualityPlanChange change)
    {
        return success(changeService.terminateCnncQualityPlanChange(changeId, change, getUsername(),
                SecurityUtils.getUserId()));
    }

    /**
     * 使用原导出路径生成附录 5 格式的中核质量计划变更申请单 Word。
     *
     * @param response HTTP响应
     * @param request 严格JSON当前视图请求
     * @return 参数或文件生成错误；成功时文件已写入响应并返回null
     */
    @Log(title = "中核质量计划变更单", businessType = BusinessType.EXPORT)
    @PreAuthorize("@ss.hasPermi('planManagement:cnncQualityPlanChange:export')")
    @PostMapping("/export")
    public Object export(HttpServletResponse response,
            @RequestBody(required = false) SfCnncQualityPlanChangeCurrentViewExportRequest request)
    {
        try
        {
            if (request == null)
            {
                throw new ServiceException("导出参数不能为空", HttpStatus.BAD_REQUEST);
            }
            request.assertNoUnknownFields();
            changeService.exportCurrentView(response, request);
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

    /** 逻辑删除未关闭且未异常终止的中核质量计划变更单。 */
    @Log(title = "中核质量计划变更单", businessType = BusinessType.DELETE)
    @PreAuthorize("@ss.hasPermi('planManagement:cnncQualityPlanChange:remove')")
    @DeleteMapping("/{changeIds}")
    public AjaxResult remove(@PathVariable Long[] changeIds)
    {
        return toAjax(changeService.deleteCnncQualityPlanChangeByIds(changeIds));
    }

    /** 首节点无办理人提交兜底只认新增/编辑菜单权限。 */
    private boolean hasDraftSubmitPermission()
    {
        return permissionService.hasAnyPermi(
                "planManagement:cnncQualityPlanChange:add,planManagement:cnncQualityPlanChange:edit");
    }
}
