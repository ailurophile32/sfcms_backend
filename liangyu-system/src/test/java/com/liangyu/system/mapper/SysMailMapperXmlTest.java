package com.liangyu.system.mapper;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.liangyu.system.domain.SysMailTask;
import com.liangyu.system.domain.SysMailTemplate;
import com.liangyu.system.domain.dto.MailCancelQuery;
import com.liangyu.system.domain.dto.MailEntryQuery;
import com.liangyu.system.domain.dto.MailScanQuery;
import com.liangyu.system.domain.dto.MailTaskQuery;
import com.liangyu.system.enums.MailScanType;
import java.io.InputStream;
import java.util.Date;
import java.util.List;
import java.util.Map;
import org.apache.ibatis.builder.xml.XMLMapperBuilder;
import org.apache.ibatis.mapping.MappedStatement;
import org.apache.ibatis.session.Configuration;
import org.junit.jupiter.api.Test;

/**
 * 邮件 Mapper XML 契约测试。
 *
 * 不连接数据库，只校验 MyBatis 解析后的 SQL：模板保存带乐观锁、游标只前进、
 * 登记靠唯一键去重而不吞错误、查询都过滤逻辑删除。
 */
class SysMailMapperXmlTest
{
    private static final String PREFIX = "com.liangyu.system.mapper.SysMailMapper.";

    @Test
    void templateWritesUseOptimisticLock() throws Exception
    {
        Configuration configuration = mapperConfiguration();
        SysMailTemplate template = new SysMailTemplate();
        template.setMailType(0);
        template.setVersion(3);
        String update = sql(configuration, "updateMailTemplate", template);
        assertTrue(update.contains("theme_color = ?"));
        assertTrue(update.contains("version = version + 1"));
        assertTrue(update.contains("version = ? and del_flag = '0'"));
        String reset = sql(configuration, "resetMailTemplate", Map.of("mailType", 0, "version", 3, "updateBy", "admin"));
        assertTrue(reset.contains("subject_template = default_subject"));
        assertTrue(reset.contains("card_fields = default_card_fields"));
        assertTrue(reset.contains("theme_color = default_theme_color"));
        assertTrue(reset.contains("version = ? and del_flag = '0'"));
        String list = sql(configuration, "selectMailTemplates", Map.of());
        assertTrue(list.contains("theme_color, default_subject"));
        assertTrue(list.contains("default_theme_color"));
    }

    @Test
    void scanCursorOnlyMovesForward() throws Exception
    {
        Configuration configuration = mapperConfiguration();
        Map<String, Object> cursor = Map.of("scanType", 0, "watermarkTime", new Date());
        assertTrue(sql(configuration, "advanceScanCursor", cursor).contains("watermark_time < ?"));
        String init = sql(configuration, "insertScanCursorIfAbsent", cursor);
        assertTrue(init.contains("ON CONFLICT (scan_type) DO NOTHING"));
        assertFalse(init.contains("watermark_time = values"));
    }

    @Test
    void taskInsertDeduplicatesWithoutIgnore() throws Exception
    {
        Configuration configuration = mapperConfiguration();
        SysMailTask task = new SysMailTask();
        task.setEntryKey("k");
        String insert = sql(configuration, "insertMailTasks", Map.of("tasks", List.of(task, new SysMailTask())));
        assertFalse(insert.contains("insert ignore"));
        assertTrue(insert.endsWith("ON CONFLICT DO NOTHING"));
        // 两条任务生成两组 values，每组以固定的未删除标记结尾。
        assertTrue(insert.split("clock_timestamp", -1).length == 5);
    }

    @Test
    void readsFilterLogicalDeletion() throws Exception
    {
        Configuration configuration = mapperConfiguration();
        for (String id : List.of("selectMailTemplates", "selectMailTemplateByType", "selectMailTaskById",
                "selectMailAttempts"))
        {
            assertTrue(sql(configuration, id, Map.of("mailType", 0, "mailId", 1L)).contains("del_flag = '0'"), id);
        }
    }

