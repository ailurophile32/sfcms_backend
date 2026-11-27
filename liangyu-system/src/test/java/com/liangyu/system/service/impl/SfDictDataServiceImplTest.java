package com.liangyu.system.service.impl;

import static java.nio.charset.StandardCharsets.UTF_8;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.mockStatic;

import java.io.InputStream;
import java.lang.reflect.Field;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import com.liangyu.common.exception.ServiceException;
import com.liangyu.system.domain.SfDictData;
import com.liangyu.system.domain.SfDictType;
import com.liangyu.system.mapper.SfDictDataMapper;
import com.liangyu.system.mapper.SfDictTypeMapper;
import com.liangyu.common.utils.SecurityUtils;

/**
 * 业务字典引用保护与主表审计同步回归测试。
 *
 * 功能职责：验证已引用字典项禁止删除、未引用字典项允许删除，并锁定计划台账引用 SQL 契约。
 * 输入：模拟字典项、引用计数和 Mapper XML。
 * 输出：引用保护、主表审计同步与事务回滚断言。
 * 约束：仅使用模拟依赖和内存数据库，不连接业务数据库。
 */
class SfDictDataServiceImplTest
{
    private SfDictDataServiceImpl service;

    private SfDictDataMapper mapper;
    private SfDictTypeMapper typeMapper;

    @BeforeEach
    void setUp() throws Exception
    {
        service = new SfDictDataServiceImpl();
        mapper = mock(SfDictDataMapper.class);
        Field field = SfDictDataServiceImpl.class.getDeclaredField("dictDataMapper");
        field.setAccessible(true);
        field.set(service, mapper);
        typeMapper = mock(SfDictTypeMapper.class);
        Field typeField = SfDictDataServiceImpl.class.getDeclaredField("dictTypeMapper");
        typeField.setAccessible(true);
        typeField.set(service, typeMapper);
        when(typeMapper.updateDictTypeAudit(anyLong(), any())).thenReturn(1);
        when(typeMapper.selectDictTypeByIdForUpdate(anyLong())).thenAnswer(call -> {
            SfDictType type = new SfDictType();
            type.setDictId(call.getArgument(0));
            type.setDictName("测试字典");
            type.setDictType("test");
            return type;
        });
        when(mapper.selectDictDataByCodes(any())).thenAnswer(call -> {
            List<Long> codes = call.getArgument(0);
            return codes.stream().map(mapper::selectDictDataById).filter(java.util.Objects::nonNull).toList();
        });
        when(mapper.selectUsedDictCodes(any())).thenAnswer(call -> {
            List<Long> codes = call.getArgument(0);
            return codes.stream().filter(code -> mapper.countDictDataUsage(code) > 0).toList();
        });
    }

    @Test
    void referencedItemCannotBeDeleted()
    {
        Long[] ids = {8L};
        SfDictData data = dictData();
        when(mapper.selectDictDataById(8L)).thenReturn(data);
        when(mapper.countDictDataUsage(8L)).thenReturn(1);

        ServiceException error = assertThrows(ServiceException.class,
            () -> service.deleteDictDataByIds(ids));

        assertEquals("北京华电万方已被使用，无法删除", error.getMessage());
        verify(mapper, never()).deleteDictDataByIds(ids);
        verify(typeMapper, never()).updateDictTypeAudit(anyLong(), any());
    }

