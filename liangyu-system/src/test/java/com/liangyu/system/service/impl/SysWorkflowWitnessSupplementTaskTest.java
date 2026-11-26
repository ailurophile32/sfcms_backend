package com.liangyu.system.service.impl;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

import com.alibaba.fastjson2.JSON;
import com.alibaba.fastjson2.JSONArray;
import com.alibaba.fastjson2.JSONObject;
import com.liangyu.common.core.domain.entity.SysUser;
import com.liangyu.common.exception.ServiceException;
import com.liangyu.system.domain.SysWorkflowInstance;
import com.liangyu.system.domain.SysWorkflowLog;
import com.liangyu.system.domain.SysWorkflowTask;
import com.liangyu.system.enums.WorkflowCcTiming;
import com.liangyu.system.enums.WorkflowLogEventType;
import com.liangyu.system.enums.WorkflowLogResultType;
import com.liangyu.system.mapper.*;
import com.liangyu.system.utils.WitnessNoticeSupplementSupport;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.test.util.ReflectionTestUtils;

/** 真实流程入口验证可选协作待办的进入、通过、反向流转和权限隔离。 */
class SysWorkflowWitnessSupplementTaskTest
{
    private SysWorkflowInstanceServiceImpl service;
    private SysWorkflowInstance instance;
    private SysWorkflowTaskMapper mapper;
    private SysWorkflowLogMapper logs;
    private final List<SysWorkflowTask> tasks = new ArrayList<>();

    @BeforeEach
    void setup()
    {
        var instances = mock(SysWorkflowInstanceMapper.class);
        var users = mock(SysUserMapper.class);
        mapper = mock(SysWorkflowTaskMapper.class);
        logs = mock(SysWorkflowLogMapper.class);
        service = new SysWorkflowInstanceServiceImpl(null, instances, null, users, null, mapper, logs,
                mock(SysNotificationMapper.class), mock(SysWorkflowMessageMapper.class));
        instance = new SysWorkflowInstance();
        instance.setInstanceId(10L); instance.setBusinessId(20L); instance.setFormKey(4);
        instance.setInstanceStatus(0); instance.setCurrentNodeIndex(1); instance.setCurrentNodeRound(2);
        instance.setCurrentNodeCode("CUSTOMER"); instance.setCurrentNodeName("客户出席人员安排");
        instance.setConfigSnapshot("""
                {"witnessProjectManager":{"userId":7,"userName":"经理"},"nodes":[
                 {"nodeCode":"ENTRY","name":"录入","type":0,"operatorStrategy":1,"signMode":0,
                  "sectionKeys":["notice_entry"],"actions":["submit"],"assignees":[{"userId":8}]},
                 {"nodeCode":"CUSTOMER","name":"客户出席人员安排","type":0,"operatorStrategy":1,"signMode":0,
                  "sectionKeys":["cust_attend"],"actions":["submit","reject","rollback","withdraw"],
                  "rollbackRule":{"enabled":true,"targetNodeCodes":["ENTRY"],"resubmitMode":"sequential"},
                  "assignees":[{"userId":8}]},
                 {"nodeCode":"INTERNAL","name":"内部出席人员安排","type":0,"operatorStrategy":1,"signMode":0,
                  "sectionKeys":["int_attend"],"actions":["submit"],"assignees":[{"userId":8}]}]}
                """);
        when(instances.selectWorkflowInstanceByIdForUpdate(10L)).thenReturn(instance);
        when(users.selectWorkflowAssignees(anyList())).thenAnswer(call -> ((List<Long>) call.getArgument(0)).stream()
                .map(id -> { var user = new SysUser(); user.setUserId(id); user.setUserName("user" + id); return user; }).toList());
        when(mapper.selectWorkflowTasksByRound(eq(10L), anyInt(), anyInt())).thenAnswer(call -> tasks.stream()
                .filter(t -> Objects.equals(t.getNodeRound(), call.getArgument(1))
                        && Objects.equals(t.getRecordType(), call.getArgument(2))).toList());
        when(mapper.selectPendingWorkflowTask(eq(10L), anyInt(), anyLong(), eq(0), eq(0), eq(1))).thenAnswer(call -> tasks.stream()
                .filter(t -> Objects.equals(t.getNodeRound(), call.getArgument(1)) && Objects.equals(t.getAssigneeUserId(), call.getArgument(2))
                        && t.getRecordType() == 0 && t.getTaskStatus() == 0).findFirst().orElse(null));
        when(mapper.selectPendingWorkflowTasks(eq(10L), anyInt(), eq(0), eq(0))).thenAnswer(call -> tasks.stream()
                .filter(t -> Objects.equals(t.getNodeRound(), call.getArgument(1)) && t.getRecordType() == 0 && t.getTaskStatus() == 0).toList());
        when(mapper.insertWorkflowTasks(anyList())).thenAnswer(call -> {
            List<SysWorkflowTask> added = call.getArgument(0);
            for (var task : added) { task.setTaskId((long) tasks.size() + 1); tasks.add(task); }
            return added.size();
        });
        when(mapper.updateWorkflowTask(any())).thenReturn(1);
        when(mapper.cancelPendingWorkflowNotices(eq(10L), anyInt(), anyInt(), eq(0), anyString(), anyString(), eq(2), anyBoolean()))
                .thenAnswer(call -> {
                    int count = 0;
                    for (var task : tasks)
                        if (task.getRecordType() == 2 && task.getTaskStatus() == 0 && Objects.equals(task.getNodeRound(), call.getArgument(1)))
                        { task.setTaskStatus(call.getArgument(2)); count++; }
                    return count;
                });
        tasks.add(handler(8));
    }

