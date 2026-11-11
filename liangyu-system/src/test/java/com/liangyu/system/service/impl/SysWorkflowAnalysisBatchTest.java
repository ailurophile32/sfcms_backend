package com.liangyu.system.service.impl;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

import com.liangyu.system.domain.SysWorkflowInstance;
import com.liangyu.system.domain.SysWorkflowTask;
import com.liangyu.system.enums.BusinessFormKey;
import com.liangyu.system.mapper.SysWorkflowInstanceMapper;
import com.liangyu.system.mapper.SysWorkflowTaskMapper;
import com.liangyu.system.mapper.SysUserMapper;
import com.liangyu.system.mapper.SysNotificationMapper;
import com.liangyu.system.domain.SysNotificationRule;
import com.liangyu.common.core.domain.entity.SysUser;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import org.junit.jupiter.api.Test;

/** 使用真实通用任务服务验证批次过滤与真实办理人保护。 */
class SysWorkflowAnalysisBatchTest
{
    @Test
    void newBatchCreatesIndependentTaskAndReinviteOnlyReusesItsOwnSlot()
    {
        var instances = mock(SysWorkflowInstanceMapper.class);
        var mapper = mock(SysWorkflowTaskMapper.class);
        var users = mock(SysUserMapper.class);
        var notifications = mock(SysNotificationMapper.class);
        var service = new SysWorkflowInstanceServiceImpl(null, instances, null, users, null, mapper, null, notifications, null);
        var instance = new SysWorkflowInstance();
        instance.setInstanceId(10L); instance.setFormKey(BusinessFormKey.RCA.code()); instance.setInstanceStatus(0);
        instance.setCurrentNodeIndex(1); instance.setCurrentNodeRound(3); instance.setCurrentNodeCode("ANALYSIS");
        instance.setConfigSnapshot("{\"nodes\":[{}, {\"assignees\":[{\"userId\":40}]}]}");
        when(instances.selectWorkflowInstanceByIdForUpdate(10L)).thenReturn(instance);
        var handler = task(4, 40, 0, 0); handler.setRecordType(0);
        when(mapper.selectPendingWorkflowTask(10L, 3, 40L, 0, 0, 1)).thenReturn(handler);
        var history = task(1, 20, 1, 1); history.setDueTime(new Date(123));
        List<SysWorkflowTask> notices = new ArrayList<>(List.of(history));
        when(mapper.selectWorkflowTasksByRound(10L, 3, 2)).thenAnswer(call -> notices);
        when(mapper.selectWorkflowTasksByRound(10L, 3, 0)).thenReturn(List.of(handler));
        var user = new SysUser(); user.setUserId(20L); user.setNickName("分析员");
        when(users.selectWorkflowAssignees(List.of(20L))).thenReturn(List.of(user));
        var rule = new SysNotificationRule(); rule.setEnabledFlag(1); rule.setAdvanceDays(7);
        when(notifications.selectRuleByCode("RCA_ANALYSIS_FILL_TIMEOUT")).thenReturn(rule);
        when(mapper.insertWorkflowTasks(any())).thenAnswer(call -> { notices.addAll(call.getArgument(0)); return 1; });
        service.appendRcaAnalysisBatchNotices(10L, 1, List.of(20L), 2, 40L, "handler");
        assertEquals(2, notices.size());
        var active = notices.get(1);
        assertEquals(2L, active.getRcaAnalysisBatchId()); assertEquals(0, active.getTaskStatus());
        assertNotNull(active.getDueTime());
        Date firstDue = active.getDueTime();
        service.appendRcaAnalysisBatchNotices(10L, 1, List.of(20L), 2, 40L, "handler");
        verify(mapper, times(1)).insertWorkflowTasks(any());
        active.setTaskStatus(3); active.setOperateTime(new Date()); rule.setAdvanceDays(14);
        service.appendRcaAnalysisBatchNotices(10L, 1, List.of(20L), 2, 40L, "handler");
        verify(mapper).reactivateWorkflowTask(active);
        verify(mapper, never()).reactivateWorkflowTask(history);
        assertEquals(0, active.getTaskStatus()); assertNull(active.getOperateTime());
        assertTrue(active.getDueTime().after(firstDue));
        assertEquals(1, history.getTaskStatus()); assertEquals(new Date(123), history.getDueTime());
        assertEquals(0, handler.getTaskStatus());
    }

    @Test
    void finishingAndWithdrawingNeverTouchOlderBatchOrRealHandler()
    {
        var instances = mock(SysWorkflowInstanceMapper.class);
        var mapper = mock(SysWorkflowTaskMapper.class);
        var service = new SysWorkflowInstanceServiceImpl(null, instances, null, null, null, mapper, null, null, null);
        var instance = new SysWorkflowInstance();
        instance.setInstanceId(10L); instance.setFormKey(BusinessFormKey.RCA.code()); instance.setInstanceStatus(0);
        instance.setCurrentNodeIndex(1); instance.setCurrentNodeRound(3); instance.setCurrentNodeCode("ANALYSIS");
        instance.setConfigSnapshot("{\"nodes\":[{}, {\"assignees\":[{\"userId\":40}]}]}");
        when(instances.selectWorkflowInstanceByIdForUpdate(10L)).thenReturn(instance);
        var history = task(1, 20, 1, 1);
        var active = task(2, 20, 2, 0);
        var doneInActive = task(3, 21, 2, 1);
        var handler = task(4, 40, 2, 0); handler.setRecordType(0);
        when(mapper.selectWorkflowTasksByRound(10L, 3, 2)).thenReturn(List.of(history, active, doneInActive));
        when(mapper.selectWorkflowTasksByRound(10L, 3, 0)).thenReturn(List.of(handler));
        when(mapper.updateWorkflowTask(any())).thenReturn(1);
        assertEquals(1, service.updateRcaAnalysisBatchTasks(10L, 1, 2, List.of(20L, 40L), false, "handler"));
        assertEquals(1, active.getTaskStatus());
        assertEquals(1, history.getTaskStatus());
        assertEquals(0, handler.getTaskStatus());
        assertEquals(2, service.updateRcaAnalysisBatchTasks(10L, 1, 2, List.of(20L, 21L, 40L), true, "handler"));
        assertEquals(3, active.getTaskStatus()); assertEquals(3, doneInActive.getTaskStatus());
        assertEquals(1, history.getTaskStatus()); assertEquals(0, handler.getTaskStatus());
        verify(mapper, never()).updateWorkflowTask(history);
        verify(mapper, never()).updateWorkflowTask(handler);
    }

    private SysWorkflowTask task(long id, long user, long batch, int status)
    {
        var task = new SysWorkflowTask(); task.setTaskId(id); task.setInstanceId(10L); task.setNodeRound(3);
        task.setRecordType(2); task.setAssigneeUserId(user); task.setRcaAnalysisBatchId(batch);
        task.setTaskStatus(status); task.setActionCode("analysisFill"); task.setNodeCode("ANALYSIS"); return task;
    }
}
