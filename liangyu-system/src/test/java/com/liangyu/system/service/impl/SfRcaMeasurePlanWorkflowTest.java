package com.liangyu.system.service.impl;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

import com.alibaba.fastjson2.JSON;
import com.alibaba.fastjson2.JSONArray;
import com.alibaba.fastjson2.JSONObject;
import com.liangyu.common.core.domain.entity.SysDept;
import com.liangyu.common.core.domain.entity.SysUser;
import com.liangyu.common.exception.ServiceException;
import com.liangyu.system.domain.SfRcaReport;
import com.liangyu.system.domain.SysWorkflowInstance;
import com.liangyu.system.enums.SfRcaStage;
import com.liangyu.system.mapper.SfRcaReportMapper;
import com.liangyu.system.mapper.SysDeptMapper;
import com.liangyu.system.mapper.SysUserMapper;
import com.liangyu.system.service.ISysWorkflowInstanceService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.test.util.ReflectionTestUtils;

/** 七节点业务回归：真实字段合并和提交校验，流程推进由内存实例模拟。 */
@org.junit.jupiter.api.extension.ExtendWith(com.liangyu.system.utils.IntegrityTestSupport.class)
class SfRcaMeasurePlanWorkflowTest
{
    @Test
    void templateHasSevenNodesAndNeverTreatsPlanAsExecution()
    {
        Fixture f = new Fixture(SfRcaStage.MEASURE_PLAN);
        SfRcaStage.requireWorkflowNodes(f.nodes());
        assertEquals(7, f.nodes().size());
        for (SfRcaStage stage : SfRcaStage.values())
        {
            f.at(stage);
            assertEquals(stage.getCode(), (Integer) ReflectionTestUtils.invokeMethod(f.service,
                    "stageForInstance", f.instance, f.nodes()));
        }
        JSONArray old = JSON.parseArray(f.nodes().toJSONString()); old.remove(2); old.remove(2);
        assertThrows(ServiceException.class, () -> SfRcaStage.requireWorkflowNodes(old));
        JSONArray wrongType = JSON.parseArray(f.nodes().toJSONString()); wrongType.getJSONObject(3).put("type", 0);
        assertThrows(ServiceException.class, () -> SfRcaStage.requireWorkflowNodes(wrongType));
        var configService = new SysWorkflowConfigServiceImpl(null, null, null, null);
        assertDoesNotThrow(() -> ReflectionTestUtils.invokeMethod(configService, "validateRcaNodes", f.config, f.nodes()));
        for (int index : new int[] {2, 3})
            assertTrue(assertThrows(ServiceException.class, () -> ReflectionTestUtils.invokeMethod(configService,
                    "validateNode", f.nodes().getJSONObject(index), index + 1, false, 3)).getMessage().contains("办理人"));
        f.nodes().getJSONObject(4).getJSONObject("rollbackRule").put("resubmitMode", "directCurrent");
        assertThrows(ServiceException.class, () -> ReflectionTestUtils.invokeMethod(configService, "validateRcaNodes", f.config, f.nodes()));
    }

    @Test
    void partialPlanCanBeSavedButCannotSubmitOrInviteExecutors()
    {
        Fixture f = new Fixture(SfRcaStage.MEASURE_PLAN);
        SfRcaReport incoming = f.incoming();
        JSONObject partial = f.form(incoming); partial.getJSONObject("measurePlan").getJSONArray("measures")
                .getJSONObject(0).remove("planCompleteDate"); incoming.setFormJson(partial.toJSONString());
        f.service.saveRcaDraft(1L, incoming, "handler", 1L, false);
        assertNull(f.plan().getString("planCompleteDate"));
        assertThrows(ServiceException.class, () -> f.submit(f.incoming()));
        assertThrows(ServiceException.class, () -> f.service.inviteMeasureExecutors(1L, f.incoming(), "handler", 1L));
        verify(f.workflow, never()).advanceWorkflowInstance(anyLong(), anyInt(), anyString(), anyLong(), anyString(), any(), anyString(), any());
    }

