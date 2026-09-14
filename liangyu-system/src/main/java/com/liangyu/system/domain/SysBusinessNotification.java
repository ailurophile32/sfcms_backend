package com.liangyu.system.domain;

import com.liangyu.common.core.domain.BaseEntity;
import java.util.Date;
import lombok.Data;
import lombok.EqualsAndHashCode;

/** 可幂等更新的业务提醒当前状态。 */
@Data
@EqualsAndHashCode(callSuper = true)
public class SysBusinessNotification extends BaseEntity
{
    private static final long serialVersionUID = 1L;

    private Long notificationId;
    private String ruleCode;
    private String businessType;
    private Long businessId;
    private String businessKey;
    private Integer formKey;
    private Long recipientUserId;
    private String recipientNameSnapshot;
    private String title;
    private String content;
    private Integer priority;
    private String payloadJson;
    private Date triggerTime;
    private Integer notificationStatus;
    private String closeReason;
    private Date activeTime;
    private Date closeTime;
    private Integer readStatus;
    private Date readTime;
    private Integer revision;
}
