package com.liangyu.system.service.impl;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.io.ByteArrayInputStream;
import java.io.InputStream;
import java.lang.reflect.Field;
import java.text.SimpleDateFormat;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.apache.ibatis.builder.xml.XMLMapperBuilder;
import org.apache.ibatis.mapping.MappedStatement;
import org.apache.ibatis.session.Configuration;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.ss.usermodel.WorkbookFactory;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.mock.web.MockHttpServletResponse;
import com.liangyu.common.exception.ServiceException;
import com.liangyu.system.domain.SfCnncQualityPlanChange;
import com.liangyu.system.domain.SfNuclearQualityPlan;
import com.liangyu.system.domain.vo.CurrentViewExportScope;
import com.liangyu.system.domain.vo.ExportViewColumn;
import com.liangyu.system.domain.vo.ExportViewSnapshot;
import com.liangyu.system.domain.vo.SfNuclearQualityPlanCurrentViewExportRequest;
import com.liangyu.system.mapper.SfNuclearQualityPlanMapper;

/**
 * 核电质量计划当前视图导出 Service 测试。
 *
 * 功能职责：验证筛选、列顺序、页面显示值、所选原子失败和非法列校验。
 * 输入：计划查询结果和当前视图请求。
 * 输出：动态 Excel 或明确 ServiceException。
 * 约束：仅使用内存数据库，不修改三个既有导入接口与导入解析契约。
 */
class SfNuclearQualityPlanCurrentViewExportServiceTest
{
    private SfNuclearQualityPlanServiceImpl service;

    private SfNuclearQualityPlanMapper mapper;

    @BeforeEach
    void setUp() throws Exception
    {
        service = new SfNuclearQualityPlanServiceImpl();
        org.springframework.test.util.ReflectionTestUtils.setField(service,
            "currentViewExportColumnTitleResolver",
            new CurrentViewExportColumnTitleResolver(mock(
                com.liangyu.system.service.ISysTableColumnPreferenceService.class)));
        mapper = mock(SfNuclearQualityPlanMapper.class);
        Field field = SfNuclearQualityPlanServiceImpl.class.getDeclaredField("planMapper");
        field.setAccessible(true);
        field.set(service, mapper);
        // 列表权限现在读取登录用户；测试使用明确身份，避免绕过真实入口依赖。
        var user = new com.liangyu.common.core.domain.entity.SysUser();
        user.setUserId(1L);
        user.setUserName("admin");
        user.setNickName("操作人");
        var login = new com.liangyu.common.core.domain.model.LoginUser(1L, 1L, user, Set.of());
        org.springframework.security.core.context.SecurityContextHolder.getContext().setAuthentication(
                new org.springframework.security.authentication.UsernamePasswordAuthenticationToken(login, null, List.of()));
        org.springframework.test.util.ReflectionTestUtils.setField(service, "signatureUserMapper", mock(com.liangyu.system.mapper.SysUserMapper.class));
        org.springframework.test.util.ReflectionTestUtils.setField(service, "workflowInstanceService",
                mock(com.liangyu.system.service.ISysWorkflowInstanceService.class));
    }

    @AfterEach
    void clearLogin()
    {
        org.springframework.security.core.context.SecurityContextHolder.clearContext();
    }

    @Test
    void allExportUsesFiltersAndPageDisplayValues() throws Exception
    {
        SfNuclearQualityPlanCurrentViewExportRequest request = request(CurrentViewExportScope.ALL, List.of(
            column("template", 90), column("projectName", 180), column("planTitle", 260),
            column("planNo", 180), column("subject", 220), column("revision", 120),
            column("status", 150), column("updateTime", 180), column("hasChange", 120),
            column("relatedChangeNo", 300)));
        request.setTemplateType(1);
        request.setProjectName(" 示范项目 ");
        request.setPlanTitle(" 主泵质量计划 ");
        request.setPlanNo(" NQP-001 ");
        request.setSubject(" 主泵 ");
        request.setDisplayStatus(3);
        request.setFilter(" 核电 ");

        SfNuclearQualityPlan row = plan(7L, "主泵质量计划");
        row.setTemplateType(1);
        row.setProjectName("示范项目");
        row.setPlanNo("NQP-001");
        row.setSubject("主泵");
        row.setRevision("A");
        row.setStatus(2);
        row.setDisplayStatus(3);
        row.setUpdateTime(new SimpleDateFormat("yyyy-MM-dd HH:mm:ss").parse("2026-08-21 09:30:00"));
        when(mapper.selectNuclearQualityPlanList(any(SfNuclearQualityPlan.class))).thenReturn(List.of(row));
        SfCnncQualityPlanChange latest = changeLink(9L, 7L, "NQP-001-BG-0002");
        SfCnncQualityPlanChange first = changeLink(8L, 7L, "NQP-001-BG-0001");
        when(mapper.selectNuclearQualityPlanChangeLinks(any(Long[].class))).thenReturn(List.of(latest, first));
        MockHttpServletResponse response = new MockHttpServletResponse();

        service.exportCurrentView(response, request, "admin");

        ArgumentCaptor<SfNuclearQualityPlan> captor = ArgumentCaptor.forClass(SfNuclearQualityPlan.class);
        org.mockito.Mockito.verify(mapper).selectNuclearQualityPlanList(captor.capture());
        SfNuclearQualityPlan query = captor.getValue();
        assertEquals("admin", query.getParams().get("currentUsername"));
        assertEquals(1, query.getTemplateType());
        assertEquals("示范项目", query.getProjectName());
        assertEquals("主泵质量计划", query.getPlanTitle());
        assertEquals("NQP-001", query.getPlanNo());
        assertEquals("主泵", query.getSubject());
        assertEquals(3, query.getDisplayStatus());
        assertEquals("核电", query.getFilter());
        ArgumentCaptor<Long[]> changeIds = ArgumentCaptor.forClass(Long[].class);
        org.mockito.Mockito.verify(mapper).selectNuclearQualityPlanChangeLinks(changeIds.capture());
        assertEquals(List.of(7L), List.of(changeIds.getValue()));

        try (Workbook workbook = WorkbookFactory.create(new ByteArrayInputStream(response.getContentAsByteArray())))
        {
            var sheet = workbook.getSheetAt(0);
            assertEquals("模板", sheet.getRow(0).getCell(0).getStringCellValue());
            assertEquals("计划名称", sheet.getRow(0).getCell(2).getStringCellValue());
            assertEquals("中核", sheet.getRow(1).getCell(0).getStringCellValue());
            assertEquals("示范项目", sheet.getRow(1).getCell(1).getStringCellValue());
            assertEquals("主泵质量计划", sheet.getRow(1).getCell(2).getStringCellValue());
            assertEquals("待工艺审核", sheet.getRow(1).getCell(6).getStringCellValue());
            assertEquals("2026-08-21 09:30:00", sheet.getRow(1).getCell(7).getStringCellValue());
            assertEquals("是", sheet.getRow(1).getCell(8).getStringCellValue());
            assertEquals("NQP-001-BG-0002、NQP-001-BG-0001",
                    sheet.getRow(1).getCell(9).getStringCellValue());
        }
    }

    @Test
    void selectedExportUsesOneBatchQueryAndMissingIdFailsWholeExport() throws Exception
    {
        SfNuclearQualityPlanCurrentViewExportRequest request = request(CurrentViewExportScope.SELECTED,
            List.of(column("planTitle", 260)));
        request.setPlanIds(List.of(9L, 7L));
        SfNuclearQualityPlan first = plan(7L, "计划A");
        SfNuclearQualityPlan second = plan(9L, "计划B");
        when(mapper.selectNuclearQualityPlanList(any(SfNuclearQualityPlan.class))).thenReturn(List.of(first, second));
        MockHttpServletResponse response = new MockHttpServletResponse();

        service.exportCurrentView(response, request, "admin");

        ArgumentCaptor<SfNuclearQualityPlan> captor = ArgumentCaptor.forClass(SfNuclearQualityPlan.class);
        org.mockito.Mockito.verify(mapper).selectNuclearQualityPlanList(captor.capture());
        assertEquals(List.of(9L, 7L), List.of(captor.getValue().getPlanIds()));
        try (Workbook workbook = WorkbookFactory.create(new ByteArrayInputStream(response.getContentAsByteArray())))
        {
            var sheet = workbook.getSheetAt(0);
            assertEquals("计划A", sheet.getRow(1).getCell(0).getStringCellValue());
            assertEquals("计划B", sheet.getRow(2).getCell(0).getStringCellValue());
        }

        when(mapper.selectNuclearQualityPlanList(any(SfNuclearQualityPlan.class))).thenReturn(List.of(first));
        ServiceException missing = assertThrows(ServiceException.class,
            () -> service.exportCurrentView(new MockHttpServletResponse(), request, "admin"));
        assertEquals("核电质量计划ID 9 不存在或不可导出", missing.getMessage());
    }

    @Test
    void currentOrderingAndInvalidOrderingAreStrict() throws Exception
    {
        SfNuclearQualityPlanCurrentViewExportRequest request = request(CurrentViewExportScope.ALL,
            List.of(column("planTitle", 260)));
        request.setOrderByColumn("planTitle");
        request.setIsAsc("descending");
        when(mapper.selectNuclearQualityPlanList(any(SfNuclearQualityPlan.class)))
            .thenReturn(List.of(plan(9L, "计划B"), plan(7L, "计划A")));
        MockHttpServletResponse response = new MockHttpServletResponse();

        service.exportCurrentView(response, request, "admin");

        ArgumentCaptor<SfNuclearQualityPlan> captor = ArgumentCaptor.forClass(SfNuclearQualityPlan.class);
        org.mockito.Mockito.verify(mapper).selectNuclearQualityPlanList(captor.capture());
        assertEquals("planTitle", captor.getValue().getParams().get("exportOrderByColumn"));
        assertEquals(Boolean.TRUE, captor.getValue().getParams().get("exportDescending"));
        try (Workbook workbook = WorkbookFactory.create(new ByteArrayInputStream(response.getContentAsByteArray())))
        {
            var sheet = workbook.getSheetAt(0);
            assertEquals("计划B", sheet.getRow(1).getCell(0).getStringCellValue());
            assertEquals("计划A", sheet.getRow(2).getCell(0).getStringCellValue());
        }

        org.mockito.Mockito.clearInvocations(mapper);
        request.setOrderByColumn("formJson");
        ServiceException invalidField = assertThrows(ServiceException.class,
            () -> service.exportCurrentView(new MockHttpServletResponse(), request, "admin"));
        assertEquals("当前列表不支持排序字段：formJson", invalidField.getMessage());
        org.mockito.Mockito.verifyNoInteractions(mapper);

        request.setOrderByColumn("planTitle");
        request.setIsAsc("sideways");
        ServiceException invalidDirection = assertThrows(ServiceException.class,
            () -> service.exportCurrentView(new MockHttpServletResponse(), request, "admin"));
        assertEquals("当前列表不支持排序方向：sideways", invalidDirection.getMessage());
        org.mockito.Mockito.verifyNoInteractions(mapper);
    }

