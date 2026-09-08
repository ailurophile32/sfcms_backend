package com.liangyu.system.service.impl;

import com.liangyu.common.core.domain.entity.SysUser;
import com.liangyu.common.exception.ServiceException;
import com.liangyu.common.utils.StringUtils;
import com.liangyu.system.domain.SysBusinessNotification;
import com.liangyu.system.domain.SysNotificationRule;
import com.liangyu.system.domain.SysNotificationRuleRecipient;
import com.liangyu.system.domain.SysNotificationSyncJob;
import com.liangyu.system.domain.SysNotificationUserState;
import com.liangyu.system.domain.dto.SysNotificationSettingSaveRequest;
import com.liangyu.system.enums.SysNotificationRuleCode;
import com.liangyu.system.mapper.SysNotificationMapper;
import com.liangyu.system.mapper.SysUserMapper;
import com.liangyu.system.service.ISysNotificationService;
import com.alibaba.fastjson2.JSON;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.Executor;
import java.util.stream.Collectors;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

/** 数据库持久化的通知规则和轻量版本实现。 */
@Service
public class SysNotificationServiceImpl implements ISysNotificationService
{
    private static final int MAX_DAYS = 365;
    private static final int SYNC_PENDING = 0;
    private static final int SYNC_RUNNING = 1;
    private static final int SYNC_COMPLETED = 2;
    private static final int SYNC_FAILED = 3;
    private static final int NOTICE_PENDING = 0;
    private static final int NOTICE_ACTIVE = 1;
    private static final int NOTICE_RESOLVED = 2;
    private static final int NOTICE_CANCELLED = 3;
    private static final int BATCH_SIZE = 500;
    private static final DateTimeFormatter TIME_FORMATTER = DateTimeFormatter.ofPattern("HH:mm");

    private final SysNotificationMapper notificationMapper;
    private final SysUserMapper userMapper;
    private final Executor taskExecutor;

    public SysNotificationServiceImpl(SysNotificationMapper notificationMapper, SysUserMapper userMapper,
            @Qualifier("threadPoolTaskExecutor") Executor taskExecutor)
    {
        this.notificationMapper = notificationMapper;
        this.userMapper = userMapper;
        this.taskExecutor = taskExecutor;
    }

