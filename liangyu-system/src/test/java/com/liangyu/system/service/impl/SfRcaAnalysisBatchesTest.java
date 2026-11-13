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
import com.liangyu.system.domain.dto.SfRcaAnalysisFillSaveRequest;
import com.liangyu.system.domain.dto.SfRcaInvitationRequest;
import com.liangyu.system.enums.BusinessFormKey;
import com.liangyu.system.mapper.SfRcaReportMapper;
import com.liangyu.system.mapper.SysUserMapper;
import com.liangyu.system.service.ISysNotificationService;
import com.liangyu.system.service.ISysWorkflowInstanceService;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.function.Supplier;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

/** 多批分析的保存边界、旧批保护和完成事实；不依赖外部数据库或服务。 */
@org.junit.jupiter.api.extension.ExtendWith(com.liangyu.system.utils.IntegrityTestSupport.class)
class SfRcaAnalysisBatchesTest
{
    @Test
    void samePersonCanBeInvitedAgainWithoutReopeningOldDoneTask()
    {
        Fixture f = new Fixture();
        f.invite(row("first", 20));
        f.reply(20, "第一批意见");
        assertEquals(2, f.batches().getJSONObject(0).getIntValue("status"));
        String first = f.rows().getJSONObject(0).toJSONString();
        assertThrows(ServiceException.class, () -> f.reply(20, "不能回改"));
        f.invite(row("second", 20));
        assertEquals(first, f.rows().getJSONObject(0).toJSONString());
        assertEquals(1, f.tasks.get(0).getTaskStatus());
        assertEquals(0, f.tasks.get(1).getTaskStatus());
        f.invite(row("ignored-while-active", 21));
        assertEquals(2, f.rows().size());
        assertEquals(2, f.tasks.size());
        assertNotEquals(f.tasks.get(0).getRcaAnalysisBatchId(), f.tasks.get(1).getRcaAnalysisBatchId());
        f.reply(20, "第二批意见");
        assertEquals("第一批意见", f.rows().getJSONObject(0).getString("professionalOpinion"));
        assertEquals("第二批意见", f.rows().getJSONObject(1).getString("professionalOpinion"));
        assertTrue(f.tasks.stream().allMatch(task -> task.getTaskStatus() == 1 && task.getOperateTime() != null));
        ReflectionTestUtils.invokeMethod(f.service, "validateAnalysisCoordinatorConfirmation", f.report, f.instance, List.of(20L));
        ReflectionTestUtils.invokeMethod(f.service, "resetAnalysisInvitationForRework", f.report);
        assertEquals(first, f.rows().getJSONObject(0).toJSONString());
        ReflectionTestUtils.invokeMethod(f.service, "validateAnalysisCoordinatorConfirmation", f.report, f.instance, List.of(20L));
    }

    @Test
    void withdrawOnlyCurrentBatchAndRejectOldDrawerAfterReinvite()
    {
        Fixture f = new Fixture();
        f.invite(row("old", 20)); f.reply(20, "旧批意见");
        JSONObject history = f.rows().getJSONObject(0);
        history.put("attachments", JSONArray.of(new JSONObject().fluentPut("name", "历史附件")));
        f.putRows(JSONArray.of(history));
        f.invite(row("new-a", 20), row("new-b", 21));
        f.reply(20, "部分回复");
        SfRcaAnalysisFillSaveRequest oldDrawer = f.request("过期回复");
        long batch = oldDrawer.getInvitationBatchId();
        SfRcaInvitationRequest withdraw = new SfRcaInvitationRequest();
        withdraw.setInvitationVersion(oldDrawer.getInvitationVersion()); withdraw.setInvitationBatchId(batch);
        f.service.withdrawAnalysisInvitation(1L, withdraw, "handler", 40L);
        assertEquals(1, f.tasks.get(0).getTaskStatus());
        assertEquals(3, f.tasks.get(1).getTaskStatus());
        assertEquals(3, f.tasks.get(2).getTaskStatus());
        assertEquals(history, f.rows().getJSONObject(0));
        assertNull(f.rows().getJSONObject(1).getString("professionalOpinion"));
        assertTrue(f.rows().getJSONObject(1).getJSONArray("attachments").isEmpty());
        f.invite();
        assertEquals(batch, f.analysis().getJSONArray("invitationBatches").getJSONObject(1).getLongValue("batchId"));
        assertEquals(3, f.tasks.size());
        assertThrows(ServiceException.class, () -> f.service.saveAnalysisFill(1L, oldDrawer, "analyst", 20L));
        assertThrows(ServiceException.class, () -> f.service.withdrawAnalysisInvitation(1L, withdraw, "handler", 40L));
        assertEquals(history, f.rows().getJSONObject(0));
    }

