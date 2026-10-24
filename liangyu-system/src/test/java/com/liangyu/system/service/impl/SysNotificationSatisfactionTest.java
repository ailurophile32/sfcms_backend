package com.liangyu.system.service.impl;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.List;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import com.liangyu.common.core.domain.entity.SysUser;
import com.liangyu.system.domain.SfInternalWitnessPlan;
import com.liangyu.system.domain.SysBusinessNotification;
import com.liangyu.system.mapper.SfInternalWitnessPlanMapper;
import com.liangyu.system.mapper.SysNotificationMapper;
import com.liangyu.system.mapper.SysUserMapper;

/** 同工号厂内见证点全部手工关闭后的客户满意度提醒测试。 */
class SysNotificationSatisfactionTest
{
    private SysNotificationMapper notificationMapper;
    private SysUserMapper userMapper;
    private SfInternalWitnessPlanMapper planMapper;
    private SysNotificationServiceImpl service;

    @BeforeEach
    void setUp()
    {
        notificationMapper = mock(SysNotificationMapper.class);
        userMapper = mock(SysUserMapper.class);
        planMapper = mock(SfInternalWitnessPlanMapper.class);
        service = new SysNotificationServiceImpl(notificationMapper, userMapper, planMapper, Runnable::run);
    }

    @Test
    void notifiesOnlyTheOwnerSavedOnTheSourcePlan()
    {
        prepareCompletedJob("J-001", 16L, 10L);
        when(userMapper.selectUserById(10L)).thenReturn(activeUser(10L, "负责人甲"));
        when(notificationMapper.upsertBusinessNotification(any())).thenReturn(1);

        service.notifyInternalWitnessJobManuallyClosed("J-001", 16L, "tester");

        ArgumentCaptor<SysBusinessNotification> captor = ArgumentCaptor.forClass(SysBusinessNotification.class);
        verify(notificationMapper).upsertBusinessNotification(captor.capture());
        SysBusinessNotification notification = captor.getValue();
        assertEquals("IWP_SATISFACTION_SURVEY", notification.getRuleCode());
        assertEquals("J-001", notification.getBusinessKey());
        assertEquals(10L, notification.getRecipientUserId());
        assertEquals("客户满意度调查提醒", notification.getTitle());
        assertEquals("工号 J-001 所有厂内见证点已手工关闭，可发起客户满意度调查。", notification.getContent());
    }

    @Test
    void retriesThreeTimesWithoutPropagatingFailure()
    {
        when(planMapper.countActiveInternalWitnessPlansByJobNo("J-002"))
                .thenThrow(new RuntimeException("first"))
                .thenThrow(new RuntimeException("second"))
                .thenThrow(new RuntimeException("third"))
                .thenReturn(1);
        when(planMapper.countIncompleteInternalWitnessPlansByJobNo("J-002", 7)).thenReturn(1);

        service.notifyInternalWitnessJobManuallyClosed("J-002", 17L, "tester");

        verify(planMapper, times(4)).countActiveInternalWitnessPlansByJobNo("J-002");
        verify(notificationMapper, times(0)).upsertBusinessNotification(any());
    }

    @Test
    void repeatedCompletionKeepsTheSameIdempotentKey()
    {
        prepareCompletedJob("J-003", 18L, 10L);
        SfInternalWitnessPlan secondSource = new SfInternalWitnessPlan();
        secondSource.setPlanId(19L);
        secondSource.setOwnerUserId(10L);
        when(planMapper.selectInternalWitnessPlanById(19L)).thenReturn(secondSource);
        when(userMapper.selectUserById(10L)).thenReturn(activeUser(10L, "负责人甲"));
        when(notificationMapper.upsertBusinessNotification(any())).thenReturn(1);

        service.notifyInternalWitnessJobManuallyClosed("J-003", 18L, "tester");
        service.notifyInternalWitnessJobManuallyClosed("J-003", 19L, "tester");

        ArgumentCaptor<SysBusinessNotification> captor = ArgumentCaptor.forClass(SysBusinessNotification.class);
        verify(notificationMapper, times(2)).upsertBusinessNotification(captor.capture());
        List<SysBusinessNotification> notifications = captor.getAllValues();
        assertEquals(notifications.get(0).getRuleCode(), notifications.get(1).getRuleCode());
        assertEquals(notifications.get(0).getBusinessKey(), notifications.get(1).getBusinessKey());
        assertEquals(notifications.get(0).getRecipientUserId(), notifications.get(1).getRecipientUserId());
    }

    private void prepareCompletedJob(String jobNo, Long sourcePlanId, Long ownerUserId)
    {
        when(planMapper.countActiveInternalWitnessPlansByJobNo(jobNo)).thenReturn(2);
        when(planMapper.countIncompleteInternalWitnessPlansByJobNo(jobNo, 7)).thenReturn(0);
        SfInternalWitnessPlan sourcePlan = new SfInternalWitnessPlan();
        sourcePlan.setPlanId(sourcePlanId);
        sourcePlan.setOwnerUserId(ownerUserId);
        when(planMapper.selectInternalWitnessPlanById(sourcePlanId)).thenReturn(sourcePlan);
    }

    private SysUser activeUser(Long userId, String name)
    {
        SysUser user = new SysUser();
        user.setUserId(userId);
        user.setNickName(name);
        user.setUserName("user" + userId);
        user.setStatus("0");
        user.setDelFlag("0");
        user.setActiveFlag("Y");
        return user;
    }

}
