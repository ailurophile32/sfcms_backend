package com.liangyu.system.service.impl;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.liangyu.common.exception.ServiceException;
import com.liangyu.system.domain.SysNotificationRule;
import com.liangyu.system.domain.dto.SysNotificationSettingSaveRequest;
import com.liangyu.system.enums.SysNotificationRuleCode;
import com.liangyu.system.mapper.SfInternalWitnessPlanMapper;
import com.liangyu.system.mapper.SysNotificationMapper;
import com.liangyu.system.mapper.SysUserMapper;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Executor;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

/** 通知设置读写、校验与恢复默认测试，聚焦厂内见证计划统一提前通知天数规则。 */
class SysNotificationSettingServiceTest
{
    private SysNotificationMapper notificationMapper;
    private SysNotificationServiceImpl service;

    @BeforeEach
    void setUp()
    {
        notificationMapper = mock(SysNotificationMapper.class);
        when(notificationMapper.selectRuleRecipients()).thenReturn(List.of());
        // 避免保存和恢复默认后的异步校准干扰配置写入断言。
        service = new SysNotificationServiceImpl(notificationMapper, mock(SysUserMapper.class),
                mock(SfInternalWitnessPlanMapper.class), (Executor) task -> { });
    }

    @Test
    void getSettingDefaultsNullInternalAdvanceDaysToZero()
    {
        SysNotificationRule stored = rule(SysNotificationRuleCode.WITNESS_ADVANCE_INTERNAL, 1, null, "08:00", 2);
        when(notificationMapper.selectRules()).thenReturn(List.of(stored));

        Map<String, Object> setting = service.getSetting();
        @SuppressWarnings("unchecked")
        List<SysNotificationRule> rules = (List<SysNotificationRule>) setting.get("rules");

        assertEquals(1, rules.size());
        assertEquals(0, rules.get(0).getAdvanceDays());
    }

    @Test
    void saveSettingPersistsInternalAdvanceDaysAndAllowsZero()
    {
        SysNotificationRule stored = rule(SysNotificationRuleCode.WITNESS_ADVANCE_INTERNAL, 1, 0, "08:00", 3);
        when(notificationMapper.selectRulesForUpdate()).thenReturn(List.of(stored));
        when(notificationMapper.selectRules()).thenReturn(List.of(stored));

        SysNotificationSettingSaveRequest request = saveRequest(3, true, 5, "09:30");
        service.saveSetting(request, "tester");

        ArgumentCaptor<SysNotificationRule> captor = ArgumentCaptor.forClass(SysNotificationRule.class);
        verify(notificationMapper).updateRule(captor.capture());
        assertEquals(5, captor.getValue().getAdvanceDays());
        assertEquals("09:30", captor.getValue().getSendTime());
        assertEquals(4, captor.getValue().getVersion());
        verify(notificationMapper).insertSyncJob(any());
    }

    @Test
    void saveSettingRejectsMissingOrOutOfRangeInternalAdvanceDays()
    {
        SysNotificationRule stored = rule(SysNotificationRuleCode.WITNESS_ADVANCE_INTERNAL, 1, 0, "08:00", 3);
        when(notificationMapper.selectRulesForUpdate()).thenReturn(List.of(stored));

        ServiceException missing = assertThrows(ServiceException.class,
                () -> service.saveSetting(saveRequest(3, true, null, "08:00"), "tester"));
        assertEquals("厂内见证计划提前通知的提前天数不能为空", missing.getMessage());

        ServiceException negative = assertThrows(ServiceException.class,
                () -> service.saveSetting(saveRequest(3, true, -1, "08:00"), "tester"));
        assertEquals("提前天数必须为0至365的整数", negative.getMessage());

        ServiceException tooLarge = assertThrows(ServiceException.class,
                () -> service.saveSetting(saveRequest(3, true, 366, "08:00"), "tester"));
        assertEquals("提前天数必须为0至365的整数", tooLarge.getMessage());
    }

    @Test
    void restoreDefaultsResetsInternalAdvanceDaysToZeroAndSendTimeToEight()
    {
        SysNotificationRule stored = rule(SysNotificationRuleCode.WITNESS_ADVANCE_INTERNAL, 0, 7, "10:15", 4);
        when(notificationMapper.selectRulesForUpdate()).thenReturn(List.of(stored));
        when(notificationMapper.selectRules()).thenReturn(List.of(stored));

        service.restoreDefaults(4, "tester");

        ArgumentCaptor<SysNotificationRule> captor = ArgumentCaptor.forClass(SysNotificationRule.class);
        verify(notificationMapper).updateRule(captor.capture());
        assertEquals(1, captor.getValue().getEnabledFlag());
        assertEquals(0, captor.getValue().getAdvanceDays());
        assertEquals("08:00", captor.getValue().getSendTime());
        assertEquals(5, captor.getValue().getVersion());
    }

    private SysNotificationRule rule(SysNotificationRuleCode code, int enabled, Integer advanceDays,
            String sendTime, int version)
    {
        SysNotificationRule rule = new SysNotificationRule();
        rule.setRuleId(1L);
        rule.setRuleCode(code.name());
        rule.setRuleName(code.getRuleName());
        rule.setRuleType(code.getRuleType());
        rule.setEnabledFlag(enabled);
        rule.setAdvanceDays(advanceDays);
        rule.setSendTime(sendTime);
        rule.setVersion(version);
        return rule;
    }

    private SysNotificationSettingSaveRequest saveRequest(int version, boolean enabled, Integer advanceDays,
            String sendTime)
    {
        SysNotificationSettingSaveRequest request = new SysNotificationSettingSaveRequest();
        request.setVersion(version);
        SysNotificationSettingSaveRequest.Rule item = new SysNotificationSettingSaveRequest.Rule();
        item.setRuleCode(SysNotificationRuleCode.WITNESS_ADVANCE_INTERNAL.name());
        item.setEnabled(enabled);
        item.setAdvanceDays(advanceDays);
        item.setSendTime(sendTime);
        request.setRules(List.of(item));
        return request;
    }
}
