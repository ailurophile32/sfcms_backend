package com.liangyu.system.service.impl;

import com.liangyu.common.utils.DateUtils;
import com.liangyu.system.config.MailProperties;
import com.liangyu.system.domain.SysMailScanCursor;
import com.liangyu.system.domain.SysMailTask;
import com.liangyu.system.domain.SysMailTemplate;
import com.liangyu.system.domain.dto.MailScanQuery;
import com.liangyu.system.domain.vo.MailSourceCandidate;
import com.liangyu.system.enums.MailScanType;
import com.liangyu.system.enums.MailSourceType;
import com.liangyu.system.enums.MailStatus;
import com.liangyu.system.enums.MailTemplateVariable;
import com.liangyu.system.enums.MailType;
import com.liangyu.system.mapper.SysMailMapper;
import com.liangyu.system.utils.MailSourceClassifier;
import com.liangyu.system.utils.MailTemplateRenderer;
import com.liangyu.system.utils.MailTemplateRenderer.RenderedMail;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Date;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Stream;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

/**
 * 邮件登记器：读取已提交且仍有效的站内消息，为每条消息的每次生效生成一封邮件任务。
 *
 * 只读站内消息表、只写邮件表，不进入任何业务事务，邮件模块出错不影响业务和站内消息。
 * 每类扫描有独立水位；每轮从“水位 − 重叠分钟”扫到本轮开始时刻，重复扫到的批次由唯一键去重。
 * 某类扫描失败时不推进它的水位，下一轮重扫；其他类照常推进。
 */
@Slf4j
@Service
public class MailEnqueueService
{
    private static final String TODO_SUBJECT_TAG = "[待办]";

    private static final String DUE_SOON_TODO_SUBJECT_TAG = "[待办·临期]";

    private static final String DUE_SOON_SUBJECT_PREFIX = "[临期] ";

    private static final String PILOT_EXCLUDED_REASON = "试运行未纳入";

    private final SysMailMapper mailMapper;

    private final MailProperties properties;

    public MailEnqueueService(SysMailMapper mailMapper, MailProperties properties)
    {
        this.mailMapper = mailMapper;
        this.properties = properties;
    }

    /**
     * 执行一轮登记，返回本轮写入（含被唯一键忽略的重复）的任务数。总开关关闭时直接返回 0。
     * 首次启用时各类水位初始化为 scanStart，因此不会补发启用前的历史消息。
     */
    public int registerNewMessages(Date scanStart)
    {
        if (!properties.isEnabled())
        {
            return 0;
        }
        for (MailScanType scanType : MailScanType.values())
        {
            mailMapper.insertScanCursorIfAbsent(scanType.getCode(), scanStart);
        }
        Map<Integer, Date> watermarks = new HashMap<>();
        for (SysMailScanCursor cursor : mailMapper.selectScanCursors())
        {
            watermarks.put(cursor.getScanType(), cursor.getWatermarkTime());
        }
        Map<MailType, SysMailTemplate> templates = new EnumMap<>(MailType.class);
        for (SysMailTemplate template : mailMapper.selectMailTemplates())
        {
            MailType type = MailType.fromCode(template.getMailType());
            if (type != null)
            {
                templates.put(type, template);
            }
        }
        int registered = 0;
        for (MailScanType scanType : MailScanType.values())
        {
            Date watermark = watermarks.getOrDefault(scanType.getCode(), scanStart);
            try
            {
                registered += registerScan(scanType, watermark, scanStart, templates);
                mailMapper.advanceScanCursor(scanType.getCode(), scanStart);
            }
            catch (RuntimeException e)
            {
                log.error("邮件登记扫描失败，本类水位不推进，下一轮重试 scanType={}", scanType, e);
            }
        }
        return registered;
    }

