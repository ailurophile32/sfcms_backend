package com.liangyu.system.service.impl;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.clearInvocations;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.spy;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.alibaba.fastjson2.JSONArray;
import com.alibaba.fastjson2.JSONObject;
import com.github.pagehelper.Page;
import com.liangyu.system.domain.SfInternalWitnessPlan;
import com.liangyu.system.domain.SysWorkflowInstance;
import com.liangyu.system.domain.SysWorkflowLog;
import com.liangyu.system.domain.SysWorkflowTask;
import com.liangyu.system.enums.BusinessFormKey;
import com.liangyu.system.enums.SfInternalWitnessPlanStatus;
import com.liangyu.system.enums.WorkflowInstanceStatus;
import com.liangyu.system.enums.WorkflowLogEventType;
import com.liangyu.system.enums.WorkflowLogResultType;
import com.liangyu.system.mapper.SysDeptMapper;
import com.liangyu.system.mapper.SfInternalWitnessPlanMapper;
import com.liangyu.system.mapper.SfWitnessNoticeMapper;
import com.liangyu.system.mapper.SysNotificationMapper;
import com.liangyu.system.mapper.SysUserMapper;
import com.liangyu.system.mapper.SysWorkflowConfigMapper;
import com.liangyu.system.mapper.SysWorkflowConfigSnapshotMapper;
import com.liangyu.system.mapper.SysWorkflowInstanceMapper;
import com.liangyu.system.mapper.SysWorkflowLogMapper;
import com.liangyu.system.mapper.SysWorkflowMessageMapper;
import com.liangyu.system.mapper.SysWorkflowTaskMapper;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

/** 使用真实流程判权验证列表批量读取，不以固定布尔值替身掩盖权限变化。 */
class SfInternalWitnessPlanListPermissionsTest
{
    private static final Long USER = 7L;
    private final SysWorkflowInstanceMapper instances = mock(SysWorkflowInstanceMapper.class);
    private final SysWorkflowTaskMapper tasks = mock(SysWorkflowTaskMapper.class);
    private final SysWorkflowLogMapper logs = mock(SysWorkflowLogMapper.class);
    private final SfInternalWitnessPlanMapper plans = mock(SfInternalWitnessPlanMapper.class);
    private SysWorkflowInstanceServiceImpl workflow;
    private SfInternalWitnessPlanServiceImpl service;

    @BeforeEach
    void setUp()
    {
        workflow = spy(new SysWorkflowInstanceServiceImpl(mock(SysWorkflowConfigMapper.class), instances,
                mock(SysWorkflowConfigSnapshotMapper.class), mock(SysUserMapper.class), mock(SysDeptMapper.class),
                tasks, logs, mock(SysNotificationMapper.class), mock(SysWorkflowMessageMapper.class)));
        service = new SfInternalWitnessPlanServiceImpl();
        ReflectionTestUtils.setField(service, "workflowInstanceService", workflow);
        ReflectionTestUtils.setField(service, "internalWitnessPlanMapper", plans);
        ReflectionTestUtils.setField(service, "witnessNoticeMapper", mock(SfWitnessNoticeMapper.class));
        stubReadContext(context(List.of(), List.of()));
    }

