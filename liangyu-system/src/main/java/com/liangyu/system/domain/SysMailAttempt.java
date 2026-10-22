package com.liangyu.system.domain;

import com.liangyu.common.core.domain.BaseEntity;
import java.util.Date;
import lombok.Data;
import lombok.EqualsAndHashCode;

/** 邮件的一次发送尝试，只追加不修改，用于追溯每次 SMTP 交互的结果。 */
@Data
@EqualsAndHashCode(callSuper = true)
public class SysMailAttempt extends BaseEntity
{
    private static final long serialVersionUID = 1L;

    private Long attemptId;
    private Long mailId;
    private Integer attemptNo;
    private String recipientEmail;
    /** 编码见 MailAttemptResult。 */
    private Integer attemptResult;
    private Integer smtpCode;
    private String responseText;
    private Date startTime;
    private Integer durationMs;
    private String delFlag;
}