    @Test
    void updateTimeOrderingUsesDatabaseOrderParameters()
    {
        SfNuclearQualityPlanCurrentViewExportRequest request = request(CurrentViewExportScope.ALL,
            List.of(column("updateTime", 180)));
        request.setOrderByColumn("updateTime");
        request.setIsAsc("ascending");
        when(mapper.selectNuclearQualityPlanList(any(SfNuclearQualityPlan.class)))
            .thenReturn(List.of(plan(7L, "计划A")));

        service.exportCurrentView(new MockHttpServletResponse(), request, "admin");

        ArgumentCaptor<SfNuclearQualityPlan> captor = ArgumentCaptor.forClass(SfNuclearQualityPlan.class);
        org.mockito.Mockito.verify(mapper).selectNuclearQualityPlanList(captor.capture());
        assertEquals("updateTime", captor.getValue().getParams().get("exportOrderByColumn"));
        assertEquals(Boolean.FALSE, captor.getValue().getParams().get("exportDescending"));
    }

    @Test
    void mapperOrderByUsesFixedWhitelistWithoutRawSubstitution() throws Exception
    {
        String resource = "mapper/system/SfNuclearQualityPlanMapper.xml";
        Configuration configuration = new Configuration();
        try (InputStream input = getClass().getClassLoader().getResourceAsStream(resource))
        {
            assertNotNull(input);
            // H2 不支持 MySQL 的 sysdate() 调用语法，仅适配服务器时间函数，业务 SQL 保持原样。
            String xml = new String(input.readAllBytes(), java.nio.charset.StandardCharsets.UTF_8)
                    .replace("sysdate()", "current_timestamp");
            new XMLMapperBuilder(new ByteArrayInputStream(xml.getBytes(java.nio.charset.StandardCharsets.UTF_8)),
                    configuration, resource, configuration.getSqlFragments()).parse();
        }
        MappedStatement statement = configuration.getMappedStatement(
            "com.liangyu.system.mapper.SfNuclearQualityPlanMapper.selectNuclearQualityPlanList");

        SfNuclearQualityPlan orderedQuery = new SfNuclearQualityPlan();
        orderedQuery.getParams().put("exportOrderByColumn", "planTitle");
        orderedQuery.getParams().put("exportDescending", Boolean.TRUE);
        String orderedSql = statement.getBoundSql(orderedQuery).getSql().replaceAll("\\s+", " ").trim();
        assertTrue(orderedSql.endsWith("order by p.plan_title desc NULLS LAST"));
        assertFalse(orderedSql.contains("${"));

        SfNuclearQualityPlan defaultQuery = new SfNuclearQualityPlan();
        String defaultSql = statement.getBoundSql(defaultQuery).getSql().replaceAll("\\s+", " ").trim();
        assertTrue(defaultSql.endsWith("order by p.plan_id desc NULLS LAST"));
        assertEquals("has_change_sort asc NULLS FIRST",
                com.liangyu.system.utils.SfNuclearQualityPlanOrderBy.resolveListOrderBy("hasChange", "ascending"));
        assertEquals("latest_change_id desc NULLS LAST",
                com.liangyu.system.utils.SfNuclearQualityPlanOrderBy.resolveListOrderBy(
                        "relatedChangeNo", "descending"));
    }

    @Test
    void missingHistorySortColumnUsesDefaultOrder()
    {
        assertEquals("record_id desc NULLS LAST",
                com.liangyu.system.utils.SfNuclearQualityPlanOrderBy.resolveEditRecordOrderBy(null, null));
        assertEquals("plan_id desc NULLS LAST",
                com.liangyu.system.utils.SfNuclearQualityPlanOrderBy.resolveVersionOrderBy(null, null));
    }

    @Test
    void invalidColumnsWidthsAndSelectedIdsFailWholeExport()
    {
        SfNuclearQualityPlanCurrentViewExportRequest invalidColumnRequest = request(CurrentViewExportScope.ALL,
            List.of(column("formJson", 120)));
        assertEquals("当前视图包含未注册或不可导出的列：formJson",
            assertThrows(ServiceException.class,
                () -> service.exportCurrentView(new MockHttpServletResponse(), invalidColumnRequest, "admin")).getMessage());

        SfNuclearQualityPlanCurrentViewExportRequest invalidWidthRequest = request(CurrentViewExportScope.ALL,
            List.of(column("planTitle", 79)));
        assertEquals("列宽必须在80到2000像素之间：planTitle",
            assertThrows(ServiceException.class,
                () -> service.exportCurrentView(new MockHttpServletResponse(), invalidWidthRequest, "admin")).getMessage());

        SfNuclearQualityPlanCurrentViewExportRequest duplicateColumnRequest = request(CurrentViewExportScope.ALL,
            List.of(column("planTitle", 260), column("planTitle", 280)));
        assertEquals("当前视图存在重复列：planTitle",
            assertThrows(ServiceException.class,
                () -> service.exportCurrentView(new MockHttpServletResponse(), duplicateColumnRequest, "admin")).getMessage());

        SfNuclearQualityPlanCurrentViewExportRequest duplicateIdRequest = request(CurrentViewExportScope.SELECTED,
            List.of(column("planTitle", 260)));
        duplicateIdRequest.setPlanIds(List.of(7L, 7L));
        assertEquals("核电质量计划ID存在重复值：7",
            assertThrows(ServiceException.class,
                () -> service.exportCurrentView(new MockHttpServletResponse(), duplicateIdRequest, "admin")).getMessage());
    }

    @Test
    void emptyResultFailsWholeExport()
    {
        when(mapper.selectNuclearQualityPlanList(any(SfNuclearQualityPlan.class))).thenReturn(List.of());
        SfNuclearQualityPlanCurrentViewExportRequest request = request(CurrentViewExportScope.ALL,
            List.of(column("planTitle", 260)));
        assertEquals("当前筛选条件下没有可导出的核电质量计划",
            assertThrows(ServiceException.class,
                () -> service.exportCurrentView(new MockHttpServletResponse(), request, "admin")).getMessage());
    }

