package com.liangyu.web.controller.plan;

import java.util.List;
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
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;
import com.liangyu.common.annotation.Log;
import com.liangyu.common.constant.HttpStatus;
import com.liangyu.common.core.controller.BaseController;
import com.liangyu.common.core.domain.AjaxResult;
import com.liangyu.common.core.page.PageDomain;
import com.liangyu.common.core.page.TableDataInfo;
import com.liangyu.common.core.page.TableSupport;
import com.liangyu.common.enums.BusinessType;
import com.liangyu.common.exception.ServiceException;
import com.liangyu.common.utils.SecurityUtils;
import com.liangyu.common.utils.PageUtils;
import com.liangyu.system.service.impl.SfImportDictionaryConfirmationService;
import com.liangyu.system.domain.SfComponentPlan;
import com.liangyu.system.domain.SfComponentPlanDetail;
import com.liangyu.system.domain.dto.SfComponentPlanDetailUpdateRequest;
import com.liangyu.system.domain.dto.SfComponentPlanRemarkUpdateRequest;
import com.liangyu.system.domain.vo.SfComponentPlanCurrentViewExportRequest;
import com.liangyu.system.domain.vo.SfComponentPlanExportRequest;
import com.liangyu.system.service.ISfComponentPlanService;
import com.liangyu.system.service.ISfDictDataService;
import com.liangyu.system.utils.SfBusinessListOrderBy;

/**
 * 部套件计划控制器。
 *
 * 功能职责：提供计划管理下部套件月计划和工序明细的查询、编辑、删除、导入和导出接口。
 * 输入：页面筛选条件、计划备注、明细表单、Excel 文件、计划ID和明细ID。
 * 输出：分页表格数据、操作结果、导入反馈、工区字典选项或 Excel 文件。
 * 约束：接口权限点必须与菜单 SQL 中 planManagement:componentPlan:* 保持一致。
 *
 * @author codex
 */
@RestController
@RequestMapping("/planManagement/componentPlan")
public class SfComponentPlanController extends BaseController
{
    @Autowired
    private com.liangyu.system.service.impl.SfPlanImportSyncService planImportSyncService;

    @Autowired
    private com.liangyu.system.service.impl.PlanDetailQueryService planDetailQueryService;

    @Autowired
    private ISfComponentPlanService componentPlanService;

    @Autowired
    private SfImportDictionaryConfirmationService importDictionaryConfirmationService;

    @Autowired
    private ISfDictDataService dictDataService;

    /**
     * 查询部套件计划模块元数据。
     *
     * @return 年月格式、Excel schema 和字典类型
     */
    @PreAuthorize("@ss.hasPermi('planManagement:componentPlan:list')")
    @GetMapping("/meta")
    public AjaxResult meta()
    {
        return success(componentPlanService.selectComponentPlanMeta());
    }

    @PreAuthorize("@ss.hasPermi('planManagement:componentPlan:list')")
    @GetMapping("/list")
    public TableDataInfo list(SfComponentPlan plan)
    {
        PageDomain pageDomain = TableSupport.buildPageRequest();
        PageUtils.startPage(SfBusinessListOrderBy.resolveComponentPlan(
            pageDomain.getOrderByColumn(), pageDomain.getIsAsc()));
        List<SfComponentPlan> list = componentPlanService.selectComponentPlanList(plan);
        return getDataTable(list);
    }

    @PreAuthorize("@ss.hasPermi('planManagement:componentPlan:query')")
    @GetMapping("/{planId}")
    public AjaxResult getInfo(@PathVariable Long planId)
    {
        return success(componentPlanService.selectComponentPlanById(planId));
    }

    @Log(title = "部套件计划", businessType = BusinessType.UPDATE)
    @PreAuthorize("@ss.hasPermi('planManagement:componentPlan:edit')")
    @PutMapping
    public AjaxResult edit(@Validated @RequestBody SfComponentPlanRemarkUpdateRequest request)
    {
        return toAjax(componentPlanService.updateComponentPlan(request.toDomain(getUsername())));
    }

    @Log(title = "部套件计划", businessType = BusinessType.DELETE)
    @PreAuthorize("@ss.hasPermi('planManagement:componentPlan:remove')")
    @DeleteMapping("/{planIds}")
    public AjaxResult remove(@PathVariable Long[] planIds)
    {
        return toAjax(componentPlanService.deleteComponentPlanByIds(planIds, getUsername()));
    }

    /** 强类型只读明细查询；保留 GET /detail/list 供已有调用方使用。 */
    @PreAuthorize("@ss.hasPermi('planManagement:componentPlan:list')")
    @PostMapping("/detail/list")
    public TableDataInfo queryDetails(@RequestBody com.liangyu.system.domain.vo.PlanDetailQueryRequest request)
    {
        return planDetailQueryService.component(request, false);
    }

    /** 当前计划内的表头筛选候选，候选范围排除目标列自身的筛选。 */
    @PreAuthorize("@ss.hasPermi('planManagement:componentPlan:list')")
    @PostMapping("/detail/filter-options")
    public TableDataInfo detailFilterOptions(@RequestBody com.liangyu.system.domain.vo.PlanDetailQueryRequest request)
    {
        return planDetailQueryService.component(request, true);
    }

