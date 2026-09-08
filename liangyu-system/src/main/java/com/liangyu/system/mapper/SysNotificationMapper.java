package com.liangyu.system.mapper;

import com.liangyu.system.domain.SysBusinessNotification;
import com.liangyu.system.domain.SysNotificationRule;
import com.liangyu.system.domain.SysNotificationRuleRecipient;
import com.liangyu.system.domain.SysNotificationSyncJob;
import com.liangyu.system.domain.SysNotificationUserState;
import java.util.List;
import java.util.Date;
import org.apache.ibatis.annotations.Param;

/** 通知配置、业务通知和用户轻量版本的统一数据访问接口。 */
public interface SysNotificationMapper
{
    List<SysNotificationRule> selectRules();

    List<SysNotificationRule> selectRulesForUpdate();

    SysNotificationRule selectRuleByCode(@Param("ruleCode") String ruleCode);

    List<SysNotificationRuleRecipient> selectRuleRecipients();

    int updateRule(SysNotificationRule rule);

    int deactivateRuleRecipients(@Param("ruleId") Long ruleId, @Param("updateBy") String updateBy);

    int upsertRuleRecipient(SysNotificationRuleRecipient recipient);

    int insertSyncJob(SysNotificationSyncJob job);

    SysNotificationSyncJob selectLatestSyncJob();

    SysNotificationSyncJob selectPendingSyncJob();

    int claimSyncJob(@Param("syncJobId") Long syncJobId);

    int updateSyncJobProgress(@Param("syncJobId") Long syncJobId, @Param("processedCount") int processedCount,
            @Param("totalCount") int totalCount);

    int finishSyncJob(@Param("syncJobId") Long syncJobId, @Param("jobStatus") int jobStatus,
            @Param("failureMessage") String failureMessage);

    SysNotificationUserState selectUserState(@Param("userId") Long userId);

    int ensureUserState(@Param("userId") Long userId);

    int touchUserState(@Param("userId") Long userId, @Param("attentionIncrement") int attentionIncrement);

    int dismissBanner(@Param("userId") Long userId, @Param("attentionVersion") long attentionVersion,
            @Param("level") int level);

    List<SysBusinessNotification> selectBusinessNotificationPage(@Param("userId") Long userId,
            @Param("unreadOnly") Boolean unreadOnly, @Param("limit") int limit);

    int activateDueNotifications(@Param("limit") int limit);

    int markBusinessNotificationRead(@Param("notificationId") Long notificationId, @Param("userId") Long userId,
            @Param("readStatus") int readStatus);

    int markAllBusinessNotificationsRead(@Param("userId") Long userId);

    int upsertBusinessNotification(SysBusinessNotification notification);

    List<Long> selectSourceRecipientIds(@Param("ruleCode") String ruleCode,
            @Param("businessType") String businessType, @Param("businessId") Long businessId);

    List<Long> selectActiveUnreadSourceRecipientIds(@Param("ruleCode") String ruleCode,
            @Param("businessType") String businessType, @Param("businessId") Long businessId);

    int closeBusinessNotifications(@Param("ruleCode") String ruleCode,
            @Param("businessType") String businessType, @Param("businessId") Long businessId,
            @Param("keepRecipientIds") List<Long> keepRecipientIds, @Param("status") int status,
            @Param("reason") String reason);

    List<Long> selectInternalWitnessPlanIds(@Param("afterId") Long afterId, @Param("limit") int limit);

    List<Long> selectAgreementIds(@Param("afterId") Long afterId, @Param("limit") int limit);

    List<Long> selectDqtUploadIds(@Param("afterId") Long afterId, @Param("limit") int limit);

    int countReconcileSources();

    int reconcileInternalAdvance(@Param("businessId") Long businessId);

    int closeInvalidInternalAdvance(@Param("businessId") Long businessId);

    int reconcileUnlinkedNotice(@Param("businessId") Long businessId);

    int closeInvalidUnlinkedNotice(@Param("businessId") Long businessId);

    int reconcileAgreementUnsigned(@Param("businessId") Long businessId);

    int closeInvalidAgreementUnsigned(@Param("businessId") Long businessId);

    int syncAgreementRemindStatus(@Param("businessId") Long businessId);

    int reconcileDqtUpload(@Param("businessId") Long businessId);

    int closeInvalidDqtUpload(@Param("businessId") Long businessId);

    List<Long> selectChangedRecipientIds(@Param("since") Date since);

    List<Long> selectChangedAttentionRecipientIds(@Param("since") Date since);

    int scheduleAreaConfirmTasks(@Param("instanceId") Long instanceId, @Param("nodeRound") Integer nodeRound,
            @Param("notifyTime") Date notifyTime, @Param("notifyStatus") int notifyStatus);

    /** 按最新规则重算当前确认节点中尚未激活的工区待办。 */
    int reconcilePendingAreaConfirmTasks();

    int activateDueWorkflowTasks(@Param("limit") int limit);

    int updateDeadlineReminderStages(@Param("limit") int limit);
}