    @ParameterizedTest
    @ValueSource(strings = {"empty", "duplicate", "content", "date", "long", "handler", "user", "dept"})
    void invalidPlansCannotAdvance(String fault)
    {
        Fixture f = new Fixture(SfRcaStage.MEASURE_PLAN);
        SfRcaReport incoming = f.incoming(); JSONObject form = f.form(incoming);
        JSONArray rows = form.getJSONObject("measurePlan").getJSONArray("measures"); JSONObject row = rows.getJSONObject(0);
        switch (fault)
        {
            case "empty" -> rows.clear();
            case "duplicate" -> rows.add(JSON.parseObject(row.toJSONString()).fluentPut("rowId", "m2"));
            case "content" -> row.put("content", " ");
            case "date" -> row.put("planCompleteDate", "2026-02-30");
            case "long" -> row.put("content", "字".repeat(501));
            case "handler" -> f.nodes().getJSONObject(4).put("assignees", JSONArray.of(new JSONObject().fluentPut("userId", 20L)));
            case "user" -> row.put("executorUserId", 99L);
            case "dept" -> row.put("responsibleDeptId", 99L);
        }
        f.instance.setConfigSnapshot(f.config.toJSONString()); incoming.setFormJson(form.toJSONString());
        assertThrows(ServiceException.class, () -> f.submit(incoming));
        verify(f.mapper, never()).updateRcaReport(any());
    }

    @Test
    void submitPlanEntersApprovalAndRejectKeepsPlanWithoutExecutionRows()
    {
        Fixture f = new Fixture(SfRcaStage.MEASURE_PLAN);
        SfRcaReport first = f.incoming(); f.submit(first);
        assertEquals(3, f.report.getStage()); assertTrue(f.execution().isEmpty());
        assertThrows(ServiceException.class, () -> f.submit(first));
        SfRcaReport reject = f.incoming(); reject.setWorkflowOpinion("请补充方案");
        when(f.workflow.rollbackWorkflowInstance(eq(10L), eq(3), eq(2), eq("reject"), anyLong(), anyString(), anyString(), anyString()))
                .thenAnswer(call -> { f.at(SfRcaStage.MEASURE_PLAN); return f.instance; });
        f.service.rejectRcaReport(1L, reject, "handler", 1L);
        assertEquals(2, f.report.getStage()); assertEquals("整改措施", f.plan().getString("content"));
        assertTrue(f.execution().isEmpty());
    }

    @Test
    void countersignOnlyCopiesStoredPlanAfterLastApproval()
    {
        Fixture f = new Fixture(SfRcaStage.MEASURE_PLAN_APPROVAL);
        var approvals = new java.util.concurrent.atomic.AtomicInteger();
        doAnswer(call -> { if (approvals.incrementAndGet() == 2) f.at(SfRcaStage.DUTY_MEASURE); return f.instance; })
                .when(f.workflow).advanceWorkflowInstance(anyLong(), anyInt(), anyString(), anyLong(), anyString(), any(), anyString(), any());
        SfRcaReport tampered = f.incoming(); JSONObject form = f.form(tampered);
        form.getJSONObject("measurePlan").getJSONArray("measures").getJSONObject(0).put("content", "越权修改");
        tampered.setFormJson(form.toJSONString()); f.submit(tampered);
        assertTrue(f.execution().isEmpty()); assertEquals(3, f.report.getStage());
        f.submit(f.incoming());
        assertEquals(4, f.report.getStage()); assertEquals("整改措施", f.execution().getJSONObject(0).getString("content"));
        assertEquals("m1", f.execution().getJSONObject(0).getString("rowId"));
        assertFalse(f.form(f.report).getJSONObject("combined").getBooleanValue("measureInvited"));
        assertEquals(0, f.execution().getJSONObject(0).getIntValue("status"));
        verify(f.workflow, never()).appendCurrentNodeNotices(anyLong(), anyInt(), any(), anyString(), anyString(), anyLong(), anyString());
    }

