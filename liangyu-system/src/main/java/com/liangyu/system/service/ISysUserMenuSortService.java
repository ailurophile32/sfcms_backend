package com.liangyu.system.service;

import java.util.List;
import com.liangyu.common.core.domain.entity.SysMenu;
import com.liangyu.system.domain.dto.SysUserMenuSortSaveRequest;
import com.liangyu.system.domain.vo.SysUserMenuSortVo;

/**
 * 用户个人菜单排序服务接口。
 *
 * 功能职责：在保持角色与流程动态菜单权限不变的前提下，提供个人同级菜单排序覆写、查询、保存与恢复默认能力。
 */
public interface ISysUserMenuSortService
{
    /**
     * 对已鉴权且合并动态菜单后的菜单树应用当前用户的个人同级排序。
     * 仅调整既有兄弟节点顺序，不增删菜单、不改写可见性或父子关系；异常时平稳回退系统默认顺序。
     *
     * @param menus 已授权的菜单树
     * @param userId 用户ID
     * @return 按个人偏好排好序的菜单树
     */
    List<SysMenu> applyUserMenuSort(List<SysMenu> menus, Long userId);

    /**
     * 查询当前用户在左侧边栏可见的菜单树及个人排序状态。
     *
     * @param userId 用户ID
     * @return 个人菜单排序视图对象
     */
    SysUserMenuSortVo selectUserMenuSort(Long userId);

    /**
     * 校验并保存当前用户的个人同级菜单排序（按父级分组稀疏落库）。
     *
     * @param userId 用户ID
     * @param request 排序保存请求
     * @param operator 操作人账号（SysUser.userName）
     * @return 保存后的个人菜单排序视图对象
     */
    SysUserMenuSortVo saveUserMenuSort(Long userId, SysUserMenuSortSaveRequest request, String operator);

    /**
     * 删除当前用户的个人菜单排序记录，恢复后台全局默认顺序。
     *
     * @param userId 用户ID
     * @return 恢复默认后的个人菜单排序视图对象
     */
    SysUserMenuSortVo resetUserMenuSort(Long userId);
}