    @Test
    void derivedStatusQueryDetailSearchAndSortShareTheSameRules() throws Exception
    {
        var source = new org.h2.jdbcx.JdbcDataSource();
        source.setURL("jdbc:h2:mem:nqp_display_status;MODE=MySQL;DB_CLOSE_DELAY=-1");
        try (var connection = source.getConnection(); var ddl = connection.createStatement())
        {
            ddl.execute("drop all objects");
            com.liangyu.system.utils.NuclearRevisionH2Support.install(connection);
            ddl.execute("create table sf_nuclear_quality_plan (plan_scope smallint default 0, plan_id bigint generated by default as identity primary key, version_root_id bigint, previous_plan_id bigint, next_plan_id bigint, template_type int, "
                + "product_type varchar, project_name varchar, plan_title varchar, plan_no varchar, subject varchar, revision varchar, "
                + "completion_mode smallint default 0, manual_completed_by bigint, manual_completed_name varchar(100), manual_completed_at timestamp, status int, stage int, workflow_instance_id bigint, form_json varchar, attachment_json varchar, "
                + "del_flag varchar default '0', create_by varchar, create_user_id bigint default 1, create_time timestamp, update_by varchar, update_user_id bigint, "
                + "update_time timestamp, remark varchar)");
            ddl.execute("create unique index uk_previous on sf_nuclear_quality_plan(previous_plan_id)");
            ddl.execute("create unique index uk_revision on sf_nuclear_quality_plan(version_root_id,revision)");
            ddl.execute("create table sf_cnnc_quality_plan_change (change_id bigint primary key, source_plan_id bigint, "
                + "change_no varchar, del_flag varchar default '0')");
            ddl.execute("create index idx_sf_cqpc_source on sf_cnnc_quality_plan_change(source_plan_id, del_flag)");
            ddl.execute("create table sys_workflow_instance (instance_id bigint primary key, current_node_index int, "
                + "current_node_type int, current_node_code varchar, current_node_name varchar, "
                + "current_assignee_name varchar, del_flag varchar default '0')");
            ddl.execute("create table sys_user (user_name varchar primary key, user_id bigint, nick_name varchar, "
                + "del_flag varchar default '0')");
            // H2 无 MySQL date_format；状态搜索用例只需要日期字段可空这一既有语义。
            // H2 夹具提供墙上时钟；实际 PG 时间/显式赋值语义由隔离库差分验证。
            ddl.execute("create alias CLOCK_TIMESTAMP as 'java.sql.Timestamp clockTimestamp() { return new java.sql.Timestamp(System.currentTimeMillis()); }'");
            ddl.execute("create alias DATE_FORMAT as 'String dateFormat(java.sql.Timestamp value, String pattern) "
                + "{ return value == null ? null : value.toString(); }'");
            ddl.execute("insert into sys_workflow_instance(instance_id,current_node_index,current_node_type) "
                + "values (2,0,0),(3,1,0),(4,2,1),(5,3,1),(6,4,1),(7,5,3),(8,2,1),(9,0,0)");
            // stage 故意与实例不一致，确认运行中记录按实际当前节点判定；历史关闭优先于首节点。
            ddl.execute("insert into sf_nuclear_quality_plan(plan_id,status,stage,workflow_instance_id,create_by) "
                + "values (1,0,1,null,'admin'),(2,0,1,2,'admin'),(3,1,2,3,'admin'),"
                + "(4,2,1,4,'admin'),(5,2,3,5,'admin'),(6,2,4,6,'admin'),(7,3,6,7,'admin'),"
                + "(8,5,3,8,'admin'),(9,4,1,9,'admin')");
            ddl.execute("alter table sf_nuclear_quality_plan alter column plan_id restart with 100");
        }
        Configuration configuration = new Configuration(new org.apache.ibatis.mapping.Environment("test",
            new org.apache.ibatis.transaction.jdbc.JdbcTransactionFactory(), source));
        String resource = "mapper/system/SfNuclearQualityPlanMapper.xml";
        try (InputStream input = getClass().getClassLoader().getResourceAsStream(resource))
        {
            // H2 不支持 MySQL 的 sysdate() 调用语法，仅适配服务器时间函数，业务 SQL 保持原样。
            String xml = com.liangyu.system.utils.NuclearRevisionH2Support.adapt(
                    new String(input.readAllBytes(), java.nio.charset.StandardCharsets.UTF_8)
                    .replace("sysdate()", "current_timestamp"));
            new XMLMapperBuilder(new ByteArrayInputStream(xml.getBytes(java.nio.charset.StandardCharsets.UTF_8)),
                    configuration, resource, configuration.getSqlFragments()).parse();
        }
        try (var session = new org.apache.ibatis.session.SqlSessionFactoryBuilder().build(configuration).openSession())
        {
            var actualMapper = session.getMapper(SfNuclearQualityPlanMapper.class);
            org.springframework.test.util.ReflectionTestUtils.setField(service, "planMapper", actualMapper);
            List<String> labels = List.of("草稿", "待重新分发", "待工艺编制", "待工艺审核", "待工艺审批",
                "待质控会签", "已完成", "异常终止", "已关闭");
            for (int code = 0; code < labels.size(); code++)
            {
                SfNuclearQualityPlan query = new SfNuclearQualityPlan();
                query.setDisplayStatus(code);
                var rows = service.selectNuclearQualityPlanList(query, "admin");
                assertEquals(1, rows.size(), labels.get(code));
                assertEquals(code + 1L, rows.getFirst().getPlanId());
                assertEquals(labels.get(code), rows.getFirst().getDisplayStatusLabel());
                var detail = actualMapper.selectNuclearQualityPlanById(code + 1L);
                assertEquals(rows.getFirst().getDisplayStatus(), detail.getDisplayStatus());
                query = new SfNuclearQualityPlan();
                query.setFilter(labels.get(code));
                assertEquals(code + 1L, service.selectNuclearQualityPlanList(query, "admin").getFirst().getPlanId());
            }
            SfNuclearQualityPlan query = new SfNuclearQualityPlan();
            query.getParams().put("exportOrderByColumn", "status");
            query.getParams().put("exportDescending", false);
            assertEquals(List.of(0,1,2,3,4,5,6,7,8), service.selectNuclearQualityPlanList(query, "admin").stream()
                .map(SfNuclearQualityPlan::getDisplayStatus).toList());
            query = new SfNuclearQualityPlan();
            query.setStatus(2); // 保留其他模块使用旧持久化状态的查询契约。
            assertEquals(3, service.selectNuclearQualityPlanList(query, "admin").size());
            query.setDisplayStatus(99);
            final SfNuclearQualityPlan invalid = query;
            assertThrows(ServiceException.class, () -> service.selectNuclearQualityPlanList(invalid, "admin"));

            try (var statement = session.getConnection().createStatement())
            {
                statement.execute("update sf_nuclear_quality_plan set template_type=1,project_name='P',plan_no='QP',"
                    + "revision='A',form_json='{\"data\":{\"fileNo\":\"FILE\"},\"revisionRows\":[{\"rev\":\"A\"}]}' where plan_id=7");
            }
            session.commit();
            var workflow = mock(com.liangyu.system.service.ISysWorkflowInstanceService.class);
            when(workflow.ensureEnabledWorkflowSnapshot(any(), any())).thenThrow(new ServiceException("未配置流程"));
            org.springframework.test.util.ReflectionTestUtils.setField(service, "workflowInstanceService", workflow);
            var upgrade = new com.liangyu.system.domain.vo.SfNuclearQualityPlanUpgradeRequest();
            upgrade.setRevision("B"); upgrade.setChangeReason("升版原因");
            var editedDraft = service.prepareNuclearQualityPlanUpgrade(7L, "admin", 1L);
            editedDraft.setPlanTitle("编辑后保存的计划");
            upgrade.setDraft(editedDraft);
            assertTrue(actualMapper.selectNuclearQualityPlanById(7L).getNextPlanId() == null);
            var next = service.upgradeNuclearQualityPlan(7L, upgrade, "admin", "操作人", 1L);
            assertEquals("编辑后保存的计划", next.getPlanTitle());
            assertEquals(7L, next.getVersionRootId());
            assertEquals(next.getPlanId(), actualMapper.selectNuclearQualityPlanByIdForUpdate(7L).getNextPlanId());
            assertEquals(List.of(7L), actualMapper.selectVersionHistory(next.getPlanId()).stream().map(SfNuclearQualityPlan::getPlanId).toList());
            assertTrue(actualMapper.selectVersionHistory(next.getPlanId()).getFirst().getFormJson() == null);
            var versionsQuery = new SfNuclearQualityPlan(); versionsQuery.setPlanIds(new Long[] { 7L, next.getPlanId() });
            versionsQuery.getParams().put("currentUsername", "admin");
            assertEquals(List.of(next.getPlanId()), actualMapper.selectNuclearQualityPlanList(versionsQuery).stream().map(SfNuclearQualityPlan::getPlanId).toList());
            // 外层事务失败时撤销新版及旧版关联，旧版重新成为唯一有效来源。
            session.rollback();
            assertTrue(actualMapper.selectNuclearQualityPlanById(7L).getNextPlanId() == null);
            assertTrue(actualMapper.selectNuclearQualityPlanById(next.getPlanId()) == null);
            next = service.upgradeNuclearQualityPlan(7L, upgrade, "admin", "操作人", 1L);
            try (var executor = java.util.concurrent.Executors.newSingleThreadExecutor())
            {
                var entered = new java.util.concurrent.CountDownLatch(1);
                var competing = executor.submit(() -> {
                    try (var competingSession = new org.apache.ibatis.session.SqlSessionFactoryBuilder()
                            .build(configuration).openSession())
                    {
                        var competitor = new SfNuclearQualityPlanServiceImpl();
                        org.springframework.test.util.ReflectionTestUtils.setField(competitor, "planMapper",
                                competingSession.getMapper(SfNuclearQualityPlanMapper.class));
                        entered.countDown();
                        return assertThrows(ServiceException.class,
                                () -> competitor.upgradeNuclearQualityPlan(7L, upgrade, "admin", "操作人", 1L)).getMessage();
                    }
                });
                assertTrue(entered.await(5, java.util.concurrent.TimeUnit.SECONDS));
                assertThrows(java.util.concurrent.TimeoutException.class,
                        () -> competing.get(150, java.util.concurrent.TimeUnit.MILLISECONDS));
                session.commit();
                assertEquals("仅最新版质量计划可以升版", competing.get(5, java.util.concurrent.TimeUnit.SECONDS));
            }
            assertThrows(ServiceException.class, () -> service.upgradeNuclearQualityPlan(7L, upgrade, "admin", "操作人", 1L));
            Long latestId = next.getPlanId();
            assertEquals("仅已完成的质量计划可以升版", assertThrows(ServiceException.class,
                    () -> service.upgradeNuclearQualityPlan(latestId, upgrade, "admin", "操作人", 1L)).getMessage());
            // 新版完成后才可继续升版；主列表只保留链尾，旧版摘要仍完整可查。
            try (var statement = session.getConnection().createStatement())
            {
                statement.execute("update sf_nuclear_quality_plan set status=3 where plan_id=" + latestId);
            }
            session.clearCache();
            assertThrows(ServiceException.class, () -> service.upgradeNuclearQualityPlan(latestId, upgrade, "admin", "操作人", 1L));
            upgrade.setRevision("C");
            upgrade.setDraft(null); // 保留旧请求格式的后续升版兼容覆盖。
            var third = service.upgradeNuclearQualityPlan(latestId, upgrade, "admin", "操作人", 1L);
            assertEquals(List.of(latestId, 7L), actualMapper.selectVersionHistory(third.getPlanId()).stream()
                    .map(SfNuclearQualityPlan::getPlanId).toList());
            var chainQuery = new SfNuclearQualityPlan();
            chainQuery.getParams().put("currentUsername", "admin");
            chainQuery.setPlanIds(new Long[] { 7L, latestId, third.getPlanId() });
            assertEquals(List.of(third.getPlanId()), actualMapper.selectNuclearQualityPlanList(chainQuery).stream()
                    .map(SfNuclearQualityPlan::getPlanId).toList());
            // 数据库约束兜底：即使绕开服务层，也不能给同一来源插入第二个后继。
            var duplicate = new SfNuclearQualityPlan(); duplicate.setVersionRootId(7L); duplicate.setPreviousPlanId(7L);
            duplicate.setRevision("C"); duplicate.setDelFlag("0");
            assertThrows(org.apache.ibatis.exceptions.PersistenceException.class, () -> actualMapper.insertNuclearQualityPlan(duplicate));
            session.rollback();

            try (var changeData = session.getConnection().createStatement())
            {
                changeData.execute("insert into sf_nuclear_quality_plan(plan_id,template_type,status,stage,create_by) values "
                    + "(10,0,0,1,'admin'),(11,1,0,1,'admin'),(12,1,0,1,'admin'),"
                    + "(13,1,0,1,'admin'),(14,1,0,1,'admin')");
                changeData.execute("insert into sf_cnnc_quality_plan_change(change_id,source_plan_id,change_no,del_flag) "
                    + "values (1201,12,'NQP-012-BG-0001','0'),(1202,12,'NQP-012-BG-0002','0'),"
                    + "(1203,12,'NQP-012-BG-0003','1203'),(1301,13,'NQP-013-BG-0001','1301'),"
                    + "(1101,14,'NQP-014-CHANGE-A','0')");
            }
            try (var explain = session.getConnection().createStatement();
                    var result = explain.executeQuery("explain select source_plan_id,change_id,change_no "
                            + "from sf_cnnc_quality_plan_change where del_flag='0' "
                            + "and source_plan_id in (10,11,12,13,14) order by source_plan_id,change_id desc NULLS LAST"))
            {
                assertTrue(result.next());
                assertTrue(result.getString(1).toUpperCase().contains("IDX_SF_CQPC_SOURCE"));
            }
            query = new SfNuclearQualityPlan();
            query.setPlanIds(new Long[] { 10L, 11L, 12L, 13L, 14L });
            Map<Long, SfNuclearQualityPlan> summaries = service.selectNuclearQualityPlanList(query, "admin").stream()
                    .collect(java.util.stream.Collectors.toMap(SfNuclearQualityPlan::getPlanId, value -> value));
            org.junit.jupiter.api.Assertions.assertNull(summaries.get(10L).getHasChange());
            assertEquals("-", summaries.get(10L).getHasChangeLabel());
            assertEquals("-", summaries.get(10L).getRelatedChangeNo());
            assertEquals(0, summaries.get(11L).getHasChange());
            assertEquals("否", summaries.get(11L).getHasChangeLabel());
            assertEquals(1, summaries.get(12L).getHasChange());
            assertEquals("是", summaries.get(12L).getHasChangeLabel());
            assertEquals(List.of("NQP-012-BG-0002", "NQP-012-BG-0001"), summaries.get(12L)
                    .getRelatedChanges().stream().map(SfNuclearQualityPlan.RelatedChange::getChangeNo).toList());
            assertEquals("否", summaries.get(13L).getHasChangeLabel());
            assertEquals(List.of("NQP-014-CHANGE-A"), summaries.get(14L).getRelatedChanges().stream()
                    .map(SfNuclearQualityPlan.RelatedChange::getChangeNo).toList());

            query = new SfNuclearQualityPlan();
            query.setPlanIds(new Long[] { 10L, 11L, 12L, 13L, 14L });
            query.setFilter("BG-0001");
            assertEquals(List.of(12L), service.selectNuclearQualityPlanList(query, "admin").stream()
                    .map(SfNuclearQualityPlan::getPlanId).toList());
            query.setFilter("BG-0003");
            assertTrue(service.selectNuclearQualityPlanList(query, "admin").isEmpty());
            query.setFilter("否");
            assertEquals(Set.of(11L, 13L), service.selectNuclearQualityPlanList(query, "admin").stream()
                    .map(SfNuclearQualityPlan::getPlanId).collect(java.util.stream.Collectors.toSet()));
            query.setFilter("是");
            assertEquals(Set.of(12L, 14L), service.selectNuclearQualityPlanList(query, "admin").stream()
                    .map(SfNuclearQualityPlan::getPlanId).collect(java.util.stream.Collectors.toSet()));
            query.setFilter("-");
            assertTrue(service.selectNuclearQualityPlanList(query, "admin").stream()
                    .map(SfNuclearQualityPlan::getPlanId).toList().contains(10L));

            query = new SfNuclearQualityPlan();
            query.setPlanIds(new Long[] { 10L, 11L, 12L, 13L, 14L });
            query.getParams().put("exportOrderByColumn", "hasChange");
            query.getParams().put("exportDescending", false);
            assertEquals(List.of("-", "否", "否", "是", "是"), service.selectNuclearQualityPlanList(query, "admin").stream()
                    .map(SfNuclearQualityPlan::getHasChangeLabel).toList());
            query.getParams().put("exportOrderByColumn", "relatedChangeNo");
            query.getParams().put("exportDescending", true);
            assertEquals(12L, service.selectNuclearQualityPlanList(query, "admin").getFirst().getPlanId());
        }
    }

