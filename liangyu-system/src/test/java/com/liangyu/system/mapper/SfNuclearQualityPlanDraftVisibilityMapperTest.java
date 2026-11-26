package com.liangyu.system.mapper;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;

import java.io.ByteArrayInputStream;
import java.io.InputStream;
import java.util.List;
import java.util.UUID;
import com.github.pagehelper.PageHelper;
import com.github.pagehelper.PageInterceptor;
import org.apache.ibatis.builder.xml.XMLMapperBuilder;
import org.apache.ibatis.datasource.unpooled.UnpooledDataSource;
import org.apache.ibatis.mapping.Environment;
import org.apache.ibatis.session.Configuration;
import org.apache.ibatis.session.SqlSession;
import org.apache.ibatis.session.SqlSessionFactoryBuilder;
import org.apache.ibatis.transaction.jdbc.JdbcTransactionFactory;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.apache.poi.ss.usermodel.WorkbookFactory;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.util.ReflectionTestUtils;
import com.liangyu.common.exception.ServiceException;
import com.liangyu.system.domain.SfNuclearQualityPlan;
import com.liangyu.system.domain.vo.CurrentViewExportScope;
import com.liangyu.system.domain.vo.ExportViewColumn;
import com.liangyu.system.domain.vo.ExportViewSnapshot;
import com.liangyu.system.domain.vo.SfNuclearQualityPlanCurrentViewExportRequest;
import com.liangyu.system.service.ISysTableColumnPreferenceService;
import com.liangyu.system.service.ISysWorkflowInstanceService;
import com.liangyu.system.service.impl.CurrentViewExportColumnTitleResolver;
import com.liangyu.system.service.impl.SfNuclearQualityPlanServiceImpl;

/**
 * 核电质量计划草稿及版本可见性回归测试。
 *
 * 功能职责：通过真实 Mapper SQL 验证草稿隔离和每系列最新可见版本，并核对分页与导出。
 * 输入：包含不同创建人、模板、状态和版本链的内存数据库。
 * 输出：创建人看到升版草稿，其他人看到最近非草稿版本；筛选不得翻出更老版本。
 * 约束：不为管理员或其他角色提供查看他人草稿的例外。
 */
class SfNuclearQualityPlanDraftVisibilityMapperTest
{
    private SqlSession session;
    private SfNuclearQualityPlanMapper mapper;

