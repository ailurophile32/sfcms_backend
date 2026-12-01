package com.liangyu.system.mapper;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.mockito.Mockito.mock;

import java.io.InputStream;
import java.sql.PreparedStatement;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;
import org.apache.ibatis.builder.xml.XMLMapperBuilder;
import org.apache.ibatis.scripting.defaults.DefaultParameterHandler;
import org.apache.ibatis.reflection.ParamNameResolver;
import org.apache.ibatis.session.Configuration;
import org.apache.ibatis.datasource.unpooled.UnpooledDataSource;
import org.apache.ibatis.mapping.Environment;
import org.apache.ibatis.session.SqlSessionFactoryBuilder;
import org.apache.ibatis.transaction.jdbc.JdbcTransactionFactory;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.provider.CsvSource;
import org.mockito.Answers;
import org.springframework.test.util.ReflectionTestUtils;
import com.liangyu.common.exception.ServiceException;
import com.liangyu.system.domain.SfWorkContact;
import com.liangyu.system.domain.SfInternalWitnessPlan;
import com.liangyu.system.service.impl.SfWorkContactServiceImpl;

/**
 * 工作联系单可见性参数回归测试。
 * 输入详情或历史查询及用户身份，验证服务实际传参能够解析并绑定完整 Mapper XML。
 * 不连接数据库；模拟不可见结果，确认参数绑定完成后仍执行原有权限拦截。
 */
class SfWorkContactVisibilityMapperTest
{
    /** 上传展示、筛选和搜索共用真实 SQL；关闭后立即回显，软删除和终止不能误判关闭。 */
    @Test
    void dqtDisplayStatusTracksLinkedWorkflowWithoutChangingStoredResolution() throws Exception
    {
        var dataSource = new UnpooledDataSource("org.h2.Driver",
                "jdbc:h2:mem:dqt_" + UUID.randomUUID() + ";MODE=PostgreSQL", "sa", "");
        Configuration config = new Configuration(new Environment("test", new JdbcTransactionFactory(), dataSource));
        String resource = "mapper/system/SfDqtUploadRecordMapper.xml";
        try (InputStream input = getClass().getClassLoader().getResourceAsStream(resource))
        {
            new XMLMapperBuilder(input, config, resource, config.getSqlFragments()).parse();
        }
        try (var session = new SqlSessionFactoryBuilder().build(config).openSession();
                var sql = session.getConnection().createStatement())
        {
            sql.execute("""
                    create table sf_dqt_upload_record (
                        upload_id bigint primary key, external_supervisor_name varchar(100),
                        source_project_name varchar(200), problem_description varchar(100),
                        main_document_json varchar(100), process_status int, uploader_user_id bigint,
                        uploader_name varchar(100), revision int, del_flag varchar(20), remark varchar(100),
                        ignore_reason varchar(100), create_by varchar(100), create_time timestamp,
                        update_by varchar(100), update_time timestamp)
                    """);
            sql.execute("create table sf_work_contact (contact_id bigint primary key, contact_no varchar(50), del_flag varchar(20))");
            sql.execute("create table sf_work_contact_dqt_source (upload_id bigint, contact_id bigint, del_flag varchar(20))");
            sql.execute("create table sys_workflow_instance (business_id bigint, form_key int, instance_status int, del_flag varchar(20))");
            sql.execute("""
                    insert into sf_dqt_upload_record (upload_id, process_status, del_flag) values
                    (1,0,'0'),(2,1,'0'),(3,2,'0'),(4,3,'0'),(5,1,'0'),(6,2,'0'),
                    (7,1,'0'),(8,1,'0'),(9,1,'0'),(10,1,'0'),(11,0,'11')
                    """);
            for (int id = 2; id <= 10; id++)
            {
                sql.execute("insert into sf_work_contact values (" + id + ", 'C-" + id + "', '" + (id == 9 ? "9" : "0") + "')");
                sql.execute("insert into sf_work_contact_dqt_source values (" + id + "," + id + ", '" + (id == 8 ? "8" : "0") + "')");
            }
            sql.execute("""
                    insert into sys_workflow_instance values
                    (3,1,0,'0'),(5,1,1,'0'),(6,1,1,'0'),(7,1,3,'0'),
                    (8,1,1,'0'),(9,1,1,'0'),(10,1,1,'10'),(2,2,1,'0')
                    """);
            var mapper = session.getMapper(SfDqtUploadRecordMapper.class);
            var query = new com.liangyu.system.domain.SfDqtUploadRecord();
            var rows = mapper.selectUploadRecordList(query);
            assertEquals(10, rows.size());
            assertEquals(List.of(1,1,1,1,4,4,3,1,1,0), rows.stream()
                    .map(com.liangyu.system.domain.SfDqtUploadRecord::getDisplayStatus).toList());
            assertEquals(2, mapper.selectUploadRecordById(6L).getProcessStatus());
            query.setDisplayStatus(1);
            assertEquals(List.of(10L,9L,8L,7L,3L,2L), mapper.selectUploadRecordList(query).stream()
                    .map(com.liangyu.system.domain.SfDqtUploadRecord::getUploadId).toList());
            query.setDisplayStatus(4);
            assertEquals(List.of(6L,5L), mapper.selectUploadRecordList(query).stream()
                    .map(com.liangyu.system.domain.SfDqtUploadRecord::getUploadId).toList());
            query.setDisplayStatus(null);
            query.setFilter("已关闭");
            query.getParams().put("filterDisplayStatusCodes",
                    com.liangyu.system.enums.SfDqtUploadDisplayStatus.matchingCodes(query.getFilter()));
            assertEquals(2, mapper.selectUploadRecordList(query).size());
            assertEquals(List.of("待处理", "已接收", "已关闭", "确认无需转开"),
                    com.liangyu.system.enums.SfDqtUploadDisplayStatus.options().stream().map(option -> option.label()).toList());
            sql.execute("update sys_workflow_instance set instance_status = 1 where business_id = 3");
            session.clearCache();
            assertEquals(4, mapper.selectUploadRecordById(3L).getDisplayStatus());
            sql.execute("update sys_workflow_instance set instance_status = 4 where business_id = 3");
            session.clearCache();
            assertEquals(1, mapper.selectUploadRecordById(3L).getDisplayStatus());
        }
    }

