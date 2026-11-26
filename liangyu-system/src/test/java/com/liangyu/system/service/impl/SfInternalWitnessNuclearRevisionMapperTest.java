package com.liangyu.system.service.impl;

import static org.junit.jupiter.api.Assertions.*;

import java.util.List;
import java.util.Map;
import org.apache.ibatis.builder.xml.XMLMapperBuilder;
import org.apache.ibatis.io.Resources;
import org.apache.ibatis.session.Configuration;
import org.junit.jupiter.api.Test;

/** 离线解析真实 Mapper，锁定历史核电版本读取条件及显式映射，不连接任何数据库。 */
class SfInternalWitnessNuclearRevisionMapperTest
{
    @Test
    void versionLookupUsesExactIdsWithoutLatestOrApprovalFiltering() throws Exception
    {
        var configuration = new Configuration();
        String resource = "mapper/system/SfInternalWitnessPlanMapper.xml";
        try (var input = Resources.getResourceAsStream(resource))
        {
            new XMLMapperBuilder(input, configuration, resource, configuration.getSqlFragments()).parse();
        }
        String namespace = "com.liangyu.system.mapper.SfInternalWitnessPlanMapper.";
        // 只验证本次独立查询，不强制解析其他菜单的跨 Mapper include。
        var statement = configuration.getMappedStatement(namespace + "selectNuclearPlanRevisions", false);
        var bound = statement.getBoundSql(Map.of("sourcePlanIds", List.of(7L, 8L)));
        String sql = bound.getSql().replaceAll("\\s+", " ");
        assertTrue(sql.contains("revision as nuclear_plan_revision"));
        assertTrue(sql.contains("del_flag = '0' and plan_id in"));
        assertEquals(2, bound.getParameterMappings().size());
        assertFalse(sql.contains("next_plan_id")); assertFalse(sql.contains("status"));
        assertTrue(statement.getResultMaps().get(0).getResultMappings().stream().anyMatch(mapping ->
                "nuclearPlanRevision".equals(mapping.getProperty()) && "nuclear_plan_revision".equals(mapping.getColumn())));
        for (String query : List.of("selectNuclearPlanOptions", "selectNuclearPlanSnapshot"))
        {
            String querySql = configuration.getMappedStatement(namespace + query, false).getBoundSql(Map.of()).getSql();
            assertTrue(querySql.contains("p.revision as nuclear_plan_revision"));
            assertTrue(querySql.contains("jsonb_extract_path_text"));
            assertTrue(querySql.contains("when 0 then 'process' when 1 then 'componentName'"));
            assertTrue(querySql.contains("as component_name"));
            assertTrue(configuration.getMappedStatement(namespace + query, false).getResultMaps().get(0)
                    .getResultMappings().stream().anyMatch(mapping -> "componentName".equals(mapping.getProperty())
                            && "component_name".equals(mapping.getColumn())));
        }
    }
}
