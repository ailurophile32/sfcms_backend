package com.liangyu.system.service.impl;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.liangyu.system.config.MailProperties;
import com.liangyu.system.domain.SysMailScanCursor;
import com.liangyu.system.domain.SysMailTask;
import com.liangyu.system.domain.SysMailTemplate;
import com.liangyu.system.domain.dto.MailScanQuery;
import com.liangyu.system.domain.vo.MailSourceCandidate;
import com.liangyu.system.enums.MailScanType;
import com.liangyu.system.enums.MailSourceType;
import com.liangyu.system.enums.MailStatus;
import com.liangyu.system.enums.MailType;
import com.liangyu.system.mapper.SysMailMapper;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Date;
import java.util.List;
import java.util.function.Function;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * 邮件登记器测试：总开关、水位初始化与推进、翻页、类型判定、标题临期前缀、试运行白名单，
 * 以及单类扫描失败不影响其他类。Mapper 用 mock，SQL 本身由 Mapper XML 测试和数据库联调覆盖。
 */
class MailEnqueueServiceTest
{
    private static final Date SCAN_START = new Date(1_790_000_000_000L);

    private SysMailMapper mapper;

    private MailProperties properties;

    private MailEnqueueService service;

    /** 每次调用 insertMailTasks 时复制一份参数，避免后续修改影响断言。 */
    private final List<SysMailTask> inserted = new ArrayList<>();

    @BeforeEach
    void setUp()
    {
        mapper = mock(SysMailMapper.class);
        properties = new MailProperties();
        properties.setEnabled(true);
        properties.setLinkBaseUrl("https://cms.example.com/");
        service = new MailEnqueueService(mapper, properties);
        when(mapper.selectMailTemplates()).thenReturn(Arrays.stream(MailType.values()).map(this::template).toList());
        when(mapper.selectScanCursors()).thenReturn(List.of());
        when(mapper.insertMailTasks(any())).thenAnswer(invocation -> {
            List<SysMailTask> tasks = invocation.getArgument(0);
            inserted.addAll(tasks);
            return tasks.size();
        });
        stubWorkflow(query -> List.of());
        when(mapper.selectBusinessNotificationMailCandidates(any())).thenReturn(List.of());
        when(mapper.selectWorkflowMessageMailCandidates(any())).thenReturn(List.of());
    }

    @Test
    void disabledDoesNothing()
    {
        properties.setEnabled(false);
        assertEquals(0, service.registerNewMessages(SCAN_START));
        verifyNoInteractions(mapper);
    }

    @Test
    void firstRunInitialisesAndAdvancesEveryCursor()
    {
        service.registerNewMessages(SCAN_START);
        for (MailScanType scanType : MailScanType.values())
        {
            verify(mapper).insertScanCursorIfAbsent(scanType.getCode(), SCAN_START);
            verify(mapper).advanceScanCursor(scanType.getCode(), SCAN_START);
        }
    }

    @Test
    void windowStartsBeforeWatermarkByOverlap()
    {
        Date watermark = new Date(SCAN_START.getTime() - 30_000L);
        SysMailScanCursor cursor = new SysMailScanCursor();
        cursor.setScanType(MailScanType.WORKFLOW_MESSAGE.getCode());
        cursor.setWatermarkTime(watermark);
        when(mapper.selectScanCursors()).thenReturn(List.of(cursor));
        List<MailScanQuery> queries = new ArrayList<>();
        when(mapper.selectWorkflowMessageMailCandidates(any())).thenAnswer(invocation -> {
            queries.add(copy(invocation.getArgument(0)));
            return List.of();
        });

        service.registerNewMessages(SCAN_START);

        MailScanQuery query = queries.get(0);
        assertEquals(watermark.getTime() - 10 * 60_000L, query.getFromTime().getTime());
        assertEquals(SCAN_START, query.getToTime());
        assertEquals(MailSourceType.WORKFLOW_MESSAGE.getCode(), query.getSourceType());
        assertEquals(List.of(MailType.WORKFLOW_MESSAGE.getCode()), query.getMailTypes());
    }

