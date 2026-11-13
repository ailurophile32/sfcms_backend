package com.liangyu.system.mapper;

import static org.junit.jupiter.api.Assertions.*;

import com.liangyu.common.core.domain.DataScopeCondition;
import com.liangyu.common.core.domain.entity.SysUser;
import com.liangyu.system.domain.SfInternalWitnessPlan;
import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.apache.ibatis.builder.xml.XMLMapperBuilder;
import org.apache.ibatis.datasource.unpooled.UnpooledDataSource;
import org.apache.ibatis.mapping.BoundSql;
import org.apache.ibatis.mapping.Environment;
import org.apache.ibatis.session.Configuration;
import org.apache.ibatis.session.SqlSessionFactoryBuilder;
import org.apache.ibatis.transaction.jdbc.JdbcTransactionFactory;
import org.junit.jupiter.api.Test;

/** 使用真实 Mapper 展开和执行权限片段，验证恶意参数不能成为 SQL。 */
class SecondScanSqlSecurityTest
{
    private Configuration load(String mapper, String extra) throws Exception
    {
        var config = new Configuration();
        String resource = "mapper/system/" + mapper + ".xml";
        try (var input = getClass().getClassLoader().getResourceAsStream(resource))
        {
            assertNotNull(input);
            String xml = new String(input.readAllBytes(), StandardCharsets.UTF_8)
                    .replace("</mapper>", extra + "</mapper>");
            new XMLMapperBuilder(new ByteArrayInputStream(xml.getBytes(StandardCharsets.UTF_8)),
                    config, resource, config.getSqlFragments()).parse();
        }
        return config;
    }

    @Test
    void fixedSortBranchesRejectRawSqlAndKeepEveryRegisteredDirection() throws Exception
    {
        String[][] cases = {
                {"SysRoleMapper", "selectRoleList", "r.role_name"},
                {"SfDictTypeMapper", "selectDictTypeList", "d.dict_type"},
                {"SfWorkAreaStaffMapper", "selectWorkAreaStaffList", "staff_count"},
                {"SfWitnessPointTemplateMapper", "selectWitnessPointTemplateList", "work_area_value"},
                {"SfInternalWitnessPlanMapper", "selectInternalWitnessPlanList", "p.job_no"}
        };
        for (String[] item : cases)
        {
            // 抽取真实排序节点，避免无关查询字段给此测试增加业务 fixture。
            String resource = "mapper/system/" + item[0] + ".xml";
            String xml;
            try (var in = getClass().getClassLoader().getResourceAsStream(resource))
            { xml = new String(in.readAllBytes(), StandardCharsets.UTF_8); }
            String select = xml.substring(xml.indexOf("<select id=\"" + item[1] + "\""));
            String choose = select.substring(select.indexOf("<choose>"), select.indexOf("</choose>") + 9);
            var config = load(item[0], "<select id=\"sortProbe\" resultType=\"string\">select 1 " + choose + "</select>");
            var statement = config.getMappedStatement("com.liangyu.system.mapper." + item[0] + ".sortProbe", false);
            for (String direction : List.of("asc NULLS FIRST", "desc NULLS LAST"))
            {
                String token = item[2] + " " + direction;
                assertTrue(statement.getBoundSql(Map.of("params", Map.of("pageOrderBy", token)))
                        .getSql().contains("order by " + token));
            }
            String attack = item[2] + " desc; SELECT pg_sleep(10)--";
            String sql = statement.getBoundSql(Map.of("params", Map.of("pageOrderBy", attack))).getSql();
            assertFalse(sql.contains("pg_sleep"));
            assertFalse(sql.contains("${"));
        }
    }