    private SysWorkflowTask handler(long user)
    {
        var task = new SysWorkflowTask(); task.setTaskId((long) tasks.size() + 1); task.setInstanceId(10L);
        task.setNodeRound(2); task.setNodeIndex(1); task.setNodeCode("CUSTOMER"); task.setNodeName("客户出席人员安排");
        task.setRecordType(0); task.setAssigneeUserId(user); task.setTaskStatus(0); task.setDelFlag("0"); return task;
    }

    private void enter()
    {
        JSONObject node = JSON.parseObject(instance.getConfigSnapshot()).getJSONArray("nodes").getJSONObject(1);
        ReflectionTestUtils.invokeMethod(service, "createCcNotificationTasks", instance, node, 1,
                instance.getCurrentNodeRound(), WorkflowCcTiming.NODE_ENTERED);
    }

    private SysWorkflowTask supplement() { return tasks.stream().filter(t -> t.getRecordType() == 2).findFirst().orElseThrow(); }

    @Test
    void enteringCreatesImmediateOptionalTodoWithoutCcAndRetriesAreIdempotent()
    {
        enter(); enter();
        assertEquals(2, tasks.size());
        var todo = supplement();
        assertEquals(7L, todo.getAssigneeUserId()); assertEquals(2, todo.getRecordType());
        assertEquals(WitnessNoticeSupplementSupport.TASK_ACTION, todo.getActionCode());
        assertEquals(1, todo.getNoticeEnabled()); assertEquals(1, todo.getNotifyStatus());
        assertNull(todo.getDueTime());
        assertThrows(ServiceException.class, () -> service.advanceWorkflowInstance(10L, 1, "submit", 7L, "manager", "", "manager"));
        assertEquals(1, instance.getCurrentNodeIndex()); assertEquals(0, todo.getTaskStatus());
    }

    @Test
    void nodePassCompletesUntouchedSupplementTodoAndDoesNotRequireOpinionOrFiles()
    {
        enter();
        service.advanceWorkflowInstance(10L, 1, "submit", 8L, "handler", "", "handler");
        assertEquals(2, instance.getCurrentNodeIndex()); assertEquals(1, supplement().getTaskStatus());
        assertEquals(WitnessNoticeSupplementSupport.TASK_ACTION, supplement().getActionCode());
    }

