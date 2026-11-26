package com.liangyu.system.service.impl;

import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.liangyu.system.domain.SfInternalWitnessPlan;
import com.liangyu.system.domain.SfWitnessNotice;
import com.liangyu.system.enums.SfInternalWitnessPlanStatus;
import com.liangyu.system.enums.SfWitnessNoticeStatus;
import com.liangyu.system.mapper.SfWitnessNoticeMapper;
import com.liangyu.system.service.ISysNotificationService;
import java.util.Date;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

/** 验证见证通知事实到厂内见证计划状态的唯一换算规则。 */
class SfWitnessNoticeInternalPlanStateTest
{
    private static final Long PLAN_ID = 6L;

    private SfWitnessNoticeServiceImpl service;
    private SfWitnessNoticeMapper mapper;
    private ISysNotificationService notificationService;

    @BeforeEach
    void setUp()
    {
        service = new SfWitnessNoticeServiceImpl();
        mapper = mock(SfWitnessNoticeMapper.class);
        notificationService = mock(ISysNotificationService.class);
        ReflectionTestUtils.setField(service, "witnessNoticeMapper", mapper);
        ReflectionTestUtils.setField(service, "notificationService", notificationService);
        when(mapper.selectInternalWitnessPlanByIdForUpdate(PLAN_ID))
                .thenReturn(plan(SfInternalWitnessPlanStatus.NOTICE_READY.getCode()));
        when(mapper.updateInternalWitnessNoticeLink(org.mockito.ArgumentMatchers.eq(PLAN_ID),
                org.mockito.ArgumentMatchers.any(), org.mockito.ArgumentMatchers.anyString(),
                org.mockito.ArgumentMatchers.anyInt(), org.mockito.ArgumentMatchers.anyString())).thenReturn(1);
        when(mapper.clearInternalWitnessNoticeLink(org.mockito.ArgumentMatchers.eq(PLAN_ID),
                org.mockito.ArgumentMatchers.anyInt(), org.mockito.ArgumentMatchers.anyString())).thenReturn(1);
    }

    @Test
    void draftNoticeMovesPlanToWaitingExecution()
    {
        SfWitnessNotice draft = notice(10L, SfWitnessNoticeStatus.DRAFT.getCode(), "JZTZ-DRAFT");
        when(mapper.selectOngoingWitnessNoticeByInternalPlanId(PLAN_ID)).thenReturn(draft);
        when(mapper.selectLatestWitnessNoticeByInternalPlanId(PLAN_ID)).thenReturn(draft);

        reconcile();

        verify(mapper).ensureOngoingInternalPlanActiveKey(PLAN_ID, "IWP:6");
        verify(mapper).updateInternalWitnessNoticeLink(PLAN_ID, draft.getWitnessDate(), "JZTZ-DRAFT",
                SfInternalWitnessPlanStatus.WAIT_EXECUTION.getCode(), "tester");
    }

    @Test
    void unqualifiedNoticeRequiresReissueInsteadOfCompletingPlan()
    {
        SfWitnessNotice failed = notice(15L, SfWitnessNoticeStatus.UNQUALIFIED.getCode(), "JZTZ-FAILED");
        when(mapper.selectLatestWitnessNoticeByInternalPlanId(PLAN_ID)).thenReturn(failed);
        reconcile();
        verify(mapper).updateInternalWitnessNoticeLink(PLAN_ID, failed.getWitnessDate(), "JZTZ-FAILED",
                SfInternalWitnessPlanStatus.REISSUE_REQUIRED.getCode(), "tester");
    }

    @Test
    void reissueDraftRetainsRedRowUntilSubmitted()
    {
        SfWitnessNotice draft = notice(16L, SfWitnessNoticeStatus.DRAFT.getCode(), "JZTZ-V2");
        draft.setPreviousNoticeId(15L);
        when(mapper.selectOngoingWitnessNoticeByInternalPlanId(PLAN_ID)).thenReturn(draft);
        when(mapper.selectLatestWitnessNoticeByInternalPlanId(PLAN_ID)).thenReturn(draft);
        reconcile();
        verify(mapper).updateInternalWitnessNoticeLink(PLAN_ID, draft.getWitnessDate(), "JZTZ-V2",
                SfInternalWitnessPlanStatus.REISSUE_REQUIRED.getCode(), "tester");
    }

