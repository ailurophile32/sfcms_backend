package com.liangyu.system.mapper;

import static org.junit.jupiter.api.Assertions.*;
import org.apache.ibatis.builder.xml.XMLMapperBuilder;
import org.apache.ibatis.io.Resources;
import org.apache.ibatis.session.Configuration;
import org.junit.jupiter.api.Test;

class SupplierNuclearSourceReferenceMapperTest
{
    @Test void referencesIncludeAllStatusesButExcludeDeletedAndOtherSources() throws Exception
    {
        var configuration = new Configuration(); String resource = "mapper/system/SfNuclearQualityPlanMapper.xml";
        try (var input = Resources.getResourceAsStream(resource))
        { new XMLMapperBuilder(input, configuration, resource, configuration.getSqlFragments()).parse(); }
        String sql = configuration.getMappedStatement("com.liangyu.system.mapper.SfNuclearQualityPlanMapper.countSupplierPlanReferences", false)
                .getBoundSql(7L).getSql();
        try (var connection = java.sql.DriverManager.getConnection("jdbc:h2:mem:supplier-source-" + java.util.UUID.randomUUID()))
        {
            var ddl = connection.createStatement();
            ddl.execute("create table sf_supplier_witness_plan(source_plan_id bigint, plan_status int, del_flag varchar(20))");
            ddl.execute("insert into sf_supplier_witness_plan values(7,2,'0'),(7,5,'0'),(7,3,'99'),(8,2,'0')");
            try (var query = connection.prepareStatement(sql))
            {
                query.setLong(1, 7L);
                try (var rows = query.executeQuery()) { assertTrue(rows.next()); assertEquals(2, rows.getInt(1)); }
                ddl.execute("update sf_supplier_witness_plan set del_flag='100' where source_plan_id=7");
                try (var rows = query.executeQuery()) { assertTrue(rows.next()); assertEquals(0, rows.getInt(1)); }
            }
        }
    }
}
