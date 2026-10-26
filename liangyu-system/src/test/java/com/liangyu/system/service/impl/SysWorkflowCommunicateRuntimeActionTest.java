package com.liangyu.system.service.impl;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

import com.alibaba.fastjson2.JSONArray;
import com.alibaba.fastjson2.JSONObject;
import com.liangyu.common.core.domain.entity.SysMenu;
import com.liangyu.common.core.domain.entity.SysUser;
import com.liangyu.common.exception.ServiceException;
import com.liangyu.system.domain.SysWorkflowMessage;
import com.liangyu.system.domain.SysWorkflowInstance;
import com.liangyu.system.domain.SysWorkflowTask;
import com.liangyu.system.enums.WorkflowInstanceStatus;
import com.liangyu.system.enums.WorkflowTaskStatus;
import com.liangyu.system.mapper.SysNotificationMapper;
import com.liangyu.system.mapper.SysUserMapper;
import com.liangyu.system.mapper.SysWorkflowBusinessScopeMapper;
import com.liangyu.system.mapper.SysWorkflowConfigMapper;
import com.liangyu.system.mapper.SysWorkflowConfigSnapshotMapper;
import com.liangyu.system.mapper.SysWorkflowInstanceMapper;
import com.liangyu.system.mapper.SysWorkflowLogMapper;
import com.liangyu.system.mapper.SysWorkflowMessageMapper;
import com.liangyu.system.mapper.SysWorkflowTaskMapper;
import com.liangyu.system.service.ISysMenuService;
import com.liangyu.system.service.IWorkflowDynamicPermissionService;
import com.liangyu.system.service.ISysWorkflowInstanceService;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.support.StaticListableBeanFactory;
import org.springframework.test.util.ReflectionTestUtils;

/** 沟通放权只影响沟通本身；覆盖查看授权、接收人预检和发送前原子阻断。 */
class SysWorkflowCommunicateRuntimeActionTest
{
    private SysWorkflowInstanceMapper instanceMapper;
    private SysWorkflowTaskMapper taskMapper;
    private SysWorkflowMessageMapper messageMapper;
    private SysWorkflowLogMapper logMapper;
    private SysUserMapper userMapper;
    private ISysMenuService menuService;
    private IWorkflowDynamicPermissionService dynamicPermissions;
    private SysWorkflowInstanceServiceImpl service;

    @BeforeEach
    void setUp()
    {
        instanceMapper = mock(SysWorkflowInstanceMapper.class);
        taskMapper = mock(SysWorkflowTaskMapper.class);
        messageMapper = mock(SysWorkflowMessageMapper.class);
        logMapper = mock(SysWorkflowLogMapper.class);
        userMapper = mock(SysUserMapper.class);
        menuService = mock(ISysMenuService.class);
        dynamicPermissions = mock(IWorkflowDynamicPermissionService.class);

        service = new SysWorkflowInstanceServiceImpl(
                mock(SysWorkflowConfigMapper.class),
                instanceMapper,
                mock(SysWorkflowConfigSnapshotMapper.class),
                userMapper,
                taskMapper,
                logMapper,
                mock(SysNotificationMapper.class),
                messageMapper,
                mock(SysWorkflowBusinessScopeMapper.class)
        );
        ReflectionTestUtils.setField(service, "menuService", menuService);
        StaticListableBeanFactory beans = new StaticListableBeanFactory();
        beans.addBean("dynamicPermissions", dynamicPermissions);
        ReflectionTestUtils.setField(service, "dynamicPermissionService",
                beans.getBeanProvider(IWorkflowDynamicPermissionService.class));
        SysMenu menu = new SysMenu();
        menu.setMenuId(156L);
        menu.setStatus("0");
        menu.setMenuType("C");
        menu.setPerms("test:rca:list");
        SysMenu query = new SysMenu();
        query.setStatus("0");
        query.setMenuType("F");
        query.setPerms("test:rca:query");
        when(menuService.selectMenuById(156L)).thenReturn(menu);
        when(menuService.selectMenuChildrenByParentId(156L)).thenReturn(List.of(query));
    }

