package com.liangyu.system.service.impl;

import com.liangyu.common.constant.UserConstants;
import com.liangyu.common.core.domain.entity.SysMenu;
import com.liangyu.common.exception.ServiceException;
import com.liangyu.common.utils.SecurityUtils;
import com.liangyu.common.utils.StringUtils;
import com.liangyu.system.enums.BusinessFormKey;
import com.liangyu.system.service.ISysMenuService;
import com.liangyu.system.service.ISysWorkflowInstanceService;
import com.liangyu.system.service.IWorkflowDynamicPermissionService;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.LinkedList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

/** Maps workflow assignees/managers to existing sys_menu routes and permission points. */
@Service("workflowDynamicPermissionService")
public class WorkflowDynamicPermissionServiceImpl implements IWorkflowDynamicPermissionService
{
    private static final Long MENU_ROOT_ID = 0L;

    private final ISysWorkflowInstanceService workflowInstanceService;
    private final ISysMenuService menuService;

    @Autowired
    public WorkflowDynamicPermissionServiceImpl(ISysWorkflowInstanceService workflowInstanceService,
            ISysMenuService menuService)
    {
        this.workflowInstanceService = workflowInstanceService;
        this.menuService = menuService;
    }

    @Override
    public Set<String> selectDynamicPermissions(Long userId)
    {
        if (userId == null)
        {
            return Collections.emptySet();
        }
        Set<String> permissions = new LinkedHashSet<>();
        for (BusinessFormKey form : BusinessFormKey.values())
        {
            SysMenu menu = enabledRouteMenu(form.legacyMenuId());
            if (menu == null || !hasWorkflowViewPermission(form.code(), userId))
            {
                continue;
            }
            addPermissions(permissions, menu.getPerms());
            List<SysMenu> children = menuService.selectMenuChildrenByParentId(menu.getMenuId());
            for (SysMenu child : children)
            {
                if (isEnabledButton(child))
                {
                    addQueryPermissions(permissions, child.getPerms());
                }
            }
            if (hasWorkflowActionPermission(form.code(), userId))
            {
                for (SysMenu child : children)
                {
                    if (isEnabledButton(child))
                    {
                        addPermissions(permissions, child.getPerms());
                    }
                }
            }
        }
        return permissions;
    }

    @Override
    public List<SysMenu> mergeDynamicMenus(List<SysMenu> menus, Long userId)
    {
        List<SysMenu> merged = menus == null ? new ArrayList<>() : menus;
        if (userId == null)
        {
            return merged;
        }
        Map<Long, SysMenu> menuById = new LinkedHashMap<>();
        indexMenus(merged, menuById);
        for (BusinessFormKey form : BusinessFormKey.values())
        {
            if (hasWorkflowViewPermission(form.code(), userId))
            {
                mergeMenuChain(merged, menuById, form.legacyMenuId());
            }
        }
        sortMenus(merged);
        return merged;
    }

    @Override
    public boolean hasWorkflowViewPermission(Integer formKey)
    {
        try
        {
            return hasWorkflowViewPermission(formKey, SecurityUtils.getUserId());
        }
        catch (Exception e)
        {
            return false;
        }
    }

    @Override
    public boolean hasWorkflowViewPermission(Integer formKey, Long userId)
    {
        try
        {
            return userId != null && (workflowInstanceService.isWorkflowAssignee(formKey, userId)
                    || workflowInstanceService.isWorkflowCcRecipient(formKey, userId)
                    || workflowInstanceService.isWorkflowManager(formKey, userId));
        }
        catch (ServiceException e)
        {
            return false;
        }
    }

    @Override
    public boolean hasWorkflowActionPermission(Integer formKey)
    {
        try
        {
            return hasWorkflowActionPermission(formKey, SecurityUtils.getUserId());
        }
        catch (Exception e)
        {
            return false;
        }
    }

    @Override
    public boolean hasWorkflowActionPermission(Integer formKey, Long userId)
    {
        try
        {
            return userId != null && (workflowInstanceService.isFirstNodeAssignee(formKey, userId)
                    || workflowInstanceService.isWorkflowManager(formKey, userId));
        }
        catch (ServiceException e)
        {
            return false;
        }
    }

    private void mergeMenuChain(List<SysMenu> roots, Map<Long, SysMenu> menuById, Long menuId)
    {
        List<SysMenu> chain = selectMenuChain(menuId);
        SysMenu parent = null;
        for (SysMenu menu : chain)
        {
            SysMenu current = menuById.get(menu.getMenuId());
            if (current == null)
            {
                current = menu;
                menuById.put(current.getMenuId(), current);
                if (parent == null)
                {
                    roots.add(current);
                }
                else
                {
                    parent.getChildren().add(current);
                }
            }
            parent = current;
        }
    }

    private List<SysMenu> selectMenuChain(Long menuId)
    {
        LinkedList<SysMenu> chain = new LinkedList<>();
        Set<Long> visited = new HashSet<>();
        Long currentId = menuId;
        while (currentId != null && !MENU_ROOT_ID.equals(currentId))
        {
            if (!visited.add(currentId))
            {
                return Collections.emptyList();
            }
            SysMenu menu = enabledRouteMenu(currentId);
            if (menu == null)
            {
                return Collections.emptyList();
            }
            menu.setChildren(new ArrayList<>());
            chain.addFirst(menu);
            currentId = menu.getParentId();
        }
        return chain;
    }

    private SysMenu enabledRouteMenu(Long menuId)
    {
        SysMenu menu = menuService.selectMenuById(menuId);
        if (menu == null || !UserConstants.NORMAL.equals(menu.getStatus()))
        {
            return null;
        }
        if (!UserConstants.TYPE_DIR.equals(menu.getMenuType()) && !UserConstants.TYPE_MENU.equals(menu.getMenuType()))
        {
            return null;
        }
        return menu;
    }

    private boolean isEnabledButton(SysMenu menu)
    {
        return menu != null && UserConstants.NORMAL.equals(menu.getStatus())
                && UserConstants.TYPE_BUTTON.equals(menu.getMenuType());
    }

    private void addQueryPermissions(Set<String> permissions, String perms)
    {
        for (String perm : splitPerms(perms))
        {
            if (perm.endsWith(":query"))
            {
                permissions.add(perm);
            }
        }
    }

    private void addPermissions(Set<String> permissions, String perms)
    {
        permissions.addAll(splitPerms(perms));
    }

    private List<String> splitPerms(String perms)
    {
        if (StringUtils.isEmpty(perms))
        {
            return Collections.emptyList();
        }
        List<String> result = new ArrayList<>();
        for (String perm : perms.split(","))
        {
            String value = StringUtils.trim(perm);
            if (StringUtils.isNotEmpty(value))
            {
                result.add(value);
            }
        }
        return result;
    }

    private void indexMenus(List<SysMenu> menus, Map<Long, SysMenu> menuById)
    {
        if (menus == null)
        {
            return;
        }
        for (SysMenu menu : menus)
        {
            menuById.put(menu.getMenuId(), menu);
            indexMenus(menu.getChildren(), menuById);
        }
    }

    private void sortMenus(List<SysMenu> menus)
    {
        if (menus == null)
        {
            return;
        }
        menus.sort(Comparator.comparing(SysMenu::getOrderNum, Comparator.nullsLast(Integer::compareTo)));
        for (SysMenu menu : menus)
        {
            sortMenus(menu.getChildren());
        }
    }
}