    @BeforeEach
    void setUp() throws Exception
    {
        var dataSource = new UnpooledDataSource("org.h2.Driver",
                "jdbc:h2:mem:nqp_draft_visibility_" + UUID.randomUUID() + ";MODE=MySQL", "sa", "");
        Configuration configuration = new Configuration(
                new Environment("test", new JdbcTransactionFactory(), dataSource));
        configuration.addInterceptor(new PageInterceptor());
        String resource = "mapper/system/SfNuclearQualityPlanMapper.xml";
        try (InputStream input = getClass().getClassLoader().getResourceAsStream(resource))
        {
            assertNotNull(input);
            String xml = com.liangyu.system.utils.NuclearRevisionH2Support.adapt(
                    new String(input.readAllBytes(), java.nio.charset.StandardCharsets.UTF_8))
                    .replace("(clock_timestamp() at time zone 'Asia/Shanghai')", "CURRENT_TIMESTAMP")
                    .replace("(date_trunc('second',clock_timestamp())::timestamp)", "CURRENT_TIMESTAMP");
            new XMLMapperBuilder(new java.io.ByteArrayInputStream(xml.getBytes(java.nio.charset.StandardCharsets.UTF_8)),
                    configuration, resource, configuration.getSqlFragments()).parse();
        }

        session = new SqlSessionFactoryBuilder().build(configuration).openSession(true);
        mapper = session.getMapper(SfNuclearQualityPlanMapper.class);
        try (var setup = session.getConnection().createStatement())
        {
            com.liangyu.system.utils.NuclearRevisionH2Support.install(session.getConnection());
            setup.execute("""
                    create table sf_nuclear_quality_plan (
                      plan_id bigint primary key, plan_scope smallint default 0, version_root_id bigint, previous_plan_id bigint,
                      next_plan_id bigint, template_type int, product_type varchar(100),
                      project_name varchar(200), plan_title varchar(200), plan_no varchar(100),
                      subject varchar(200), revision varchar(100), completion_mode smallint default 0, manual_completed_by bigint, manual_completed_name varchar(100), manual_completed_at timestamp, status int, stage int,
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

        }
    }

    @AfterEach
    void tearDown()
    {
        PageHelper.clearPage();
        if (session != null) session.close();
    }

    @Test
    void listOnlyReturnsCurrentUsersDraftAndExistingVisibleNonDrafts() throws Exception
    {
        try (var setup = session.getConnection().createStatement())
        {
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

    @ParameterizedTest
    @ValueSource(ints = {0, 1})
    void latestVisibleVersionChangesWithOwnerAndWorkflowState(int templateType) throws Exception
    {
        insertVersionChain(templateType);
        SfNuclearQualityPlan alice = seriesQuery(1L);
        SfNuclearQualityPlan bob = seriesQuery(2L);
        assertEquals(List.of(11L), ids(alice));
        assertEquals(List.of(10L), ids(bob));
        SfNuclearQualityPlan old = mapper.selectNuclearQualityPlanList(bob).getFirst();
        assertEquals("A", old.getRevision());
        assertEquals("旧计划", old.getPlanTitle());
        assertEquals("已完成", old.getDisplayStatusLabel());
        assertTrue(old.getHistorical());
        assertFalse(old.getCanUpgrade());
        assertEquals(10L, mapper.selectNuclearQualityPlanById(old.getPlanId()).getPlanId());
        assertEquals(List.of(10L), mapper.selectVersionHistory(old.getPlanId()).stream()
                .map(SfNuclearQualityPlan::getPlanId).toList());

        // 不按角色放行；创建人使用管理员常见 ID 1，其他账号仍只能见 A。
        assertEquals(List.of(10L), ids(seriesQuery(99L)));
        SfNuclearQualityPlan legacy = seriesQuery(null);
        legacy.getParams().put("currentUsername", "Alice");
        assertEquals(List.of(11L), ids(legacy));
        legacy.getParams().put("currentUsername", "Bob");
        assertEquals(List.of(10L), ids(legacy));

        execute("insert into sys_workflow_instance(instance_id,current_node_index,del_flag) values (101,1,'0')");
        execute("update sf_nuclear_quality_plan set status=1,stage=2,workflow_instance_id=101 where plan_id=11");
        assertEquals(List.of(11L), ids(alice));
        assertEquals(List.of(11L), ids(bob));
        execute("update sf_nuclear_quality_plan set status=2 where plan_id=11");
        assertEquals(List.of(11L), ids(bob));

        // 退回首节点虽然显示“待重新分发”，仍沿用 status=0 的草稿隔离。
        execute("update sys_workflow_instance set current_node_index=0 where instance_id=101");
        execute("update sf_nuclear_quality_plan set status=0,stage=1 where plan_id=11");
        assertEquals("待重新分发", mapper.selectNuclearQualityPlanById(11L).getDisplayStatusLabel());
        assertEquals(List.of(11L), ids(alice));
        assertEquals(List.of(10L), ids(bob));

        // B 完成后由 Bob 升出 C：最新草稿随其创建人变化，不绑定首版创建人。
        execute("update sf_nuclear_quality_plan set status=3,next_plan_id=12 where plan_id=11");
        execute("insert into sf_nuclear_quality_plan(plan_id,plan_scope,version_root_id,previous_plan_id,"
                + "template_type,plan_title,revision,status,stage,del_flag,create_by,create_user_id) values "
                + "(12,0,10,11," + templateType + ",'第三版','C',0,1,'0','Bob',2)");
        assertEquals(List.of(11L), ids(alice));
        assertEquals(List.of(12L), ids(bob));
        assertEquals(List.of(11L), ids(seriesQuery(99L)));
        execute("update sf_nuclear_quality_plan set status=3 where plan_id=12");
        assertEquals(List.of(12L), ids(alice));
        assertEquals(List.of(12L), ids(bob));
    }

    @Test
    void filtersCountAndPaginationUseChosenVersionInsteadOfFallingBackAgain() throws Exception
    {
        insertVersionChain(0);
        SfNuclearQualityPlan alice = seriesQuery(1L);
        SfNuclearQualityPlan bob = seriesQuery(2L);
        alice.setDisplayStatus(6);
        bob.setDisplayStatus(6);
        assertEquals(List.of(), ids(alice));
        assertEquals(List.of(10L), ids(bob));
        alice.setDisplayStatus(null);
        bob.setDisplayStatus(null);
        alice.setFilter("旧计划");
        bob.setFilter("旧计划");
        assertEquals(List.of(), ids(alice));
        assertEquals(List.of(10L), ids(bob));
        alice.setFilter("B");
        bob.setFilter("B");
        assertEquals(List.of(11L), ids(alice));
        assertEquals(List.of(), ids(bob));
        alice.setFilter(null);
        bob.setFilter(null);
        alice.setPlanIds(new Long[] {10L});
        bob.setPlanIds(new Long[] {11L});
        assertEquals(List.of(), ids(alice));
        assertEquals(List.of(), ids(bob));

        bob.setPlanIds(null);
        execute("update sf_nuclear_quality_plan set revision='D' where plan_id=2");
        execute("update sf_nuclear_quality_plan set revision='C' where plan_id=3");
        bob.getParams().put("pageOrderBy", "revision asc NULLS FIRST");
        assertEquals(List.of(10L, 3L, 2L), ids(bob));
        Long total = session.selectOne("com.liangyu.system.mapper.SfNuclearQualityPlanMapper."
                + "selectNuclearQualityPlanList_COUNT", bob);
        assertEquals(3L, total);
        for (int pageNum = 1; pageNum <= 3; pageNum++)
        {
            try (var page = PageHelper.<SfNuclearQualityPlan>startPage(pageNum, 1))
            {
                assertEquals(List.of(List.of(10L, 3L, 2L).get(pageNum - 1)), ids(bob));
                assertEquals(3L, page.getTotal());
            }
        }
    }

    @Test
    void deletedVersionsAndSupplierScopeDoNotChangeDraftIsolation() throws Exception
    {
        insertVersionChain(0);
        execute("update sf_nuclear_quality_plan set del_flag='11' where plan_id=11");
        assertEquals(List.of(10L), ids(seriesQuery(1L)));
        assertEquals(List.of(10L), ids(seriesQuery(2L)));
        execute("update sf_nuclear_quality_plan set del_flag='0',create_user_id=null,create_by=null where plan_id=11");
        assertEquals(List.of(10L), ids(seriesQuery(1L)));

        // 同表供方仍只查物理链尾，不因本次厂内修复回退旧版。
        execute("update sf_nuclear_quality_plan set plan_scope=1,create_user_id=1,create_by='Alice' where plan_id in (10,11)");
        SfNuclearQualityPlan alice = seriesQuery(1L);
        SfNuclearQualityPlan bob = seriesQuery(2L);
        assertEquals(List.of(), ids(alice));
        alice.setPlanScope(1);
        bob.setPlanScope(1);
        assertEquals(List.of(11L), ids(alice));
        assertEquals(List.of(), ids(bob));
    }

    @ParameterizedTest
    @ValueSource(ints = {0, 1})
    void actualExportUsesVisibleVersionAndRejectsHiddenOrStaleSelections(int templateType) throws Exception
    {
        insertVersionChain(templateType);
        SfNuclearQualityPlanServiceImpl service = new SfNuclearQualityPlanServiceImpl();
        ReflectionTestUtils.setField(service, "planMapper", mapper);
        ReflectionTestUtils.setField(service, "workflowInstanceService", mock(ISysWorkflowInstanceService.class));
        ReflectionTestUtils.setField(service, "currentViewExportColumnTitleResolver",
                new CurrentViewExportColumnTitleResolver(mock(ISysTableColumnPreferenceService.class)));
        ExportViewColumn column = new ExportViewColumn();
        column.setColumnKey("revision");
        column.setWidth(120);
        ExportViewSnapshot view = new ExportViewSnapshot();
        view.setTableName("plan-nuclear-quality-plan");
        view.setColumns(List.of(column));
        SfNuclearQualityPlanCurrentViewExportRequest request = new SfNuclearQualityPlanCurrentViewExportRequest();
        request.setView(view);
        request.setScope(CurrentViewExportScope.ALL);
        request.setPlanNo("CHAIN");
        for (long userId : List.of(1L, 2L))
        {
            MockHttpServletResponse response = new MockHttpServletResponse();
            service.exportCurrentView(response, request, userId);
            try (var workbook = WorkbookFactory.create(new ByteArrayInputStream(response.getContentAsByteArray())))
            {
                assertEquals(1, workbook.getSheetAt(0).getLastRowNum());
                assertEquals(userId == 1L ? "B" : "A", workbook.getSheetAt(0).getRow(1).getCell(0).getStringCellValue());
            }
        }
        request.setScope(CurrentViewExportScope.SELECTED);
        request.setPlanIds(List.of(10L));
        MockHttpServletResponse response = new MockHttpServletResponse();
        service.exportCurrentView(response, request, 2L);
        try (var workbook = WorkbookFactory.create(new ByteArrayInputStream(response.getContentAsByteArray())))
        {
            assertEquals("A", workbook.getSheetAt(0).getRow(1).getCell(0).getStringCellValue());
        }
        request.setPlanIds(List.of(10L, 11L));
        MockHttpServletResponse deniedResponse = new MockHttpServletResponse();
        assertThrows(ServiceException.class, () -> service.exportCurrentView(deniedResponse, request, 2L));
        assertEquals(0, deniedResponse.getContentAsByteArray().length);
        assertThrows(ServiceException.class, () -> service.selectNuclearQualityPlanById(11L, 2L, "Bob"));
        assertThrows(ServiceException.class, () -> service.checkNuclearQualityPlanReadAccess(11L, 2L, "Bob"));

        execute("update sf_nuclear_quality_plan set status=1,stage=2 where plan_id=11");
        request.setPlanIds(List.of(10L));
        ServiceException stale = assertThrows(ServiceException.class,
                () -> service.exportCurrentView(new MockHttpServletResponse(), request, 2L));
        assertEquals("核电质量计划ID 10 不存在或不可导出", stale.getMessage());
    }

    @ParameterizedTest
    @ValueSource(ints = {0, 1})
    void historyValidatesBeforePagingAndUsesNativeCountAndOrder(int templateType) throws Exception
    {
        insertVersionChain(templateType);
        execute("update sf_nuclear_quality_plan set status=3,next_plan_id=12 where plan_id=11");
        execute("insert into sf_nuclear_quality_plan(plan_id,plan_scope,version_root_id,previous_plan_id,"
                + "template_type,revision,status,stage,del_flag,create_by,create_user_id) values "
                + "(12,0,10,11," + templateType + ",'C',0,1,'0','Alice',1)");
        SfNuclearQualityPlanServiceImpl service = new SfNuclearQualityPlanServiceImpl();
        ReflectionTestUtils.setField(service, "planMapper", mapper);
        ReflectionTestUtils.setField(service, "workflowInstanceService", mock(ISysWorkflowInstanceService.class));
        var page = new com.liangyu.common.core.page.PageDomain();
        page.setPageNum(2);
        page.setPageSize(1);
        page.setOrderByColumn("revision");
        page.setIsAsc("ascending");

        // 来源 12 必须先非分页读取；若被页码 2 消费，历史会整批返回而非只返回 B。
        var rows = service.selectVersionHistory(12L, 1L, page);
        assertEquals(List.of(11L), rows.stream().map(SfNuclearQualityPlan::getPlanId).toList());
        assertTrue(rows instanceof com.github.pagehelper.Page<?>);
        assertEquals(2L, ((com.github.pagehelper.Page<?>) rows).getTotal());
        assertEquals("B", rows.getFirst().getRevision());
        assertEquals(null, PageHelper.getLocalPage());
        page.setIsAsc("descending");
        assertEquals(List.of(10L), service.selectVersionHistory(12L, 1L, page).stream()
                .map(SfNuclearQualityPlan::getPlanId).toList());

        String namespace = "com.liangyu.system.mapper.SfNuclearQualityPlanMapper.";
        SfNuclearQualityPlan query = new SfNuclearQualityPlan();
        query.setPlanId(12L);
        String countSql = session.getConfiguration().getMappedStatement(namespace + "selectVersionHistoryPage_COUNT")
                .getBoundSql(query).getSql().replaceAll("\\s+", " ").trim();
        assertTrue(countSql.startsWith("select count(*) from sf_nuclear_quality_plan p"));
        assertFalse(countSql.contains("NUCLEAR_BODY_REVISION"));
        for (String column : List.of("revision", "planTitle", "createBy", "createTime"))
        {
            String order = com.liangyu.system.utils.SfNuclearQualityPlanOrderBy.resolveVersionOrderBy(column, "desc");
            query.getParams().put("historyOrderBy", order);
            String sql = session.getConfiguration().getMappedStatement(namespace + "selectVersionHistoryPage")
                    .getBoundSql(query).getSql().replaceAll("\\s+", " ").trim();
            assertTrue(sql.contains("order by " + (column.equals("revision") ? "" : "p.") + order));
        }
        // 非法排序落到固定主键顺序；不接受客户端 SQL 拼接。
        query.getParams().put("historyOrderBy", "plan_id; drop table sf_nuclear_quality_plan");
        String sql = session.getConfiguration().getMappedStatement(namespace + "selectVersionHistoryPage")
                .getBoundSql(query).getSql().replaceAll("\\s+", " ").trim();
        assertTrue(sql.endsWith("order by p.plan_id desc NULLS LAST"));
        assertFalse(sql.contains("drop table"));
        assertThrows(ServiceException.class, () -> service.selectVersionHistory(999L, 1L, page));
        assertEquals(null, PageHelper.getLocalPage());
    }

    @Test
    void supplierCreatorFilterUsesCurrentVersionBeforeCountAndPagination() throws Exception
    {
        execute("insert into sf_nuclear_quality_plan(plan_id,plan_scope,version_root_id,next_plan_id,"
                + "template_type,plan_title,status,stage,del_flag,create_by,create_user_id) values "
                + "(20,1,20,21,0,'供方旧版',3,6,'0','Alice',1),"
                + "(21,1,20,null,0,'供方新版',3,6,'0','Bob',2),"
                + "(22,1,22,null,1,'供方本人A',3,6,'0','同名',1),"
                + "(23,1,23,null,0,'供方本人B',3,6,'0','Alice',1),"
                + "(24,1,24,null,0,'供方历史空ID',3,6,'0','Alice',null),"
                + "(25,1,25,null,0,'供方已删除',3,6,'11','Alice',1)");
        SfNuclearQualityPlan query = new SfNuclearQualityPlan();
        query.setPlanScope(1);
        query.getParams().put("currentUserId", 1L);
        assertEquals(List.of(21L, 22L, 23L, 24L), ids(query).stream().sorted().toList());
        query.getParams().put("ledgerCreatorUserId", 1L);
        assertEquals(List.of(22L, 23L), ids(query).stream().sorted().toList());
        Long total = session.selectOne("com.liangyu.system.mapper.SfNuclearQualityPlanMapper."
                + "selectNuclearQualityPlanList_COUNT", query);
        assertEquals(2L, total);
        try (var page = PageHelper.<SfNuclearQualityPlan>startPage(2, 1))
        {
            assertEquals(1, ids(query).size());
            assertEquals(2L, page.getTotal());
        }
        query.setFilter("供方本人A");
        assertEquals(List.of(22L), ids(query));
        query.setFilter(null);
        query.getParams().put("ledgerCreatorUserId", 2L);
        assertEquals(List.of(21L), ids(query));
        query.getParams().put("ledgerCreatorUserId", 99L);
        assertEquals(List.of(), ids(query));
        query.getParams().remove("ledgerCreatorUserId");
        assertEquals(List.of(21L, 22L, 23L, 24L), ids(query).stream().sorted().toList());

        // 即使内部参数误带到厂内，也不能改变原有厂内草稿隔离规则。
        query.setPlanScope(0);
        query.getParams().put("ledgerCreatorUserId", 2L);
        assertEquals(List.of(1L, 3L), ids(query).stream().sorted().toList());
    }

    @Test
    void manualCompletionHasDistinctStatusFilterAndRemainsACompletedSource() throws Exception
    {
        execute("update sf_nuclear_quality_plan set status=3,stage=6,completion_mode=1,manual_completed_by=1,"
                + "manual_completed_name='Alice',manual_completed_at=current_timestamp where plan_id=1");
        execute("update sf_nuclear_quality_plan set status=3,stage=6 where plan_id=3");
        var query=new SfNuclearQualityPlan(); query.getParams().put("currentUserId",1L); query.setDisplayStatus(9);
        assertEquals(List.of(1L),ids(query));
        var manual=mapper.selectNuclearQualityPlanById(1L);
        assertEquals("手动完成",manual.getDisplayStatusLabel()); assertTrue(manual.getCanUpgrade());
        assertEquals(1L,manual.getManualCompletedBy());
        query.setDisplayStatus(6); assertEquals(List.of(3L),ids(query));
        query.setDisplayStatus(null); query.setFilter("手动完成"); query.getParams().put("filterStatusCodes",List.of(9)); assertEquals(List.of(1L),ids(query));
        query.getParams().put("exportSummary",true); assertEquals(List.of(1L),ids(query));
        var ordinary=new SfNuclearQualityPlan(); ordinary.setPlanId(1L);
        String update=session.getConfiguration().getMappedStatement(SfNuclearQualityPlanMapper.class.getName()+".updateNuclearQualityPlan")
                .getBoundSql(ordinary).getSql();
        assertFalse(update.contains("completion_mode =")); assertFalse(update.contains("manual_completed_by ="));
    }

    @Test
    void editedBodyAndCompletionRollbackTogetherAndSuccessCannotRepeat() throws Exception
    {
        execute("update sf_nuclear_quality_plan set project_name='项目',plan_title='原始标题',plan_no='QP-1',"
                + "product_type='汽轮机',revision='A',form_json='{\"data\":{\"engineeringFileCode\":\"ENG-1\",\"coverRev\":\"A\"},"
                + "\"processRows\":[{\"no\":\"1\",\"desc\":\"检查\"}]}' where plan_id=1");
        var config=session.getConfiguration(); var source=config.getEnvironment().getDataSource();
        config.setEnvironment(new Environment("spring-test",new org.mybatis.spring.transaction.SpringManagedTransactionFactory(),source));
        var template=new org.mybatis.spring.SqlSessionTemplate(new SqlSessionFactoryBuilder().build(config));
        var actual=template.getMapper(SfNuclearQualityPlanMapper.class);
        var delegated=org.mockito.Mockito.mock(SfNuclearQualityPlanMapper.class,org.mockito.AdditionalAnswers.delegatesTo(actual));
        org.mockito.Mockito.doReturn(0).when(delegated).manualCompleteNuclearQualityPlan(org.mockito.ArgumentMatchers.any());
        var target=org.mockito.Mockito.spy(new SfNuclearQualityPlanServiceImpl());
        ReflectionTestUtils.setField(target,"planMapper",delegated);
        var points=org.mockito.Mockito.mock(com.liangyu.system.mapper.SfWitnessPointTemplateMapper.class);
        org.mockito.Mockito.when(points.countActiveTemplatesByProductType(org.mockito.ArgumentMatchers.anyString())).thenReturn(1);
        ReflectionTestUtils.setField(target,"witnessPointTemplateMapper",points);
        org.mockito.Mockito.doAnswer(call->actual.selectNuclearQualityPlanById(call.getArgument(0))).when(target)
                .selectNuclearQualityPlanById(1L,1L,"Alice");
        var factory=new org.springframework.aop.framework.ProxyFactory(target);
        factory.addAdvice(new org.springframework.transaction.interceptor.TransactionInterceptor(
                new org.springframework.jdbc.datasource.DataSourceTransactionManager(source),
                new org.springframework.transaction.annotation.AnnotationTransactionAttributeSource()));
        var service=(com.liangyu.system.service.ISfNuclearQualityPlanService)factory.getProxy();
        var incoming=actual.selectNuclearQualityPlanById(1L);
        incoming.setPlanTitle("修改后的标题");
        assertThrows(ServiceException.class,()->service.manualComplete(1L,incoming,"Alice","Alice",1L));
        assertEquals("原始标题",actual.selectNuclearQualityPlanById(1L).getPlanTitle());
        assertEquals(0,actual.selectNuclearQualityPlanById(1L).getStatus());
        ReflectionTestUtils.setField(target,"planMapper",actual);
        var result=service.manualComplete(1L,incoming,"Alice","Alice",1L);
        assertEquals(3,result.getStatus()); assertEquals(1,result.getCompletionMode());
        assertEquals("修改后的标题",result.getPlanTitle()); assertNotNull(result.getManualCompletedAt());
        assertThrows(ServiceException.class,()->service.manualComplete(1L,null,"Alice","Alice",1L));
    }

    private void insertVersionChain(int templateType) throws Exception
    {
        execute("insert into sf_nuclear_quality_plan(plan_id,plan_scope,version_root_id,previous_plan_id,next_plan_id,"
                + "template_type,plan_title,plan_no,revision,status,stage,del_flag,create_by,create_user_id) values "
                + "(10,0,10,null,11," + templateType + ",'旧计划','CHAIN','A',3,6,'0','Bob',2),"
                + "(11,0,10,10,null," + templateType + ",'新版草稿','CHAIN','B',0,1,'0','Alice',1)");
    }

    private SfNuclearQualityPlan seriesQuery(Long userId)
    {
        SfNuclearQualityPlan query = new SfNuclearQualityPlan();
        query.getParams().put("currentUserId", userId);
        query.setPlanIds(new Long[] {10L, 11L, 12L});
        return query;
    }

    private List<Long> ids(SfNuclearQualityPlan query)
    {
        return mapper.selectNuclearQualityPlanList(query).stream().map(SfNuclearQualityPlan::getPlanId).toList();
    }

    private void execute(String sql) throws Exception
    {
        try (var statement = session.getConnection().createStatement())
        {
            statement.execute(sql);
        }
        session.clearCache();
    }
    /** 供方停用字段不能参与搜索或更新；厂内保留原有字段契约。 */
    @ParameterizedTest
    @ValueSource(ints = {0, 1})
    void productTypeIsOnlySearchableAndWritableForFactory(int scope)
    {
        var plan = new SfNuclearQualityPlan();
        plan.setPlanScope(scope); plan.setProductType("历史产品"); plan.setFilter("历史产品");
        var configuration = session.getConfiguration();
        String prefix = SfNuclearQualityPlanMapper.class.getName() + ".";
        String query = configuration.getMappedStatement(prefix + "selectNuclearQualityPlanList").getBoundSql(plan).getSql();
        assertEquals(scope == 0, query.contains("p.product_type ="));
        assertEquals(scope == 0, query.contains("p.product_type like"));
        String update = configuration.getMappedStatement(prefix + "updateNuclearQualityPlan").getBoundSql(plan).getSql();
        assertEquals(scope == 0, update.contains("product_type ="));
    }

}
