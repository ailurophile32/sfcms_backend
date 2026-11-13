package com.liangyu.system.service.impl;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

import com.alibaba.fastjson2.JSON;
import com.alibaba.fastjson2.JSONArray;
import com.alibaba.fastjson2.JSONObject;
import com.liangyu.common.config.LiangYuConfig;
import com.liangyu.common.exception.ServiceException;
import com.liangyu.system.domain.SfRcaReport;
import com.liangyu.system.domain.SysWorkflowInstance;
import com.liangyu.system.domain.SysWorkflowTask;
import com.liangyu.system.domain.dto.SfRcaAnalysisFillSaveRequest;
import com.liangyu.system.domain.dto.SfRcaAnalysisAutosaveRequest;
import com.liangyu.system.enums.SfRcaStage;
import com.liangyu.system.mapper.SfRcaReportMapper;
import com.liangyu.system.service.ISysNotificationService;
import com.liangyu.system.service.ISysWorkflowInstanceService;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.test.util.ReflectionTestUtils;

@org.junit.jupiter.api.extension.ExtendWith(com.liangyu.system.utils.IntegrityTestSupport.class)
class SfRcaAnalysisPermissionTest
{
    @Test
    void assistantCompletesWithoutConclusionAndCannotOverwriteHandlerFields()
    {
        Fixture f = new Fixture("");
        SfRcaAnalysisFillSaveRequest request = f.request();
        request.setRootCause("越权".repeat(501));
        request.setRootCauseAttachments(JSONArray.of(new JSONObject().fluentPut("fileName", "/invalid")));
        request.setOriginalRootCause("伪造旧值");
        f.service.saveAnalysisFill(1L, request, "analyst", 20L);
        assertEquals("", f.analysis().getString("rootCause"));
        assertEquals("历史结论附件.txt", f.analysis().getJSONArray("rootCauseAttachments").getJSONObject(0).getString("name"));
        assertEquals("本人意见", f.analysis().getJSONArray("participants").getJSONObject(0).getString("professionalOpinion"));
        assertEquals(1, f.assist.getTaskStatus());
        verify(f.workflow).updateRcaAnalysisBatchTasks(eq(10L), eq(1), eq(0L), eq(List.of(20L)), eq(false), any());
        // 再次回改只更新本人字段，不重复完成待办，不推进节点。
        request.setProfessionalOpinion("回改意见");
        f.service.saveAnalysisFill(1L, request, "analyst", 20L);
        verify(f.workflow, times(1)).updateRcaAnalysisBatchTasks(anyLong(), anyInt(), anyLong(), any(), anyBoolean(), any());
        assertEquals(1, f.assist.getTaskStatus());
        assertEquals(0, f.handler.getTaskStatus());
        assertEquals(1, f.instance.getCurrentNodeIndex());
        assertEquals(3, f.instance.getCurrentNodeRound());
        verify(f.workflow, never()).advanceWorkflowInstance(any(), anyInt(), any(), any(), any(), any(), any());
    }

    @Test
    void legacyAutosaveAndWholeDocumentMergePreserveConclusion()
    {
        Fixture f = new Fixture("处理人结论");
        SfRcaAnalysisAutosaveRequest request = new SfRcaAnalysisAutosaveRequest();
        request.setStage(1); request.setInvitationVersion(2L);
        request.setProfessionalOpinion("自动保存意见"); request.setRootCause("越权结论");
        request.setRootCauseAttachments(new JSONArray());
        f.service.autosaveAnalysis(1L, request, "analyst", 20L);
        assertEquals("处理人结论", f.analysis().getString("rootCause"));
        assertEquals(1, f.analysis().getJSONArray("rootCauseAttachments").size());
        SfRcaReport incoming = new SfRcaReport();
        JSONObject forged = JSON.parseObject(f.report.getFormJson());
        forged.getJSONObject("analysis").put("rootCause", "整单越权");
        forged.getJSONObject("analysis").put("rootCauseAttachments", new JSONArray());
        incoming.setFormJson(forged.toJSONString());
        ReflectionTestUtils.invokeMethod(f.service, "mergeAnalysisResponse", f.report, incoming, 20L);
        assertEquals("处理人结论", f.analysis().getString("rootCause"));
        assertEquals(1, f.analysis().getJSONArray("rootCauseAttachments").size());
        assertThrows(ServiceException.class, () -> f.service.updateRcaReport(incomingWithId(incoming), "analyst", 20L));
    }