    /** 在真实 Mapper SQL 上验证工号边界，已选ID和搜索 OR 条件不得绕过精确匹配或逻辑删除。 */
    @Test
    void internalPlanOptionsKeepExactJobBoundaryAcrossSearchPagingAndSelectedIds() throws Exception
    {
        var dataSource = new UnpooledDataSource("org.h2.Driver",
                "jdbc:h2:mem:workcontact_plans_" + UUID.randomUUID() + ";MODE=PostgreSQL", "sa", "");
        Configuration configuration = new Configuration(new Environment("test", new JdbcTransactionFactory(), dataSource));
        configuration.setMapUnderscoreToCamelCase(true);
        String resource = "mapper/system/SfWorkContactMapper.xml";
        try (InputStream input = getClass().getClassLoader().getResourceAsStream(resource))
        {
            new XMLMapperBuilder(input, configuration, resource, configuration.getSqlFragments()).parse();
        }
        try (var session = new SqlSessionFactoryBuilder().build(configuration).openSession(true);
                var setup = session.getConnection().createStatement())
        {
            setup.execute("""
                    create table sf_internal_witness_plan (
                      plan_id bigint primary key, job_no varchar(100), project_name varchar(200),
                      component_name varchar(200), plan_process_name varchar(100), plan_process_value varchar(100),
                      witness_point_name varchar(100), witness_point_value varchar(100),
                      plan_status int, del_flag varchar(20))
                    """);
            setup.execute("""
                    insert into sf_internal_witness_plan
                      (plan_id, job_no, project_name, component_name, plan_status, del_flag) values
                      (16, 'J-001', '项目A', '部件A', 0, '0'),
                      (17, 'J-001', '项目A', '部件B', 1, '0'),
                      (18, 'J-001', '项目A', '部件A', 5, '0'),
                      (19, 'J-001', '项目A', '部件A', 0, '19'),
                      (20, 'J-0010', '相似工号', '部件A', 0, '0'),
                      (21, 'J-002', '其他工号', '部件A', 0, '0')
                    """);
            var mapper = session.getMapper(SfWorkContactMapper.class);
            assertEquals(List.of(18L, 17L), mapper.selectInternalPlanOptionPage("J-001", null, null, 0, 2)
                    .stream().map(SfInternalWitnessPlan::getPlanId).toList());
            assertEquals(List.of(16L), mapper.selectInternalPlanOptionPage("J-001", null, null, 2, 2)
                    .stream().map(SfInternalWitnessPlan::getPlanId).toList());
            assertEquals(List.of(18L, 16L), mapper.selectInternalPlanOptionPage("J-001", "部件A", null, 0, 20)
                    .stream().map(SfInternalWitnessPlan::getPlanId).toList());
            // 同工号已选项可以突破关键词补回；其他工号或已删除项均不能补回。
            assertEquals(List.of(17L), mapper.selectInternalPlanOptionPage("J-001", "无匹配词", 17L, 0, 20)
                    .stream().map(SfInternalWitnessPlan::getPlanId).toList());
            for (Long invalidSelectedId : List.of(19L, 20L, 21L))
            {
                assertTrue(mapper.selectInternalPlanOptionPage("J-001", "无匹配词", invalidSelectedId, 0, 20).isEmpty());
            }
            assertTrue(mapper.selectInternalPlanOptionPage("J-003", null, 16L, 0, 20).isEmpty());
            assertTrue(mapper.selectInternalPlanOptionPage(null, null, 16L, 0, 20).isEmpty());
        }
    }

