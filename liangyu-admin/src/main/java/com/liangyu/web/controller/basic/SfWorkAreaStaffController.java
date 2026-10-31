package com.liangyu.web.controller.basic;

import java.util.List;
import java.util.Map;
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
import com.liangyu.common.annotation.Log;
import com.liangyu.common.core.controller.BaseController;
import com.liangyu.common.core.domain.AjaxResult;
import com.liangyu.common.core.page.PageDomain;
import com.liangyu.common.core.page.TableDataInfo;
import com.liangyu.common.core.page.TableSupport;
import com.liangyu.common.enums.BusinessType;
import com.liangyu.common.utils.PageUtils;
import com.liangyu.system.domain.SfWorkAreaStaff;
import com.liangyu.system.service.ISfWorkAreaStaffService;
import com.liangyu.system.utils.SfBusinessListOrderBy;

/**
 * 工区人员配置控制器。
 *
 * 功能职责：提供基础设置下工区人员配置的列表、详情、新增、编辑、批量启停、删除和人员选项接口。
 * 输入：页面筛选条件、抽屉表单 JSON、配置ID和批量状态参数。
 * 输出：分页表格数据、详情数据、人员选项或操作结果。
 * 约束：接口权限点与菜单 SQL 中 basicSettings:workArea 命名空间保持一致。
 *
 * @author codex
 */
@RestController
@RequestMapping("/basicSettings/workArea")
public class SfWorkAreaStaffController extends BaseController
{
    @Autowired
    private ISfWorkAreaStaffService workAreaStaffService;

    @PreAuthorize("@ss.hasPermi('basicSettings:workArea:list')")
    @GetMapping("/list")
    public TableDataInfo list(SfWorkAreaStaff workAreaStaff)
    {
        PageDomain pageDomain = TableSupport.buildPageRequest();
        // 仅将白名单排序写入查询，避免 PageHelper 对复杂 SQL 做排序解析。
        workAreaStaff.getParams().put("pageOrderBy", SfBusinessListOrderBy.resolveWorkAreaStaff(
            pageDomain.getOrderByColumn(), pageDomain.getIsAsc()));
        PageUtils.startPage("");
        List<SfWorkAreaStaff> list = workAreaStaffService.selectWorkAreaStaffList(workAreaStaff);
        return getDataTable(list);
    }

    @PreAuthorize("@ss.hasPermi('basicSettings:workArea:query')")
    @GetMapping("/{configId}")
    public AjaxResult getInfo(@PathVariable Long configId)
    {
        return success(workAreaStaffService.selectWorkAreaStaffById(configId));
    }

    @PreAuthorize("@ss.hasPermi('basicSettings:workArea:query')")
    @GetMapping("/user-options")
    public AjaxResult userOptions()
    {
        return success(workAreaStaffService.selectUserOptions());
    }

    @PreAuthorize("@ss.hasPermi('basicSettings:workArea:query')")
    @GetMapping("/work-area-options")
    public AjaxResult workAreaOptions()
    {
        return success(workAreaStaffService.selectWorkAreaOptions());
    }

    @Log(title = "工区设置", businessType = BusinessType.INSERT)
    @PreAuthorize("@ss.hasPermi('basicSettings:workArea:add')")
    @PostMapping
    public AjaxResult add(@Validated @RequestBody SfWorkAreaStaff workAreaStaff)
    {
        workAreaStaff.setCreateBy(getUsername());
        return toAjax(workAreaStaffService.insertWorkAreaStaff(workAreaStaff));
    }

    @Log(title = "工区设置", businessType = BusinessType.UPDATE)
    @PreAuthorize("@ss.hasPermi('basicSettings:workArea:edit')")
    @PutMapping
    public AjaxResult edit(@Validated @RequestBody SfWorkAreaStaff workAreaStaff)
    {
        workAreaStaff.setUpdateBy(getUsername());
        return toAjax(workAreaStaffService.updateWorkAreaStaff(workAreaStaff));
    }

    @Log(title = "工区设置状态", businessType = BusinessType.UPDATE)
    @PreAuthorize("@ss.hasPermi('basicSettings:workArea:edit')")
    @PutMapping("/status")
    public AjaxResult status(@RequestBody SfWorkAreaStaff workAreaStaff)
    {
        return toAjax(workAreaStaffService.updateWorkAreaStaffStatus(workAreaStaff.getConfigIds(),
                workAreaStaff.getStatus(), getUsername()));
    }

    @Log(title = "工区设置", businessType = BusinessType.DELETE)
    @PreAuthorize("@ss.hasPermi('basicSettings:workArea:remove')")
    @DeleteMapping("/{configIds}")
    public AjaxResult remove(@PathVariable Long[] configIds)
    {
        return toAjax(workAreaStaffService.deleteWorkAreaStaffByIds(configIds));
    }
}