    @Test
    void unfinishedAllSignKeepsSupplementPending()
    {
        instance.setConfigSnapshot(instance.getConfigSnapshot().replace("\"signMode\":0", "\"signMode\":1"));
        tasks.add(handler(9)); enter();
        service.advanceWorkflowInstance(10L, 1, "submit", 8L, "handler", "", "handler");
        assertEquals(1, instance.getCurrentNodeIndex()); assertEquals(0, supplement().getTaskStatus());
        service.advanceWorkflowInstance(10L, 1, "submit", 9L, "other", "", "other");
        assertEquals(2, instance.getCurrentNodeIndex()); assertEquals(1, supplement().getTaskStatus());
    }

    @ParameterizedTest
    @ValueSource(strings = {"reject", "rollback", "withdraw"})
    void reverseFlowCancelsSupplementAndReentryCreatesNewRound(String action)
    {
        enter();
        if ("withdraw".equals(action))
        {
            var log = new SysWorkflowLog(); log.setLogId(1L); log.setNodeIndex(0); log.setNodeRound(1); log.setOperatorUserId(8L);
            log.setEventType(WorkflowLogEventType.SUBMIT.getCode()); log.setResultType(WorkflowLogResultType.ADVANCED.getCode());
            when(logs.selectWorkflowLogsByInstanceId(10L)).thenReturn(List.of(log));
            service.withdrawWorkflowInstance(10L, 8L, "handler", "handler");
        }
        else if ("reject".equals(action)) service.rollbackWorkflowInstance(10L, 1, 0, action, 8L, "handler", "退回测试", "handler");
        else service.rollbackWorkflowInstance(10L, 1, "ENTRY", 8L, "handler", "回退测试", "handler");
        assertEquals(3, supplement().getTaskStatus()); assertEquals(0, instance.getCurrentNodeIndex());
        instance.setCurrentNodeIndex(1); instance.setCurrentNodeCode("CUSTOMER"); instance.setCurrentNodeRound(4);
        enter(); enter();
        assertEquals(2, tasks.stream().filter(t -> t.getRecordType() == 2).count());
        assertEquals(1, tasks.stream().filter(t -> t.getRecordType() == 2 && t.getTaskStatus() == 0).count());
    }

    @Test
    void nodeOneReselectionChangesSupplementButPreservesFrozenNodesAndRejectsOtherNodes()
    {
        assertThrows(ServiceException.class, () -> service.rememberWitnessProjectManager(10L, 9L, "新经理", 8L, "handler"));
        instance.setCurrentNodeIndex(0); instance.setCurrentNodeCode("ENTRY");
        SysWorkflowTask entry = tasks.get(0); entry.setNodeIndex(0); entry.setNodeCode("ENTRY");
        JSONArray frozen = JSON.parseObject(instance.getConfigSnapshot()).getJSONArray("nodes");
        assertThrows(ServiceException.class, () -> service.rememberWitnessProjectManager(10L, 9L, "新经理", 99L, "outsider"));
        service.rememberWitnessProjectManager(10L, 9L, "新经理", 8L, "handler");
        assertEquals(9L, WitnessNoticeSupplementSupport.projectManagerUserId(instance));
        assertEquals(frozen, JSON.parseObject(instance.getConfigSnapshot()).getJSONArray("nodes"));
        service.advanceWorkflowInstance(10L, 0, "submit", 8L, "handler", "", "handler");
        assertEquals(9L, supplement().getAssigneeUserId());
        assertFalse(WitnessNoticeSupplementSupport.containsUser(instance, 7L));
    }

    @Test
    void explicitClearDoesNotRestoreOldManagerAndCreatesNoSupplementTodo()
    {
        instance.setCurrentNodeIndex(0); instance.setCurrentNodeCode("ENTRY");
        tasks.get(0).setNodeIndex(0); tasks.get(0).setNodeCode("ENTRY");
        service.rememberWitnessProjectManager(10L, null, "", 8L, "handler");
        assertNull(WitnessNoticeSupplementSupport.projectManagerUserId(instance));
        service.advanceWorkflowInstance(10L, 0, "submit", 8L, "handler", "", "handler");
        assertTrue(tasks.stream().noneMatch(t -> t.getRecordType() == 2));
    }

