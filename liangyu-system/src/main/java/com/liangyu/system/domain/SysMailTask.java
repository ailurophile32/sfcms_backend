package com.liangyu.system.domain;

import com.liangyu.common.core.domain.BaseEntity;
import com.liangyu.system.enums.MailStatus;
import com.liangyu.system.enums.MailType;
import java.util.Date;
import java.util.function.Predicate;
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

    /*
     * 以下只读属性随列表和详情返回：展示文字和可执行的人工操作都由后端按状态枚举给出，
     * 页面不按编码自行推断。
     */

    public String getMailTypeLabel()
    {
        MailType type = MailType.fromCode(mailType);
        return type == null ? null : type.getLabel();
    }

    public String getMailStatusLabel()
    {
        MailStatus status = MailStatus.fromCode(mailStatus);
        return status == null ? null : status.getLabel();
    }

    public boolean isCanRetry()
    {
        return is(MailStatus::isRetryable);
    }

    public boolean isRetryConfirmRequired()
    {
        return is(MailStatus::isRetryConfirmRequired);
    }

    public boolean isCanCancel()
    {
        return is(MailStatus::isCancellable);
    }

    public boolean isCanResolve()
    {
        return is(MailStatus::isResolvable);
    }

    public boolean isCanRefreshEmail()
    {
        return is(MailStatus::isEmailRefreshable);
    }

    private boolean is(Predicate<MailStatus> condition)
    {
        MailStatus status = MailStatus.fromCode(mailStatus);
        return status != null && condition.test(status);
    }
}