    /** 三类流程任务扫描分别按发出、临期、逾期时间取窗口，排除已登记批次，并带铃铛同源摘要。 */
    @Test
    void workflowCandidatesUseScanSpecificTimeAndSharedSummary() throws Exception
    {
        Configuration configuration = mapperConfiguration();
        String todo = sql(configuration, "selectWorkflowTaskMailCandidates", scanQuery(MailScanType.WORKFLOW_TASK, null));
        assertTrue(todo.contains("t.notify_time >= ?"));
        assertTrue(todo.contains("t.record_type in (?, ?)"));
        assertTrue(todo.contains("not exists ( select 1 from sys_mail_task mt"));
        assertTrue(todo.contains("mt.occurrence_time = t.notify_time"));
        assertTrue(todo.contains("邀请填写「组织原因分析」"), "摘要应复用铃铛文案片段");
        assertTrue(todo.contains("left join sf_work_contact wc on i.form_key = 1 and wc.contact_id = i.business_id and wc.del_flag = '0'"));
        assertTrue(todo.contains("base.action_code = 'deptHeadNotice'"));
        assertFalse(todo.contains("t.notify_time > ? or"), "首页不带翻页条件");

        String dueSoon = sql(configuration, "selectWorkflowTaskMailCandidates", scanQuery(MailScanType.TODO_DUE_SOON, new Date()));
        assertTrue(dueSoon.contains("t.due_soon_time >= ?"));
        assertTrue(dueSoon.contains("t.due_soon_time > t.notify_time"));
        assertTrue(dueSoon.contains("(t.due_time is null or t.due_time > ?)"));
        assertTrue(dueSoon.contains("t.due_soon_time > ?"));
        assertTrue(dueSoon.contains("t.due_soon_time = ?"));
        assertTrue(dueSoon.contains("t.task_id > ?"));

        String overdue = sql(configuration, "selectWorkflowTaskMailCandidates", scanQuery(MailScanType.TODO_OVERDUE, null));
        assertTrue(overdue.contains("t.due_time >= ?"));
        assertTrue(overdue.contains("mt.occurrence_time = t.due_time"));
        // RCA 协填邀请有独立填写时限，逾期邮件与站内逾期刷新同口径。
        assertTrue(overdue.contains("t.action_code in ('analysisFill', 'measureFill')"));
        assertFalse(dueSoon.contains("t.action_code in"), "协填邀请没有临期阶段");
    }

    @Test
    void reminderAndMessageCandidatesUseTheirOwnKeys() throws Exception
    {
        Configuration configuration = mapperConfiguration();
        String reminder = sql(configuration, "selectBusinessNotificationMailCandidates",
                scanQuery(MailScanType.BUSINESS_NOTIFICATION, new Date()));
        assertTrue(reminder.contains("n.notification_status = ?"));
        assertTrue(reminder.contains("n.active_time > ?"));
        assertTrue(reminder.contains("n.active_time = ?"));
        assertTrue(reminder.contains("n.notification_id > ?"));
        assertTrue(reminder.contains("mt.source_id = n.notification_id"));
        assertTrue(reminder.contains("when 'RCA_ANALYSIS_FILL_COMPLETED' then rca.report_no"));
        assertTrue(reminder.contains("when 'RCA_MEASURE_FILL_COMPLETED' then rca.report_no"));
        assertTrue(reminder.contains("when 'WITNESS_NOTICE_AREA_OVERDUE' then wn.notice_no"));
        assertTrue(reminder.contains("left join sf_witness_notice wn on n.business_type = 'WITNESS_NOTICE_AREA_OVERDUE'"));
        assertTrue(reminder.contains("n.business_type in ('RCA_ANALYSIS_FILL_COMPLETED', 'RCA_MEASURE_FILL_COMPLETED')"));

        String message = sql(configuration, "selectWorkflowMessageMailCandidates", scanQuery(MailScanType.WORKFLOW_MESSAGE, null));
        assertTrue(message.contains("r.notify_time >= ?"));
        assertTrue(message.contains("mt.source_id = r.recipient_id"));
        assertTrue(message.contains("msg.del_flag = '0'"));
    }

    /** 领取、写结果、放回都以令牌保护；领取按到期时间顺序且限量。 */
    @Test
    void deliveryStatementsAreGuardedByLockToken() throws Exception
    {
        Configuration configuration = mapperConfiguration();
        Map<String, Object> claim = new java.util.HashMap<>(Map.of("statuses", List.of(0, 3), "sendingStatus", 1,
                "lockToken", "t", "leaseUntil", new Date(), "now", new Date(), "limit", 50));
        String claimSql = sql(configuration, "claimMailTasks", claim);
        assertTrue(claimSql.contains("mail_status in ( ? , ? )"));
        assertTrue(claimSql.contains("next_attempt_time <= ?"));
        assertTrue(claimSql.endsWith("order by next_attempt_time, mail_id limit ? FOR UPDATE )"));

        Map<String, Object> finish = new java.util.HashMap<>();
        finish.put("mailId", 1L);
        finish.put("lockToken", "t");
        finish.put("sendingStatus", 1);
        String finishSql = sql(configuration, "finishMailTask", finish);
        assertTrue(finishSql.contains("where mail_id = ? and lock_token = ? and mail_status = ?"));
        assertTrue(finishSql.contains("lock_token = null, lock_until = null"));

        String release = sql(configuration, "releaseMailTasks", Map.of("mailIds", List.of(2L, 3L), "lockToken", "t",
                "sendingStatus", 1, "pendingStatus", 0));
        assertTrue(release.contains("lock_token = ? and mail_status = ?"));
        assertTrue(release.contains("mail_id in ( ? , ? )"));
    }

