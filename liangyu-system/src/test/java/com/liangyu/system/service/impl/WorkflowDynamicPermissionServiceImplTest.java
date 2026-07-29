package com.liangyu.system.service.impl;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.liangyu.common.core.domain.entity.SysMenu;
import com.liangyu.system.mapper.SysWorkflowTaskMapper;
import com.liangyu.system.service.ISysMenuService;
import com.liangyu.system.service.ISysWorkflowInstanceService;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * 流程动态查看权限回归测试。
 *
 * 功能职责：验证已冻结实例参与人不受后续流程配置发布影响，并约束参与人查询的业务边界。
 * 输入：业务表单编码、用户 ID、历史任务或当前发布配置。
 * 输出：菜单和查询权限判定结果。
 * 约束：历史参与范围包含任务与抄送，不包含软删除任务或软删除实例。
 */
class WorkflowDynamicPermissionServiceImplTest
{
    private ISysWorkflowInstanceService workflowInstanceService;

    private ISysMenuService menuService;

    private SysWorkflowTaskMapper workflowTaskMapper;

    private WorkflowDynamicPermissionServiceImpl service;

    @BeforeEach
    void setUp()
    {
        workflowInstanceService = org.mockito.Mockito.mock(ISysWorkflowInstanceService.class);
        menuService = org.mockito.Mockito.mock(ISysMenuService.class);
        workflowTaskMapper = org.mockito.Mockito.mock(SysWorkflowTaskMapper.class);
        service = new WorkflowDynamicPermissionServiceImpl(
                workflowInstanceService, menuService, workflowTaskMapper);
    }

    @Test
    void keepsViewPermissionForHistoricalInstanceParticipant()
    {
        when(workflowTaskMapper.existsWorkflowParticipant(1, 10L, 0, 2)).thenReturn(true);

        assertTrue(service.hasWorkflowViewPermission(1, 10L));
        verifyNoInteractions(workflowInstanceService);
    }

    @Test
    void keepsPublishedConfigurationAssigneeAsDraftEntry()
    {
        when(workflowTaskMapper.existsWorkflowParticipant(1, 10L, 0, 2)).thenReturn(false);
        when(workflowInstanceService.isWorkflowAssignee(1, 10L)).thenReturn(true);

        assertTrue(service.hasWorkflowViewPermission(1, 10L));
    }

    @Test
    void rejectsUserWithoutHistoricalOrPublishedConfigurationPermission()
    {
        when(workflowTaskMapper.existsWorkflowParticipant(1, 10L, 0, 2)).thenReturn(false);

        assertFalse(service.hasWorkflowViewPermission(1, 10L));
    }

    @Test
    void doesNotGrantActionPermissionWhenFirstNodeHasNoAssignees()
    {
        when(workflowInstanceService.hasFirstNodeAssignees(1)).thenReturn(false);

        assertFalse(service.hasWorkflowActionPermission(1, 10L));
    }

    @Test
    void doesNotGrantActionPermissionToWorkflowManager()
    {
        when(workflowInstanceService.hasFirstNodeAssignees(1)).thenReturn(true);
        when(workflowInstanceService.isWorkflowManager(1, 10L)).thenReturn(true);

        assertFalse(service.hasWorkflowActionPermission(1, 10L));
    }

    @Test
    void grantsActionPermissionToAnyConfiguredNodeAssignee()
    {
        when(workflowInstanceService.hasFirstNodeAssignees(1)).thenReturn(true);
        when(workflowInstanceService.isWorkflowAssignee(1, 10L)).thenReturn(true);

        assertTrue(service.hasWorkflowActionPermission(1, 10L));
    }

    @Test
    void grantsStartPermissionOnlyToFirstNodeAssignee()
    {
        when(workflowInstanceService.isFirstNodeAssignee(1, 10L)).thenReturn(true);
        when(workflowInstanceService.isWorkflowManager(1, 20L)).thenReturn(true);

        assertTrue(service.hasWorkflowStartPermission(1, 10L));
        assertFalse(service.hasWorkflowStartPermission(1, 20L));
    }

    @Test
    void grantsActionPermissionToFrozenPendingAssignee()
    {
        when(workflowTaskMapper.existsPendingWorkflowAssignee(1, 10L, 0, 0)).thenReturn(true);

        assertTrue(service.hasWorkflowActionPermission(1, 10L));
    }

