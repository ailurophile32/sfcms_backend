package com.liangyu.system.domain;

import com.liangyu.common.core.domain.BaseEntity;
import java.util.Date;
import lombok.Data;
import lombok.EqualsAndHashCode;

/** Workflow communication message saved without changing instance or task state. */
@Data
@EqualsAndHashCode(callSuper = true)
public class SysWorkflowMessage extends BaseEntity
{
    private static final long serialVersionUID = 1L;

    private Long messageId;
    private Long instanceId;
    private Long configId;
    private Integer formKey;
    private Long businessId;
    private String businessNo;
    private Integer nodeRound;
    private Integer nodeIndex;
    private String nodeCode;
    private String nodeName;
    private Long rootMessageId;
    private Long replyToMessageId;
    private Long senderUserId;
    private String senderUserName;
    private String content;
    private String attachmentJson;
    private String recipientUserIds;
    private String recipientUserNames;
    private Long currentUserRecipientId;
    private Integer currentUserReadStatus;
    private Date notifyTime;
    private Date readTime;
    private String delFlag;
}
