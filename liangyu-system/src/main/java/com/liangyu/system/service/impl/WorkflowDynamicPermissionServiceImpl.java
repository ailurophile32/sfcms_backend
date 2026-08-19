package com.liangyu.system.service.impl;

import com.liangyu.common.constant.UserConstants;
import com.liangyu.common.core.domain.entity.SysMenu;
import com.liangyu.common.exception.ServiceException;
import com.liangyu.common.utils.SecurityUtils;
import com.liangyu.common.utils.StringUtils;
import com.liangyu.system.enums.BusinessFormKey;
import com.liangyu.system.enums.WorkflowTaskStatus;
import com.liangyu.system.mapper.SysWorkflowMessageMapper;
import com.liangyu.system.mapper.SysWorkflowTaskMapper;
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

/**
 * 流程动态菜单与权限服务。
 *
 * 功能职责：将流程配置人员、冻结实例历史参与人和沟通接收人映射为现有菜单路由和查询权限。
 * 输入：业务表单编码、用户 ID 以及系统菜单树。
 * 输出：动态权限集合、合并后的菜单树或单项权限判断结果。
 * 约束：任务与实例未删除期间，历史任务与抄送参与人保留对应单据的查看入口；办理权限仍按当前流程规则单独判断。
 */
@Service("workflowDynamicPermissionService")
public class WorkflowDynamicPermissionServiceImpl implements IWorkflowDynamicPermissionService
{
    private static final Long MENU_ROOT_ID = 0L;

    private static final int RECORD_TYPE_TASK = 0;

    private static final int RECORD_TYPE_CC_NOTICE = 2;

    private static final Long WORKFLOW_TASK_MENU_ID = 1981L;

    private final ISysWorkflowInstanceService workflowInstanceService;
    private final ISysMenuService menuService;
    private final SysWorkflowMessageMapper workflowMessageMapper;
    private final SysWorkflowTaskMapper workflowTaskMapper;

    @Autowired
    public WorkflowDynamicPermissionServiceImpl(ISysWorkflowInstanceService workflowInstanceService,
            ISysMenuService menuService, SysWorkflowMessageMapper workflowMessageMapper,
            SysWorkflowTaskMapper workflowTaskMapper)
    {
        this.workflowInstanceService = workflowInstanceService;
        this.menuService = menuService;
        this.workflowMessageMapper = workflowMessageMapper;
        this.workflowTaskMapper = workflowTaskMapper;
    }

    @Override
    public Set<String> selectDynamicPermissions(Long userId)
    {
        if (userId == null)
        {
            return Collections.emptySet();
        }
        Set<String> permissions = new LinkedHashSet<>();
        boolean hasWorkflowEntry = false;
        for (BusinessFormKey form : BusinessFormKey.values())
        {
            SysMenu menu = enabledRouteMenu(form.legacyMenuId());
            if (!hasWorkflowViewPermission(form.code(), userId))
            {
                continue;
            }
            hasWorkflowEntry = true;
            if (menu == null)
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
                        addActionPermissions(permissions, child.getPerms());
                    }
                }
            }
            if (hasWorkflowTerminatePermission(form.code(), userId))
            {
                for (SysMenu child : children)
                {
                    if (isEnabledButton(child))
                    {
                        addManagerEntryPermissions(permissions, child.getPerms());
                    }
                }
            }
        }
        if (hasWorkflowEntry)
        {
            // 流程参与人需要统一待办入口；具体业务单据入口仍按各表单菜单单独授权。
            addMenuPermissions(permissions, WORKFLOW_TASK_MENU_ID);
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
        boolean hasWorkflowEntry = false;
        for (BusinessFormKey form : BusinessFormKey.values())
        {
            if (hasWorkflowViewPermission(form.code(), userId))
            {
                hasWorkflowEntry = true;
                mergeMenuChain(merged, menuById, form.legacyMenuId());
            }
        }
        if (hasWorkflowEntry)
        {
            // 顶部提醒按下发菜单解析路由，因此动态业务菜单也要带出统一待办页。
            mergeMenuChain(merged, menuById, WORKFLOW_TASK_MENU_ID);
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
        if (userId == null)
        {
            return false;
        }
        if (workflowTaskMapper.existsWorkflowParticipant(
                formKey, userId, RECORD_TYPE_TASK, RECORD_TYPE_CC_NOTICE))
        {
            return true;
        }
        if (workflowMessageMapper.existsWorkflowMessageRecipientByFormKey(formKey, userId))
        {
            return true;
        }
        try
        {
            return workflowInstanceService.isWorkflowAssignee(formKey, userId)
                    || workflowInstanceService.isWorkflowCcRecipient(formKey, userId)
                    || workflowInstanceService.isWorkflowManager(formKey, userId);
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
            return userId != null && (workflowInstanceService.isWorkflowAssignee(formKey, userId)
                    || workflowTaskMapper.existsPendingWorkflowAssignee(
                            formKey, userId, RECORD_TYPE_TASK, WorkflowTaskStatus.PENDING.getCode()));
        }
        catch (ServiceException e)
        {
            return false;
        }
    }

    @Override
    public boolean hasWorkflowStartPermission(Integer formKey)
    {
        try
        {
            return hasWorkflowStartPermission(formKey, SecurityUtils.getUserId());
        }
        catch (Exception e)
        {
            return false;
        }
    }

    @Override
    public boolean hasWorkflowStartPermission(Integer formKey, Long userId)
    {
        try
        {
            return userId != null && workflowInstanceService.isFirstNodeAssignee(formKey, userId);
        }
        catch (ServiceException e)
        {
            return false;
        }
    }

    @Override
    public boolean hasWorkflowTerminatePermission(Integer formKey)
    {
        try
        {
            return hasWorkflowTerminatePermission(formKey, SecurityUtils.getUserId());
        }
        catch (Exception e)
        {
            return false;
        }
    }

    @Override
    public boolean hasWorkflowTerminatePermission(Integer formKey, Long userId)
    {
        try
        {
            return userId != null && workflowInstanceService.isWorkflowManager(formKey, userId);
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

    private void addMenuPermissions(Set<String> permissions, Long menuId)
    {
        SysMenu menu = enabledRouteMenu(menuId);
        if (menu == null)
        {
            return;
        }
        addPermissions(permissions, menu.getPerms());
        List<SysMenu> children = menuService.selectMenuChildrenByParentId(menu.getMenuId());
        for (SysMenu child : children)
        {
            if (!isEnabledButton(child))
            {
                continue;
            }
            addPermissions(permissions, child.getPerms());
        }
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

    private void addActionPermissions(Set<String> permissions, String perms)
    {
        for (String perm : splitPerms(perms))
        {
            if (!isStaticMenuButtonPermission(perm))
            {
                permissions.add(perm);
            }
        }
    }

    private boolean isStaticMenuButtonPermission(String perm)
    {
        return perm.endsWith(":add") || perm.endsWith(":copy") || perm.endsWith(":edit")
                || perm.endsWith(":remove") || perm.endsWith(":delete")
                || perm.endsWith(":import") || perm.endsWith(":export")
                || perm.endsWith(":print") || perm.endsWith(":attachment")
                || perm.endsWith(":backTemplate") || perm.endsWith(":createFromNuclear");
    }

    private void addManagerEntryPermissions(Set<String> permissions, String perms)
    {
        for (String perm : splitPerms(perms))
        {
            if (perm.endsWith(":query") || perm.endsWith(":list")
                    || perm.endsWith(":edit") || perm.endsWith(":terminate"))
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
