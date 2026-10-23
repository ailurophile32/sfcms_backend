package com.liangyu.system.domain.vo;

/**
 * 邮件链接入口的判断结果。notice 为空表示来源已不存在（例如流程已删除）；
 * active 为 false 时前端提示“该事项已处理”，有业务页面时仍可只读查看。
 * 邮件快照字段用于在来源已不存在时说明是哪一封邮件。
 */
public record MailEntryResult(boolean active, String message, MailEntryNotice notice, String subject,
        String businessName, String businessNo, String nodeName)
{
}
