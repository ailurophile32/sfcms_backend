package com.liangyu.system.service.impl;

import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.never;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.Mockito.mockingDetails;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.spy;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.liangyu.common.exception.ServiceException;
import com.liangyu.system.domain.SfRcaReport;
import com.alibaba.fastjson2.JSON;
import com.alibaba.fastjson2.JSONArray;
import com.alibaba.fastjson2.JSONObject;
import com.liangyu.system.domain.dto.SfRcaMeasureFillSaveRequest;
import com.liangyu.system.domain.dto.SfRcaAnalysisFillSaveRequest;
import com.liangyu.system.domain.dto.SfRcaMeasureExecutionAutosaveRequest;
import com.liangyu.system.domain.SysBusinessNotification;
import com.liangyu.system.domain.SysWorkflowInstance;
import com.liangyu.system.domain.SysWorkflowTask;
import com.liangyu.system.service.ISysNotificationService;
import com.liangyu.common.config.LiangYuConfig;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import org.junit.jupiter.api.io.TempDir;
import java.util.List;
import com.liangyu.system.domain.SysWorkflowConfigSnapshot;
import com.liangyu.system.service.ISysWorkflowInstanceService;
import com.liangyu.system.mapper.SfRcaReportMapper;
import com.liangyu.system.service.ISysFormCodeService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.mockito.ArgumentCaptor;
import org.springframework.test.util.ReflectionTestUtils;
import tools.jackson.databind.json.JsonMapper;

class SfRcaDraftRequiredFieldsTest
{
    /** 改名只替换前缀：预览不耗号，实际分配沿用原规则计数和不重置周期。 */
    @Test
    void renamedCodePreviewDoesNotAllocateAndNextCodeContinuesSequence()
    {
        var service = new SysFormCodeServiceImpl();
        var mapper = mock(com.liangyu.system.mapper.SysFormCodeMapper.class);
        var rule = new com.liangyu.system.domain.SysFormCode();
        rule.setRuleId(104L);
        rule.setTemplate("{PREFIX}-GEN-{SEQ:3}");
        rule.setPrefix("YJZGD");
        rule.setSeqLength(3);
        rule.setStartSeq(1L);
        rule.setCurrentSeq(27L);
        rule.setCurrentPeriod("NONE");
        rule.setResetCycle("不重置");
        ReflectionTestUtils.setField(service, "formCodeMapper", mapper);
        when(mapper.selectEnabledFormCodeByFormTypeForUpdate(3)).thenReturn(rule);

        assertEquals("YJZGD-GEN-027", service.preview(rule));
        assertEquals("YJZGD-GEN-027", service.preview(rule));
        assertEquals(27L, rule.getCurrentSeq());
        verify(mapper, never()).updateFormCode(any());
        assertEquals("YJZGD-GEN-027", service.nextCode(3, "tester"));
        assertEquals("YJZGD-GEN-028", service.nextCode(3, "tester"));
        assertEquals(29L, rule.getCurrentSeq());
        assertEquals("NONE", rule.getCurrentPeriod());
    }

