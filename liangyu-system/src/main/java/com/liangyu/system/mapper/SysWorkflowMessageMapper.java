package com.liangyu.system.mapper;

import com.liangyu.system.domain.SysWorkflowMessage;
import com.liangyu.system.domain.SysWorkflowMessageRecipient;
import com.liangyu.system.domain.SysWorkflowTask;
import java.util.List;
import org.apache.ibatis.annotations.Param;

/** Data access for workflow communication messages and recipient notices. */
public interface SysWorkflowMessageMapper
{
    int insertWorkflowMessage(SysWorkflowMessage message);

    int updateWorkflowMessageRoot(@Param("messageId") Long messageId, @Param("rootMessageId") Long rootMessageId);

    SysWorkflowMessage selectWorkflowMessageById(@Param("messageId") Long messageId);

    int insertWorkflowMessageRecipients(List<SysWorkflowMessageRecipient> recipients);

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
