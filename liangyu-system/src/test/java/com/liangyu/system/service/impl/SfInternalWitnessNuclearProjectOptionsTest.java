package com.liangyu.system.service.impl;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

import com.liangyu.system.mapper.SfInternalWitnessPlanMapper;
import com.liangyu.system.domain.SfInternalWitnessPlan;
import java.io.InputStream;
import java.sql.Connection;
import java.sql.DriverManager;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.apache.ibatis.builder.xml.XMLMapperBuilder;
import org.apache.ibatis.builder.StaticSqlSource;
import org.apache.ibatis.io.Resources;
import org.apache.ibatis.datasource.unpooled.UnpooledDataSource;
import org.apache.ibatis.mapping.Environment;
import org.apache.ibatis.mapping.MappedStatement;
import org.apache.ibatis.mapping.SqlCommandType;
import org.apache.ibatis.session.Configuration;
import org.apache.ibatis.session.SqlSessionFactoryBuilder;
import org.apache.ibatis.transaction.jdbc.JdbcTransactionFactory;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

/** 使用真实 BoundSql 和 H2 内存数据验证项目去重、分页及计划精确过滤，不连接业务库。 */
@org.junit.jupiter.api.extension.ExtendWith(com.liangyu.system.utils.IntegrityTestSupport.class)
class SfInternalWitnessNuclearProjectOptionsTest
{
    private Configuration configuration;
    private static final String NS = "com.liangyu.system.mapper.SfInternalWitnessPlanMapper.";

    @BeforeEach
    void setUp() throws Exception
    {
        configuration = new Configuration();
        String resource = "mapper/system/SfInternalWitnessPlanMapper.xml";
        try (InputStream input = Resources.getResourceAsStream(resource))
        {
            new XMLMapperBuilder(input, configuration, resource, configuration.getSqlFragments()).parse();
        }
    }

    @Test
    void projectsAreDistinctPagedAndLimitedToSelectableNonBlankProjects() throws Exception
    {
        try (Connection connection = database())
        {
            assertEquals(List.of("alpha", "Alpha", "项目乙", "项目甲"), query(connection, "selectNuclearProjectOptions", params(null, null, 20, 0), 1));
            assertEquals(List.of("alpha", "Alpha"), query(connection, "selectNuclearProjectOptions", params(null, null, 2, 0), 1));
            assertEquals(List.of("项目乙", "项目甲"), query(connection, "selectNuclearProjectOptions", params(null, null, 2, 2), 1));
            assertEquals(List.of("项目甲"), query(connection, "selectNuclearProjectOptions", params("项目甲", null, 20, 0), 1));
            assertTrue(query(connection, "selectNuclearProjectOptions", params("不存在", null, 20, 0), 1).isEmpty());
        }
    }

    @Test
    void plansAreFilteredByExactProjectAndLegacyRequestsStillWork() throws Exception
    {
        try (Connection connection = database())
        {
            assertEquals(List.of("2", "1"), query(connection, "selectNuclearPlanOptions", params(null, "项目甲", 20, 0), 1));
            assertEquals(List.of("9"), query(connection, "selectNuclearPlanOptions", params(null, "Alpha", 20, 0), 1));
            assertEquals(List.of("10"), query(connection, "selectNuclearPlanOptions", params(null, "alpha", 20, 0), 1));
            assertEquals(List.of("2"), query(connection, "selectNuclearPlanOptions", params("Q2", "项目甲", 20, 0), 1));
            assertTrue(query(connection, "selectNuclearPlanOptions", params(null, "历史项目", 20, 0), 1).isEmpty());
            assertEquals(7, query(connection, "selectNuclearPlanOptions", params(null, null, 20, 0), 1).size());
        }
    }

    @Test
    void planTitleIsSearchableAndMappedWithoutChangingProjectOrSourceScope() throws Exception
    {
        try (Connection connection = database())
        {
            try (var statement = connection.createStatement())
            {
                statement.execute("update sf_nuclear_quality_plan set plan_title = '转子质量计划'");
                statement.execute("update sf_nuclear_quality_plan set plan_title = null where plan_id = 2");
            }
            assertEquals(List.of("1"), query(connection, "selectNuclearPlanOptions", params("转子质量", "项目甲", 20, 0), 1));
            assertEquals(List.of("10", "9", "8", "7", "3", "1"), query(connection, "selectNuclearPlanOptions", params("转子质量", null, 20, 0), 1));
            assertTrue(query(connection, "selectNuclearPlanOptions", params("不存在", "项目甲", 20, 0), 1).isEmpty());

            // 使用真实 MyBatis 结果映射；仅移除 H2 不支持的 PostgreSQL COLLATE。
            var mapping = new Configuration(new Environment("test", new JdbcTransactionFactory(), new UnpooledDataSource()));
            var original = configuration.getMappedStatement(NS + "selectNuclearPlanOptions", false);
            var bound = original.getBoundSql(params(null, "项目甲", 20, 0));
            // 只注册本次候选语句，不要求加载无关台账详情的跨 Mapper 流程片段。
            var sql = new StaticSqlSource(mapping, bound.getSql().replace(" COLLATE \"C\"", ""), bound.getParameterMappings());
            mapping.addMappedStatement(new MappedStatement.Builder(mapping, original.getId(), sql, SqlCommandType.SELECT)
                    .resultMaps(original.getResultMaps()).build());
            try (var session = new SqlSessionFactoryBuilder().build(mapping).openSession(connection))
            {
                List<SfInternalWitnessPlan> plans = session.selectList(NS + "selectNuclearPlanOptions", params(null, "项目甲", 20, 0));
                assertEquals(List.of(2L, 1L), plans.stream().map(SfInternalWitnessPlan::getSourcePlanId).toList());
                assertNull(plans.get(0).getPlanTitle());
                assertEquals("转子质量计划", plans.get(1).getPlanTitle());
            }
        }
    }