    @Test
    void handlerFillCompletesBatchAndHistoryCannotBeChangedOrDeleted()
    {
        Fixture f = new Fixture(); f.invite(row("a", 20), row("b", 21));
        SfRcaReport incoming = f.incoming();
        JSONObject form = JSON.parseObject(incoming.getFormJson());
        for (Object value : form.getJSONObject("analysis").getJSONArray("participants"))
            ((JSONObject) value).put("professionalOpinion", "处理人代填");
        incoming.setFormJson(form.toJSONString());
        f.service.saveRcaDraft(1L, incoming, "handler", 40L, false);
        assertEquals(2, f.batches().getJSONObject(0).getIntValue("status"));
        assertTrue(f.tasks.stream().allMatch(task -> task.getTaskStatus() == 1));
        SfRcaReport forged = f.incoming();
        form = JSON.parseObject(forged.getFormJson());
        form.getJSONObject("analysis").getJSONArray("participants").getJSONObject(0).put("professionalOpinion", "伪造历史");
        forged.setFormJson(form.toJSONString());
        assertThrows(ServiceException.class, () -> f.service.saveRcaDraft(1L, forged, "handler", 40L, false));
        forged.setFormJson("{\"analysis\":{\"participants\":[]}}");
        assertThrows(ServiceException.class, () -> f.service.saveRcaDraft(1L, forged, "handler", 40L, false));
        verify(f.workflow, never()).advanceWorkflowInstance(any(), anyInt(), any(), any(), any(), any(), any());
    }

    @Test
    void sameBatchDuplicatesAreRejectedAndDraftRowsBlockSubmit()
    {
        Fixture duplicate = new Fixture();
        assertThrows(ServiceException.class, () -> duplicate.invite(row("a", 20), row("b", 20)));
        Fixture f = new Fixture(); f.invite(row("a", 20)); f.reply(20, "回复");
        SfRcaReport incoming = f.incoming();
        JSONObject form = JSON.parseObject(incoming.getFormJson());
        form.getJSONObject("analysis").getJSONArray("participants").add(row("draft", 21));
        incoming.setFormJson(form.toJSONString());
        f.service.saveRcaDraft(1L, incoming, "handler", 40L, false);
        Fixture completed = f;
        assertThrows(ServiceException.class, () -> ReflectionTestUtils.invokeMethod(completed.service,
                "validateAnalysisCoordinatorConfirmation", completed.report, completed.instance, List.of(20L, 21L)));
    }

    @Test
    void legacyBatchZeroRequiresDoneTasksAndNormalizesWithoutInventingHistory()
    {
        Fixture f = new Fixture();
        JSONObject legacy = new JSONObject().fluentPut("participants", JSONArray.of(row("legacy", 20)))
                .fluentPut("analysisInvited", true).fluentPut("invitationVersion", 4L);
        legacy.getJSONArray("participants").getJSONObject(0).put("professionalOpinion", "旧意见");
        f.report.setFormJson(new JSONObject().fluentPut("analysis", legacy).toJSONString());
        SysWorkflowTask task = f.task(20, 0); f.tasks.add(task);
        ReflectionTestUtils.invokeMethod(f.service, "projectAnalysisCompletion", f.report);
        assertNull(f.analysis().getJSONArray("invitationBatches"));
        task.setTaskStatus(1); task.setOperateTime(new Date());
        var expired = new SfRcaAnalysisFillSaveRequest(); expired.setStage(1);
        expired.setInvitationVersion(4L); expired.setInvitationBatchId(0L); expired.setProfessionalOpinion("旧页面越权改写");
        assertThrows(ServiceException.class, () -> f.service.saveAnalysisFill(1L, expired, "analyst", 20L));
        assertEquals("旧意见", f.rows().getJSONObject(0).getString("professionalOpinion"));
        ReflectionTestUtils.invokeMethod(f.service, "projectAnalysisCompletion", f.report);
        assertEquals(1, f.batches().size());
        assertEquals(0L, f.batches().getJSONObject(0).getLongValue("batchId"));
        assertEquals(2, f.batches().getJSONObject(0).getIntValue("status"));
        f.invite(row("new", 20));
        assertEquals(1L, f.rows().getJSONObject(1).getLongValue("invitationBatchId"));
        assertEquals(1, task.getTaskStatus());
    }

    private static JSONObject row(String id, long user)
    {
        return new JSONObject().fluentPut("rowId", id).fluentPut("deptId", 1L).fluentPut("deptName", "部门")
                .fluentPut("analystUserId", user).fluentPut("analystUserName", "人员" + user);
    }

    private static class Fixture
    {
        final SfRcaReportServiceImpl service = spy(new SfRcaReportServiceImpl());
        final ISysWorkflowInstanceService workflow = mock(ISysWorkflowInstanceService.class);
        final SfRcaReport report = new SfRcaReport();
        final SysWorkflowInstance instance = new SysWorkflowInstance();
        final List<SysWorkflowTask> tasks = new ArrayList<>();