    @Test
    void preservesRealPermissionsAndPaginationWithoutPerRowReads()
    {
        SysWorkflowInstance ownPrevious = instance(101L);
        SysWorkflowInstance otherPrevious = instance(102L);
        SysWorkflowInstance completed = instance(103L);
        completed.setInstanceStatus(WorkflowInstanceStatus.COMPLETED.getCode());
        SysWorkflowInstance noWithdraw = instance(104L);
        noWithdraw.setConfigSnapshot(noWithdraw.getConfigSnapshot().replace("\"withdraw\"", "\"submit\""));
        List<SysWorkflowInstance> values = List.of(ownPrevious, otherPrevious, completed, noWithdraw);
        Map<Long, SysWorkflowInstance> byId = values.stream().collect(Collectors.toMap(
                SysWorkflowInstance::getInstanceId, Function.identity()));
        SysWorkflowLog nonForward = log(50L, 101L, 8L, WorkflowLogResultType.ADVANCED);
        nonForward.setEventType(WorkflowLogEventType.WITHDRAW.getCode());
        List<SysWorkflowLog> history = List.of(nonForward, log(30L, 101L, 8L, WorkflowLogResultType.HANDLED),
                log(20L, 101L, USER, WorkflowLogResultType.ADVANCED),
                log(10L, 101L, 8L, WorkflowLogResultType.ADVANCED),
                log(40L, 102L, 8L, WorkflowLogResultType.ADVANCED));
        when(instances.selectWorkflowInstanceById(any())).thenAnswer(call -> byId.get(call.getArgument(0)));
        when(logs.selectWorkflowLogsByInstanceId(any())).thenAnswer(call -> history.stream()
                .filter(log -> log.getInstanceId().equals(call.getArgument(0))).toList());
        when(instances.selectWorkflowInstancesByIds(anyList())).thenReturn(values);
        when(tasks.selectUserPendingTasksByInstanceIds(anyList(), eq(USER), eq(0), eq(0), eq(1)))
                .thenReturn(List.of(pending(102L)));
        stubReadContext(context(values, List.of(pending(102L)), history));
        doReturn(true).when(workflow).isFirstNodeAssignee(BusinessFormKey.INTERNAL_WITNESS_PLAN.code(), USER);

        Page<SfInternalWitnessPlan> page = page(plan(1L, 101L), plan(2L, 102L), plan(3L, 103L),
                plan(4L, 104L), plan(5L, null), plan(6L, 106L), plan(7L, 101L));
        page.get(2).setPlanStatus(SfInternalWitnessPlanStatus.MANUALLY_CLOSED.getCode());
        page.setTotal(137L);
        List<Boolean> previousWithdraw = page.stream().map(row -> row.getWorkflowInstanceId() != null
                && workflow.canWithdrawWorkflowInstance(row.getWorkflowInstanceId(), USER)).toList();
        clearInvocations(instances, tasks, logs);
        when(plans.selectInternalWitnessPlanList(any())).thenReturn(page);

        assertSame(page, service.selectInternalWitnessPlanList(new SfInternalWitnessPlan(), USER));
        assertEquals(137L, page.getTotal());
        assertEquals(List.of(false, true, false, false, true, false, false),
                page.stream().map(SfInternalWitnessPlan::getCanOperate).toList());
        assertEquals(previousWithdraw, page.stream().map(SfInternalWitnessPlan::getCanWithdraw).toList());
        assertEquals(List.of(true, false, false, false, false, false, true), previousWithdraw);
        var order = inOrder(plans);
        order.verify(plans).selectInternalWitnessPlanList(any());
        order.verify(plans).selectListReadContext(any(), any(), any(), anyList(), anyList(),
                eq(List.of(1L, 2L, 3L, 4L, 5L, 6L, 7L)), eq(List.of(101L, 102L, 103L, 104L, 106L)), any(), any(), eq(USER));
        verify(instances, never()).selectWorkflowReadContext(anyList());
        verify(instances, never()).selectWorkflowInstanceById(any());
        verify(instances, never()).selectWorkflowInstancesByIds(anyList());
        verify(logs, never()).selectWorkflowLogsByInstanceId(any());
        verifyNoInteractions(tasks);
        assertSnapshotCleared();
    }

    @Test
    void readsChangedWorkflowFactsAgainOnTheNextRequest()
    {
        SysWorkflowInstance instance = instance(101L);
        when(instances.selectWorkflowInstancesByIds(anyList())).thenReturn(List.of(instance));
        stubReadContext(
                context(List.of(instance), List.of(log(1L, 101L, USER, WorkflowLogResultType.ADVANCED))),
                context(List.of(instance), List.of(log(2L, 101L, 8L, WorkflowLogResultType.ADVANCED))));
        SfInternalWitnessPlan row = plan(1L, 101L);
        when(plans.selectInternalWitnessPlanList(any())).thenReturn(page(row));

        service.selectInternalWitnessPlanList(new SfInternalWitnessPlan(), USER);
        assertTrue(row.getCanWithdraw());
        assertSnapshotCleared();
        service.selectInternalWitnessPlanList(new SfInternalWitnessPlan(), USER);
        assertFalse(row.getCanWithdraw());
        verify(plans, times(2)).selectListReadContext(any(), any(), any(), anyList(), anyList(),
                eq(List.of(1L)), eq(List.of(101L)), any(), any(), eq(USER));
        assertSnapshotCleared();
    }