    @Test
    void postgresKeepsExactProjectCollationAndServiceForwardsPaginationAndLegacyNull()
    {
        var bound = configuration.getMappedStatement(NS + "selectNuclearPlanOptions", false)
                .getBoundSql(params(null, "Alpha", 20, 0));
        assertTrue(bound.getSql().contains("p.project_name COLLATE \"C\" = CAST(? AS text) COLLATE \"C\""));
        var mapper = mock(SfInternalWitnessPlanMapper.class);
        var service = new SfInternalWitnessPlanServiceImpl();
        ReflectionTestUtils.setField(service, "internalWitnessPlanMapper", mapper);
        service.selectNuclearProjectOptions(" 项目 ", 2, 10);
        verify(mapper).selectNuclearProjectOptions("项目", 3, 10, 10L);
        service.selectNuclearPlanOptions("Q", 2, 10, "Alpha");
        verify(mapper).selectNuclearPlanOptions("Q", 3, 10, 10L, "Alpha");
        service.selectNuclearPlanOptions("Q", 1, 10);
        verify(mapper).selectNuclearPlanOptions("Q", 3, 10, 0L, null);
    }

    private Connection database() throws Exception
    {
        Connection connection = DriverManager.getConnection("jdbc:h2:mem:nuclear_cascade_" + java.util.UUID.randomUUID() + ";MODE=PostgreSQL;NON_KEYWORDS=VALUE", "sa", "");
        try (var statement = connection.createStatement())
        {
            statement.execute("""
                    create table sf_nuclear_quality_plan (
                      plan_id bigint primary key, plan_scope smallint default 0, project_name varchar(200), product_type varchar(100),
                      plan_no varchar(100), revision varchar(50), form_json varchar, plan_title varchar,
                      status int, next_plan_id bigint, del_flag varchar(20));
                    insert into sf_nuclear_quality_plan (plan_id,project_name,plan_no,status,next_plan_id,del_flag) values
                      (1,'项目甲','Q1',3,null,'0'), (2,'项目甲','Q2',3,null,'0'),
                      (3,'项目乙','Q3',3,null,'0'), (4,'历史项目','Q4',3,5,'0'),
                      (5,'审批项目','Q5',2,null,'0'), (6,'删除项目','Q6',3,null,'6'),
                      (7,'','Q7',3,null,'0'), (8,'   ','Q8',3,null,'0'),
                      (9,'Alpha','Q9',3,null,'0'), (10,'alpha','Q10',3,null,'0');
                    insert into sf_nuclear_quality_plan (plan_id,plan_scope,project_name,plan_no,status,del_flag)
                      values (11,1,'供方项目不可进入厂内候选','SUP-1',3,'0');
                    """);
        }
        return connection;
    }

    private Map<String, Object> params(String filter, String project, int size, long offset)
    {
        Map<String, Object> params = new HashMap<>();
        params.put("filter", filter); params.put("projectName", project);
        params.put("completedStatus", 3); params.put("pageSize", size); params.put("offset", offset);
        return params;
    }

    private List<String> query(Connection connection, String name, Map<String, Object> params, int column) throws Exception
    {
        var bound = configuration.getMappedStatement(NS + name, false).getBoundSql(params);
        // H2 不支持 PostgreSQL 的命名 COLLATE；仅移除此方言标记，其余真实查询不变。
        String sql = bound.getSql().replace(" COLLATE \"C\"", "");
        try (var statement = connection.prepareStatement(sql))
        {
            for (int i = 0; i < bound.getParameterMappings().size(); i++)
                statement.setObject(i + 1, params.get(bound.getParameterMappings().get(i).getProperty()));
            try (var rows = statement.executeQuery())
            {
                List<String> result = new ArrayList<>();
                while (rows.next()) result.add(rows.getString(column));
                return result;
            }
        }
    }
}
