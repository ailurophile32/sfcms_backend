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