    @ParameterizedTest
    @CsvSource({
        "false, false, true, true, true",
        "false, false, false, false, false",
        "true, true, false, true, true",
        "true, false, true, true, false",
        "true, false, false, false, false"
    })
    void newlyCreatedDraftRetainsServerPermissionsBeforeSubmitConfirmation(
            boolean hasAssignees, boolean isAssignee, boolean draftPermission,
            boolean expectedEditable, boolean expectedOperate)
    {
        SfRcaReportServiceImpl service = new SfRcaReportServiceImpl();
        SfRcaReportMapper mapper = mock(SfRcaReportMapper.class);
        ISysFormCodeService formCode = mock(ISysFormCodeService.class);
        ISysWorkflowInstanceService workflow = mock(ISysWorkflowInstanceService.class);
        ReflectionTestUtils.setField(service, "reportMapper", mapper);
        ReflectionTestUtils.setField(service, "formCodeService", formCode);
        ReflectionTestUtils.setField(service, "workflowInstanceService", workflow);
        SysWorkflowConfigSnapshot snapshot = new SysWorkflowConfigSnapshot();
        snapshot.setConfigSnapshot("{\"nodes\":[]}");
        when(workflow.ensureEnabledWorkflowSnapshot(any(), any())).thenReturn(snapshot);
        when(workflow.hasFirstNodeAssignees(any())).thenReturn(hasAssignees);
        when(workflow.isFirstNodeAssignee(any(), anyLong())).thenReturn(isAssignee);
        when(formCode.nextCode(any(), any())).thenReturn("RCA-CANCEL-001");
        SfRcaReport draft = new SfRcaReport();
        draft.setProblemDescription("取消提交预览后应保留的问题描述");
        doAnswer(invocation -> {
            ((SfRcaReport) invocation.getArgument(0)).setReportId(1L);
            return 1;
        }).when(mapper).insertRcaReport(any());
        when(mapper.selectRcaReportById(1L)).thenReturn(draft);

        SfRcaReport created = service.insertRcaReport(draft, "tester", "测试人", 1L, draftPermission);

        assertNull(created.getWorkflowInstanceId());
        assertEquals(expectedEditable, created.getCanEditBasic());
        assertEquals(expectedOperate, created.getCanOperate());
        if (expectedOperate)
        {
            service.previewRcaSubmit(1L, 1L, draftPermission);
            service.previewRcaSubmit(1L, 1L, draftPermission);
            assertEquals(expectedEditable, created.getCanEditBasic());
            assertNull(created.getWorkflowInstanceId());
        }
        else
        {
            assertThrows(ServiceException.class, () -> service.previewRcaSubmit(1L, 1L, draftPermission));
        }
        SfRcaReport detail = service.selectRcaReportById(1L, 1L, draftPermission);
        assertEquals(expectedEditable, detail.getCanEditBasic());
        assertEquals("取消提交预览后应保留的问题描述", detail.getProblemDescription());
        assertFalse(mockingDetails(workflow).getInvocations().stream().anyMatch(invocation ->
                invocation.getMethod().getName().equals("startWorkflowInstance")
                        || invocation.getMethod().getName().equals("advanceWorkflowInstance")));
    }

    @Test
    void newDraftPersistsWithoutRequiredBusinessFields()
    {
        SfRcaReportServiceImpl service = spy(new SfRcaReportServiceImpl());
        SfRcaReportMapper mapper = mock(SfRcaReportMapper.class);
        ISysFormCodeService formCode = mock(ISysFormCodeService.class);
        ReflectionTestUtils.setField(service, "reportMapper", mapper);
        ReflectionTestUtils.setField(service, "formCodeService", formCode);
        when(formCode.nextCode(any(), any())).thenReturn("RCA-TEST-001");
        doAnswer(invocation -> {
            ((SfRcaReport) invocation.getArgument(0)).setReportId(1L);
            return 1;
        }).when(mapper).insertRcaReport(any());
        SfRcaReport draft = new SfRcaReport();
        doReturn(draft).when(service).selectRcaReportById(anyLong(), anyLong(), anyBoolean());

        service.insertRcaReport(draft, "tester", "测试人", 1L, true);

        ArgumentCaptor<SfRcaReport> saved = ArgumentCaptor.forClass(SfRcaReport.class);
        verify(mapper).insertRcaReport(saved.capture());
        assertNull(saved.getValue().getProjectName());
        assertNull(saved.getValue().getIssueCategory());
        assertNull(saved.getValue().getIssueLevel());
        assertNull(saved.getValue().getProblemDescription());
    }

    @Test
    void invalidProvidedCategoryIsStillRejected()
    {
        SfRcaReportServiceImpl service = new SfRcaReportServiceImpl();
        SfRcaReport draft = new SfRcaReport();
        draft.setIssueCategory(999);

        assertThrows(IllegalArgumentException.class,
                () -> service.insertRcaReport(draft, "tester", "测试人", 1L, true));
    }

    @Test
    void submitValidationStillRejectsMissingFields()
    {
        SfRcaReportServiceImpl service = new SfRcaReportServiceImpl();
        assertThrows(ServiceException.class,
                () -> ReflectionTestUtils.invokeMethod(service, "validateMainFields", new SfRcaReport()));
    }

    @Test
    void submitValidationAcceptsTheRemainingProblemFields()
    {
        SfRcaReportServiceImpl service = new SfRcaReportServiceImpl();
        SfRcaReport report = new SfRcaReport();
        report.setProjectName("项目A");
        report.setIssueCategory(0);
        report.setIssueLevel(0);
        report.setProblemDescription("问题说明");

        ReflectionTestUtils.invokeMethod(service, "validateMainFields", report);
    }