    @Test
    void workflowEntryUsesNodeTypeWithoutGrantingPermission()
    {
        assertEquals("处理", com.liangyu.system.enums.WorkflowNodeType.entryLabel(null, null));
        assertEquals("处理", com.liangyu.system.enums.WorkflowNodeType.entryLabel(0, 1L));
        assertEquals("审批", com.liangyu.system.enums.WorkflowNodeType.entryLabel(1, 1L));
        org.junit.jupiter.api.Assertions.assertNull(com.liangyu.system.enums.WorkflowNodeType.entryLabel(2, 1L));
        org.junit.jupiter.api.Assertions.assertNull(com.liangyu.system.enums.WorkflowNodeType.entryLabel(3, 1L));
        org.junit.jupiter.api.Assertions.assertNull(com.liangyu.system.enums.WorkflowNodeType.entryLabel(null, 1L));
    }

    @Test
    void draftsKeepSingleFieldsAndPartialRowsForBothTemplates()
    {
        var stored = draftStore();
        for (int template : List.of(0, 1))
        {
            String rowsKey = template == 0 ? "processRows" : "qualityRows";
            for (String field : template == 0 ? List.of("no", "desc", "notificationPoint1")
                    : List.of("no", "procedure", "pointA"))
            {
                SfNuclearQualityPlan draft = new SfNuclearQualityPlan();
                draft.setTemplateType(template);
                String value = field.equals("no") ? "1.2" : field.contains("Point") || field.equals("pointA") ? "R" : "仅填这一项";
                draft.setFormJson("{\"" + rowsKey + "\":[{\"" + field + "\":\"" + value + "\"},{}]}");
                SfNuclearQualityPlan saved = service.insertNuclearQualityPlan(draft, "tester", 1L);
                assertEquals("", draft.getProductType());
                var rows = com.alibaba.fastjson2.JSON.parseObject(saved.getFormJson()).getJSONArray(rowsKey);
                assertEquals(2, rows.size());
                assertEquals(value, rows.getJSONObject(0).getString(field));
                assertTrue(rows.getJSONObject(1).isEmpty());
                assertEquals("", saved.getProductType());
                assertEquals(1, saved.getStage());
                org.junit.jupiter.api.Assertions.assertNull(saved.getWorkflowInstanceId());
                assertNotNull(stored.get());
            }
        }
        ArgumentCaptor<SfNuclearQualityPlan> inserted = ArgumentCaptor.forClass(SfNuclearQualityPlan.class);
        org.mockito.Mockito.verify(mapper, org.mockito.Mockito.times(6)).insertNuclearQualityPlan(inserted.capture());
        assertTrue(inserted.getAllValues().stream().allMatch(value -> "".equals(value.getProductType())));
        org.mockito.Mockito.verifyNoInteractions(draftWorkflow);
    }

    @Test
    void emptyNewDraftDoesNotWriteOrConsumeCodeButAttachmentAndEditableNumberCount()
    {
        draftStore();
        SfNuclearQualityPlan empty = new SfNuclearQualityPlan();
        empty.setTemplateType(0);
        empty.setPlanNo("系统预置编号");
        empty.setFormJson("{\"data\":{\"draftedBy\":\"历史签字\",\"draftedById\":7},"
                + "\"review\":{\"checkedOpinion\":\"历史意见\"},\"processRows\":[{\"id\":\"uuid\",\"key\":\"row-key\"}]}");
        assertEquals("暂无可暂存的内容", assertThrows(ServiceException.class,
                () -> service.insertNuclearQualityPlan(empty, "tester", 1L)).getMessage());
        org.mockito.Mockito.verify(mapper, org.mockito.Mockito.never()).insertNuclearQualityPlan(any());
        org.mockito.Mockito.verifyNoInteractions(draftCodeService);

        SfNuclearQualityPlan attachmentOnly = new SfNuclearQualityPlan();
        attachmentOnly.setAttachmentJson("[{\"fileName\":\"/quality/a.pdf\"}]");
        assertEquals(1, com.alibaba.fastjson2.JSON.parseArray(service.insertNuclearQualityPlan(
                attachmentOnly, "tester", 1L).getAttachmentJson()).size());
        SfNuclearQualityPlan numberOnly = new SfNuclearQualityPlan();
        numberOnly.setFormJson("{\"data\":{\"qualityPlanNo\":\"手填编号\"}}");
        assertEquals("手填编号", service.insertNuclearQualityPlan(numberOnly, "tester", 1L).getPlanNo());
    }

    @Test
    void draftRejectsInvalidFilledTypePointAndMalformedStorageWithoutWriting()
    {
        draftStore();
        for (int template : List.of(0, 1))
        {
            SfNuclearQualityPlan draft = new SfNuclearQualityPlan();
            draft.setTemplateType(template);
            draft.setPlanTitle("有效内容");
            draft.setProductType("无效产品");
            assertTrue(assertThrows(ServiceException.class,
                    () -> service.insertNuclearQualityPlan(draft, "tester", 1L)).getMessage().contains("不存在"));
            draft.setProductType("长".repeat(101));
            assertEquals("产品类型长度不能超过100个字符", assertThrows(ServiceException.class,
                    () -> service.insertNuclearQualityPlan(draft, "tester", 1L)).getMessage());
            draft.setProductType(null);
            draft.setFormJson(template == 0 ? "{\"processRows\":[{\"notificationPoint1\":\"X\"}]}"
                    : "{\"qualityRows\":[{\"pointA\":\"X\"}]}");
            assertTrue(assertThrows(ServiceException.class,
                    () -> service.insertNuclearQualityPlan(draft, "tester", 1L)).getMessage().contains("只能填R、W、H"));
        }
        SfNuclearQualityPlan malformed = new SfNuclearQualityPlan();
        malformed.setPlanTitle("有效内容");
        malformed.setFormJson("null");
        assertEquals("质量计划正文格式不正确", assertThrows(ServiceException.class,
                () -> service.insertNuclearQualityPlan(malformed, "tester", 1L)).getMessage());
        malformed.setFormJson("{}");
        malformed.setAttachmentJson("{}");
        assertEquals("质量计划附件格式不正确", assertThrows(ServiceException.class,
                () -> service.insertNuclearQualityPlan(malformed, "tester", 1L)).getMessage());
        org.mockito.Mockito.verify(mapper, org.mockito.Mockito.never()).insertNuclearQualityPlan(any());
    }

    @Test
    void existingDraftMayClearEditableFieldsAndVersionWithoutLosingChain()
    {
        var stored = draftStore();
        SfNuclearQualityPlan old = completeDraft(0);
        old.setVersionRootId(3L);
        old.setPreviousPlanId(3L);
        stored.set(old);
        SfNuclearQualityPlan cleared = new SfNuclearQualityPlan();
        cleared.setPlanId(7L);
        cleared.setTemplateType(0);
        cleared.setStage(1);
        cleared.setProductType("");
        cleared.setFormJson("{}");
        cleared.setAttachmentJson("[]");
        assertEquals(1, service.updateNuclearQualityPlan(cleared, "tester", 1L));
        assertEquals("", cleared.getProductType());
        ArgumentCaptor<SfNuclearQualityPlan> updated = ArgumentCaptor.forClass(SfNuclearQualityPlan.class);
        org.mockito.Mockito.verify(mapper).updateNuclearQualityPlan(updated.capture());
        assertEquals("", updated.getValue().getProductType());
        assertEquals("", stored.get().getProductType());
        assertEquals("", stored.get().getProjectName());
        org.junit.jupiter.api.Assertions.assertNull(stored.get().getPlanTitle());
        org.junit.jupiter.api.Assertions.assertNull(stored.get().getRevision());
        assertEquals(3L, stored.get().getVersionRootId());
        assertEquals(3L, stored.get().getPreviousPlanId());
        assertEquals("NQP-7", stored.get().getPlanNo());
        assertEquals("[]", stored.get().getAttachmentJson());
        org.junit.jupiter.api.Assertions.assertNull(com.alibaba.fastjson2.JSON.parseObject(
                stored.get().getFormJson()).getJSONArray("processRows"));
    }

