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

    int insertWorkflowMessageRecipients(List<SysWorkflowMessageRecipient> recipients);

    List<SysWorkflowMessage> selectWorkflowMessagesByInstanceId(@Param("instanceId") Long instanceId,
            @Param("userId") Long userId);

    boolean existsWorkflowMessageViewer(@Param("instanceId") Long instanceId, @Param("userId") Long userId);

    List<SysWorkflowTask> selectPendingMessageNotices(@Param("userId") Long userId,
            @Param("unreadStatus") Integer unreadStatus,
            @Param("nuclearQualityPlanFormKey") Integer nuclearQualityPlanFormKey,
            @Param("cnncQualityPlanChangeFormKey") Integer cnncQualityPlanChangeFormKey);

    int countUnreadWorkflowMessageRecipients(@Param("userId") Long userId, @Param("unreadStatus") Integer unreadStatus);

    int markWorkflowMessageRecipientRead(@Param("recipientId") Long recipientId, @Param("userId") Long userId);

    int markWorkflowMessageRecipientUnread(@Param("recipientId") Long recipientId, @Param("userId") Long userId);

    int markWorkflowMessageRecipientsRead(@Param("recipientIds") Long[] recipientIds, @Param("userId") Long userId);

    int markAllWorkflowMessageRecipientsRead(@Param("userId") Long userId);
}