    @Test
    void buildsPendingTaskWithSnapshotAndEntryLink()
    {
        MailSourceCandidate todo = workflowCandidate(11L, 0, null, null);
        todo.setDueSoonOnNotify(true);
        stubWorkflow(query -> query.getScanType() == MailScanType.WORKFLOW_TASK.getCode() ? List.of(todo) : List.of());

        service.registerNewMessages(SCAN_START);

        SysMailTask task = inserted.get(0);
        assertEquals(MailType.WORKFLOW_TODO.getCode(), task.getMailType());
        assertEquals(MailSourceType.WORKFLOW_TASK.getCode(), task.getSourceType());
        assertEquals(11L, task.getSourceId());
        assertEquals(MailStatus.PENDING.getCode(), task.getMailStatus());
        assertEquals(SCAN_START, task.getNextAttemptTime());
        assertTrue(task.getEntryKey().matches("[0-9a-f]{32}"));
        assertTrue(task.getBodyHtml().contains("https://cms.example.com/notice-entry?k=" + task.getEntryKey()));
        // 发出即临期：只在待办邮件标题加前缀；模板没有“[待办]”标签时加在最前面。
        assertEquals("[临期] 工作联系单 GZ-1 监造确认", task.getSubject());
        assertEquals(MailType.WORKFLOW_TODO.getCode() + 100L, task.getTemplateId());
        assertEquals("工作联系单", task.getBusinessName());
    }

    @Test
    void dueSoonTodoMergesIntoTodoTag()
    {
        SysMailTemplate todoTemplate = template(MailType.WORKFLOW_TODO);
        todoTemplate.setSubjectTemplate("[待办] {{业务类型}} {{业务单号}} 待您办理");
        when(mapper.selectMailTemplates()).thenReturn(List.of(todoTemplate));
        MailSourceCandidate dueSoon = workflowCandidate(11L, 0, null, null);
        dueSoon.setDueSoonOnNotify(true);
        MailSourceCandidate normal = workflowCandidate(12L, 0, null, null);
        stubWorkflow(query -> query.getScanType() == MailScanType.WORKFLOW_TASK.getCode() ? List.of(dueSoon, normal) : List.of());

        service.registerNewMessages(SCAN_START);

        assertEquals("[待办·临期] 工作联系单 GZ-1 待您办理", inserted.get(0).getSubject());
        assertTrue(inserted.get(0).getBodyHtml().contains("background:#c25700;"));
        assertTrue(inserted.get(0).getBodyHtml().contains("【临期提醒】"));
        assertEquals("[待办] 工作联系单 GZ-1 待您办理", inserted.get(1).getSubject());
        assertTrue(inserted.get(1).getBodyHtml().contains("background:#1f3a68;"));
        assertFalse(inserted.get(1).getBodyHtml().contains("【临期提醒】"));
    }