        Fixture()
        {
            report.setReportId(1L); report.setStage(1); report.setStatus(0); report.setWorkflowInstanceId(10L);
            report.setFormJson("{\"analysis\":{\"participants\":[],\"rootCause\":\"分析结论\"}}");
            instance.setInstanceId(10L); instance.setCurrentNodeIndex(1); instance.setCurrentNodeRound(3);
            instance.setConfigSnapshot("{\"nodes\":[{}, {\"assignees\":[{\"userId\":40}]}]}");
            SfRcaReportMapper mapper = mock(SfRcaReportMapper.class);
            when(mapper.selectRcaReportByIdForUpdate(1L)).thenReturn(report);
            ReflectionTestUtils.setField(service, "reportMapper", mapper);
            ReflectionTestUtils.setField(service, "workflowInstanceService", workflow);
            ReflectionTestUtils.setField(service, "notificationService", mock(ISysNotificationService.class));
            SysUserMapper users = mock(SysUserMapper.class);
            when(users.selectWorkflowAssignees(any())).thenAnswer(call -> ((List<Long>) call.getArgument(0)).stream().map(id -> {
                SysUser user = new SysUser(); user.setUserId(id); user.setNickName("人员" + id); return user;
            }).toList());
            ReflectionTestUtils.setField(service, "userMapper", users);
            when(workflow.selectWorkflowInstanceById(10L)).thenReturn(instance);
            when(workflow.selectWorkflowTaskHistory(10L)).thenAnswer(call -> tasks);
            when(workflow.isCurrentAssignee(BusinessFormKey.RCA.code(), 10L, 40L)).thenReturn(true);
            when(workflow.withLockedWorkflowInstance(anyInt(), anyLong(), anyLong(), any())).thenAnswer(call ->
                    ((Supplier<?>) call.getArgument(3)).get());
            doReturn(report).when(service).selectRcaReportById(eq(1L), anyLong());
            when(workflow.appendRcaAnalysisBatchNotices(anyLong(), anyInt(), any(), anyLong(), anyLong(), any())).thenAnswer(call -> {
                long batch = call.getArgument(3);
                for (Long user : (List<Long>) call.getArgument(2))
                {
                    SysWorkflowTask old = tasks.stream().filter(task -> task.getAssigneeUserId().equals(user)
                            && task.getRcaAnalysisBatchId() == batch).findFirst().orElse(null);
                    if (old == null) tasks.add(task(user, batch));
                    else { old.setTaskStatus(0); old.setOperateTime(null); }
                }
                return instance;
            });
            when(workflow.updateRcaAnalysisBatchTasks(anyLong(), anyInt(), anyLong(), any(), anyBoolean(), any())).thenAnswer(call -> {
                long batch = call.getArgument(2); List<Long> owned = call.getArgument(3); boolean cancel = call.getArgument(4);
                for (SysWorkflowTask task : tasks)
                    if (task.getRcaAnalysisBatchId() == batch && owned.contains(task.getAssigneeUserId()))
                    { task.setTaskStatus(cancel ? 3 : 1); task.setOperateTime(new Date()); }
                return 1;
            });
        }

        SysWorkflowTask task(long user, long batch)
        {
            SysWorkflowTask task = new SysWorkflowTask(); task.setAssigneeUserId(user); task.setRcaAnalysisBatchId(batch);
            task.setNodeRound(3); task.setRecordType(2); task.setNodeCode("ANALYSIS");
            task.setTaskStatus(0); task.setActionCode("analysisFill"); return task;
        }
        JSONObject analysis() { return JSON.parseObject(report.getFormJson()).getJSONObject("analysis"); }
        JSONArray batches() { return analysis().getJSONArray("invitationBatches"); }
        JSONArray rows() { return analysis().getJSONArray("participants"); }
        void putRows(JSONArray rows) { JSONObject form = JSON.parseObject(report.getFormJson()); form.getJSONObject("analysis").put("participants", rows); report.setFormJson(form.toJSONString()); }
        SfRcaReport incoming()
        {
            SfRcaReport incoming = new SfRcaReport(); incoming.setStage(1);
            incoming.setNodeEditVersion(ReflectionTestUtils.invokeMethod(service, "nodeEditVersion", report));
            incoming.setFormJson(report.getFormJson()); incoming.setOriginalRootCause(analysis().getString("rootCause")); return incoming;
        }
        void invite(JSONObject... added)
        {
            SfRcaReport incoming = incoming(); JSONObject form = JSON.parseObject(incoming.getFormJson());
            for (JSONObject row : added) form.getJSONObject("analysis").getJSONArray("participants").add(row);
            incoming.setFormJson(form.toJSONString()); service.inviteAnalysisParticipants(1L, incoming, "handler", 40L);
        }
        SfRcaAnalysisFillSaveRequest request(String opinion)
        {
            SfRcaAnalysisFillSaveRequest request = new SfRcaAnalysisFillSaveRequest(); request.setStage(1);
            request.setInvitationVersion(analysis().getLong("invitationVersion")); request.setProfessionalOpinion(opinion);
            request.setInvitationBatchId(batches().stream().map(value -> (JSONObject) value)
                    .filter(batch -> batch.getIntValue("status") == 1).findFirst().map(batch -> batch.getLong("batchId")).orElse(-1L));
            return request;
        }
        void reply(long user, String opinion) { service.saveAnalysisFill(1L, request(opinion), "analyst", user); }
    }
}