    @Test
    void mergedAssignmentRequiresJudgmentButNotExecutionFields()
    {
        SfRcaReportServiceImpl service = new SfRcaReportServiceImpl();
        JSONObject row = mergedMeasure();
        JSONObject combined = new JSONObject().fluentPut("measures", JSONArray.of(row));
        ReflectionTestUtils.invokeMethod(service, "validateCombinedAssignments", combined);
        row.put("responsibilityContent", " ");
        ServiceException error = assertThrows(ServiceException.class,
                () -> ReflectionTestUtils.invokeMethod(service, "validateCombinedAssignments", combined));
        assertEquals("判定内容不能为空", error.getMessage());
    }

    @Test
    void mergedJudgmentLengthAppliesToInvitationAndDraft()
    {
        SfRcaReportServiceImpl service = new SfRcaReportServiceImpl();
        JSONObject row = mergedMeasure();
        JSONObject combined = new JSONObject().fluentPut("measures", JSONArray.of(row));
        row.put("responsibilityContent", "判".repeat(500));
        ReflectionTestUtils.invokeMethod(service, "validateCombinedAssignments", combined);
        ReflectionTestUtils.invokeMethod(service, "requireCombinedTextLengths", combined);
        row.put("responsibilityContent", "判".repeat(501));
        for (String method : List.of("validateCombinedAssignments", "requireCombinedTextLengths"))
        {
            ServiceException error = assertThrows(ServiceException.class,
                    () -> ReflectionTestUtils.invokeMethod(service, method, combined));
            assertEquals("判定内容长度不能超过500个字符", error.getMessage());
        }
    }

    @Test
    void mergedAssignmentsStillRejectDuplicateExecutors()
    {
        JSONObject second = mergedMeasure().fluentPut("rowId", "second");
        JSONObject combined = new JSONObject().fluentPut("measures", JSONArray.of(mergedMeasure(), second));
        ServiceException error = assertThrows(ServiceException.class, () -> ReflectionTestUtils.invokeMethod(
                new SfRcaReportServiceImpl(), "validateCombinedAssignments", combined));
        assertEquals("措施执行人不能重复", error.getMessage());
    }

    @Test
    void invitedCoordinatorCanFillExecutionButCannotChangeJudgmentOrAssignments()
    {
        SfRcaReportServiceImpl service = new SfRcaReportServiceImpl();
        SfRcaReport current = mergedReport(true);
        JSONObject submitted = mergedMeasure().fluentPut("responsibleDeptId", 99L)
                .fluentPut("executorUserId", 99L).fluentPut("responsibilityContent", "越权判定")
                .fluentPut("content", "专员代填").fluentPut("planCompleteDate", "2026-11-05")
                .fluentPut("completionEvidence", "已验证");
        SfRcaReport incoming = new SfRcaReport();
        incoming.setFormJson(new JSONObject().fluentPut("combined",
                new JSONObject().fluentPut("measures", JSONArray.of(submitted))).toJSONString());
        ReflectionTestUtils.invokeMethod(service, "saveCombinedDraftForCoordinator", current, incoming);
        JSONObject row = JSON.parseObject(current.getFormJson()).getJSONObject("combined")
                .getJSONArray("measures").getJSONObject(0);
        assertEquals(10L, row.getLong("responsibleDeptId"));
        assertEquals(20L, row.getLong("executorUserId"));
        assertEquals("判定事项", row.getString("responsibilityContent"));
        assertEquals("专员代填", row.getString("content"));
    }

    @Test
    void withdrawalKeepsJudgmentAndClearsExecutionFields()
    {
        JSONObject row = mergedMeasure().fluentPut("content", "措施").fluentPut("planCompleteDate", "2026-11-05")
                .fluentPut("completionEvidence", "依据");
        JSONObject combined = new JSONObject().fluentPut("measures", JSONArray.of(row));
        ReflectionTestUtils.invokeMethod(new SfRcaReportServiceImpl(), "clearMeasureInvitationFill", combined);
        assertEquals("判定事项", row.getString("responsibilityContent"));
        assertEquals(10L, row.getLong("responsibleDeptId"));
        assertEquals(20L, row.getLong("executorUserId"));
        assertNull(row.getString("content"));
        assertNull(row.getString("planCompleteDate"));
        assertEquals("", row.getString("completionEvidence"));
        assertEquals(0, row.getIntValue("status"));
    }