    /** 批量清理不带单封条件；发送前复核只针对本批令牌下的那一封。 */
    @Test
    void cancelChecksEachSourceAndSameBatch() throws Exception
    {
        Configuration configuration = mapperConfiguration();
        MailCancelQuery sweep = new MailCancelQuery();
        sweep.setStatuses(List.of(0, 3, 5));
        String sweepSql = sql(configuration, "cancelInvalidMailTasks", sweep);
        assertFalse(sweepSql.contains("mt.mail_id = ?"));
        assertTrue(sweepSql.contains("from sys_workflow_task t"));
        assertTrue(sweepSql.contains("mt.occurrence_time = case mt.mail_type"));
        assertTrue(sweepSql.contains("n.active_time = mt.occurrence_time"));
        assertTrue(sweepSql.contains("from sys_workflow_message_recipient r"));

        MailCancelQuery recheck = new MailCancelQuery();
        recheck.setStatuses(List.of(1));
        recheck.setMailId(7L);
        recheck.setLockToken("t");
        assertTrue(sql(configuration, "cancelInvalidMailTasks", recheck).contains("mt.mail_id = ? and mt.lock_token = ?"));

        String expire = sql(configuration, "expireMailTasks", Map.of("statuses", List.of(0, 3), "createdBefore", new Date(),
                "failedStatus", 3, "reason", "r"));
        assertTrue(expire.contains("next_attempt_time is not null and create_time < ?"));
        assertTrue(expire.contains("and update_by = ''"), "人工重试过的任务不再按生成时间过期");
    }

    /** 管理查询必须带生成时间区间、不取正文；人工操作只处理状态允许的记录。 */
    @Test
    void managementStatementsAreBoundedAndStatusGuarded() throws Exception
    {
        Configuration configuration = mapperConfiguration();
        MailTaskQuery query = new MailTaskQuery();
        query.setBeginTime(new Date());
        query.setEndTime(new Date());
        query.setBusinessNo("GZ");
        query.setMailStatus(3);
        String list = sql(configuration, "selectMailTaskList", query);
        assertTrue(list.contains("mt.create_time >= ? and mt.create_time < ?"));
        assertTrue(list.contains("mt.business_no like (CAST(? AS text) || CAST('%' AS text))"));
        assertFalse(list.contains("mt.subject like"), "未输入主搜索时不拼接全文条件");
        query.setFilter("张");
        assertTrue(sql(configuration, "selectMailTaskList", query).contains("or mt.subject like (CAST('%' AS text) || CAST(? AS text) || CAST('%' AS text))"));
        assertTrue(list.contains("and mt.mail_status = ?"));
        assertFalse(list.contains("body_html"));
        assertFalse(list.contains("lock_token"));
        String counts = sql(configuration, "countMailTasksByStatus", query);
        assertFalse(counts.contains("mt.mail_status = ?"), "状态数量忽略状态条件");
        assertTrue(counts.endsWith("group by mt.mail_status"));

        Map<String, Object> requeue = new java.util.HashMap<>(Map.of("mailIds", List.of(1L, 2L), "statuses", List.of(3),
                "pendingStatus", 0, "now", new Date(), "reason", "r", "operator", "admin"));
        String requeueSql = sql(configuration, "requeueMailTasks", requeue);
        assertTrue(requeueSql.contains("mail_status in ( ? ) and mail_id in ( ? , ? )"));
        assertFalse(requeueSql.contains("recipient_email"));
        requeue.put("recipientEmail", "a@example.com");
        assertTrue(sql(configuration, "requeueMailTasks", requeue).contains("recipient_email = ?, update_by = ?"));
        String cancel = sql(configuration, "cancelMailTasksManually", Map.of("mailIds", List.of(1L), "statuses",
                List.of(0, 3, 5), "cancelledStatus", 6, "reason", "r", "operator", "admin"));
        assertTrue(cancel.contains("next_attempt_time = null"));
        assertTrue(cancel.contains("mail_status in ( ? , ? , ? ) and mail_id in ( ? )"));
    }