    /** 执行真实聚合SQL，覆盖跨页规模、停用项、软删、文本值与超出JS精度的数字。 */
    @Test
    void defaultsAggregateWholeDictionaryWithoutLoadingRows() throws Exception
    {
        var source = new org.apache.ibatis.datasource.unpooled.UnpooledDataSource("org.h2.Driver",
            "jdbc:h2:mem:dict_defaults;MODE=MySQL", "sa", "");
        var config = new org.apache.ibatis.session.Configuration(new org.apache.ibatis.mapping.Environment(
            "test", new org.apache.ibatis.transaction.jdbc.JdbcTransactionFactory(), source));
        String resource = "mapper/system/SfDictDataMapper.xml";
        try (var input = getClass().getClassLoader().getResourceAsStream(resource))
        {
            // H2 默认文本比较为确定性；它不支持 PG 的列排序规则语法。
            // 此用例仅验证聚合数值，真实 ICU/正则行为另在原生 PG 演练核验。
            String fixtureXml = new String(input.readAllBytes(), UTF_8).replace(" COLLATE \"C\"", "");
            new org.apache.ibatis.builder.xml.XMLMapperBuilder(new java.io.StringReader(fixtureXml), config,
                    resource, config.getSqlFragments()).parse();
        }
        try (var session = new org.apache.ibatis.session.SqlSessionFactoryBuilder().build(config).openSession(true);
             var statement = session.getConnection().createStatement())
        {
            statement.execute("create table sf_dict_data(dict_id bigint, dict_value varchar(100), del_flag varchar(20), status varchar(1))");
            statement.execute("insert into sf_dict_data select 7, cast(x as varchar), '0', '0' from system_range(1,117)");
            statement.execute("insert into sf_dict_data values (7,'9007199254740993','0','1'), (7,'text','0','0'), (7,'9999999999999999','1','0'), (8,'9999999999999999','0','0')");
            var actualMapper = session.getMapper(SfDictDataMapper.class);
            var summary = actualMapper.selectDictDataDefaults(7L);
            assertEquals(119L, ((Number) summary.get("itemCount")).longValue());
            // 软删项仍占用唯一索引，最大值须计入，否则新增默认值会与历史记录冲突。
            assertEquals("9999999999999999", new java.math.BigInteger((String) summary.get("maxValue")).toString());
            var empty = actualMapper.selectDictDataDefaults(99L);
            assertEquals(0L, ((Number) empty.get("itemCount")).longValue());
            assertEquals("0", empty.get("maxValue"));
        }
    }

    @Test
    void unreferencedItemCanBeDeleted()
    {
        Long[] ids = {8L};
        when(mapper.selectDictDataById(8L)).thenReturn(dictData());
        when(mapper.countDictDataUsage(8L)).thenReturn(0);
        when(mapper.deleteDictDataByIds(ids)).thenReturn(1);

        try (var security = mockStatic(SecurityUtils.class))
        {
            security.when(SecurityUtils::getUsername).thenReturn("admin");
            assertEquals(1, service.deleteDictDataByIds(ids));
            verify(typeMapper).updateDictTypeAudit(7L, "admin");
        }
    }

    @Test
    void insertTouchesParentUsingImportOperator()
    {
        SfDictData data = dictData();
        data.setCreateBy("importer");
        when(mapper.insertDictData(data)).thenReturn(1);

        assertEquals(1, service.insertDictData(data));
        verify(typeMapper).updateDictTypeAudit(7L, "importer");
    }

    @Test
    void importedDictionaryTypeRejectsEquivalentEnabledLabels()
    {
        SfDictType type = new SfDictType();
        type.setDictId(7L);
        type.setDictType("plan_process");
        when(typeMapper.selectDictTypeById(7L)).thenReturn(type);
        when(typeMapper.selectDictTypeByIdForUpdate(7L)).thenReturn(type);
        SfDictData existing = dictData();
        existing.setDictCode(9L);
        existing.setStatus("0");
        existing.setDictLabel("转子动平衡,超速,油漆");
        when(mapper.selectDictDataList(any())).thenReturn(List.of(existing));
        SfDictData candidate = dictData();
        candidate.setDictCode(null);
        candidate.setStatus("0");
        candidate.setDictLabel("转子动平衡、超速，油漆");

        assertThrows(ServiceException.class, () -> service.insertDictData(candidate));
        verify(typeMapper).selectDictTypeByIdForUpdate(7L);
        verify(mapper, never()).insertDictData(any());
    }

    @Test
    void enablingEquivalentLabelIsRejected()
    {
        SfDictType type = new SfDictType();
        type.setDictId(7L);
        type.setDictType("plan_process");
        when(typeMapper.selectDictTypeById(7L)).thenReturn(type);
        when(typeMapper.selectDictTypeByIdForUpdate(7L)).thenReturn(type);
        SfDictData old = dictData();
        old.setStatus("1");
        old.setDictLabel("转子动平衡、超速，油漆");
        when(mapper.selectDictDataById(8L)).thenReturn(old);
        SfDictData existing = dictData();
        existing.setDictCode(9L);
        existing.setStatus("0");
        existing.setDictLabel("转子动平衡,超速,油漆");
        when(mapper.selectDictDataList(any())).thenReturn(List.of(old, existing));
        SfDictData patch = new SfDictData();
        patch.setDictCode(8L);
        patch.setStatus("0");

        assertThrows(ServiceException.class, () -> service.updateDictData(patch));
        verify(mapper, never()).updateDictData(any());
    }