    @Test
    void submittedReissueReturnsToExecuting()
    {
        SfWitnessNotice current = notice(16L, SfWitnessNoticeStatus.PROCESSING.getCode(), "JZTZ-V2");
        current.setPreviousNoticeId(15L);
        when(mapper.selectOngoingWitnessNoticeByInternalPlanId(PLAN_ID)).thenReturn(current);
        when(mapper.selectLatestWitnessNoticeByInternalPlanId(PLAN_ID)).thenReturn(current);
        reconcile();
        verify(mapper).updateInternalWitnessNoticeLink(PLAN_ID, current.getWitnessDate(), "JZTZ-V2",
                SfInternalWitnessPlanStatus.EXECUTING.getCode(), "tester");
    }

    /** 不合格结束只改读侧展示，阶段编码保留执行阶段，其他状态仍取实例节点名和真实进度。 */
    @Test
    void unqualifiedNoticeDisplaysEndedStageWithFullProgress()
    {
        java.util.Map<Integer, String> labels = java.util.Map.of(2, "内部出席安排及见证执行");
        SfWitnessNotice failed = notice(15L, SfWitnessNoticeStatus.UNQUALIFIED.getCode(), "JZTZ-FAILED");
        failed.setStage(com.liangyu.system.enums.SfWitnessNoticeStage.EXECUTION.getCode());
        failed.setProgress(50);
        failed.setCurrentNodeName("内部出席安排及见证执行");
        ReflectionTestUtils.invokeMethod(service, "fillLabels", failed, labels);
        org.junit.jupiter.api.Assertions.assertEquals("不合格结束", failed.getStageLabel());
        org.junit.jupiter.api.Assertions.assertEquals(100, failed.getProgress());
        org.junit.jupiter.api.Assertions.assertEquals(com.liangyu.system.enums.SfWitnessNoticeStage.EXECUTION.getCode(), failed.getStage());

        SfWitnessNotice running = notice(16L, SfWitnessNoticeStatus.PROCESSING.getCode(), "JZTZ-RUNNING");
        running.setStage(com.liangyu.system.enums.SfWitnessNoticeStage.EXECUTION.getCode());
        running.setProgress(50);
        ReflectionTestUtils.invokeMethod(service, "fillLabels", running, labels);
        org.junit.jupiter.api.Assertions.assertEquals("内部出席安排及见证执行", running.getStageLabel());
        org.junit.jupiter.api.Assertions.assertEquals(50, running.getProgress());
    }

    @Test
    void endedBatchMembersDoNotBlockRemainingNotices()
    {
        SfWitnessNotice failed = notice(15L, SfWitnessNoticeStatus.UNQUALIFIED.getCode(), "JZTZ-FAILED");
        failed.setStage(com.liangyu.system.enums.SfWitnessNoticeStage.EXECUTION.getCode());
        SfWitnessNotice active = notice(16L, SfWitnessNoticeStatus.PROCESSING.getCode(), "JZTZ-ACTIVE");
        active.setStage(com.liangyu.system.enums.SfWitnessNoticeStage.CLOSE.getCode());
        ReflectionTestUtils.invokeMethod(service, "requireBatchAligned", java.util.List.of(failed, active));
        org.junit.jupiter.api.Assertions.assertTrue(SfWitnessNoticeStatus.terminalStatuses().contains(4));
    }

    @Test
    void supplierIssuePermissionCannotReissueInternalNotice()
    {
        SfWitnessNotice failed = notice(15L, SfWitnessNoticeStatus.UNQUALIFIED.getCode(), "JZTZ-FAILED");
        failed.setRevisionRootId(15L);
        when(mapper.selectNoticeVersions(15L)).thenReturn(java.util.List.of(failed));
        try (var security = org.mockito.Mockito.mockStatic(com.liangyu.common.utils.SecurityUtils.class))
        {
            security.when(() -> com.liangyu.common.utils.SecurityUtils.hasPermi("planManagement:supplierWitnessPlan:notice"))
                    .thenReturn(true);
            org.junit.jupiter.api.Assertions.assertThrows(com.liangyu.common.exception.ServiceException.class,
                    () -> ReflectionTestUtils.invokeMethod(service, "requireReissuable", failed));
            failed.setInternalPlanId(null);
            failed.setSupplierPlanId(8L);
            ReflectionTestUtils.invokeMethod(service, "requireReissuable", failed);
        }
    }