    /** 邮件入口按来源取一行，并且都再按当前用户过滤；业务提醒的页面与铃铛共用同一片段。 */
    @Test
    void entryStatementsFilterByCurrentUser() throws Exception
    {
        Configuration configuration = mapperConfiguration();
        MailEntryQuery query = new MailEntryQuery(5L, 7L);
        String task = sql(configuration, "selectMailEntryWorkflowTask", query);
        assertTrue(task.contains("where t.task_id = ? and t.assignee_user_id = ? and t.del_flag = '0'"));
        assertTrue(task.contains("t.action_code in ('analysisFill', 'measureFill', 'attachmentUpload')"));
        String notification = sql(configuration, "selectMailEntryBusinessNotification", query);
        assertTrue(notification.contains("where n.notification_id = ? and n.recipient_user_id = ?"));
        assertTrue(notification.contains("'planManagement:rca:list'"));
        assertTrue(notification.contains("when 'RCA_MEASURE_FILL_COMPLETED' then (select path"));
        assertTrue(notification.contains("when 'RCA_MEASURE_FILL_COMPLETED' then (select component"));
        assertTrue(notification.contains("when 'RCA_MEASURE_FILL_COMPLETED' then 'planManagement:rca:list'"));
        assertTrue(notification.contains("when 'WITNESS_NOTICE_AREA_OVERDUE' then (select path"));
        assertTrue(notification.contains("when 'WITNESS_NOTICE_AREA_OVERDUE' then (select component"));
        assertTrue(notification.contains("when 'WITNESS_NOTICE_AREA_OVERDUE' then 'planManagement:witnessNotice:query'"));
        assertTrue(notification.contains("then wn.notice_no else n.business_key end as business_no"));
        assertTrue(notification.contains("left join sf_witness_notice wn"));
        assertTrue(notification.contains("wn.notice_id = n.business_id and wn.del_flag = '0'"));
        assertTrue(sql(configuration, "selectMailEntryWorkflowMessage", query)
                .contains("where r.recipient_id = ? and r.recipient_user_id = ? and r.del_flag = '0'"));
    }

    private static MailScanQuery scanQuery(MailScanType scanType, Date afterTime)
    {
        MailScanQuery query = new MailScanQuery();
        query.setScanType(scanType.getCode());
        query.setFromTime(new Date());
        query.setToTime(new Date());
        query.setAfterTime(afterTime);
        query.setAfterId(afterTime == null ? null : 1L);
        query.setLimit(500);
        query.setSourceType(0);
        query.setMailTypes(List.of(0, 1));
        return query;
    }

    /** 隐藏负责人任务仍可办理，但不能登记邮件，已排队邮件发送前也必须复核可见性。 */
    @Test
    void hiddenOwnerTasksNeverEnterMailScanOrPreSendValidation() throws Exception
    {
        Configuration configuration = mapperConfiguration();
        for (MailScanType type : List.of(MailScanType.WORKFLOW_TASK, MailScanType.TODO_DUE_SOON, MailScanType.TODO_OVERDUE))
            assertTrue(sql(configuration, "selectWorkflowTaskMailCandidates", scanQuery(type, null)).contains("t.notice_enabled = 1"));
        MailCancelQuery cancel = new MailCancelQuery();
        cancel.setStatuses(List.of(0, 1));
        assertTrue(sql(configuration, "cancelInvalidMailTasks", cancel).contains("t.notice_enabled = 1"));
        assertTrue(sql(configuration, "selectMailEntryWorkflowTask", new MailEntryQuery(1L, 2L)).contains("t.notice_enabled = 1"));
    }

    private Configuration mapperConfiguration() throws Exception
    {
        Configuration configuration = new Configuration();
        // 邮件扫描引用 SysWorkflowTaskMapper 中的铃铛文案片段，需一并加载。
        for (String resource : List.of("mapper/system/SysWorkflowTaskMapper.xml", "mapper/system/SysMailMapper.xml"))
        {
            try (InputStream input = getClass().getClassLoader().getResourceAsStream(resource))
            {
                assertNotNull(input);
                new XMLMapperBuilder(input, configuration, resource, configuration.getSqlFragments()).parse();
            }
        }
        return configuration;
    }

    private String sql(Configuration configuration, String statementId, Object parameter)
    {
        MappedStatement statement = configuration.getMappedStatement(PREFIX + statementId);
        return statement.getBoundSql(parameter).getSql().replaceAll("\\s+", " ").trim();
    }
}