    @Test
    void customThemeColorAppliesToDueSoonOnNotifyAndNormalTemplates()
    {
        SysMailTemplate todoTemplate = template(MailType.WORKFLOW_TODO);
        todoTemplate.setSubjectTemplate("[待办] {{业务类型}} {{业务单号}} 待您办理");
        todoTemplate.setThemeColor("#15803d");
        SysMailTemplate dueSoonTemplate = template(MailType.TODO_DUE_SOON);
        dueSoonTemplate.setThemeColor("#cf1322");
        when(mapper.selectMailTemplates()).thenReturn(List.of(todoTemplate, dueSoonTemplate));

        MailSourceCandidate dueSoonOnNotify = workflowCandidate(11L, 0, null, null);
        dueSoonOnNotify.setDueSoonOnNotify(true);
        MailSourceCandidate normalTodo = workflowCandidate(12L, 0, null, null);
        stubWorkflow(query -> query.getScanType() == MailScanType.WORKFLOW_TASK.getCode()
                ? List.of(dueSoonOnNotify, normalTodo)
                : query.getScanType() == MailScanType.TODO_DUE_SOON.getCode()
                        ? List.of(workflowCandidate(13L, 0, null, null))
                        : List.of());

        service.registerNewMessages(SCAN_START);

        assertEquals(3, inserted.size());
        // 发出即临期沿用待办临期模板主题色 #cf1322，普通流程待办使用自身主题色 #15803d，独立临期邮件使用 #cf1322。
        assertTrue(inserted.get(0).getBodyHtml().contains("background:#cf1322;"));
        assertTrue(inserted.get(0).getBodyHtml().contains("【临期提醒】"));
        assertTrue(inserted.get(1).getBodyHtml().contains("background:#15803d;"));
        assertFalse(inserted.get(1).getBodyHtml().contains("【临期提醒】"));
        assertTrue(inserted.get(2).getBodyHtml().contains("background:#cf1322;"));
    }

    @Test
    void classifiesWorkflowNoticesAndReminderRules()
    {
        // 本用例一次返回 5 条业务通知；显式放大页长，避免 mock 固定返回整页导致翻页循环。
        properties.setScanPageSize(10);
        stubWorkflow(query -> query.getScanType() == MailScanType.WORKFLOW_TASK.getCode()
                ? List.of(workflowCandidate(1L, 2, "cc", "cc:flow_finished"), workflowCandidate(2L, 0, null, null))
                : List.of());
        MailSourceCandidate agreement = new MailSourceCandidate();
        agreement.setSourceId(5L);
        agreement.setRecipientUserId(9L);
        agreement.setOccurrenceTime(SCAN_START);
        agreement.setRuleCode("AGREEMENT_UNSIGNED");
        agreement.setBusinessType("SUPERVISION_AGREEMENT");
        MailSourceCandidate unknownRule = new MailSourceCandidate();
        unknownRule.setSourceId(6L);
        unknownRule.setRuleCode("WITNESS_ADVANCE_SUPPLIER");
        // RCA 协填完成通知不在通知设置的规则枚举里，按写入的 rule_code 字面值匹配。
        MailSourceCandidate rcaFillCompleted = new MailSourceCandidate();
        rcaFillCompleted.setSourceId(7L);
        rcaFillCompleted.setRecipientUserId(9L);
        rcaFillCompleted.setOccurrenceTime(SCAN_START);
        rcaFillCompleted.setRuleCode("RCA_ANALYSIS_FILL_COMPLETED");
        rcaFillCompleted.setBusinessType("RCA_ANALYSIS_FILL_COMPLETED");
        MailSourceCandidate measureCompleted = new MailSourceCandidate();
        measureCompleted.setSourceId(8L);
        measureCompleted.setRecipientUserId(9L);
        measureCompleted.setOccurrenceTime(SCAN_START);
        measureCompleted.setRuleCode("RCA_MEASURE_FILL_COMPLETED");
        measureCompleted.setBusinessType("RCA_MEASURE_FILL_COMPLETED");
        measureCompleted.setBusinessNo("RCA-001");
        measureCompleted.setSummary("执行人张三已完成第2条纠正措施");
        MailSourceCandidate witnessAreaOverdue = new MailSourceCandidate();
        witnessAreaOverdue.setSourceId(9L);
        witnessAreaOverdue.setRecipientUserId(10L);
        witnessAreaOverdue.setOccurrenceTime(SCAN_START);
        witnessAreaOverdue.setRuleCode("WITNESS_NOTICE_AREA_OVERDUE");
        witnessAreaOverdue.setBusinessType("WITNESS_NOTICE_AREA_OVERDUE");
        witnessAreaOverdue.setBusinessNo("JZTZ-001");
        witnessAreaOverdue.setSummary("见证通知 JZTZ-001 的工区填写待办已逾期，请负责人A关注。");
        when(mapper.selectBusinessNotificationMailCandidates(any()))
                .thenReturn(List.of(agreement, unknownRule, rcaFillCompleted, measureCompleted, witnessAreaOverdue));

        service.registerNewMessages(SCAN_START);

        assertEquals(List.of(MailType.WORKFLOW_FINISHED.getCode(), MailType.WORKFLOW_TODO.getCode(),
                MailType.AGREEMENT_UNSIGNED.getCode(), MailType.RCA_ANALYSIS_FILL_COMPLETED.getCode(),
                MailType.RCA_MEASURE_FILL_COMPLETED.getCode(), MailType.WITNESS_NOTICE_AREA_OVERDUE.getCode()),
                inserted.stream().map(SysMailTask::getMailType).toList());
        SysMailTask reminder = inserted.get(2);
        assertEquals(MailSourceType.BUSINESS_NOTIFICATION.getCode(), reminder.getSourceType());
        assertEquals("监造协议台账", reminder.getBusinessName());
        assertEquals("意见整改单", inserted.get(3).getBusinessName());
        assertEquals("意见整改单", inserted.get(4).getBusinessName());
        assertTrue(inserted.get(4).getSubject().contains("RCA-001"));
        assertTrue(inserted.get(4).getBodyHtml().contains("执行人张三已完成第2条纠正措施"));
        assertEquals("见证通知管理", inserted.get(5).getBusinessName());
        assertTrue(inserted.get(5).getSubject().contains("JZTZ-001"));
    }

