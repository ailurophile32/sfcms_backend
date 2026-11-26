package com.liangyu.system.mapper;

import static org.junit.jupiter.api.Assertions.*;

import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.UUID;
import org.apache.ibatis.builder.xml.XMLMapperBuilder;
import org.apache.ibatis.datasource.unpooled.UnpooledDataSource;
import org.apache.ibatis.mapping.Environment;
import org.apache.ibatis.session.Configuration;
import org.apache.ibatis.session.SqlSessionFactoryBuilder;
import org.apache.ibatis.transaction.jdbc.JdbcTransactionFactory;
import org.junit.jupiter.api.Test;

/** 执行铃铛和邮件共用的文案 SQL，保证见证通知不会误显示质量放行附件名称。 */
class WitnessSupplementNoticeContentTest
{
    @Test
    void witnessSupplementUsesItsOwnContentAndQualityReleaseContentIsUnchanged() throws Exception
    {
        var source = new UnpooledDataSource("org.h2.Driver", "jdbc:h2:mem:notice_" + UUID.randomUUID() + ";MODE=PostgreSQL", "sa", "");
        var config = new Configuration(new Environment("test", new JdbcTransactionFactory(), source));
        String resource = "mapper/system/SysWorkflowTaskMapper.xml";
        try (var stream = getClass().getClassLoader().getResourceAsStream(resource))
        { new XMLMapperBuilder(stream, config, resource, config.getSqlFragments()).parse(); }
        String xml = """
                <!DOCTYPE mapper PUBLIC "-//mybatis.org//DTD Mapper 3.0//EN" "https://mybatis.org/dtd/mybatis-3-mapper.dtd">
                <mapper namespace="contentTest"><select id="render" resultType="string">
                select <include refid="com.liangyu.system.mapper.SysWorkflowTaskMapper.taskNoticeContent"/>
                from sys_workflow_task base where base.task_id=#{id}
                </select></mapper>
                """;
        new XMLMapperBuilder(new ByteArrayInputStream(xml.getBytes(StandardCharsets.UTF_8)), config,
                "content-test.xml", config.getSqlFragments()).parse();
        try (var session = new SqlSessionFactoryBuilder().build(config).openSession())
        {
            try (var sql = session.getConnection().createStatement())
            {
                sql.execute("create table sys_workflow_task(task_id bigint, form_key int, record_type int, action_code varchar, "
                        + "business_no varchar, business_id bigint, node_code varchar, node_name varchar, remark varchar, form_name varchar, flow_name varchar)");
                sql.execute("insert into sys_workflow_task values(1,4,2,'attachmentUpload','JZTZ-TEST',1,'NODE_2','客户出席人员安排','','见证通知','见证通知流程')");
                sql.execute("insert into sys_workflow_task values(2,6,2,'attachmentUpload','QMJZ-TEST',2,'APPROVAL_CLOSE','审核关闭','','质量监装放行','放行流程')");
                sql.execute("insert into sys_workflow_task values(3,1,2,'deptHeadNotice','GZLX-TEST',3,'stage1_info','信息录入','关于【J-001】的工作联系单','工作联系单','工作联系单审批流')");
            }
            var params = new java.util.HashMap<String, Object>(Map.of("rcaFormKey", 8, "ccNoticeRecordType", 2,
                    "taskRecordType", 0, "internalWitnessPlanFormKey", 3, "id", 1));
            assertEquals("JZTZ-TEST邀请填写「项目经理意见及附件」", session.selectOne("contentTest.render", params));
            params.put("id", 2);
            assertEquals("QMJZ-TEST邀请上传「放行单附件」", session.selectOne("contentTest.render", params));
            params.put("id", 3);
            assertEquals("工作联系单 GZLX-TEST（关于【J-001】的工作联系单） 已发起，请及时查看", session.selectOne("contentTest.render", params));
        }
    }
}