    private SysUser activeUser(Long userId)
    {
        SysUser user = new SysUser(userId);
        user.setUserName("user" + userId);
        user.setNickName("人员" + userId);
        user.setDelFlag("0");
        user.setStatus("0");
        user.setActiveFlag("Y");
        when(userMapper.selectUserById(userId)).thenReturn(user);
        return user;
    }

    private void grantRoleView(Long userId)
    {
        activeUser(userId);
        when(menuService.selectMenuPermsByUserId(userId)).thenReturn(Set.of("test:rca:query"));
    }

    private SysWorkflowInstance createRcaRunningInstance(Long instanceId)
    {
        SysWorkflowInstance instance = new SysWorkflowInstance();
        instance.setInstanceId(instanceId);
        instance.setBusinessId(88L);
        instance.setFormKey(3); // RCA
        instance.setInstanceStatus(WorkflowInstanceStatus.RUNNING.getCode());
        instance.setCurrentNodeRound(1);
        instance.setCurrentNodeIndex(1);
        instance.setCurrentNodeCode("ANALYSIS");
        instance.setCurrentNodeName("组织原因分析");

        String snapshotJson = "{\"nodes\":["
                + "{\"nodeCode\":\"PROBLEM\",\"name\":\"问题登记\",\"actions\":[\"submit\",\"communicate\"]},"
                + "{\"nodeCode\":\"ANALYSIS\",\"name\":\"组织原因分析\",\"actions\":[\"submit\",\"reject\",\"communicate\"],\"assignees\":[{\"userId\":100,\"userName\":\"主办理人\"}]},"
                + "{\"nodeCode\":\"CAUSE_REVIEW\",\"name\":\"原因审核\",\"actions\":[\"submit\",\"communicate\"]}"
                + "]}";
        instance.setConfigSnapshot(snapshotJson.replace("{\"nodeCode\":", "{\"type\":0,\"nodeCode\":"));
        return instance;
    }

    private JSONObject findAction(JSONObject runtimeResult, String actionCode)
    {
        JSONArray actions = runtimeResult.getJSONArray("actions");
        if (actions == null) return null;
        for (int i = 0; i < actions.size(); i++)
        {
            JSONObject action = actions.getJSONObject(i);
            if (actionCode.equals(action.getString("code")))
            {
                return action;
            }
        }
        return null;
    }

    @Test
    void rcaAssistFillTaskHolderHasCommunicateActionEnabledWhileSubmitRemainsDisabled()
    {
        Long instanceId = 1001L;
        Long assistUserId = 200L;
        activeUser(assistUserId);
        when(dynamicPermissions.selectDynamicPermissions(assistUserId)).thenReturn(Set.of("test:rca:query"));
        SysWorkflowInstance instance = createRcaRunningInstance(instanceId);
        when(instanceMapper.selectWorkflowInstanceById(instanceId)).thenReturn(instance);

        // 协填任务：不在当前节点 assignees 中，且标记为追加办理人
        SysWorkflowTask assistTask = new SysWorkflowTask();
        assistTask.setTaskId(501L);
        assistTask.setInstanceId(instanceId);
        assistTask.setNodeCode("ANALYSIS");
        assistTask.setNodeRound(1);
        assistTask.setAssigneeUserId(assistUserId);
        assistTask.setRemark("当前节点追加办理人");
        assistTask.setTaskStatus(WorkflowTaskStatus.PENDING.getCode());

        when(taskMapper.selectPendingWorkflowTask(eq(instanceId), eq(1), eq(assistUserId), eq(0), eq(0), eq(1)))
                .thenReturn(assistTask);

        JSONObject result = service.selectWorkflowRuntimeActions(3, null, instanceId, "detail", assistUserId);
        assertNotNull(result);

        JSONObject communicateAction = findAction(result, "communicate");
        assertNotNull(communicateAction, "应包含沟通动作");
        assertTrue(communicateAction.getBoolean("visible"), "沟通动作应可见");
        assertTrue(communicateAction.getBoolean("enabled"), "协填人员沟通动作应为启用状态");

        JSONObject submitAction = findAction(result, "submit");
        assertNotNull(submitAction);
        assertFalse(submitAction.getBoolean("enabled"), "协填人员主提交动作应保持禁用");
        assertEquals("当前用户不是该节点办理人", submitAction.getString("disabledReason"));
    }

