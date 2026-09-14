package com.liangyu.system.domain;

import com.liangyu.common.core.domain.BaseEntity;
import lombok.Data;
import lombok.EqualsAndHashCode;

/** 需要固定指定人员的通知规则接收人。 */
@Data
@EqualsAndHashCode(callSuper = true)
public class SysNotificationRuleRecipient extends BaseEntity
{
    private static final long serialVersionUID = 1L;

    private Long recipientId;
    private Long ruleId;
    private Long userId;
    private String userNameSnapshot;
    private Integer activeFlag;
    private Integer userActiveFlag;
}
