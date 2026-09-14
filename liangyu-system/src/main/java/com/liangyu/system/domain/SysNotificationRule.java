package com.liangyu.system.domain;

import com.liangyu.common.core.domain.BaseEntity;
import java.util.List;
import lombok.Data;
import lombok.EqualsAndHashCode;

/** 通知与预警固定规则配置。 */
@Data
@EqualsAndHashCode(callSuper = true)
public class SysNotificationRule extends BaseEntity
{
    private static final long serialVersionUID = 1L;

    private Long ruleId;
    private String ruleCode;
    private String ruleName;
    private Integer ruleType;
    private Integer enabledFlag;
    private Integer advanceDays;
    private Integer dayMode;
    private String sendTime;
    private Integer nuclearDays;
    private Integer conventionalDays;
    private Integer version;
    private Boolean integrated;
    private List<SysNotificationRuleRecipient> recipients;
}