    @Test
    void conclusionPermissionRequiresActualHandlerAndAnalysisStage()
    {
        Fixture f = new Fixture("结论");
        for (boolean operate : List.of(false, true))
        {
            f.report.setCanOperate(operate);
            ReflectionTestUtils.invokeMethod(f.service, "enrichRowPermissions", f.report, 20L, false);
            assertEquals(operate, f.report.getCanEditAnalysisCause());
        }
        f.report.setStage(2);
        ReflectionTestUtils.invokeMethod(f.service, "enrichRowPermissions", f.report, 20L, false);
        assertFalse(f.report.getCanEditAnalysisCause());
    }

    @Test
    void handlerCanSaveConclusionAndAttachmentsAndSubmitStillRequiresConclusion(@TempDir Path directory) throws Exception
    {
        String oldProfile = LiangYuConfig.getProfile();
        try
        {
            new LiangYuConfig().setProfile(directory.toString());
            Files.createDirectories(directory.resolve("upload"));
            Files.writeString(directory.resolve("upload/conclusion.txt"), "结论附件");
            Fixture f = new Fixture("");
            SfRcaReport incoming = new SfRcaReport();
            JSONObject form = JSON.parseObject(f.report.getFormJson());
            JSONObject analysis = form.getJSONObject("analysis");
            analysis.put("rootCause", "处理人结论");
            analysis.put("rootCauseAttachments", JSONArray.of(new JSONObject().fluentPut("fileName", "/profile/upload/conclusion.txt").fluentPut("name", "结论.txt")));
            incoming.setOriginalRootCause("");
            incoming.setOriginalRootCauseAttachments(f.analysis().getJSONArray("rootCauseAttachments"));
            incoming.setFormJson(form.toJSONString());
            ReflectionTestUtils.invokeMethod(f.service, "saveAnalysisForCoordinatorDraft", f.report, incoming);
            assertEquals("处理人结论", f.analysis().getString("rootCause"));
            assertEquals("结论.txt", f.analysis().getJSONArray("rootCauseAttachments").getJSONObject(0).getString("name"));
            analysis.put("rootCause", "旧页面继续编辑");
            incoming.setFormJson(form.toJSONString());
            assertThrows(ServiceException.class, () -> ReflectionTestUtils.invokeMethod(
                    f.service, "saveAnalysisForCoordinatorDraft", f.report, incoming));
            assertEquals("处理人结论", f.analysis().getString("rootCause"));
            JSONObject empty = f.analysis();
            empty.put("rootCause", " ");
            empty.getJSONArray("participants").getJSONObject(0).put("professionalOpinion", "意见");
            empty.getJSONArray("participants").getJSONObject(0).put("fillDate", "2026-11-11");
            f.report.setFormJson(new JSONObject().fluentPut("analysis", empty).toJSONString());
            ServiceException error = assertThrows(ServiceException.class, () -> ReflectionTestUtils.invokeMethod(
                    f.service, "validateAnalysisCoordinatorConfirmation", f.report, f.instance, List.of(20L)));
            assertEquals("分析结论不能为空", error.getMessage());
        }
        finally { new LiangYuConfig().setProfile(oldProfile); }
    }

    @Test
    void revokedOrOldInvitationAndOtherUsersCannotSave()
    {
        Fixture f = new Fixture("结论");
        SfRcaAnalysisFillSaveRequest request = f.request();
        request.setInvitationVersion(1L);
        assertThrows(ServiceException.class, () -> f.service.saveAnalysisFill(1L, request, "analyst", 20L));
        request.setInvitationVersion(2L);
        assertThrows(ServiceException.class, () -> f.service.saveAnalysisFill(1L, request, "other", 99L));
        assertThrows(ServiceException.class, () -> f.service.saveAnalysisFill(1L, request, "handler", 40L));
        f.assist.setTaskStatus(3);
        assertThrows(ServiceException.class, () -> f.service.saveAnalysisFill(1L, request, "analyst", 20L));
        verify(f.mapper, never()).updateRcaReport(any());
    }