    /** 同批名称规范化去重，已有名称复用；超过 long 的合法数字编码仍连续分配。 */
    @Test
    void confirmedImportReadsDictionaryOnceAndOnlyCreatesMissingNames()
    {
        SfDictType type = new SfDictType();
        type.setDictId(7L);
        type.setStatus("0");
        when(typeMapper.selectDictTypeByTypeForUpdate("plan_process")).thenReturn(type);
        SfDictData existing = dictData();
        existing.setDictLabel("已有工序");
        existing.setDictValue("9223372036854775808");
        existing.setDictSort(4L);
        existing.setStatus("0");
        when(mapper.selectDictDataList(any())).thenReturn(List.of(existing));
        when(mapper.insertDictData(any())).thenReturn(1);

        List<SfDictData> created = service.createMissingImportItems("plan_process",
            List.of("已有 工序", "转子（总装）", "转子(总装)", "检查"), "importer");

        assertEquals(List.of("转子(总装)", "检查"), created.stream().map(SfDictData::getDictLabel).toList());
        assertEquals(List.of("9223372036854775809", "9223372036854775810"),
            created.stream().map(SfDictData::getDictValue).toList());
        assertEquals(List.of(5L, 6L), created.stream().map(SfDictData::getDictSort).toList());
        var order = org.mockito.Mockito.inOrder(typeMapper, mapper);
        order.verify(typeMapper).selectDictTypeByTypeForUpdate("plan_process");
        order.verify(mapper).selectDictDataList(any());
        verify(mapper, org.mockito.Mockito.times(2)).insertDictData(any());
        verify(typeMapper).updateDictTypeAudit(7L, "importer");
        verify(typeMapper, never()).selectDictTypeByIdForUpdate(anyLong());
    }

    /** 已删除项占用的高位存储值仍受唯一索引约束，自动编码须跳过；并发冲突时返回业务提示而非原始 SQL 异常。 */
    @Test
    void confirmedImportSkipsValuesReservedByDeletedItems()
    {
        SfDictType type = new SfDictType();
        type.setDictId(3L);
        type.setStatus("0");
        when(typeMapper.selectDictTypeByTypeForUpdate("plan_process")).thenReturn(type);
        SfDictData existing = dictData();
        existing.setDictId(3L);
        existing.setDictLabel("已有工序");
        existing.setDictValue("883");
        existing.setDictSort(883L);
        existing.setStatus("0");
        when(mapper.selectDictDataList(any())).thenReturn(List.of(existing));
        when(mapper.selectDictDataDefaults(3L)).thenReturn(new java.util.HashMap<>(java.util.Map.of(
            "itemCount", 1L, "maxValue", "0".repeat(97) + "884")));
        when(mapper.insertDictData(any())).thenReturn(1);

        List<SfDictData> created = service.createMissingImportItems("plan_process", List.of("新工序"), "importer");

        assertEquals(List.of("885"), created.stream().map(SfDictData::getDictValue).toList());

        when(mapper.insertDictData(any())).thenThrow(new org.springframework.dao.DuplicateKeyException("uk"));
        ServiceException error = assertThrows(ServiceException.class,
            () -> service.createMissingImportItems("plan_process", List.of("另一工序"), "importer"));
        assertTrue(error.getMessage().contains("已被使用"));
    }

    @Test
    void confirmedImportDoesNotRecreateDisabledNames()
    {
        SfDictType type = new SfDictType();
        type.setDictId(7L);
        type.setStatus("0");
        when(typeMapper.selectDictTypeByTypeForUpdate("plan_process")).thenReturn(type);
        SfDictData disabled = dictData();
        disabled.setDictLabel("停用工序");
        disabled.setStatus("1");
        when(mapper.selectDictDataList(any())).thenReturn(List.of(disabled));

        ServiceException error = assertThrows(ServiceException.class,
            () -> service.createMissingImportItems("plan_process", List.of("停用 工序"), "importer"));

        assertTrue(error.getMessage().contains("已停用"));
        verify(mapper, never()).insertDictData(any());
        verify(typeMapper, never()).updateDictTypeAudit(anyLong(), any());
    }