    @Test
    void executorFillPreservesJudgmentAndRejectsOtherUsers()
    {
        SfRcaReportServiceImpl service = new SfRcaReportServiceImpl();
        SfRcaReport current = mergedReport(true);
        SfRcaMeasureFillSaveRequest.Row row = new SfRcaMeasureFillSaveRequest.Row();
        row.setRowId("measure-1");
        row.setContent("措施");
        row.setPlanCompleteDate("2026-11-05");
        row.setCompletionEvidence("依据");
        SfRcaMeasureFillSaveRequest request = new SfRcaMeasureFillSaveRequest();
        request.setMeasures(List.of(row));
        assertThrows(ServiceException.class,
                () -> ReflectionTestUtils.invokeMethod(service, "mergeMeasureFill", current, request, 99L, true));
        assertEquals(Boolean.TRUE,
                ReflectionTestUtils.invokeMethod(service, "mergeMeasureFill", current, request, 20L, true));
        JSONObject saved = JSON.parseObject(current.getFormJson()).getJSONObject("combined")
                .getJSONArray("measures").getJSONObject(0);
        assertEquals("判定事项", saved.getString("responsibilityContent"));
        ReflectionTestUtils.invokeMethod(service, "validateCombinedRows",
                JSON.parseObject(current.getFormJson()).getJSONObject("combined"));
    }

    @Test
    void singleTableNormalizationKeepsOnlyCurrentCombinedContract()
    {
        SfRcaReportServiceImpl service = new SfRcaReportServiceImpl();
        JSONObject normalized = ReflectionTestUtils.invokeMethod(service, "normalizeForm", new JSONObject());
        assertEquals(0, normalized.getJSONObject("combined").getJSONArray("measures").size());
        assertEquals(3, normalized.getJSONObject("combined").size());
    }

    @Test
    void reInvitationRejectsOldExecutorBatch()
    {
        SfRcaReport current = mergedReport(true);
        current.setStage(2);
        assertThrows(ServiceException.class, () -> ReflectionTestUtils.invokeMethod(
                new SfRcaReportServiceImpl(), "requireInvitationVersion", current, "combined", 1L));
        ReflectionTestUtils.invokeMethod(new SfRcaReportServiceImpl(), "requireInvitationVersion", current, "combined", 2L);
    }

    @Test
    void judgmentChangesInvalidateCoordinatorSnapshot()
    {
        SfRcaReportServiceImpl service = new SfRcaReportServiceImpl();
        SfRcaReport current = mergedReport(false);
        current.setStage(2);
        String original = ReflectionTestUtils.invokeMethod(service, "nodeEditVersion", current);
        SfRcaReport incoming = new SfRcaReport();
        incoming.setStage(2);
        incoming.setNodeEditVersion(original);
        JSONObject form = JSON.parseObject(current.getFormJson());
        form.getJSONObject("combined").getJSONArray("measures").getJSONObject(0)
                .put("responsibilityContent", "最新判定");
        current.setFormJson(form.toJSONString());
        assertThrows(ServiceException.class,
                () -> ReflectionTestUtils.invokeMethod(service, "requireNodeEditVersion", current, incoming));
    }

    /** 单条完成立即通知所有当前办理人，不等待本人其他措施办结；重复保存不重复通知。 */
    @Test
    void measureCompletionNotifiesPerRowBeforeWholeAssistTaskFinishes()
    {
        MeasureFillFixture fixture = new MeasureFillFixture();
        fixture.service.saveMeasureFill(1L, measureFill("依据", ""), "executor", 20L);
        assertEquals(2, fixture.notifications.size());
        assertEquals(List.of(40L, 41L), fixture.notifications.stream().map(SysBusinessNotification::getRecipientUserId).toList());
        assertEquals(fixture.notifications.get(0).getBusinessKey(), fixture.notifications.get(1).getBusinessKey());
        assertTrue(fixture.notifications.get(0).getContent().contains("意见整改单【RCA-TEST-001】执行人执行人员已完成第1条"));
        JSONObject payload = JSON.parseObject(fixture.notifications.get(0).getPayloadJson());
        assertEquals("measure-1", payload.getString("rowId"));
        assertEquals(20L, payload.getLong("executorUserId"));
        assertEquals(2L, payload.getLong("invitationVersion"));
        assertEquals("RCA_MEASURE_FILL_COMPLETED", fixture.notifications.get(0).getRuleCode());
        assertTrue(fixture.notifications.get(0).getBusinessKey().length() <= 128);
        assertEquals(0, fixture.assist.getTaskStatus());
        fixture.service.saveMeasureFill(1L, measureFill("依据修改", ""), "executor", 20L);
        assertEquals(2, fixture.notifications.size());
        verify(fixture.workflow, times(1)).selectCurrentRcaMeasureHandlers(10L, 2, 3);
        verify(fixture.workflow, never()).finishRcaAssistFillTasks(anyLong(), anyInt(), any(), any(), any(), any(), any());
    }