    @Test
    void emptyListAndOtherBusinessDoNotCreateSupplementTasks()
    {
        instance.setConfigSnapshot(instance.getConfigSnapshot().replace("\"userId\":7,", "\"userId\":null,")); enter();
        assertEquals(1, tasks.size());
        instance.setConfigSnapshot(instance.getConfigSnapshot().replace("\"userId\":null,", "\"userId\":7,"));
        instance.setFormKey(6); enter(); assertEquals(1, tasks.size());
    }

    private void manualInvitation()
    {
        JSONObject snapshot = JSON.parseObject(instance.getConfigSnapshot());
        snapshot.put("witnessProjectManager", JSON.parseObject("{\"mode\":\"manual\",\"invited\":false,\"invitationVersion\":0}"));
        instance.setConfigSnapshot(snapshot.toJSONString());
    }

    @Test
    void manualEntryWaitsForExplicitInviteAndNeverAddsAHandler()
    {
        manualInvitation(); enter();
        assertEquals(1, tasks.size());
        service.updateWitnessProjectManagerInvitation(10L, 2, 0, "invite", 7L, "经理", 8L, "handler");
        assertEquals(2, tasks.size());
        assertEquals(2, supplement().getRecordType());
        assertTrue(WitnessNoticeSupplementSupport.isInvited(instance));
        assertEquals(0, tasks.get(0).getTaskStatus());
        assertThrows(ServiceException.class, () -> service.updateWitnessProjectManagerInvitation(10L, 2, 0, "invite", 7L, "经理", 8L, "handler"));
        assertEquals(2, tasks.size());
    }

    @Test
    void submitCompletesOnlyOwnedFillTaskAndRepeatedSubmissionKeepsDone()
    {
        manualInvitation();
        service.updateWitnessProjectManagerInvitation(10L, 2, 0, "invite", 8L, "兼任经理", 8L, "handler");
        service.updateWitnessProjectManagerInvitation(10L, 2, 1, "submit", null, null, 8L, "handler");
        assertEquals(1, supplement().getTaskStatus()); assertNotNull(supplement().getOperateTime());
        var time = supplement().getOperateTime();
        service.updateWitnessProjectManagerInvitation(10L, 2, 1, "submit", null, null, 8L, "handler");
        assertEquals(time, supplement().getOperateTime());
        assertEquals(0, tasks.get(0).getTaskStatus());
        assertEquals(1, instance.getCurrentNodeIndex());
        verify(mapper, times(1)).updateWorkflowTask(supplement());
    }

    @Test
    void withdrawalRevokesDoneTaskAndReinvitationReusesItsUniqueSlot()
    {
        manualInvitation();
        service.updateWitnessProjectManagerInvitation(10L, 2, 0, "invite", 7L, "经理", 8L, "handler");
        service.updateWitnessProjectManagerInvitation(10L, 2, 1, "submit", null, null, 7L, "manager");
        service.updateWitnessProjectManagerInvitation(10L, 2, 1, "withdraw", null, null, 8L, "handler");
        assertEquals(3, supplement().getTaskStatus());
        assertFalse(WitnessNoticeSupplementSupport.containsUser(instance, 7L));
        assertThrows(ServiceException.class, () -> service.updateWitnessProjectManagerInvitation(10L, 2, 1, "submit", null, null, 7L, "manager"));
        service.updateWitnessProjectManagerInvitation(10L, 2, 2, "invite", 7L, "经理", 8L, "handler");
        assertEquals(2, tasks.size()); assertEquals(0, supplement().getTaskStatus());
        assertNull(supplement().getOperateTime()); assertNull(supplement().getReadTime());
        verify(mapper).reactivateWorkflowTask(supplement());
        assertEquals(0, tasks.get(0).getTaskStatus());
    }