    @Test
    void clearsRequestFactsWhenRowEnrichmentFails()
    {
        SysWorkflowInstance instance = instance(101L);
        when(instances.selectWorkflowInstancesByIds(anyList())).thenReturn(List.of(instance));
        stubReadContext(context(List.of(instance), List.of()));
        SfInternalWitnessPlan broken = new SfInternalWitnessPlan()
        {
            @Override
            public void setCanWithdraw(Boolean value) { throw new IllegalStateException("row failure"); }
        };
        broken.setWorkflowInstanceId(101L);
        broken.setPlanStatus(SfInternalWitnessPlanStatus.NOTICE_READY.getCode());
        when(plans.selectInternalWitnessPlanList(any())).thenReturn(page(broken));

        assertThrows(IllegalStateException.class,
                () -> service.selectInternalWitnessPlanList(new SfInternalWitnessPlan(), USER));
        assertSnapshotCleared();
    }

    @Test
    void emptyPageAndMissingUserDoNotAddWorkflowQueries()
    {
        Page<SfInternalWitnessPlan> empty = page();
        when(plans.selectInternalWitnessPlanList(any())).thenReturn(empty);
        assertSame(empty, service.selectInternalWitnessPlanList(new SfInternalWitnessPlan(), USER));
        SfInternalWitnessPlan row = plan(1L, 101L);
        when(plans.selectInternalWitnessPlanList(any())).thenReturn(page(row));
        service.selectInternalWitnessPlanList(new SfInternalWitnessPlan(), null);
        assertFalse(row.getCanOperate());
        assertFalse(row.getCanWithdraw());
        verifyNoInteractions(instances, tasks, logs);
        assertSnapshotCleared();
    }

    @Test
    void anotherUsersPartialListViewDoesNotReplaceRealPendingTasks()
    {
        when(instances.selectWorkflowInstancesByIds(anyList())).thenReturn(List.of(instance(101L)));
        when(tasks.selectUserPendingTasksByInstanceIds(anyList(), eq(USER), eq(0), eq(0), eq(1)))
                .thenReturn(List.of(pending(101L)));
        when(tasks.selectUserPendingTasksByInstanceIds(anyList(), eq(8L), eq(0), eq(0), eq(1)))
                .thenReturn(List.of());
        SfInternalWitnessPlan own = plan(1L, 101L);
        SfInternalWitnessPlan other = plan(2L, 101L);
        workflow.fillWorkflowListPermissions(BusinessFormKey.INTERNAL_WITNESS_PLAN.code(), List.of(own), USER,
                SfInternalWitnessPlan::getWorkflowInstanceId, row -> false, (row, allowed) -> {
                    row.setCanOperate(allowed);
                    workflow.fillWorkflowListPermissions(BusinessFormKey.INTERNAL_WITNESS_PLAN.code(), List.of(other), 8L,
                            SfInternalWitnessPlan::getWorkflowInstanceId, item -> false, SfInternalWitnessPlan::setCanOperate);
                });
        assertTrue(own.getCanOperate());
        assertFalse(other.getCanOperate());
        verify(tasks).selectUserPendingTasksByInstanceIds(List.of(101L), 8L, 0, 0, 1);
        assertSnapshotCleared();
    }

