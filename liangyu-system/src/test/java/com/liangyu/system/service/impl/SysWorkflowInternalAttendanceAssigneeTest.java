package com.liangyu.system.service.impl;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

import com.alibaba.fastjson2.JSON;
import com.alibaba.fastjson2.JSONArray;
import com.alibaba.fastjson2.JSONObject;
import com.liangyu.common.core.domain.entity.SysUser;
import com.liangyu.common.exception.ServiceException;
import com.liangyu.system.domain.*;
import com.liangyu.system.mapper.*;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.test.util.ReflectionTestUtils;

/** 节点2进入节点3的基础名单、追加、预览及历史兼容回归。 */
class SysWorkflowInternalAttendanceAssigneeTest
{
    private SysWorkflowInstanceServiceImpl service;
    private SysWorkflowInstance instance;
    private SfWitnessNotice notice;
    private SfWorkAreaStaffMapper areas;
    private SysWorkflowTaskMapper tasks;
    private SysWorkflowInstanceMapper instances;
    private final List<SysWorkflowTask> records = new ArrayList<>();

    @BeforeEach void setup()
    {
        instances = mock(SysWorkflowInstanceMapper.class);
        tasks = mock(SysWorkflowTaskMapper.class);
        var users = mock(SysUserMapper.class);
        service = new SysWorkflowInstanceServiceImpl(null, instances, null, users, null, tasks,
                mock(SysWorkflowLogMapper.class), mock(SysNotificationMapper.class), mock(SysWorkflowMessageMapper.class));
        areas = mock(SfWorkAreaStaffMapper.class);
        var notices = mock(SfWitnessNoticeMapper.class);
        ReflectionTestUtils.setField(service, "workAreaStaffMapper", areas);
        ReflectionTestUtils.setField(service, "witnessBatchMapper", notices);
        notice = new SfWitnessNotice(); notice.setNoticeId(20L); notice.setWorkArea("AREA"); notice.setStage(1);
        notice.setInternalAttendJson("{\"participate\":1,\"attendees\":[{\"userId\":99}],\"qualityDefaultsApplied\":true}");
        when(notices.selectWitnessNoticeById(20L)).thenReturn(notice);
        when(areas.selectActiveQualityUsersByWorkArea("AREA")).thenReturn(List.of(person(9), person(10), person(9)));
        when(users.selectWorkflowAssignees(anyList())).thenAnswer(call -> ((List<Long>) call.getArgument(0)).stream()
                .map(id -> { var user = new SysUser(); user.setUserId(id); user.setUserName("user" + id); return user; }).toList());
        instance = new SysWorkflowInstance(); instance.setInstanceId(10L); instance.setBusinessId(20L); instance.setFormKey(4);
        instance.setInstanceStatus(0); instance.setCurrentNodeIndex(1); instance.setCurrentNodeCode("CUSTOMER"); instance.setCurrentNodeRound(2);
        instance.setConfigSnapshot("{\"nodes\":[{\"nodeCode\":\"ENTRY\",\"name\":\"录入\",\"type\":0,\"operatorStrategy\":1,\"signMode\":0},"
                + "{\"nodeCode\":\"CUSTOMER\",\"name\":\"客户出席\",\"type\":0,\"operatorStrategy\":1,\"signMode\":0,\"actions\":[\"submit\"]},"
                + "{\"nodeCode\":\"EXEC\",\"name\":\"内部出席及执行\",\"type\":0,\"operatorStrategy\":7,\"signMode\":1,\"sectionKeys\":[\"exec_entry\"],\"actions\":[\"submit\"],\"assignees\":[{\"userId\":99}]}]}");
        var nodes = nodes();
        ReflectionTestUtils.invokeMethod(service, "initializeInternalAttendanceAssignees", 4, nodes);
        snapshot(nodes);
        when(instances.selectWorkflowInstanceByIdForUpdate(10L)).thenReturn(instance);
        when(instances.updateWorkflowInstance(any())).thenReturn(1);
        when(tasks.updateWorkflowTask(any())).thenReturn(1);
        when(tasks.selectWorkflowTasksByRound(eq(10L), anyInt(), eq(0))).thenAnswer(call -> records.stream()
                .filter(t -> Objects.equals(t.getNodeRound(), call.getArgument(1)) && t.getRecordType() == 0).toList());
        when(tasks.selectPendingWorkflowTask(eq(10L), anyInt(), anyLong(), eq(0), eq(0), eq(1))).thenAnswer(call -> records.stream()
                .filter(t -> Objects.equals(t.getNodeRound(), call.getArgument(1)) && Objects.equals(t.getAssigneeUserId(), call.getArgument(2))
                        && t.getRecordType() == 0 && t.getTaskStatus() == 0).findFirst().orElse(null));
        when(tasks.selectPendingWorkflowTasks(eq(10L), anyInt(), eq(0), eq(0))).thenAnswer(call -> records.stream()
                .filter(t -> Objects.equals(t.getNodeRound(), call.getArgument(1)) && t.getRecordType() == 0 && t.getTaskStatus() == 0).toList());
        when(tasks.insertWorkflowTasks(anyList())).thenAnswer(call -> {
            List<SysWorkflowTask> added = call.getArgument(0);
            added.forEach(t -> { t.setTaskId((long) records.size() + 1); records.add(t); });
            return added.size();
        });
        addCustomerTask(8L);
    }