    @Test
    void submitOfPersistedIncompleteDraftCannotBypassCurrentNodeRequirements()
    {
        var stored = draftStore();
        for (int template : List.of(0, 1))
        {
            for (String missing : List.of("project", "title", "type", "revision", "rows", "partial"))
            {
                SfNuclearQualityPlan draft = completeDraft(template);
                switch (missing)
                {
                    case "project" -> draft.setProjectName("");
                    case "title" -> draft.setPlanTitle("");
                    case "type" -> draft.setProductType("");
                    case "revision" -> draft.setRevision("");
                    case "rows" -> draft.setFormJson("{}");
                    case "partial" -> draft.setFormJson(template == 0 ? "{\"processRows\":[{\"desc\":\"半填\"}]}"
                            : "{\"qualityRows\":[{\"procedure\":\"半填\"}]}");
                    default -> throw new IllegalStateException(missing);
                }
                stored.set(draft);
                assertThrows(ServiceException.class,
                        () -> service.submitNuclearQualityPlan(7L, null, "tester", "测试员", 1L, true), missing);
            }
            // 正文开放的审批节点也必须校验已暂存的不完整正文。
            SfNuclearQualityPlan approval = completeDraft(template);
            approval.setWorkflowInstanceId(90L);
            approval.setStage(3);
            approval.setStatus(2);
            approval.setPlanTitle("");
            stored.set(approval);
            assertEquals("请填写计划名称", assertThrows(ServiceException.class,
                    () -> service.submitNuclearQualityPlan(7L, null, "tester", "测试员", 1L, false)).getMessage());
        }
        org.mockito.Mockito.verify(mapper, org.mockito.Mockito.never()).updateNuclearQualityPlan(any());
        org.mockito.Mockito.verify(draftWorkflow, org.mockito.Mockito.never())
                .startWorkflowInstance(org.mockito.ArgumentMatchers.anyInt(), any(), any(), any());
        org.mockito.Mockito.verify(draftWorkflow, org.mockito.Mockito.never())
                .advanceWorkflowInstance(any(), org.mockito.ArgumentMatchers.anyInt(), any(), any(), any(), any(), any(), any());
    }

    @Test
    void runningSaveKeepsStageStatusSignaturesAndOmittedAttachmentsWithoutAdvancing()
    {
        var stored = draftStore();
        SfNuclearQualityPlan old = completeDraft(0);
        old.setStage(2);
        old.setStatus(1);
        old.setWorkflowInstanceId(90L);
        old.setAttachmentJson("[{\"fileName\":\"old.pdf\"}]");
        old.setFormJson("{\"data\":{\"draftedBy\":\"original\",\"draftedById\":5},"
                + "\"review\":{\"approvedOpinion\":\"历史意见\",\"approvedBy\":\"reviewer\"},"
                + "\"processRows\":[{\"desc\":\"半填内容\"}]}");
        stored.set(old);
        SfNuclearQualityPlan incoming = new SfNuclearQualityPlan();
        incoming.setPlanId(7L);
        incoming.setStage(2);
        incoming.setStatus(0);
        assertEquals(1, service.updateNuclearQualityPlan(incoming, "tester", 1L));
        SfNuclearQualityPlan saved = stored.get();
        assertEquals(2, saved.getStage());
        assertEquals(1, saved.getStatus());
        assertEquals(90L, saved.getWorkflowInstanceId());
        assertEquals(old.getAttachmentJson(), saved.getAttachmentJson());
        assertEquals("有效产品", saved.getProductType());
        var form = com.alibaba.fastjson2.JSON.parseObject(saved.getFormJson());
        assertEquals("original", form.getJSONObject("data").getString("draftedBy"));
        assertEquals(5, form.getJSONObject("data").getInteger("draftedById"));
        assertEquals("历史意见", form.getJSONObject("review").getString("approvedOpinion"));
        assertEquals("半填内容", form.getJSONArray("processRows").getJSONObject(0).getString("desc"));
        org.mockito.Mockito.verify(draftWorkflow, org.mockito.Mockito.never())
                .startWorkflowInstance(org.mockito.ArgumentMatchers.anyInt(), any(), any(), any());
        org.mockito.Mockito.verify(draftWorkflow, org.mockito.Mockito.never())
                .advanceWorkflowInstance(any(), org.mockito.ArgumentMatchers.anyInt(), any(), any(), any(), any(), any(), any());
        SfNuclearQualityPlan stale = new SfNuclearQualityPlan();
        stale.setPlanId(7L);
        stale.setStage(1);
        assertTrue(assertThrows(ServiceException.class,
                () -> service.updateNuclearQualityPlan(stale, "tester", 1L)).getMessage().contains("节点已流转"));
    }

    @Test
    void completeFirstSubmitDoesNotRequireFutureOpinionsAndSecondStageStillChecksRows()
    {
        var stored = draftStore();
        SfNuclearQualityPlan draft = completeDraft(0);
        stored.set(draft);
        var instance = new com.liangyu.system.domain.SysWorkflowInstance();
        instance.setInstanceId(90L);
        instance.setCurrentNodeIndex(0);
        instance.setInstanceStatus(0);
        when(draftWorkflow.startWorkflowInstance(org.mockito.ArgumentMatchers.anyInt(), any(), any(), any()))
                .thenReturn(instance);
        when(draftWorkflow.advanceWorkflowInstance(any(), org.mockito.ArgumentMatchers.anyInt(), any(), any(), any(), any(), any(), any()))
                .thenAnswer(invocation -> { instance.setCurrentNodeIndex(1); return instance; });
        SfNuclearQualityPlan submitted = service.submitNuclearQualityPlan(7L, null,
                "tester", "测试员", 1L, true);
        assertEquals(2, submitted.getStage());
        assertEquals(90L, submitted.getWorkflowInstanceId());
        org.mockito.Mockito.verify(draftWorkflow).startWorkflowInstance(
                org.mockito.ArgumentMatchers.anyInt(), any(), any(), any());

        submitted.setFormJson("{\"data\":{\"engineeringFileCode\":\"ENG-7\"},\"processRows\":[{\"desc\":\"半填\"}]}");
        stored.set(submitted);
        assertTrue(assertThrows(ServiceException.class, () -> service.submitNuclearQualityPlan(
                7L, null, "tester", "测试员", 1L, false)).getMessage().contains("序号不能为空"));
        SfNuclearQualityPlan incoming = completeDraft(0);
        incoming.setStage(2);
        incoming.setFormJson("{\"data\":{\"engineeringFileCode\":\"ENG-7\"},\"processRows\":[{\"no\":\"1\"}]}");
        assertTrue(assertThrows(ServiceException.class, () -> service.submitNuclearQualityPlan(
                7L, incoming, "tester", "测试员", 1L, false)).getMessage().contains("工序描述不能为空"));
        org.mockito.Mockito.verify(draftWorkflow, org.mockito.Mockito.times(1))
                .advanceWorkflowInstance(any(), org.mockito.ArgumentMatchers.anyInt(), any(), any(), any(), any(), any(), any());
    }

    @Test
    void partialRunningFormKeepsOmittedRegionsWhileExplicitEmptyArrayClearsRows()
    {
        var stored = draftStore();
        SfNuclearQualityPlan old = completeDraft(0);
        old.setStage(2);
        old.setStatus(1);
        old.setWorkflowInstanceId(90L);
        old.setAttachmentJson("[{\"fileName\":\"old.pdf\"}]");
        old.setFormJson("{\"data\":{\"projectName\":\"原项目\",\"draftedBy\":\"original\"},"
                + "\"modRows\":[{\"scope\":\"修改记录\"}],\"revisionRows\":[{\"rev\":\"A\"}],"
                + "\"qualityRows\":[{\"procedure\":\"其他模板内容\"}],\"customSection\":{\"memo\":\"旧内容\"},"
                + "\"review\":{\"approvedOpinion\":\"历史意见\"},\"processRows\":[{\"no\":\"1\",\"desc\":\"旧明细\"}]}");
        stored.set(old);
        SfNuclearQualityPlan incoming = new SfNuclearQualityPlan();
        incoming.setPlanId(7L);
        incoming.setStage(2);
        incoming.setFormJson("{\"processRows\":[{\"desc\":\"新半填明细\"}]}");
        service.updateNuclearQualityPlan(incoming, "tester", 1L);
        var saved = com.alibaba.fastjson2.JSON.parseObject(stored.get().getFormJson());
        assertEquals("原项目", saved.getJSONObject("data").getString("projectName"));
        assertEquals("original", saved.getJSONObject("data").getString("draftedBy"));
        assertEquals("修改记录", saved.getJSONArray("modRows").getJSONObject(0).getString("scope"));
        assertEquals("A", saved.getJSONArray("revisionRows").getJSONObject(0).getString("rev"));
        assertEquals("其他模板内容", saved.getJSONArray("qualityRows").getJSONObject(0).getString("procedure"));
        assertEquals("旧内容", saved.getJSONObject("customSection").getString("memo"));
        assertEquals("历史意见", saved.getJSONObject("review").getString("approvedOpinion"));
        assertEquals("新半填明细", saved.getJSONArray("processRows").getJSONObject(0).getString("desc"));
        assertEquals(old.getAttachmentJson(), stored.get().getAttachmentJson());

        incoming.setFormJson("{\"processRows\":[]}");
        incoming.setAttachmentJson("[]");
        service.updateNuclearQualityPlan(incoming, "tester", 1L);
        assertTrue(com.alibaba.fastjson2.JSON.parseObject(stored.get().getFormJson()).getJSONArray("processRows").isEmpty());
        assertEquals("[]", stored.get().getAttachmentJson());
    }

    @Test
    void saveStillRejectsMissingAssigneeFinishedAndHistoricalPlans()
    {
        var stored = draftStore();
        SfNuclearQualityPlan old = completeDraft(0);
        old.setWorkflowInstanceId(90L);
        old.setStage(2);
        stored.set(old);
        SfNuclearQualityPlan incoming = completeDraft(0);
        incoming.setStage(2);
        when(draftWorkflow.isCurrentAssignee(any(), any(), any())).thenReturn(false);
        assertTrue(assertThrows(ServiceException.class,
                () -> service.updateNuclearQualityPlan(incoming, "tester", 1L)).getMessage().contains("没有办理人权限"));
        old.setStage(6);
        old.setStatus(3);
        incoming.setStage(6);
        assertEquals("质量计划已完成，不能修改", assertThrows(ServiceException.class,
                () -> service.updateNuclearQualityPlan(incoming, "tester", 1L)).getMessage());
        old.setNextPlanId(8L);
        assertTrue(assertThrows(ServiceException.class,
                () -> service.updateNuclearQualityPlan(incoming, "tester", 1L)).getMessage().contains("历史版本"));
        org.mockito.Mockito.verify(mapper, org.mockito.Mockito.never()).updateNuclearQualityPlan(any());
    }