    /** 扫完一类消息的整个窗口；按（生效时间, 来源主键）翻页，每页一条批量插入语句。 */
    private int registerScan(MailScanType scanType, Date watermark, Date scanStart,
            Map<MailType, SysMailTemplate> templates)
    {
        MailScanQuery query = new MailScanQuery();
        query.setScanType(scanType.getCode());
        query.setSourceType(sourceTypeOf(scanType).getCode());
        query.setMailTypes(mailTypesOf(scanType).stream().map(MailType::getCode).toList());
        query.setFromTime(new Date(watermark.getTime() - properties.getScanOverlapMinutes() * 60_000L));
        query.setToTime(scanStart);
        query.setLimit(Math.max(1, properties.getScanPageSize()));
        int registered = 0;
        int skipped = 0;
        while (true)
        {
            List<MailSourceCandidate> page = selectPage(scanType, query);
            List<SysMailTask> tasks = new ArrayList<>(page.size());
            for (MailSourceCandidate candidate : page)
            {
                MailType mailType = mailTypeOf(scanType, candidate);
                SysMailTemplate template = mailType == null ? null : templates.get(mailType);
                if (template == null)
                {
                    skipped++;
                    continue;
                }
                tasks.add(buildTask(scanType, mailType, template, candidate, scanStart));
            }
            if (!tasks.isEmpty())
            {
                mailMapper.insertMailTasks(tasks);
                registered += tasks.size();
            }
            if (page.size() < query.getLimit())
            {
                break;
            }
            MailSourceCandidate last = page.get(page.size() - 1);
            query.setAfterTime(last.getOccurrenceTime());
            query.setAfterId(last.getSourceId());
        }
        // 没有对应模板的消息（如新增了通知规则但未配模板）不登记，汇总告警一次，避免逐条刷日志。
        if (skipped > 0)
        {
            log.warn("邮件登记跳过没有对应模板的消息 scanType={} count={}", scanType, skipped);
        }
        return registered;
    }

    private List<MailSourceCandidate> selectPage(MailScanType scanType, MailScanQuery query)
    {
        return switch (scanType)
        {
            case WORKFLOW_TASK, TODO_DUE_SOON, TODO_OVERDUE -> mailMapper.selectWorkflowTaskMailCandidates(query);
            case BUSINESS_NOTIFICATION -> mailMapper.selectBusinessNotificationMailCandidates(query);
            case WORKFLOW_MESSAGE -> mailMapper.selectWorkflowMessageMailCandidates(query);
        };
    }

    private static MailSourceType sourceTypeOf(MailScanType scanType)
    {
        return switch (scanType)
        {
            case WORKFLOW_TASK, TODO_DUE_SOON, TODO_OVERDUE -> MailSourceType.WORKFLOW_TASK;
            case BUSINESS_NOTIFICATION -> MailSourceType.BUSINESS_NOTIFICATION;
            case WORKFLOW_MESSAGE -> MailSourceType.WORKFLOW_MESSAGE;
        };
    }

    /** 每类扫描可能产生的邮件类型，用于在查询中排除已登记的批次。 */
    static List<MailType> mailTypesOf(MailScanType scanType)
    {
        return switch (scanType)
        {
            case WORKFLOW_TASK -> List.of(MailType.WORKFLOW_TODO, MailType.WORKFLOW_TRANSFER, MailType.RCA_ASSIST,
                    MailType.ATTACHMENT_COOPERATION, MailType.WORKFLOW_CC, MailType.ISSUE_NOTICE,
                    MailType.WORKFLOW_FINISHED, MailType.WORK_CONTACT_DEPT_HEAD_NOTICE);
            case TODO_DUE_SOON -> List.of(MailType.TODO_DUE_SOON);
            case TODO_OVERDUE -> List.of(MailType.TODO_OVERDUE);
            case BUSINESS_NOTIFICATION -> Stream.of(MailType.values()).filter(type -> type.getRuleCode() != null)
                    .toList();
            case WORKFLOW_MESSAGE -> List.of(MailType.WORKFLOW_MESSAGE);
        };
    }

    private static MailType mailTypeOf(MailScanType scanType, MailSourceCandidate candidate)
    {
        return switch (scanType)
        {
            case WORKFLOW_TASK -> MailSourceClassifier.classifyWorkflowTask(candidate);
            case TODO_DUE_SOON -> MailType.TODO_DUE_SOON;
            case TODO_OVERDUE -> MailType.TODO_OVERDUE;
            case BUSINESS_NOTIFICATION -> MailType.fromRuleCode(candidate.getRuleCode());
            case WORKFLOW_MESSAGE -> MailType.WORKFLOW_MESSAGE;
        };
    }