    /** 两个真实事务同时确认同名工序；后取得锁的事务须复用前一个事务已提交的项。 */
    @Test
    void concurrentConfirmationsCreateOnlyOneItem() throws Exception
    {
        var source = new org.springframework.jdbc.datasource.DriverManagerDataSource(
            "jdbc:h2:mem:dict_import_concurrent;DB_CLOSE_DELAY=-1;LOCK_TIMEOUT=5000", "sa", "");
        var jdbc = new org.springframework.jdbc.core.JdbcTemplate(source);
        jdbc.execute("create table import_type(dict_id bigint primary key, dict_type varchar(100))");
        jdbc.execute("create table import_item(dict_id bigint, dict_label varchar(100), dict_value varchar(100), status varchar(1))");
        jdbc.execute("insert into import_type values (7,'plan_process')");
        when(typeMapper.selectDictTypeByTypeForUpdate("plan_process")).thenAnswer(invocation ->
            jdbc.queryForObject("select dict_id from import_type where dict_type='plan_process' for update",
                (row, index) -> {
                    SfDictType type = new SfDictType();
                    type.setDictId(row.getLong(1));
                    type.setStatus("0");
                    return type;
                }));
        when(mapper.selectDictDataList(any())).thenAnswer(invocation ->
            jdbc.query("select dict_id, dict_label, dict_value, status from import_item", (row, index) -> {
                SfDictData data = new SfDictData();
                data.setDictId(row.getLong(1));
                data.setDictLabel(row.getString(2));
                data.setDictValue(row.getString(3));
                data.setStatus(row.getString(4));
                return data;
            }));
        when(mapper.insertDictData(any())).thenAnswer(invocation -> {
            SfDictData data = invocation.getArgument(0);
            return jdbc.update("insert into import_item values (?,?,?,?)",
                data.getDictId(), data.getDictLabel(), data.getDictValue(), data.getStatus());
        });
        var manager = new org.springframework.jdbc.datasource.DataSourceTransactionManager(source);
        var factory = new org.springframework.aop.framework.ProxyFactory(service);
        factory.addAdvice(new org.springframework.transaction.interceptor.TransactionInterceptor(
            manager, new org.springframework.transaction.annotation.AnnotationTransactionAttributeSource()));
        var proxy = (com.liangyu.system.service.ISfDictDataService) factory.getProxy();
        try (var executor = java.util.concurrent.Executors.newFixedThreadPool(2))
        {
            var start = new java.util.concurrent.CountDownLatch(1);
            java.util.concurrent.Callable<Integer> importTask = () -> {
                start.await();
                return proxy.createMissingImportItems("plan_process", List.of("转子（总装）"), "importer").size();
            };
            var first = executor.submit(importTask);
            var second = executor.submit(importTask);
            start.countDown();
            assertEquals(1, first.get(10, java.util.concurrent.TimeUnit.SECONDS)
                + second.get(10, java.util.concurrent.TimeUnit.SECONDS));
            assertEquals(1, jdbc.queryForObject("select count(*) from import_item", Integer.class));
            assertEquals("转子(总装)", jdbc.queryForObject("select dict_label from import_item", String.class));
            jdbc.update("delete from import_item");
            when(typeMapper.updateDictTypeAudit(7L, "importer")).thenReturn(0);
            assertThrows(ServiceException.class,
                () -> proxy.createMissingImportItems("plan_process", List.of("工序一", "工序二"), "importer"));
            assertEquals(0, jdbc.queryForObject("select count(*) from import_item", Integer.class));
        }
        finally
        {
            jdbc.execute("drop table import_item");
            jdbc.execute("drop table import_type");
        }
    }

    @Test
    void unsuccessfulWritesDoNotTouchParent()
    {
        SfDictData data = dictData();
        when(mapper.selectDictDataById(8L)).thenReturn(data);

        assertEquals(0, service.insertDictData(data));
        assertEquals(0, service.updateDictData(data));
        assertEquals(0, service.deleteDictDataByIds(new Long[] {8L}));
        verify(typeMapper, never()).updateDictTypeAudit(anyLong(), any());
    }

    @Test
    void partialUpdateUsesPersistedParent()
    {
        SfDictData patch = new SfDictData();
        patch.setDictCode(8L);
        patch.setStatus("1");
        patch.setUpdateBy("editor");
        when(mapper.selectDictDataById(8L)).thenReturn(dictData());
        when(mapper.updateDictData(patch)).thenReturn(1);

        service.updateDictData(patch);
        verify(typeMapper).updateDictTypeAudit(7L, "editor");
    }

