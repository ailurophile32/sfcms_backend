package com.liangyu.system.service.impl;

import static org.junit.jupiter.api.Assertions.*;

import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;
import java.lang.reflect.Proxy;
import java.sql.PreparedStatement;
import java.util.ArrayList;
import java.util.TreeMap;
import org.apache.ibatis.binding.MapperMethod;
import org.apache.ibatis.builder.xml.XMLMapperBuilder;
import org.apache.ibatis.io.Resources;
import org.apache.ibatis.session.Configuration;
import org.junit.jupiter.api.Test;

/** 真实 MyBatis 展开校验：批量列表读取不能改变单项查询的过滤、排序和空集合边界。 */
class SfInternalWitnessListReadContextMapperTest
{
    private Configuration configuration() throws Exception
    {
        Configuration config = new Configuration();
        config.getTypeAliasRegistry().registerAliases("com.liangyu.common.core.domain.entity");
        for (String mapper : List.of("SfDictDataMapper", "SysUserMapper", "SysWorkflowTaskMapper",
                "SysWorkflowLogMapper", "SysWorkflowInstanceMapper", "SysWorkflowConfigMapper",
                "SysWorkflowConfigSnapshotMapper", "SfWitnessNoticeMapper", "SfWorkContactMapper",
                "SfRcaReportMapper", "SfInternalWitnessPlanMapper"))
        {
            String resource = "mapper/system/" + mapper + ".xml";
            try (var stream = Resources.getResourceAsStream(resource))
            {
                new XMLMapperBuilder(stream, config, resource, config.getSqlFragments()).parse();
            }
        }
        return config;
    }

    private String sql(Configuration config, String mapper, String id, Map<String, Object> parameters)
    {
        return config.getMappedStatement("com.liangyu.system.mapper." + mapper + "." + id, false)
                .getBoundSql(parameters).getSql().replaceAll("\\s+", " ").trim();
    }

    @Test
    void reusesExactDictionaryUserAndHistoricalRevisionQueries() throws Exception
    {
        Configuration config = configuration();
        Map<String, Object> parameters = Map.of("workAreaType", "work_area", "planProcessType", "plan_process",
                "witnessPointType", "witness_point", "userIds", List.of(1L, 7L), "sourcePlanIds", List.of(5L, 9L),
                "planIds", List.of(3L, 4L), "instanceIds", List.of(6L, 8L), "formKey", 6, "menuId", 119L, "userId", 7L);
        String combined = sql(config, "SfInternalWitnessPlanMapper", "selectListReadContext", parameters);
        String dictionary = sql(config, "SfDictDataMapper", "selectDictDataByDictType", Map.of("dictType", "work_area"));
        assertEquals(3, combined.split(Pattern.quote(dictionary), -1).length - 1);
        assertTrue(combined.contains(sql(config, "SysUserMapper", "selectWorkflowAssignees", parameters)));
        assertTrue(combined.contains(sql(config, "SfInternalWitnessPlanMapper", "selectNuclearPlanRevisions", parameters)));
        assertTrue(combined.contains(sql(config, "SysWorkflowInstanceMapper", "selectWorkflowReadContext", parameters)));
        assertTrue(combined.contains(sql(config, "SfWitnessNoticeMapper", "selectInternalPlanNoticeSummaries", parameters)));
        assertTrue(combined.contains(sql(config, "SysWorkflowConfigMapper", "selectEnabledWorkflowConfigByFormKey", parameters)));
        assertTrue(combined.contains(sql(config, "SysWorkflowConfigSnapshotMapper", "selectLatestWorkflowConfigSnapshotByFormKey", parameters)));
        assertTrue(combined.contains(sql(config, "SysUserMapper", "hasWorkflowStartAddPermission", parameters)));
        assertTrue(dictionary.contains("having count(1) = 1"));
        assertTrue(dictionary.contains("d.status = '0'"));
        assertTrue(dictionary.contains("t.del_flag = '0'"));
        assertTrue(combined.contains("jsonb_build_object('userId', v.user_id, 'nickName', v.nick_name)"));
    }

    @Test
    void bindsDistinctDictionaryValuesForListAndDetail() throws Exception
    {
        Configuration config = configuration();
        MapperMethod.ParamMap<Object> parameters = new MapperMethod.ParamMap<>();
        parameters.putAll(Map.of("workAreaType", "work_area", "planProcessType", "plan_process",
                "witnessPointType", "witness_point", "userIds", List.of(), "sourcePlanIds", List.of(),
                "planIds", List.of(), "instanceIds", List.of(), "internalPlanId", 3L));
        parameters.put("userId", 7L);
        parameters.put("formKey", 6);
        parameters.put("menuId", 119L);
        List<String> dictionaryParameters = List.of("workAreaType", "planProcessType", "witnessPointType");
        for (String id : List.of("selectListReadContext", "selectDetailReadContext"))
        {
            var statement = config.getMappedStatement("com.liangyu.system.mapper.SfInternalWitnessPlanMapper." + id, false);
            var boundSql = statement.getBoundSql(parameters);
            Map<Integer, Object> jdbcValues = new TreeMap<>();
            PreparedStatement jdbc = (PreparedStatement) Proxy.newProxyInstance(getClass().getClassLoader(),
                    new Class<?>[] { PreparedStatement.class }, (proxy, method, args) -> {
                        if (method.getName().startsWith("set") && args != null && args.length >= 2)
                            jdbcValues.put((Integer) args[0], args[1]);
                        return null;
                    });
            // 真正执行参数绑定，避免仅比较带问号的 SQL 而漏掉参数名丢失或三组字典串值。
            config.newParameterHandler(statement, parameters, boundSql).setParameters(jdbc);
            List<Object> dictionaries = new ArrayList<>();
            for (int i = 0; i < boundSql.getParameterMappings().size(); i++)
            {
                if (dictionaryParameters.contains(boundSql.getParameterMappings().get(i).getProperty()))
                    dictionaries.add(jdbcValues.get(i + 1));
            }
            assertEquals(List.of("work_area", "work_area", "plan_process", "plan_process",
                    "witness_point", "witness_point"), dictionaries, id);
        }
    }

    @Test
    void emptyIdsCannotLoadEveryUserOrAnUnrelatedPlanVersion() throws Exception
    {
        Configuration config = configuration();
        String combined = sql(config, "SfInternalWitnessPlanMapper", "selectListReadContext",
                Map.of("workAreaType", "work_area", "planProcessType", "plan_process",
                        "witnessPointType", "witness_point", "userIds", List.of(), "sourcePlanIds", List.of(),
                        "planIds", List.of(), "instanceIds", List.of()));
        assertFalse(combined.contains("from sys_user u"));
        assertFalse(combined.contains("from sf_nuclear_quality_plan"));
        assertFalse(combined.contains("in ()"));
        assertFalse(combined.contains("from sf_witness_notice"));
        assertFalse(combined.contains("from sys_workflow_instance"));
    }
}