    /**
     * 渲染并组装一条邮件任务。收件邮箱留空，到发送时再读取用户当前邮箱，
     * 这样用户在排队期间补填或修改邮箱也能生效。
     */
    private SysMailTask buildTask(MailScanType scanType, MailType mailType, SysMailTemplate template,
            MailSourceCandidate candidate, Date now)
    {
        String entryKey = UUID.randomUUID().toString().replace("-", "");
        String businessName = candidate.getBusinessName();
        if (businessName == null || businessName.isEmpty())
        {
            businessName = MailSourceClassifier.reminderBusinessName(candidate.getBusinessType());
        }
        Map<MailTemplateVariable, String> values = new EnumMap<>(MailTemplateVariable.class);
        values.put(MailTemplateVariable.RECIPIENT, candidate.getRecipientName());
        values.put(MailTemplateVariable.BUSINESS_NAME, businessName);
        values.put(MailTemplateVariable.BUSINESS_NO, candidate.getBusinessNo());
        values.put(MailTemplateVariable.SUMMARY, candidate.getSummary());
        values.put(MailTemplateVariable.CURRENT_NODE, candidate.getNodeName());
        values.put(MailTemplateVariable.INITIATOR, candidate.getInitiatorName());
        values.put(MailTemplateVariable.DUE_TIME, format(DateUtils.YYYY_MM_DD, candidate.getDueDate()));
        values.put(MailTemplateVariable.SEND_TIME, format(DateUtils.YYYY_MM_DD_HH_MM_SS, candidate.getOccurrenceTime()));
        // 发出即临期的待办不会再有单独的临期邮件（见扫描 1 的条件），标题与正文视觉主题一并按临期提醒渲染。
        boolean dueSoonOnNotify = scanType == MailScanType.WORKFLOW_TASK
                && Boolean.TRUE.equals(candidate.getDueSoonOnNotify());
        RenderedMail mail = MailTemplateRenderer.render(template, values, properties.entryLink(entryKey),
                MailTemplateRenderer.toneOf(mailType, dueSoonOnNotify));
        String subject = dueSoonOnNotify ? markDueSoon(mail.subject()) : mail.subject();

        SysMailTask task = new SysMailTask();
        task.setEntryKey(entryKey);
        task.setMailType(mailType.getCode());
        task.setSourceType(sourceTypeOf(scanType).getCode());
        task.setSourceId(candidate.getSourceId());
        task.setOccurrenceTime(candidate.getOccurrenceTime());
        task.setInstanceId(candidate.getInstanceId());
        task.setFormKey(candidate.getFormKey());
        task.setBusinessType(candidate.getBusinessType());
        task.setBusinessId(candidate.getBusinessId());
        task.setBusinessNo(candidate.getBusinessNo());
        task.setBusinessName(businessName);
        task.setNodeName(candidate.getNodeName());
        task.setRecipientUserId(candidate.getRecipientUserId());
        task.setRecipientName(candidate.getRecipientName());
        task.setTemplateId(template.getTemplateId());
        task.setTemplateVersion(template.getVersion());
        task.setSubject(subject);
        task.setBodyHtml(mail.bodyHtml());
        if (isPilotExcluded(candidate.getRecipientUserId()))
        {
            task.setMailStatus(MailStatus.CANCELLED.getCode());
            task.setStatusReason(PILOT_EXCLUDED_REASON);
        }
        else
        {
            task.setMailStatus(MailStatus.PENDING.getCode());
            task.setNextAttemptTime(firstAttemptTime(scanType, now));
        }
        return task;
    }

    /**
     * 首次发送时间。临期、逾期提醒在零点生效，登记时若还没到当天的提醒发送时刻，就推迟到那一刻；
     * 只推迟发送不推迟登记，期间待办被办理的邮件会被发送器按来源取消，不会再发出。
     */
    Date firstAttemptTime(MailScanType scanType, Date now)
    {
        LocalTime sendTime = properties.getDueReminderSendTime();
        if (sendTime == null || (scanType != MailScanType.TODO_DUE_SOON && scanType != MailScanType.TODO_OVERDUE))
        {
            return now;
        }
        ZoneId zone = ZoneId.systemDefault();
        LocalDateTime current = LocalDateTime.ofInstant(now.toInstant(), zone);
        if (!current.toLocalTime().isBefore(sendTime))
        {
            return now;
        }
        return Date.from(current.toLocalDate().atTime(sendTime).atZone(zone).toInstant());
    }

    /** 试运行白名单为空表示不限制；非空时名单外的收件人只登记、不发送，便于核对登记是否正确。 */
    private boolean isPilotExcluded(Long userId)
    {
        List<Long> pilot = properties.getPilotUserIds();
        return pilot != null && !pilot.isEmpty() && !pilot.contains(userId);
    }

    /** 未配置站点地址时返回 null，邮件改为提示“请登录 CMS 查看”，不生成无法打开的链接。 */
    /**
     * 默认待办模板以“[待办]”开头，合并成一个“[待办·临期]”标签，避免标题叠两个标签；
     * 管理员把标签改掉时退回为在最前面加“[临期] ”。
     */
    private static String markDueSoon(String subject)
    {
        if (subject.startsWith(TODO_SUBJECT_TAG))
        {
            return MailTemplateRenderer.prefixSubject(DUE_SOON_TODO_SUBJECT_TAG, subject.substring(TODO_SUBJECT_TAG.length()));
        }
        return MailTemplateRenderer.prefixSubject(DUE_SOON_SUBJECT_PREFIX, subject);
    }

    private static String format(String pattern, Date date)
    {
        return date == null ? "" : DateUtils.parseDateToStr(pattern, date);
    }
}
