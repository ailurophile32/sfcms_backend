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

    void syncSupervisionAgreement(Long agreementId);

    void syncDqtUpload(Long uploadId);

    void scheduleAreaConfirmTasks(Long instanceId, Integer nodeRound, java.util.Date noticeDate);

    void publishJobAggregate(String jobNo, Collection<Long> planIds, int nodeRound,
            Collection<Long> recipientUserIds, String operator);

    boolean isRuleEnabled(String ruleCode);
}