    @Test
    void processingNoticeMovesPlanToExecuting()
    {
        SfWitnessNotice processing = notice(11L, SfWitnessNoticeStatus.PROCESSING.getCode(), "JZTZ-RUNNING");
        when(mapper.selectOngoingWitnessNoticeByInternalPlanId(PLAN_ID)).thenReturn(processing);
        when(mapper.selectLatestWitnessNoticeByInternalPlanId(PLAN_ID)).thenReturn(processing);

        reconcile();

        verify(mapper).updateInternalWitnessNoticeLink(PLAN_ID, processing.getWitnessDate(), "JZTZ-RUNNING",
                SfInternalWitnessPlanStatus.EXECUTING.getCode(), "tester");
    }

    @Test
    void closedNoticeMovesPlanToNoticeCompletedWithoutSatisfactionNotification()
    {
        SfWitnessNotice closed = notice(12L, SfWitnessNoticeStatus.CLOSED.getCode(), "JZTZ-CLOSED");
        when(mapper.selectLatestWitnessNoticeByInternalPlanId(PLAN_ID)).thenReturn(closed);

        reconcile();

        verify(mapper).updateInternalWitnessNoticeLink(PLAN_ID, closed.getWitnessDate(), "JZTZ-CLOSED",
                SfInternalWitnessPlanStatus.NOTICE_COMPLETED.getCode(), "tester");
        verify(notificationService, never()).notifyInternalWitnessJobManuallyClosed("JOB-1", PLAN_ID, "tester");
    }

    @Test
    void terminatedNoticeMovesPlanToNoticeCompleted()
    {
        SfWitnessNotice terminated = notice(13L, SfWitnessNoticeStatus.TERMINATED.getCode(), "JZTZ-TERMINATED");
        when(mapper.selectLatestWitnessNoticeByInternalPlanId(PLAN_ID)).thenReturn(terminated);

        reconcile();

        verify(mapper).updateInternalWitnessNoticeLink(PLAN_ID, terminated.getWitnessDate(), "JZTZ-TERMINATED",
                SfInternalWitnessPlanStatus.NOTICE_COMPLETED.getCode(), "tester");
    }

    @Test
    void deletingReopenedDraftRestoresLatestClosedHistory()
    {
        SfWitnessNotice closed = notice(9L, SfWitnessNoticeStatus.CLOSED.getCode(), "JZTZ-HISTORY");
        when(mapper.selectInternalWitnessPlanByIdForUpdate(PLAN_ID))
                .thenReturn(plan(SfInternalWitnessPlanStatus.WAIT_EXECUTION.getCode()));
        when(mapper.selectLatestWitnessNoticeByInternalPlanId(PLAN_ID)).thenReturn(closed);

        reconcile();

        verify(mapper).updateInternalWitnessNoticeLink(PLAN_ID, closed.getWitnessDate(), "JZTZ-HISTORY",
                SfInternalWitnessPlanStatus.NOTICE_COMPLETED.getCode(), "tester");
    }

    @Test
    void noRemainingNoticeClearsExecutionStateAndDanglingLink()
    {
        when(mapper.selectInternalWitnessPlanByIdForUpdate(PLAN_ID))
                .thenReturn(plan(SfInternalWitnessPlanStatus.EXECUTING.getCode()));

        reconcile();

        verify(mapper).clearInternalWitnessNoticeLink(PLAN_ID,
                SfInternalWitnessPlanStatus.NOTICE_READY.getCode(), "tester");
    }

