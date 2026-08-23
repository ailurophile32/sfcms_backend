package com.liangyu.system.domain;

import com.liangyu.common.core.domain.BaseEntity;
import java.util.Date;
import lombok.Data;
import lombok.EqualsAndHashCode;

/** Recipient notification for one workflow communication message. */
@Data
@EqualsAndHashCode(callSuper = true)
public class SysWorkflowMessageRecipient extends BaseEntity
{
    private static final long serialVersionUID = 1L;

    private Long recipientId;
    private Long messageId;
    private Long instanceId;
    private Long recipientUserId;
    private String recipientUserName;
    private Integer readStatus;
    private Date notifyTime;
    private Date readTime;
    private String delFlag;
}