    @Test
    void pagesUntilShortPageUsingLastRowAsCursor()
    {
        properties.setScanPageSize(2);
        Date later = new Date(SCAN_START.getTime() - 1000L);
        List<MailScanQuery> queries = new ArrayList<>();
        stubWorkflow(query -> {
            if (query.getScanType() != MailScanType.WORKFLOW_TASK.getCode())
            {
                return List.of();
            }
            queries.add(copy(query));
            if (queries.size() == 1)
            {
                MailSourceCandidate second = workflowCandidate(8L, 0, null, null);
                second.setOccurrenceTime(later);
                return List.of(workflowCandidate(7L, 0, null, null), second);
            }
            return List.of(workflowCandidate(9L, 0, null, null));
        });

        service.registerNewMessages(SCAN_START);

        assertEquals(2, queries.size());
        assertNull(queries.get(0).getAfterTime());
        assertEquals(later, queries.get(1).getAfterTime());
        assertEquals(8L, queries.get(1).getAfterId());
        assertEquals(3, inserted.size());
    }

    @Test
    void pilotListOnlyRegistersOthersAsCancelled()
    {
        properties.setPilotUserIds(List.of(100L));
        MailSourceCandidate inPilot = workflowCandidate(1L, 0, null, null);
        inPilot.setRecipientUserId(100L);
        MailSourceCandidate outside = workflowCandidate(2L, 0, null, null);
        outside.setRecipientUserId(200L);
        stubWorkflow(query -> query.getScanType() == MailScanType.WORKFLOW_TASK.getCode()
                ? List.of(inPilot, outside) : List.of());

        service.registerNewMessages(SCAN_START);

        assertEquals(MailStatus.PENDING.getCode(), inserted.get(0).getMailStatus());
        assertEquals(MailStatus.CANCELLED.getCode(), inserted.get(1).getMailStatus());
        assertEquals("试运行未纳入", inserted.get(1).getStatusReason());
        assertNull(inserted.get(1).getNextAttemptTime());
    }

    @Test
    void failedScanKeepsItsCursorButOthersAdvance()
    {
        when(mapper.selectBusinessNotificationMailCandidates(any())).thenThrow(new IllegalStateException("db down"));

        service.registerNewMessages(SCAN_START);

        verify(mapper, never()).advanceScanCursor(eq(MailScanType.BUSINESS_NOTIFICATION.getCode()), any());
        verify(mapper).advanceScanCursor(MailScanType.WORKFLOW_MESSAGE.getCode(), SCAN_START);
        verify(mapper).advanceScanCursor(MailScanType.WORKFLOW_TASK.getCode(), SCAN_START);
    }

