package com.liangyu.web.controller.system;

import jakarta.validation.Valid;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import com.liangyu.common.annotation.Log;
import com.liangyu.common.core.controller.BaseController;
import com.liangyu.common.core.domain.AjaxResult;
import com.liangyu.common.enums.BusinessType;
import com.liangyu.system.domain.dto.SysUserMenuSortSaveRequest;
import com.liangyu.system.service.ISysUserMenuSortService;

/**
 * 个人设置中的菜单排序控制器。
 *
 * 功能职责：为所有已登录用户提供当前可见菜单树查询、同级自定义排序保存及恢复系统默认顺序接口。
 * 约束条件：面向登录态开放，不改变角色菜单授权边界；用户身份始终来自服务端登录上下文。
 */
@Validated
@RestController
@RequestMapping("/system/user/profile/menu-sort")
public class SysUserMenuSortController extends BaseController
{
    private final ISysUserMenuSortService userMenuSortService;

    public SysUserMenuSortController(ISysUserMenuSortService userMenuSortService)
    {
        this.userMenuSortService = userMenuSortService;
    }

    /**
     * 查询当前登录用户可见菜单树及个人排序配置。
     *
     * @return 包含 configured 与 menus 树的响应结果
     */
    @GetMapping
    public AjaxResult getMenuSort()
    {
        return success(userMenuSortService.selectUserMenuSort(getUserId()));
    }

    /**
     * 保存当前登录用户的个人同级菜单排序。
     *
     * @param request 同级排序分组请求
     * @return 保存后的个人菜单排序视图
     */
    @Log(title = "菜单排序", businessType = BusinessType.UPDATE)
    @PutMapping
    public AjaxResult saveMenuSort(@Valid @RequestBody SysUserMenuSortSaveRequest request)
    {
        return success(userMenuSortService.saveUserMenuSort(getUserId(), request, getUsername()));
    }

    /**
     * 恢复当前登录用户的菜单排序为系统默认顺序。
     *
     * @return 恢复默认后的个人菜单排序视图
     */
    @Log(title = "菜单排序恢复默认", businessType = BusinessType.DELETE)
    @DeleteMapping
    public AjaxResult resetMenuSort()
    {
        return success(userMenuSortService.resetUserMenuSort(getUserId()));
    }
}
