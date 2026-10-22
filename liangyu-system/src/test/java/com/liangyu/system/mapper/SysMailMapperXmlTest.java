package com.liangyu.system.mapper;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.liangyu.system.domain.SysMailTask;
import com.liangyu.system.domain.SysMailTemplate;
import com.liangyu.system.domain.dto.MailScanQuery;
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
        assertTrue(update.contains("version = version + 1"));
        assertTrue(update.contains("version = ? and del_flag = '0'"));
        String reset = sql(configuration, "resetMailTemplate", Map.of("mailType", 0, "version", 3, "updateBy", "admin"));
        assertTrue(reset.contains("subject_template = default_subject"));
        assertTrue(reset.contains("card_fields = default_card_fields"));
        assertTrue(reset.contains("version = ? and del_flag = '0'"));
    }

    @Test
    void scanCursorOnlyMovesForward() throws Exception
    {
        Configuration configuration = mapperConfiguration();
        Map<String, Object> cursor = Map.of("scanType", 0, "watermarkTime", new Date());
        assertTrue(sql(configuration, "advanceScanCursor", cursor).contains("watermark_time < ?"));
        String init = sql(configuration, "insertScanCursorIfAbsent", cursor);
        assertTrue(init.contains("on duplicate key update scan_type = scan_type"));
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
        assertTrue(insert.endsWith("on duplicate key update mail_id = mail_id"));
        // 两条任务生成两组 values，每组以固定的未删除标记结尾。
        assertTrue(insert.split("sysdate\\(\\), sysdate\\(\\), '0'\\)", -1).length == 3);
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
        assertFalse(todo.contains("t.notify_time > ? or"), "首页不带翻页条件");

        String dueSoon = sql(configuration, "selectWorkflowTaskMailCandidates", scanQuery(MailScanType.TODO_DUE_SOON, new Date()));
        assertTrue(dueSoon.contains("t.due_soon_time >= ?"));
        assertTrue(dueSoon.contains("t.due_soon_time > t.notify_time"));
        assertTrue(dueSoon.contains("(t.due_time is null or t.due_time > ?)"));
        assertTrue(dueSoon.contains("(t.due_soon_time > ? or (t.due_soon_time = ? and t.task_id > ?))"));

        String overdue = sql(configuration, "selectWorkflowTaskMailCandidates", scanQuery(MailScanType.TODO_OVERDUE, null));
        assertTrue(overdue.contains("t.due_time >= ?"));
        assertTrue(overdue.contains("mt.occurrence_time = t.due_time"));
    }

    @Test
    void reminderAndMessageCandidatesUseTheirOwnKeys() throws Exception
    {
        Configuration configuration = mapperConfiguration();
        String reminder = sql(configuration, "selectBusinessNotificationMailCandidates",
                scanQuery(MailScanType.BUSINESS_NOTIFICATION, new Date()));
        assertTrue(reminder.contains("n.notification_status = ?"));
        assertTrue(reminder.contains("(n.active_time > ? or (n.active_time = ? and n.notification_id > ?))"));
        assertTrue(reminder.contains("mt.source_id = n.notification_id"));

        String message = sql(configuration, "selectWorkflowMessageMailCandidates", scanQuery(MailScanType.WORKFLOW_MESSAGE, null));
        assertTrue(message.contains("r.notify_time >= ?"));
        assertTrue(message.contains("mt.source_id = r.recipient_id"));
        assertTrue(message.contains("msg.del_flag = '0'"));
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
