package com.liangyu.system.service.impl;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.liangyu.common.exception.ServiceException;
import com.liangyu.system.config.MailProperties;
import com.liangyu.system.domain.SysMailTask;
import com.liangyu.system.domain.SysMailTemplate;
import com.liangyu.system.domain.dto.MailTaskBatchRequest;
import com.liangyu.system.domain.dto.MailTaskQuery;
import com.liangyu.system.domain.vo.MailBatchResult;
import com.liangyu.system.domain.vo.MailEntryNotice;
import com.liangyu.system.domain.vo.MailEntryResult;
import com.liangyu.system.domain.vo.MailRecipient;
import com.liangyu.system.domain.vo.MailTemplatePreview;
import com.liangyu.system.domain.vo.MailTemplateSummary;
import com.liangyu.system.enums.MailSourceType;
import com.liangyu.system.enums.MailStatus;
import com.liangyu.system.enums.MailType;
import com.liangyu.system.mapper.SysMailMapper;
import com.liangyu.system.service.ISysMenuService;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * 邮件管理服务测试：查询条件补齐、人工操作的状态范围与跳过计数、模板校验与乐观锁、
 * 预览链接规则，以及邮件入口的收件人校验和有效性判断。Mapper 用 mock，SQL 由 Mapper XML 测试覆盖。
 */
class SysMailServiceImplTest
{
    private static final String ENTRY_KEY = "0123456789abcdef0123456789abcdef";

    private SysMailMapper mapper;

    private MailProperties properties;

    private SysMailServiceImpl service;

    @BeforeEach
    void setUp()
    {
        mapper = mock(SysMailMapper.class);
        properties = new MailProperties();
        service = new SysMailServiceImpl(mapper, properties, mock(SmtpMailClient.class), mock(ISysMenuService.class));
    }

    @Test
    void queryDefaultsToRecentWeekAndRejectsBadRanges()
    {
        MailTaskQuery query = new MailTaskQuery();
        query.setBusinessNo("  ");
        query.setRecipient(" 张伟 ");
        MailTaskQuery normalized = service.normalizeQuery(query);
        assertNull(normalized.getBusinessNo());
        assertEquals("张伟", normalized.getRecipient());
        long span = normalized.getEndTime().getTime() - normalized.getBeginTime().getTime();
        assertEquals(7 * 24 * 3_600_000L, span);

        MailTaskQuery reversed = new MailTaskQuery();
        reversed.setBeginTime(new Date(2_000L));
        reversed.setEndTime(new Date(1_000L));
        assertEquals("开始时间必须早于结束时间", assertThrows(ServiceException.class,
                () -> service.normalizeQuery(reversed)).getMessage());

        MailTaskQuery tooLong = new MailTaskQuery();
        tooLong.setBeginTime(new Date(0L));
        tooLong.setEndTime(new Date(400L * 24 * 3_600_000L));
        assertThrows(ServiceException.class, () -> service.normalizeQuery(tooLong));
    }

    @Test
    void retryOnlyTouchesUnknownAfterConfirmationAndCountsSkipped()
    {
        when(mapper.requeueMailTasks(anyList(), anyList(), anyInt(), any(), isNull(), any(), any())).thenReturn(1);
        MailTaskBatchRequest request = new MailTaskBatchRequest();
        request.setMailIds(List.of(1L, 2L, 2L));

        MailBatchResult result = service.retryMailTasks(request, "admin", "王敏");
        assertEquals(new MailBatchResult(1, 1), result, "重复 ID 去重后计数");
        verify(mapper).requeueMailTasks(eq(List.of(1L, 2L)), eq(List.of(MailStatus.FAILED.getCode())),
                eq(MailStatus.PENDING.getCode()), any(), isNull(), eq("人工重试，已重新排队（王敏）"), eq("admin"));

        request.setConfirmUnknown(true);
        service.retryMailTasks(request, "admin", "王敏");
        verify(mapper).requeueMailTasks(anyList(), eq(List.of(MailStatus.FAILED.getCode(), MailStatus.UNKNOWN.getCode())),
                anyInt(), any(), isNull(), any(), any());

        MailTaskBatchRequest empty = new MailTaskBatchRequest();
        empty.setMailIds(List.of());
        assertEquals("请选择邮件记录", assertThrows(ServiceException.class,
                () -> service.retryMailTasks(empty, "admin", "王敏")).getMessage());
        List<Long> withNull = new ArrayList<>();
        withNull.add(null);
        empty.setMailIds(withNull);
        assertThrows(ServiceException.class, () -> service.cancelMailTasks(empty, "admin", "王敏"));
    }

