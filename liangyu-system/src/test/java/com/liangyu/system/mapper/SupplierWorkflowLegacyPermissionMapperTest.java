package com.liangyu.system.mapper;

import static org.junit.jupiter.api.Assertions.*;
import java.util.UUID;
import org.apache.ibatis.builder.xml.XMLMapperBuilder;
import org.apache.ibatis.datasource.unpooled.UnpooledDataSource;
import org.apache.ibatis.mapping.Environment;
import org.apache.ibatis.session.Configuration;
import org.apache.ibatis.session.SqlSessionFactoryBuilder;
import org.apache.ibatis.transaction.jdbc.JdbcTransactionFactory;
import org.junit.jupiter.api.Test;

class SupplierWorkflowLegacyPermissionMapperTest
{
    @Test void legacyAccessRequiresAnActualSupplierNoticeAndDoesNotPromoteSupplementUsers() throws Exception
    {
        var dataSource = new UnpooledDataSource("org.h2.Driver", "jdbc:h2:mem:legacy_supplier_" + UUID.randomUUID() + ";MODE=PostgreSQL", "sa", "");
        var config = new Configuration(new Environment("test", new JdbcTransactionFactory(), dataSource));
        String resource = "mapper/system/SysWorkflowTaskMapper.xml";
        try (var input = getClass().getClassLoader().getResourceAsStream(resource))
        {
            new XMLMapperBuilder(input, config, resource, config.getSqlFragments()).parse();
        }
        try (var session = new SqlSessionFactoryBuilder().build(config).openSession(true);
                var sql = session.getConnection().createStatement())
        {
            sql.execute("create table sf_witness_notice (notice_id bigint, supplier_plan_id bigint, internal_plan_id bigint, category_type int, del_flag varchar)");
            sql.execute("create table sys_workflow_instance (instance_id bigint, business_id bigint, form_key int, del_flag varchar)");
            sql.execute("create table sys_workflow_task (instance_id bigint, assignee_user_id bigint, record_type int, action_code varchar, del_flag varchar)");
            sql.execute("create table sys_workflow_message (message_id bigint, instance_id bigint, del_flag varchar)");
            sql.execute("create table sys_workflow_message_recipient (message_id bigint, recipient_user_id bigint, del_flag varchar)");
            sql.execute("create table sys_workflow_config (form_key int, status int, manager_user_id bigint, del_flag varchar)");
            sql.execute("insert into sf_witness_notice values (1,null,1,0,'0'),(2,1,null,1,'0'),(3,2,null,1,'3'),(4,null,null,1,'0'),(5,null,1,1,'0')");
            sql.execute("insert into sys_workflow_instance values (11,1,4,'0'),(12,2,4,'0'),(13,3,4,'0'),(14,4,4,'0'),(15,5,4,'0'),(16,2,8,'0')");
            sql.execute("insert into sys_workflow_task values (11,9,0,'submit','0'),(12,10,0,'submit','0'),(12,11,2,'attachmentUpload','0'),(13,12,0,'submit','0'),(16,13,0,'submit','0'),(15,14,0,'submit','0'),(14,15,0,'submit','0')");
            sql.execute("insert into sys_workflow_config values (4,0,16,'0')");
            sql.execute("insert into sys_workflow_message values (1,12,'0'),(2,11,'0')");
            sql.execute("insert into sys_workflow_message_recipient values (1,17,'0'),(2,18,'0')");
            var mapper = session.getMapper(SysWorkflowTaskMapper.class);
            for (long user : new long[] {10, 15, 16, 17}) assertTrue(mapper.existsLegacySupplierStandardParticipant(user), "应保留历史供方身份：" + user);
            for (long user : new long[] {9, 11, 12, 13, 14, 18}) assertFalse(mapper.existsLegacySupplierStandardParticipant(user), "不能扩展为普通供方查看者：" + user);
        }
    }
}
