package com.liangyu.system.service;

import com.liangyu.common.core.domain.entity.SysMenu;
import java.util.List;
import java.util.Set;

/** Grants workflow assignees and managers dynamic menu and button permissions for business forms. */
public interface IWorkflowDynamicPermissionService
{
    /** Returns extra permission strings granted by published workflow snapshots. */
    Set<String> selectDynamicPermissions(Long userId);

    /** Merges workflow-assignee business menus into the user's role menu tree. */
    List<SysMenu> mergeDynamicMenus(List<SysMenu> menus, Long userId);

    /** Current login user can view the workflow business page for the form key. */
    boolean hasWorkflowViewPermission(Integer formKey);

    /** User can view the workflow business page for the form key. */
    boolean hasWorkflowViewPermission(Integer formKey, Long userId);

    /** Current login user can enter first-node actions for the form key. */
    boolean hasWorkflowActionPermission(Integer formKey);

    /** User can enter first-node actions for the form key. */
    boolean hasWorkflowActionPermission(Integer formKey, Long userId);
}