    @Test
    void onlyCompletedLatestVersionsUpgradeWithoutChangingTheOriginalWorkflow()
    {
        var stored = draftStore();
        var next = new java.util.concurrent.atomic.AtomicReference<SfNuclearQualityPlan>();
        org.mockito.Mockito.doAnswer(invocation -> {
            SfNuclearQualityPlan value = invocation.getArgument(0);
            value.setPlanId(8L);
            next.set(cloneDraft(value));
            return 1;
        }).when(mapper).insertNuclearQualityPlan(any());
        when(mapper.linkNextVersion(any())).thenAnswer(invocation -> {
            SfNuclearQualityPlan linked = invocation.getArgument(0);
            var old = stored.get();
            old.setVersionRootId(linked.getVersionRootId());
            old.setNextPlanId(linked.getNextPlanId());
            return 1;
        });
        org.mockito.Mockito.doAnswer(invocation -> cloneDraft(next.get())).when(service)
                .selectNuclearQualityPlanById(org.mockito.ArgumentMatchers.eq(8L), any(), any());
        var request = new com.liangyu.system.domain.vo.SfNuclearQualityPlanUpgradeRequest();
        request.setRevision("B");
        request.setChangeReason("调整内容");
        for (int template : List.of(0, 1))
        {
            for (int status : List.of(0, 1, 2, 3, 4, 5))
            {
                SfNuclearQualityPlan old = completeDraft(template);
                old.setCreateUserId(1L);
                old.setStatus(status);
                old.setWorkflowInstanceId(status == 0 ? null : 90L);
                old.setAttachmentJson("[{\"fileName\":\"original.pdf\"}]");
                old.setFormJson("{\"data\":{\"coverRev\":\"A\",\"draftedBy\":\"author\"},"
                        + "\"review\":{\"qcBy\":\"reviewer\"},\"revisionRows\":[{\"rev\":\"A\"}]}");
                stored.set(old);
                String originalBody = old.getFormJson();
                org.mockito.Mockito.clearInvocations(mapper);
                if (status != 3)
                {
                    assertFalse(old.getCanUpgrade());
                    assertEquals("仅已完成的质量计划可以升版", assertThrows(ServiceException.class,
                            () -> service.upgradeNuclearQualityPlan(7L, request, "admin", "操作人", 1L)).getMessage());
                    org.mockito.Mockito.verify(mapper, org.mockito.Mockito.never()).insertNuclearQualityPlan(any());
                    org.mockito.Mockito.verify(mapper, org.mockito.Mockito.never()).linkNextVersion(any());
                    assertEquals(originalBody, stored.get().getFormJson());
                    assertEquals(status, stored.get().getStatus());
                    continue;
                }
                assertTrue(old.getCanUpgrade());
                SfNuclearQualityPlan upgraded = service.upgradeNuclearQualityPlan(7L, request, "admin", "操作人", 1L);
                assertEquals(0, upgraded.getStatus());
                assertFalse(upgraded.getCanUpgrade());
                assertEquals(1, upgraded.getStage());
                org.junit.jupiter.api.Assertions.assertNull(upgraded.getWorkflowInstanceId());
                assertEquals(7L, upgraded.getPreviousPlanId());
                assertEquals("B", upgraded.getRevision());
                assertEquals(originalBody, stored.get().getFormJson());
                assertEquals(status, stored.get().getStatus());
                assertEquals(old.getWorkflowInstanceId(), stored.get().getWorkflowInstanceId());
                assertEquals(old.getAttachmentJson(), upgraded.getAttachmentJson());
                assertTrue(com.alibaba.fastjson2.JSON.parseObject(upgraded.getFormJson()).getJSONObject("review").isEmpty());
                assertFalse(stored.get().getCanUpgrade());
                assertTrue(stored.get().getHasHistory());
                assertEquals("仅最新版质量计划可以升版", assertThrows(ServiceException.class,
                        () -> service.upgradeNuclearQualityPlan(7L, request, "admin", "操作人", 1L)).getMessage());
            }
        }
        // 升版自身绝不读取、取消、迁移或推进旧实例。
        org.mockito.Mockito.verifyNoInteractions(draftWorkflow);
        SfNuclearQualityPlan unsaved = new SfNuclearQualityPlan();
        unsaved.setStatus(3);
        assertFalse(unsaved.getCanUpgrade());
        unsaved.setPlanId(7L);
        unsaved.setStatus(null);
        assertFalse(unsaved.getCanUpgrade());
    }

    @Test
    void upgradePreparationIsReadOnlyAndFirstSaveKeepsEditedContent()
    {
        for (int template : List.of(0, 1))
        {
            var stored = draftStore();
            SfNuclearQualityPlan old = completeDraft(template);
            old.setStatus(3); old.setStage(6); old.setWorkflowInstanceId(90L);
            old.setVersionRootId(3L); old.setCreateBy("original");
            old.setFormJson("{\"data\":{\"coverRev\":\"A\",\"draftedBy\":\"old-author\",\"coverDate\":\"2020-01-01\"},"
                    + "\"review\":{\"approvedBy\":\"old-reviewer\"},\"modRows\":[{\"rev\":\"A\"}],\"revisionRows\":[{\"rev\":\"A\"}]}");
            old.setAttachmentJson("[{\"fileName\":\"original.pdf\"}]");
            stored.set(old);
            String originalBody = old.getFormJson();
            var draft = service.prepareNuclearQualityPlanUpgrade(7L, "tester", 2L);
            org.junit.jupiter.api.Assertions.assertNull(draft.getPlanId());
            org.junit.jupiter.api.Assertions.assertNull(draft.getVersionRootId());
            org.junit.jupiter.api.Assertions.assertNull(draft.getWorkflowInstanceId());
            org.junit.jupiter.api.Assertions.assertNull(draft.getCreateBy());
            assertEquals(0, draft.getStatus()); assertEquals(1, draft.getStage());
            assertEquals(old.getAttachmentJson(), draft.getAttachmentJson());
            var form = com.alibaba.fastjson2.JSON.parseObject(draft.getFormJson());
            assertTrue(form.getJSONObject("review").isEmpty());
            if (template == 0) assertFalse(form.getJSONObject("data").containsKey("draftedBy"));
            String rowsKey = template == 0 ? "modRows" : "revisionRows";
            assertEquals(2, form.getJSONArray(rowsKey).size());
            assertEquals("pending-upgrade", form.getJSONArray(rowsKey).getJSONObject(1).getString("id"));
            org.mockito.Mockito.verify(mapper, org.mockito.Mockito.never()).selectNuclearQualityPlanByIdForUpdate(any());
            org.mockito.Mockito.verify(mapper, org.mockito.Mockito.never()).insertNuclearQualityPlan(any());
            org.mockito.Mockito.verify(mapper, org.mockito.Mockito.never()).linkNextVersion(any());
            assertEquals(originalBody, stored.get().getFormJson());
            org.junit.jupiter.api.Assertions.assertNull(stored.get().getNextPlanId());

            form.getJSONObject("data").put("projectName", "编辑后的项目");
            form.getJSONObject("data").put("coverDate", "2026-11-09");
            form.getJSONObject("data").put("draftedBy", "forged-signature");
            form.getJSONObject("review").put("approvedBy", "forged-review");
            var record = form.getJSONArray(rowsKey).getJSONObject(1);
            record.put("content", "编辑后的更改内容"); record.put("section", "新章节");
            record.put("person", "forged-person"); record.put("date", "1999-01-01");
            draft.setFormJson(form.toJSONString());
            draft.setProjectName("编辑后的项目"); draft.setPlanTitle("编辑后的计划");
            draft.setAttachmentJson("[{\"fileName\":\"edited.pdf\"}]");
            draft.setPlanId(999L); draft.setWorkflowInstanceId(999L); draft.setNextPlanId(999L);
            draft.setTemplateType(1 - template); draft.setStatus(3); draft.setStage(6);
            var request = new com.liangyu.system.domain.vo.SfNuclearQualityPlanUpgradeRequest();
            request.setRevision("B"); request.setChangeReason("保存时的原因"); request.setDraft(draft);
            when(mapper.linkNextVersion(any())).thenReturn(1);
            org.mockito.Mockito.clearInvocations(mapper);
            service.upgradeNuclearQualityPlan(7L, request, "tester", "办理人", 2L);
            var saved = stored.get();
            assertEquals(template, saved.getTemplateType());
            assertEquals("编辑后的项目", saved.getProjectName()); assertEquals("编辑后的计划", saved.getPlanTitle());
            assertEquals(draft.getAttachmentJson(), saved.getAttachmentJson());
            assertEquals(3L, saved.getVersionRootId()); assertEquals(7L, saved.getPreviousPlanId());
            org.junit.jupiter.api.Assertions.assertNull(saved.getNextPlanId());
            org.junit.jupiter.api.Assertions.assertNull(saved.getWorkflowInstanceId());
            assertEquals("tester", saved.getCreateBy()); assertEquals(0, saved.getStatus()); assertEquals(1, saved.getStage());
            var savedForm = com.alibaba.fastjson2.JSON.parseObject(saved.getFormJson());
            assertTrue(savedForm.getJSONObject("review").isEmpty());
            org.junit.jupiter.api.Assertions.assertNull(savedForm.getJSONObject("data").getString("coverDate"));
            if (template == 0) assertFalse(savedForm.getJSONObject("data").containsKey("draftedBy"));
            assertEquals(2, savedForm.getJSONArray(rowsKey).size());
            var savedRecord = savedForm.getJSONArray(rowsKey).getJSONObject(1);
            assertEquals("B", savedRecord.getString("rev"));
            assertEquals("保存时的原因", savedRecord.getString("reason"));
            assertEquals("办理人", savedRecord.getString("person"));
            assertEquals("编辑后的更改内容", savedRecord.getString("content"));
            assertEquals("新章节", savedRecord.getString("section"));
            assertFalse("pending-upgrade".equals(savedRecord.getString("id")));
            assertFalse("1999-01-01".equals(savedRecord.getString("date")));
            assertEquals("A", savedForm.getJSONArray(rowsKey).getJSONObject(0).getString("rev"));
            assertEquals(originalBody, old.getFormJson());
            org.mockito.Mockito.verify(mapper).insertNuclearQualityPlan(any());
            org.mockito.Mockito.verify(mapper).linkNextVersion(any());
            org.mockito.Mockito.verifyNoInteractions(draftWorkflow, draftCodeService);
            org.mockito.Mockito.clearInvocations(mapper);
        }
    }

