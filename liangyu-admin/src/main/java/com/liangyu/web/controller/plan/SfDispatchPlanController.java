package com.liangyu.web.controller.plan;

import java.io.IOException;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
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
import com.liangyu.common.core.controller.BaseController;
import com.liangyu.common.core.domain.AjaxResult;
import com.liangyu.common.core.page.TableDataInfo;
import com.liangyu.common.enums.BusinessType;
import com.liangyu.common.utils.poi.ExcelUtil;
import com.liangyu.system.domain.SfDispatchPlan;
import com.liangyu.system.domain.SfDispatchPlanDetail;
import com.liangyu.system.domain.SfDictData;
import com.liangyu.system.service.ISfDictDataService;
import com.liangyu.system.service.ISfDispatchPlanService;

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
    private ISfDispatchPlanService dispatchPlanService;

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
        startPage();
        List<SfDispatchPlan> list = dispatchPlanService.selectDispatchPlanList(plan);
        return getDataTable(list);
    }

    @PreAuthorize("@ss.hasPermi('planManagement:productionSchedule:query')")
    @GetMapping("/{planId}")
    public AjaxResult getInfo(@PathVariable Long planId)
    {
        return success(dispatchPlanService.selectDispatchPlanById(planId));
    }

    @Log(title = "生产调度计划", businessType = BusinessType.INSERT)
    @PreAuthorize("@ss.hasPermi('planManagement:productionSchedule:edit')")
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

    @Log(title = "生产调度计划", businessType = BusinessType.IMPORT)
    @PreAuthorize("@ss.hasPermi('planManagement:productionSchedule:import')")
    @PostMapping("/importData")
    public AjaxResult importData(@RequestParam("file") MultipartFile file,
            @RequestParam("planCycle") String planCycle,
            @RequestParam("meetingTitle") String meetingTitle)
    {
        return AjaxResult.success("导入完成", dispatchPlanService.importDispatchPlan(file, planCycle, meetingTitle, getUsername()));
    }

    @Log(title = "生产调度计划", businessType = BusinessType.EXPORT)
    @PreAuthorize("@ss.hasPermi('planManagement:productionSchedule:export')")
    @PostMapping("/export")
    public void export(HttpServletResponse response, SfDispatchPlanDetail detail)
    {
        List<SfDispatchPlanDetail> list = dispatchPlanService.selectDispatchPlanDetailList(detail);
        Map<String, String> workAreaLabels = dictDataService.selectDictDataByDictType("work_area").stream()
            .collect(Collectors.toMap(SfDictData::getDictValue, SfDictData::getDictLabel, (left, right) -> left));
        list.forEach(item -> item.setWorkArea(workAreaLabels.getOrDefault(item.getWorkArea(), item.getWorkArea())));
        ExcelUtil<SfDispatchPlanDetail> util = new ExcelUtil<SfDispatchPlanDetail>(SfDispatchPlanDetail.class);
        util.exportExcel(response, list, "生产调度计划明细");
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
