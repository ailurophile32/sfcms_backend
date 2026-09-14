package com.liangyu.system.mapper;

import com.liangyu.system.domain.SysBusinessNotification;
import com.liangyu.system.domain.SysNotificationRule;
import com.liangyu.system.domain.SysNotificationRuleRecipient;
import com.liangyu.system.domain.SysNotificationSyncJob;
import com.liangyu.system.domain.SysNotificationUserState;
import java.util.Date;
import java.util.List;
import java.util.Map;
import org.apache.ibatis.annotations.Param;

/** 通知配置、业务通知和用户轻量版本的统一数据访问接口。 */
public interface SysNotificationMapper
{
    List<SysNotificationRule> selectRules();

    List<SysNotificationRule> selectRulesForUpdate();

    SysNotificationRule selectRuleByCode(@Param("ruleCode") String ruleCode);

    /** 查询供方计划联系人，用于记录唯一用户匹配失败日志。 */
    String selectSupplierContactByPlanId(@Param("planId") Long planId);

    /** 查询当前启用规则下无法唯一匹配有效用户的供方计划。 */
    List<Map<String, Object>> selectSupplierRecipientIssues(
            @Param("supplierAdvancePlanStatuses") List<Integer> supplierAdvancePlanStatuses,
            @Param("supplierCompletedStatus") int supplierCompletedStatus);

    List<SysNotificationRuleRecipient> selectRuleRecipients();

    int updateRule(SysNotificationRule rule);

    int deactivateRuleRecipients(@Param("ruleId") Long ruleId, @Param("updateBy") String updateBy);

    int upsertRuleRecipient(SysNotificationRuleRecipient recipient);

    int insertSyncJob(SysNotificationSyncJob job);

    SysNotificationSyncJob selectLatestSyncJob();

    SysNotificationSyncJob selectPendingSyncJob(@Param("retryableSyncJobStatuses") List<Integer> retryableSyncJobStatuses);

    int claimSyncJob(@Param("syncJobId") Long syncJobId, @Param("runningJobStatus") int runningJobStatus,
            @Param("retryableSyncJobStatuses") List<Integer> retryableSyncJobStatuses);

    int updateSyncJobProgress(@Param("syncJobId") Long syncJobId, @Param("processedCount") int processedCount,
            @Param("totalCount") int totalCount, @Param("runningJobStatus") int runningJobStatus);

    int finishSyncJob(@Param("syncJobId") Long syncJobId, @Param("jobStatus") int jobStatus,
            @Param("failureMessage") String failureMessage);

    SysNotificationUserState selectUserState(@Param("userId") Long userId,
            @Param("activeNotificationStatus") int activeNotificationStatus,
            @Param("unreadReadStatus") int unreadReadStatus,
            @Param("pendingTaskStatus") int pendingTaskStatus,
            @Param("activeNotifyStatus") int activeNotifyStatus,
            @Param("deadlineStageOverdue") int deadlineStageOverdue,
            @Param("deadlineStageSoon") int deadlineStageSoon,
            @Param("deadlineStageNormal") int deadlineStageNormal);

    int ensureUserState(@Param("userId") Long userId);

    int touchUserState(@Param("userId") Long userId, @Param("attentionIncrement") int attentionIncrement);

    int dismissBanner(@Param("userId") Long userId, @Param("attentionVersion") long attentionVersion,
            @Param("level") int level);

    List<SysBusinessNotification> selectBusinessNotificationPage(@Param("userId") Long userId,
            @Param("unreadOnly") Boolean unreadOnly,
            @Param("activeNotificationStatus") int activeNotificationStatus,
            @Param("unreadReadStatus") int unreadReadStatus,
            @Param("limit") int limit);

    int activateDueNotifications(@Param("limit") int limit,
            @Param("pendingNotificationStatus") int pendingNotificationStatus,
            @Param("activeNotificationStatus") int activeNotificationStatus,
            @Param("internalAdvancePlanStatuses") List<Integer> internalAdvancePlanStatuses,
            @Param("unlinkedNoticePlanStatus") int unlinkedNoticePlanStatus,
            @Param("taskRecordType") int taskRecordType,
            @Param("pendingTaskStatus") int pendingTaskStatus);

    int markBusinessNotificationRead(@Param("notificationId") Long notificationId, @Param("userId") Long userId,
            @Param("readStatus") int readStatus,
            @Param("activeNotificationStatus") int activeNotificationStatus,
            @Param("readReadStatus") int readReadStatus);

    int markAllBusinessNotificationsRead(@Param("userId") Long userId,
            @Param("activeNotificationStatus") int activeNotificationStatus,
            @Param("unreadReadStatus") int unreadReadStatus,
            @Param("readReadStatus") int readReadStatus);

    int upsertBusinessNotification(SysBusinessNotification notification);

    List<Long> selectSourceRecipientIds(@Param("ruleCode") String ruleCode,
            @Param("businessType") String businessType, @Param("businessId") Long businessId,
            @Param("openNotificationStatuses") List<Integer> openNotificationStatuses);

