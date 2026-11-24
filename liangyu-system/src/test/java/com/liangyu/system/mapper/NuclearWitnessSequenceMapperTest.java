package com.liangyu.system.mapper;

import static org.junit.jupiter.api.Assertions.*;
import java.util.List;
import java.util.Map;
import org.apache.ibatis.builder.xml.XMLMapperBuilder;
import org.apache.ibatis.io.Resources;
import org.apache.ibatis.session.Configuration;
import org.junit.jupiter.api.Test;

/** 真实Mapper SQL验证同工号/来源/有效行范围，以及关闭记录必须有真实下达后的通知依据。 */
class NuclearWitnessSequenceMapperTest
{
    @Test void sourceProtectionOnlyCountsActiveFactoryNuclearReferences() throws Exception
    {
        var configuration = new Configuration(); String resource="mapper/system/SfNuclearQualityPlanMapper.xml";
        try (var input=Resources.getResourceAsStream(resource))
        { new XMLMapperBuilder(input,configuration,resource,configuration.getSqlFragments()).parse(); }
        String sql=configuration.getMappedStatement("com.liangyu.system.mapper.SfNuclearQualityPlanMapper.hasInternalWitnessReferences",false)
                .getBoundSql(5L).getSql();
        try (var connection=java.sql.DriverManager.getConnection("jdbc:h2:mem:source-reference-"+java.util.UUID.randomUUID()))
        {
            var ddl=connection.createStatement();
            ddl.execute("create table sf_internal_witness_plan(source_plan_id bigint,source_type int,del_flag varchar(20))");
            ddl.execute("insert into sf_internal_witness_plan values(6,0,'0'),(5,1,'0'),(5,0,'100')");
            try (var query=connection.prepareStatement(sql))
            {
                query.setLong(1,5L);
                try (var rows=query.executeQuery()) { assertTrue(rows.next()); assertFalse(rows.getBoolean(1)); }
                ddl.execute("insert into sf_internal_witness_plan values(5,0,'0')");
                try (var rows=query.executeQuery()) { assertTrue(rows.next()); assertTrue(rows.getBoolean(1)); }
            }
        }
    }

    @Test void sequenceQueryIsNotAffectedByPageFiltersAndDoesNotTrustUnissuedClosedRows() throws Exception
    {
        var configuration=new Configuration();String resource="mapper/system/SfInternalWitnessPlanMapper.xml";
        try(var input=Resources.getResourceAsStream(resource))
        { new XMLMapperBuilder(input,configuration,resource,configuration.getSqlFragments()).parse(); }
        String sql=configuration.getMappedStatement("com.liangyu.system.mapper.SfInternalWitnessPlanMapper.selectNuclearSequencePlans",false)
                .getBoundSql(Map.of("sourcePlanId",5L,"jobNo","JOB")).getSql();
        try(var connection=java.sql.DriverManager.getConnection("jdbc:h2:mem:sequence-query-"+java.util.UUID.randomUUID()+";MODE=PostgreSQL"))
        {
            var ddl=connection.createStatement();
            // sourcePointType 是候选临时属性，真实表仅持久化 witness_point_type，测试不能虚构列掩盖查询错误。
            ddl.execute("create table sf_internal_witness_plan(plan_id bigint,source_plan_id bigint,source_row_key varchar(100),job_no varchar(100),serial_no varchar(100),plan_status int,source_type int,del_flag varchar(10),template_id bigint,source_point_name varchar(10),witness_point_type varchar(10),component_name varchar(100),plan_process_value varchar(100),witness_point_value varchar(100),work_area_value varchar(100))");
            ddl.execute("create table sf_witness_notice(internal_plan_id bigint,del_flag varchar(10))");
            ddl.execute("insert into sf_internal_witness_plan(plan_id,source_plan_id,source_row_key,job_no,serial_no,plan_status,source_type,del_flag) values(1,5,'a','JOB','1',7,0,'0'),(2,5,'b','JOB','2',7,0,'0'),(3,6,'c','JOB','1',0,0,'0'),(4,5,'d','OTHER','1',0,0,'0'),(5,5,'e','JOB','1',0,0,'5'),(6,5,'f','JOB','1',0,1,'0')");
            ddl.execute("insert into sf_witness_notice values(2,'0')");
            ddl.execute("update sf_internal_witness_plan set witness_point_type = case when plan_id = 1 then 'W' else 'HWW' end");
            try(var query=connection.prepareStatement(sql))
            {
                query.setLong(1,5L);query.setString(2,"JOB");
                try(var rows=query.executeQuery())
                {
                    assertTrue(rows.next());assertEquals(1,rows.getLong("plan_id"));assertEquals(0,rows.getInt("plan_status"));
                    assertEquals("W",rows.getString("witness_point_type"));
                    assertTrue(rows.next());assertEquals(2,rows.getLong("plan_id"));assertEquals(7,rows.getInt("plan_status"));
                    assertEquals("HWW",rows.getString("witness_point_type"));
                    assertFalse(rows.next());
                }
            }
        }
    }
}
