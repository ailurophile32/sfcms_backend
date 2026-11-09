package com.liangyu.system.mapper;

import static org.junit.jupiter.api.Assertions.*;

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
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/** 执行真实权限 SQL，覆盖七业务隔离、即时撤权、停用及管理员身份。 */
class SysWorkflowStartPermissionMapperTest
{
    private SqlSession session;
    private SysUserMapper mapper;

    @BeforeEach
    void setup() throws Exception
    {
        var source = new UnpooledDataSource("org.h2.Driver",
                "jdbc:h2:mem:start_" + UUID.randomUUID() + ";MODE=PostgreSQL", "sa", "");
        var config = new Configuration(new Environment("test", new JdbcTransactionFactory(), source));
        config.getTypeAliasRegistry().registerAliases("com.liangyu.common.core.domain.entity");
        String resource = "mapper/system/SysUserMapper.xml";
        try (var stream = getClass().getClassLoader().getResourceAsStream(resource))
        {
            new XMLMapperBuilder(stream, config, resource, config.getSqlFragments()).parse();
        }
        session = new SqlSessionFactoryBuilder().build(config).openSession();
        mapper = session.getMapper(SysUserMapper.class);
        sql("create table sys_user(user_id bigint primary key, status varchar(1), del_flag varchar(20), active_flag varchar(1))");
        sql("create table sys_role(role_id bigint primary key, role_key varchar(50), status varchar(1), del_flag varchar(20))");
        sql("create table sys_user_role(user_id bigint, role_id bigint, primary key(user_id,role_id))");
        sql("create table sys_menu(menu_id bigint primary key, parent_id bigint, menu_type varchar(1), status varchar(1), del_flag varchar(20), perms varchar(200))");
        sql("create table sys_role_menu(role_id bigint, menu_id bigint, primary key(role_id,menu_id))");
        sql("insert into sys_user values (1,'0','0','Y'),(100,'0','0','Y'),(200,'0','0','Y')");
        sql("insert into sys_role values (1,'super','0','0'),(10,'editor','0','0'),(20,'admin','0','0')");
        sql("insert into sys_user_role values (100,10)");
        for (long menu : new long[] {153,221,155,156,157,158,189})
        {
            sql("insert into sys_menu values (" + menu + ",0,'C','0','0','business:list')");
            sql("insert into sys_menu values (" + (menu + 1000) + "," + menu + ",'F','0','0','business:add')");
        }
    }

    @AfterEach
    void close() { session.close(); }

    private void sql(String query) throws Exception
    {
        try (var statement = session.getConnection().createStatement()) { statement.execute(query); }
        session.clearCache();
    }

    @ParameterizedTest
    @ValueSource(longs = {153,221,155,156,157,158,189})
    void onlyAddOnTheCorrespondingMenuGrantsStart(long menu) throws Exception
    {
        assertFalse(mapper.hasWorkflowStartAddPermission(menu,100L));
        sql("insert into sys_menu values (9000," + menu + ",'F','0','0','business:submit')");
        sql("insert into sys_role_menu values (10,9000)");
        assertFalse(mapper.hasWorkflowStartAddPermission(menu,100L));
        sql("update sys_menu set perms='business:withdraw' where menu_id=9000");
        assertFalse(mapper.hasWorkflowStartAddPermission(menu,100L));
        sql("update sys_menu set perms='business:edit' where menu_id=9000");
        assertFalse(mapper.hasWorkflowStartAddPermission(menu,100L));
        sql("insert into sys_role_menu values (10," + (menu+1000) + ")");
        assertTrue(mapper.hasWorkflowStartAddPermission(menu,100L));
        assertFalse(mapper.hasWorkflowStartAddPermission(menu == 153 ? 189L : 153L,100L));
        sql("delete from sys_role_menu where menu_id=" + (menu+1000));
        assertFalse(mapper.hasWorkflowStartAddPermission(menu,100L));
    }

    @Test
    void disabledOrDeletedIdentitiesAndMenusCannotStart() throws Exception
    {
        sql("insert into sys_role_menu values (10,1189)");
        assertTrue(mapper.hasWorkflowStartAddPermission(189L,100L));
        for (String change : new String[] {
                "update sys_user set status='1' where user_id=100", "update sys_user set active_flag='N' where user_id=100",
                "update sys_user set del_flag='100' where user_id=100", "update sys_role set status='1' where role_id=10",
                "update sys_role set del_flag='10' where role_id=10", "update sys_menu set status='1' where menu_id=1189",
                "update sys_menu set del_flag='1189' where menu_id=1189", "update sys_menu set status='1' where menu_id=189"})
        {
            sql(change);
            assertFalse(mapper.hasWorkflowStartAddPermission(189L,100L), change);
            sql("update sys_user set status='0',active_flag='Y',del_flag='0'");
            sql("update sys_role set status='0',del_flag='0'");
            sql("update sys_menu set status='0',del_flag='0'");
        }
    }

    @Test
    void administratorsFollowExistingFullPermissionRules() throws Exception
    {
        assertTrue(mapper.hasWorkflowStartAddPermission(189L,1L));
        sql("insert into sys_user_role values (200,20)");
        assertTrue(mapper.hasWorkflowStartAddPermission(189L,200L));
        sql("update sys_role set status='1' where role_id=20");
        assertFalse(mapper.hasWorkflowStartAddPermission(189L,200L));
        sql("insert into sys_user_role values (200,1)");
        assertTrue(mapper.hasWorkflowStartAddPermission(189L,200L));
        assertFalse(mapper.hasWorkflowStartAddPermission(999L,1L));
        assertFalse(mapper.hasWorkflowStartAddPermission(189L,null));
    }
}