    List<Long> selectActiveUnreadSourceRecipientIds(@Param("ruleCode") String ruleCode,
            @Param("businessType") String businessType, @Param("businessId") Long businessId,
            @Param("activeNotificationStatus") int activeNotificationStatus,
            @Param("unreadReadStatus") int unreadReadStatus);

    int closeBusinessNotifications(@Param("ruleCode") String ruleCode,
            @Param("businessType") String businessType, @Param("businessId") Long businessId,
            @Param("keepRecipientIds") List<Long> keepRecipientIds, @Param("status") int status,
            @Param("reason") String reason,
            @Param("openNotificationStatuses") List<Integer> openNotificationStatuses);

    List<Long> selectInternalWitnessPlanIds(@Param("afterId") Long afterId, @Param("limit") int limit);

    /** 分页获取供方计划主键，供全量通知规则重算使用。 */
    List<Long> selectSupplierWitnessPlanIds(@Param("afterId") Long afterId, @Param("limit") int limit);

    List<Long> selectAgreementIds(@Param("afterId") Long afterId, @Param("limit") int limit);

    List<Long> selectDqtUploadIds(@Param("afterId") Long afterId, @Param("limit") int limit);

    int countReconcileSources();

    int reconcileInternalAdvance(@Param("businessId") Long businessId,
            @Param("activeNotificationStatus") int activeNotificationStatus,
            @Param("pendingNotificationStatus") int pendingNotificationStatus,
            @Param("unreadReadStatus") int unreadReadStatus,
            @Param("closedNotificationStatuses") List<Integer> closedNotificationStatuses,
            @Param("internalAdvancePlanStatuses") List<Integer> internalAdvancePlanStatuses);

    int closeInvalidInternalAdvance(@Param("businessId") Long businessId,
            @Param("cancelledNotificationStatus") int cancelledNotificationStatus,
            @Param("openNotificationStatuses") List<Integer> openNotificationStatuses,
            @Param("internalAdvancePlanStatuses") List<Integer> internalAdvancePlanStatuses);

    /** 幂等生成或更新供方计划提前通知，仅接受唯一有效昵称匹配。 */
    int reconcileSupplierAdvance(@Param("businessId") Long businessId,
            @Param("activeNotificationStatus") int activeNotificationStatus,
            @Param("pendingNotificationStatus") int pendingNotificationStatus,
            @Param("unreadReadStatus") int unreadReadStatus,
            @Param("closedNotificationStatuses") List<Integer> closedNotificationStatuses,
            @Param("supplierAdvancePlanStatuses") List<Integer> supplierAdvancePlanStatuses);

    /** 关闭规则停用、计划失效或联系人不再唯一匹配的供方提前通知。 */
    int closeInvalidSupplierAdvance(@Param("businessId") Long businessId,
            @Param("cancelledNotificationStatus") int cancelledNotificationStatus,
            @Param("openNotificationStatuses") List<Integer> openNotificationStatuses,
            @Param("supplierAdvancePlanStatuses") List<Integer> supplierAdvancePlanStatuses);

    /** 幂等生成厂内见证计划临期提醒。 */
    int reconcileInternalDueSoon(@Param("businessId") Long businessId,
            @Param("activeNotificationStatus") int activeNotificationStatus,
            @Param("pendingNotificationStatus") int pendingNotificationStatus,
            @Param("unreadReadStatus") int unreadReadStatus,
            @Param("closedNotificationStatuses") List<Integer> closedNotificationStatuses,
            @Param("internalCompletedStatus") int internalCompletedStatus,
            @Param("internalCancelledStatus") int internalCancelledStatus);

    /** 关闭不再满足日期、状态或接收人条件的厂内临期提醒。 */
    int closeInvalidInternalDueSoon(@Param("businessId") Long businessId,
            @Param("resolvedNotificationStatus") int resolvedNotificationStatus,
            @Param("openNotificationStatuses") List<Integer> openNotificationStatuses,
            @Param("internalCompletedStatus") int internalCompletedStatus,
            @Param("internalCancelledStatus") int internalCancelledStatus);

    /** 幂等生成供方见证计划临期提醒，仅接受唯一有效昵称匹配。 */
    int reconcileSupplierDueSoon(@Param("businessId") Long businessId,
            @Param("activeNotificationStatus") int activeNotificationStatus,
            @Param("pendingNotificationStatus") int pendingNotificationStatus,
            @Param("unreadReadStatus") int unreadReadStatus,
            @Param("closedNotificationStatuses") List<Integer> closedNotificationStatuses,
            @Param("supplierCompletedStatus") int supplierCompletedStatus);