    /** 直接执行列表及详情鉴权 SQL，覆盖两个范围的创建人、管理员、流程参与人与无关用户。 */
    @ParameterizedTest
    @CsvSource({
            "0, creator, 10, true", "1, creator, 10, true",
            "0, admin, 1, true", "1, admin, 1, true",
            "0, handler, 20, true", "1, handler, 20, true",
            "0, notified, 30, false", "1, notified, 30, false",
            "0, collaborator, 40, true", "1, collaborator, 40, true",
            "0, unrelated, 50, false", "1, unrelated, 50, false"
    })
    void queriesBothScopesWithoutBypassingRowPermissions(int scope, String username, Long userId, boolean visible)
            throws Exception
    {
        var dataSource = new UnpooledDataSource("org.h2.Driver",
                "jdbc:h2:mem:workcontact_" + UUID.randomUUID() + ";MODE=MySQL", "sa", "");
        Configuration configuration = new Configuration(new Environment("test", new JdbcTransactionFactory(), dataSource));
        configuration.setMapUnderscoreToCamelCase(true);
        String resource = "mapper/system/SfWorkContactMapper.xml";
        try (InputStream input = getClass().getClassLoader().getResourceAsStream(resource))
        {
            new XMLMapperBuilder(input, configuration, resource, configuration.getSqlFragments()).parse();
        }
        try (var session = new SqlSessionFactoryBuilder().build(configuration).openSession(true);
                var setup = session.getConnection().createStatement())
        {
            setup.execute("""
                    create table sf_work_contact (
                      contact_id bigint primary key, contact_no varchar(100), contact_scope int,
                      job_no varchar(100), project_name varchar(200), internal_plan_id bigint, subject varchar(255),
                      problem_category int, business_reply_attachment_json varchar(200),
                      involved_dept_json varchar(200),
                      involved_dept_head_json varchar(500),
                      supervision_opinion varchar(500), feedback_attachment_json varchar(200),
                      del_flag varchar(20), revision int, create_by varchar(100), create_user_id bigint, create_time timestamp,
                      update_by varchar(100), update_user_id bigint, update_time timestamp, remark varchar(500))
                    """);
            setup.execute("""
                    create table sys_workflow_instance (
                      instance_id bigint primary key, form_key int, business_id bigint, del_flag varchar(20),
                      current_node_index int, current_node_code varchar(100), current_node_type int, current_node_name varchar(100),
                      current_assignee_name varchar(100), instance_status int, current_node_round int,
                      create_time timestamp)
                    """);
            setup.execute("""
                    create table sys_workflow_task (
                      instance_id bigint, assignee_user_id bigint, record_type int, task_status int,
                      node_round int, del_flag varchar(20))
                    """);
            // 统计计数按工号关联监造协议台账判定产品分类；空表即全部计为未匹配。
            setup.execute("""
                    create table sf_supervision_agreement (
                      agreement_id bigint primary key, factory_job_no_capacity varchar(100), is_nuclear int,
                      project_name varchar(200), del_flag varchar(20))
                    """);
            try (var insert = session.getConnection().prepareStatement("""
                    insert into sf_work_contact (contact_id, contact_no, contact_scope, create_by, create_user_id, del_flag)
                    values (28, 'GZLX-28', ?, 'creator', 10, '0'), (29, 'GZLX-29', ?, 'creator', 10, '29')
                    """))
            {
                insert.setInt(1, scope);
                insert.setInt(2, scope);
                insert.executeUpdate();
            }
            // 草稿阶段即验证保存后的读取入口；此时尚未生成任何流程实例。
            SfWorkContactMapper mapper = session.getMapper(SfWorkContactMapper.class);
            Map<String, Object> visibility = Map.of("visibleWorkflowRecordTypes", List.of(0, 2));
            if ("creator".equals(username))
            {
                assertEquals(1, mapper.countVisibleWorkContact(28L, username, userId, false, visibility));
            }
            setup.execute("""
                    insert into sys_workflow_instance (instance_id, form_key, business_id, del_flag,
                      current_node_index, current_node_round, instance_status) values (88, 1, 28, '0', 1, 1, 0)
                    """);
            setup.execute("""
                    insert into sys_workflow_task values (88, 20, 0, 0, 1, '0'),
                      (88, 30, 1, 0, 1, '0'), (88, 40, 2, 0, 1, '0')
                    """);
            boolean admin = userId == 1L;
            assertEquals(visible ? 1 : 0,
                    mapper.countVisibleWorkContact(28L, username, userId, admin, visibility));
            assertEquals(0, mapper.countVisibleWorkContact(29L, username, userId, admin, visibility));
            SfWorkContactServiceImpl service = new SfWorkContactServiceImpl();
            ReflectionTestUtils.setField(service, "workContactMapper", mapper);
            // 列表会补充流程权限；本测试聚焦SQL可见性，补齐该协作者以执行真实列表与统计查询。
            ReflectionTestUtils.setField(service, "workflowInstanceService",
                    mock(com.liangyu.system.service.ISysWorkflowInstanceService.class));
            List<SfWorkContact> rows = service.selectWorkContactList(new SfWorkContact(), username, userId);
            assertEquals(visible ? List.of(28L) : List.of(), rows.stream().map(SfWorkContact::getContactId).toList());
            if (visible)
            {
                assertEquals(scope, rows.getFirst().getContactScope());
            }
            SfWorkContact subjectQuery = new SfWorkContact();
            subjectQuery.setContactScope(scope);
            assertEquals(visible ? 1 : 0, service.selectWorkContactList(subjectQuery, username, userId).size());
            subjectQuery.setContactScope(1 - scope);
            assertTrue(service.selectWorkContactList(subjectQuery, username, userId).isEmpty());
            subjectQuery.setContactScope(2);
            assertTrue(service.selectWorkContactList(subjectQuery, username, userId).isEmpty());

            // 统计按流程发起时间归月，计数与台账可见范围一致。
            setup.execute("update sys_workflow_instance set create_time = timestamp '2026-09-30 18:00:00' where instance_id = 88");
            session.clearCache();
            var counts = service.selectSubmitCounts(2026, username, userId);
            assertEquals(visible ? 1 : 0, counts.size());
            if (visible)
            {
                assertEquals(scope, counts.getFirst().getScope());
                assertEquals(10, counts.getFirst().getMonth());
                assertEquals(1, counts.getFirst().getTotal());
            }
            assertTrue(service.selectSubmitCounts(2025, username, userId).isEmpty());
            SfWorkContact submitted = new SfWorkContact();
            submitted.setBeginSubmitDate(java.sql.Date.valueOf("2026-09-01"));
            submitted.setEndSubmitDate(java.sql.Date.valueOf("2026-09-30"));
            assertEquals(visible ? 1 : 0, service.selectWorkContactList(submitted, username, userId).size());
            submitted.setBeginSubmitDate(java.sql.Date.valueOf("2026-10-01"));
            submitted.setEndSubmitDate(java.sql.Date.valueOf("2026-10-31"));
            assertTrue(service.selectWorkContactList(submitted, username, userId).isEmpty());

            // 复用真实统计SQL验证25日末尾仍在本月、26日零点归下月，含跨年与闰年。
            String[][] boundaries = {
                    { "2025-12-25 23:59:59.999999", "2025", "12" },
                    { "2025-12-26 00:00:00", "2026", "1" },
                    { "2026-01-25 23:59:59.999999", "2026", "1" },
                    { "2026-01-26 00:00:00", "2026", "2" },
                    { "2024-02-29 12:00:00", "2024", "3" },
                    { "2026-12-25 23:59:59.999999", "2026", "12" },
                    { "2026-12-26 00:00:00", "2027", "1" }
            };
            for (String[] boundary : boundaries)
            {
                setup.execute("update sys_workflow_instance set create_time = timestamp '" + boundary[0]
                        + "' where instance_id = 88");
                session.clearCache();
                int year = Integer.parseInt(boundary[1]);
                var scoped = service.selectSubmitCounts(year, username, userId);
                assertEquals(visible ? 1 : 0, scoped.size());
                if (visible) assertEquals(Integer.parseInt(boundary[2]), scoped.getFirst().getMonth());
                var reportCounts = service.selectReportSubmitCounts(year);
                assertEquals(1, reportCounts.size());
                assertEquals(Integer.parseInt(boundary[2]), reportCounts.getFirst().getMonth());
                assertTrue(service.selectReportSubmitCounts(year - 1).isEmpty());
                assertTrue(service.selectReportSubmitCounts(year + 1).isEmpty());

                submitted.setBeginSubmitDate(java.sql.Date.valueOf(
                        com.liangyu.system.utils.SfStatisticsPeriod.begin(year, Integer.parseInt(boundary[2]))));
                submitted.setEndSubmitDate(java.sql.Date.valueOf(
                        com.liangyu.system.utils.SfStatisticsPeriod.end(year, Integer.parseInt(boundary[2]))));
                assertEquals(visible ? 1 : 0, service.selectWorkContactList(submitted, username, userId).size());
            }
        }
    }

