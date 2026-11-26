package com.liangyu.system.mapper;

import static org.junit.jupiter.api.Assertions.*;

import java.util.Map;
import org.apache.ibatis.builder.xml.XMLMapperBuilder;
import org.apache.ibatis.session.Configuration;
import org.junit.jupiter.api.Test;

/** 验证实际 MyBatis 绑定、JSONB 参数化和 CAS 条件；不连接业务数据库。 */
class SfWitnessNoticeExportAliasConfigMapperTest
{
    @Test
    void configurationReadsAndWritesAreTemplateScopedAndCompareVersions() throws Exception
    {
        String resource = "mapper/system/SfWitnessNoticeExportAliasConfigMapper.xml";
        var config = new Configuration();
        try (var input = getClass().getClassLoader().getResourceAsStream(resource))
        {
            assertNotNull(input);
            new XMLMapperBuilder(input, config, resource, config.getSqlFragments()).parse();
        }
        String namespace = SfWitnessNoticeExportAliasConfigMapper.class.getName() + ".";
        var params = Map.of("templateType", 1, "expectedVersion", 4, "userId", 7L, "aliasesJson", "{\"notice_entry.serialNo\":\"55\"}");
        var update = config.getMappedStatement(namespace + "updateAliases").getBoundSql(params);
        String sql = update.getSql().replaceAll("\\s+", " ").trim();
        assertTrue(sql.contains("aliases_json = CAST(? AS jsonb)"));
        assertTrue(sql.contains("template_type = ? AND version = ? AND del_flag = '0'"));
        assertTrue(sql.contains("version = version + 1"));
        assertEquals(java.util.List.of("aliasesJson", "userId", "templateType", "expectedVersion"),
                update.getParameterMappings().stream().map(p -> p.getProperty()).toList());
        String insert = config.getMappedStatement(namespace + "insertIfAbsent").getBoundSql(params).getSql();
        assertTrue(insert.contains("ON CONFLICT (template_type) DO NOTHING"));
        assertFalse(insert.contains("DO UPDATE"));
        assertTrue(config.getMappedStatement(namespace + "selectByType").getBoundSql(params).getSql().contains("aliases_json::text"));
        assertEquals(3, config.getResultMap(namespace + "Config").getResultMappings().size());
    }
}
