package com.liangyu.system.mapper;

import static org.junit.jupiter.api.Assertions.*;

import com.liangyu.system.domain.SfWitnessNotice;
import java.util.Map;
import org.apache.ibatis.builder.xml.XMLMapperBuilder;
import org.apache.ibatis.mapping.BoundSql;
import org.apache.ibatis.session.Configuration;
import org.junit.jupiter.api.Test;

/** 绑定真实Mapper，防止菜单、供方入口和列表数据范围仍按已移除的配置名单放权。 */
class WitnessProjectManagerPermissionMapperTest
{
    @Test
    void instanceAndListVisibilityBindCurrentProjectManagerIdAcrossBothNoticeTypes() throws Exception
    {
        var configuration = new Configuration();
        for (String resource : new String[]{"mapper/system/SysWorkflowTaskMapper.xml", "mapper/system/SfWitnessNoticeMapper.xml"})
            try (var stream = getClass().getClassLoader().getResourceAsStream(resource))
            { new XMLMapperBuilder(stream, configuration, resource, configuration.getSqlFragments()).parse(); }
        String taskNamespace = SysWorkflowTaskMapper.class.getName() + ".";
        for (int formKey : new int[]{4, 8})
        {
            var params = Map.of("formKey", formKey, "userId", 7L);
            assertRuntimeSelection(configuration.getMappedStatement(taskNamespace + "existsWorkflowSupplementParticipant").getBoundSql(params), "userId");
        }
        assertRuntimeSelection(configuration.getMappedStatement(taskNamespace + "existsLegacySupplierParticipant")
                .getBoundSql(Map.of("userId", 7L)), "userId");
        var query = new SfWitnessNotice(); query.getParams().put("supplementViewerId", 7L);
        assertRuntimeSelection(configuration.getMappedStatement(SfWitnessNoticeMapper.class.getName() + ".selectWitnessNoticeList")
                .getBoundSql(query), "params.supplementViewerId");
    }

    private void assertRuntimeSelection(BoundSql bound, String userProperty)
    {
        String sql = bound.getSql();
        assertTrue(sql.contains("'witnessProjectManager'->>'userId'"));
        assertFalse(sql.contains("supplementUserIds"));
        assertTrue(sql.contains("invited"));
        assertTrue(sql.contains("manual"));
        assertTrue(bound.getParameterMappings().stream().anyMatch(parameter -> userProperty.equals(parameter.getProperty())));
    }
}