    @Test
    void manuallyClosedPlanIsNeverOverwrittenByNoticeFacts()
    {
        when(mapper.selectInternalWitnessPlanByIdForUpdate(PLAN_ID))
                .thenReturn(plan(SfInternalWitnessPlanStatus.MANUALLY_CLOSED.getCode()));
        when(mapper.selectOngoingWitnessNoticeByInternalPlanId(PLAN_ID))
                .thenReturn(notice(14L, SfWitnessNoticeStatus.PROCESSING.getCode(), "JZTZ-LATE"));

        reconcile();

        verify(mapper, never()).updateInternalWitnessNoticeLink(
                org.mockito.ArgumentMatchers.anyLong(), org.mockito.ArgumentMatchers.any(),
                org.mockito.ArgumentMatchers.anyString(), org.mockito.ArgumentMatchers.anyInt(),
                org.mockito.ArgumentMatchers.anyString());
        verify(mapper, never()).clearInternalWitnessNoticeLink(
                org.mockito.ArgumentMatchers.anyLong(), org.mockito.ArgumentMatchers.anyInt(),
                org.mockito.ArgumentMatchers.anyString());
    }

    @Test
    void closeDefaultsDistinguishFirstAndRepeatedAttemptsAndNonQualifiedConclusions()
    {
        for (int result : java.util.List.of(1, 2, 3))
        {
            SfWitnessNotice first = notice(20L, 1, "FIRST");
            first.setStage(com.liangyu.system.enums.SfWitnessNoticeStage.CLOSE.getCode());
            first.setWitnessResult(result);
            ReflectionTestUtils.invokeMethod(service, "initializeInternalCloseFields", first);
            org.junit.jupiter.api.Assertions.assertEquals(result == 1 ? 1 : 2, first.getWitnessStatus());
            org.junit.jupiter.api.Assertions.assertEquals(0, first.getIsOverPoint());
        }
        when(mapper.hasPriorInternalExecution(PLAN_ID, 21L)).thenReturn(true);
        SfWitnessNotice repeated = notice(21L, 1, "REPEATED");
        repeated.setStage(com.liangyu.system.enums.SfWitnessNoticeStage.CLOSE.getCode());
        repeated.setWitnessResult(1);
        ReflectionTestUtils.invokeMethod(service, "initializeInternalCloseFields", repeated);
        org.junit.jupiter.api.Assertions.assertEquals(2, repeated.getWitnessStatus());
    }

    @Test
    void closeDefaultsPreserveManualChoicesAfterRejectionAndResubmission()
    {
        SfWitnessNotice notice = notice(22L, 1, "MANUAL");
        notice.setStage(com.liangyu.system.enums.SfWitnessNoticeStage.CLOSE.getCode());
        notice.setWitnessResult(2);
        notice.setWitnessStatus(1);
        notice.setIsOverPoint(1);
        ReflectionTestUtils.invokeMethod(service, "initializeInternalCloseFields", notice);
        org.junit.jupiter.api.Assertions.assertEquals(1, notice.getWitnessStatus());
        org.junit.jupiter.api.Assertions.assertEquals(1, notice.getIsOverPoint());
        verify(mapper, never()).hasPriorInternalExecution(PLAN_ID, 22L);
    }

    @Test
    void onlyInternalCloseNodeCanChangeAuditFields()
    {
        SfWitnessNotice stored = notice(23L, 1, "SECURITY");
        stored.setStage(com.liangyu.system.enums.SfWitnessNoticeStage.EXECUTION.getCode());
        stored.setWitnessStatus(2);
        stored.setIsOverPoint(0);
        SfWitnessNotice forged = new SfWitnessNotice();
        forged.setWitnessStatus(1);
        forged.setIsOverPoint(1);
        ReflectionTestUtils.invokeMethod(service, "mergeStableFields", forged, stored);
        org.junit.jupiter.api.Assertions.assertEquals(2, forged.getWitnessStatus());
        org.junit.jupiter.api.Assertions.assertEquals(0, forged.getIsOverPoint());
        stored.setStage(com.liangyu.system.enums.SfWitnessNoticeStage.CLOSE.getCode());
        forged.setWitnessStatus(1);
        forged.setIsOverPoint(1);
        ReflectionTestUtils.invokeMethod(service, "mergeStableFields", forged, stored);
        org.junit.jupiter.api.Assertions.assertEquals(1, forged.getWitnessStatus());
        org.junit.jupiter.api.Assertions.assertEquals(1, forged.getIsOverPoint());
        stored.setInternalPlanId(null);
        stored.setSupplierPlanId(1L);
        ReflectionTestUtils.invokeMethod(service, "mergeStableFields", forged, stored);
        org.junit.jupiter.api.Assertions.assertEquals(2, forged.getWitnessStatus());
        org.junit.jupiter.api.Assertions.assertEquals(0, forged.getIsOverPoint());
    }

