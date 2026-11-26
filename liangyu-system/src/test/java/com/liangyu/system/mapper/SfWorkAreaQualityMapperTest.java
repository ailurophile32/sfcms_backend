package com.liangyu.system.mapper;

import static org.junit.jupiter.api.Assertions.*;
import java.util.List;
import java.util.UUID;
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
import com.liangyu.system.domain.SfWorkAreaStaff;

/** 执行真实Mapper，验证质控关联的读写、过滤、列表汇总和排序。 */
class SfWorkAreaQualityMapperTest
{
    private SqlSession session;
    private SfWorkAreaStaffMapper mapper;

    @BeforeEach void setUp() throws Exception
    {
        var ds = new UnpooledDataSource("org.h2.Driver", "jdbc:h2:mem:work_area_quality_" + UUID.randomUUID()
                + ";MODE=PostgreSQL", "sa", "");
        var config = new Configuration(new Environment("test", new JdbcTransactionFactory(), ds));
        String resource = "mapper/system/SfWorkAreaStaffMapper.xml";
        try (var input = getClass().getClassLoader().getResourceAsStream(resource))
        { new XMLMapperBuilder(input, config, resource, config.getSqlFragments()).parse(); }
        session = new SqlSessionFactoryBuilder().build(config).openSession(true);
        mapper = session.getMapper(SfWorkAreaStaffMapper.class);
        sql("create table sf_work_area_staff (config_id bigint primary key, work_area varchar(100), sort_order int default 0, status varchar(1) default '0', remark varchar(500), create_user_id bigint, del_flag varchar(20) default '0', create_by varchar(64), create_time timestamp, update_by varchar(64), update_time timestamp)");
        sql("create table sf_work_area_quality_user (config_id bigint not null, user_id bigint not null, primary key(config_id,user_id))");
        sql("create table sf_work_area_staff_user (rel_id bigint,config_id bigint,user_id bigint,user_name varchar(64),nick_name varchar(64),dept_name varchar(100))");
        sql("create table sys_user (user_id bigint primary key,dept_id bigint,user_name varchar(64),nick_name varchar(64),del_flag varchar(20) default '0',status varchar(1) default '0',active_flag varchar(1) default 'Y')");
        sql("create table sys_dept (dept_id bigint,dept_name varchar(100))");
        sql("create table sf_dict_type (dict_id bigint,dict_type varchar(100),del_flag varchar(20))");
        sql("create table sf_dict_data (dict_id bigint,dict_code bigint,dict_label varchar(100),dict_value varchar(100),dict_sort int,del_flag varchar(20))");
        sql("insert into sf_work_area_staff(config_id,work_area) values(1,'AREA'),(2,'OTHER')");
        sql("insert into sys_user(user_id,user_name,nick_name) values(9,'quality-a','质控甲'),(10,'quality-b','质控乙'),(11,'disabled','停用'),(12,'deleted','删除'),(13,'inactive','未激活')");
        sql("update sys_user set status='1' where user_id=11");
        sql("update sys_user set del_flag='12' where user_id=12");
        sql("update sys_user set active_flag='N' where user_id=13");
        mapper.insertQualityUsers(1L, List.of(9L, 11L, 12L, 13L));
        mapper.insertQualityUsers(2L, List.of(10L));
    }
    private void sql(String text) throws Exception { try (var stmt = session.getConnection().createStatement()) { stmt.execute(text); } }
    @AfterEach void close() { if (session != null) session.close(); }

    @Test void activeDefaultsFilterDisabledDeletedAndInactiveUsersAndConfigs() throws Exception
    {
        assertEquals(List.of(9L), mapper.selectActiveQualityUsersByWorkArea("AREA").stream().map(user -> user.getUserId()).toList());
        assertEquals(4, mapper.selectQualityUsersByConfigId(1L).size());
        sql("update sf_work_area_staff set status='1' where config_id=1"); session.clearCache();
        assertTrue(mapper.selectActiveQualityUsersByWorkArea("AREA").isEmpty());
        sql("update sf_work_area_staff set status='0',del_flag='1' where config_id=1"); session.clearCache();
        assertTrue(mapper.selectActiveQualityUsersByWorkArea("AREA").isEmpty());
    }

    @Test void listSearchAndSortUseIndependentQualityNames()
    {
        var query = new SfWorkAreaStaff(); query.setQualityKeyword("质控甲");
        var rows = mapper.selectWorkAreaStaffList(query);
        assertEquals(1, rows.size()); assertEquals(1L, rows.getFirst().getConfigId());
        assertTrue(rows.getFirst().getQualityNames().contains("质控甲"));
        assertEquals(0, rows.getFirst().getStaffCount());
        query.setQualityKeyword(null); query.setFilter("quality-b");
        assertEquals(2L, mapper.selectWorkAreaStaffList(query).getFirst().getConfigId());
        query.setFilter(null); query.getParams().put("pageOrderBy", "quality_names desc NULLS LAST");
        assertEquals(2, mapper.selectWorkAreaStaffList(query).size());
    }

    @Test void clearAndReplaceDoNotTouchOtherConfigs()
    {
        mapper.deleteQualityUsersByConfigIds(new Long[] {1L});
        mapper.insertQualityUsers(1L, List.of(10L));
        assertEquals(List.of(10L), mapper.selectQualityUsersByConfigId(1L).stream().map(user -> user.getUserId()).toList());
        assertEquals(1, mapper.selectQualityUsersByConfigId(2L).size());
    }
}
