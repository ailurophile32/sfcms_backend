package com.liangyu.system.service.impl;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.List;
import java.util.Properties;
import java.util.UUID;
import java.util.function.Supplier;
import org.apache.ibatis.builder.xml.XMLMapperBuilder;
import org.apache.ibatis.datasource.unpooled.UnpooledDataSource;
import org.apache.ibatis.mapping.Environment;
import org.apache.ibatis.session.Configuration;
import org.apache.ibatis.session.SqlSession;
import org.apache.ibatis.session.SqlSessionFactoryBuilder;
import org.apache.ibatis.transaction.jdbc.JdbcTransactionFactory;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;
import com.github.pagehelper.PageHelper;
import com.github.pagehelper.PageInfo;
import com.github.pagehelper.PageInterceptor;
import com.liangyu.common.core.domain.entity.SysDictData;
import com.liangyu.common.core.domain.entity.SysDictType;
import com.liangyu.system.mapper.SysDictDataMapper;
import com.liangyu.system.mapper.SysDictTypeMapper;

/**
 * 系统字典分页回归：真实 Service、Mapper XML 和分页插件共同验证行数与总数。
 * 输入包含有效、废弃和已删除字典；只使用 H2 内存库，不访问业务数据库。
 */
class SysDictPaginationTest
{
    private SqlSession session;
    private SysDictTypeServiceImpl typeService;
    private SysDictDataServiceImpl dataService;

    @BeforeEach
    void setUp() throws Exception
    {
        var dataSource = new UnpooledDataSource("org.h2.Driver",
            "jdbc:h2:mem:dict_paging_" + UUID.randomUUID() + ";MODE=MySQL", "sa", "");
        var config = new Configuration(new Environment("test", new JdbcTransactionFactory(), dataSource));
        var interceptor = new PageInterceptor();
        var properties = new Properties();
        properties.setProperty("helperDialect", "h2");
        interceptor.setProperties(properties);
        config.addInterceptor(interceptor);
        for (String name : List.of("SysDictTypeMapper", "SysDictDataMapper"))
        {
            String resource = "mapper/system/" + name + ".xml";
            try (var input = getClass().getClassLoader().getResourceAsStream(resource))
            {
                new XMLMapperBuilder(input, config, resource, config.getSqlFragments()).parse();
            }
        }
        session = new SqlSessionFactoryBuilder().build(config).openSession(true);
        try (var setup = session.getConnection().createStatement())
        {
            setup.execute("""
                create table sys_dict_type (dict_id bigint primary key, dict_name varchar(100),
                    dict_type varchar(100), status varchar(1), del_flag varchar(20),
                    create_by varchar(100), create_time timestamp, update_time timestamp, remark varchar(100))
                """);
            setup.execute("""
                create table sys_dict_data (dict_code bigint primary key, dict_sort int,
                    dict_label varchar(100), dict_value varchar(100), dict_type varchar(100),
                    css_class varchar(100), list_class varchar(100), is_default varchar(1),
                    status varchar(1), del_flag varchar(20), create_by varchar(100),
                    create_time timestamp, update_time timestamp, remark varchar(100))
                """);
        }
        var removedTypes = List.of("sys_job_status", "sys_job_group", "sys_notice_type", "sys_notice_status");
        for (int i = 1; i <= 4; i++) insert(i, removedTypes.get(i - 1), "0", "0");
        for (int i = 11; i <= 44; i++) insert(i, "active_type", String.valueOf(i % 2), "0");
        insert(45, "active_type", "0", "45");
        typeService = new SysDictTypeServiceImpl();
        dataService = new SysDictDataServiceImpl();
        ReflectionTestUtils.setField(typeService, "dictTypeMapper", session.getMapper(SysDictTypeMapper.class));
        ReflectionTestUtils.setField(dataService, "dictDataMapper", session.getMapper(SysDictDataMapper.class));
    }

    private void insert(int id, String dictType, String status, String delFlag) throws Exception
    {
        try (var type = session.getConnection().prepareStatement(
                "insert into sys_dict_type (dict_id, dict_name, dict_type, status, del_flag) values (?, ?, ?, ?, ?)");
             var data = session.getConnection().prepareStatement(
                "insert into sys_dict_data (dict_code, dict_sort, dict_label, dict_type, status, del_flag) values (?, ?, ?, ?, ?, ?)"))
        {
            type.setInt(1, id);
            type.setString(2, "visible_" + id);
            type.setString(3, dictType.startsWith("active_") ? dictType + "_" + id : dictType);
            type.setString(4, status);
            type.setString(5, delFlag);
            type.executeUpdate();
            data.setInt(1, id);
            data.setInt(2, id);
            data.setString(3, "visible_" + id);
            data.setString(4, dictType);
            data.setString(5, status);
            data.setString(6, delFlag);
            data.executeUpdate();
        }
    }

    @AfterEach
    void tearDown()
    {
        PageHelper.clearPage();
        if (session != null) session.close();
    }

    @Test
    void typeListKeepsTotalAndFiltersBeforePagination()
    {
        var query = new SysDictType();
        Supplier<List<SysDictType>> select = () -> typeService.selectDictTypeList(query);
        assertEquals(11L, page(select, 1, 10, 34).getFirst().getDictId());
        assertEquals(21L, page(select, 2, 10, 34).getFirst().getDictId());
        assertEquals(41L, page(select, 4, 4, 34).getFirst().getDictId());
        assertEquals(34, select.get().size());
        query.setDictName("visible_");
        query.setStatus("1");
        assertEquals(31L, page(select, 2, 7, 17).getFirst().getDictId());
        query.setStatus(null);
        query.setDictType("sys_job_status");
        page(select, 1, 0, 0);
        query.setDictType("missing_type");
        page(select, 1, 0, 0);
    }

    @Test
    void dataListKeepsTotalAndFiltersBeforePagination()
    {
        var query = new SysDictData();
        Supplier<List<SysDictData>> select = () -> dataService.selectDictDataList(query);
        assertEquals(11L, page(select, 1, 10, 34).getFirst().getDictCode());
        assertEquals(21L, page(select, 2, 10, 34).getFirst().getDictCode());
        assertEquals(41L, page(select, 4, 4, 34).getFirst().getDictCode());
        assertEquals(34, select.get().size());
        query.setDictType("active_type");
        query.setDictLabel("visible_");
        query.setStatus("1");
        assertEquals(31L, page(select, 2, 7, 17).getFirst().getDictCode());
        query.setStatus(null);
        query.setDictType("sys_job_status");
        page(select, 1, 0, 0);
        query.setDictType("missing_type");
        page(select, 1, 0, 0);
    }

    private <T> List<T> page(Supplier<List<T>> select, int number, int expectedSize, long expectedTotal)
    {
        PageHelper.startPage(number, 10);
        List<T> rows = select.get();
        assertEquals(expectedSize, rows.size());
        assertEquals(expectedTotal, new PageInfo<>(rows).getTotal());
        return rows;
    }
}