    @Test
    void messageRecipientHasCommunicateActionEnabledWithoutPendingTask()
    {
        Long instanceId = 1002L;
        Long recipientUserId = 300L;
        activeUser(recipientUserId);
        when(dynamicPermissions.selectDynamicPermissions(recipientUserId)).thenReturn(Set.of("test:rca:query"));
        SysWorkflowInstance instance = createRcaRunningInstance(instanceId);
        when(instanceMapper.selectWorkflowInstanceById(instanceId)).thenReturn(instance);

        // 无待办任务
        when(taskMapper.selectPendingWorkflowTask(eq(instanceId), anyInt(), eq(recipientUserId), anyInt(), anyInt(), anyInt()))
                .thenReturn(null);
        // 但存在沟通消息接收记录
        when(messageMapper.existsWorkflowMessageRecipientByInstanceId(instanceId, recipientUserId)).thenReturn(true);

        JSONObject result = service.selectWorkflowRuntimeActions(3, null, instanceId, "detail", recipientUserId);
        assertNotNull(result);

        JSONObject communicateAction = findAction(result, "communicate");
        assertNotNull(communicateAction);
        assertTrue(communicateAction.getBoolean("visible"));
        assertTrue(communicateAction.getBoolean("enabled"), "沟通消息接收人应允许沟通");
    }

    @Test
    void unrelatedUserHasCommunicateActionDisabledWithReason()
    {
        Long instanceId = 1003L;
        Long unrelatedUserId = 999L;
        activeUser(unrelatedUserId);
        SysWorkflowInstance instance = createRcaRunningInstance(instanceId);
        when(instanceMapper.selectWorkflowInstanceById(instanceId)).thenReturn(instance);

        when(taskMapper.selectPendingWorkflowTask(eq(instanceId), anyInt(), eq(unrelatedUserId), anyInt(), anyInt(), anyInt()))
                .thenReturn(null);
        when(messageMapper.existsWorkflowMessageRecipientByInstanceId(instanceId, unrelatedUserId)).thenReturn(false);

        JSONObject result = service.selectWorkflowRuntimeActions(3, null, instanceId, "detail", unrelatedUserId);
        assertNotNull(result);

        JSONObject communicateAction = findAction(result, "communicate");
        assertNotNull(communicateAction);
        assertTrue(communicateAction.getBoolean("visible"));
        assertFalse(communicateAction.getBoolean("enabled"), "没有查看权限时沟通应禁用");
        assertEquals("当前用户没有该流程所在菜单的查看权限", communicateAction.getString("disabledReason"));
    }

    @Test
    void ordinaryMenuViewerCanCommunicateWhileOtherConfiguredActionsRemainDisabled()
    {
        grantRoleView(400L);
        SysWorkflowInstance instance = createRcaRunningInstance(1004L);
        instance.setConfigSnapshot(instance.getConfigSnapshot().replace("\"reject\",\"communicate\"",
                "\"reject\",\"rollback\",\"transfer\",\"generateNotice\",\"communicate\""));
        when(instanceMapper.selectWorkflowInstanceById(1004L)).thenReturn(instance);
        for (String scene : List.of("detail", "listMore"))
        {
            JSONObject result = service.selectWorkflowRuntimeActions(3, null, 1004L, scene, 400L);
            assertTrue(findAction(result, "communicate").getBooleanValue("enabled"));
            for (String action : List.of("submit", "reject", "rollback", "transfer", "generateNotice"))
                assertFalse(findAction(result, action).getBooleanValue("enabled"), action + "不得随沟通放权");
        }
    }