    @Test
    void batchAuditUsesEachMemberRatherThanTheCommonAnchor()
    {
        var workflow = mock(com.liangyu.system.service.ISysWorkflowInstanceService.class);
        ReflectionTestUtils.setField(service, "workflowInstanceService", workflow);
        var instance = new com.liangyu.system.domain.SysWorkflowInstance();
        instance.setInstanceId(100L);
        instance.setInstanceStatus(0);
        instance.setCurrentNodeIndex(4);
        instance.setCurrentNodeRound(1);
        instance.setCurrentNodeCode("CLOSE");
        instance.setConfigSnapshot("{\"nodes\":[{\"type\":0},{\"type\":0},{\"type\":0},{\"type\":0},{\"nodeCode\":\"CLOSE\",\"name\":\"审核关闭\",\"type\":1,\"signMode\":0,\"sectionKeys\":[\"notice_close\"]}]}");
        when(workflow.selectWorkflowInstanceById(100L)).thenReturn(instance);
        SfWitnessNotice common = notice(24L, 1, "ANCHOR");
        common.setWitnessStatus(1);
        common.setIsOverPoint(0);
        for (int value : java.util.List.of(1, 2))
        {
            SfWitnessNotice stored = notice(24L + value, 1, "MEMBER");
            stored.setWorkflowInstanceId(100L);
            SfWitnessNotice row = new SfWitnessNotice();
            row.setWitnessStatus(value);
            row.setIsOverPoint(1);
            SfWitnessNotice result = ReflectionTestUtils.invokeMethod(service, "batchPayload", stored, common, row, common, 7L);
            org.junit.jupiter.api.Assertions.assertEquals(value, result.getWitnessStatus());
            org.junit.jupiter.api.Assertions.assertEquals(1, result.getIsOverPoint());
        }
    }

    /** 再开准备页没有通知ID或来源待办，生成只能返回草稿，不能创建通知、占号或同步来源状态。 */
    @Test
    void documentGenerationCanUseUnsavedReopenedSourceWithoutWriting()
    {
        var workflow = mock(com.liangyu.system.service.ISysWorkflowInstanceService.class);
        ReflectionTestUtils.setField(service, "workflowInstanceService", workflow);
        when(mapper.selectInternalWitnessPlanById(PLAN_ID)).thenReturn(plan(5));
        SfWitnessNotice screen = new SfWitnessNotice();
        screen.setInternalPlanId(PLAN_ID);
        screen.setComponentName("未保存部件");
        screen.setJobNo("SCREEN-JOB");
        screen.setFormJson("{\"witnessLocation\":\"未保存地点\"}");
        SfWitnessNotice prepared = service.prepareDocumentNotice(screen, "tester", 7L, true);
        org.junit.jupiter.api.Assertions.assertNull(prepared.getNoticeId());
        org.junit.jupiter.api.Assertions.assertTrue(com.liangyu.common.utils.StringUtils.isBlank(prepared.getNoticeNo()));
        org.junit.jupiter.api.Assertions.assertEquals("SCREEN-JOB", prepared.getJobNo());
        org.junit.jupiter.api.Assertions.assertEquals("未保存部件", prepared.getComponentName());
        org.junit.jupiter.api.Assertions.assertTrue(prepared.getFormJson().contains("未保存地点"));
        verify(mapper, never()).insertWitnessNotice(org.mockito.ArgumentMatchers.any());
        org.mockito.Mockito.verifyNoInteractions(notificationService);
        org.junit.jupiter.api.Assertions.assertThrows(com.liangyu.common.exception.ServiceException.class,
                () -> service.prepareDocumentNotice(screen, "tester", 7L, false));
    }