    @Test
    void permissionsExecuteAsBoundValuesAndRejectForgedMaps() throws Exception
    {
        var config = load("SysUserMapper", """
                <select id="scopeProbe" resultType="long">
                  <bind name="_scope" value="@com.liangyu.common.core.domain.DataScopeCondition@from(params.dataScope)"/>
                  select u.user_id from sys_user u join sys_dept d on d.dept_id = u.dept_id
                  where 1 = 1 <include refid="boundDataScope"/> order by u.user_id
                </select>
                """);
        var ds = new UnpooledDataSource("org.h2.Driver", "jdbc:h2:mem:scope_" + UUID.randomUUID() + ";MODE=PostgreSQL", "sa", "");
        config.setEnvironment(new Environment("test", new JdbcTransactionFactory(), ds));
        try (var session = new SqlSessionFactoryBuilder().build(config).openSession(true);
                var setup = session.getConnection().createStatement())
        {
            setup.execute("create table sys_dept(dept_id bigint primary key, ancestors varchar)");
            setup.execute("create table sys_user(user_id bigint primary key, dept_id bigint)");
            setup.execute("create table sys_role_dept(role_id bigint, dept_id bigint)");
            setup.execute("insert into sys_dept values(10,'0'),(20,'0'),(30,'0')");
            setup.execute("insert into sys_user values(1,10),(2,20),(3,30)");
            setup.execute("insert into sys_role_dept values(901,20),(902,30)");
            String id = "com.liangyu.system.mapper.SysUserMapper.scopeProbe";
            assertEquals(List.of(1L, 2L, 3L), session.selectList(id, Map.of("params", Map.of("dataScope", DataScopeCondition.unrestricted()))));
            assertEquals(List.of(1L), session.selectList(id, Map.of("params", Map.of("dataScope",
                    new DataScopeCondition(false, true, false, false, 10L, 2L, List.of())))));
            assertEquals(List.of(2L), session.selectList(id, Map.of("params", Map.of("dataScope",
                    new DataScopeCondition(false, false, false, true, 10L, 2L, List.of())))));
            assertEquals(List.of(2L, 3L), session.selectList(id, Map.of("params", Map.of("dataScope",
                    new DataScopeCondition(false, false, false, false, 10L, 1L, List.of(901L, 902L))))));
            for (Object forged : List.of("OR 1=1 --", Map.of("unrestricted", true), DataScopeCondition.denied()))
                assertTrue(session.selectList(id, Map.of("params", Map.of("dataScope", forged))).isEmpty());
        }
    }

    @Test
    void nestedSelectedOptionsAndDepartmentTreeKeepBoundScope() throws Exception
    {
        var query = new SysUser();
        query.getParams().put("dataScope", new DataScopeCondition(false, false, true, false, 12345L, 67890L, List.of()));
        BoundSql sql = load("SysUserMapper", "").getMappedStatement("com.liangyu.system.mapper.SysUserMapper.selectUserOptionsByIds", false)
                .getBoundSql(Map.of("user", query, "userIds", List.of(1L)));
        assertTrue(sql.getSql().contains("string_to_array(ancestors, ','))"));
        assertFalse(sql.getSql().contains("12345"));
        assertEquals(3, sql.getParameterMappings().size());
        var role = new com.liangyu.common.core.domain.entity.SysRole();
        role.getParams().put("dataScope", new DataScopeCondition(false, true, false, false, 12345L, null, List.of()));
        BoundSql roleSql = load("SysRoleMapper", "").getMappedStatement("com.liangyu.system.mapper.SysRoleMapper.selectRoleOptionsByIds", false)
                .getBoundSql(Map.of("role", role, "roleIds", List.of(2L)));
        assertTrue(roleSql.getSql().contains("d.dept_id = ?"));
        assertFalse(roleSql.getSql().contains("12345"));
        assertEquals(2, roleSql.getParameterMappings().size());
    }

    @Test
    void singleAndBatchInsertsBindHostileValuesAndReturnKeys() throws Exception
    {
        var config = load("SfInternalWitnessPlanMapper", "");
        var plan = new SfInternalWitnessPlan();
        plan.setJobNo("x'); DROP TABLE sf_internal_witness_plan;--");
        plan.setCreateBy("operator");
        String ns = "com.liangyu.system.mapper.SfInternalWitnessPlanMapper.";
        var single = config.getMappedStatement(ns + "insertInternalWitnessPlan", false).getBoundSql(plan);
        var batch = config.getMappedStatement(ns + "insertInternalWitnessPlans", false).getBoundSql(Map.of("plans", List.of(plan, plan)));
        assertFalse(single.getSql().contains("DROP TABLE"));
        assertFalse(batch.getSql().contains("DROP TABLE"));
        assertTrue(batch.getSql().contains("returning plan_id, active_key"));
        assertEquals(single.getParameterMappings().size() * 2, batch.getParameterMappings().size());
        plan.setCreateBy(null);
        assertEquals(single.getParameterMappings().size() - 1,
                config.getMappedStatement(ns + "insertInternalWitnessPlan", false).getBoundSql(plan).getParameterMappings().size());
    }
}
