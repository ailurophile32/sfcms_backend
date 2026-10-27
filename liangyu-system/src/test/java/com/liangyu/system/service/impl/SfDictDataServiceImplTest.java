package com.liangyu.system.service.impl;

import static java.nio.charset.StandardCharsets.UTF_8;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.io.InputStream;
import java.lang.reflect.Field;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import com.liangyu.common.exception.ServiceException;
import com.liangyu.system.domain.SfDictData;
import com.liangyu.system.mapper.SfDictDataMapper;

/**
 * 业务字典引用保护回归测试。
 *
 * 功能职责：验证已引用字典项禁止删除、未引用字典项允许删除，并锁定计划台账引用 SQL 契约。
 * 输入：模拟字典项、引用计数和 Mapper XML。
 * 输出：删除行为与引用查询片段断言。
 * 约束：不连接数据库、不修改字典数据。
 */
class SfDictDataServiceImplTest
{
    private SfDictDataServiceImpl service;

    private SfDictDataMapper mapper;

    @BeforeEach
    void setUp() throws Exception
    {
        service = new SfDictDataServiceImpl();
        mapper = mock(SfDictDataMapper.class);
        Field field = SfDictDataServiceImpl.class.getDeclaredField("dictDataMapper");
        field.setAccessible(true);
        field.set(service, mapper);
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
            assertEquals("9007199254740993", new java.math.BigInteger((String) summary.get("maxValue")).toString());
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

        assertEquals(1, service.deleteDictDataByIds(ids));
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
            assertTrue(xml.contains("d.dict_code = #{selectedValue}"));
            assertTrue(xml.contains("LIMIT #{pageSize} OFFSET #{offset}"));
        }
    }

    @Test
    void remoteOptionsNormalizeKeywordAndClampPaging()
    {
        List<SfDictData> rows = List.of(dictData());
        when(mapper.selectRemoteDictOptions(156L, "plan_process", "焊接", 8L, 0, 50))
            .thenReturn(rows);

        assertEquals(rows,
            service.selectRemoteDictOptions(156L, "plan_process", "  焊接  ", 0, 100, 8L));
        verify(mapper).selectRemoteDictOptions(156L, "plan_process", "焊接", 8L, 0, 50);
    }

    private SfDictData dictData()
    {
        SfDictData data = new SfDictData();
        data.setDictCode(8L);
        data.setDictLabel("北京华电万方");
        data.setDictValue("SUPERVISOR_08");
        return data;
    }
}
