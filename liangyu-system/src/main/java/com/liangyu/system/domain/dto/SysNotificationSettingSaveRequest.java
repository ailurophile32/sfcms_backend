package com.liangyu.system.domain.dto;

import java.util.List;
import lombok.Data;

/** 通知设置整体保存请求，version 用于防止多人覆盖。 */
@Data
public class SysNotificationSettingSaveRequest
{
    private Integer version;
    private List<Rule> rules;

    @Data
    public static class Rule
    {
        private String ruleCode;
        private Boolean enabled;
        private Integer advanceDays;
        private Integer dayMode;
        private String sendTime;
        private Integer nuclearDays;
        private Integer conventionalDays;
        private List<Recipient> recipients;
    }

    @Data
    public static class Recipient
    {
        private Long userId;
        private String userName;
    }
}