    @Test
    void draftStartFactsRemainFreshAndCannotAuthorizeAnotherUserOrForm()
    {
        int formKey = BusinessFormKey.INTERNAL_WITNESS_PLAN.code();
        long menuId = BusinessFormKey.INTERNAL_WITNESS_PLAN.legacyMenuId();
        var config = new com.liangyu.system.domain.SysWorkflowConfig();
        config.setConfigId(9L); config.setFormKey(formKey); config.setStatus("0");
        config.setConfigJson("{\"nodes\":[{\"type\":0,\"operatorStrategy\":0},{\"type\":2}]}");
        var published = new com.liangyu.system.domain.SysWorkflowConfigSnapshot();
        published.setConfigId(9L); published.setFormKey(formKey); published.setConfigSnapshot(config.getConfigJson());
        SysWorkflowConfigMapper configs = (SysWorkflowConfigMapper) ReflectionTestUtils.getField(workflow, "workflowConfigMapper");
        SysWorkflowConfigSnapshotMapper snapshots = (SysWorkflowConfigSnapshotMapper) ReflectionTestUtils.getField(workflow, "workflowConfigSnapshotMapper");
        SysUserMapper users = (SysUserMapper) ReflectionTestUtils.getField(workflow, "userMapper");
        when(configs.selectEnabledWorkflowConfigByFormKey(formKey, null)).thenReturn(config);
        when(snapshots.selectLatestWorkflowConfigSnapshotByFormKey(formKey)).thenReturn(published);
        when(users.hasWorkflowStartAddPermission(menuId, USER)).thenReturn(true);
        assertTrue(workflow.isFirstNodeAssignee(formKey, USER));
        clearInvocations(configs, snapshots, users);

        JSONObject facts = JSONObject.parseObject(context(List.of(), List.of()));
        JSONObject start = new JSONObject();
        start.put("formKey", formKey); start.put("userId", USER); start.put("config", config);
        start.put("snapshot", published); start.put("hasAddPermission", true); facts.put("start", start);
        SfInternalWitnessPlan draft = plan(1L, null);
        when(plans.selectInternalWitnessPlanList(any())).thenReturn(page(draft));
        stubReadContext(facts.toJSONString());
        service.selectInternalWitnessPlanList(new SfInternalWitnessPlan(), USER);
        assertTrue(draft.getCanOperate());
        verifyNoInteractions(configs, snapshots, users);
        assertSnapshotCleared();

        start.put("hasAddPermission", false);
        stubReadContext(facts.toJSONString());
        service.selectInternalWitnessPlanList(new SfInternalWitnessPlan(), USER);
        assertFalse(draft.getCanOperate());
        assertSnapshotCleared();

        start.put("hasAddPermission", true);
        assertFalse(workflow.withWorkflowReadSnapshot(List.of(), facts.toJSONString(),
                () -> workflow.isFirstNodeAssignee(formKey, 8L)));
        verify(users).hasWorkflowStartAddPermission(menuId, 8L);
        assertFalse(workflow.withWorkflowReadSnapshot(List.of(), facts.toJSONString(),
                () -> workflow.isFirstNodeAssignee(BusinessFormKey.WORK_CONTACT.code(), USER)));
        verify(configs).selectEnabledWorkflowConfigByFormKey(BusinessFormKey.WORK_CONTACT.code(), null);
        assertSnapshotCleared();
    }

    @Test
    void combinedNoticeProjectionKeepsStatusFlagsAndManualClosure()
    {
        SfInternalWitnessPlan ongoing = plan(1L, null);
        SfInternalWitnessPlan closed = plan(2L, null);
        closed.setPlanStatus(SfInternalWitnessPlanStatus.MANUALLY_CLOSED.getCode());
        SfInternalWitnessPlan removedNotices = plan(3L, null);
        removedNotices.setPlanStatus(SfInternalWitnessPlanStatus.EXECUTING.getCode());
        SfInternalWitnessPlan completed = plan(4L, null);
        JSONObject context = JSONObject.parseObject("{\"workAreas\":[],\"planProcesses\":[],\"witnessPoints\":[],"
                + "\"owners\":[],\"revisions\":[],\"notices\":["
                + "{\"planId\":1,\"planStatus\":3,\"latestNoticeId\":11,\"latestNoticeNo\":\"N11\",\"hasNoticeHistory\":true,\"hasOngoingNotice\":true},"
                + "{\"planId\":2,\"planStatus\":3,\"hasNoticeHistory\":true,\"hasOngoingNotice\":true},"
                + "{\"planId\":4,\"planStatus\":5,\"hasNoticeHistory\":true,\"hasOngoingNotice\":false}]}");
        when(plans.selectListReadContext(any(), any(), any(), anyList(), anyList(), anyList(), anyList(), any(), any(), any()))
                .thenReturn(context.toJSONString());
        when(plans.selectInternalWitnessPlanList(any())).thenReturn(page(ongoing, closed, removedNotices, completed));

        service.selectInternalWitnessPlanList(new SfInternalWitnessPlan(), null);

        assertEquals(3, ongoing.getPlanStatus());
        assertEquals(SfInternalWitnessPlanStatus.WAIT_EXECUTION.getLabel(), ongoing.getPlanStatusLabel());
        assertEquals(11L, ongoing.getLatestNoticeId());
        assertEquals("N11", ongoing.getLatestNoticeNo());
        assertTrue(ongoing.getHasNoticeHistory());
        assertTrue(ongoing.getHasOngoingNotice());
        assertEquals(SfInternalWitnessPlanStatus.MANUALLY_CLOSED.getCode(), closed.getPlanStatus());
        assertEquals(SfInternalWitnessPlanStatus.NOTICE_READY.getCode(), removedNotices.getPlanStatus());
        assertFalse(removedNotices.getHasNoticeHistory());
        assertFalse(removedNotices.getHasOngoingNotice());
        assertEquals(SfInternalWitnessPlanStatus.NOTICE_COMPLETED.getCode(), completed.getPlanStatus());
        assertTrue(completed.getHasNoticeHistory());
        assertFalse(completed.getHasOngoingNotice());
        verifyNoInteractions(instances, tasks, logs);
    }

