package com.liangyu.system.mapper;

import com.liangyu.system.domain.SysBusinessNotification;
import com.liangyu.system.domain.SysNotificationRule;
import com.liangyu.system.domain.SysNotificationRuleRecipient;
import com.liangyu.system.domain.SysNotificationSyncJob;
import com.liangyu.system.domain.SysNotificationUserState;
import java.util.Date;
import java.util.List;
import org.apache.ibatis.annotations.Param;

/** 通知配置、业务通知和用户轻量版本的统一数据访问接口。 */
public interface SysNotificationMapper
{
    /** 复用单协议规则，原子同步本批协议通知、提醒状态和受影响接收人的版本。 */
    int syncAgreementNotifications(@Param("agreementIds") List<Long> agreementIds,
            @Param("activeNotificationStatus") int activeNotificationStatus,
            @Param("unreadReadStatus") int unreadReadStatus,
            @Param("closedNotificationStatuses") List<Integer> closedNotificationStatuses,
            @Param("resolvedNotificationStatus") int resolvedNotificationStatus,
            @Param("openNotificationStatuses") List<Integer> openNotificationStatuses,
            @Param("agreementRiskDecomposeStatuses") List<String> agreementRiskDecomposeStatuses,
            @Param("agreementRemindPendingStatus") String agreementRemindPendingStatus,
            @Param("agreementRemindSentStatus") String agreementRemindSentStatus,
            @Param("agreementRemindHandledStatus") String agreementRemindHandledStatus);

    /** 同一批次在数据库内同步原五类通知规则，并原子刷新接收人的内容和公告版本。 */
    int syncInternalPlanNotifications(@Param("planIds") List<Long> planIds,
            @Param("activeNotificationStatus") int activeNotificationStatus,
            @Param("pendingNotificationStatus") int pendingNotificationStatus,
            @Param("unreadReadStatus") int unreadReadStatus,
            @Param("closedNotificationStatuses") List<Integer> closedNotificationStatuses,
            @Param("internalAdvancePlanStatuses") List<Integer> internalAdvancePlanStatuses,
            @Param("cancelledNotificationStatus") int cancelledNotificationStatus,
            @Param("openNotificationStatuses") List<Integer> openNotificationStatuses,
            @Param("unlinkedNoticePlanStatus") int unlinkedNoticePlanStatus,
            @Param("taskRecordType") int taskRecordType, @Param("pendingTaskStatus") int pendingTaskStatus,
            @Param("resolvedNotificationStatus") int resolvedNotificationStatus);

    List<SysNotificationRule> selectRules();

    List<SysNotificationRule> selectRulesForUpdate();

    SysNotificationRule selectRuleByCode(@Param("ruleCode") String ruleCode);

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

    /** 同步关闭原供方遗留提醒并一次刷新原范围接收人版本；不新增提醒或延后真实写入。 */
    int syncSupplierPlanNotifications(@Param("businessId") Long businessId,
            @Param("cancelledNotificationStatus") int cancelledNotificationStatus,
            @Param("openNotificationStatuses") List<Integer> openNotificationStatuses);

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

    int countWorkflowTaskColumn(@Param("columnName") String columnName);

    int countWorkflowTaskIndex(@Param("indexName") String indexName);

    /** 兼容未执行升级脚本的环境，补齐流程待办临期开始时间字段。 */
    void addWorkflowTaskDueSoonTimeColumn();

    /** 兼容未执行升级脚本的环境，补齐流程待办临期/逾期阶段字段。 */
    void addWorkflowTaskDeadlineRemindStageColumn();

    void addWorkflowTaskUserDeadlineIndex();

    void addWorkflowTaskRefreshDueSoonIndex();

    void addWorkflowTaskRefreshDueIndex();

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


    /** 关闭遗留供方提前通知开放消息；该规则不再生成新提醒。 */
    int closeLegacySupplierAdvanceNotifications(@Param("businessId") Long businessId,
            @Param("cancelledNotificationStatus") int cancelledNotificationStatus,
            @Param("openNotificationStatuses") List<Integer> openNotificationStatuses);

    /** 关闭遗留厂内/供方见证计划临期开放消息；临期现由流程待办字段承载。 */
    int closeLegacyDueSoonBusinessNotifications(@Param("businessId") Long businessId,
            @Param("cancelledNotificationStatus") int cancelledNotificationStatus,
            @Param("openNotificationStatuses") List<Integer> openNotificationStatuses);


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

    int activateDueWorkflowTasks(@Param("limit") int limit,
            @Param("waitingNotifyStatus") int waitingNotifyStatus,
            @Param("activeNotifyStatus") int activeNotifyStatus,
            @Param("pendingTaskStatus") int pendingTaskStatus);

    int updateDeadlineReminderStages(@Param("limit") int limit,
            @Param("activeNotifyStatus") int activeNotifyStatus,
            @Param("pendingTaskStatus") int pendingTaskStatus,
            @Param("taskRecordType") int taskRecordType,
            @Param("ccNoticeRecordType") int ccNoticeRecordType,
            @Param("rcaFormKey") int rcaFormKey,
            @Param("rcaAnalysisFillAction") String rcaAnalysisFillAction,
            @Param("rcaMeasureFillAction") String rcaMeasureFillAction,
            @Param("deadlineStageOverdue") int deadlineStageOverdue,
            @Param("deadlineStageSoon") int deadlineStageSoon,
            @Param("deadlineStageNormal") int deadlineStageNormal);

    int reconcileWorkflowTaskDeadlines(@Param("activeNotifyStatus") int activeNotifyStatus,
            @Param("pendingTaskStatus") int pendingTaskStatus,
            @Param("taskRecordType") int taskRecordType,
            @Param("deadlineStageOverdue") int deadlineStageOverdue,
            @Param("deadlineStageSoon") int deadlineStageSoon,
            @Param("deadlineStageNormal") int deadlineStageNormal);

    int reconcileWitnessNoticeAreaOverdue(@Param("activeNotificationStatus") int activeNotificationStatus,
            @Param("unreadReadStatus") int unreadReadStatus,
            @Param("closedNotificationStatuses") List<Integer> closedNotificationStatuses,
            @Param("activeNotifyStatus") int activeNotifyStatus,
            @Param("pendingTaskStatus") int pendingTaskStatus,
            @Param("taskRecordType") int taskRecordType,
            @Param("runningInstanceStatus") int runningInstanceStatus,
            @Param("witnessNoticeFormKey") int witnessNoticeFormKey,
            @Param("deadlineStageOverdue") int deadlineStageOverdue);

    int closeInvalidWitnessNoticeAreaOverdue(@Param("resolvedNotificationStatus") int resolvedNotificationStatus,
            @Param("openNotificationStatuses") List<Integer> openNotificationStatuses,
            @Param("activeNotifyStatus") int activeNotifyStatus,
            @Param("pendingTaskStatus") int pendingTaskStatus,
            @Param("taskRecordType") int taskRecordType,
            @Param("runningInstanceStatus") int runningInstanceStatus,
            @Param("witnessNoticeFormKey") int witnessNoticeFormKey,
            @Param("deadlineStageOverdue") int deadlineStageOverdue);
}