    @Test
    void preparedUpgradeRechecksEligibilityAndValidatesBeforeWriting()
    {
        var stored = draftStore();
        var old = completeDraft(0); old.setStatus(3); stored.set(old);
        var draft = service.prepareNuclearQualityPlanUpgrade(7L, "admin", 1L);
        var request = new com.liangyu.system.domain.vo.SfNuclearQualityPlanUpgradeRequest();
        request.setRevision("B"); request.setChangeReason("调整"); request.setDraft(draft);
        old.setNextPlanId(8L);
        assertEquals("仅最新版质量计划可以升版", assertThrows(ServiceException.class,
                () -> service.upgradeNuclearQualityPlan(7L, request, "admin", "操作人", 1L)).getMessage());
        assertThrows(ServiceException.class, () -> service.prepareNuclearQualityPlanUpgrade(7L, "admin", 1L));
        old.setNextPlanId(null); old.setStatus(2);
        assertThrows(ServiceException.class, () -> service.prepareNuclearQualityPlanUpgrade(7L, "admin", 1L));
        old.setStatus(3);
        for (String reason : List.of("", " ", "原".repeat(2001)))
        {
            request.setChangeReason(reason);
            assertThrows(ServiceException.class, () -> service.upgradeNuclearQualityPlan(7L, request, "admin", "操作人", 1L));
        }
        request.setChangeReason("调整"); request.setRevision(" ");
        assertThrows(ServiceException.class, () -> service.upgradeNuclearQualityPlan(7L, request, "admin", "操作人", 1L));
        request.setRevision("B"); draft.setFormJson("{\"processRows\":[{\"notificationPoint1\":\"非法\"}]}");
        assertThrows(ServiceException.class, () -> service.upgradeNuclearQualityPlan(7L, request, "admin", "操作人", 1L));
        org.mockito.Mockito.verify(mapper, org.mockito.Mockito.never()).insertNuclearQualityPlan(any());
        org.mockito.Mockito.verify(mapper, org.mockito.Mockito.never()).linkNextVersion(any());
    }

    @Test
    void upgradeRequiresCompletionAndAUniqueRevision()
    {
        var stored = draftStore();
        SfNuclearQualityPlan old = completeDraft(0);
        old.setCreateUserId(2L);
        stored.set(old);
        var request = new com.liangyu.system.domain.vo.SfNuclearQualityPlanUpgradeRequest();
        request.setRevision("B"); request.setChangeReason("调整");
        assertEquals("仅已完成的质量计划可以升版", assertThrows(ServiceException.class,
                () -> service.upgradeNuclearQualityPlan(7L, request, "admin", "操作人", 1L)).getMessage());
        old.setCreateUserId(1L);
        old.setStatus(3);
        request.setRevision("A");
        assertTrue(assertThrows(ServiceException.class,
                () -> service.upgradeNuclearQualityPlan(7L, request, "admin", "操作人", 1L)).getMessage().contains("不能重复"));
        request.setRevision("B");
        when(mapper.countVersionRevision(any())).thenReturn(1);
        assertTrue(assertThrows(ServiceException.class,
                () -> service.upgradeNuclearQualityPlan(7L, request, "admin", "操作人", 1L)).getMessage().contains("不能重复"));
        org.mockito.Mockito.verify(mapper, org.mockito.Mockito.never()).insertNuclearQualityPlan(any());
    }

    @Test
    void runningOldVersionCanSaveAndSubmitUsingItsOriginalIdentity()
    {
        for (int template : List.of(0, 1))
        {
            var stored = draftStore();
            SfNuclearQualityPlan old = completeDraft(template);
            old.setStatus(1); old.setStage(2); old.setWorkflowInstanceId(90L);
            old.setVersionRootId(7L); old.setNextPlanId(8L);
            old.setFormJson(template == 0 ? "{\"data\":{\"coverRev\":\"A\"},\"processRows\":[{\"no\":\"1\",\"desc\":\"原工序\"}]}"
                    : "{\"data\":{\"rev\":\"A\"},\"revisionRows\":[{\"rev\":\"A\"}],\"qualityRows\":[{\"no\":\"1\",\"procedure\":\"原工序\"}]}");
            old.setRevision("日期Date"); // 旧实体污染不能覆盖正文的 A，更不能接受客户端伪造版次。
            stored.set(old);
            var instance = new com.liangyu.system.domain.SysWorkflowInstance();
            instance.setInstanceId(90L); instance.setInstanceStatus(0); instance.setCurrentNodeIndex(1);
            instance.setCurrentNodeCode("PROCESS_PREPARATION");
            when(draftWorkflow.selectWorkflowInstanceById(90L)).thenReturn(instance);
            SfNuclearQualityPlan incoming = completeDraft(template);
            incoming.setStage(2); incoming.setRevision("伪造版次");
            incoming.setVersionRootId(999L); incoming.setNextPlanId(999L); incoming.setWorkflowInstanceId(999L);
            incoming.setFormJson(template == 0 ? "{\"data\":{\"engineeringFileCode\":\"ENG-7\",\"coverRev\":\"伪造\"},\"processRows\":[{\"no\":\"1\",\"desc\":\"新工序\"}]}"
                    : "{\"data\":{\"rev\":\"伪造\"},\"revisionRows\":[{\"rev\":\"伪造\"}],\"qualityRows\":[{\"no\":\"1\",\"procedure\":\"新工序\"}]}");
            assertEquals(1, service.updateNuclearQualityPlan(incoming, "tester", 1L));
            assertEquals("A", stored.get().getRevision());
            assertEquals(90L, stored.get().getWorkflowInstanceId());
            assertEquals(7L, stored.get().getVersionRootId());
            assertEquals(8L, stored.get().getNextPlanId());
            var body = com.alibaba.fastjson2.JSON.parseObject(stored.get().getFormJson());
            assertEquals("A", body.getJSONObject("data").getString(template == 0 ? "coverRev" : "rev"));
            if (template == 1) assertEquals("A", body.getJSONArray("revisionRows").getJSONObject(0).getString("rev"));
            when(draftWorkflow.advanceWorkflowInstance(any(), org.mockito.ArgumentMatchers.anyInt(), any(), any(), any(), any(), any(), any()))
                    .thenAnswer(invocation -> { instance.setCurrentNodeIndex(2); return instance; });
            var factsFlushed = new java.util.concurrent.atomic.AtomicBoolean(false);
            org.mockito.Mockito.doAnswer(invocation -> {
                Object result = ((java.util.function.Supplier<?>) invocation.getArgument(3)).get();
                factsFlushed.set(true);
                return result;
            }).when(draftWorkflow).withLockedWorkflowInstance(any(), any(), any(), any());
            when(draftWorkflow.selectWorkflowLogsByInstanceId(90L)).thenAnswer(invocation -> {
                assertTrue(factsFlushed.get(), "签批必须在批量流程上下文落库并退出读快照后刷新");
                return List.of(com.liangyu.system.utils.NuclearQualityPlanWorkflowSignaturesTest.log(1,
                        com.liangyu.system.utils.NuclearQualityPlanWorkflowSignatures.PREPARATION, 1, 1));
            });
            var submitted = service.submitNuclearQualityPlan(7L, null, "tester", "测试员", 1L, false);
            var savedSignatures = com.alibaba.fastjson2.JSON.parseObject(stored.get().getFormJson()).getJSONObject("data").getJSONObject("workflowSignatures");
            assertEquals("人员1", savedSignatures.getJSONArray("PROCESS_PREPARATION").getJSONObject(0).getString("userName"));
            assertEquals("2026-11-12", savedSignatures.getJSONArray("PROCESS_PREPARATION").getJSONObject(0).getString("handledDate"));
            assertEquals(90L, submitted.getWorkflowInstanceId());
            assertEquals(3, submitted.getStage());
            assertEquals("A", submitted.getRevision());
            assertEquals(8L, submitted.getNextPlanId());
            org.mockito.Mockito.verify(draftWorkflow, org.mockito.Mockito.never())
                    .startWorkflowInstance(org.mockito.ArgumentMatchers.anyInt(), any(), any(), any());
        }
    }

    @Test
    void oldVersionDetailKeepsItsFrozenWorkflowAndActualAssigneePermissions()
    {
        var stored = draftStore();
        var old = completeDraft(0);
        old.setNextPlanId(8L); old.setVersionRootId(7L); old.setWorkflowInstanceId(90L);
        old.setStatus(1); old.setStage(2);
        stored.set(old);
        var instance = new com.liangyu.system.domain.SysWorkflowInstance();
        instance.setInstanceId(90L); instance.setInstanceStatus(0); instance.setCurrentNodeIndex(1);
        instance.setCurrentNodeRound(1); instance.setCurrentNodeCode("PROCESS_PREPARATION");
        instance.setCurrentNodeName("旧流程编制");
        instance.setConfigSnapshot("{\"nodes\":[{\"nodeCode\":\"IMPORT_DISTRIBUTION\",\"name\":\"旧流程分发\",\"type\":0,\"signMode\":0},"
                + "{\"nodeCode\":\"PROCESS_PREPARATION\",\"name\":\"旧流程编制\",\"type\":0,\"signMode\":0,\"actions\":[\"submit\"]}]}");
        when(draftWorkflow.selectWorkflowInstanceById(90L)).thenReturn(instance);
        org.mockito.Mockito.doCallRealMethod().when(service).selectNuclearQualityPlanById(any(), any(), any());
        var detail = service.selectNuclearQualityPlanById(7L, 1L, "admin");
        assertTrue(detail.getHistorical());
        assertTrue(detail.getCanOperate());
        assertFalse(detail.getCanUpgrade());
        assertEquals("旧流程编制", detail.getCurrentNodeName());
        assertEquals("旧流程编制", detail.getWorkflowNodes().getJSONObject(1).getString("name"));
        when(draftWorkflow.isCurrentAssignee(any(), any(), any())).thenReturn(false);
        assertFalse(service.selectNuclearQualityPlanById(7L, 2L, "other").getCanOperate());
        instance.setInstanceStatus(1);
        when(draftWorkflow.isCurrentAssignee(any(), any(), any())).thenReturn(true);
        assertFalse(service.selectNuclearQualityPlanById(7L, 1L, "admin").getCanOperate());
        org.mockito.Mockito.verify(draftWorkflow, org.mockito.Mockito.never()).ensureEnabledWorkflowSnapshot(any(), any());
    }

