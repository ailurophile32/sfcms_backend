package com.liangyu.system.mapper;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;

import com.liangyu.system.enums.BusinessFormKey;
import com.liangyu.system.enums.WorkflowTaskRecordType;
import com.liangyu.system.enums.WorkflowTaskStatus;
import java.sql.Timestamp;
import java.time.LocalDateTime;
import java.util.Set;
import java.util.UUID;
import org.apache.ibatis.builder.xml.XMLMapperBuilder;
import org.apache.ibatis.datasource.unpooled.UnpooledDataSource;
import org.apache.ibatis.mapping.Environment;
import org.apache.ibatis.session.Configuration;
import org.apache.ibatis.session.SqlSessionFactoryBuilder;
import org.apache.ibatis.transaction.jdbc.JdbcTransactionFactory;
import org.junit.jupiter.api.Test;

/** 执行真实批量已读 SQL，验证普通通知与流程、协作待办及用户身份的隔离。 */
public class SysWorkflowTaskReadMapperTest
{
    /** 为内存数据库提供生产 SQL 使用的 PostgreSQL 时钟函数。 */
    public static Timestamp clockTimestamp()
    {
        return Timestamp.valueOf(LocalDateTime.now());
    }

    @Test
    void readAllOnlyChangesOwnActiveOrdinaryNotices() throws Exception
    {
        var dataSource = new UnpooledDataSource("org.h2.Driver",
                "jdbc:h2:mem:task_read_" + UUID.randomUUID() + ";MODE=PostgreSQL", "sa", "");
        var config = new Configuration(new Environment("test", new JdbcTransactionFactory(), dataSource));
        config.setMapUnderscoreToCamelCase(false);
        String resource = "mapper/system/SysWorkflowTaskMapper.xml";
        try (var input = getClass().getClassLoader().getResourceAsStream(resource))
        {
            new XMLMapperBuilder(input, config, resource, config.getSqlFragments()).parse();
        }
        try (var session = new SqlSessionFactoryBuilder().build(config).openSession())
        {
            try (var sql = session.getConnection().createStatement())
            {
                sql.execute("CREATE ALIAS clock_timestamp FOR 'com.liangyu.system.mapper.SysWorkflowTaskReadMapperTest.clockTimestamp'");
                sql.execute("""
                        create table sys_workflow_task (
                            task_id bigint primary key, assignee_user_id bigint, record_type int,
                            form_key int, action_code varchar(50), task_status int default 0,
                            read_status int default 0, read_time timestamp, update_time timestamp,
                            notify_status int default 1, notice_enabled int default 1,
                            del_flag varchar(20) default '0')
                        """);
                // 相同接收人混合普通抄送、下达通知和各类实际待办，避免只测普通流程任务。
                sql.execute("""
                        insert into sys_workflow_task (task_id,assignee_user_id,record_type,form_key,action_code)
                        values (1,100,2,1,'cc'), (2,100,2,3,'cc'), (3,100,2,5,'issueNotice'),
                               (4,100,0,1,null), (5,100,2,3,'analysisFill'), (6,100,2,3,'measureFill'),
                               (7,100,2,6,'attachmentUpload'), (8,100,2,4,'attachmentUpload'),
                               (9,200,2,1,'cc'), (10,100,2,1,'cc'), (11,100,2,1,'cc'),
                               (12,100,2,1,'cc'), (13,100,2,1,'cc'), (14,100,2,1,null),
                               (15,100,2,1,'cc'), (16,100,2,3,'attachmentUpload')
                        """);
                sql.execute("update sys_workflow_task set task_status=1 where task_id=10");
                sql.execute("update sys_workflow_task set del_flag='11' where task_id=11");
                sql.execute("update sys_workflow_task set notify_status=0 where task_id=12");
                sql.execute("update sys_workflow_task set notice_enabled=0 where task_id=13");
                sql.execute("update sys_workflow_task set read_status=1 where task_id=15");
            }
            var mapper = session.getMapper(SysWorkflowTaskMapper.class);
            assertEquals(4, mapper.markAllWorkflowTasksRead(100L, WorkflowTaskStatus.PENDING.getCode(), 1,
                    WorkflowTaskRecordType.CC_NOTICE.getCode(), BusinessFormKey.RCA.code()));
            Set<Long> changedIds = Set.of(1L, 2L, 3L, 14L);
            try (var sql = session.getConnection().createStatement();
                 var rows = sql.executeQuery("select * from sys_workflow_task order by task_id"))
            {
                int count = 0;
                while (rows.next())
                {
                    count++;
                    long id = rows.getLong("task_id");
                    boolean changed = changedIds.contains(id);
                    assertEquals(changed || id == 15 ? 1 : 0, rows.getInt("read_status"), "阅读状态 taskId=" + id);
                    assertEquals(id == 10 ? 1 : 0, rows.getInt("task_status"), "办理状态 taskId=" + id);
                    if (changed)
                    {
                        assertNotNull(rows.getTimestamp("read_time"));
                        assertNotNull(rows.getTimestamp("update_time"));
                    }
                    else
                    {
                        assertNull(rows.getTimestamp("read_time"), "未命中的记录不能留下已读时间 taskId=" + id);
                        assertNull(rows.getTimestamp("update_time"));
                    }
                }
                assertEquals(16, count);
            }
            assertEquals(0, mapper.markAllWorkflowTasksRead(100L, WorkflowTaskStatus.PENDING.getCode(), 1,
                    WorkflowTaskRecordType.CC_NOTICE.getCode(), BusinessFormKey.RCA.code()));
        }
    }
}