    /** 关闭不再满足日期、状态或唯一联系人条件的供方临期提醒。 */
    int closeInvalidSupplierDueSoon(@Param("businessId") Long businessId,
            @Param("resolvedNotificationStatus") int resolvedNotificationStatus,
            @Param("openNotificationStatuses") List<Integer> openNotificationStatuses,
            @Param("supplierCompletedStatus") int supplierCompletedStatus);

    int reconcileUnlinkedNotice(@Param("businessId") Long businessId,
            @Param("activeNotificationStatus") int activeNotificationStatus,
            @Param("pendingNotificationStatus") int pendingNotificationStatus,
            @Param("unreadReadStatus") int unreadReadStatus,
            @Param("closedNotificationStatuses") List<Integer> closedNotificationStatuses,
            @Param("unlinkedNoticePlanStatus") int unlinkedNoticePlanStatus,
            @Param("taskRecordType") int taskRecordType,
            @Param("pendingTaskStatus") int pendingTaskStatus);

    int closeInvalidUnlinkedNotice(@Param("businessId") Long businessId,
            @Param("resolvedNotificationStatus") int resolvedNotificationStatus,
            @Param("openNotificationStatuses") List<Integer> openNotificationStatuses,
            @Param("unlinkedNoticePlanStatus") int unlinkedNoticePlanStatus,
            @Param("taskRecordType") int taskRecordType,
            @Param("pendingTaskStatus") int pendingTaskStatus);

    int reconcileAgreementUnsigned(@Param("businessId") Long businessId,
            @Param("activeNotificationStatus") int activeNotificationStatus,
            @Param("unreadReadStatus") int unreadReadStatus,
            @Param("closedNotificationStatuses") List<Integer> closedNotificationStatuses,
            @Param("agreementRiskDecomposeStatuses") List<String> agreementRiskDecomposeStatuses);

    int closeInvalidAgreementUnsigned(@Param("businessId") Long businessId,
            @Param("resolvedNotificationStatus") int resolvedNotificationStatus,
            @Param("openNotificationStatuses") List<Integer> openNotificationStatuses,
            @Param("agreementRiskDecomposeStatuses") List<String> agreementRiskDecomposeStatuses);

    int syncAgreementRemindStatus(@Param("businessId") Long businessId,
            @Param("activeNotificationStatus") int activeNotificationStatus,
            @Param("agreementRemindPendingStatus") String agreementRemindPendingStatus,
            @Param("agreementRemindSentStatus") String agreementRemindSentStatus,
            @Param("agreementRemindHandledStatus") String agreementRemindHandledStatus);

    int reconcileDqtUpload(@Param("businessId") Long businessId,
            @Param("activeNotificationStatus") int activeNotificationStatus,
            @Param("unreadReadStatus") int unreadReadStatus,
            @Param("closedNotificationStatuses") List<Integer> closedNotificationStatuses,
            @Param("dqtPendingProcessStatus") int dqtPendingProcessStatus);

    int closeInvalidDqtUpload(@Param("businessId") Long businessId,
            @Param("resolvedNotificationStatus") int resolvedNotificationStatus,
            @Param("openNotificationStatuses") List<Integer> openNotificationStatuses,
            @Param("dqtPendingProcessStatus") int dqtPendingProcessStatus);

    List<Long> selectChangedRecipientIds(@Param("since") Date since);

    List<Long> selectChangedAttentionRecipientIds(@Param("since") Date since,
            @Param("activeNotificationStatus") int activeNotificationStatus,
            @Param("unreadReadStatus") int unreadReadStatus);

    int scheduleAreaConfirmTasks(@Param("instanceId") Long instanceId, @Param("nodeRound") Integer nodeRound,
            @Param("notifyTime") Date notifyTime, @Param("notifyStatus") int notifyStatus,
            @Param("taskRecordType") int taskRecordType,
            @Param("pendingTaskStatus") int pendingTaskStatus);

    /** 按最新规则重算当前确认节点中尚未激活的工区待办。 */
    int reconcilePendingAreaConfirmTasks(@Param("confirmingPlanStatus") int confirmingPlanStatus,
            @Param("taskRecordType") int taskRecordType,
            @Param("pendingTaskStatus") int pendingTaskStatus,
            @Param("waitingNotifyStatus") int waitingNotifyStatus,
            @Param("activeNotifyStatus") int activeNotifyStatus);

    int activateDueWorkflowTasks(@Param("limit") int limit,
            @Param("waitingNotifyStatus") int waitingNotifyStatus,
            @Param("activeNotifyStatus") int activeNotifyStatus,
            @Param("pendingTaskStatus") int pendingTaskStatus);

    int updateDeadlineReminderStages(@Param("limit") int limit,
            @Param("activeNotifyStatus") int activeNotifyStatus,
            @Param("pendingTaskStatus") int pendingTaskStatus,
            @Param("taskRecordType") int taskRecordType,
            @Param("deadlineStageOverdue") int deadlineStageOverdue,
            @Param("deadlineStageSoon") int deadlineStageSoon,
            @Param("deadlineStageNormal") int deadlineStageNormal);
}
