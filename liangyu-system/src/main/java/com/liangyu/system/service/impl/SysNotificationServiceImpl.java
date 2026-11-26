package com.liangyu.system.service.impl;

import com.liangyu.common.core.domain.entity.SysUser;
import com.liangyu.common.constant.UserConstants;
import com.liangyu.common.exception.ServiceException;
import com.liangyu.common.utils.StringUtils;
import com.liangyu.system.domain.SysBusinessNotification;
import com.liangyu.system.domain.SysNotificationRule;
import com.liangyu.system.domain.SysNotificationRuleRecipient;
import com.liangyu.system.domain.SysNotificationSyncJob;
import com.liangyu.system.domain.SysNotificationUserState;
import com.liangyu.system.domain.SfInternalWitnessPlan;
import com.liangyu.system.domain.dto.SysNotificationSettingSaveRequest;
import com.liangyu.system.enums.SfDqtUploadProcessStatus;
import com.liangyu.system.enums.BusinessFormKey;
import com.liangyu.system.enums.SfInternalWitnessPlanStatus;
import com.liangyu.system.enums.SfSupervisionAgreementDecomposeStatus;
import com.liangyu.system.enums.SysBusinessNotificationStatus;
import com.liangyu.system.enums.SysNotificationRuleCode;
import com.liangyu.system.enums.SysNotificationSyncJobStatus;
import com.liangyu.system.enums.WorkflowInstanceStatus;
import com.liangyu.system.enums.WorkflowTaskRecordType;
import com.liangyu.system.enums.WorkflowTaskStatus;
import com.liangyu.system.mapper.SysNotificationMapper;
import com.liangyu.system.mapper.SysUserMapper;
import com.liangyu.system.mapper.SfInternalWitnessPlanMapper;
import com.liangyu.system.service.ISysNotificationService;
import com.alibaba.fastjson2.JSON;
import jakarta.annotation.PostConstruct;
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
    private static final String RCA_ACTION_ANALYSIS_FILL = "analysisFill";
    private static final String RCA_ACTION_MEASURE_FILL = "measureFill";
    /** 厂内提前通知只面向通知准备节点，工区待确认阶段使用流程待办提醒。 */
    private static final List<Integer> INTERNAL_ADVANCE_PLAN_STATUSES = List.of(
            SfInternalWitnessPlanStatus.NOTICE_READY.getCode());
    /** 分解情况已改为系统按工号计算，只剩“已分解”表示工号已进入生产调度或厂内见证计划。 */
    private static final List<String> AGREEMENT_RISK_DECOMPOSE_STATUSES = List.of(
            SfSupervisionAgreementDecomposeStatus.DECOMPOSED.getCode());
    private static final DateTimeFormatter TIME_FORMATTER = DateTimeFormatter.ofPattern("HH:mm");

    private final SysNotificationMapper notificationMapper;
    private final SysUserMapper userMapper;
    private final SfInternalWitnessPlanMapper internalWitnessPlanMapper;
    private final Executor taskExecutor;

    public SysNotificationServiceImpl(SysNotificationMapper notificationMapper, SysUserMapper userMapper,
            SfInternalWitnessPlanMapper internalWitnessPlanMapper,
            @Qualifier("threadPoolTaskExecutor") Executor taskExecutor)
    {
        this.notificationMapper = notificationMapper;
        this.userMapper = userMapper;
        this.internalWitnessPlanMapper = internalWitnessPlanMapper;
        this.taskExecutor = taskExecutor;
    }

    /** 启动时补齐流程待办临期字段，避免代码先部署但升级脚本未执行时存量校准直接失败。 */
    @PostConstruct
    public void ensureWorkflowTaskDeadlineSchema()
    {
        try
        {
            ensureWorkflowTaskColumn("due_soon_time", notificationMapper::addWorkflowTaskDueSoonTimeColumn);
            ensureWorkflowTaskColumn("deadline_remind_stage",
                    notificationMapper::addWorkflowTaskDeadlineRemindStageColumn);
            ensureWorkflowTaskIndex("idx_workflow_task_user_deadline",
                    notificationMapper::addWorkflowTaskUserDeadlineIndex);
            ensureWorkflowTaskIndex("idx_workflow_task_refresh_due_soon",
                    notificationMapper::addWorkflowTaskRefreshDueSoonIndex);
            ensureWorkflowTaskIndex("idx_workflow_task_refresh_due",
                    notificationMapper::addWorkflowTaskRefreshDueIndex);
        }
        catch (Exception ex)
        {
            LOG.warn("流程待办临期字段初始化失败，请执行通知设置升级脚本后重启服务，errorType={}", ex.getClass().getSimpleName());
        }
    }

    private void ensureWorkflowTaskColumn(String columnName, Runnable ddl)
    {
        if (notificationMapper.countWorkflowTaskColumn(columnName) == 0)
        {
            ddl.run();
        }
    }

    private void ensureWorkflowTaskIndex(String indexName, Runnable ddl)
    {
        if (notificationMapper.countWorkflowTaskIndex(indexName) == 0)
        {
            ddl.run();
        }
    }

    @Override
    public Map<String, Object> getSetting()
    {
        List<SysNotificationRule> rules = notificationMapper.selectRules();
        Map<Long, List<SysNotificationRuleRecipient>> recipients = notificationMapper.selectRuleRecipients().stream()
                .collect(Collectors.groupingBy(SysNotificationRuleRecipient::getRuleId));
        for (SysNotificationRule rule : rules)
        {
            SysNotificationRuleCode code = parseRuleCode(rule.getRuleCode());
            if (code == SysNotificationRuleCode.WITNESS_ADVANCE_INTERNAL && rule.getAdvanceDays() == null)
            {
                // 存量库尚未回填该列时按默认 0 天兜底，避免页面保存其他规则时误报空值。
                rule.setAdvanceDays(code.getAdvanceDays());
            }
            rule.setRecipients(recipients.getOrDefault(rule.getRuleId(), Collections.emptyList()));
            rule.setIntegrated(code.isIntegrated());
        }
        List<SysNotificationRule> visibleRules = rules.stream()
                .filter(rule -> Boolean.TRUE.equals(rule.getIntegrated()))
                .collect(Collectors.toList());
        Map<String, Object> result = new LinkedHashMap<>();
        int version = rules.stream().map(SysNotificationRule::getVersion).filter(v -> v != null)
                .max(Integer::compareTo).orElse(0);
        SysNotificationRule latest = rules.stream()
                .max((left, right) -> compareNullable(left.getUpdateTime(), right.getUpdateTime())).orElse(null);
        result.put("version", version);
        result.put("rules", visibleRules);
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
        int nextVersion = currentVersion + 1;
        for (SysNotificationRule stored : storedRules)
        {
            SysNotificationRuleCode code = parseRuleCode(stored.getRuleCode());
            SysNotificationSettingSaveRequest.Rule incoming = submitted.remove(stored.getRuleCode());
            if (incoming == null)
            {
                if (code == SysNotificationRuleCode.WITNESS_ADVANCE_SUPPLIER
                        && !Integer.valueOf(0).equals(stored.getEnabledFlag()))
                {
                    stored.setEnabledFlag(0);
                    stored.setVersion(nextVersion);
                    stored.setUpdateBy(operator);
                    notificationMapper.updateRule(stored);
                }
                continue;
            }
            if (!code.isIntegrated())
            {
                throw new ServiceException("通知规则已停用：" + stored.getRuleName());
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
        SysNotificationUserState state = notificationMapper.selectUserState(userId,
                SysBusinessNotificationStatus.ACTIVE.getCode(), READ_STATUS_UNREAD,
                WorkflowTaskStatus.PENDING.getCode(), NOTIFY_STATUS_ACTIVE,
                DEADLINE_STAGE_OVERDUE, DEADLINE_STAGE_SOON, DEADLINE_STAGE_NORMAL);
        // 轮询已有状态不争抢写锁；首次访问才幂等创建，之后重读以兼容并发通知更新。
        if (state == null)
        {
            notificationMapper.ensureUserState(userId);
            state = notificationMapper.selectUserState(userId,
                    SysBusinessNotificationStatus.ACTIVE.getCode(), READ_STATUS_UNREAD,
                    WorkflowTaskStatus.PENDING.getCode(), NOTIFY_STATUS_ACTIVE,
                    DEADLINE_STAGE_OVERDUE, DEADLINE_STAGE_SOON, DEADLINE_STAGE_NORMAL);
        }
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
                WorkflowTaskStatus.PENDING.getCode(), WorkflowTaskRecordType.TASK.getCode(),
                WorkflowTaskRecordType.CC_NOTICE.getCode(), BusinessFormKey.RCA.code(),
                RCA_ACTION_ANALYSIS_FILL, RCA_ACTION_MEASURE_FILL,
                DEADLINE_STAGE_OVERDUE, DEADLINE_STAGE_SOON, DEADLINE_STAGE_NORMAL);
        java.util.Date started = new java.util.Date(System.currentTimeMillis() - 1000L);
        reconcileWitnessNoticeAreaOverdue();
        closeInvalidWitnessNoticeAreaOverdue();
        closeLegacySupplierAdvanceNotifications(null);
        closeLegacyDueSoonBusinessNotifications(null);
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
            reconcileWorkflowTaskDeadlines();
            reconcileWitnessNoticeAreaOverdue();
            closeInvalidWitnessNoticeAreaOverdue();
            reconcileInternalAdvance(null);
            closeInvalidInternalAdvance(null);
            closeLegacySupplierAdvanceNotifications(null);
            closeLegacyDueSoonBusinessNotifications(null);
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

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void syncInternalWitnessPlan(Long planId)
    {
        // 单条业务变更也走同一组即时规则，避免为接收人和提醒状态逐次往返。
        if (planId != null)
        {
            syncInternalWitnessPlans(List.of(planId));
            return;
        }
        Set<Long> affected = sourceRecipients("WITNESS_ADVANCE_INTERNAL", "INTERNAL_WITNESS_PLAN", planId);
        affected.addAll(sourceRecipients("IWP_UNLINKED_NOTICE", "INTERNAL_WITNESS_PLAN", planId));
        affected.addAll(sourceRecipients("TODO_DUE_SOON", "INTERNAL_WITNESS_PLAN", planId));
        int changes = reconcileInternalAdvance(planId)
                + closeInvalidInternalAdvance(planId)
                + closeLegacyDueSoonBusinessNotifications(planId)
                + reconcileUnlinkedNotice(planId)
                + closeInvalidUnlinkedNotice(planId);
        affected.addAll(sourceRecipients("WITNESS_ADVANCE_INTERNAL", "INTERNAL_WITNESS_PLAN", planId));
        affected.addAll(sourceRecipients("IWP_UNLINKED_NOTICE", "INTERNAL_WITNESS_PLAN", planId));
        affected.addAll(sourceRecipients("TODO_DUE_SOON", "INTERNAL_WITNESS_PLAN", planId));
        Set<Long> attention = activeSourceRecipients("WITNESS_ADVANCE_INTERNAL", "INTERNAL_WITNESS_PLAN", planId);
        attention.addAll(activeSourceRecipients("IWP_UNLINKED_NOTICE", "INTERNAL_WITNESS_PLAN", planId));
        touchSourceUsers(changes, affected, attention);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void syncInternalWitnessPlans(List<Long> planIds)
    {
        if (planIds == null || planIds.isEmpty()) return;
        List<Long> ids = planIds.stream().filter(java.util.Objects::nonNull).distinct().sorted().toList();
        if (ids.isEmpty()) return;
        // 五类规则仍使用原 SQL，在数据库内一次完成并刷新原范围内所有受影响接收人。
        notificationMapper.syncInternalPlanNotifications(ids, SysBusinessNotificationStatus.ACTIVE.getCode(),
                SysBusinessNotificationStatus.PENDING.getCode(), READ_STATUS_UNREAD,
                SysBusinessNotificationStatus.closedCodes(), INTERNAL_ADVANCE_PLAN_STATUSES,
                SysBusinessNotificationStatus.CANCELLED.getCode(), SysBusinessNotificationStatus.openCodes(),
                SfInternalWitnessPlanStatus.NOTICE_READY.getCode(), WorkflowTaskRecordType.TASK.getCode(),
                WorkflowTaskStatus.PENDING.getCode(), SysBusinessNotificationStatus.RESOLVED.getCode());
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void syncSupplierWitnessPlan(Long planId)
    {
        // 原逻辑只关闭遗留规则；一次执行相同关闭语句并同步原接收人，不缓存或创建新业务提醒。
        notificationMapper.syncSupplierPlanNotifications(planId, SysBusinessNotificationStatus.CANCELLED.getCode(),
                SysBusinessNotificationStatus.openCodes());
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void syncSupervisionAgreements(List<Long> agreementIds)
    {
        if (agreementIds == null || agreementIds.isEmpty()) return;
        List<Long> ids = agreementIds.stream().filter(java.util.Objects::nonNull).distinct().sorted().toList();
        if (ids.isEmpty()) return;
        // SQL 内通过 RETURNING 合并本次新旧通知，提醒状态立即使用同一事务中的实际结果。
        notificationMapper.syncAgreementNotifications(ids, SysBusinessNotificationStatus.ACTIVE.getCode(),
                READ_STATUS_UNREAD, SysBusinessNotificationStatus.closedCodes(),
                SysBusinessNotificationStatus.RESOLVED.getCode(), SysBusinessNotificationStatus.openCodes(),
                AGREEMENT_RISK_DECOMPOSE_STATUSES, AGREEMENT_REMIND_PENDING, AGREEMENT_REMIND_SENT,
                AGREEMENT_REMIND_HANDLED);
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
    public boolean syncDqtUpload(Long uploadId)
    {
        Set<Long> affected = sourceRecipients("DQT_UPLOAD", "DQT_UPLOAD", uploadId);
        int changes = reconcileDqtUpload(uploadId)
                + closeInvalidDqtUpload(uploadId);
        Set<Long> recipients = sourceRecipients("DQT_UPLOAD", "DQT_UPLOAD", uploadId);
        affected.addAll(recipients);
        touchSourceUsers(changes, affected, activeSourceRecipients("DQT_UPLOAD", "DQT_UPLOAD", uploadId));
        return !recipients.isEmpty();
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

    /**
     * 只响应计划本次手工关闭事件；提交后再读取当前数据，避免回滚事务产生误通知。
     * 异步发送失败最多重试三次，最终失败只记日志，不反向影响手工关闭事务。
     */
    @Override
    public void notifyInternalWitnessJobManuallyClosed(String jobNo, Long sourcePlanId, String operator)
    {
        String normalizedJobNo = StringUtils.trimToNull(jobNo);
        if (normalizedJobNo == null || sourcePlanId == null)
        {
            return;
        }
        runAfterCommit(() -> publishInternalWitnessSatisfactionWithRetry(
                normalizedJobNo, sourcePlanId, StringUtils.defaultIfEmpty(operator, "system")));
    }

    private void publishInternalWitnessSatisfactionWithRetry(String jobNo, Long sourcePlanId, String operator)
    {
        for (int attempt = 1; attempt <= 4; attempt++)
        {
            try
            {
                publishInternalWitnessSatisfaction(jobNo, sourcePlanId, operator);
                return;
            }
            catch (Exception ex)
            {
                if (attempt >= 4)
                {
                    LOG.error("工号{}客户满意度调查提醒发送失败，三次重试后放弃", jobNo, ex);
                }
                else
                {
                    LOG.warn("工号{}客户满意度调查提醒发送失败，准备第{}次重试：{}",
                            jobNo, attempt, ex.getMessage());
                }
            }
        }
    }

    private void publishInternalWitnessSatisfaction(String jobNo, Long sourcePlanId, String operator)
    {
        if (internalWitnessPlanMapper.countActiveInternalWitnessPlansByJobNo(jobNo) < 1
                || internalWitnessPlanMapper.countIncompleteInternalWitnessPlansByJobNo(
                        jobNo, SfInternalWitnessPlanStatus.MANUALLY_CLOSED.getCode()) > 0)
        {
            return;
        }
        // 通知绑定生成时保存的计划负责人快照，协议后续换序不重定向历史计划。
        SfInternalWitnessPlan sourcePlan = internalWitnessPlanMapper.selectInternalWitnessPlanById(sourcePlanId);
        if (sourcePlan == null || sourcePlan.getOwnerUserId() == null)
        {
            LOG.info("工号{}全部厂内见证点已手工关闭，但来源计划未保存负责人", jobNo);
            return;
        }
        Long userId = sourcePlan.getOwnerUserId();
        SysUser user = userMapper.selectUserById(userId);
        if (user == null || !"0".equals(user.getStatus()) || !"0".equals(user.getDelFlag())
                || !UserConstants.YES.equals(user.getActiveFlag()))
        {
            LOG.warn("工号{}客户满意度调查提醒跳过无效或非在职负责人userId={}", jobNo, userId);
            return;
        }
        SysBusinessNotification notification = new SysBusinessNotification();
        notification.setRuleCode(SysNotificationRuleCode.IWP_SATISFACTION_SURVEY.name());
        notification.setBusinessType("INTERNAL_WITNESS_JOB");
        notification.setBusinessId(sourcePlanId);
        notification.setBusinessKey(jobNo);
        notification.setFormKey(BusinessFormKey.INTERNAL_WITNESS_PLAN.code());
        notification.setRecipientUserId(userId);
        notification.setRecipientNameSnapshot(StringUtils.defaultIfEmpty(user.getNickName(), user.getUserName()));
        notification.setTitle("客户满意度调查提醒");
        notification.setContent("工号 " + jobNo + " 所有厂内见证点已手工关闭，可发起客户满意度调查。");
        notification.setPriority(0);
        notification.setPayloadJson(JSON.toJSONString(Map.of("jobNo", jobNo)));
        notification.setTriggerTime(new java.util.Date());
        notification.setCreateBy(operator);
        notification.setUpdateBy(operator);
        saveBusinessNotification(notification);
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


    /** 供方提前通知规则已停用，仅关闭历史开放消息，不再生成新提醒。 */
    private int closeLegacySupplierAdvanceNotifications(Long businessId)
    {
        return notificationMapper.closeLegacySupplierAdvanceNotifications(businessId,
                SysBusinessNotificationStatus.CANCELLED.getCode(), SysBusinessNotificationStatus.openCodes());
    }

    private int closeLegacyDueSoonBusinessNotifications(Long businessId)
    {
        return notificationMapper.closeLegacyDueSoonBusinessNotifications(businessId,
                SysBusinessNotificationStatus.CANCELLED.getCode(), SysBusinessNotificationStatus.openCodes());
    }


    private int reconcileWorkflowTaskDeadlines()
    {
        return notificationMapper.reconcileWorkflowTaskDeadlines(NOTIFY_STATUS_ACTIVE,
                WorkflowTaskStatus.PENDING.getCode(), WorkflowTaskRecordType.TASK.getCode(), DEADLINE_STAGE_OVERDUE,
                DEADLINE_STAGE_SOON, DEADLINE_STAGE_NORMAL);
    }

    private int reconcileWitnessNoticeAreaOverdue()
    {
        return notificationMapper.reconcileWitnessNoticeAreaOverdue(
                SysBusinessNotificationStatus.ACTIVE.getCode(), READ_STATUS_UNREAD,
                SysBusinessNotificationStatus.closedCodes(), NOTIFY_STATUS_ACTIVE,
                WorkflowTaskStatus.PENDING.getCode(), WorkflowTaskRecordType.TASK.getCode(),
                WorkflowInstanceStatus.RUNNING.getCode(), BusinessFormKey.WITNESS_NOTICE.code(),
                DEADLINE_STAGE_OVERDUE);
    }

    private int closeInvalidWitnessNoticeAreaOverdue()
    {
        return notificationMapper.closeInvalidWitnessNoticeAreaOverdue(
                SysBusinessNotificationStatus.RESOLVED.getCode(), SysBusinessNotificationStatus.openCodes(),
                NOTIFY_STATUS_ACTIVE, WorkflowTaskStatus.PENDING.getCode(), WorkflowTaskRecordType.TASK.getCode(),
                WorkflowInstanceStatus.RUNNING.getCode(), BusinessFormKey.WITNESS_NOTICE.code(),
                DEADLINE_STAGE_OVERDUE);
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
        if (usesAdvanceDays(code) && rule.getAdvanceDays() == null)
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
            throw new ServiceException(code.getRuleName() + "的通知时间不能为空");
        }
        validateDays(rule.getAdvanceDays(), "提前天数");
        validateDays(rule.getNuclearDays(), "核电类提前天数");
        validateDays(rule.getConventionalDays(), "常规类提前天数");
        if (isRcaAssistFillTimeout(code) && rule.getAdvanceDays() != null && rule.getAdvanceDays() < 1)
        {
            throw new ServiceException(code.getRuleName() + "的填写时限必须为1至365的整数");
        }
        if (StringUtils.isNotEmpty(rule.getSendTime()))
        {
            try
            {
                LocalTime.parse(rule.getSendTime(), TIME_FORMATTER);
            }
            catch (DateTimeParseException ex)
            {
                throw new ServiceException(code.getRuleName() + "通知时间格式不合法");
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

    private boolean usesAdvanceDays(SysNotificationRuleCode code)
    {
        return code == SysNotificationRuleCode.TODO_DUE_SOON
                || code == SysNotificationRuleCode.WITNESS_ADVANCE_INTERNAL
                || isRcaAssistFillTimeout(code);
    }

    private boolean isRcaAssistFillTimeout(SysNotificationRuleCode code)
    {
        return code == SysNotificationRuleCode.RCA_ANALYSIS_FILL_TIMEOUT
                || code == SysNotificationRuleCode.RCA_MEASURE_FILL_TIMEOUT;
    }

    private void applyRule(SysNotificationRule target, SysNotificationSettingSaveRequest.Rule source,
            int version, String operator)
    {
        target.setEnabledFlag(Boolean.TRUE.equals(source.getEnabled()) ? 1 : 0);
        target.setAdvanceDays(source.getAdvanceDays());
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
