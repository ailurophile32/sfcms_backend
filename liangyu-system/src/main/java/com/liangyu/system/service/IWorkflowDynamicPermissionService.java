package com.liangyu.system.service;

import com.liangyu.common.core.domain.entity.SysMenu;
import java.util.List;
import java.util.Set;

/** Grants workflow participants and communication recipients the minimum dynamic menu permissions they need. */
public interface IWorkflowDynamicPermissionService
{
    /** 仅因见证通知补充身份获得查看入口时，业务查询须限制到冻结名单命中的单据。 */
    boolean isWitnessSupplementOnlyViewer(Long userId);

    /** Returns extra permission strings granted by published workflow snapshots. */
    Set<String> selectDynamicPermissions(Long userId);

    /** Merges workflow-assignee business menus into the user's role menu tree. */
    List<SysMenu> mergeDynamicMenus(List<SysMenu> menus, Long userId);

    /** Current login user can view the workflow business page for the form key. */
    boolean hasWorkflowViewPermission(Integer formKey);

    /** User can view the workflow business page for the form key. */
    boolean hasWorkflowViewPermission(Integer formKey, Long userId);

    /** Current login user can handle configured or frozen workflow tasks for the form key. */
    boolean hasWorkflowActionPermission(Integer formKey);

    /** User can handle configured or frozen workflow tasks for the form key. */
    boolean hasWorkflowActionPermission(Integer formKey, Long userId);

    /** Current login user is an explicitly selected first-node assignee. */
    boolean hasWorkflowStartPermission(Integer formKey);

    /** User is an explicitly selected first-node assignee. */
    boolean hasWorkflowStartPermission(Integer formKey, Long userId);

    /** Current login user is the workflow manager allowed to terminate the flow. */
    boolean hasWorkflowTerminatePermission(Integer formKey);

    /** User is the workflow manager allowed to terminate the flow. */
    boolean hasWorkflowTerminatePermission(Integer formKey, Long userId);
}
