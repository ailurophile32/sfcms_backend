package com.liangyu.system.service.impl;

import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.liangyu.system.domain.SysNotificationSyncJob;
import com.liangyu.system.mapper.SfInternalWitnessPlanMapper;
import com.liangyu.system.mapper.SysNotificationMapper;
import com.liangyu.system.mapper.SysUserMapper;
import java.util.List;
import java.util.concurrent.Executor;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** 定时通知派发必须同步见证通知工区逾期升级通知。 */
class SysNotificationServiceImplDispatchTest
{
    private SysNotificationMapper mapper;

    private SysNotificationServiceImpl service;

    @BeforeEach
    void setUp()
    {
        mapper = mock(SysNotificationMapper.class);
        service = new SysNotificationServiceImpl(mapper, mock(SysUserMapper.class),
                mock(SfInternalWitnessPlanMapper.class), mock(Executor.class));
        when(mapper.selectChangedAttentionRecipientIds(org.mockito.ArgumentMatchers.any(), anyInt(), anyInt()))
                .thenReturn(List.of());
        when(mapper.selectChangedRecipientIds(org.mockito.ArgumentMatchers.any())).thenReturn(List.of());
    }

    @Test
    void minuteDispatchReconcilesAndClosesWitnessAreaOverdueNotifications()
    {
        service.dispatchDueNotifications();

        verify(mapper).reconcileWitnessNoticeAreaOverdue(anyInt(), anyInt(), anyList(), anyInt(), anyInt(),
                anyInt(), anyInt(), anyInt(), anyInt());
        verify(mapper).closeInvalidWitnessNoticeAreaOverdue(anyInt(), anyList(), anyInt(), anyInt(),
                anyInt(), anyInt(), anyInt(), anyInt());
    }

    @Test
    void nightlyReconcileAlsoRepairsWitnessAreaOverdueNotifications()
    {
        SysNotificationSyncJob job = new SysNotificationSyncJob();
        job.setSyncJobId(9L);
        when(mapper.selectPendingSyncJob(anyList())).thenReturn(job);
        when(mapper.claimSyncJob(org.mockito.ArgumentMatchers.eq(9L), anyInt(), anyList())).thenReturn(1);

        service.processPendingSyncJobs();

        verify(mapper).reconcileWitnessNoticeAreaOverdue(anyInt(), anyInt(), anyList(), anyInt(), anyInt(),
                anyInt(), anyInt(), anyInt(), anyInt());
        verify(mapper).closeInvalidWitnessNoticeAreaOverdue(anyInt(), anyList(), anyInt(), anyInt(),
                anyInt(), anyInt(), anyInt(), anyInt());
    }
}
