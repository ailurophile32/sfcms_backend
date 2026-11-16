package com.liangyu.system.mapper;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;

import java.io.InputStream;
import java.util.List;
import java.util.UUID;
import org.apache.ibatis.builder.xml.XMLMapperBuilder;
import org.apache.ibatis.datasource.unpooled.UnpooledDataSource;
import org.apache.ibatis.mapping.Environment;
import org.apache.ibatis.session.Configuration;
import org.apache.ibatis.session.SqlSessionFactoryBuilder;
import org.apache.ibatis.transaction.jdbc.JdbcTransactionFactory;
import org.junit.jupiter.api.Test;
import com.liangyu.system.domain.SfNuclearQualityPlan;

/**
 * 核电质量计划草稿创建人可见性回归测试。
 *
 * 功能职责：通过真实 Mapper SQL 验证草稿按当前用户名隔离，非草稿保持现有可见性。
 * 输入：包含 Alice、Bob 草稿及一条非草稿的内存数据库。
 * 输出：Alice 只能查询到自己的草稿和非草稿记录。
 * 约束：不为管理员或其他角色提供查看他人草稿的例外。
 */
class SfNuclearQualityPlanDraftVisibilityMapperTest
{
    @Test
    void listOnlyReturnsCurrentUsersDraftAndExistingVisibleNonDrafts() throws Exception
    {
        var dataSource = new UnpooledDataSource("org.h2.Driver",
                "jdbc:h2:mem:nqp_draft_visibility_" + UUID.randomUUID() + ";MODE=MySQL", "sa", "");
        Configuration configuration = new Configuration(
                new Environment("test", new JdbcTransactionFactory(), dataSource));
        String resource = "mapper/system/SfNuclearQualityPlanMapper.xml";
        try (InputStream input = getClass().getClassLoader().getResourceAsStream(resource))
        {
            assertNotNull(input);
            String xml = com.liangyu.system.utils.NuclearRevisionH2Support.adapt(
                    new String(input.readAllBytes(), java.nio.charset.StandardCharsets.UTF_8));
            new XMLMapperBuilder(new java.io.ByteArrayInputStream(xml.getBytes(java.nio.charset.StandardCharsets.UTF_8)),
                    configuration, resource, configuration.getSqlFragments()).parse();
        }

        try (var session = new SqlSessionFactoryBuilder().build(configuration).openSession(true);
                var setup = session.getConnection().createStatement())
        {
            com.liangyu.system.utils.NuclearRevisionH2Support.install(session.getConnection());
            setup.execute("""
                    create table sf_nuclear_quality_plan (
                      plan_id bigint primary key, plan_scope smallint default 0, version_root_id bigint, previous_plan_id bigint,
                      next_plan_id bigint, template_type int, product_type varchar(100),
                      project_name varchar(200), plan_title varchar(200), plan_no varchar(100),
                      subject varchar(200), revision varchar(100), status int, stage int,
                      workflow_instance_id bigint, form_json varchar, attachment_json varchar,
                      del_flag varchar(20), create_by varchar(100), create_user_id bigint, create_time timestamp,
                      update_by varchar(100), update_user_id bigint, update_time timestamp, remark varchar(500))
                    """);
            setup.execute("""
                    create table sf_cnnc_quality_plan_change (
                      change_id bigint primary key, source_plan_id bigint, change_no varchar(100),
                      del_flag varchar(20))
                    """);
            setup.execute("""
                    create table sys_workflow_instance (
                      instance_id bigint primary key, current_node_index int, current_node_type int,
                      current_node_code varchar(100), current_node_name varchar(100),
                      current_assignee_name varchar(100), del_flag varchar(20))
                    """);
            setup.execute("""
                    create table sys_user (
                      user_name varchar(100) primary key, nick_name varchar(100), del_flag varchar(20))
                    """);
            setup.execute("""
                    insert into sf_nuclear_quality_plan
                      (plan_id, template_type, plan_title, status, stage, del_flag, create_by, create_user_id)
                    values
                      (1, 0, 'Alice草稿', 0, 1, '0', 'Alice', 1),
                      (2, 0, 'Bob草稿', 0, 1, '0', 'Bob', 2),
                      (3, 0, '已提交计划', 1, 2, '0', 'Bob', 2)
                    """);

            SfNuclearQualityPlanMapper mapper = session.getMapper(SfNuclearQualityPlanMapper.class);
            setup.execute("insert into sf_nuclear_quality_plan (plan_id, plan_scope, template_type, status, stage, del_flag) values (4, 1, 0, 3, 6, '0')");
            SfNuclearQualityPlan query = new SfNuclearQualityPlan();
            query.getParams().put("currentUserId", 1L);
            assertEquals(List.of(1L, 3L), mapper.selectNuclearQualityPlanList(query).stream()
                    .map(SfNuclearQualityPlan::getPlanId).sorted().toList());
            query.setPlanScope(1);
            assertEquals(List.of(4L), mapper.selectNuclearQualityPlanList(query).stream().map(SfNuclearQualityPlan::getPlanId).toList());
            query.setPlanScope(0);

            query.setStatus(0);
            assertEquals(List.of(1L), mapper.selectNuclearQualityPlanList(query).stream()
                    .map(SfNuclearQualityPlan::getPlanId).toList());

            query.setStatus(null);
            query.getParams().put("currentUserId", 99L);
            assertEquals(List.of(3L), mapper.selectNuclearQualityPlanList(query).stream()
                    .map(SfNuclearQualityPlan::getPlanId).toList());

            // 同一真实列表 SQL：正文 C 必须覆盖错误外层值，搜索和排序也不能继续使用旧字段。
            setup.execute("update sf_nuclear_quality_plan set revision='日期Date',"
                    + "form_json='{\"data\":{\"coverRev\":\"C\",\"qualityPlanRev\":\"日期Date\"}}' where plan_id=1");
            setup.execute("update sf_nuclear_quality_plan set revision='Z',"
                    + "form_json='{\"data\":{\"coverRev\":\"A\"}}' where plan_id=3");
            session.clearCache();
            query.getParams().put("currentUserId", 1L);
            query.setFilter("C");
            assertEquals(List.of("C"), mapper.selectNuclearQualityPlanList(query).stream()
                    .map(SfNuclearQualityPlan::getRevision).toList());
            query.setFilter("日期Date");
            assertEquals(0, mapper.selectNuclearQualityPlanList(query).size());
            query.setFilter(null);
            query.getParams().put("pageOrderBy", com.liangyu.system.utils.SfNuclearQualityPlanOrderBy.resolveListOrderBy("revision", "asc"));
            assertEquals(List.of("A", "C"), mapper.selectNuclearQualityPlanList(query).stream()
                    .map(SfNuclearQualityPlan::getRevision).toList());
        }
    }
}