    private SfWorkAreaStaffUser person(long id)
    {
        var person = new SfWorkAreaStaffUser(); person.setUserId(id); person.setUserName("user" + id); person.setNickName("质控" + id); return person;
    }
    private void addCustomerTask(long user)
    {
        var task = new SysWorkflowTask(); task.setTaskId((long) records.size() + 1); task.setInstanceId(10L);
        task.setNodeRound(2); task.setNodeIndex(1); task.setNodeCode("CUSTOMER"); task.setRecordType(0);
        task.setAssigneeUserId(user); task.setTaskStatus(0); task.setDelFlag("0"); records.add(task);
    }
    private JSONArray nodes() { return JSON.parseObject(instance.getConfigSnapshot()).getJSONArray("nodes"); }
    private void snapshot(JSONArray nodes) { instance.setConfigSnapshot(new JSONObject().fluentPut("nodes", nodes).toJSONString()); }
    private List<Long> ids(JSONArray people) { return people.stream().map(p -> ((JSONObject) p).getLong("userId")).toList(); }
    private JSONObject preview()
    {
        return ReflectionTestUtils.invokeMethod(service, "previewAdvanceTarget", instance, nodes(), 1, (Integer) null);
    }

    @Test void previewIsReadOnlyAndReadsCurrentAreaInsteadOfConfiguredOrPreviouslySavedPeople()
    {
        String before = instance.getConfigSnapshot(); String attendance = notice.getInternalAttendJson();
        JSONObject preview = preview();
        assertEquals(List.of(9L, 10L), ids(preview.getJSONArray("assignees")));
        assertEquals("内部出席人员", preview.getString("assigneeSourceLabel"));
        assertFalse(preview.getBooleanValue("requireManualAssignee"));
        assertFalse(preview.containsKey("notificationAssignees"));
        assertEquals(before, instance.getConfigSnapshot()); assertEquals(attendance, notice.getInternalAttendJson());
        verifyNoInteractions(tasks, instances);
    }

    @ParameterizedTest @ValueSource(ints = {0, 1})
    void submitCreatesRealTasksWithOriginalSignModeAndKeepsAddedPeopleOutOfAttendance(int signMode)
    {
        var nodes = nodes(); nodes.getJSONObject(2).put("signMode", signMode); snapshot(nodes);
        service.advanceWorkflowInstance(10L, 1, "submit", 8L, "操作人", null, "操作人", List.of(10L, 11L));
        var target = nodes().getJSONObject(2);
        assertEquals(List.of(9L, 10L, 11L), ids(target.getJSONArray("assignees")));
        assertEquals(signMode, target.getIntValue("signMode"));
        assertEquals(List.of(9L, 10L), ids(target.getJSONArray("internalAttendanceAssignees")));
        assertEquals(List.of(9L, 10L, 11L), records.stream().filter(t -> t.getNodeIndex() == 2).map(SysWorkflowTask::getAssigneeUserId).toList());
        assertTrue(records.stream().filter(t -> t.getNodeIndex() == 2).allMatch(t -> t.getRecordType() == 0 && t.getTaskStatus() == 0 && t.getNotifyTime() != null));
        var business = new SfWitnessNoticeServiceImpl();
        ReflectionTestUtils.invokeMethod(business, "syncInternalAttendanceOnEntry", notice, instance);
        var data = JSON.parseObject(notice.getInternalAttendJson());
        assertEquals(List.of(9L, 10L), ids(data.getJSONArray("attendees")));
        assertEquals(1, data.getIntValue("participate")); assertTrue(data.getBooleanValue("qualityDefaultsApplied"));
        assertThrows(ServiceException.class, () -> service.advanceWorkflowInstance(10L, 1, "submit", 8L, "操作人", null, "操作人"));
        assertThrows(ServiceException.class, () -> service.advanceWorkflowInstance(10L, 2, "submit", 99L, "原配置人员", null, "原配置人员"));
        service.advanceWorkflowInstance(10L, 2, "submit", 9L, "质控9", null, "质控9");
        assertEquals(signMode == 1 ? 0 : 1, instance.getInstanceStatus());
    }