    @Test
    void newRoundAndNonHandlerCannotReuseOrWithdrawInvitation()
    {
        manualInvitation();
        assertThrows(ServiceException.class, () -> service.updateWitnessProjectManagerInvitation(10L, 2, 0, "invite", 7L, "经理", 7L, "manager"));
        service.updateWitnessProjectManagerInvitation(10L, 2, 0, "invite", 7L, "经理", 8L, "handler");
        assertThrows(ServiceException.class, () -> service.updateWitnessProjectManagerInvitation(10L, 2, 1, "withdraw", null, null, 7L, "manager"));
        instance.setCurrentNodeRound(3);
        assertFalse(WitnessNoticeSupplementSupport.isInvited(instance));
        assertThrows(ServiceException.class, () -> service.updateWitnessProjectManagerInvitation(10L, 2, 1, "submit", null, null, 7L, "manager"));
    }

    @Test
    void mainSubmissionFinishesOutstandingManualTaskWithoutBlocking()
    {
        manualInvitation();
        service.updateWitnessProjectManagerInvitation(10L, 2, 0, "invite", 7L, "经理", 8L, "handler");
        service.advanceWorkflowInstance(10L, 1, "submit", 8L, "handler", "", "handler");
        assertEquals(1, supplement().getTaskStatus()); assertNotNull(supplement().getOperateTime());
    }

    @Test
    void bulkInvitationUsesCompleteLockedSnapshotAndFlushesOnlyCollaborationTasks()
    {
        manualInvitation();
        var second = JSON.parseObject(JSON.toJSONString(instance), SysWorkflowInstance.class);
        second.setInstanceId(11L); second.setBusinessId(21L);
        var secondHandler = handler(8); secondHandler.setInstanceId(11L); tasks.add(secondHandler);
        var instanceMapper = (SysWorkflowInstanceMapper) ReflectionTestUtils.getField(service, "workflowInstanceMapper");
        var transition = mock(SysWorkflowTransitionMapper.class);
        ReflectionTestUtils.setField(service, "workflowTransitionMapper", transition);
        when(instanceMapper.selectWorkflowInstancesByIdsForUpdate(List.of(10L, 11L))).thenReturn(List.of(instance, second));
        when(mapper.selectWorkflowTasksByInstanceIdsForUpdate(List.of(10L, 11L))).thenReturn(new ArrayList<>(tasks));
        when(transition.applyChanges(anyList(), anyList(), anyList(), anyList())).thenAnswer(call -> {
            List<SysWorkflowTask> changed = call.getArgument(0);
            List<SysWorkflowInstance> changedInstances = call.getArgument(1);
            List<SysWorkflowTask> inserted = call.getArgument(2);
            assertTrue(changed.isEmpty()); assertEquals(2, changedInstances.size()); assertEquals(2, inserted.size());
            assertTrue(inserted.stream().allMatch(task -> task.getRecordType() == 2
                    && WitnessNoticeSupplementSupport.TASK_ACTION.equals(task.getActionCode())));
            return 1;
        });
        boolean previous = org.springframework.transaction.support.TransactionSynchronizationManager.isActualTransactionActive();
        org.springframework.transaction.support.TransactionSynchronizationManager.setActualTransactionActive(true);
        try
        {
            com.liangyu.system.utils.WitnessNoticeBatchContext.run(() -> service.withWorkflowWriteBatch(List.of(10L, 11L), 8L, () -> {
                service.updateWitnessProjectManagerInvitation(10L, 2, 0, "invite", 7L, "经理", 8L, "handler");
                service.updateWitnessProjectManagerInvitation(11L, 2, 0, "invite", 7L, "经理", 8L, "handler");
                assertTrue(tasks.stream().allMatch(task -> task.getRecordType() == 0 && task.getTaskStatus() == 0));
                return null;
            }));
        }
        finally { org.springframework.transaction.support.TransactionSynchronizationManager.setActualTransactionActive(previous); }
        verify(transition).applyChanges(anyList(), anyList(), anyList(), anyList());
        verify(mapper, never()).insertWorkflowTasks(anyList());
    }
}
