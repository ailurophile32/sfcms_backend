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
import com.liangyu.system.domain.dto.SysTableFormDefaultRequest;
import com.liangyu.system.service.ISysTableColumnPreferenceService;
import com.liangyu.system.service.ISysTableConfigurationService;

/**
 * 表格深度配置、系统默认与当前用户个人偏好接口。
 *
 * 功能职责：提供显式注册元数据、列表与表单系统默认，以及登录用户个人偏好入口。
 * 输入：稳定表格标识以及不包含用户 ID 的默认或偏好请求。
 * 输出：统一 AjaxResult 响应。
 * 约束：管理员接口复用既有权限；个人作用域始终来自登录上下文。
 */
@Validated
@RestController
@RequestMapping("/system/table-column")
public class SysTableColumnController extends BaseController
{
    private final ISysTableColumnPreferenceService preferenceService;

    private final ISysTableConfigurationService configurationService;

    /** 创建表格深度配置控制器。 */
    public SysTableColumnController(
            ISysTableColumnPreferenceService preferenceService,
            ISysTableConfigurationService configurationService)
    {
        this.preferenceService = preferenceService;
        this.configurationService = configurationService;
    }

    /** 查询全部代码显式注册表格的配置能力摘要。 */
    @PreAuthorize("@ss.hasPermi('system:tableColumn:list')")
    @GetMapping("/registrations")
    public AjaxResult getRegistrations()
    {
        return success(configurationService.selectRegistrations());
    }

    /** 查询指定代码显式注册表格的完整配置允许范围。 */
    @PreAuthorize("@ss.hasPermi('system:tableColumn:list')")
    @GetMapping("/registrations/{tableName}")
    public AjaxResult getRegistration(@PathVariable String tableName)
    {
        return success(configurationService.selectRegistration(tableName));
    }

    /** 查询全部已配置表格的系统默认覆盖摘要。 */
    @PreAuthorize("@ss.hasPermi('system:tableColumn:list')")
    @GetMapping("/defaults")
    public AjaxResult getDefaults()
    {
        return success(preferenceService.selectDefaultSummaries());
    }

    /** 查询指定表格的列表系统默认原始稀疏覆盖。 */
    @PreAuthorize("@ss.hasPermi('system:tableColumn:list')")
    @GetMapping("/defaults/{tableName}")
    public AjaxResult getDefaultOverrides(@PathVariable String tableName)
    {
        return success(preferenceService.selectDefaultOverrides(tableName));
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

    /** 查询指定表格的表单系统默认原始稀疏覆盖。 */
    @PreAuthorize("@ss.hasPermi('system:tableColumn:list')")
    @GetMapping("/form-defaults/{tableName}")
    public AjaxResult getFormDefaults(@PathVariable String tableName)
    {
        return success(configurationService.selectFormDefaults(tableName));
    }

    /** 事务性替换指定表格的表单系统默认稀疏覆盖。 */
    @PreAuthorize("@ss.hasPermi('system:tableColumn:edit')")
    @Log(title = "表单默认设置", businessType = BusinessType.UPDATE)
    @PutMapping("/form-defaults/{tableName}")
    public AjaxResult saveFormDefaults(@PathVariable String tableName,
            @Valid @RequestBody SysTableFormDefaultRequest request)
    {
        configurationService.replaceFormDefaults(tableName, getUsername(), request);
        return success();
    }

    /** 恢复指定表格的代码表单默认，不影响列表默认和个人偏好。 */
    @PreAuthorize("@ss.hasPermi('system:tableColumn:reset')")
    @Log(title = "表单默认设置", businessType = BusinessType.DELETE)
    @DeleteMapping("/form-defaults/{tableName}")
    public AjaxResult resetFormDefaults(@PathVariable String tableName)
    {
        configurationService.resetFormDefaults(tableName);
        return success();
    }

    /** 查询已登录业务用户运行时所需的表单代码约束和系统默认。 */
    @GetMapping("/preference/{tableName}/form")
    public AjaxResult getRuntimeFormConfiguration(@PathVariable String tableName)
    {
        return success(configurationService.selectRuntimeFormConfiguration(tableName));
    }

    /** 查询当前用户存在明确个人覆盖的已注册表格摘要。 */
    @PreAuthorize("@ss.hasPermi('system:tableColumn:list')")
    @GetMapping("/preference/mine/summaries")
    public AjaxResult getMyPreferenceSummaries()
    {
        return success(preferenceService.selectUserPreferenceSummaries(getUserId()));
    }

    /** 将当前用户全部有效列表覆盖原子应用为系统默认。 */
    @PreAuthorize("@ss.hasPermi('system:tableColumn:edit')")
    @Log(title = "列表视图配置", businessType = BusinessType.UPDATE)
    @PutMapping("/defaults/apply-current-user/all")
    public AjaxResult applyAllCurrentUserPreferencesAsDefault()
    {
        return success(preferenceService.applyAllCurrentUserPreferencesAsDefault(
                getUserId(), getUsername()));
    }

    /** 将当前用户指定表格的有效列表覆盖应用为系统默认。 */
    @PreAuthorize("@ss.hasPermi('system:tableColumn:edit')")
    @Log(title = "列表视图配置", businessType = BusinessType.UPDATE)
    @PutMapping("/defaults/{tableName}/apply-current-user")
    public AjaxResult applyCurrentUserPreferenceAsDefault(@PathVariable String tableName)
    {
        return success(preferenceService.applyCurrentUserPreferenceAsDefault(
                tableName, getUserId(), getUsername()));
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