    @Test
    void oldMessageRecipientCannotBypassUncheckedNodeOrFinishedInstance()
    {
        grantRoleView(400L);
        SysWorkflowInstance instance = createRcaRunningInstance(1004L);
        when(instanceMapper.selectWorkflowInstanceById(1004L)).thenReturn(instance);
        when(messageMapper.existsWorkflowMessageRecipientByInstanceId(1004L, 400L)).thenReturn(true);
        instance.setConfigSnapshot(instance.getConfigSnapshot().replace(",\"communicate\"", ""));
        assertNull(findAction(service.selectWorkflowRuntimeActions(3, null, 1004L, "detail", 400L), "communicate"));
        instance.setConfigSnapshot(createRcaRunningInstance(1004L).getConfigSnapshot());
        for (WorkflowInstanceStatus status : List.of(WorkflowInstanceStatus.COMPLETED,
                WorkflowInstanceStatus.TERMINATED, WorkflowInstanceStatus.CANCELLED))
        {
            instance.setInstanceStatus(status.getCode());
            assertFalse(findAction(service.selectWorkflowRuntimeActions(3, null, 1004L, "detail", 400L),
                    "communicate").getBooleanValue("enabled"));
        }
    }

    @Test
    void precheckAcceptsRoleAndExistingDynamicViewButRejectsListOnlyInactiveAndMissingUsers()
    {
        grantRoleView(400L);
        activeUser(500L);
        when(dynamicPermissions.selectDynamicPermissions(500L)).thenReturn(Set.of("test:rca:query"));
        activeUser(600L);
        when(menuService.selectMenuPermsByUserId(600L)).thenReturn(Set.of("test:rca:list", "test:rca:edit"));
        grantRoleView(700L);
        userMapper.selectUserById(700L).setStatus("1");
        when(instanceMapper.selectWorkflowInstanceById(1004L)).thenReturn(createRcaRunningInstance(1004L));
        JSONObject result = service.validateWorkflowCommunicationRecipients(1004L,
                List.of(400L, 500L, 600L, 700L, 800L, 600L), 400L);
        assertEquals(List.of(600L, 700L, 800L), result.getList("invalidUserIds", Long.class));
        assertTrue(result.getString("message").contains("人员600"));
        assertTrue(result.getString("message").contains("RCA"));
        verifyNoInteractions(messageMapper, logMapper);
    }

    @Test
    void sendingByNonHandlerWritesMessageButDoesNotChangeWorkflowTasksOrInstance()
    {
        grantRoleView(400L);
        activeUser(500L);
        when(dynamicPermissions.selectDynamicPermissions(500L)).thenReturn(Set.of("test:rca:query"));
        when(instanceMapper.selectWorkflowInstanceByIdForUpdate(1004L)).thenReturn(createRcaRunningInstance(1004L));
        doAnswer(invocation -> {
            ((SysWorkflowMessage) invocation.getArgument(0)).setMessageId(900L);
            return 1;
        }).when(messageMapper).insertWorkflowMessage(any());
        SysWorkflowMessage message = service.communicateWorkflowInstance(1004L, 1, null,
                List.of(500L), "沟通正文", "[]", 400L, "user400", "user400");
        assertEquals(400L, message.getSenderUserId());
        assertEquals(900L, message.getRootMessageId());
        verify(messageMapper).insertWorkflowMessageRecipients(any());
        verify(taskMapper, never()).updateWorkflowTask(any());
        verify(instanceMapper, never()).updateWorkflowInstance(any());
    }

    @Test
    void revokedOrMixedInvalidRecipientsBlockAllWritesEvenAfterSuccessfulPrecheck()
    {
        grantRoleView(400L);
        grantRoleView(500L);
        activeUser(600L);
        SysWorkflowInstance instance = createRcaRunningInstance(1004L);
        when(instanceMapper.selectWorkflowInstanceById(1004L)).thenReturn(instance);
        when(instanceMapper.selectWorkflowInstanceByIdForUpdate(1004L)).thenReturn(instance);
        assertTrue(service.validateWorkflowCommunicationRecipients(1004L, List.of(500L), 400L)
                .getJSONArray("invalidUserIds").isEmpty());
        assertThrows(ServiceException.class, () -> service.communicateWorkflowInstance(1004L, 1, null,
                List.of(500L, 600L), "正文", "[]", 400L, "user400", "user400"));
        when(menuService.selectMenuPermsByUserId(500L)).thenReturn(Set.of());
        assertThrows(ServiceException.class, () -> service.communicateWorkflowInstance(1004L, 1, null,
                List.of(500L), "正文", "[]", 400L, "user400", "user400"));
        verifyNoInteractions(messageMapper, logMapper);
    }

