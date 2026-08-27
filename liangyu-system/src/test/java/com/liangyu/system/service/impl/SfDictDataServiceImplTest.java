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
    void usageQueryIncludesPlanLedgerReferencesWithoutBusinessDeleteFilter() throws Exception
    {
        try (InputStream input = getClass().getClassLoader()
            .getResourceAsStream("mapper/system/SfDictDataMapper.xml"))
        {
            String xml = new String(input.readAllBytes(), UTF_8).replaceAll("\\s+", " ");
            assertTrue(xml.contains("from sf_component_plan_detail c where c.work_area = d.dict_value or c.work_area = d.dict_label"));
            assertTrue(xml.contains("from sf_dispatch_plan_detail p where p.work_area = d.dict_value or p.work_area = d.dict_label"));
            assertTrue(xml.contains("from sf_work_area_staff w where w.work_area = d.dict_value or w.work_area = d.dict_label"));
            assertTrue(xml.contains("from sf_supervision_agreement a where cast(a.agreement_status as char) = d.dict_value"));
            assertTrue(xml.contains("from sf_supervision_agreement a where a.supervisor_party = d.dict_value or a.supervisor_party = d.dict_label"));
            assertTrue(xml.contains("from sf_supervision_agreement a where a.decompose_status = d.dict_value or a.decompose_status = d.dict_label"));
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
            assertTrue(dispatchSql.contains("as notice_work_days"));
            assertTrue(dispatchSql.contains("null as plan_basis"));
            assertTrue(dispatchSql.contains("0 as is_ab"));
            assertTrue(dispatchSql.contains("'否' as is_ab_label"));
            assertTrue(dispatchSql.contains("t.work_area, 1 as match_status"));
            assertTrue(dispatchSql.contains("inner join sf_witness_point_template t on t.plan_process = d.process_value"));
            assertTrue(!dispatchSql.contains("inner join sf_dict_type pdt"));
            assertTrue(!dispatchSql.contains("inner join sf_dict_data pd"));
            assertTrue(!dispatchSql.contains("t.work_area = d.work_area"));
            assertTrue(!dispatchSql.contains("case a.agreement_status"));
            assertTrue(!dispatchSql.contains("'ITP' as plan_basis"));
            assertTrue(xml.contains("regexp '^[0-6]$' then cast(p.plan_basis as unsigned) else null end as plan_basis"));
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
            assertTrue(xml.contains("d.dict_label like concat('%', #{keyword}, '%')"));
            assertTrue(xml.contains("d.dict_value like concat('%', #{keyword}, '%')"));
            assertTrue(xml.contains("d.dict_code = #{selectedValue}"));
            assertTrue(xml.contains("limit #{offset}, #{pageSize}"));
        }
    }

    @Test
    void remoteOptionsNormalizeKeywordAndClampPaging()
    {
        List<SfDictData> rows = List.of(dictData());
        when(mapper.selectRemoteDictOptions(156L, "plan_process", "焊接", 8L, 0, 20))
            .thenReturn(rows);

        assertEquals(rows,
            service.selectRemoteDictOptions(156L, "plan_process", "  焊接  ", 0, 100, 8L));
        verify(mapper).selectRemoteDictOptions(156L, "plan_process", "焊接", 8L, 0, 20);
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