    @Test
    void cancelAndResolveUseTheirOwnStatusRanges()
    {
        when(mapper.cancelMailTasksManually(anyList(), anyList(), anyInt(), any(), any())).thenReturn(2);
        MailTaskBatchRequest request = new MailTaskBatchRequest();
        request.setMailIds(List.of(1L, 2L, 3L));
        assertEquals(new MailBatchResult(2, 1), service.cancelMailTasks(request, "admin", "王敏"));
        verify(mapper).cancelMailTasksManually(anyList(), eq(List.of(MailStatus.PENDING.getCode(),
                MailStatus.FAILED.getCode(), MailStatus.NO_EMAIL.getCode())), eq(MailStatus.CANCELLED.getCode()),
                eq("人工取消（王敏）"), eq("admin"));

        when(mapper.selectMailTaskById(5L)).thenReturn(task(MailStatus.ACCEPTED));
        when(mapper.cancelMailTasksManually(eq(List.of(5L)), anyList(), anyInt(), any(), any())).thenReturn(0);
        assertThrows(ServiceException.class, () -> service.resolveUnknownMailTask(5L, "admin", "王敏"));
        verify(mapper).cancelMailTasksManually(eq(List.of(5L)), eq(List.of(MailStatus.UNKNOWN.getCode())),
                eq(MailStatus.CANCELLED.getCode()), eq("人工确认已处理（王敏）"), eq("admin"));
    }

    @Test
    void refreshEmailRequeuesOnlyWithAValidAddress()
    {
        when(mapper.selectMailTaskById(5L)).thenReturn(task(MailStatus.FAILED));
        assertThrows(ServiceException.class, () -> service.refreshRecipientEmail(5L, "admin", "王敏"));

        when(mapper.selectMailTaskById(5L)).thenReturn(task(MailStatus.NO_EMAIL));
        when(mapper.selectMailRecipient(7L)).thenReturn(recipient(" "));
        String message = assertThrows(ServiceException.class,
                () -> service.refreshRecipientEmail(5L, "admin", "王敏")).getMessage();
        assertTrue(message.startsWith("用户“张伟”仍未维护有效邮箱"));
        verify(mapper, never()).requeueMailTasks(anyList(), anyList(), anyInt(), any(), any(), any(), any());

        when(mapper.selectMailRecipient(7L)).thenReturn(recipient(" zhangwei@example.com "));
        when(mapper.requeueMailTasks(anyList(), anyList(), anyInt(), any(), any(), any(), any())).thenReturn(1);
        assertEquals("zhangwei@example.com", service.refreshRecipientEmail(5L, "admin", "王敏"));
        verify(mapper).requeueMailTasks(eq(List.of(5L)), eq(List.of(MailStatus.NO_EMAIL.getCode())),
                eq(MailStatus.PENDING.getCode()), any(), eq("zhangwei@example.com"),
                eq("已重新获取邮箱，重新排队（王敏）"), eq("admin"));

        MailRecipient disabled = recipient("zhangwei@example.com");
        disabled.setStatus("1");
        when(mapper.selectMailRecipient(7L)).thenReturn(disabled);
        assertEquals("收件人已停用或删除，无法发送", assertThrows(ServiceException.class,
                () -> service.refreshRecipientEmail(5L, "admin", "王敏")).getMessage());
    }

    @Test
    void templateSaveValidatesAndUsesOptimisticLock()
    {
        SysMailTemplate request = template(MailType.WORKFLOW_TODO, "[待办] {{业务单号}} {{未知}}");
        request.setVersion(2);
        String errors = assertThrows(ServiceException.class, () -> service.saveTemplate(request, "admin")).getMessage();
        assertTrue(errors.contains("未知变量：未知"));

        request.setSubjectTemplate("  [待办] {{业务单号}} 待您办理  ");
        request.setThemeColor(" #CF1322 ");
        when(mapper.updateMailTemplate(any())).thenReturn(0);
        assertEquals("模板已被他人修改，请刷新后重试",
                assertThrows(ServiceException.class, () -> service.saveTemplate(request, "admin")).getMessage());
        verify(mapper).updateMailTemplate(org.mockito.ArgumentMatchers.argThat(saved ->
                "[待办] {{业务单号}} 待您办理".equals(saved.getSubjectTemplate())
                        && "#cf1322".equals(saved.getThemeColor())
                        && saved.getVersion() == 2
                        && "admin".equals(saved.getUpdateBy())));

        request.setThemeColor("not-a-color");
        assertTrue(assertThrows(ServiceException.class, () -> service.saveTemplate(request, "admin"))
                .getMessage().contains("主题色格式无效"));
        request.setThemeColor("#1f3a68");

        request.setVersion(null);
        assertThrows(ServiceException.class, () -> service.saveTemplate(request, "admin"));
        request.setMailType(99);
        assertEquals("邮件类型不存在",
                assertThrows(ServiceException.class, () -> service.saveTemplate(request, "admin")).getMessage());
    }

