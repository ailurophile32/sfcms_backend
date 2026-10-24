package com.liangyu.system.domain.dto;

import java.util.List;
import lombok.Data;

/**
 * 投递记录批量操作请求。confirmUnknown 只用于重试：结果未知的邮件收件人可能已收到，
 * 必须由管理员明确确认后才重新发送，否则这些记录按“状态不符合”跳过。
 */
@Data
public class MailTaskBatchRequest
{
    private List<Long> mailIds;
    private Boolean confirmUnknown;
}
