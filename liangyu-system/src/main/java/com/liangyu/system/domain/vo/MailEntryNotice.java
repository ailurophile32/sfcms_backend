package com.liangyu.system.domain.vo;

import lombok.Data;

/**
 * 邮件链接对应的站内消息入口，字段与通知待办列表行（前端 API.System.WorkflowTaskNotice）同名，
 * 前端直接交给铃铛的打开逻辑，跳转、权限判断和已读处理与站内完全一致。
 */
@Data
public class MailEntryNotice
{
    /** workflowTask、businessNotification 或 workflowMessage，与通知列表的 noticeSource 一致。 */
    private String noticeSource;
    private Long noticeId;
    private Long taskId;
    private Long messageRecipientId;
    /** 沟通待办直达回复抽屉所需的实例与业务类型定位。 */
    private Long instanceId;
    private Integer formKey;
    private Long businessId;
    private String businessNo;
    private String formName;
    private String formPath;
    private String formComponent;
    private String formPerms;
    /** 没有业务页面的纯通知直接展示这段内容。 */
    private String noticeContent;
    /** 按待办打开（编辑态）还是按通知打开（只读）。 */
    private Boolean todo;
    /** 来源仍有效；false 表示已办理、已转办、已撤回或提醒已解除。 */
    private Boolean active;
}