    @Test
    void missingLinkBaseFallsBackToLoginHint()
    {
        properties.setLinkBaseUrl(" ");
        stubWorkflow(query -> query.getScanType() == MailScanType.TODO_OVERDUE.getCode()
                ? List.of(workflowCandidate(3L, 0, null, null)) : List.of());

        service.registerNewMessages(SCAN_START);

        SysMailTask task = inserted.get(0);
        assertEquals(MailType.TODO_OVERDUE.getCode(), task.getMailType());
        assertTrue(task.getBodyHtml().contains("请登录上发监造 CMS 查看。"));
        assertFalse(task.getBodyHtml().contains("href="));
    }

    @Test
    void dueRemindersRegisteredAtNightWaitUntilMorning()
    {
        Date midnight = at(2026, 11, 4, 0, 0);
        assertEquals(at(2026, 11, 4, 8, 30), service.firstAttemptTime(MailScanType.TODO_DUE_SOON, midnight));
        assertEquals(at(2026, 11, 4, 8, 30), service.firstAttemptTime(MailScanType.TODO_OVERDUE, at(2026, 11, 4, 2, 20)));
        // 普通待办、业务通知不推迟；到点后登记的提醒也立即发送。
        assertEquals(midnight, service.firstAttemptTime(MailScanType.WORKFLOW_TASK, midnight));
        assertEquals(midnight, service.firstAttemptTime(MailScanType.BUSINESS_NOTIFICATION, midnight));
        Date morning = at(2026, 11, 4, 8, 30);
        assertEquals(morning, service.firstAttemptTime(MailScanType.TODO_DUE_SOON, morning));
        Date afternoon = at(2026, 11, 4, 14, 5);
        assertEquals(afternoon, service.firstAttemptTime(MailScanType.TODO_OVERDUE, afternoon));
    }

    @Test
    void dueReminderDelayCanBeDisabled()
    {
        properties.setDueReminderSendTime(null);
        Date midnight = at(2026, 11, 4, 0, 0);
        assertEquals(midnight, service.firstAttemptTime(MailScanType.TODO_DUE_SOON, midnight));
    }

    @Test
    void dueSoonTaskRegisteredAtMidnightIsScheduledForMorning()
    {
        properties.setDueReminderSendTime(LocalTime.of(9, 0));
        Date midnight = at(2026, 11, 4, 0, 0);
        stubWorkflow(query -> query.getScanType() == MailScanType.TODO_DUE_SOON.getCode()
                ? List.of(workflowCandidate(4L, 0, null, null)) : List.of());

        service.registerNewMessages(midnight);

        SysMailTask task = inserted.get(0);
        assertEquals(MailType.TODO_DUE_SOON.getCode(), task.getMailType());
        assertEquals(at(2026, 11, 4, 9, 0), task.getNextAttemptTime());
        assertTrue(task.getBodyHtml().contains("background:#c25700;"));
        assertTrue(task.getBodyHtml().contains("【临期提醒】"));
    }

    @Test
    void rendersDueTimeAsDateAndSendTimeWithSeconds()
    {
        SysMailTemplate todoTemplate = template(MailType.WORKFLOW_TODO);
        todoTemplate.setBodyTemplate("发送于 {{发送时间}}，截止 {{截止时间}}");
        todoTemplate.setCardFields("[4]");
        when(mapper.selectMailTemplates()).thenReturn(List.of(todoTemplate));
        MailSourceCandidate candidate = workflowCandidate(21L, 0, null, null);
        candidate.setOccurrenceTime(at(2026, 11, 4, 9, 8));
        candidate.setDueDate(at(2026, 11, 8, 0, 0));
        stubWorkflow(query -> query.getScanType() == MailScanType.WORKFLOW_TASK.getCode() ? List.of(candidate) : List.of());

        service.registerNewMessages(SCAN_START);

        String body = inserted.get(0).getBodyHtml();
        assertTrue(body.contains("发送于 2026-11-04 09:08:00，截止 2026-11-08"), body);
        assertTrue(body.contains(">2026-11-08</td>"), body);
    }