    /** 已办协填仍可回改；每次重新完成生成新事件，同次多行完成只查一次办理人。 */
    @Test
    void recompletingDoneMeasureCreatesAnotherEventAndUsesCurrentHandlers()
    {
        MeasureFillFixture fixture = new MeasureFillFixture();
        fixture.service.saveMeasureFill(1L, measureFill("依据一", "依据二"), "executor", 20L);
        assertEquals(4, fixture.notifications.size());
        assertEquals(1, fixture.assist.getTaskStatus());
        String firstEvent = fixture.notifications.get(0).getBusinessKey();
        assertNotEquals(firstEvent, fixture.notifications.get(2).getBusinessKey());
        verify(fixture.workflow, times(1)).selectCurrentRcaMeasureHandlers(10L, 2, 3);
        fixture.service.saveMeasureFill(1L, measureFill("", "依据二"), "executor", 20L);
        assertEquals(4, fixture.notifications.size());
        when(fixture.workflow.selectCurrentRcaMeasureHandlers(10L, 2, 3)).thenReturn(List.of(measureHandler(42L)));
        fixture.service.saveMeasureFill(1L, measureFill("再次完成", "依据二"), "executor", 20L);
        assertEquals(5, fixture.notifications.size());
        assertEquals(42L, fixture.notifications.get(4).getRecipientUserId());
        assertNotEquals(firstEvent, fixture.notifications.get(4).getBusinessKey());
        assertEquals(1, fixture.assist.getTaskStatus());
    }

    /** 旧自动保存同样检测状态变化；空白依据不能使状态完成。 */
    @Test
    void legacyAutosaveAlsoNotifiesButBlankEvidenceDoesNot()
    {
        MeasureFillFixture fixture = new MeasureFillFixture();
        SfRcaMeasureExecutionAutosaveRequest request = new SfRcaMeasureExecutionAutosaveRequest();
        request.setStage(2);
        request.setInvitationVersion(2L);
        SfRcaMeasureExecutionAutosaveRequest.Row row = new SfRcaMeasureExecutionAutosaveRequest.Row();
        row.setRowId("measure-1");
        row.setContent("措施");
        row.setPlanCompleteDate("2026-11-05");
        row.setCompletionEvidence("  \n ");
        request.setMeasures(List.of(row));
        fixture.service.autosaveMeasureExecution(1L, request, "executor", 20L);
        assertTrue(fixture.notifications.isEmpty());
        row.setCompletionEvidence("执行完成");
        fixture.service.autosaveMeasureExecution(1L, request, "executor", 20L);
        fixture.service.autosaveMeasureExecution(1L, request, "executor", 20L);
        assertEquals(2, fixture.notifications.size());
    }

    /** 附件确实上传后才完成；上传失败或伪造路径必须在任何通知和业务更新前被拒绝。 */
    @Test
    void attachmentEvidenceRequiresAnExistingUpload(@TempDir Path profile) throws Exception
    {
        String previousProfile = LiangYuConfig.getProfile();
        new LiangYuConfig().setProfile(profile.toString());
        try
        {
            Path attachment = profile.resolve("upload/rca-evidence.txt");
            Files.createDirectories(attachment.getParent());
            Files.writeString(attachment, "已完成");
            MeasureFillFixture fixture = new MeasureFillFixture();
            SfRcaMeasureFillSaveRequest request = measureFill("", "");
            request.getMeasures().get(0).setCompletionAttachments(JSONArray.of(new JSONObject()
                    .fluentPut("fileName", "/profile/upload/rca-evidence.txt").fluentPut("name", "依据.txt")));
            // HTTP 使用 Jackson 反序列化，不能只用手工构造的 JSONObject 代替真实请求。
            SfRcaMeasureFillSaveRequest httpRequest = JsonMapper.builder().build()
                    .readValue(JSON.toJSONString(request), SfRcaMeasureFillSaveRequest.class);
            fixture.service.saveMeasureFill(1L, httpRequest, "executor", 20L);
            assertEquals(2, fixture.notifications.size());
            MeasureFillFixture invalid = new MeasureFillFixture();
            request.getMeasures().get(0).getCompletionAttachments().getJSONObject(0)
                    .put("fileName", "/profile/upload/missing.txt");
            assertThrows(ServiceException.class, () -> invalid.service.saveMeasureFill(1L, request, "executor", 20L));
            assertTrue(invalid.notifications.isEmpty());
            verify(invalid.mapper, never()).updateRcaReport(any());
        }
        finally { new LiangYuConfig().setProfile(previousProfile); }
    }