    @Test
    void pendingWitnessNoticeAssigneeReceivesEditAndSubmitButNotStartPermissions()
    {
        SysMenu witnessMenu = routeMenu(2014L, 0L, 5, "witness-notice",
                "planManagement/witnessNotice/index", "planManagement:witnessNotice:query");
        when(menuService.selectMenuById(2014L)).thenReturn(witnessMenu);
        when(menuService.selectMenuChildrenByParentId(2014L)).thenReturn(List.of(
                buttonMenu(20141L, 2014L, 1, "planManagement:witnessNotice:query"),
                buttonMenu(20142L, 2014L, 2, "planManagement:witnessNotice:add"),
                buttonMenu(20143L, 2014L, 3, "planManagement:witnessNotice:edit"),
                buttonMenu(20145L, 2014L, 5, "planManagement:witnessNotice:copy"),
                buttonMenu(20148L, 2014L, 8, "planManagement:witnessNotice:submit")));
        when(workflowTaskMapper.existsWorkflowParticipant(4, 10L, 0, 2)).thenReturn(true);
        when(workflowTaskMapper.existsPendingWorkflowAssignee(4, 10L, 0, 0)).thenReturn(true);

        Set<String> permissions = service.selectDynamicPermissions(10L);

        assertTrue(permissions.contains("planManagement:witnessNotice:query"));
        assertTrue(permissions.contains("planManagement:witnessNotice:edit"));
        assertTrue(permissions.contains("planManagement:witnessNotice:submit"));
        assertFalse(permissions.contains("planManagement:witnessNotice:add"));
        assertFalse(permissions.contains("planManagement:witnessNotice:copy"));
    }

    @Test
    void grantsTerminatePermissionOnlyToWorkflowManager()
    {
        when(workflowInstanceService.isWorkflowManager(1, 10L)).thenReturn(true);

        assertTrue(service.hasWorkflowTerminatePermission(1, 10L));
        assertFalse(service.hasWorkflowTerminatePermission(1, 20L));
    }

    @Test
    void workflowParticipantReceivesTaskMenuAndPermissions()
    {
        SysMenu witnessMenu = routeMenu(2015L, 0L, 2, "internalWitnessPlan", "planManagement/InternalWitnessPlan/index",
                "planManagement:internalWitnessPlan:list");
        SysMenu taskMenu = routeMenu(1981L, 0L, 1, "workflow-task", "system/WorkflowTask/index",
                "system:workflowTask:list");
        when(menuService.selectMenuById(2015L)).thenReturn(witnessMenu);
        when(menuService.selectMenuChildrenByParentId(2015L)).thenReturn(List.of());
        when(menuService.selectMenuById(1981L)).thenReturn(taskMenu);
        when(menuService.selectMenuChildrenByParentId(1981L)).thenReturn(List.of(
                buttonMenu(19811L, 1981L, 1, "system:workflowTask:query"),
                buttonMenu(19812L, 1981L, 2, "system:workflowTask:read")));
        when(workflowTaskMapper.existsWorkflowParticipant(5, 10L, 0, 2)).thenReturn(true);

        Set<String> permissions = service.selectDynamicPermissions(10L);
        List<SysMenu> menus = service.mergeDynamicMenus(new ArrayList<>(), 10L);

        assertTrue(permissions.contains("system:workflowTask:list"));
        assertTrue(permissions.contains("system:workflowTask:query"));
        assertTrue(permissions.contains("system:workflowTask:read"));
        assertTrue(menus.stream().anyMatch(menu -> Long.valueOf(1981L).equals(menu.getMenuId())));
    }

    @Test
    void participantQueryIsScopedByFormUserAndSoftDeletion() throws Exception
    {
        Path mapperPath = Path.of("src/main/resources/mapper/system/SysWorkflowTaskMapper.xml");
        String xml = Files.readString(mapperPath);

        assertTrue(xml.contains("i.form_key = #{formKey}"));
        assertTrue(xml.contains("t.assignee_user_id = #{userId}"));
        assertTrue(xml.contains("t.record_type in (#{taskRecordType}, #{ccNoticeRecordType})"));
        assertTrue(xml.contains("t.del_flag = '0'"));
        assertTrue(xml.contains("i.del_flag = '0'"));
    }

    @Test
    void rollbackStopsBeforePermissionDeletionWhenWorkflowInstanceExists() throws Exception
    {
        Path rollbackPath = Path.of("../sql/sfjz_work_contact_workflow_start_rollback.sql");
        String sql = Files.readString(rollbackPath);
        int guardPosition = sql.indexOf("FROM `sys_workflow_instance`");
        int signalPosition = sql.indexOf("SIGNAL SQLSTATE '45000'");
        int deletePosition = sql.indexOf("DELETE rm");

        assertTrue(guardPosition >= 0);
        assertTrue(sql.contains("`form_key` = 1"));
        assertTrue(sql.contains("`del_flag` = '0'"));
        assertTrue(signalPosition > guardPosition);
        assertTrue(deletePosition > signalPosition);
    }

    private SysMenu routeMenu(Long menuId, Long parentId, Integer orderNum, String path, String component, String perms)
    {
        SysMenu menu = new SysMenu();
        menu.setMenuId(menuId);
        menu.setParentId(parentId);
        menu.setOrderNum(orderNum);
        menu.setPath(path);
        menu.setComponent(component);
        menu.setMenuType("C");
        menu.setStatus("0");
        menu.setPerms(perms);
        return menu;
    }

    private SysMenu buttonMenu(Long menuId, Long parentId, Integer orderNum, String perms)
    {
        SysMenu menu = new SysMenu();
        menu.setMenuId(menuId);
        menu.setParentId(parentId);
        menu.setOrderNum(orderNum);
        menu.setMenuType("F");
        menu.setStatus("0");
        menu.setPerms(perms);
        return menu;
    }
}
