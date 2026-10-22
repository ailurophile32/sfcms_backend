package com.liangyu.system.domain;

import com.liangyu.common.core.domain.BaseEntity;
import java.util.Date;
import lombok.Data;
import lombok.EqualsAndHashCode;

/**
 * 一封邮件的任务与投递状态。来源、收件人、类型和生效时间共同构成批次身份，
 * 标题和正文在登记时渲染成快照，之后修改模板不影响已登记的邮件。
 */
@Data
@EqualsAndHashCode(callSuper = true)
public class SysMailTask extends BaseEntity
{
    private static final long serialVersionUID = 1L;

    private Long mailId;
    private String entryKey;
    /** 编码见 MailType。 */
    private Integer mailType;
    /** 编码见 MailSourceType。 */
    private Integer sourceType;
    private Long sourceId;
    private Date occurrenceTime;
    private Long instanceId;
    private Integer formKey;
    private String businessType;
    private Long businessId;
    private String businessNo;
    private String businessName;
    private String nodeName;
    private Long recipientUserId;
    private String recipientName;
    private String recipientEmail;
    private Long templateId;
    private Integer templateVersion;
    private String subject;
    private String bodyHtml;
    /** 编码见 MailStatus。 */
    private Integer mailStatus;
    private Integer attemptCount;
    private Date nextAttemptTime;
    private String lockToken;
    private Date lockUntil;
    private String statusReason;
    private String smtpMessageId;
    private Date acceptedTime;
    private String delFlag;
}