    @Test
    void movingItemTouchesBothParents()
    {
        SfDictData data = dictData();
        data.setDictId(9L);
        data.setUpdateBy("editor");
        when(mapper.selectDictDataById(8L)).thenReturn(dictData());
        when(mapper.updateDictData(data)).thenReturn(1);

        service.updateDictData(data);
        verify(typeMapper).updateDictTypeAudit(7L, "editor");
        verify(typeMapper).updateDictTypeAudit(9L, "editor");
    }

    @Test
    void batchDeleteTouchesEachParentOnlyOnce()
    {
        Long[] ids = {8L, 9L, 10L, 11L};
        SfDictData another = dictData();
        another.setDictId(12L);
        when(mapper.selectDictDataById(8L)).thenReturn(dictData());
        when(mapper.selectDictDataById(9L)).thenReturn(dictData());
        when(mapper.selectDictDataById(10L)).thenReturn(another);
        when(mapper.deleteDictDataByIds(ids)).thenReturn(3);

        try (var security = mockStatic(SecurityUtils.class))
        {
            security.when(SecurityUtils::getUsername).thenReturn("remover");
            assertEquals(3, service.deleteDictDataByIds(ids));
            verify(typeMapper).updateDictTypeAudit(7L, "remover");
            verify(typeMapper).updateDictTypeAudit(12L, "remover");
        }
    }

    /** 使用真实 Spring 事务代理与内存数据库验证跨表写入失败时整体回滚。 */
    @Test
    void parentAuditFailureRollsBackItemWrite()
    {
        var source = new org.springframework.jdbc.datasource.DriverManagerDataSource(
            "jdbc:h2:mem:dict_audit_rollback;DB_CLOSE_DELAY=-1", "sa", "");
        var jdbc = new org.springframework.jdbc.core.JdbcTemplate(source);
        jdbc.execute("create table audit_test_item(id bigint)");
        var transactionManager = new org.springframework.jdbc.datasource.DataSourceTransactionManager(source);
        var interceptor = new org.springframework.transaction.interceptor.TransactionInterceptor(
            transactionManager, new org.springframework.transaction.annotation.AnnotationTransactionAttributeSource());
        var factory = new org.springframework.aop.framework.ProxyFactory(service);
        factory.addAdvice(interceptor);
        var proxy = (com.liangyu.system.service.ISfDictDataService) factory.getProxy();
        SfDictData data = dictData();
        data.setCreateBy("importer");
        when(mapper.insertDictData(data)).thenAnswer(invocation -> jdbc.update("insert into audit_test_item values (8)"));
        when(typeMapper.updateDictTypeAudit(7L, "importer")).thenReturn(0);

        assertThrows(ServiceException.class, () -> proxy.insertDictData(data));
        assertEquals(0, jdbc.queryForObject("select count(*) from audit_test_item", Integer.class));
        when(typeMapper.updateDictTypeAudit(7L, "importer")).thenReturn(1);
        assertEquals(1, proxy.insertDictData(data));
        assertEquals(1, jdbc.queryForObject("select count(*) from audit_test_item", Integer.class));

        data.setUpdateBy("editor");
        when(mapper.selectDictDataById(8L)).thenReturn(dictData());
        when(mapper.updateDictData(data)).thenAnswer(invocation -> jdbc.update("update audit_test_item set id = 9"));
        when(typeMapper.updateDictTypeAudit(7L, "editor")).thenReturn(0);
        assertThrows(ServiceException.class, () -> proxy.updateDictData(data));
        assertEquals(8L, jdbc.queryForObject("select id from audit_test_item", Long.class));

        Long[] ids = {8L};
        when(mapper.deleteDictDataByIds(ids)).thenAnswer(invocation -> jdbc.update("delete from audit_test_item"));
        when(typeMapper.updateDictTypeAudit(7L, "remover")).thenReturn(0);
        try (var security = mockStatic(SecurityUtils.class))
        {
            security.when(SecurityUtils::getUsername).thenReturn("remover");
            assertThrows(ServiceException.class, () -> proxy.deleteDictDataByIds(ids));
        }
        assertEquals(1, jdbc.queryForObject("select count(*) from audit_test_item", Integer.class));
        jdbc.execute("drop table audit_test_item");
    }