    @Test
    void metadataInitializationDoesNotReadBusinessRecords()
    {
        clearInvocations(plans);
        service.initializeListReadMetadata();
        verifyNoInteractions(plans, instances, tasks, logs);
    }

    private void assertSnapshotCleared()
    {
        ThreadLocal<?> context = (ThreadLocal<?>) ReflectionTestUtils.getField(workflow, "workflowReadSnapshot");
        assertNull(context.get());
    }

    private void stubReadContext(String... workflowContexts)
    {
        List<String> values = java.util.Arrays.stream(workflowContexts).map(workflowContext -> {
            JSONObject context = JSONObject.parseObject("{\"workAreas\":[],\"planProcesses\":[],\"witnessPoints\":[],"
                    + "\"owners\":[],\"revisions\":[],\"notices\":[]}");
            context.put("workflow", JSONObject.parseObject(workflowContext));
            return context.toJSONString();
        }).toList();
        when(plans.selectListReadContext(any(), any(), any(), anyList(), anyList(), anyList(), anyList(), any(), any(), any()))
                .thenReturn(values.getFirst(), values.stream().skip(1).toArray(String[]::new));
    }

    private static Page<SfInternalWitnessPlan> page(SfInternalWitnessPlan... rows)
    {
        Page<SfInternalWitnessPlan> page = new Page<>(1, 20);
        page.addAll(List.of(rows));
        return page;
    }

    private static SfInternalWitnessPlan plan(Long id, Long instanceId)
    {
        SfInternalWitnessPlan row = new SfInternalWitnessPlan();
        row.setPlanId(id);
        row.setWorkflowInstanceId(instanceId);
        row.setPlanStatus(SfInternalWitnessPlanStatus.NOTICE_READY.getCode());
        return row;
    }

    private static SysWorkflowInstance instance(Long id)
    {
        SysWorkflowInstance instance = new SysWorkflowInstance();
        instance.setInstanceId(id);
        instance.setFormKey(BusinessFormKey.INTERNAL_WITNESS_PLAN.code());
        instance.setInstanceStatus(WorkflowInstanceStatus.RUNNING.getCode());
        instance.setCurrentNodeIndex(1);
        instance.setCurrentNodeRound(2);
        instance.setCurrentNodeCode("REVIEW");
        instance.setConfigSnapshot("{\"nodes\":[{\"type\":0},{\"type\":1,\"nodeCode\":\"REVIEW\",\"actions\":[\"withdraw\"]}]}");
        return instance;
    }

    private static SysWorkflowTask pending(Long id)
    {
        SysWorkflowTask task = new SysWorkflowTask();
        task.setInstanceId(id); task.setAssigneeUserId(USER); task.setNodeRound(2);
        task.setNodeIndex(1); task.setNodeCode("REVIEW"); task.setRecordType(0); task.setTaskStatus(0);
        return task;
    }

    private static SysWorkflowLog log(Long id, Long instanceId, Long user, WorkflowLogResultType result)
    {
        SysWorkflowLog log = new SysWorkflowLog();
        log.setLogId(id); log.setInstanceId(instanceId); log.setOperatorUserId(user);
        log.setNodeIndex(0); log.setNodeRound(1); log.setResultType(result.getCode());
        log.setEventType(WorkflowLogEventType.SUBMIT.getCode());
        return log;
    }

    private static String context(List<SysWorkflowInstance> instances, List<SysWorkflowLog> logs)
    {
        return context(instances, List.of(), logs);
    }

    private static String context(List<SysWorkflowInstance> instances, List<SysWorkflowTask> tasks, List<SysWorkflowLog> logs)
    {
        JSONObject context = new JSONObject();
        context.put("instances", instances); context.put("tasks", tasks);
        context.put("logs", logs); context.put("managers", new JSONArray());
        return context.toJSONString();
    }
}
