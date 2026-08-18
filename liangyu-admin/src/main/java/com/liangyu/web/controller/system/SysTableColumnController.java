package com.liangyu.web.controller.system;

import jakarta.validation.Valid;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import com.liangyu.common.core.controller.BaseController;
import com.liangyu.common.core.domain.AjaxResult;
import com.liangyu.system.domain.dto.SysTableColumnPreferenceRequest;
import com.liangyu.system.service.ISysTableColumnPreferenceService;

/**
 * 当前用户表格列偏好接口。
 *
 * 功能职责：提供登录用户有效列覆盖查询、列宽保存和个人重置入口。
 * 输入：稳定表格标识以及不包含用户 ID 的偏好请求。
 * 输出：统一 AjaxResult 响应。
 * 约束：用户作用域始终来自 BaseController 登录上下文，客户端不能指定其他用户。
 */
@Validated
@RestController
@RequestMapping("/system/table-column")
public class SysTableColumnController extends BaseController
{
    private final ISysTableColumnPreferenceService preferenceService;

    /** 创建当前用户表格列偏好控制器。 */
    public SysTableColumnController(ISysTableColumnPreferenceService preferenceService)
    {
        this.preferenceService = preferenceService;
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