    /** 执行审计 Mapper，验证只更新目标未删除字典且保留其他业务字段。 */
    @Test
    void auditMapperOnlyUpdatesActiveParentAuditColumns() throws Exception
    {
        var source = new org.apache.ibatis.datasource.unpooled.UnpooledDataSource("org.h2.Driver",
            "jdbc:h2:mem:dict_audit_mapper;MODE=PostgreSQL", "sa", "");
        var config = new org.apache.ibatis.session.Configuration(new org.apache.ibatis.mapping.Environment(
            "test", new org.apache.ibatis.transaction.jdbc.JdbcTransactionFactory(), source));
        String resource = "mapper/system/SfDictTypeMapper.xml";
        try (var input = getClass().getClassLoader().getResourceAsStream(resource))
        {
            // H2 不提供 PG clock_timestamp；只替换时钟函数，其余 Mapper 原样执行。
            String fixtureXml = new String(input.readAllBytes(), UTF_8).replace("clock_timestamp()", "CURRENT_TIMESTAMP");
            new org.apache.ibatis.builder.xml.XMLMapperBuilder(new java.io.StringReader(fixtureXml), config,
                resource, config.getSqlFragments()).parse();
        }
        try (var session = new org.apache.ibatis.session.SqlSessionFactoryBuilder().build(config).openSession(true);
             var statement = session.getConnection().createStatement())
        {
            statement.execute("create table sf_dict_type(dict_id bigint primary key, dict_name varchar(100), del_flag varchar(20), update_by varchar(100), update_time timestamp)");
            statement.execute("insert into sf_dict_type values (7,'见证点','0','old',TIMESTAMP '2020-01-01 00:00:00'), (8,'工序','0','old',TIMESTAMP '2020-01-01 00:00:00'), (9,'已删除','9','old',TIMESTAMP '2020-01-01 00:00:00')");
            var actualMapper = session.getMapper(SfDictTypeMapper.class);
            assertEquals(1, actualMapper.updateDictTypeAudit(7L, "importer"));
            assertEquals(0, actualMapper.updateDictTypeAudit(9L, "importer"));
            assertEquals(0, actualMapper.updateDictTypeAudit(99L, "importer"));
            try (var rows = statement.executeQuery("select * from sf_dict_type order by dict_id"))
            {
                assertTrue(rows.next());
                assertEquals("见证点", rows.getString("dict_name"));
                assertEquals("importer", rows.getString("update_by"));
                assertTrue(rows.getTimestamp("update_time").after(java.sql.Timestamp.valueOf("2020-01-01 00:00:00")));
                assertTrue(rows.next());
                assertEquals("old", rows.getString("update_by"));
                assertEquals(java.sql.Timestamp.valueOf("2020-01-01 00:00:00"), rows.getTimestamp("update_time"));
                assertTrue(rows.next());
                assertEquals("old", rows.getString("update_by"));
            }
        }
    }