    @Test
    void invitationWithdrawalRetainsHandlerConclusionAndAttachments()
    {
        Fixture f = new Fixture("处理人结论");
        JSONObject analysis = f.analysis();
        analysis.getJSONArray("participants").getJSONObject(0).put("professionalOpinion", "上轮意见");
        ReflectionTestUtils.invokeMethod(f.service, "clearAnalysisInvitationFill", analysis);
        assertEquals("处理人结论", analysis.getString("rootCause"));
        assertEquals(1, analysis.getJSONArray("rootCauseAttachments").size());
        assertNull(analysis.getJSONArray("participants").getJSONObject(0).getString("professionalOpinion"));
    }

    @Test
    void sendingInvitationAlsoRetainsUnsavedHandlerConclusion()
    {
        Fixture f = new Fixture("旧结论");
        JSONObject form = JSON.parseObject(f.report.getFormJson());
        form.getJSONObject("analysis").put("analysisInvited", false);
        f.report.setFormJson(form.toJSONString());
        form.getJSONObject("analysis").put("rootCause", "邀请前刚填写的结论");
        form.getJSONObject("analysis").remove("rootCauseAttachments");
        SfRcaReport incoming = new SfRcaReport(); incoming.setOriginalRootCause("旧结论");
        incoming.setFormJson(form.toJSONString());
        var userMapper = mock(com.liangyu.system.mapper.SysUserMapper.class);
        var user = new com.liangyu.common.core.domain.entity.SysUser(); user.setUserId(20L); user.setNickName("分析人员");
        var other = new com.liangyu.common.core.domain.entity.SysUser(); other.setUserId(21L); other.setNickName("另一分析人员");
        when(userMapper.selectWorkflowAssignees(List.of(20L, 21L))).thenReturn(List.of(user, other));
        ReflectionTestUtils.setField(f.service, "userMapper", userMapper);
        ReflectionTestUtils.invokeMethod(f.service, "saveAnalysisRosterForCoordinator", f.report, incoming, "handler");
        assertEquals("邀请前刚填写的结论", f.analysis().getString("rootCause"));
        assertTrue(f.analysis().getBooleanValue("analysisInvited"));
    }

    @Test
    void oldAndNewNodeNamesAreBothRecognizedWithoutChangingOldSnapshot()
    {
        SfRcaReportServiceImpl service = new SfRcaReportServiceImpl();
        for (String name : List.of("责任判定与纠正措施", "纠正措施"))
        {
            SysWorkflowTask task = new SysWorkflowTask(); task.setNodeName(name);
            assertEquals(Boolean.TRUE, ReflectionTestUtils.invokeMethod(service, "isDutyMeasureWorkflowTask", task));
        }
        assertEquals("纠正措施", SfRcaStage.DUTY_MEASURE.getLabel());
        JSONObject config = JSON.parseObject(new SysWorkflowConfigServiceImpl(null, null, null, null).buildWorkflowConfigDraft(156L).getConfigJson());
        assertTrue(config.getJSONArray("nodes").stream().map(value -> (JSONObject) value)
                .anyMatch(node -> "DUTY_MEASURE".equals(node.getString("nodeCode")) && "纠正措施".equals(node.getString("name"))));
        assertTrue(config.getJSONArray("nodes").stream().map(value -> (JSONObject) value)
                .anyMatch(node -> "ANALYSIS".equals(node.getString("nodeCode")) && "提交至制定纠正方案".equals(node.getString("submitButtonText"))));
        SfRcaReport old = new SfRcaReport(); old.setStage(4); old.setWorkflowInstanceId(10L);
        old.setCurrentNodeName("责任判定与纠正措施");
        assertEquals("责任判定与纠正措施", old.getStageLabel());
    }

    private SfRcaReport incomingWithId(SfRcaReport report) { report.setReportId(1L); return report; }