    /** 已上传的 Word、Excel、PDF 元数据经真实 JSON 绑定后仍可在各类 RCA 附件中保存。 */
    @ParameterizedTest
    @CsvSource({ "doc,分析人员", "xlsx,根本原因", "pdf,完成依据" })
    void httpAttachmentObjectsAreAccepted(String extension, String label, @TempDir Path profile) throws Exception
    {
        String previousProfile = LiangYuConfig.getProfile();
        new LiangYuConfig().setProfile(profile.toString());
        try
        {
            Path file = profile.resolve("upload/中文附件." + extension);
            Files.createDirectories(file.getParent());
            Files.writeString(file, "附件内容");
            String resource = "/profile/upload/中文附件." + extension;
            SfRcaAnalysisFillSaveRequest request = JsonMapper.builder().build().readValue(
                    new JSONObject().fluentPut("attachments", JSONArray.of(new JSONObject()
                            .fluentPut("fileName", resource).fluentPut("url", "https://untrusted.example/file")))
                            .toJSONString(), SfRcaAnalysisFillSaveRequest.class);
            assertFalse(request.getAttachments().get(0) instanceof JSONObject);
            ReflectionTestUtils.invokeMethod(new SfRcaReportServiceImpl(), "validateRcaAttachments",
                    request.getAttachments(), label);
            assertEquals(resource, request.getAttachments().getJSONObject(0).getString("url"));
            request.getAttachments().getJSONObject(0).put("previewFileName", "https://untrusted.example/preview.pdf");
            assertThrows(ServiceException.class, () -> ReflectionTestUtils.invokeMethod(new SfRcaReportServiceImpl(),
                    "validateRcaAttachments", request.getAttachments(), label));
        }
        finally { new LiangYuConfig().setProfile(previousProfile); }
    }

    /** 共享附件比较兼容 HTTP Map 与库存 JSONObject，并继续阻止并发覆盖和非法路径。 */
    @Test
    void httpSharedAttachmentSnapshotsRetainConflictProtection(@TempDir Path profile) throws Exception
    {
        String previousProfile = LiangYuConfig.getProfile();
        new LiangYuConfig().setProfile(profile.toString());
        try
        {
            Files.createDirectories(profile.resolve("upload"));
            Files.writeString(profile.resolve("upload/shared.txt"), "共享附件");
            SfRcaAnalysisFillSaveRequest request = JsonMapper.builder().build().readValue("""
                    {"rootCauseAttachments":[{"fileName":"/profile/upload/shared.txt","name":"共享.txt"}],
                     "originalRootCauseAttachments":[]}
                    """, SfRcaAnalysisFillSaveRequest.class);
            SfRcaReportServiceImpl service = new SfRcaReportServiceImpl();
            JSONObject analysis = new JSONObject();
            ReflectionTestUtils.invokeMethod(service, "mergeSharedAnalysisAttachments", analysis,
                    request.getRootCauseAttachments(), request.getOriginalRootCauseAttachments());
            assertEquals(1, analysis.getJSONArray("rootCauseAttachments").size());
            // 原值来自 HTTP Map、当前值来自库存 JSONObject，仅 URL 不同不构成修改。
            SfRcaAnalysisFillSaveRequest unchanged = JsonMapper.builder().build().readValue("""
                    {"rootCauseAttachments":[{"fileName":"/profile/upload/shared.txt","name":"共享.txt","url":"client-url"}],
                     "originalRootCauseAttachments":[{"fileName":"/profile/upload/shared.txt","name":"共享.txt"}]}
                    """, SfRcaAnalysisFillSaveRequest.class);
            analysis = JSON.parseObject(analysis.toJSONString());
            ReflectionTestUtils.invokeMethod(service, "mergeSharedAnalysisAttachments", analysis,
                    unchanged.getRootCauseAttachments(), unchanged.getOriginalRootCauseAttachments());
            JSONObject currentAnalysis = analysis;
            assertThrows(ServiceException.class, () -> ReflectionTestUtils.invokeMethod(service,
                    "mergeSharedAnalysisAttachments", currentAnalysis, JSONArray.of(new JSONObject()
                            .fluentPut("fileName", "/profile/upload/shared.txt").fluentPut("name", "他人修改.txt")), new JSONArray()));
        }
        finally { new LiangYuConfig().setProfile(previousProfile); }
    }