    @Override
    public Map<String, Object> getSetting()
    {
        List<SysNotificationRule> rules = notificationMapper.selectRules();
        Map<Long, List<SysNotificationRuleRecipient>> recipients = notificationMapper.selectRuleRecipients().stream()
                .collect(Collectors.groupingBy(SysNotificationRuleRecipient::getRuleId));
        for (SysNotificationRule rule : rules)
        {
            rule.setRecipients(recipients.getOrDefault(rule.getRuleId(), Collections.emptyList()));
            rule.setIntegrated(SysNotificationRuleCode.valueOf(rule.getRuleCode()).isIntegrated());
        }
        Map<String, Object> result = new LinkedHashMap<>();
        int version = rules.stream().map(SysNotificationRule::getVersion).filter(v -> v != null)
                .max(Integer::compareTo).orElse(0);
        SysNotificationRule latest = rules.stream()
                .max((left, right) -> compareNullable(left.getUpdateTime(), right.getUpdateTime())).orElse(null);
        result.put("version", version);
        result.put("rules", rules);
        result.put("lastSavedBy", latest == null ? "" : latest.getUpdateBy());
        result.put("lastSavedTime", latest == null ? null : latest.getUpdateTime());
        result.put("latestSync", notificationMapper.selectLatestSyncJob());
        return result;
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public Map<String, Object> saveSetting(SysNotificationSettingSaveRequest request, String operator)
    {
        if (request == null || request.getVersion() == null || request.getRules() == null)
        {
            throw new ServiceException("通知设置数据不完整，请刷新后重试");
        }
        List<SysNotificationRule> storedRules = notificationMapper.selectRulesForUpdate();
        int currentVersion = storedRules.stream().map(SysNotificationRule::getVersion).filter(v -> v != null)
                .max(Integer::compareTo).orElse(0);
        if (currentVersion != request.getVersion())
        {
            throw new ServiceException("通知设置已被其他人修改，请刷新后重新保存");
        }
        Map<String, SysNotificationSettingSaveRequest.Rule> submitted = request.getRules().stream()
                .collect(Collectors.toMap(SysNotificationSettingSaveRequest.Rule::getRuleCode, value -> value,
                        (left, right) -> { throw new ServiceException("通知规则重复：" + left.getRuleCode()); }));
        if (submitted.size() != SysNotificationRuleCode.values().length)
        {
            throw new ServiceException("通知规则数量不完整，请刷新后重试");
        }
        int nextVersion = currentVersion + 1;
        for (SysNotificationRule stored : storedRules)
        {
            SysNotificationRuleCode code = parseRuleCode(stored.getRuleCode());
            SysNotificationSettingSaveRequest.Rule incoming = submitted.remove(stored.getRuleCode());
            if (incoming == null)
            {
                throw new ServiceException("缺少通知规则：" + stored.getRuleName());
            }
            validateRule(code, incoming);
            applyRule(stored, incoming, nextVersion, operator);
            notificationMapper.updateRule(stored);
            if (code.isRecipientsRequired())
            {
                replaceRecipients(stored, incoming.getRecipients(), operator);
            }
        }
        if (!submitted.isEmpty())
        {
            throw new ServiceException("存在未知通知规则：" + submitted.keySet().iterator().next());
        }
        createSyncJob(nextVersion, operator);
        runAfterCommit(this::processPendingSyncJobs);
        return getSetting();
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public Map<String, Object> restoreDefaults(Integer version, String operator)
    {
        List<SysNotificationRule> storedRules = notificationMapper.selectRulesForUpdate();
        int currentVersion = storedRules.stream().map(SysNotificationRule::getVersion).filter(v -> v != null)
                .max(Integer::compareTo).orElse(0);
        if (version == null || version != currentVersion)
        {
            throw new ServiceException("通知设置已发生变化，请刷新后重试");
        }
        Map<Long, List<SysNotificationRuleRecipient>> recipients = notificationMapper.selectRuleRecipients().stream()
                .filter(item -> Integer.valueOf(1).equals(item.getUserActiveFlag()))
                .collect(Collectors.groupingBy(SysNotificationRuleRecipient::getRuleId));
        int nextVersion = currentVersion + 1;
        for (SysNotificationRule rule : storedRules)
        {
            SysNotificationRuleCode code = parseRuleCode(rule.getRuleCode());
            boolean enabled = code.isEnabled();
            if (code.isRecipientsRequired() && recipients.getOrDefault(rule.getRuleId(), Collections.emptyList()).isEmpty())
            {
                enabled = false;
            }
            rule.setEnabledFlag(enabled ? 1 : 0);
            rule.setAdvanceDays(code.getAdvanceDays());
            rule.setDayMode(code.getDayMode());
            rule.setSendTime(code.name().startsWith("WITNESS_ADVANCE_") ? "08:00" : null);
            rule.setNuclearDays(code.getNuclearDays());
            rule.setConventionalDays(code.getConventionalDays());
            rule.setVersion(nextVersion);
            rule.setUpdateBy(operator);
            notificationMapper.updateRule(rule);
        }
        createSyncJob(nextVersion, operator);
        runAfterCommit(this::processPendingSyncJobs);
        return getSetting();
    }

    @Override
    public SysNotificationSyncJob getLatestSyncJob()
    {
        return notificationMapper.selectLatestSyncJob();
    }

    @Override
    public SysNotificationUserState getUserState(Long userId)
    {
        notificationMapper.ensureUserState(userId);
        SysNotificationUserState state = notificationMapper.selectUserState(userId);
        state.setBannerVisible(state.getActiveCount() != null && state.getActiveCount() > 0
                && (state.getAttentionVersion() > state.getDismissedAttentionVersion()
                    || state.getHighestLevel() > state.getDismissedLevel()));
        return state;
    }

    @Override
    public int dismissBanner(Long userId, long attentionVersion, int level)
    {
        return notificationMapper.dismissBanner(userId, attentionVersion, level);
    }

    @Override
    public void touchUsers(Collection<Long> userIds, boolean attention)
    {
        if (userIds == null)
        {
            return;
        }
        new HashSet<>(userIds).stream().filter(id -> id != null)
                .forEach(id -> notificationMapper.touchUserState(id, attention ? 1 : 0));
    }

    @Override
    public List<SysBusinessNotification> listBusinessNotifications(Long userId, Boolean unreadOnly, int limit)
    {
        return notificationMapper.selectBusinessNotificationPage(userId, unreadOnly, Math.max(1, Math.min(limit, 100)));
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public int markBusinessNotificationRead(Long notificationId, Long userId, boolean read)
    {
        int rows = notificationMapper.markBusinessNotificationRead(notificationId, userId, read ? 1 : 0);
        if (rows > 0)
        {
            notificationMapper.touchUserState(userId, 0);
        }
        return rows;
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public int markAllBusinessNotificationsRead(Long userId)
    {
        int rows = notificationMapper.markAllBusinessNotificationsRead(userId);
        if (rows > 0)
        {
            notificationMapper.touchUserState(userId, 0);
        }
        return rows;
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void saveBusinessNotification(SysBusinessNotification notification)
    {
        if (notification.getTriggerTime() == null || notification.getRecipientUserId() == null)
        {
            throw new ServiceException("业务通知缺少触发时间或接收人");
        }
        notification.setNotificationStatus(notification.getTriggerTime().getTime() <= System.currentTimeMillis()
                ? NOTICE_ACTIVE : NOTICE_PENDING);
        if (notification.getNotificationStatus() == NOTICE_ACTIVE)
        {
            notification.setActiveTime(new java.util.Date());
        }
        int rows = notificationMapper.upsertBusinessNotification(notification);
        if (rows > 0)
        {
            notificationMapper.touchUserState(notification.getRecipientUserId(),
                    notification.getNotificationStatus() == NOTICE_ACTIVE ? 1 : 0);
        }
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void closeBusinessNotifications(String ruleCode, String businessType, Long businessId,
            List<Long> keepRecipientIds, boolean resolved, String reason)
    {
        List<Long> affected = notificationMapper.selectSourceRecipientIds(ruleCode, businessType, businessId);
        int rows = notificationMapper.closeBusinessNotifications(ruleCode, businessType, businessId,
                keepRecipientIds, resolved ? NOTICE_RESOLVED : NOTICE_CANCELLED, reason);
        if (rows > 0)
        {
            touchUsers(affected, false);
        }
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void dispatchDueNotifications()
    {
        notificationMapper.activateDueWorkflowTasks(BATCH_SIZE);
        notificationMapper.updateDeadlineReminderStages(BATCH_SIZE);
        java.util.Date started = new java.util.Date(System.currentTimeMillis() - 1000L);
        notificationMapper.activateDueNotifications(BATCH_SIZE);
        touchChangedUsers(started);
        processPendingSyncJobs();
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void enqueueReconcile(String operator)
    {
        List<SysNotificationRule> rules = notificationMapper.selectRules();
        int version = rules.stream().map(SysNotificationRule::getVersion).filter(v -> v != null)
                .max(Integer::compareTo).orElse(0);
        createSyncJob(version, operator);
        runAfterCommit(this::processPendingSyncJobs);
    }

    @Override
    public void processPendingSyncJobs()
    {
        SysNotificationSyncJob job = notificationMapper.selectPendingSyncJob();
        if (job == null || notificationMapper.claimSyncJob(job.getSyncJobId()) == 0)
        {
            return;
        }
        try
        {
            java.util.Date started = new java.util.Date();
            int total = notificationMapper.countReconcileSources();
            notificationMapper.reconcilePendingAreaConfirmTasks();
            notificationMapper.reconcileInternalAdvance(null);
            notificationMapper.closeInvalidInternalAdvance(null);
            notificationMapper.reconcileUnlinkedNotice(null);
            notificationMapper.closeInvalidUnlinkedNotice(null);
            notificationMapper.reconcileAgreementUnsigned(null);
            notificationMapper.closeInvalidAgreementUnsigned(null);
            notificationMapper.syncAgreementRemindStatus(null);
            notificationMapper.reconcileDqtUpload(null);
            notificationMapper.closeInvalidDqtUpload(null);
            Set<Long> attentionUsers = new HashSet<>(notificationMapper.selectChangedAttentionRecipientIds(started));
            for (Long userId : notificationMapper.selectChangedRecipientIds(started))
            {
                notificationMapper.touchUserState(userId, attentionUsers.contains(userId) ? 1 : 0);
            }
            notificationMapper.updateSyncJobProgress(job.getSyncJobId(), total, total);
            notificationMapper.finishSyncJob(job.getSyncJobId(), SYNC_COMPLETED, null);
        }
        catch (Exception ex)
        {
            notificationMapper.finishSyncJob(job.getSyncJobId(), SYNC_FAILED,
                    StringUtils.substring(ex.getMessage(), 0, 1000));
        }
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void syncInternalWitnessPlan(Long planId)
    {
        Set<Long> affected = sourceRecipients("WITNESS_ADVANCE_INTERNAL", "INTERNAL_WITNESS_PLAN", planId);
        affected.addAll(sourceRecipients("IWP_UNLINKED_NOTICE", "INTERNAL_WITNESS_PLAN", planId));
        int changes = notificationMapper.reconcileInternalAdvance(planId)
                + notificationMapper.closeInvalidInternalAdvance(planId)
                + notificationMapper.reconcileUnlinkedNotice(planId)
                + notificationMapper.closeInvalidUnlinkedNotice(planId);
        affected.addAll(sourceRecipients("WITNESS_ADVANCE_INTERNAL", "INTERNAL_WITNESS_PLAN", planId));
        affected.addAll(sourceRecipients("IWP_UNLINKED_NOTICE", "INTERNAL_WITNESS_PLAN", planId));
        Set<Long> attention = activeSourceRecipients("WITNESS_ADVANCE_INTERNAL", "INTERNAL_WITNESS_PLAN", planId);
        attention.addAll(activeSourceRecipients("IWP_UNLINKED_NOTICE", "INTERNAL_WITNESS_PLAN", planId));
        touchSourceUsers(changes, affected, attention);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void syncSupervisionAgreement(Long agreementId)
    {
        Set<Long> affected = sourceRecipients("AGREEMENT_UNSIGNED", "SUPERVISION_AGREEMENT", agreementId);
        int changes = notificationMapper.reconcileAgreementUnsigned(agreementId)
                + notificationMapper.closeInvalidAgreementUnsigned(agreementId);
        notificationMapper.syncAgreementRemindStatus(agreementId);
        affected.addAll(sourceRecipients("AGREEMENT_UNSIGNED", "SUPERVISION_AGREEMENT", agreementId));
        touchSourceUsers(changes, affected,
                activeSourceRecipients("AGREEMENT_UNSIGNED", "SUPERVISION_AGREEMENT", agreementId));
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void syncDqtUpload(Long uploadId)
    {
        Set<Long> affected = sourceRecipients("DQT_UPLOAD", "DQT_UPLOAD", uploadId);
        int changes = notificationMapper.reconcileDqtUpload(uploadId)
                + notificationMapper.closeInvalidDqtUpload(uploadId);
        affected.addAll(sourceRecipients("DQT_UPLOAD", "DQT_UPLOAD", uploadId));
        touchSourceUsers(changes, affected, activeSourceRecipients("DQT_UPLOAD", "DQT_UPLOAD", uploadId));
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void scheduleAreaConfirmTasks(Long instanceId, Integer nodeRound, java.util.Date noticeDate)
    {
        SysNotificationRule areaRule = notificationMapper.selectRuleByCode("IWP_AREA_CONFIRM_LEAD");
        SysNotificationRule timeRule = notificationMapper.selectRuleByCode("WITNESS_ADVANCE_INTERNAL");
        if (areaRule == null || !Integer.valueOf(1).equals(areaRule.getEnabledFlag()) || noticeDate == null)
        {
            return;
        }
        java.time.LocalDate base = noticeDate.toInstant().atZone(java.time.ZoneId.systemDefault()).toLocalDate();
        java.time.LocalTime sendTime = StringUtils.isEmpty(timeRule == null ? null : timeRule.getSendTime())
                ? java.time.LocalTime.MIDNIGHT : java.time.LocalTime.parse(timeRule.getSendTime(), TIME_FORMATTER);
        java.time.LocalDateTime trigger = SysNotificationRuleEngine.areaConfirmTrigger(base,
                areaRule.getAdvanceDays() == null ? 0 : areaRule.getAdvanceDays(), sendTime);
        java.util.Date notifyTime = java.util.Date.from(trigger.atZone(java.time.ZoneId.systemDefault()).toInstant());
        notificationMapper.scheduleAreaConfirmTasks(instanceId, nodeRound, notifyTime,
                notifyTime.getTime() <= System.currentTimeMillis() ? 1 : 0);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void publishJobAggregate(String jobNo, Collection<Long> planIds, int nodeRound,
            Collection<Long> recipientUserIds, String operator)
    {
        SysNotificationRule rule = notificationMapper.selectRuleByCode("IWP_JOB_AGGREGATE");
        if (rule == null || !Integer.valueOf(1).equals(rule.getEnabledFlag())
                || planIds == null || planIds.isEmpty() || recipientUserIds == null)
        {
            return;
        }
        List<Long> normalizedPlanIds = planIds.stream().filter(java.util.Objects::nonNull).distinct().sorted()
                .collect(Collectors.toList());
        String businessKey = SysNotificationRuleEngine.aggregateBusinessKey(jobNo, normalizedPlanIds, nodeRound);
        for (Long userId : new HashSet<>(recipientUserIds))
        {
            if (userId == null)
            {
                continue;
            }
            SysUser user = userMapper.selectUserById(userId);
            if (user == null || !"0".equals(user.getStatus()) || !"0".equals(user.getDelFlag()))
            {
                continue;
            }
            SysBusinessNotification notification = new SysBusinessNotification();
            notification.setRuleCode(rule.getRuleCode());
            notification.setBusinessType("INTERNAL_WITNESS_PLAN");
            notification.setBusinessId(normalizedPlanIds.get(0));
            notification.setBusinessKey(businessKey);
            notification.setFormKey(5);
            notification.setRecipientUserId(userId);
            notification.setRecipientNameSnapshot(user.getNickName());
            notification.setTitle("厂内见证计划下达通知");
            notification.setContent("工号 " + StringUtils.defaultIfEmpty(jobNo, "-") + " 已下达 "
                    + normalizedPlanIds.size() + " 条见证计划，请及时确认。");
            notification.setPriority(0);
            Map<String, Object> payload = new LinkedHashMap<>();
            payload.put("jobNo", jobNo);
            payload.put("planIds", normalizedPlanIds);
            notification.setPayloadJson(JSON.toJSONString(payload));
            notification.setTriggerTime(new java.util.Date());
            notification.setCreateBy(operator);
            notification.setUpdateBy(operator);
            saveBusinessNotification(notification);
        }
    }

    @Override
    public boolean isRuleEnabled(String ruleCode)
    {
        SysNotificationRule rule = notificationMapper.selectRuleByCode(ruleCode);
        return rule != null && Integer.valueOf(1).equals(rule.getEnabledFlag());
    }

    private void touchChangedUsers(java.util.Date started)
    {
        Set<Long> attentionUsers = new HashSet<>(notificationMapper.selectChangedAttentionRecipientIds(started));
        for (Long userId : notificationMapper.selectChangedRecipientIds(started))
        {
            notificationMapper.touchUserState(userId, attentionUsers.contains(userId) ? 1 : 0);
        }
    }

    private Set<Long> sourceRecipients(String ruleCode, String businessType, Long businessId)
    {
        return new HashSet<>(notificationMapper.selectSourceRecipientIds(ruleCode, businessType, businessId));
    }

    private Set<Long> activeSourceRecipients(String ruleCode, String businessType, Long businessId)
    {
        return new HashSet<>(notificationMapper.selectActiveUnreadSourceRecipientIds(ruleCode, businessType, businessId));
    }

    private void touchSourceUsers(int changes, Set<Long> affected, Set<Long> attention)
    {
        if (changes <= 0)
        {
            return;
        }
        for (Long userId : affected)
        {
            notificationMapper.touchUserState(userId, attention.contains(userId) ? 1 : 0);
        }
    }

    private void validateRule(SysNotificationRuleCode code, SysNotificationSettingSaveRequest.Rule rule)
    {
        if ((code == SysNotificationRuleCode.TODO_DUE_SOON
                || code == SysNotificationRuleCode.IWP_AREA_CONFIRM_LEAD) && rule.getAdvanceDays() == null)
        {
            throw new ServiceException(code.getRuleName() + "的提前天数不能为空");
        }
        if (code == SysNotificationRuleCode.IWP_UNLINKED_NOTICE
                && (rule.getNuclearDays() == null || rule.getConventionalDays() == null))
        {
            throw new ServiceException(code.getRuleName() + "的核电类和常规项目提前天数不能为空");
        }
        if (Boolean.TRUE.equals(rule.getEnabled()) && code.name().startsWith("WITNESS_ADVANCE_")
                && StringUtils.isEmpty(rule.getSendTime()))
        {
            throw new ServiceException(code.getRuleName() + "的发送时刻不能为空");
        }
        validateDays(rule.getAdvanceDays(), "提前天数");
        validateDays(rule.getNuclearDays(), "核电类提前天数");
        validateDays(rule.getConventionalDays(), "常规类提前天数");
        if (rule.getDayMode() != null && rule.getDayMode() != 0 && rule.getDayMode() != 1)
        {
            throw new ServiceException(code.getRuleName() + "日期口径不合法");
        }
        if (StringUtils.isNotEmpty(rule.getSendTime()))
        {
            try
            {
                LocalTime.parse(rule.getSendTime(), TIME_FORMATTER);
            }
            catch (DateTimeParseException ex)
            {
                throw new ServiceException(code.getRuleName() + "发送时刻格式不合法");
            }
        }
        if (Boolean.TRUE.equals(rule.getEnabled()) && code.isRecipientsRequired())
        {
            if (rule.getRecipients() == null || rule.getRecipients().isEmpty())
            {
                throw new ServiceException(code.getRuleName() + "启用时至少选择一名接收人");
            }
            for (SysNotificationSettingSaveRequest.Recipient recipient : rule.getRecipients())
            {
                SysUser user = recipient.getUserId() == null ? null : userMapper.selectUserById(recipient.getUserId());
                if (user == null || !"0".equals(user.getStatus()) || !"0".equals(user.getDelFlag()))
                {
                    throw new ServiceException(code.getRuleName() + "存在停用或不存在的接收人，请重新选择");
                }
                recipient.setUserName(user.getNickName());
            }
        }
    }

    private void validateDays(Integer days, String label)
    {
        if (days != null && (days < 0 || days > MAX_DAYS))
        {
            throw new ServiceException(label + "必须为0至365的整数");
        }
    }

    private void applyRule(SysNotificationRule target, SysNotificationSettingSaveRequest.Rule source,
            int version, String operator)
    {
        target.setEnabledFlag(Boolean.TRUE.equals(source.getEnabled()) ? 1 : 0);
        target.setAdvanceDays(source.getAdvanceDays());
        target.setDayMode(source.getDayMode() == null ? 0 : source.getDayMode());
        target.setSendTime(StringUtils.isEmpty(source.getSendTime()) ? null : source.getSendTime());
        target.setNuclearDays(source.getNuclearDays());
        target.setConventionalDays(source.getConventionalDays());
        target.setVersion(version);
        target.setUpdateBy(operator);
    }

    private void replaceRecipients(SysNotificationRule rule,
            List<SysNotificationSettingSaveRequest.Recipient> recipients, String operator)
    {
        notificationMapper.deactivateRuleRecipients(rule.getRuleId(), operator);
        if (recipients == null)
        {
            return;
        }
        Set<Long> seen = new HashSet<>();
        for (SysNotificationSettingSaveRequest.Recipient incoming : recipients)
        {
            if (incoming.getUserId() == null || !seen.add(incoming.getUserId()))
            {
                continue;
            }
            SysUser user = userMapper.selectUserById(incoming.getUserId());
            if (user == null || !"0".equals(user.getStatus()) || !"0".equals(user.getDelFlag()))
            {
                throw new ServiceException(rule.getRuleName() + "存在停用或不存在的接收人，请重新选择");
            }
            SysNotificationRuleRecipient recipient = new SysNotificationRuleRecipient();
            recipient.setRuleId(rule.getRuleId());
            recipient.setUserId(user.getUserId());
            recipient.setUserNameSnapshot(user.getNickName());
            recipient.setCreateBy(operator);
            recipient.setUpdateBy(operator);
            notificationMapper.upsertRuleRecipient(recipient);
        }
    }

    private void createSyncJob(int version, String operator)
    {
        SysNotificationSyncJob job = new SysNotificationSyncJob();
        job.setJobType("RULE_RECONCILE");
        job.setRuleVersion(version);
        job.setJobStatus(SYNC_PENDING);
        job.setTotalCount(0);
        job.setProcessedCount(0);
        job.setRetryCount(0);
        job.setCreateBy(operator);
        job.setUpdateBy(operator);
        notificationMapper.insertSyncJob(job);
    }

    private SysNotificationRuleCode parseRuleCode(String code)
    {
        try
        {
            return SysNotificationRuleCode.valueOf(code);
        }
        catch (IllegalArgumentException ex)
        {
            throw new ServiceException("数据库存在未知通知规则：" + code);
        }
    }

    private void runAfterCommit(Runnable task)
    {
        if (TransactionSynchronizationManager.isSynchronizationActive())
        {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization()
            {
                @Override
                public void afterCommit()
                {
                    taskExecutor.execute(task);
                }
            });
        }
        else
        {
            taskExecutor.execute(task);
        }
    }

    private int compareNullable(java.util.Date left, java.util.Date right)
    {
        if (left == null) return right == null ? 0 : -1;
        return right == null ? 1 : left.compareTo(right);
    }
}