    @Test
    void previewFollowsTheRealLinkRule()
    {
        SysMailTemplate request = template(MailType.WORKFLOW_TODO, "[待办] {{业务单号}} 待您办理");
        MailTemplatePreview withoutBase = service.previewTemplate(request);
        assertEquals("[待办] GZLXD-2026-0412 待您办理", withoutBase.subject());
        assertTrue(withoutBase.bodyHtml().contains("请登录上发监造 CMS 查看"));
        assertTrue(withoutBase.errors().isEmpty());

        properties.setLinkBaseUrl("https://cms.example.com/");
        request.setBodyTemplate("{{不存在}}");
        MailTemplatePreview withBase = service.previewTemplate(request);
        assertTrue(withBase.bodyHtml().contains("https://cms.example.com/notice-entry?k="));
        assertTrue(withBase.bodyHtml().contains("background:#1f3a68;"));
        assertFalse(withBase.bodyHtml().contains("【临期提醒】"));
        assertEquals(List.of("未知变量：不存在"), withBase.errors(), "预览照常渲染，同时返回保存时会拦截的问题");

        SysMailTemplate dueSoon = template(MailType.TODO_DUE_SOON, "[临期] {{业务单号}} 待办将于 {{截止时间}} 到期");
        dueSoon.setCardFields("[0,1,2,4]");
        MailTemplatePreview dueSoonPreview = service.previewTemplate(dueSoon);
        assertTrue(dueSoonPreview.bodyHtml().contains("background:#c25700;"));
        assertTrue(dueSoonPreview.bodyHtml().contains("【临期提醒】"));
        assertTrue(dueSoonPreview.bodyHtml().contains("background:#fff3db;"));

        // 切换到发出即临期预览视角时，沿用待办临期草稿的自定义主题色并渲染流程待办模板。
        SysMailTemplate savedWorkflowTodo = template(MailType.WORKFLOW_TODO, "[待办] {{业务类型}} {{业务单号}} 待您办理");
        when(mapper.selectMailTemplateByType(MailType.WORKFLOW_TODO.getCode())).thenReturn(savedWorkflowTodo);
        dueSoon.setThemeColor("#cf1322");
        MailTemplatePreview dueSoonOnNotifyPreview = service.previewTemplate(dueSoon, true);
        assertEquals("[待办·临期] 工作联系单 GZLXD-2026-0412 待您办理", dueSoonOnNotifyPreview.subject());
        assertTrue(dueSoonOnNotifyPreview.bodyHtml().contains("background:#cf1322;"));
        assertTrue(dueSoonOnNotifyPreview.bodyHtml().contains("【临期提醒】"));
    }

    @Test
    void templateListFollowsGroupOrderAndMarksModified()
    {
        SysMailTemplate cc = template(MailType.WORKFLOW_CC, "改过的标题");
        SysMailTemplate todo = template(MailType.WORKFLOW_TODO, "[待办] {{业务单号}}");
        SysMailTemplate overdue = template(MailType.TODO_OVERDUE, "[逾期] {{业务单号}}");
        overdue.setThemeColor("#cf1322");
        overdue.setDefaultThemeColor("#1f3a68");
        SysMailTemplate rcaDone = template(MailType.RCA_ANALYSIS_FILL_COMPLETED, "[通知] {{业务单号}}");
        cc.setDefaultSubject("默认标题");
        when(mapper.selectMailTemplates()).thenReturn(List.of(overdue, cc, rcaDone, todo));

        List<MailTemplateSummary> rows = service.listTemplates();
        assertEquals(List.of(MailType.WORKFLOW_TODO.getCode(), MailType.WORKFLOW_CC.getCode(),
                MailType.RCA_ANALYSIS_FILL_COMPLETED.getCode(), MailType.TODO_OVERDUE.getCode()),
                rows.stream().map(MailTemplateSummary::mailType).toList());
        assertTrue(rows.get(1).modified());
        assertFalse(rows.get(0).modified());
        assertEquals("#1f3a68", rows.get(0).themeColor());
        assertTrue(rows.get(3).modified(), "仅修改主题色也应标记为已修改");
        assertEquals("#cf1322", rows.get(3).themeColor());
        assertEquals("通知", rows.get(2).groupLabel());
    }