    @Test
    void executionDraftCannotRewriteApprovedPlanAndReturnInvalidatesResults()
    {
        Fixture f = new Fixture(SfRcaStage.MEASURE_PLAN_APPROVAL); f.submit(f.incoming());
        JSONObject form = f.form(f.report); JSONObject combined = form.getJSONObject("combined");
        combined.put("measureInvited", true); combined.getJSONArray("measures").getJSONObject(0).put("completionEvidence", "旧依据");
        f.report.setFormJson(form.toJSONString());
        SfRcaReport incoming = f.incoming(); form = f.form(incoming); JSONObject row = form.getJSONObject("combined").getJSONArray("measures").getJSONObject(0);
        row.put("content", "篡改"); row.put("executorUserId", 99L); row.put("planCompleteDate", "2099-01-01"); row.put("completionEvidence", "新依据");
        incoming.setFormJson(form.toJSONString()); f.service.saveRcaDraft(1L, incoming, "handler", 1L, false);
        assertEquals("整改措施", f.execution().getJSONObject(0).getString("content"));
        assertEquals(20L, f.execution().getJSONObject(0).getLong("executorUserId"));
        assertEquals("2026-12-01", f.execution().getJSONObject(0).getString("planCompleteDate"));
        assertEquals("新依据", f.execution().getJSONObject(0).getString("completionEvidence"));
        long version = f.form(f.report).getJSONObject("combined").getLongValue("invitationVersion");
        when(f.workflow.rollbackWorkflowInstance(eq(10L), eq(4), eq("MEASURE_PLAN"), anyLong(), anyString(), anyString(), anyString()))
                .thenAnswer(call -> { f.at(SfRcaStage.MEASURE_PLAN); return f.instance; });
        SfRcaReport returned = f.incoming(); returned.setRollbackTargetNodeCode("MEASURE_PLAN");
        f.service.rollbackRcaReport(1L, returned, "handler", 1L);
        assertTrue(f.execution().isEmpty()); assertEquals("整改措施", f.plan().getString("content"));
        assertTrue(f.form(f.report).getJSONObject("combined").getLongValue("invitationVersion") > version);
        verify(f.workflow).cancelCurrentNodeRcaAssistFillTasks(eq(10L), eq(4), eq("measureFill"), anyString(), anyString(), anyString(), eq("handler"));
    }

    @Test
    void approvedExecutionMustFinishBeforeCloseAndChecklistComesFromPlan()
    {
        Fixture f = new Fixture(SfRcaStage.MEASURE_PLAN);
        f.submit(f.incoming()); f.submit(f.incoming());
        assertEquals(4, f.report.getStage());
        assertThrows(ServiceException.class, () -> f.submit(f.incoming()));
        // 经手动邀请后才能填写依据；未完成时仍不能进入关闭验证。
        f.service.inviteMeasureExecutors(1L, f.incoming(), "handler", 1L);
        assertThrows(ServiceException.class, () -> f.submit(f.incoming()));
        SfRcaReport completed = f.incoming(); JSONObject form = f.form(completed);
        form.getJSONObject("combined").getJSONArray("measures").getJSONObject(0).put("completionEvidence", "完成并验证");
        completed.setFormJson(form.toJSONString()); f.submit(completed);
        assertEquals(5, f.report.getStage());
        JSONObject close = f.form(f.report).getJSONObject("closeVerify");
        assertEquals("整改措施", close.getJSONArray("items").getJSONObject(0).getString("item"));
        SfRcaReport verified = f.incoming(); form = f.form(verified); close = form.getJSONObject("closeVerify");
        close.getJSONArray("items").getJSONObject(0).put("result", 0); close.put("opinion", "复验通过");
        verified.setFormJson(form.toJSONString()); f.submit(verified);
        assertEquals(6, f.report.getStage()); assertEquals(2, f.report.getStatus());
    }

    @Test
    void unauthorizedOrStalePlanWritesAreRejected()
    {
        Fixture f = new Fixture(SfRcaStage.MEASURE_PLAN);
        SfRcaReport incoming = f.incoming();
        when(f.workflow.isCurrentAssignee(any(), eq(10L), eq(1L))).thenReturn(false);
        assertThrows(ServiceException.class, () -> f.service.saveRcaDraft(1L, incoming, "other", 1L, false));
        when(f.workflow.isCurrentAssignee(any(), eq(10L), eq(1L))).thenReturn(true);
        incoming.setNodeEditVersion("stale");
        assertThrows(ServiceException.class, () -> f.submit(incoming));
        verify(f.mapper, never()).updateRcaReport(any());
    }

