package com.liangyu.system.utils;

import static org.junit.jupiter.api.Assertions.*;
import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import org.apache.ibatis.builder.xml.XMLMapperBuilder;
import org.apache.ibatis.session.Configuration;
import org.junit.jupiter.api.Test;

class NuclearQualityPlanRevisionSqlTest
{
    @Test void productionMapperExpandsSafeRevisionExpressionForPostgresVerification() throws Exception
    {
        String resource = "mapper/system/SfNuclearQualityPlanMapper.xml";
        String xml;
        try (var input = getClass().getClassLoader().getResourceAsStream(resource))
        {
            xml = new String(input.readAllBytes(), StandardCharsets.UTF_8);
        }
        xml = xml.replace("</mapper>", """
                <select id="revisionProbe" resultType="string">
                  select <include refid="effectiveRevisionExpression"/> as revision
                  from (values (cast(#{templateType} as integer),cast(#{formJson} as text),cast(#{revision} as text)))
                       p(template_type,form_json,revision)
                </select></mapper>
                """);
        var configuration = new Configuration();
        new XMLMapperBuilder(new ByteArrayInputStream(xml.getBytes(StandardCharsets.UTF_8)),
                configuration, resource, configuration.getSqlFragments()).parse();
        String namespace = "com.liangyu.system.mapper.SfNuclearQualityPlanMapper.";
        var probe = configuration.getMappedStatement(namespace + "revisionProbe").getBoundSql(Map.of());
        assertEquals(3, probe.getParameterMappings().size());
        assertTrue(probe.getSql().contains("cast(case when p.form_json is json object"));
        assertTrue(probe.getSql().contains("jsonb_exists"));
        assertFalse(probe.getSql().contains("${"));
        Path directory = Path.of("target/nuclear-revision-evidence"); Files.createDirectories(directory);
        Files.writeString(directory.resolve("revision-probe.sql"), probe.getSql());
        var query = new com.liangyu.system.domain.SfNuclearQualityPlan();
        query.getParams().put("currentUsername", "HDT5-1");
        Files.writeString(directory.resolve("list.sql"), configuration.getMappedStatement(namespace + "selectNuclearQualityPlanList").getBoundSql(query).getSql());
        query.getParams().put("pageOrderBy", SfNuclearQualityPlanOrderBy.resolveListOrderBy("revision", "ascend"));
        String sorted = configuration.getMappedStatement(namespace + "selectNuclearQualityPlanList").getBoundSql(query).getSql();
        assertTrue(sorted.contains("order by revision asc"));
    }
}
