package com.liangyu.system.service;

import com.liangyu.system.domain.SysBusinessNotification;
import com.liangyu.system.domain.SysNotificationSyncJob;
import com.liangyu.system.domain.SysNotificationUserState;
import com.liangyu.system.domain.dto.SysNotificationSettingSaveRequest;
import java.util.Collection;
import java.util.List;
import java.util.Map;

/** 通知配置、实时版本和业务提醒的应用服务。 */
public interface ISysNotificationService
{
    Map<String, Object> getSetting();

    Map<String, Object> saveSetting(SysNotificationSettingSaveRequest request, String operator);

    Map<String, Object> restoreDefaults(Integer version, String operator);

    SysNotificationSyncJob getLatestSyncJob();

    SysNotificationUserState getUserState(Long userId);

    int dismissBanner(Long userId, long attentionVersion, int level);

    void touchUsers(Collection<Long> userIds, boolean attention);

    List<SysBusinessNotification> listBusinessNotifications(Long userId, Boolean unreadOnly, int limit);

    int markBusinessNotificationRead(Long notificationId, Long userId, boolean read);

    int markAllBusinessNotificationsRead(Long userId);

    void saveBusinessNotification(SysBusinessNotification notification);

    void closeBusinessNotifications(String ruleCode, String businessType, Long businessId,
            List<Long> keepRecipientIds, boolean resolved, String reason);

    void dispatchDueNotifications();

    void enqueueReconcile(String operator);

    void processPendingSyncJobs();

    void syncInternalWitnessPlan(Long planId);

    /** 来源计划在同一事务内完成状态回写后，按整批范围同步原有规则与接收人。 */
    void syncInternalWitnessPlans(java.util.List<Long> planIds);

    /** 按供方计划当前状态、通知日期和联系人重算待发送提醒。 */
    void syncSupplierWitnessPlan(Long planId);

    void syncSupervisionAgreement(Long agreementId);

    /** 同一事务内按受影响协议批量同步风险提醒，不重算范围外的业务或接收人。 */
    void syncSupervisionAgreements(java.util.List<Long> agreementIds);

    boolean syncDqtUpload(Long uploadId);

    void publishJobAggregate(String jobNo, Collection<Long> planIds, int nodeRound,
            Collection<Long> recipientUserIds, String operator);

    /** 手工关闭事务提交后检查同工号计划，并向当前监造协议有效负责人发送满意度调查提醒。 */
    void notifyInternalWitnessJobManuallyClosed(String jobNo, Long sourcePlanId, String operator);

    boolean isRuleEnabled(String ruleCode);

    /** 读取规则提前天数；规则不存在或未配置时返回调用方给定默认值。 */
    int getRuleAdvanceDays(String ruleCode, int defaultValue);
}
