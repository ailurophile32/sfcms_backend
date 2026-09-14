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
import com.liangyu.system.enums.SfDqtUploadProcessStatus;
import com.liangyu.system.enums.SfInternalWitnessPlanStatus;
import com.liangyu.system.enums.SfSupplierWitnessPlanStatus;
import com.liangyu.system.enums.SfSupervisionAgreementDecomposeStatus;
import com.liangyu.system.enums.SysBusinessNotificationStatus;
import com.liangyu.system.enums.SysNotificationRuleCode;
import com.liangyu.system.enums.SysNotificationSyncJobStatus;
import com.liangyu.system.enums.WorkflowTaskRecordType;
import com.liangyu.system.enums.WorkflowTaskStatus;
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
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

/** 数据库持久化的通知规则和轻量版本实现。 */
@Service
public class SysNotificationServiceImpl implements ISysNotificationService
{
    private static final Logger LOG = LoggerFactory.getLogger(SysNotificationServiceImpl.class);
    private static final int MAX_DAYS = 365;
    private static final int BATCH_SIZE = 500;
    private static final int READ_STATUS_UNREAD = 0;
    private static final int READ_STATUS_READ = 1;
    private static final int NOTIFY_STATUS_WAITING = 0;
    private static final int NOTIFY_STATUS_ACTIVE = 1;
    private static final int DEADLINE_STAGE_NORMAL = 0;
    private static final int DEADLINE_STAGE_SOON = 1;
    private static final int DEADLINE_STAGE_OVERDUE = 2;
    private static final String AGREEMENT_REMIND_PENDING = "0";
    private static final String AGREEMENT_REMIND_SENT = "1";
    private static final String AGREEMENT_REMIND_HANDLED = "2";
    private static final List<Integer> INTERNAL_ADVANCE_PLAN_STATUSES = List.of(
            SfInternalWitnessPlanStatus.ISSUED_CONFIRMING.getCode(),
            SfInternalWitnessPlanStatus.NOTICE_READY.getCode());
    private static final List<Integer> SUPPLIER_ADVANCE_PLAN_STATUSES = List.of(
            SfSupplierWitnessPlanStatus.ISSUED_CONFIRMING.getCode(),
            SfSupplierWitnessPlanStatus.NOTICE_READY.getCode());
    private static final List<String> AGREEMENT_RISK_DECOMPOSE_STATUSES = List.of(
            SfSupervisionAgreementDecomposeStatus.PARTIALLY_DECOMPOSED.getCode(),
            SfSupervisionAgreementDecomposeStatus.DECOMPOSED.getCode());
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
        SysNotificationUserState state = notificationMapper.selectUserState(userId,
                SysBusinessNotificationStatus.ACTIVE.getCode(), READ_STATUS_UNREAD,
                WorkflowTaskStatus.PENDING.getCode(), NOTIFY_STATUS_ACTIVE,
                DEADLINE_STAGE_OVERDUE, DEADLINE_STAGE_SOON, DEADLINE_STAGE_NORMAL);
        state = normalizeUserState(state, userId);
        state.setBannerVisible(state.getActiveCount() > 0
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
        return notificationMapper.selectBusinessNotificationPage(userId, unreadOnly,
                SysBusinessNotificationStatus.ACTIVE.getCode(), READ_STATUS_UNREAD,
                Math.max(1, Math.min(limit, 100)));
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public int markBusinessNotificationRead(Long notificationId, Long userId, boolean read)
    {
        int rows = notificationMapper.markBusinessNotificationRead(notificationId, userId,
                read ? READ_STATUS_READ : READ_STATUS_UNREAD, SysBusinessNotificationStatus.ACTIVE.getCode(),
                READ_STATUS_READ);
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
        int rows = notificationMapper.markAllBusinessNotificationsRead(userId,
                SysBusinessNotificationStatus.ACTIVE.getCode(), READ_STATUS_UNREAD, READ_STATUS_READ);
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
                ? SysBusinessNotificationStatus.ACTIVE.getCode() : SysBusinessNotificationStatus.PENDING.getCode());
        if (notification.getNotificationStatus() == SysBusinessNotificationStatus.ACTIVE.getCode())
        {
            notification.setActiveTime(new java.util.Date());
        }
        notification.getParams().put("closedNotificationStatuses", SysBusinessNotificationStatus.closedCodes());
        notification.getParams().put("activeNotificationStatus", SysBusinessNotificationStatus.ACTIVE.getCode());
        notification.getParams().put("unreadReadStatus", READ_STATUS_UNREAD);
        int rows = notificationMapper.upsertBusinessNotification(notification);
        if (rows > 0)
        {
            notificationMapper.touchUserState(notification.getRecipientUserId(),
                    notification.getNotificationStatus() == SysBusinessNotificationStatus.ACTIVE.getCode() ? 1 : 0);
        }
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void closeBusinessNotifications(String ruleCode, String businessType, Long businessId,
            List<Long> keepRecipientIds, boolean resolved, String reason)
    {
        List<Long> affected = notificationMapper.selectSourceRecipientIds(ruleCode, businessType, businessId,
                SysBusinessNotificationStatus.openCodes());
        int rows = notificationMapper.closeBusinessNotifications(ruleCode, businessType, businessId,
                keepRecipientIds, resolved ? SysBusinessNotificationStatus.RESOLVED.getCode()
                        : SysBusinessNotificationStatus.CANCELLED.getCode(), reason,
                SysBusinessNotificationStatus.openCodes());
        if (rows > 0)
        {
            touchUsers(affected, false);
        }
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void dispatchDueNotifications()
    {
        notificationMapper.activateDueWorkflowTasks(BATCH_SIZE, NOTIFY_STATUS_WAITING, NOTIFY_STATUS_ACTIVE,
                WorkflowTaskStatus.PENDING.getCode());
        notificationMapper.updateDeadlineReminderStages(BATCH_SIZE, NOTIFY_STATUS_ACTIVE,
                WorkflowTaskStatus.PENDING.getCode(), WorkflowTaskRecordType.TASK.getCode(), DEADLINE_STAGE_OVERDUE,
                DEADLINE_STAGE_SOON, DEADLINE_STAGE_NORMAL);
        java.util.Date started = new java.util.Date(System.currentTimeMillis() - 1000L);
        closeInvalidInternalDueSoon(null);
        closeInvalidSupplierDueSoon(null);
        notificationMapper.activateDueNotifications(BATCH_SIZE, SysBusinessNotificationStatus.PENDING.getCode(),
                SysBusinessNotificationStatus.ACTIVE.getCode(), INTERNAL_ADVANCE_PLAN_STATUSES,
                SfInternalWitnessPlanStatus.NOTICE_READY.getCode(), WorkflowTaskRecordType.TASK.getCode(),
                WorkflowTaskStatus.PENDING.getCode());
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
        SysNotificationSyncJob job = notificationMapper.selectPendingSyncJob(SysNotificationSyncJobStatus.retryableCodes());
        if (job == null || notificationMapper.claimSyncJob(job.getSyncJobId(),
                SysNotificationSyncJobStatus.RUNNING.getCode(), SysNotificationSyncJobStatus.retryableCodes()) == 0)
        {
            return;
        }
        try
        {
            java.util.Date started = new java.util.Date();
            int total = notificationMapper.countReconcileSources();
            logSupplierRecipientIssues();
            reconcilePendingAreaConfirmTasks();
            reconcileInternalAdvance(null);
            closeInvalidInternalAdvance(null);
            reconcileSupplierAdvance(null);
            closeInvalidSupplierAdvance(null);
            reconcileInternalDueSoon(null);
            closeInvalidInternalDueSoon(null);
            reconcileSupplierDueSoon(null);
            closeInvalidSupplierDueSoon(null);
            reconcileUnlinkedNotice(null);
            closeInvalidUnlinkedNotice(null);
            reconcileAgreementUnsigned(null);
            closeInvalidAgreementUnsigned(null);
            syncAgreementRemindStatus(null);
            reconcileDqtUpload(null);
            closeInvalidDqtUpload(null);
            Set<Long> attentionUsers = new HashSet<>(notificationMapper.selectChangedAttentionRecipientIds(started,
                    SysBusinessNotificationStatus.ACTIVE.getCode(), READ_STATUS_UNREAD));
            for (Long userId : notificationMapper.selectChangedRecipientIds(started))
            {
                notificationMapper.touchUserState(userId, attentionUsers.contains(userId) ? 1 : 0);
            }
            notificationMapper.updateSyncJobProgress(job.getSyncJobId(), total, total,
                    SysNotificationSyncJobStatus.RUNNING.getCode());
            notificationMapper.finishSyncJob(job.getSyncJobId(), SysNotificationSyncJobStatus.COMPLETED.getCode(), null);
        }
        catch (Exception ex)
        {
            notificationMapper.finishSyncJob(job.getSyncJobId(), SysNotificationSyncJobStatus.FAILED.getCode(),
                    StringUtils.substring(ex.getMessage(), 0, 1000));
        }
    }

    /** 全量规则重算时批量记录存量供方计划的联系人匹配异常。 */
    private void logSupplierRecipientIssues()
    {
        for (Map<String, Object> issue : notificationMapper.selectSupplierRecipientIssues(
                SUPPLIER_ADVANCE_PLAN_STATUSES, SfSupplierWitnessPlanStatus.EXECUTION_DONE.getCode()))
        {
            LOG.warn("供方见证计划通知跳过：planId={}，联系人={}，有效用户精确匹配数={}",
                    issue.get("planId"), issue.get("supplierContact"), issue.get("matchCount"));
        }
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void syncInternalWitnessPlan(Long planId)
    {
        Set<Long> affected = sourceRecipients("WITNESS_ADVANCE_INTERNAL", "INTERNAL_WITNESS_PLAN", planId);
        affected.addAll(sourceRecipients("IWP_UNLINKED_NOTICE", "INTERNAL_WITNESS_PLAN", planId));
        affected.addAll(sourceRecipients("TODO_DUE_SOON", "INTERNAL_WITNESS_PLAN", planId));
        int changes = reconcileInternalAdvance(planId)
                + closeInvalidInternalAdvance(planId)
                + reconcileInternalDueSoon(planId)
                + closeInvalidInternalDueSoon(planId)
                + reconcileUnlinkedNotice(planId)
                + closeInvalidUnlinkedNotice(planId);
        affected.addAll(sourceRecipients("WITNESS_ADVANCE_INTERNAL", "INTERNAL_WITNESS_PLAN", planId));
        affected.addAll(sourceRecipients("IWP_UNLINKED_NOTICE", "INTERNAL_WITNESS_PLAN", planId));
        affected.addAll(sourceRecipients("TODO_DUE_SOON", "INTERNAL_WITNESS_PLAN", planId));
        Set<Long> attention = activeSourceRecipients("WITNESS_ADVANCE_INTERNAL", "INTERNAL_WITNESS_PLAN", planId);
        attention.addAll(activeSourceRecipients("IWP_UNLINKED_NOTICE", "INTERNAL_WITNESS_PLAN", planId));
        attention.addAll(activeSourceRecipients("TODO_DUE_SOON", "INTERNAL_WITNESS_PLAN", planId));
        touchSourceUsers(changes, affected, attention);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void syncSupplierWitnessPlan(Long planId)
    {
        logSupplierRecipientIssue(planId);
        Set<Long> affected = sourceRecipients("WITNESS_ADVANCE_SUPPLIER", "SUPPLIER_WITNESS_PLAN", planId);
        affected.addAll(sourceRecipients("TODO_DUE_SOON", "SUPPLIER_WITNESS_PLAN", planId));
        int changes = reconcileSupplierAdvance(planId)
                + closeInvalidSupplierAdvance(planId)
                + reconcileSupplierDueSoon(planId)
                + closeInvalidSupplierDueSoon(planId);
        affected.addAll(sourceRecipients("WITNESS_ADVANCE_SUPPLIER", "SUPPLIER_WITNESS_PLAN", planId));
        affected.addAll(sourceRecipients("TODO_DUE_SOON", "SUPPLIER_WITNESS_PLAN", planId));
        Set<Long> attention = activeSourceRecipients("WITNESS_ADVANCE_SUPPLIER", "SUPPLIER_WITNESS_PLAN", planId);
        attention.addAll(activeSourceRecipients("TODO_DUE_SOON", "SUPPLIER_WITNESS_PLAN", planId));
        touchSourceUsers(changes, affected, attention);
    }

    /** 供方联系人无法唯一定位时保留可检索日志，不向相似姓名或兜底人员误发。 */
    private void logSupplierRecipientIssue(Long planId)
    {
        if (planId == null)
        {
            return;
        }
        String contact = StringUtils.trim(notificationMapper.selectSupplierContactByPlanId(planId));
        if (StringUtils.isEmpty(contact))
        {
            LOG.warn("供方见证计划通知跳过：planId={}，供方联系人为空", planId);
            return;
        }
        SysUser query = new SysUser();
        query.setNickName(contact);
        query.setStatus("0");
        query.setActiveFlag("Y");
        long matches = userMapper.selectUserList(query).stream()
                .filter(user -> contact.equals(StringUtils.trim(user.getNickName())))
                .count();
        if (matches != 1)
        {
            LOG.warn("供方见证计划通知跳过：planId={}，联系人={}，有效用户精确匹配数={}",
                    planId, contact, matches);
        }
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void syncSupervisionAgreement(Long agreementId)
    {
        Set<Long> affected = sourceRecipients("AGREEMENT_UNSIGNED", "SUPERVISION_AGREEMENT", agreementId);
        int changes = reconcileAgreementUnsigned(agreementId)
                + closeInvalidAgreementUnsigned(agreementId);
        syncAgreementRemindStatus(agreementId);
        affected.addAll(sourceRecipients("AGREEMENT_UNSIGNED", "SUPERVISION_AGREEMENT", agreementId));
        touchSourceUsers(changes, affected,
                activeSourceRecipients("AGREEMENT_UNSIGNED", "SUPERVISION_AGREEMENT", agreementId));
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void syncDqtUpload(Long uploadId)
    {
        Set<Long> affected = sourceRecipients("DQT_UPLOAD", "DQT_UPLOAD", uploadId);
        int changes = reconcileDqtUpload(uploadId)
                + closeInvalidDqtUpload(uploadId);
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
        java.time.LocalTime sendTime = StringUtils.isEmpty(timeRule == null ? null : timeRule.getSendTime())
                ? java.time.LocalTime.MIDNIGHT : java.time.LocalTime.parse(timeRule.getSendTime(), TIME_FORMATTER);
        java.time.LocalDate base = noticeDate.toInstant().atZone(java.time.ZoneId.systemDefault()).toLocalDate();
        java.time.LocalDateTime trigger = base.atTime(sendTime);
        java.util.Date notifyTime = java.util.Date.from(trigger.atZone(java.time.ZoneId.systemDefault()).toInstant());
        notificationMapper.scheduleAreaConfirmTasks(instanceId, nodeRound, notifyTime,
                notifyTime.getTime() <= System.currentTimeMillis() ? NOTIFY_STATUS_ACTIVE : NOTIFY_STATUS_WAITING,
                WorkflowTaskRecordType.CC_NOTICE.getCode(), WorkflowTaskStatus.PENDING.getCode());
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

    @Override
    public int getRuleAdvanceDays(String ruleCode, int defaultValue)
    {
        SysNotificationRule rule = notificationMapper.selectRuleByCode(ruleCode);
        return rule == null || rule.getAdvanceDays() == null ? defaultValue : rule.getAdvanceDays();
    }

    private void touchChangedUsers(java.util.Date started)
    {
        Set<Long> attentionUsers = new HashSet<>(notificationMapper.selectChangedAttentionRecipientIds(started,
                SysBusinessNotificationStatus.ACTIVE.getCode(), READ_STATUS_UNREAD));
        for (Long userId : notificationMapper.selectChangedRecipientIds(started))
        {
            notificationMapper.touchUserState(userId, attentionUsers.contains(userId) ? 1 : 0);
        }
    }

    private Set<Long> sourceRecipients(String ruleCode, String businessType, Long businessId)
    {
        return new HashSet<>(notificationMapper.selectSourceRecipientIds(ruleCode, businessType, businessId,
                SysBusinessNotificationStatus.openCodes()));
    }

    private Set<Long> activeSourceRecipients(String ruleCode, String businessType, Long businessId)
    {
        return new HashSet<>(notificationMapper.selectActiveUnreadSourceRecipientIds(ruleCode, businessType, businessId,
                SysBusinessNotificationStatus.ACTIVE.getCode(), READ_STATUS_UNREAD));
    }

    private int reconcileInternalAdvance(Long businessId)
    {
        return notificationMapper.reconcileInternalAdvance(businessId, SysBusinessNotificationStatus.ACTIVE.getCode(),
                SysBusinessNotificationStatus.PENDING.getCode(), READ_STATUS_UNREAD,
                SysBusinessNotificationStatus.closedCodes(), INTERNAL_ADVANCE_PLAN_STATUSES);
    }

    private int closeInvalidInternalAdvance(Long businessId)
    {
        return notificationMapper.closeInvalidInternalAdvance(businessId, SysBusinessNotificationStatus.CANCELLED.getCode(),
                SysBusinessNotificationStatus.openCodes(), INTERNAL_ADVANCE_PLAN_STATUSES);
    }

    private int reconcileSupplierAdvance(Long businessId)
    {
        return notificationMapper.reconcileSupplierAdvance(businessId,
                SysBusinessNotificationStatus.ACTIVE.getCode(), SysBusinessNotificationStatus.PENDING.getCode(),
                READ_STATUS_UNREAD, SysBusinessNotificationStatus.closedCodes(), SUPPLIER_ADVANCE_PLAN_STATUSES);
    }

    private int closeInvalidSupplierAdvance(Long businessId)
    {
        return notificationMapper.closeInvalidSupplierAdvance(businessId,
                SysBusinessNotificationStatus.CANCELLED.getCode(), SysBusinessNotificationStatus.openCodes(),
                SUPPLIER_ADVANCE_PLAN_STATUSES);
    }

    private int reconcileInternalDueSoon(Long businessId)
    {
        return notificationMapper.reconcileInternalDueSoon(businessId,
                SysBusinessNotificationStatus.ACTIVE.getCode(), SysBusinessNotificationStatus.PENDING.getCode(),
                READ_STATUS_UNREAD, SysBusinessNotificationStatus.closedCodes(),
                SfInternalWitnessPlanStatus.EXECUTION_DONE.getCode(), SfInternalWitnessPlanStatus.CANCELLED.getCode());
    }

    private int closeInvalidInternalDueSoon(Long businessId)
    {
        return notificationMapper.closeInvalidInternalDueSoon(businessId,
                SysBusinessNotificationStatus.RESOLVED.getCode(), SysBusinessNotificationStatus.openCodes(),
                SfInternalWitnessPlanStatus.EXECUTION_DONE.getCode(), SfInternalWitnessPlanStatus.CANCELLED.getCode());
    }

    private int reconcileSupplierDueSoon(Long businessId)
    {
        return notificationMapper.reconcileSupplierDueSoon(businessId,
                SysBusinessNotificationStatus.ACTIVE.getCode(), SysBusinessNotificationStatus.PENDING.getCode(),
                READ_STATUS_UNREAD, SysBusinessNotificationStatus.closedCodes(),
                SfSupplierWitnessPlanStatus.EXECUTION_DONE.getCode());
    }

    private int closeInvalidSupplierDueSoon(Long businessId)
    {
        return notificationMapper.closeInvalidSupplierDueSoon(businessId,
                SysBusinessNotificationStatus.RESOLVED.getCode(), SysBusinessNotificationStatus.openCodes(),
                SfSupplierWitnessPlanStatus.EXECUTION_DONE.getCode());
    }

    private int reconcileUnlinkedNotice(Long businessId)
    {
        return notificationMapper.reconcileUnlinkedNotice(businessId, SysBusinessNotificationStatus.ACTIVE.getCode(),
                SysBusinessNotificationStatus.PENDING.getCode(), READ_STATUS_UNREAD,
                SysBusinessNotificationStatus.closedCodes(),
                SfInternalWitnessPlanStatus.NOTICE_READY.getCode(), WorkflowTaskRecordType.TASK.getCode(),
                WorkflowTaskStatus.PENDING.getCode());
    }

    private int closeInvalidUnlinkedNotice(Long businessId)
    {
        return notificationMapper.closeInvalidUnlinkedNotice(businessId, SysBusinessNotificationStatus.RESOLVED.getCode(),
                SysBusinessNotificationStatus.openCodes(), SfInternalWitnessPlanStatus.NOTICE_READY.getCode(),
                WorkflowTaskRecordType.TASK.getCode(), WorkflowTaskStatus.PENDING.getCode());
    }

    private int reconcileAgreementUnsigned(Long businessId)
    {
        return notificationMapper.reconcileAgreementUnsigned(businessId, SysBusinessNotificationStatus.ACTIVE.getCode(),
                READ_STATUS_UNREAD, SysBusinessNotificationStatus.closedCodes(), AGREEMENT_RISK_DECOMPOSE_STATUSES);
    }

    private int closeInvalidAgreementUnsigned(Long businessId)
    {
        return notificationMapper.closeInvalidAgreementUnsigned(businessId,
                SysBusinessNotificationStatus.RESOLVED.getCode(), SysBusinessNotificationStatus.openCodes(),
                AGREEMENT_RISK_DECOMPOSE_STATUSES);
    }

    private int syncAgreementRemindStatus(Long businessId)
    {
        return notificationMapper.syncAgreementRemindStatus(businessId, SysBusinessNotificationStatus.ACTIVE.getCode(),
                AGREEMENT_REMIND_PENDING, AGREEMENT_REMIND_SENT, AGREEMENT_REMIND_HANDLED);
    }

    private int reconcileDqtUpload(Long businessId)
    {
        return notificationMapper.reconcileDqtUpload(businessId, SysBusinessNotificationStatus.ACTIVE.getCode(),
                READ_STATUS_UNREAD, SysBusinessNotificationStatus.closedCodes(),
                SfDqtUploadProcessStatus.PENDING.getCode());
    }

    private int closeInvalidDqtUpload(Long businessId)
    {
        return notificationMapper.closeInvalidDqtUpload(businessId, SysBusinessNotificationStatus.RESOLVED.getCode(),
                SysBusinessNotificationStatus.openCodes(), SfDqtUploadProcessStatus.PENDING.getCode());
    }

    private int reconcilePendingAreaConfirmTasks()
    {
        return notificationMapper.reconcilePendingAreaConfirmTasks(
                SfInternalWitnessPlanStatus.ISSUED_CONFIRMING.getCode(), WorkflowTaskRecordType.CC_NOTICE.getCode(),
                WorkflowTaskStatus.PENDING.getCode(), NOTIFY_STATUS_WAITING, NOTIFY_STATUS_ACTIVE);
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

    /** 版本探测是高频接口，用户状态行缺失或历史字段为空时返回稳定的“无通知”状态。 */
    private SysNotificationUserState normalizeUserState(SysNotificationUserState state, Long userId)
    {
        SysNotificationUserState normalized = state == null ? new SysNotificationUserState() : state;
        normalized.setUserId(normalized.getUserId() == null ? userId : normalized.getUserId());
        normalized.setContentVersion(defaultLong(normalized.getContentVersion()));
        normalized.setAttentionVersion(defaultLong(normalized.getAttentionVersion()));
        normalized.setDismissedAttentionVersion(defaultLong(normalized.getDismissedAttentionVersion()));
        normalized.setDismissedLevel(defaultInt(normalized.getDismissedLevel()));
        normalized.setHighestLevel(defaultInt(normalized.getHighestLevel()));
        normalized.setActiveCount(defaultInt(normalized.getActiveCount()));
        normalized.setUnreadCount(defaultInt(normalized.getUnreadCount()));
        return normalized;
    }

    private long defaultLong(Long value)
    {
        return value == null ? 0L : value;
    }

    private int defaultInt(Integer value)
    {
        return value == null ? 0 : value;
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
        job.setJobStatus(SysNotificationSyncJobStatus.PENDING.getCode());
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
