package com.liangyu.system.domain.vo;

import java.util.Date;
import lombok.Data;

/**
 * 登记器扫到的一条站内消息，以及渲染邮件所需的业务信息。
 * 五类扫描共用这一结构；某类扫描用不到的字段为空。
 */
@Data
public class MailSourceCandidate
{
    private Long sourceId;
    private Long recipientUserId;
    private String recipientName;
    private Date occurrenceTime;

    /** 以下四项仅流程任务扫描有值，用于判定邮件类型。 */
    private Integer recordType;
    private String actionCode;
    private String remark;
    private Boolean transferred;

    /** 待办发出时已处于临期（临期天数不小于办理时限）。 */
    private Boolean dueSoonOnNotify;

    /** 仅业务提醒扫描有值。 */
    private String ruleCode;

    private Long instanceId;
    private Integer formKey;
    private String businessType;
    private Long businessId;
    private String businessNo;
    private String businessName;
    private String nodeName;
    private String initiatorName;
    /** 截止日期：流程待办为最后可办理日，厂内见证计划为计划见证日期。 */
    private Date dueDate;
    /** 与站内铃铛相同的展示文案，作为“事项摘要”。 */
    private String summary;
}