    @Test void reentryRefreshesBaseAndRestoresOnlyAdditionalSelections()
    {
        preview();
        service.advanceWorkflowInstance(10L, 1, "submit", 8L, "操作人", null, "操作人", List.of(11L));
        // 模拟正常退回后的节点2新轮次；旧节点3任务只保留历史。
        records.forEach(t -> t.setTaskStatus(3)); instance.setCurrentNodeIndex(1); instance.setCurrentNodeRound(2); addCustomerTask(8L);
        when(areas.selectActiveQualityUsersByWorkArea("AREA")).thenReturn(List.of(person(10), person(12)));
        var preview = preview();
        assertEquals(List.of(10L, 12L), ids(preview.getJSONArray("assignees")));
        assertEquals(List.of(11L), ids(preview.getJSONArray("selectedAssignees")));
        service.advanceWorkflowInstance(10L, 1, "submit", 8L, "操作人", null, "操作人", List.of(11L));
        assertEquals(List.of(10L, 12L, 11L), ids(nodes().getJSONObject(2).getJSONArray("assignees")));
        assertEquals(3, records.stream().filter(t -> t.getNodeIndex() == 2 && t.getTaskStatus() == 0).count());
    }

    @Test void latestConfigWinsOverPreview()
    {
        preview(); when(areas.selectActiveQualityUsersByWorkArea("AREA")).thenReturn(List.of(person(12)));
        service.advanceWorkflowInstance(10L, 1, "submit", 8L, "操作人", null, "操作人", List.of(11L));
        assertEquals(List.of(12L, 11L), ids(nodes().getJSONObject(2).getJSONArray("assignees")));
    }

    @Test void missingAreaAndEmptyConfigRejectPreviewAndSubmission()
    {
        notice.setWorkArea(null);
        assertThrows(ServiceException.class, this::preview);
        notice.setWorkArea("AREA"); when(areas.selectActiveQualityUsersByWorkArea("AREA")).thenReturn(List.of());
        assertThrows(ServiceException.class, this::preview);
        assertThrows(ServiceException.class, () -> service.advanceWorkflowInstance(10L, 1, "submit", 8L, "操作人", null, "操作人", List.of(11L)));
        verify(tasks, never()).insertWorkflowTasks(anyList());
    }

    @Test void oldInstancesSupplierAndNodeLocalEditsDoNotRefresh()
    {
        var target = nodes().getJSONObject(2); target.remove("internalAttendanceAssigneeSource");
        target.put("operatorStrategy", 1); target.put("assignees", JSONArray.of(new JSONObject().fluentPut("userId", 99L)));
        var oldNodes = nodes(); oldNodes.set(2, target); snapshot(oldNodes);
        assertEquals(List.of(99L), ids(preview().getJSONArray("assignees")));
        ReflectionTestUtils.invokeMethod(service, "initializeInternalAttendanceAssignees", 8, oldNodes);
        assertFalse(oldNodes.getJSONObject(2).containsKey("internalAttendanceAssigneeSource"));
        target.put("internalAttendanceAssigneeSource", true); instance.setCurrentNodeIndex(2);
        ReflectionTestUtils.invokeMethod(service, "prepareNodeEntryAssignees", instance, target, 2, false);
        verifyNoInteractions(areas);
    }


    @Test void invalidAdditionalUserCannotBypassExistingValidation()
    {
        var users = mock(SysUserMapper.class);
        when(users.selectWorkflowAssignees(anyList())).thenReturn(List.of());
        ReflectionTestUtils.setField(service, "userMapper", users);
        assertThrows(ServiceException.class, () -> service.advanceWorkflowInstance(10L, 1, "submit", 8L, "操作人", null, "操作人", List.of(11L)));
        verify(tasks, never()).insertWorkflowTasks(anyList());
    }

    @Test void businessSyncLeavesOldInstancesAndNodeLocalAttendanceUntouched()
    {
        var business = new SfWitnessNoticeServiceImpl();
        String before = notice.getInternalAttendJson();
        instance.setCurrentNodeIndex(2);
        var nodes = nodes(); nodes.getJSONObject(2).remove("internalAttendanceAssigneeSource"); snapshot(nodes);
        ReflectionTestUtils.invokeMethod(business, "syncInternalAttendanceOnEntry", notice, instance);
        assertEquals(before, notice.getInternalAttendJson());
        nodes.getJSONObject(2).put("internalAttendanceAssigneeSource", true); snapshot(nodes); notice.setStage(2);
        ReflectionTestUtils.invokeMethod(business, "syncInternalAttendanceOnEntry", notice, instance);
        assertEquals(before, notice.getInternalAttendJson());
    }

    @Test void customerCountersignDoesNotResolveOrCreateTargetTasksUntilLastHandler()
    {
        var nodes = nodes(); nodes.getJSONObject(1).put("signMode", 1); snapshot(nodes); addCustomerTask(7L);
        service.advanceWorkflowInstance(10L, 1, "submit", 8L, "操作人", null, "操作人", List.of());
        assertEquals(1, instance.getCurrentNodeIndex()); verifyNoInteractions(areas);
        verify(tasks, never()).insertWorkflowTasks(anyList());
    }
}
