package com.liangyu.system.mapper;

import static org.junit.jupiter.api.Assertions.assertEquals;

import com.liangyu.system.domain.DeptPostUserCandidate;
import com.liangyu.system.domain.WorkflowPostOption;
import com.liangyu.system.domain.WorkflowPostUser;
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

/** 执行真实岗位 SQL：下拉按“部门 + 岗位名”去重，取人覆盖分组内全部启用岗位的可用用户。 */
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
        sql("create table sys_hrp_post(post_id bigint primary key, post_name varchar(100), hrp_dept_code varchar(64), "
                + "dept_id bigint, status varchar(1))");
        sql("create table sys_user(user_id bigint primary key, user_name varchar(30), nick_name varchar(30), post_id bigint, "
                + "status varchar(1), del_flag varchar(20), active_flag varchar(1), user_type varchar(2) default '00')");
        sql("insert into sys_dept values (1,'制造部','0'),(2,'质量部','0')");
        // 14 与 10 同部门同名（含首尾空格），15/16/17 未匹配本地部门，按 HRP 组织编码区分。
        sql("insert into sys_hrp_post values (10,'工程师','H1',1,'0'),(11,'工程师','H2',2,'0'),(13,'停用岗','H1',1,'1'),"
                + "(14,' 工程师 ','H1',1,'0'),(15,'主管','X1',null,'0'),(16,'主管','X2',null,'0'),(17,'主管',null,null,'0')");
        sql("insert into sys_user(user_id,user_name,nick_name,post_id,status,del_flag,active_flag) values "
                + "(100,'u100','甲',10,'0','0','Y'),(101,'u101','乙',10,'1','0','Y'),"
                + "(102,'u102','丙',10,'0','0','N'),(103,'u103','丁',10,'0','103','Y'),(104,'u104','戊',11,'0','0','Y'),"
                + "(105,'u105','己',13,'0','0','Y'),(106,'u106','庚',14,'0','0','Y'),(107,'u107','辛',15,'0','0','Y')");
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
    void groupOptionsMergeSameNamePostsWithinDepartmentOnly()
    {
        List<WorkflowPostOption> groups = mapper.selectWorkflowPostGroups(null, null, 50, 0L);
        assertEquals(List.of("制造部 / 工程师", "质量部 / 工程师", "主管（未匹配部门）", "主管（未匹配部门）", "主管（未匹配部门）"),
                groups.stream().map(WorkflowPostOption::getLabel).toList());
        assertEquals(2, groups.get(0).getPostCount());
        assertEquals(List.of("X1", "X2"), groups.subList(2, 4).stream().map(WorkflowPostOption::getHrpDeptCode).toList());
        assertEquals(List.of("质量部 / 工程师"), mapper.selectWorkflowPostGroups("质量", null, 50, 0L).stream()
                .map(WorkflowPostOption::getLabel).toList());
        assertEquals(1, mapper.selectWorkflowPostGroups(null, null, 1, 1L).size());
    }

    @Test
    void selectedGroupsIncludeDisabledGroupForEcho()
    {
        WorkflowPostOption disabled = WorkflowPostOption.parseGroupKey(WorkflowPostOption.groupKey(1L, null, "停用岗"));
        List<WorkflowPostOption> groups = mapper.selectWorkflowPostGroups(null, List.of(disabled), null, null);
        assertEquals(1, groups.size());
        assertEquals("1", groups.get(0).getStatus());
    }

    @Test
    void groupUsersCoverEverySameNamePostOfTheDepartment()
    {
        List<WorkflowPostUser> users = mapper.selectWorkflowPostGroupUsers(List.of(
                WorkflowPostOption.parseGroupKey(WorkflowPostOption.groupKey(1L, null, "工程师")),
                WorkflowPostOption.parseGroupKey(WorkflowPostOption.groupKey(null, "X1", "主管")),
                WorkflowPostOption.parseGroupKey(WorkflowPostOption.groupKey(null, null, "主管"))));
        assertEquals(List.of(100L, 106L, 107L), users.stream().map(WorkflowPostUser::getUserId).toList());
        assertEquals(WorkflowPostOption.groupKey(1L, null, "工程师"), users.get(1).getGroupKey());
        assertEquals("庚", users.get(1).getNickName());
    }

    @Test
    void inactiveUsersOnlyContainNormalUnactivatedUsersOfTheGroup()
    {
        // 10/14 同属“制造部 / 工程师”：102 正常未激活计入，101 停用、103 已删除不计入。
        List<WorkflowPostUser> users = mapper.selectWorkflowPostGroupInactiveUsers(List.of(
                WorkflowPostOption.parseGroupKey(WorkflowPostOption.groupKey(1L, null, "工程师")),
                WorkflowPostOption.parseGroupKey(WorkflowPostOption.groupKey(2L, null, "工程师"))));
        assertEquals(List.of(102L), users.stream().map(WorkflowPostUser::getUserId).toList());
        assertEquals(WorkflowPostOption.groupKey(1L, null, "工程师"), users.get(0).getGroupKey());
        assertEquals("丙", users.get(0).getNickName());
    }

    @Test
    void legacyPostIdsResolveToTheirGroupKey()
    {
        List<WorkflowPostOption> posts = mapper.selectWorkflowPostOptions(null, List.of(14L, 15L), null, null);
        assertEquals(List.of(WorkflowPostOption.groupKey(1L, null, "工程师"), WorkflowPostOption.groupKey(null, "X1", "主管")),
                posts.stream().map(WorkflowPostOption::getKey).toList());
    }

    @Test
    void deptPostUserCandidatesOnlyReturnCurrentDepartmentActivePostsAndNormalUsers() throws Exception
    {
        sql("insert into sys_hrp_post values (20,'部长','H1',1,'0'),(21,'部长兼总工','H1',1,'0'),"
                + "(22,'部长','H1',1,'1'),(23,'部长','H2',2,'0')");
        sql("insert into sys_user(user_id,user_name,nick_name,post_id,status,del_flag,active_flag,user_type) values "
                + "(200,'m1','张部长',20,'0','0','Y','00'),(201,'m2','李未激活',21,'0','0','N','00'),"
                + "(202,'m3','停用人',20,'1','0','Y','00'),(203,'m4','已删人',20,'0','203','Y','00'),"
                + "(204,'m5','停用岗人',22,'0','0','Y','00'),(205,'m6','他部部长',23,'0','0','Y','00'),"
                + "(206,'m7','外部人',20,'0','0','Y','01')");

        List<DeptPostUserCandidate> candidates = mapper.selectDeptPostUserCandidates(1L, "部长");

        assertEquals(List.of(200L, 201L), candidates.stream().map(DeptPostUserCandidate::getUserId).toList());
        assertEquals(List.of("Y", "N"), candidates.stream().map(DeptPostUserCandidate::getActiveFlag).toList());
    }
}