    @Test
    void entryChecksKeyOwnerAndSourceState()
    {
        assertEquals("邮件链接无效", assertThrows(ServiceException.class,
                () -> service.resolveEntry("../etc", 7L)).getMessage());
        assertEquals("邮件链接无效或已失效", assertThrows(ServiceException.class,
                () -> service.resolveEntry(ENTRY_KEY, 7L)).getMessage());

        SysMailTask task = task(MailStatus.ACCEPTED);
        task.setSourceType(MailSourceType.WORKFLOW_TASK.getCode());
        task.setSourceId(11L);
        when(mapper.selectMailTaskByEntryKey(ENTRY_KEY)).thenReturn(task);
        assertEquals("该邮件链接不属于当前账号，请使用收件人账号登录",
                assertThrows(ServiceException.class, () -> service.resolveEntry(ENTRY_KEY, 8L)).getMessage());

        MailEntryResult missing = service.resolveEntry(ENTRY_KEY, 7L);
        assertFalse(missing.active());
        assertNull(missing.notice());
        assertEquals("该事项已不存在或已撤销", missing.message());
        assertEquals("GZ-1", missing.businessNo());

        MailEntryNotice done = new MailEntryNotice();
        done.setActive(false);
        done.setTodo(true);
        when(mapper.selectMailEntryWorkflowTask(any())).thenReturn(done);
        MailEntryResult handled = service.resolveEntry(ENTRY_KEY, 7L);
        assertFalse(handled.active());
        assertEquals("该事项已处理（已办理、已转办或已撤回），无需再次办理", handled.message());
        verify(mapper, org.mockito.Mockito.atLeastOnce()).selectMailEntryWorkflowTask(
                org.mockito.ArgumentMatchers.argThat(query -> query.getSourceId() == 11L && query.getUserId() == 7L));

        task.setSourceType(MailSourceType.BUSINESS_NOTIFICATION.getCode());
        MailEntryNotice active = new MailEntryNotice();
        active.setActive(true);
        when(mapper.selectMailEntryBusinessNotification(any())).thenReturn(active);
        MailEntryResult open = service.resolveEntry(ENTRY_KEY, 7L);
        assertTrue(open.active());
        assertNull(open.message());
        verify(mapper, never()).selectMailEntryWorkflowMessage(any());
        verify(mapper, never()).selectMailTaskById(anyLong());
    }

    @Test
    void rowsCarryBackendLabelsAndAllowedActions()
    {
        SysMailTask unknown = task(MailStatus.UNKNOWN);
        unknown.setMailType(MailType.RCA_ANALYSIS_FILL_COMPLETED.getCode());
        assertEquals("结果未知", unknown.getMailStatusLabel());
        assertEquals("意见整改单协填完成通知", unknown.getMailTypeLabel());
        assertTrue(unknown.isCanRetry() && unknown.isRetryConfirmRequired() && unknown.isCanResolve());
        assertFalse(unknown.isCanCancel());
        SysMailTask noEmail = task(MailStatus.NO_EMAIL);
        assertTrue(noEmail.isCanCancel() && noEmail.isCanRefreshEmail());
        assertFalse(noEmail.isCanRetry());
        SysMailTask sending = task(MailStatus.SENDING);
        assertFalse(sending.isCanRetry() || sending.isCanCancel() || sending.isCanResolve() || sending.isCanRefreshEmail());
    }

    private static SysMailTask task(MailStatus status)
    {
        SysMailTask task = new SysMailTask();
        task.setMailId(5L);
        task.setMailStatus(status.getCode());
        task.setRecipientUserId(7L);
        task.setRecipientName("张伟");
        task.setBusinessNo("GZ-1");
        return task;
    }

    private static MailRecipient recipient(String email)
    {
        MailRecipient recipient = new MailRecipient();
        recipient.setUserId(7L);
        recipient.setEmail(email);
        recipient.setStatus("0");
        recipient.setDelFlag("0");
        return recipient;
    }

    private static SysMailTemplate template(MailType type, String subject)
    {
        SysMailTemplate template = new SysMailTemplate();
        template.setMailType(type.getCode());
        template.setSubjectTemplate(subject);
        template.setBodyTemplate("{{收件人}}，您好：");
        template.setCardFields("[0,1]");
        template.setCtaText("查看");
        template.setDefaultSubject(subject);
        template.setDefaultBody("{{收件人}}，您好：");
        template.setDefaultCardFields("[0,1]");
        template.setDefaultCta("查看");
        template.setVersion(1);
        return template;
    }
}