    /** 执行两条真实引用查询：名称快照不绑定旧编码，真实编码和单列历史名称仍受保护。 */
    @Test
    void templateWorkAreaReferenceUsesValueInsteadOfDuplicateLabel() throws Exception
    {
        var source = new org.apache.ibatis.datasource.unpooled.UnpooledDataSource("org.h2.Driver",
            "jdbc:h2:mem:dict_usage;MODE=PostgreSQL", "sa", "");
        var config = new org.apache.ibatis.session.Configuration(new org.apache.ibatis.mapping.Environment(
            "test", new org.apache.ibatis.transaction.jdbc.JdbcTransactionFactory(), source));
        for (String resource : List.of("mapper/system/SfDictDataMapper.xml", "mapper/system/SfDictTypeMapper.xml"))
        {
            try (var input = getClass().getClassLoader().getResourceAsStream(resource))
            {
                new org.apache.ibatis.builder.xml.XMLMapperBuilder(input, config, resource, config.getSqlFragments()).parse();
            }
        }
        try (var session = new org.apache.ibatis.session.SqlSessionFactoryBuilder().build(config).openSession(true);
             var statement = session.getConnection().createStatement())
        {
            statement.execute("create table sf_dict_type(dict_id bigint, dict_type varchar(100), del_flag varchar(20))");
            statement.execute("create table sf_dict_data(dict_code bigint, dict_id bigint, dict_label varchar(100), dict_value varchar(100), del_flag varchar(20))");
            statement.execute("create table sf_witness_point_template(work_area_value varchar(100), work_area_name varchar(100), plan_process_value varchar(100), witness_point_value varchar(100), del_flag varchar(20))");
            statement.execute("create table sys_user(external_company varchar(100), external_dept varchar(100), del_flag varchar(20))");
            for (String table : List.of("sf_component_plan_detail", "sf_dispatch_plan_detail", "sf_work_area_staff"))
                statement.execute("create table " + table + "(work_area varchar(100), del_flag varchar(20))");
            statement.execute("create table sf_supervision_agreement(agreement_status integer, supervisor_party varchar(100), decompose_status varchar(100), del_flag varchar(20))");
            statement.execute("create table sf_internal_witness_plan(plan_basis integer, del_flag varchar(20))");
            statement.execute("create table sf_witness_notice(witness_status integer, del_flag varchar(20))");
            statement.execute("insert into sf_dict_type values (1,'work_area','0'), (3,'plan_process','0')");
            statement.execute("insert into sf_dict_data values (455,1,'线圈工区','10','0'), (567,1,'线圈工区','17','0'), (1100,3,'转子动平衡','525','0')");
            statement.execute("insert into sf_witness_point_template values ('17','线圈工区','525','1','0')");
            var data = session.getMapper(SfDictDataMapper.class);
            var types = session.getMapper(SfDictTypeMapper.class);
            assertEquals(0, data.countDictDataUsage(455L));
            assertEquals(1, data.countDictDataUsage(567L));
            assertEquals(1, types.countDictTypeUsage(1L));
            assertEquals(1, data.countDictDataUsage(1100L));
            statement.execute("update sf_witness_point_template set del_flag='99'");
            session.clearCache();
            assertEquals(0, data.countDictDataUsage(567L));
            assertEquals(0, types.countDictTypeUsage(1L));
            statement.execute("insert into sf_dispatch_plan_detail values ('线圈工区','0')");
            session.clearCache();
            assertEquals(1, data.countDictDataUsage(455L));
            assertEquals(1, data.countDictDataUsage(567L));
        }
    }

    @Test
    void usageQueryIncludesOnlyActivePlanLedgerReferences() throws Exception
    {
        try (InputStream input = getClass().getClassLoader()
            .getResourceAsStream("mapper/system/SfDictDataMapper.xml"))
        {
            String xml = new String(input.readAllBytes(), UTF_8).replaceAll("\\s+", " ");
            assertTrue(xml.contains("from sf_component_plan_detail c where c.del_flag = '0' and (c.work_area = d.dict_value or c.work_area = d.dict_label)"));
            assertTrue(xml.contains("from sf_dispatch_plan_detail p where p.del_flag = '0' and (p.work_area = d.dict_value or p.work_area = d.dict_label)"));
            assertTrue(xml.contains("from sf_work_area_staff w where w.del_flag = '0' and (w.work_area = d.dict_value or w.work_area = d.dict_label)"));
            assertTrue(xml.contains("from sf_supervision_agreement a where a.del_flag = '0' and CAST(a.agreement_status AS text) = d.dict_value"));
            assertTrue(xml.contains("from sf_supervision_agreement a where a.del_flag = '0' and (a.supervisor_party = d.dict_value or a.supervisor_party = d.dict_label)"));
            assertTrue(xml.contains("from sf_supervision_agreement a where a.del_flag = '0' and (a.decompose_status = d.dict_value or a.decompose_status = d.dict_label)"));
        }
    }