    @PreAuthorize("@ss.hasPermi('planManagement:componentPlan:list')")
    @GetMapping("/detail/list")
    public TableDataInfo detailList(SfComponentPlanDetail detail)
    {
        startPage();
        List<SfComponentPlanDetail> list = componentPlanService.selectComponentPlanDetailList(detail);
        return getDataTable(list);
    }

    @PreAuthorize("@ss.hasPermi('planManagement:componentPlan:query')")
    @GetMapping("/detail/{detailId}")
    public AjaxResult getDetail(@PathVariable Long detailId)
    {
        return success(componentPlanService.selectComponentPlanDetailById(detailId));
    }

    @Log(title = "部套件计划明细", businessType = BusinessType.UPDATE)
    @PreAuthorize("@ss.hasPermi('planManagement:componentPlan:edit')")
    @PutMapping("/detail")
    public AjaxResult editDetail(@Validated @RequestBody SfComponentPlanDetailUpdateRequest request)
    {
        return toAjax(componentPlanService.updateComponentPlanDetail(request.toDomain(), getUsername()));
    }

    @Log(title = "部套件计划明细", businessType = BusinessType.DELETE)
    @PreAuthorize("@ss.hasPermi('planManagement:componentPlan:remove')")
    @DeleteMapping("/detail/{detailIds}")
    public AjaxResult removeDetail(@PathVariable Long[] detailIds)
    {
        return toAjax(componentPlanService.deleteComponentPlanDetailByIds(detailIds, getUsername()));
    }

    /** 只读校验及差异预览；字典仍沿用逐项确认后独立保留的既有契约。 */
    @PreAuthorize("@ss.hasPermi('planManagement:componentPlan:import')")
    @PostMapping("/importPreview")
    public AjaxResult importPreview(@RequestParam("file") MultipartFile file,
            @RequestParam("planMonth") String planMonth,
            @RequestParam(value = "confirmationToken", required = false) String confirmationToken)
    {
        try
        {
            return importDictionaryConfirmationService.execute("component", file, confirmationToken,
                planMonth + ":" + null, getUsername(), SecurityUtils.getUserId(),
                () -> AjaxResult.success(planImportSyncService.preview("component", file, planMonth, null)));
        }
        catch (ServiceException error)
        {
            return AjaxResult.success(planImportSyncService.validationFailure(file, error.getMessage()));
        }

    }

    /** 最终确认入口必须携带文件绑定预览令牌，不能直接绕过预览写入。 */
    @Log(title = "部套件计划", businessType = BusinessType.IMPORT)
    @PreAuthorize("@ss.hasPermi('planManagement:componentPlan:import')")
    @PostMapping("/importData")
    public AjaxResult importData(@RequestParam("file") MultipartFile file,
            @RequestParam("planMonth") String planMonth,
            @RequestParam(value = "previewToken", required = false) String previewToken,
            @RequestParam(value = "create", required = false) Boolean create,
            @RequestParam(value = "modify", required = false) Boolean modify,
            @RequestParam(value = "delete", required = false) Boolean delete,
            @RequestParam(value = "confirmedActions", defaultValue = "") String confirmedActions)
    {
        java.util.Map<String, Boolean> choices = new java.util.HashMap<>();
        choices.put("create", create); choices.put("modify", modify); choices.put("delete", delete);
        return AjaxResult.success("导入完成", planImportSyncService.confirm("component", file, planMonth, null,
            previewToken, choices, new java.util.HashSet<>(java.util.Arrays.asList(confirmedActions.split(",")))));
    }

    /**
     * 下载部套件计划导入模板。
     *
     * @param response HTTP 响应
     */
    @PreAuthorize("@ss.hasPermi('planManagement:componentPlan:import')")
    @PostMapping("/importTemplate")
    public void importTemplate(HttpServletResponse response)
    {
        componentPlanService.writeImportTemplate(response);
    }

    @Log(title = "部套件计划", businessType = BusinessType.EXPORT)
    @PreAuthorize("@ss.hasPermi('planManagement:componentPlan:export')")
    @PostMapping("/export")
    public void export(HttpServletResponse response, SfComponentPlanExportRequest request)
    {
        componentPlanService.exportComponentPlan(response, request);
    }

    /**
     * 按当前主列表或工序明细视图导出 Excel。
     *
     * @param response HTTP 响应
     * @param request 强类型当前视图请求
     * @return 参数错误响应；成功时文件已写入响应并返回 null
     */
    @Log(title = "部套件计划当前视图", businessType = BusinessType.EXPORT)
    @PreAuthorize("@ss.hasPermi('planManagement:componentPlan:export')")
    @PostMapping("/export/current-view")
    public Object exportCurrentView(HttpServletResponse response,
            @RequestBody(required = false) SfComponentPlanCurrentViewExportRequest request)
    {
        try
        {
            if (request == null)
            {
                throw new ServiceException("导出参数不能为空", HttpStatus.BAD_REQUEST);
            }
            request.assertNoUnknownFields();
            componentPlanService.exportCurrentView(response, request);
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

    @PreAuthorize("@ss.hasPermi('planManagement:componentPlan:query')")
    @GetMapping("/workAreaOptions")
    public AjaxResult workAreaOptions()
    {
        return success(dictDataService.selectDictDataByDictType("work_area"));
    }
}
