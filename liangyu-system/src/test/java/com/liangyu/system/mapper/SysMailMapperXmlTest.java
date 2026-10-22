package com.liangyu.system.mapper;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.liangyu.system.domain.SysMailTask;
import com.liangyu.system.domain.SysMailTemplate;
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

    private Configuration mapperConfiguration() throws Exception
    {
        String resource = "mapper/system/SysMailMapper.xml";
        Configuration configuration = new Configuration();
        try (InputStream input = getClass().getClassLoader().getResourceAsStream(resource))
        {
            assertNotNull(input);
            new XMLMapperBuilder(input, configuration, resource, configuration.getSqlFragments()).parse();
        }
        return configuration;
    }

    private String sql(Configuration configuration, String statementId, Object parameter)
    {
        MappedStatement statement = configuration.getMappedStatement(PREFIX + statementId);
        return statement.getBoundSql(parameter).getSql().replaceAll("\\s+", " ").trim();
    }
}
