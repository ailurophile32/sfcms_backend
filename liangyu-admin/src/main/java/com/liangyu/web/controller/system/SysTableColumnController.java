package com.liangyu.web.controller.system;

import jakarta.validation.Valid;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import com.liangyu.common.annotation.Log;
import com.liangyu.common.core.controller.BaseController;
import com.liangyu.common.core.domain.AjaxResult;
import com.liangyu.common.enums.BusinessType;
import com.liangyu.system.domain.dto.SysTableColumnDefaultRequest;
import com.liangyu.system.domain.dto.SysTableColumnPreferenceRequest;
import com.liangyu.system.service.ISysTableColumnPreferenceService;

/**
 * 表格系统默认与当前用户个人偏好接口。
 *
 * 功能职责：提供管理员系统默认管理和登录用户个人偏好查询、保存、重置入口。
 * 输入：稳定表格标识以及不包含用户 ID 的默认或偏好请求。
 * 输出：统一 AjaxResult 响应。
 * 约束：管理员接口强制校验权限；个人作用域始终来自登录上下文。
 */
@Validated
@RestController
@RequestMapping("/system/table-column")
public class SysTableColumnController extends BaseController
{
    private final ISysTableColumnPreferenceService preferenceService;

    /** 创建表格列配置控制器。 */
    public SysTableColumnController(ISysTableColumnPreferenceService preferenceService)
    {
        this.preferenceService = preferenceService;
    }

    /** 查询全部已配置表格的系统默认覆盖摘要。 */
    @PreAuthorize("@ss.hasPermi('system:tableColumn:list')")
    @GetMapping("/defaults")
    public AjaxResult getDefaults()
    {
        return success(preferenceService.selectDefaultSummaries());
    }

    /** 事务性替换指定表格的系统默认稀疏差异。 */
    @PreAuthorize("@ss.hasPermi('system:tableColumn:edit')")
    @Log(title = "表格默认设置", businessType = BusinessType.UPDATE)
    @PutMapping("/defaults/{tableName}")
    public AjaxResult saveDefaults(@PathVariable String tableName,
            @Valid @RequestBody SysTableColumnDefaultRequest request)
    {
        preferenceService.replaceDefaults(tableName, getUsername(), request);
        return success();
    }

    /** 恢复指定表格的代码默认，不删除用户个人偏好。 */
    @PreAuthorize("@ss.hasPermi('system:tableColumn:reset')")
    @Log(title = "表格默认设置", businessType = BusinessType.DELETE)
    @DeleteMapping("/defaults/{tableName}")
    public AjaxResult resetDefaults(@PathVariable String tableName)
    {
        preferenceService.resetDefaults(tableName);
        return success();
    }

    /** 查询当前用户指定表格的有效列覆盖。 */
    @GetMapping("/preference/{tableName}")
    public AjaxResult getPreference(@PathVariable String tableName)
    {
        return success(preferenceService.selectEffectivePreference(tableName, getUserId()));
    }

    /** 查询当前用户指定表格的系统默认、个人偏好和有效覆盖。 */
    @GetMapping("/preference/{tableName}/layers")
    public AjaxResult getPreferenceLayers(@PathVariable String tableName)
    {
        return success(preferenceService.selectPreferenceLayers(tableName, getUserId()));
    }

    /** 保存当前用户指定表格的个人列偏好覆盖。 */
    @PutMapping("/preference/{tableName}")
    public AjaxResult savePreference(@PathVariable String tableName,
            @Valid @RequestBody SysTableColumnPreferenceRequest request)
    {
        preferenceService.savePreference(tableName, getUserId(), getUsername(), request);
        return success();
    }

    /** 物理删除当前用户指定表格的个人覆盖，使其重新继承系统默认。 */
    @DeleteMapping("/preference/{tableName}")
    public AjaxResult resetPreference(@PathVariable String tableName)
    {
        preferenceService.resetPreference(tableName, getUserId());
        return success();
    }
}