    @Test
    void directSendCannotBypassNodeStatusConfigurationOrSenderViewPermission()
    {
        grantRoleView(400L);
        grantRoleView(500L);
        SysWorkflowInstance instance = createRcaRunningInstance(1004L);
        when(instanceMapper.selectWorkflowInstanceByIdForUpdate(1004L)).thenReturn(instance);
        assertThrows(ServiceException.class, () -> service.communicateWorkflowInstance(1004L, 0, null,
                List.of(500L), "正文", "[]", 400L, "user400", "user400"));
        instance.setInstanceStatus(WorkflowInstanceStatus.COMPLETED.getCode());
        assertThrows(ServiceException.class, () -> service.communicateWorkflowInstance(1004L, 1, null,
                List.of(500L), "正文", "[]", 400L, "user400", "user400"));
        instance.setInstanceStatus(WorkflowInstanceStatus.RUNNING.getCode());
        instance.setConfigSnapshot(instance.getConfigSnapshot().replace(",\"communicate\"", ""));
        assertThrows(ServiceException.class, () -> service.communicateWorkflowInstance(1004L, 1, null,
                List.of(500L), "正文", "[]", 400L, "user400", "user400"));
        instance.setConfigSnapshot(createRcaRunningInstance(1004L).getConfigSnapshot());
        when(menuService.selectMenuPermsByUserId(400L)).thenReturn(Set.of());
        assertThrows(ServiceException.class, () -> service.communicateWorkflowInstance(1004L, 1, null,
                List.of(500L), "正文", "[]", 400L, "user400", "user400"));
        verifyNoInteractions(messageMapper, logMapper);
    }

    @Test
    void historyIsAvailableToOrdinaryViewersAndRejectsUsersWithoutMenuView()
    {
        grantRoleView(400L);
        activeUser(600L);
        when(instanceMapper.selectWorkflowInstanceById(1004L)).thenReturn(createRcaRunningInstance(1004L));
        service.selectWorkflowMessagesByInstanceId(1004L, 400L);
        verify(messageMapper).selectWorkflowMessagesByInstanceId(1004L, 400L);
        assertThrows(ServiceException.class, () -> service.selectWorkflowMessagesByInstanceId(1004L, 600L));
        verify(messageMapper, never()).selectWorkflowMessagesByInstanceId(1004L, 600L);
    }

    @Test
    void actualDynamicSnapshotPrecheckNeverCallsWorkflowPublishOrAssigneeQueries()
    {
        grantRoleView(400L);
        activeUser(500L);
        ISysWorkflowInstanceService workflowQueries = mock(ISysWorkflowInstanceService.class);
        SysWorkflowConfigMapper configs = mock(SysWorkflowConfigMapper.class);
        SysWorkflowConfigSnapshotMapper snapshots = mock(SysWorkflowConfigSnapshotMapper.class);
        when(taskMapper.selectWorkflowParticipantFormKeys(500L, 0, 2)).thenReturn(List.of(3));
        IWorkflowDynamicPermissionService readOnlyDynamic = new WorkflowDynamicPermissionServiceImpl(
                workflowQueries, menuService, configs, snapshots, messageMapper, taskMapper);
        StaticListableBeanFactory beans = new StaticListableBeanFactory();
        beans.addBean("dynamicPermissions", readOnlyDynamic);
        ReflectionTestUtils.setField(service, "dynamicPermissionService",
                beans.getBeanProvider(IWorkflowDynamicPermissionService.class));
        when(instanceMapper.selectWorkflowInstanceById(1004L)).thenReturn(createRcaRunningInstance(1004L));
        assertTrue(service.validateWorkflowCommunicationRecipients(1004L, List.of(500L), 400L)
                .getJSONArray("invalidUserIds").isEmpty());
        verifyNoInteractions(workflowQueries, logMapper);
        verify(messageMapper, never()).insertWorkflowMessage(any());
    }
}