    @Test
    void dispatchPointQueryReturnsAgreementSnapshotAndDispatchProcessCount() throws Exception
    {
        try (InputStream input = getClass().getClassLoader()
            .getResourceAsStream("mapper/system/SfInternalWitnessPlanMapper.xml"))
        {
            String xml = new String(input.readAllBytes(), UTF_8).replaceAll("\\s+", " ");
            String start = "<select id=\"selectDispatchPointOptions\"";
            String dispatchSql = xml.substring(xml.indexOf(start),
                xml.indexOf("</select>", xml.indexOf(start)));

            assertTrue(dispatchSql.contains("from sf_supervision_agreement a"));
            assertTrue(dispatchSql.contains("as owner_name"));
            assertTrue(dispatchSql.contains("as notice_days"));
            assertTrue(dispatchSql.contains("null as plan_basis"));
            assertTrue(dispatchSql.contains("0 as is_ab"));
            assertTrue(dispatchSql.contains("'否' as is_ab_label"));
            // 见证点模板已拆分为 value/name 列：按工序值关联，工区直接取模板值与名称。
            assertTrue(dispatchSql.contains("t.work_area_value, t.work_area_name, 1 as match_status"));
            assertTrue(dispatchSql.contains("inner join sf_witness_point_template t on t.plan_process_value = d.process_value"));
            assertTrue(!dispatchSql.contains("inner join sf_dict_type pdt"));
            assertTrue(!dispatchSql.contains("inner join sf_dict_data pd"));
            assertTrue(!dispatchSql.contains("t.work_area = d.work_area"));
            assertTrue(!dispatchSql.contains("case a.agreement_status"));
            assertTrue(!dispatchSql.contains("'ITP' as plan_basis"));
        }
    }

    @Test
    void remoteOptionsQueryKeepsMenuScopeSearchRankingAndPaging() throws Exception
    {
        try (InputStream input = getClass().getClassLoader()
            .getResourceAsStream("mapper/system/SfDictDataMapper.xml"))
        {
            String xml = new String(input.readAllBytes(), UTF_8).replaceAll("\\s+", " ");
            assertTrue(xml.contains("<select id=\"selectRemoteDictOptions\""));
            assertTrue(xml.contains("t.menu_id = #{menuId}"));
            assertTrue(xml.contains("r.menu_id = #{menuId}"));
            assertTrue(xml.contains("d.dict_label like (CAST('%' AS text) || CAST(#{keyword} AS text) || CAST('%' AS text))"));
            assertTrue(xml.contains("d.dict_value like (CAST('%' AS text) || CAST(#{keyword} AS text) || CAST('%' AS text))"));
            assertTrue(xml.contains("d.dict_code = #{selectedCode}"));
            assertTrue(xml.contains("d.dict_value = #{selectedValue}"));
            assertTrue(xml.contains("LIMIT #{pageSize} OFFSET #{offset}"));
        }
    }

    @Test
    void remoteOptionsNormalizeKeywordAndClampPaging()
    {
        List<SfDictData> rows = List.of(dictData());
        when(mapper.selectRemoteDictOptions(156L, "plan_process", "焊接", 8L, "8", 0, 50))
            .thenReturn(rows);

        assertEquals(rows,
            service.selectRemoteDictOptions(156L, "plan_process", "  焊接  ", 0, 100, " 8 "));
        verify(mapper).selectRemoteDictOptions(156L, "plan_process", "焊接", 8L, "8", 0, 50);
    }

    @Test
    void remoteOptionsSupportStringDictValueWithoutNumericCodeCast()
    {
        List<SfDictData> rows = List.of(dictData());
        when(mapper.selectRemoteDictOptions(157L, "witness_point", null, null, "WP_01", 0, 50))
            .thenReturn(rows);

        assertEquals(rows,
            service.selectRemoteDictOptions(157L, "witness_point", "   ", 1, 50, " WP_01 "));
        verify(mapper).selectRemoteDictOptions(157L, "witness_point", null, null, "WP_01", 0, 50);
    }

    /** 普通非导入专用字典也拒绝停用重名与首尾空格伪装的重复值。 */
    @Test
    void allDictionaryTypesRejectDisabledDuplicates()
    {
        SfDictData existing = dictData(); existing.setStatus("1"); existing.setDictCode(9L);
        when(mapper.selectDictDataList(any())).thenReturn(List.of(existing));
        SfDictData candidate = dictData(); candidate.setDictCode(null); candidate.setStatus("1");
        candidate.setDictValue("NEW");
        assertTrue(assertThrows(ServiceException.class, () -> service.insertDictData(candidate)).getMessage().contains("label"));
        candidate.setDictLabel("其他名称"); candidate.setDictValue(" SUPERVISOR_08 ");
        assertTrue(assertThrows(ServiceException.class, () -> service.insertDictData(candidate)).getMessage().contains("value"));
        verify(mapper, never()).insertDictData(any());
    }

    private SfDictData dictData()
    {
        SfDictData data = new SfDictData();
        data.setDictCode(8L);
        data.setDictId(7L);
        data.setDictLabel("北京华电万方");
        data.setDictValue("SUPERVISOR_08");
        return data;
    }
}
