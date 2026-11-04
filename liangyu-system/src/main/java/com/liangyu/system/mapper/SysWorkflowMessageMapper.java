package com.liangyu.system.mapper;

import com.liangyu.system.domain.SysWorkflowMessage;
import com.liangyu.system.domain.SysWorkflowMessageRecipient;
import com.liangyu.system.domain.SysWorkflowTask;
import java.util.List;
import java.util.Date;
import org.apache.ibatis.annotations.Param;

/** Data access for workflow communication messages and recipient notices. */
public interface SysWorkflowMessageMapper
{
    /** 办结时一次归档整批沟通待办，并在同一事务内刷新受影响用户的通知版本。 */
    int archivePendingRecipientsByInstanceIds(@org.apache.ibatis.annotations.Param("instanceIds") java.util.List<Long> instanceIds);
    int insertWorkflowMessage(SysWorkflowMessage message);

    int updateWorkflowMessageRoot(@Param("messageId") Long messageId, @Param("rootMessageId") Long rootMessageId);

    SysWorkflowMessage selectWorkflowMessageById(@Param("messageId") Long messageId);

    int insertWorkflowMessageRecipients(List<SysWorkflowMessageRecipient> recipients);

    /** 锁定当前用户对指定消息的接收记录，回复完成只能作用于本人。 */
    SysWorkflowMessageRecipient selectRecipientForUpdate(@Param("messageId") Long messageId, @Param("userId") Long userId);

    /** 回复和待办完成同事务；已办消息继续回复时不重置原办理事实。 */
    int completeRecipientReply(@Param("recipientId") Long recipientId, @Param("userId") Long userId,
            @Param("replyMessageId") Long replyMessageId);

    /** 流程终态统一归档未回复沟通，不伪造回复消息或修改流程待办。 */
    int archivePendingRecipients(@Param("instanceId") Long instanceId);

    /** 归档前读取待回复接收人，用于事务内刷新各账号的待办版本。 */
    List<Long> selectPendingRecipientUserIds(@Param("instanceId") Long instanceId);

    /** 与沟通待办/已办列表同口径聚合，阅读状态只影响未读数。 */
    SysWorkflowTask selectCommunicationSummary(@Param("userId") Long userId,
            @Param("yesterdayStart") Date yesterdayStart, @Param("todayStart") Date todayStart,
            @Param("tomorrowStart") Date tomorrowStart, @Param("monthStart") Date monthStart,
            @Param("nextMonthStart") Date nextMonthStart);

    List<SysWorkflowMessage> selectWorkflowMessagesByInstanceId(@Param("instanceId") Long instanceId,
            @Param("userId") Long userId);

    boolean existsWorkflowMessageViewer(@Param("instanceId") Long instanceId, @Param("userId") Long userId);

    /** 判断用户是否曾接收过指定实例的流程沟通消息。 */
    boolean existsWorkflowMessageRecipientByInstanceId(@Param("instanceId") Long instanceId,
            @Param("userId") Long userId);

    /** 判断用户是否曾接收过指定业务单据的流程沟通消息。 */
    boolean existsWorkflowMessageRecipientByFormKey(@Param("formKey") Integer formKey, @Param("userId") Long userId);

    /** 批量查询用户曾接收沟通消息的业务表单编码，用于登录和动态菜单接口避免逐表单 exists。 */
    List<Integer> selectWorkflowMessageRecipientFormKeys(@Param("userId") Long userId);

    List<SysWorkflowTask> selectPendingMessageNotices(@Param("userId") Long userId,
            @Param("unreadStatus") Integer unreadStatus,
            @Param("nuclearQualityPlanFormKey") Integer nuclearQualityPlanFormKey,
            @Param("rcaFormKey") Integer rcaFormKey,
            @Param("internalWitnessPlanFormKey") Integer internalWitnessPlanFormKey,
            @Param("cnncQualityPlanChangeFormKey") Integer cnncQualityPlanChangeFormKey);

    int countUnreadWorkflowMessageRecipients(@Param("userId") Long userId, @Param("unreadStatus") Integer unreadStatus);

    int markWorkflowMessageRecipientRead(@Param("recipientId") Long recipientId, @Param("userId") Long userId);

    int markWorkflowMessageRecipientUnread(@Param("recipientId") Long recipientId, @Param("userId") Long userId);

    int markWorkflowMessageRecipientsRead(@Param("recipientIds") Long[] recipientIds, @Param("userId") Long userId);

    int markAllWorkflowMessageRecipientsRead(@Param("userId") Long userId);
}
