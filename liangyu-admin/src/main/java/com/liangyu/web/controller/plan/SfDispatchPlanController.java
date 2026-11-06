package com.liangyu.web.controller.plan;

import java.io.IOException;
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
import com.liangyu.system.domain.SfDispatchPlan;
import com.liangyu.system.domain.SfDispatchPlanDetail;
import com.liangyu.system.domain.vo.SfDispatchPlanCurrentViewExportRequest;
import com.liangyu.system.domain.vo.SfDispatchPlanExportRequest;
import com.liangyu.system.service.ISfDictDataService;
import com.liangyu.system.service.ISfDispatchPlanService;
import com.liangyu.system.utils.SfBusinessListOrderBy;

/**
 * 生产调度计划控制器。
 *
 * 功能职责：提供生产调度计划台账、制造作业计划明细、Excel 导入、复制草稿、软删除和导出接口。
 * 输入：页面筛选条件、计划表单、明细表单、Excel 文件、计划ID和明细ID。
 * 输出：分页表格数据、操作结果、复制草稿、导入反馈、字典选项或 Excel 文件。
 * 约束：接口权限点必须与菜单 SQL 中 planManagement:productionSchedule:* 保持一致。
 *
 * @author codex
 */
@RestController
@RequestMapping("/planManagement/productionSchedule")
public class SfDispatchPlanController extends BaseController
{
    @Autowired
    private com.liangyu.system.service.impl.SfPlanImportSyncService planImportSyncService;

    @Autowired
    private com.liangyu.system.service.impl.PlanDetailQueryService planDetailQueryService;

    @Autowired
    private ISfDispatchPlanService dispatchPlanService;

    @Autowired
    private SfImportDictionaryConfirmationService importDictionaryConfirmationService;

    @Autowired
    private ISfDictDataService dictDataService;

    /**
     * 查询生产调度计划模块元数据。
     *
     * @return 状态选项、Excel schema 和字典类型
     */
    @PreAuthorize("@ss.hasPermi('planManagement:productionSchedule:list')")
    @GetMapping("/meta")
    public AjaxResult meta()
    {
        return success(dispatchPlanService.selectDispatchPlanMeta());
    }

    @PreAuthorize("@ss.hasPermi('planManagement:productionSchedule:list')")
    @GetMapping("/list")
    public TableDataInfo list(SfDispatchPlan plan)
    {
        PageDomain pageDomain = TableSupport.buildPageRequest();
        PageUtils.startPage(SfBusinessListOrderBy.resolveDispatchPlan(
            pageDomain.getOrderByColumn(), pageDomain.getIsAsc()));
        List<SfDispatchPlan> list = dispatchPlanService.selectDispatchPlanList(plan);
        return getDataTable(list);
    }

    @PreAuthorize("@ss.hasPermi('planManagement:productionSchedule:query')")
    @GetMapping("/{planId}")
    public AjaxResult getInfo(@PathVariable Long planId)
    {
        return success(dispatchPlanService.selectDispatchPlanById(planId));
    }

    /** 生产调度没有手工新增入口，新建只来自导入或复制；本接口仅供复制保存，与复制按钮共用 copy 权限。 */
    @Log(title = "生产调度计划", businessType = BusinessType.INSERT)
    @PreAuthorize("@ss.hasPermi('planManagement:productionSchedule:copy')")
    @PostMapping
    public AjaxResult add(@Validated @RequestBody SfDispatchPlan plan)
    {
        return toAjax(dispatchPlanService.insertDispatchPlan(plan, getUsername()));
    }

    @Log(title = "生产调度计划", businessType = BusinessType.UPDATE)
    @PreAuthorize("@ss.hasPermi('planManagement:productionSchedule:edit')")
    @PutMapping
    public AjaxResult edit(@Validated @RequestBody SfDispatchPlan plan)
    {
        return toAjax(dispatchPlanService.updateDispatchPlan(plan, getUsername()));
    }

    @Log(title = "生产调度计划", businessType = BusinessType.DELETE)
    @PreAuthorize("@ss.hasPermi('planManagement:productionSchedule:remove')")
    @DeleteMapping("/{planIds}")
    public AjaxResult remove(@PathVariable Long[] planIds)
    {
        return toAjax(dispatchPlanService.deleteDispatchPlanByIds(planIds, getUsername()));
    }

    @PreAuthorize("@ss.hasPermi('planManagement:productionSchedule:copy')")
    @GetMapping("/copy/{planId}")
    public AjaxResult copy(@PathVariable Long planId)
    {
        return success(dispatchPlanService.copyDispatchPlan(planId));
    }

    /** 强类型只读明细查询；保留 GET /detail/list 供已有调用方使用。 */
    @PreAuthorize("@ss.hasPermi('planManagement:productionSchedule:list')")
    @PostMapping("/detail/list")
    public TableDataInfo queryDetails(@RequestBody com.liangyu.system.domain.vo.PlanDetailQueryRequest request)
    {
        return planDetailQueryService.dispatch(request, false);
    }

    /** 当前计划内的表头筛选候选，候选范围排除目标列自身的筛选。 */
    @PreAuthorize("@ss.hasPermi('planManagement:productionSchedule:list')")
    @PostMapping("/detail/filter-options")
    public TableDataInfo detailFilterOptions(@RequestBody com.liangyu.system.domain.vo.PlanDetailQueryRequest request)
    {
        return planDetailQueryService.dispatch(request, true);
    }

