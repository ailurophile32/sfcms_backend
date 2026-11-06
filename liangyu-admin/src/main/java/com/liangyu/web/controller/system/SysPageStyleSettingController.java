package com.liangyu.web.controller.system;

import com.liangyu.common.annotation.Log;
import com.liangyu.common.core.controller.BaseController;
import com.liangyu.common.core.domain.AjaxResult;
import com.liangyu.common.enums.BusinessType;
import com.liangyu.common.utils.SecurityUtils;
import com.liangyu.system.domain.dto.SysPageStylePreferenceSaveRequest;
import com.liangyu.system.service.ISysPageStylePreferenceService;
import jakarta.validation.Valid;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 系统管理中的页面样式设置控制器。
 *
 * 功能职责：提供当前登录用户页面样式偏好（菜单字号/行高/行间距/宽度、全局与表格字号/行高、整页缩放比例）的查询、保存与恢复默认接口。
 * 输入：当前登录用户上下文与验证后的 SysPageStylePreferenceSaveRequest 请求体。
 * 输出：统一 AjaxResult 响应，data 为 SysPageStylePreferenceVo。
 * 约束条件：接口访问受 system:pageStyleSetting:view / edit / reset 权限字符保护。
 */
@RestController
@RequestMapping("/system/page-style-setting")
public class SysPageStyleSettingController extends BaseController
{
    private final ISysPageStylePreferenceService pageStylePreferenceService;

    public SysPageStyleSettingController(ISysPageStylePreferenceService pageStylePreferenceService)
    {
        this.pageStylePreferenceService = pageStylePreferenceService;
    }

    /**
     * 获取当前登录用户的页面样式设置与推荐预设档位。
     *
     * @return 包含页面样式配置与预设列表的响应结果
     */
    @PreAuthorize("@ss.hasPermi('system:pageStyleSetting:view')")
    @GetMapping
    public AjaxResult getSetting()
    {
        return success(pageStylePreferenceService.selectUserPreference(SecurityUtils.getUserId()));
    }

    /**
     * 保存当前登录用户的页面样式设置。
     *
     * @param request 页面样式设置保存参数
     * @return 保存后的页面样式设置响应结果
     */
    @PreAuthorize("@ss.hasPermi('system:pageStyleSetting:edit')")
    @Log(title = "页面样式设置", businessType = BusinessType.UPDATE)
    @PutMapping
    public AjaxResult save(@Valid @RequestBody SysPageStylePreferenceSaveRequest request)
    {
        return success(pageStylePreferenceService.saveUserPreference(
                SecurityUtils.getUserId(),
                request,
                SecurityUtils.getUsername()));
    }

    /**
     * 恢复当前登录用户的页面样式设置为系统默认值。
     *
     * @return 恢复默认后的页面样式设置响应结果
     */
    @PreAuthorize("@ss.hasPermi('system:pageStyleSetting:reset')")
    @Log(title = "页面样式设置恢复默认", businessType = BusinessType.DELETE)
    @DeleteMapping
    public AjaxResult reset()
    {
        return success(pageStylePreferenceService.resetUserPreference(SecurityUtils.getUserId()));
    }
}