    /** 未启动草稿取值沿用暂存权限，不把首节点提交资格误作编辑资格，且不改写原对象。 */
    @Test
    void documentGenerationIncludesUnsavedDraftOnlyWithDraftEditPermission()
    {
        SfWitnessNotice stored = notice(24L, 0, "NOTICE-24");
        stored.setJobNo("STORED-JOB");
        stored.setFormJson("{}");
        stored.setCategoryType(0);
        stored.setProductType(0);
        when(mapper.selectWitnessNoticeById(24L)).thenReturn(stored);
        SfWitnessNotice screen = new SfWitnessNotice();
        screen.setNoticeId(24L);
        screen.setJobNo("SCREEN-JOB");
        screen.setCategoryType(1);
        screen.setProductType(1);
        screen.setIsNuclear(0);
        screen.setSupplierWitness(0);
        screen.setFormJson("{\"witnessLocation\":\"未保存地点\"}");
        SfWitnessNotice allowed = service.prepareDocumentNotice(screen, "tester", 7L, true);
        org.junit.jupiter.api.Assertions.assertEquals("SCREEN-JOB", allowed.getJobNo());
        org.junit.jupiter.api.Assertions.assertEquals(1, allowed.getProductType());
        org.junit.jupiter.api.Assertions.assertEquals(0, allowed.getCategoryType());
        org.junit.jupiter.api.Assertions.assertEquals(1, allowed.getIsNuclear());
        org.junit.jupiter.api.Assertions.assertEquals(0, allowed.getSupplierWitness());
        org.junit.jupiter.api.Assertions.assertTrue(allowed.getFormJson().contains("未保存地点"));
        SfWitnessNotice denied = service.prepareDocumentNotice(screen, "tester", 7L, false);
        org.junit.jupiter.api.Assertions.assertEquals("STORED-JOB", denied.getJobNo());
        org.junit.jupiter.api.Assertions.assertEquals(0, denied.getProductType());
        org.junit.jupiter.api.Assertions.assertEquals(0, denied.getSupplierWitness());
        org.junit.jupiter.api.Assertions.assertEquals(0, stored.getProductType());
        org.junit.jupiter.api.Assertions.assertEquals("{}", stored.getFormJson());
        verify(mapper, never()).updateWitnessNotice(org.mockito.ArgumentMatchers.any());
    }

    /** 流程终态也允许生成，但客户端不能借此改变来源ID、状态或冻结的首节点内容。 */
    @Test
    void terminalDocumentGenerationUsesStoredFieldsAndDoesNotMutateCachedEntity()
    {
        SfWitnessNotice stored = notice(24L, 2, "NOTICE-24");
        stored.setJobNo("STORED-JOB");
        when(mapper.selectWitnessNoticeById(24L)).thenReturn(stored);
        SfWitnessNotice forged = new SfWitnessNotice();
        forged.setNoticeId(24L);
        forged.setInternalPlanId(999L);
        forged.setJobNo("FORGED-JOB");
        forged.setStatus(0);
        SfWitnessNotice result = service.prepareDocumentNotice(forged, "tester", 7L, true);
        org.junit.jupiter.api.Assertions.assertEquals(PLAN_ID, result.getInternalPlanId());
        org.junit.jupiter.api.Assertions.assertEquals("STORED-JOB", result.getJobNo());
        org.junit.jupiter.api.Assertions.assertEquals(2, result.getStatus());
        org.junit.jupiter.api.Assertions.assertEquals("STORED-JOB", stored.getJobNo());
        verify(mapper, never()).insertWitnessNotice(org.mockito.ArgumentMatchers.any());
    }

    private void reconcile()
    {
        ReflectionTestUtils.invokeMethod(service, "reconcileInternalPlanNoticeState", PLAN_ID, "tester");
    }

    private SfInternalWitnessPlan plan(int status)
    {
        SfInternalWitnessPlan plan = new SfInternalWitnessPlan();
        plan.setPlanId(PLAN_ID);
        plan.setPlanStatus(status);
        plan.setJobNo("JOB-1");
        return plan;
    }

    private SfWitnessNotice notice(long noticeId, int status, String noticeNo)
    {
        SfWitnessNotice notice = new SfWitnessNotice();
        notice.setNoticeId(noticeId);
        notice.setInternalPlanId(PLAN_ID);
        notice.setNoticeNo(noticeNo);
        notice.setStatus(status);
        notice.setWitnessDate(new Date(1_700_000_000_000L + noticeId));
        return notice;
    }
}
