package com.liangyu.web.controller.system;

import com.liangyu.common.annotation.Log;
import com.liangyu.common.core.controller.BaseController;
import com.liangyu.common.core.domain.AjaxResult;
import com.liangyu.common.enums.BusinessType;
import com.liangyu.common.utils.SecurityUtils;
import com.liangyu.system.domain.dto.SysNotificationSettingSaveRequest;
import com.liangyu.system.service.ISysNotificationService;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** 系统管理中的通知与预警规则配置入口。 */
@RestController
@RequestMapping("/system/notification-setting")
public class SysNotificationSettingController extends BaseController
{
    private final ISysNotificationService notificationService;

    public SysNotificationSettingController(ISysNotificationService notificationService)
    {
        this.notificationService = notificationService;
    }

    @PreAuthorize("@ss.hasPermi('system:notificationSetting:view')")
    @GetMapping
    public AjaxResult getSetting()
    {
        return success(notificationService.getSetting());
    }

    @PreAuthorize("@ss.hasPermi('system:notificationSetting:edit')")
    @Log(title = "通知设置", businessType = BusinessType.UPDATE)
    @PutMapping
    public AjaxResult save(@RequestBody SysNotificationSettingSaveRequest request)
    {
        return success(notificationService.saveSetting(request, SecurityUtils.getUsername()));
    }

    @PreAuthorize("@ss.hasPermi('system:notificationSetting:reset')")
    @Log(title = "通知设置恢复默认", businessType = BusinessType.UPDATE)
    @PostMapping("/defaults")
    public AjaxResult restoreDefaults(@RequestParam Integer version)
    {
        return success(notificationService.restoreDefaults(version, SecurityUtils.getUsername()));
    }

    @PreAuthorize("@ss.hasPermi('system:notificationSetting:view')")
    @GetMapping("/sync/latest")
    public AjaxResult latestSync()
    {
        return success(notificationService.getLatestSyncJob());
    }
}
