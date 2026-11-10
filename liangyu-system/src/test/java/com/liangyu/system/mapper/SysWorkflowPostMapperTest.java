package com.liangyu.system.mapper;

import static org.junit.jupiter.api.Assertions.assertEquals;

import com.liangyu.common.core.domain.entity.SysUser;
import com.liangyu.system.domain.WorkflowPostOption;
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

/** 执行真实岗位 SQL：下拉只列启用岗位并带部门前缀，取人只含启用岗位下的可用用户。 */
class SysWorkflowPostMapperTest
{
    private SqlSession session;
    private SysWorkflowPostMapper mapper;

    @BeforeEach
    void setup() throws Exception
    {
        var source = new UnpooledDataSource("org.h2.Driver",
                "jdbc:h2:mem:post_" + UUID.randomUUID() + ";MODE=PostgreSQL", "sa", "");
        var config = new Configuration(new Environment("test", new JdbcTransactionFactory(), source));
        String resource = "mapper/system/SysWorkflowPostMapper.xml";
        try (var stream = getClass().getClassLoader().getResourceAsStream(resource))
        {
            new XMLMapperBuilder(stream, config, resource, config.getSqlFragments()).parse();
        }
        session = new SqlSessionFactoryBuilder().build(config).openSession();
        mapper = session.getMapper(SysWorkflowPostMapper.class);
        sql("create table sys_dept(dept_id bigint primary key, dept_name varchar(50), del_flag varchar(20))");
        sql("create table sys_hrp_post(post_id bigint primary key, post_name varchar(100), dept_id bigint, status varchar(1))");
        sql("create table sys_user(user_id bigint primary key, post_id bigint, status varchar(1), del_flag varchar(20), active_flag varchar(1))");
        sql("insert into sys_dept values (1,'制造部','0'),(2,'质量部','0')");
        sql("insert into sys_hrp_post values (10,'工程师',1,'0'),(11,'工程师',2,'0'),(12,'主管',null,'0'),(13,'停用岗',1,'1')");
        sql("insert into sys_user values (100,10,'0','0','Y'),(101,10,'1','0','Y'),(102,10,'0','0','N'),"
                + "(103,10,'0','103','Y'),(104,11,'0','0','Y'),(105,13,'0','0','Y')");
    }

    @AfterEach
    void close()
    {
        session.close();
    }

    private void sql(String query) throws Exception
    {
        try (var statement = session.getConnection().createStatement())
        {
            statement.execute(query);
        }
    }

    @Test
    void optionsListEnabledPostsWithDepartmentPrefixAndPaging()
    {
        List<String> labels = mapper.selectWorkflowPostOptions(null, null, 50, 0L).stream()
                .map(WorkflowPostOption::getLabel).toList();
        assertEquals(List.of("制造部 / 工程师", "质量部 / 工程师", "主管（未匹配部门）"), labels);
        assertEquals(List.of(11L), mapper.selectWorkflowPostOptions("质量", null, 50, 0L).stream()
                .map(WorkflowPostOption::getPostId).toList());
        assertEquals(1, mapper.selectWorkflowPostOptions(null, null, 1, 1L).size());
    }

    @Test
    void selectedIdsIncludeDisabledPostForEcho()
    {
        List<WorkflowPostOption> posts = mapper.selectWorkflowPostOptions(null, List.of(13L), null, null);
        assertEquals(1, posts.size());
        assertEquals("1", posts.get(0).getStatus());
    }

    @Test
    void postUsersOnlyContainAvailableUsersOfEnabledPosts()
    {
        List<SysUser> users = mapper.selectWorkflowPostUsers(List.of(10L, 11L, 12L, 13L));
        assertEquals(List.of(100L, 104L), users.stream().map(SysUser::getUserId).toList());
        assertEquals(List.of(10L, 11L), users.stream().map(SysUser::getPostId).toList());
    }
}