    /** 兼容 JSON 对象不等于放宽校验：畸形项、外部地址、目录穿越和不存在文件仍拒绝。 */
    @ParameterizedTest
    @org.junit.jupiter.params.provider.ValueSource(strings = {
            "null", "1", "\"invalid\"", "[]", "{}",
            "{\"fileName\":\"https://untrusted.example/file.txt\"}",
            "{\"fileName\":\"/profile/upload/../file.txt\"}",
            "{\"fileName\":\"/profile/upload/missing.txt\"}"
    })
    void invalidHttpAttachmentsRemainRejected(String item, @TempDir Path profile) throws Exception
    {
        String previousProfile = LiangYuConfig.getProfile();
        new LiangYuConfig().setProfile(profile.toString());
        try
        {
            SfRcaAnalysisFillSaveRequest request = JsonMapper.builder().build().readValue(
                    "{\"attachments\":[" + item + "]}", SfRcaAnalysisFillSaveRequest.class);
            assertThrows(ServiceException.class, () -> ReflectionTestUtils.invokeMethod(new SfRcaReportServiceImpl(),
                    "validateRcaAttachments", request.getAttachments(), "分析人员"));
        }
        finally { new LiangYuConfig().setProfile(previousProfile); }
    }

    /** 过期批次、无本人协填任务、当前节点无办理人时都不能产生完成通知。 */
    @Test
    void invalidInvitationOrExecutorCannotSendCompletionNotifications()
    {
        MeasureFillFixture fixture = new MeasureFillFixture();
        SfRcaMeasureFillSaveRequest request = measureFill("依据", "");
        request.setInvitationVersion(1L);
        assertThrows(ServiceException.class, () -> fixture.service.saveMeasureFill(1L, request, "executor", 20L));
        request.setInvitationVersion(2L);
        assertThrows(ServiceException.class, () -> fixture.service.saveMeasureFill(1L, request, "other", 99L));
        assertThrows(ServiceException.class, () -> fixture.service.saveMeasureFill(1L, request, "handler", 40L));
        assertTrue(fixture.notifications.isEmpty());
        verify(fixture.mapper, never()).updateRcaReport(any());
        fixture.assist.setTaskStatus(3);
        assertThrows(ServiceException.class, () -> fixture.service.saveMeasureFill(1L, request, "executor", 20L));
        fixture.assist.setTaskStatus(0);
        when(fixture.workflow.selectCurrentRcaMeasureHandlers(10L, 2, 3)).thenReturn(List.of());
        assertThrows(ServiceException.class, () -> fixture.service.saveMeasureFill(1L, request, "executor", 20L));
        assertTrue(fixture.notifications.isEmpty());
    }

    /** 正文代填仍只保存原有字段，不进入执行人完成消息分支。 */
    @Test
    void coordinatorDraftDoesNotNotifyMeasureCompletion()
    {
        MeasureFillFixture fixture = new MeasureFillFixture();
        SfRcaReport submitted = new SfRcaReport();
        JSONObject form = JSON.parseObject(fixture.report.getFormJson());
        form.getJSONObject("combined").getJSONArray("measures").getJSONObject(0).put("completionEvidence", "代填依据");
        submitted.setFormJson(form.toJSONString());
        ReflectionTestUtils.invokeMethod(fixture.service, "saveCombinedDraftForCoordinator", fixture.report, submitted);
        assertTrue(fixture.notifications.isEmpty());
        verify(fixture.workflow, never()).selectCurrentRcaMeasureHandlers(anyLong(), anyInt(), anyInt());
    }