    @Test
    void supplierCandidatesBindScopeSpecificSqlIncludingCompletedPlans() throws Exception
    {
        Configuration configuration = new Configuration();
        String resource = "mapper/system/SfWorkContactMapper.xml";
        try (InputStream input = getClass().getClassLoader().getResourceAsStream(resource))
        {
            new XMLMapperBuilder(input, configuration, resource, configuration.getSqlFragments()).parse();
        }
        var statement = configuration.getMappedStatement(
                SfWorkContactMapper.class.getName() + ".selectSupplierProjectOptionPage");
        Map<String, Object> parameters = Map.of("filter", "S-001", "selectedValue", "S-001::项目",
                "offset", 20L, "pageSize", 20);
        var sql = statement.getBoundSql(parameters);
        assertTrue(sql.getSql().contains("sf_supplier_witness_plan"));
        assertFalse(sql.getSql().contains("sf_internal_witness_plan"));
        assertFalse(sql.getSql().contains("plan_status"));
        new DefaultParameterHandler(statement, parameters, sql).setParameters(mock(PreparedStatement.class));
    }

    @Test
    void feedbackReceiptLookupKeepsDeletionStateWithoutUploaderRestriction() throws Exception
    {
        Configuration configuration = new Configuration();
        String resource = "mapper/system/SfWorkContactAttachmentReceiptMapper.xml";
        try (InputStream input = getClass().getClassLoader().getResourceAsStream(resource))
        {
            new XMLMapperBuilder(input, configuration, resource, configuration.getSqlFragments()).parse();
        }
        var statement = configuration.getMappedStatement(
                SfWorkContactAttachmentReceiptMapper.class.getName() + ".selectReceiptByFileName");
        Map<String, Object> parameters = Map.of("fileName", "/profile/upload/shared.txt");
        var sql = statement.getBoundSql(parameters);
        String where = sql.getSql().substring(sql.getSql().indexOf("where"));
        assertFalse(where.contains("uploader_user_id"));
        assertFalse(where.contains("del_flag"));
        new DefaultParameterHandler(statement, parameters, sql).setParameters(mock(PreparedStatement.class));
    }

