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
    /** 独立于阅读状态：0待回复、1已办理、2流程结束归档。 */
    private Integer handleStatus;
    private Date handleTime;
    /** 实际完成待办的回复消息ID；历史迁移和自动归档不伪造回复。 */
    private Long replyMessageId;
    private String delFlag;
}
