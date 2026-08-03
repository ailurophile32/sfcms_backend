package com.liangyu.framework.web.service;

import java.util.HashSet;
import java.util.List;
import java.util.Set;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;
import org.springframework.util.CollectionUtils;
import com.liangyu.common.constant.Constants;
import com.liangyu.common.constant.UserConstants;
import com.liangyu.common.core.domain.entity.SysRole;
import com.liangyu.common.core.domain.entity.SysUser;
import com.liangyu.common.utils.StringUtils;
import com.liangyu.system.service.ISysMenuService;
import com.liangyu.system.service.ISysRoleService;

/**
 * 用户权限处理
 * 
 * @author liangyu
 */
@Component
public class SysPermissionService
{
    @Autowired
    private ISysRoleService roleService;

    @Autowired
    private ISysMenuService menuService;

    /**
     * 获取角色数据权限
     * 
     * @param user 用户信息
     * @return 角色权限信息
     */
    public Set<String> getRolePermission(SysUser user)
    {
        Set<String> roles = new HashSet<String>();
        // 管理员拥有所有权限
        if (isSuperAdmin(user))
        {
            roles.add(Constants.SUPER_ADMIN);
        }
        else
        {
            roles.addAll(roleService.selectRolePermissionByUserId(user.getUserId()));
        }
        return roles;
    }

    /**
     * 获取菜单数据权限
     * 
     * @param user 用户信息
     * @return 菜单权限信息
     */
    public Set<String> getMenuPermission(SysUser user)
    {
        Set<String> perms = new HashSet<String>();
        // 管理员拥有所有权限
        if (isSuperAdmin(user))
        {
            perms.add(Constants.ALL_PERMISSION);
        }
        else
        {
            List<SysRole> roles = user.getRoles();
            if (!CollectionUtils.isEmpty(roles))
            {
                // 多角色设置permissions属性，以便数据权限匹配权限
                for (SysRole role : roles)
                {
                    if (StringUtils.equals(role.getStatus(), UserConstants.ROLE_NORMAL) && !role.isAdmin())
                    {
                        Set<String> rolePerms = menuService.selectMenuPermsByRoleId(role.getRoleId());
                        role.setPermissions(rolePerms);
                        perms.addAll(rolePerms);
                    }
                }
            }
            else
            {
                perms.addAll(menuService.selectMenuPermsByUserId(user.getUserId()));
            }
        }
        return perms;
    }

    /**
     * 判断用户是否应按内置系统管理员处理。
     *
     * @param user 用户信息
     * @return true 表示拥有系统管理员权限
     */
    private boolean isSuperAdmin(SysUser user)
    {
        if (user == null)
        {
            return false;
        }
        if (user.isAdmin())
        {
            return true;
        }
        List<SysRole> roles = user.getRoles();
        if (CollectionUtils.isEmpty(roles))
        {
            return false;
        }
        return roles.stream().anyMatch(role -> role != null && role.isAdmin()
                && UserConstants.ROLE_NORMAL.equals(role.getStatus()));
    }
}