    @ParameterizedTest
    @CsvSource({"false, 1", "false, 10", "true, 1", "true, 10"})
    void bindsVisibilityParametersBeforeRejectingInvisibleContact(boolean history, Long userId) throws Exception
    {
        Configuration configuration = new Configuration();
        String resource = "mapper/system/SfWorkContactMapper.xml";
        try (InputStream input = getClass().getClassLoader().getResourceAsStream(resource))
        {
            assertNotNull(input);
            new XMLMapperBuilder(input, configuration, resource, configuration.getSqlFragments()).parse();
        }
        AtomicInteger visibilityQueries = new AtomicInteger();
        SfWorkContact contact = new SfWorkContact();
        contact.setContactId(8L);
        SfWorkContactMapper mapper = mock(SfWorkContactMapper.class, invocation -> {
            if ("selectWorkContactById".equals(invocation.getMethod().getName()))
            {
                return contact;
            }
            if ("countVisibleWorkContact".equals(invocation.getMethod().getName()))
            {
                Object parameters = new ParamNameResolver(configuration, invocation.getMethod())
                        .getNamedParams(invocation.getArguments());
                var statement = configuration.getMappedStatement(
                        SfWorkContactMapper.class.getName() + ".countVisibleWorkContact");
                var boundSql = statement.getBoundSql(parameters);
                List<Object> recordTypes = boundSql.getParameterMappings().stream()
                        .filter(mapping -> mapping.getProperty().startsWith("__frch_recordType_"))
                        .map(mapping -> boundSql.getAdditionalParameter(mapping.getProperty())).toList();
                assertEquals(List.of(0, 2), recordTypes);
                new DefaultParameterHandler(statement, parameters, boundSql)
                        .setParameters(mock(PreparedStatement.class));
                visibilityQueries.incrementAndGet();
                return 0;
            }
            return Answers.RETURNS_DEFAULTS.answer(invocation);
        });
        SfWorkContactServiceImpl service = new SfWorkContactServiceImpl();
        ReflectionTestUtils.setField(service, "workContactMapper", mapper);

        ServiceException error = assertThrows(ServiceException.class, () -> {
            if (history)
            {
                service.selectWorkflowHistory(8L, "reader", userId);
            }
            else
            {
                service.selectWorkContactById(8L, "reader", userId);
            }
        });

        assertEquals("无权查看该工作联系单", error.getMessage());
        assertEquals(1, visibilityQueries.get());
    }
}