    @Test
    void registersWorkContactDeptHeadNoticeWithNoTitleAndEntryLink()
    {
        MailSourceCandidate deptHeadNotice = workflowCandidate(31L, 2, "deptHeadNotice", "关于【QA2026】的工作联系单");
        deptHeadNotice.setBusinessNo("GZLX-2026-001");
        deptHeadNotice.setSummary("关于【QA2026】的工作联系单");
        deptHeadNotice.setInitiatorName("李娜");
        stubWorkflow(query -> query.getScanType() == MailScanType.WORKFLOW_TASK.getCode()
                ? List.of(deptHeadNotice) : List.of());

        service.registerNewMessages(SCAN_START);

        assertEquals(1, inserted.size());
        SysMailTask task = inserted.get(0);
        assertEquals(MailType.WORK_CONTACT_DEPT_HEAD_NOTICE.getCode(), task.getMailType());
        assertEquals("GZLX-2026-001", task.getBusinessNo());
        assertTrue(task.getBodyHtml().contains("GZLX-2026-001"));
        assertTrue(task.getBodyHtml().contains("关于【QA2026】的工作联系单"));
        assertTrue(task.getBodyHtml().contains("https://cms.example.com/notice-entry?k=" + task.getEntryKey()));
    }

    private static Date at(int year, int month, int day, int hour, int minute)
    {
        return Date.from(LocalDateTime.of(year, month, day, hour, minute).atZone(ZoneId.systemDefault()).toInstant());
    }

    private void stubWorkflow(Function<MailScanQuery, List<MailSourceCandidate>> answer)
    {
        when(mapper.selectWorkflowTaskMailCandidates(any())).thenAnswer(invocation -> answer.apply(invocation.getArgument(0)));
    }

    private SysMailTemplate template(MailType type)
    {
        SysMailTemplate template = new SysMailTemplate();
        template.setTemplateId(type.getCode() + 100L);
        template.setMailType(type.getCode());
        template.setVersion(1);
        template.setSubjectTemplate("{{业务类型}} {{业务单号}} {{当前节点}}");
        template.setBodyTemplate("{{收件人}}，您好：");
        template.setCardFields("[0,1]");
        template.setCtaText("查看");
        return template;
    }

    private static MailSourceCandidate workflowCandidate(Long sourceId, int recordType, String action, String remark)
    {
        MailSourceCandidate candidate = new MailSourceCandidate();
        candidate.setSourceId(sourceId);
        candidate.setRecipientUserId(7L);
        candidate.setRecipientName("张伟");
        candidate.setOccurrenceTime(SCAN_START);
        candidate.setRecordType(recordType);
        candidate.setActionCode(action);
        candidate.setRemark(remark);
        candidate.setTransferred(false);
        candidate.setFormKey(1);
        candidate.setBusinessNo("GZ-1");
        candidate.setBusinessName("工作联系单");
        candidate.setNodeName("监造确认");
        return candidate;
    }

    private static MailScanQuery copy(MailScanQuery source)
    {
        MailScanQuery copy = new MailScanQuery();
        copy.setScanType(source.getScanType());
        copy.setFromTime(source.getFromTime());
        copy.setToTime(source.getToTime());
        copy.setAfterTime(source.getAfterTime());
        copy.setAfterId(source.getAfterId());
        copy.setLimit(source.getLimit());
        copy.setMailTypes(source.getMailTypes());
        copy.setSourceType(source.getSourceType());
        return copy;
    }
}