    /** 两条本人措施用于验证单行通知与整人协填待办互相独立。 */
    private SfRcaMeasureFillSaveRequest measureFill(String firstEvidence, String secondEvidence)
    {
        SfRcaMeasureFillSaveRequest request = new SfRcaMeasureFillSaveRequest();
        request.setStage(2);
        request.setInvitationVersion(2L);
        List<SfRcaMeasureFillSaveRequest.Row> rows = new ArrayList<>();
        for (String evidence : List.of(firstEvidence, secondEvidence))
        {
            SfRcaMeasureFillSaveRequest.Row row = new SfRcaMeasureFillSaveRequest.Row();
            row.setRowId("measure-" + (rows.size() + 1));
            row.setContent("措施");
            row.setPlanCompleteDate("2026-11-05");
            row.setCompletionEvidence(evidence);
            rows.add(row);
        }
        request.setMeasures(rows);
        return request;
    }

    private static SysWorkflowTask measureHandler(Long id)
    {
        SysWorkflowTask handler = new SysWorkflowTask();
        handler.setAssigneeUserId(id);
        handler.setAssigneeUserName("办理人" + id);
        return handler;
    }

    /** 内存中的锁定单据和协填待办，服务层保存链路使用真实字段合并与权限判断。 */
    private class MeasureFillFixture
    {
        final SfRcaReportServiceImpl service = spy(new SfRcaReportServiceImpl());
        final SfRcaReportMapper mapper = mock(SfRcaReportMapper.class);
        final ISysWorkflowInstanceService workflow = mock(ISysWorkflowInstanceService.class);
        final SfRcaReport report = mergedReport(true);
        final SysWorkflowTask assist = new SysWorkflowTask();
        final List<SysBusinessNotification> notifications = new ArrayList<>();

        MeasureFillFixture()
        {
            report.setReportId(1L);
            report.setReportNo("RCA-TEST-001");
            report.setStage(2);
            report.setWorkflowInstanceId(10L);
            JSONObject form = JSON.parseObject(report.getFormJson());
            JSONArray rows = form.getJSONObject("combined").getJSONArray("measures");
            rows.getJSONObject(0).put("executorUserName", "执行人员");
            rows.add(JSON.parseObject(rows.getJSONObject(0).toJSONString()).fluentPut("rowId", "measure-2"));
            report.setFormJson(form.toJSONString());
            ReflectionTestUtils.setField(service, "reportMapper", mapper);
            ReflectionTestUtils.setField(service, "workflowInstanceService", workflow);
            ISysNotificationService notificationService = mock(ISysNotificationService.class);
            ReflectionTestUtils.setField(service, "notificationService", notificationService);
            doAnswer(call -> { notifications.add(call.getArgument(0)); return null; })
                    .when(notificationService).saveBusinessNotification(any());
            when(mapper.selectRcaReportByIdForUpdate(1L)).thenReturn(report);
            doReturn(report).when(service).selectRcaReportById(1L, 20L);
            SysWorkflowInstance instance = new SysWorkflowInstance();
            instance.setInstanceId(10L);
            instance.setCurrentNodeIndex(2);
            instance.setCurrentNodeRound(3);
            when(workflow.selectWorkflowInstanceById(10L)).thenReturn(instance);
            assist.setRecordType(2);
            assist.setActionCode("measureFill");
            assist.setAssigneeUserId(20L);
            assist.setNodeRound(3);
            assist.setTaskStatus(0);
            when(workflow.selectWorkflowTaskHistory(10L)).thenReturn(List.of(assist));
            when(workflow.selectCurrentRcaMeasureHandlers(10L, 2, 3)).thenReturn(List.of(measureHandler(40L), measureHandler(41L)));
            doAnswer(call -> { assist.setTaskStatus(1); return 1; })
                    .when(workflow).finishRcaAssistFillTasks(anyLong(), anyInt(), any(), any(), any(), any(), any());
        }
    }

    /** 合并表夹具只含专员分派字段，不依赖已删除的 A 表。 */
    private JSONObject mergedMeasure()
    {
        return new JSONObject().fluentPut("rowId", "measure-1").fluentPut("responsibleDeptId", 10L)
                .fluentPut("executorUserId", 20L).fluentPut("responsibilityContent", "判定事项");
    }

    private SfRcaReport mergedReport(boolean invited)
    {
        SfRcaReport report = new SfRcaReport();
        report.setFormJson(new JSONObject().fluentPut("combined", new JSONObject()
                .fluentPut("measureInvited", invited).fluentPut("invitationVersion", 2L)
                .fluentPut("measures", JSONArray.of(mergedMeasure()))).toJSONString());
        return report;
    }
}