    @PreAuthorize("@ss.hasPermi('planManagement:productionSchedule:list')")
    @GetMapping("/detail/list")
    public TableDataInfo detailList(SfDispatchPlanDetail detail)
    {
        startPage();
        List<SfDispatchPlanDetail> list = dispatchPlanService.selectDispatchPlanDetailList(detail);
        return getDataTable(list);
    }

    @PreAuthorize("@ss.hasPermi('planManagement:productionSchedule:query')")
    @GetMapping("/detail/{detailId}")
    public AjaxResult getDetail(@PathVariable Long detailId)
    {
        return success(dispatchPlanService.selectDispatchPlanDetailById(detailId));
    }

    @Log(title = "生产调度计划明细", businessType = BusinessType.UPDATE)
    @PreAuthorize("@ss.hasPermi('planManagement:productionSchedule:edit')")
    @PutMapping("/detail")
    public AjaxResult editDetail(@Validated @RequestBody SfDispatchPlanDetail detail)
    {
        return toAjax(dispatchPlanService.updateDispatchPlanDetail(detail, getUsername()));
    }

    @Log(title = "生产调度计划明细", businessType = BusinessType.DELETE)
    @PreAuthorize("@ss.hasPermi('planManagement:productionSchedule:remove')")
    @DeleteMapping("/detail/{detailIds}")
    public AjaxResult removeDetail(@PathVariable Long[] detailIds)
    {
        return toAjax(dispatchPlanService.deleteDispatchPlanDetailByIds(detailIds, getUsername()));
    }

    /** 只读校验及差异预览；字典仍沿用逐项确认后独立保留的既有契约。 */
    @PreAuthorize("@ss.hasPermi('planManagement:productionSchedule:import')")
    @PostMapping("/importPreview")
    public AjaxResult importPreview(@RequestParam("file") MultipartFile file,
            @RequestParam("planCycle") String planCycle,
            @RequestParam("meetingTitle") String meetingTitle,
            @RequestParam(value = "confirmationToken", required = false) String confirmationToken)
    {
        try
        {
            return importDictionaryConfirmationService.execute("dispatch", file, confirmationToken,
                planCycle + ":" + meetingTitle, getUsername(), SecurityUtils.getUserId(),
                () -> AjaxResult.success(planImportSyncService.preview("dispatch", file, planCycle, meetingTitle)));
        }
        catch (ServiceException error)
        {
            return AjaxResult.success(planImportSyncService.validationFailure(file, error.getMessage()));
        }

    }

    /** 最终确认入口必须携带文件绑定预览令牌，不能直接绕过预览写入。 */
    @Log(title = "生产调度计划", businessType = BusinessType.IMPORT)
    @PreAuthorize("@ss.hasPermi('planManagement:productionSchedule:import')")
    @PostMapping("/importData")
    public AjaxResult importData(@RequestParam("file") MultipartFile file,
            @RequestParam("planCycle") String planCycle,
            @RequestParam("meetingTitle") String meetingTitle,
            @RequestParam(value = "previewToken", required = false) String previewToken,
            @RequestParam(value = "create", required = false) Boolean create,
            @RequestParam(value = "modify", required = false) Boolean modify,
            @RequestParam(value = "delete", required = false) Boolean delete,
            @RequestParam(value = "confirmedActions", defaultValue = "") String confirmedActions)
    {
        java.util.Map<String, Boolean> choices = new java.util.HashMap<>();
        choices.put("create", create); choices.put("modify", modify); choices.put("delete", delete);
        return AjaxResult.success("导入完成", planImportSyncService.confirm("dispatch", file, planCycle, meetingTitle,
            previewToken, choices, new java.util.HashSet<>(java.util.Arrays.asList(confirmedActions.split(",")))));
    }

    /**
     * 按当前主列表或制造作业计划明细视图导出 Excel。
     *
     * @param response HTTP 响应
     * @param request 强类型当前视图请求
     * @return 参数错误响应；成功时文件已写入响应并返回 null
     */
    @Log(title = "生产调度计划当前视图", businessType = BusinessType.EXPORT)
    @PreAuthorize("@ss.hasPermi('planManagement:productionSchedule:export')")
    @PostMapping("/export/current-view")
    public Object exportCurrentView(HttpServletResponse response,
            @RequestBody(required = false) SfDispatchPlanCurrentViewExportRequest request)
    {
        try
        {
            if (request == null)
            {
                throw new ServiceException("导出参数不能为空", HttpStatus.BAD_REQUEST);
            }
            request.assertNoUnknownFields();
            dispatchPlanService.exportCurrentView(response, request);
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

    @PreAuthorize("@ss.hasPermi('planManagement:productionSchedule:import')")
    @PostMapping("/importTemplate")
    public void importTemplate(HttpServletResponse response) throws IOException
    {
        dispatchPlanService.writeImportTemplate(response);
    }

    @PreAuthorize("@ss.hasPermi('planManagement:productionSchedule:query')")
    @GetMapping("/workAreaOptions")
    public AjaxResult workAreaOptions()
    {
        return success(dictDataService.selectDictDataByDictType("work_area"));
    }
}