    private static class Fixture
    {
        final SfRcaReportServiceImpl service = spy(new SfRcaReportServiceImpl());
        final SfRcaReportMapper mapper = mock(SfRcaReportMapper.class);
        final ISysWorkflowInstanceService workflow = mock(ISysWorkflowInstanceService.class);
        final SfRcaReport report = new SfRcaReport();
        final SysWorkflowInstance instance = new SysWorkflowInstance();
        final SysWorkflowTask assist = new SysWorkflowTask();
        final SysWorkflowTask handler = new SysWorkflowTask();

        Fixture(String conclusion)
        {
            report.setReportId(1L); report.setReportNo("YJZGD-TEST-001"); report.setStage(1); report.setWorkflowInstanceId(10L);
            report.setFormJson(new JSONObject().fluentPut("analysis", new JSONObject()
                    .fluentPut("analysisInvited", true).fluentPut("invitationVersion", 2L).fluentPut("rootCause", conclusion)
                    .fluentPut("rootCauseAttachments", JSONArray.of(new JSONObject().fluentPut("name", "历史结论附件.txt").fluentPut("fileName", "/profile/upload/old.txt")))
                    .fluentPut("participants", JSONArray.of(new JSONObject().fluentPut("rowId", "a1").fluentPut("deptId", 1L).fluentPut("deptName", "分析部门")
                            .fluentPut("analystUserId", 20L).fluentPut("analystUserName", "分析人员")))).toJSONString());
            ReflectionTestUtils.setField(service, "reportMapper", mapper);
            ReflectionTestUtils.setField(service, "workflowInstanceService", workflow);
            ReflectionTestUtils.setField(service, "notificationService", mock(ISysNotificationService.class));
            when(mapper.selectRcaReportByIdForUpdate(1L)).thenReturn(report);
            doReturn(report).when(service).selectRcaReportById(1L, 20L);
            instance.setInstanceId(10L); instance.setCurrentNodeIndex(1); instance.setCurrentNodeRound(3);
            when(workflow.selectWorkflowInstanceById(10L)).thenReturn(instance);
            assist.setRecordType(2); assist.setActionCode("analysisFill"); assist.setAssigneeUserId(20L);
            assist.setNodeRound(3); assist.setTaskStatus(0); assist.setNodeCode("ANALYSIS");
            handler.setRecordType(0); handler.setAssigneeUserId(40L); handler.setNodeRound(3); handler.setTaskStatus(0);
            // 同批另一人未回复时，已办理人员仍能回改本人意见。
            JSONObject pendingForm = JSON.parseObject(report.getFormJson());
            pendingForm.getJSONObject("analysis").getJSONArray("participants").add(new JSONObject()
                    .fluentPut("rowId", "a2").fluentPut("deptId", 1L).fluentPut("deptName", "分析部门")
                    .fluentPut("analystUserId", 21L).fluentPut("analystUserName", "另一分析人员"));
            report.setFormJson(pendingForm.toJSONString());
            SysWorkflowTask pending = new SysWorkflowTask(); pending.setRecordType(2); pending.setActionCode("analysisFill");
            pending.setAssigneeUserId(21L); pending.setNodeRound(3); pending.setTaskStatus(0); pending.setNodeCode("ANALYSIS");
            when(workflow.selectWorkflowTaskHistory(10L)).thenReturn(List.of(assist, handler, pending));
            when(workflow.selectCurrentRcaAnalysisHandlers(10L, 1)).thenReturn(List.of(handler));
            doAnswer(call -> { assist.setTaskStatus(1); return 1; })
                    .when(workflow).updateRcaAnalysisBatchTasks(anyLong(), anyInt(), anyLong(), any(), anyBoolean(), any());
        }

        JSONObject analysis() { return JSON.parseObject(report.getFormJson()).getJSONObject("analysis"); }
        SfRcaAnalysisFillSaveRequest request()
        {
            SfRcaAnalysisFillSaveRequest request = new SfRcaAnalysisFillSaveRequest();
            request.setStage(1); request.setInvitationVersion(2L); request.setProfessionalOpinion("本人意见");
            return request;
        }
    }
}
