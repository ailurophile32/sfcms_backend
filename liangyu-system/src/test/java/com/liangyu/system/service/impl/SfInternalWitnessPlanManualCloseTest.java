package com.liangyu.system.service.impl;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.liangyu.common.exception.ServiceException;
import com.liangyu.system.domain.SfInternalWitnessPlan;
import com.liangyu.system.domain.SfWitnessNotice;
import com.liangyu.system.enums.SfInternalWitnessPlanStatus;
import com.liangyu.system.mapper.SfInternalWitnessPlanMapper;
import com.liangyu.system.mapper.SfWitnessNoticeMapper;
import com.liangyu.system.service.ISysNotificationService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.test.util.ReflectionTestUtils;

/** 验证厂内见证计划手工关闭的整批校验、终态写入和工号去重通知。 */
@org.junit.jupiter.api.extension.ExtendWith(com.liangyu.system.utils.IntegrityTestSupport.class)
class SfInternalWitnessPlanManualCloseTest
{
    private SfInternalWitnessPlanServiceImpl service;
    private SfInternalWitnessPlanMapper planMapper;
    private SfWitnessNoticeMapper noticeMapper;
    private ISysNotificationService notificationService;

    @BeforeEach
    void setUp()
    {
        service = new SfInternalWitnessPlanServiceImpl();
        planMapper = mock(SfInternalWitnessPlanMapper.class);
        noticeMapper = mock(SfWitnessNoticeMapper.class);
        notificationService = mock(ISysNotificationService.class);
        ReflectionTestUtils.setField(service, "internalWitnessPlanMapper", planMapper);
        ReflectionTestUtils.setField(service, "witnessNoticeMapper", noticeMapper);
        ReflectionTestUtils.setField(service, "notificationService", notificationService);
    }

    @Test
    void closesQualifiedBatchAndNotifiesEachJobOnce()
    {
        when(planMapper.selectInternalWitnessPlanByIdForUpdate(1L)).thenReturn(plan(1L, 5, "JOB-1"));
        when(planMapper.selectInternalWitnessPlanByIdForUpdate(2L)).thenReturn(plan(2L, 5, "JOB-1"));
        when(noticeMapper.selectLatestWitnessNoticeByInternalPlanId(1L)).thenReturn(notice(11L));
        when(noticeMapper.selectLatestWitnessNoticeByInternalPlanId(2L)).thenReturn(notice(12L));
        when(planMapper.updateWorkflowState(any())).thenReturn(1);

        assertEquals(2, service.manuallyCloseInternalWitnessPlanByIds(new Long[] { 2L, 1L }, "tester"));

        ArgumentCaptor<SfInternalWitnessPlan> captor = ArgumentCaptor.forClass(SfInternalWitnessPlan.class);
        verify(planMapper, times(2)).updateWorkflowState(captor.capture());
        captor.getAllValues().forEach(value -> assertEquals(
                SfInternalWitnessPlanStatus.MANUALLY_CLOSED.getCode(), value.getPlanStatus()));
        verify(notificationService).notifyInternalWitnessJobManuallyClosed("JOB-1", 1L, "tester");
    }

    @Test
    void invalidRecordPreventsAnyRecordFromClosing()
    {
        when(planMapper.selectInternalWitnessPlanByIdForUpdate(1L)).thenReturn(plan(1L, 5, "JOB-1"));
        when(planMapper.selectInternalWitnessPlanByIdForUpdate(2L)).thenReturn(plan(2L, 4, "JOB-2"));
        when(noticeMapper.selectLatestWitnessNoticeByInternalPlanId(1L)).thenReturn(notice(11L));

        assertThrows(ServiceException.class,
                () -> service.manuallyCloseInternalWitnessPlanByIds(new Long[] { 1L, 2L }, "tester"));

        verify(planMapper, never()).updateWorkflowState(any());
        verify(notificationService, never()).notifyInternalWitnessJobManuallyClosed(
                org.mockito.ArgumentMatchers.anyString(), org.mockito.ArgumentMatchers.anyLong(),
                org.mockito.ArgumentMatchers.anyString());
    }

    @Test
    void nonTerminalNoticeBlocksCloseEvenWhenStoredStateIsCompleted()
    {
        when(planMapper.selectInternalWitnessPlanByIdForUpdate(1L)).thenReturn(plan(1L, 5, "JOB-1"));
        when(noticeMapper.selectLatestWitnessNoticeByInternalPlanId(1L)).thenReturn(notice(11L));
        when(noticeMapper.countNonTerminalWitnessNoticesByInternalPlanId(1L)).thenReturn(1);

        assertThrows(ServiceException.class,
                () -> service.manuallyCloseInternalWitnessPlanByIds(new Long[] { 1L }, "tester"));

        verify(planMapper, never()).updateWorkflowState(any());
    }

    @Test
    void planWithoutAnyNoticeCannotBeClosed()
    {
        when(planMapper.selectInternalWitnessPlanByIdForUpdate(1L)).thenReturn(plan(1L, 5, "JOB-1"));

        assertThrows(ServiceException.class,
                () -> service.manuallyCloseInternalWitnessPlanByIds(new Long[] { 1L }, "tester"));

        verify(planMapper, never()).updateWorkflowState(any());
    }

    @Test
    void alreadyManuallyClosedPlanCannotBeClosedAgain()
    {
        when(planMapper.selectInternalWitnessPlanByIdForUpdate(1L)).thenReturn(plan(1L, 7, "JOB-1"));

        assertThrows(ServiceException.class,
                () -> service.manuallyCloseInternalWitnessPlanByIds(new Long[] { 1L }, "tester"));

        verify(planMapper, never()).updateWorkflowState(any());
    }

    private SfInternalWitnessPlan plan(Long planId, int status, String jobNo)
    {
        SfInternalWitnessPlan plan = new SfInternalWitnessPlan();
        plan.setPlanId(planId);
        plan.setPlanStatus(status);
        plan.setJobNo(jobNo);
        return plan;
    }

    private SfWitnessNotice notice(Long noticeId)
    {
        SfWitnessNotice notice = new SfWitnessNotice();
        notice.setNoticeId(noticeId);
        return notice;
    }
}