    private static class Fixture
    {
        final SfRcaReportServiceImpl service = spy(new SfRcaReportServiceImpl());
        final SfRcaReportMapper mapper = mock(SfRcaReportMapper.class);
        final ISysWorkflowInstanceService workflow = mock(ISysWorkflowInstanceService.class);
        final SfRcaReport report = new SfRcaReport();
        final SysWorkflowInstance instance = new SysWorkflowInstance();
        final JSONObject config = JSON.parseObject(new SysWorkflowConfigServiceImpl(null,null,null,null).buildWorkflowConfigDraft(156L).getConfigJson());

        Fixture(SfRcaStage stage)
        {
            report.setReportId(1L); report.setWorkflowInstanceId(10L); report.setStatus(1);
            report.setFormJson("{\"measurePlan\":{\"measures\":[{\"rowId\":\"m1\",\"responsibleDeptId\":10,\"responsibleDeptName\":\"部门\",\"executorUserId\":20,\"executorUserName\":\"执行人\",\"content\":\"整改措施\",\"planCompleteDate\":\"2026-12-01\"}]}}");
            instance.setInstanceId(10L); instance.setCurrentNodeRound(1); instance.setInstanceStatus(0); at(stage);
            ReflectionTestUtils.setField(service,"reportMapper",mapper); ReflectionTestUtils.setField(service,"workflowInstanceService",workflow);
            SysUserMapper users = mock(SysUserMapper.class); SysUser user = new SysUser(); user.setUserId(20L); user.setNickName("执行人");
            when(users.selectWorkflowAssignees(java.util.List.of(20L))).thenReturn(java.util.List.of(user));
            ReflectionTestUtils.setField(service,"userMapper",users);
            SysDeptMapper depts = mock(SysDeptMapper.class); SysDept dept = new SysDept(); dept.setDeptId(10L); dept.setDeptName("部门"); dept.setStatus("0"); dept.setDelFlag("0");
            when(depts.selectActiveDeptsByIds(java.util.List.of(10L))).thenReturn(java.util.List.of(dept)); ReflectionTestUtils.setField(service,"deptMapper",depts);
            when(mapper.selectRcaReportByIdForUpdate(1L)).thenReturn(report);
            when(workflow.selectWorkflowInstanceById(10L)).thenReturn(instance);
            when(workflow.withLockedWorkflowInstance(any(), anyLong(), anyLong(), any()))
                    .thenAnswer(call -> ((java.util.function.Supplier<?>) call.getArgument(3)).get());
            when(workflow.isCurrentAssignee(any(),eq(10L),eq(1L))).thenReturn(true);
            doReturn(report).when(service).selectRcaReportById(1L,1L);
            when(workflow.advanceWorkflowInstance(anyLong(),anyInt(),anyString(),anyLong(),anyString(),any(),anyString(),any()))
                    .thenAnswer(call -> { at(SfRcaStage.fromCode(instance.getCurrentNodeIndex()+1)); return instance; });
        }
        JSONArray nodes() { return config.getJSONArray("nodes"); }
        void at(SfRcaStage stage) { report.setStage(stage.getCode()); instance.setCurrentNodeIndex(stage.getCode()); instance.setCurrentNodeCode(stage.name()); instance.setConfigSnapshot(config.toJSONString()); }
        JSONObject form(SfRcaReport value) { return JSON.parseObject(value.getFormJson()); }
        JSONObject plan() { return form(report).getJSONObject("measurePlan").getJSONArray("measures").getJSONObject(0); }
        JSONArray execution() { JSONObject combined = form(report).getJSONObject("combined"); return combined == null ? new JSONArray() : combined.getJSONArray("measures"); }
        SfRcaReport incoming() { SfRcaReport value = new SfRcaReport(); value.setStage(report.getStage()); value.setFormJson(report.getFormJson()); value.setWorkflowOpinion("同意"); value.setNodeEditVersion(ReflectionTestUtils.invokeMethod(service,"nodeEditVersion",report)); return value; }
        void submit(SfRcaReport value) { service.submitRcaReport(1L,value,"handler","办理人",1L,false); }
    }
}