    @Test
    void oldDraftsAndEndedInstancesCannotBeEditedOrStartedAgain()
    {
        var stored = draftStore();
        SfNuclearQualityPlan old = completeDraft(0);
        old.setNextPlanId(8L); old.setVersionRootId(7L);
        stored.set(old);
        SfNuclearQualityPlan incoming = completeDraft(0);
        assertTrue(assertThrows(ServiceException.class, () -> service.updateNuclearQualityPlan(incoming, "tester", 1L))
                .getMessage().contains("历史版本"));
        assertTrue(assertThrows(ServiceException.class, () -> service.submitNuclearQualityPlan(7L, null, "tester", "测试员", 1L, true))
                .getMessage().contains("历史版本"));
        old.setWorkflowInstanceId(90L); old.setStatus(1); old.setStage(2);
        var instance = new com.liangyu.system.domain.SysWorkflowInstance();
        instance.setInstanceId(90L);
        when(draftWorkflow.selectWorkflowInstanceById(90L)).thenReturn(instance);
        for (int status : List.of(1, 2, 3, 4))
        {
            instance.setInstanceStatus(status);
            assertTrue(assertThrows(ServiceException.class, () -> service.updateNuclearQualityPlan(incoming, "tester", 1L))
                    .getMessage().contains("历史版本"));
        }
        instance.setInstanceStatus(0);
        when(draftWorkflow.isCurrentAssignee(any(), any(), any())).thenReturn(false);
        incoming.setStage(2);
        assertTrue(assertThrows(ServiceException.class, () -> service.updateNuclearQualityPlan(incoming, "tester", 2L))
                .getMessage().contains("没有办理人权限"));
        org.mockito.Mockito.verify(mapper, org.mockito.Mockito.never()).updateNuclearQualityPlan(any());
    }

    @Test
    void historyUsesBatchWorkflowPermissionsAndNeverStartsOldDrafts()
    {
        draftStore();
        var running = completeDraft(0); running.setNextPlanId(8L); running.setWorkflowInstanceId(90L); running.setStatus(1);
        var draft = completeDraft(0); draft.setNextPlanId(8L);
        var finished = completeDraft(0); finished.setNextPlanId(8L); finished.setStatus(3); finished.setWorkflowInstanceId(91L);
        var rows = List.of(running, draft, finished);
        when(mapper.selectNuclearQualityPlanById(8L)).thenReturn(completeDraft(0));
        when(mapper.selectVersionHistory(8L)).thenReturn(rows);
        org.mockito.Mockito.doAnswer(invocation -> {
            java.util.function.Predicate<SfNuclearQualityPlan> blocked = invocation.getArgument(4);
            java.util.function.BiConsumer<SfNuclearQualityPlan, Boolean> setPermission = invocation.getArgument(5);
            for (var row : rows) setPermission.accept(row, !blocked.test(row));
            return null;
        }).when(draftWorkflow).fillWorkflowListPermissions(any(), any(), any(), any(), any(), any());
        assertEquals(rows, service.selectVersionHistory(8L, 1L));
        assertTrue(running.getCanOperate());
        assertFalse(draft.getCanOperate());
        assertFalse(finished.getCanOperate());
        org.mockito.Mockito.verify(draftWorkflow).fillWorkflowListPermissions(
                org.mockito.ArgumentMatchers.eq(0), org.mockito.ArgumentMatchers.same(rows), org.mockito.ArgumentMatchers.eq(1L), any(), any(), any());
        org.mockito.Mockito.verify(draftWorkflow, org.mockito.Mockito.never()).selectWorkflowInstanceById(any());
    }

    private com.liangyu.system.service.ISysWorkflowInstanceService draftWorkflow;
    private com.liangyu.system.service.ISysFormCodeService draftCodeService;

    /** 模拟持久层回读和当前办理人，只在内存验证草稿/提交边界，不连接业务库或创建真实待办。 */
    private java.util.concurrent.atomic.AtomicReference<SfNuclearQualityPlan> draftStore()
    {
        var stored = new java.util.concurrent.atomic.AtomicReference<SfNuclearQualityPlan>();
        var templates = mock(com.liangyu.system.mapper.SfWitnessPointTemplateMapper.class);
        when(templates.countActiveTemplatesByProductType("有效产品")).thenReturn(1);
        draftWorkflow = mock(com.liangyu.system.service.ISysWorkflowInstanceService.class);
        // 模拟锁和读快照的执行边界，而不是让 Mockito 默认返回 null 跳过整个业务回调。
        when(draftWorkflow.withLockedWorkflowInstance(any(), any(), any(), any()))
                .thenAnswer(invocation -> ((java.util.function.Supplier<?>) invocation.getArgument(3)).get());
        when(draftWorkflow.withWorkflowReadSnapshot(any(), any()))
                .thenAnswer(invocation -> ((java.util.function.Supplier<?>) invocation.getArgument(1)).get());
        when(draftWorkflow.isCurrentAssignee(any(), any(), any())).thenReturn(true);
        draftCodeService = mock(com.liangyu.system.service.ISysFormCodeService.class);
        when(draftCodeService.nextCode(any(), any())).thenReturn("NQP-AUTO");
        org.springframework.test.util.ReflectionTestUtils.setField(service, "witnessPointTemplateMapper", templates);
        org.springframework.test.util.ReflectionTestUtils.setField(service, "workflowInstanceService", draftWorkflow);
        org.springframework.test.util.ReflectionTestUtils.setField(service, "formCodeService", draftCodeService);
        if (!org.mockito.Mockito.mockingDetails(service).isSpy()) service = org.mockito.Mockito.spy(service);
        org.mockito.Mockito.doAnswer(invocation -> cloneDraft(stored.get())).when(service)
                .selectNuclearQualityPlanById(any(), any(), any());
        when(mapper.selectNuclearQualityPlanById(any())).thenAnswer(invocation -> cloneDraft(stored.get()));
        when(mapper.selectNuclearQualityPlanByIdForUpdate(any())).thenAnswer(invocation -> cloneDraft(stored.get()));
        org.mockito.Mockito.doAnswer(invocation -> {
            SfNuclearQualityPlan value = invocation.getArgument(0);
            value.setPlanId(7L);
            stored.set(cloneDraft(value));
            return 1;
        }).when(mapper).insertNuclearQualityPlan(any());
        org.mockito.Mockito.doAnswer(invocation -> {
            stored.set(cloneDraft(invocation.getArgument(0)));
            return 1;
        }).when(mapper).updateNuclearQualityPlan(any());
        return stored;
    }

    /** 复制模拟持久层快照，防止测试对象引用共享掩盖保存前的意外修改。 */
    private SfNuclearQualityPlan cloneDraft(SfNuclearQualityPlan value)
    {
        if (value == null) return null;
        SfNuclearQualityPlan copy = new SfNuclearQualityPlan();
        org.springframework.beans.BeanUtils.copyProperties(value, copy);
        return copy;
    }

    @Test
    void savedCgnBodyRevisionOverridesStaleAliasesAndRejectsForgedApprovalDate()
    {
        var stored = draftStore();
        SfNuclearQualityPlan old = completeDraft(0); stored.set(old);
        SfNuclearQualityPlan incoming = completeDraft(0);
        incoming.setRevision("日期 Date");
        incoming.setFormJson("{\"data\":{\"coverRev\":\"C\",\"qualityPlanRev\":\"日期Date\",\"coverDate\":\"2026-11-10\"},"
                + "\"processRows\":[{\"no\":\"1\",\"desc\":\"工序\"}]}");
        assertEquals(1, service.updateNuclearQualityPlan(incoming, "tester", 1L));
        assertEquals("C", stored.get().getRevision());
        var data = com.alibaba.fastjson2.JSON.parseObject(stored.get().getFormJson()).getJSONObject("data");
        assertEquals("C", data.getString("coverRev"));
        assertEquals("C", data.getString("qualityPlanRev"));
        org.junit.jupiter.api.Assertions.assertNull(data.getString("coverDate"));
    }

    @Test
    void importedCgnHeadersCannotCreateARevision()
    {
        var data = new com.alibaba.fastjson2.JSONObject();
        org.springframework.test.util.ReflectionTestUtils.invokeMethod(service, "fillCgnData", data,
                List.of(List.of("版本 Rev", "日期 Date", "编写 Drafted by")));
        assertFalse(data.containsKey("qualityPlanRev"));
        assertFalse(data.containsKey("coverRev"));
    }

    private SfNuclearQualityPlan completeDraft(int template)
    {
        SfNuclearQualityPlan value = new SfNuclearQualityPlan();
        value.setPlanId(7L);
        value.setTemplateType(template);
        value.setProjectName("项目");
        value.setPlanTitle("计划");
        value.setProductType("有效产品");
        value.setPlanNo("NQP-7");
        value.setRevision("A");
        value.setStatus(0);
        value.setStage(1);
        value.setDelFlag("0");
        value.setFormJson(template == 0 ? "{\"data\":{\"engineeringFileCode\":\"ENG-7\"},\"processRows\":[{\"no\":\"1\",\"desc\":\"工序\"}]}"
                : "{\"qualityRows\":[{\"no\":\"1\",\"procedure\":\"工序\"}]}");
        return value;
    }

    private SfNuclearQualityPlanCurrentViewExportRequest request(CurrentViewExportScope scope,
            List<ExportViewColumn> columns)
    {
        SfNuclearQualityPlanCurrentViewExportRequest request = new SfNuclearQualityPlanCurrentViewExportRequest();
        request.setScope(scope);
        request.setView(view(columns));
        return request;
    }

    private ExportViewSnapshot view(List<ExportViewColumn> columns)
    {
        ExportViewSnapshot view = new ExportViewSnapshot();
        view.setTableName("plan-nuclear-quality-plan");
        view.setColumns(columns);
        return view;
    }

    private ExportViewColumn column(String key, int width)
    {
        ExportViewColumn column = new ExportViewColumn();
        column.setColumnKey(key);
        column.setWidth(width);
        return column;
    }

    private SfNuclearQualityPlan plan(Long id, String title)
    {
        SfNuclearQualityPlan plan = new SfNuclearQualityPlan();
        plan.setPlanId(id);
        plan.setPlanTitle(title);
        return plan;
    }

    private SfCnncQualityPlanChange changeLink(Long changeId, Long sourcePlanId, String changeNo)
    {
        SfCnncQualityPlanChange change = new SfCnncQualityPlanChange();
        change.setChangeId(changeId);
        change.setSourcePlanId(sourcePlanId);
        change.setChangeNo(changeNo);
        return change;
    }
}
