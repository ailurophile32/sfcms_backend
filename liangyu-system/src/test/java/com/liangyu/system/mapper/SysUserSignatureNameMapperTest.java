package com.liangyu.system.mapper;

import static org.junit.jupiter.api.Assertions.*;
import java.util.List;
import java.util.UUID;
import org.apache.ibatis.builder.xml.XMLMapperBuilder;
import org.apache.ibatis.datasource.unpooled.UnpooledDataSource;
import org.apache.ibatis.mapping.Environment;
import org.apache.ibatis.session.Configuration;
import org.apache.ibatis.session.SqlSessionFactoryBuilder;
import org.apache.ibatis.transaction.jdbc.JdbcTransactionFactory;
import org.junit.jupiter.api.Test;

/** 实际执行姓名匹配SQL：同名全部保留，空集合不扩大查询，已删除身份不参与匹配。 */
class SysUserSignatureNameMapperTest
{
    @Test void exactDisplayNamesKeepDuplicatesAndIgnoreDeletedWithoutFilteringDisabledUsers() throws Exception
    {
        var source = new UnpooledDataSource("org.h2.Driver", "jdbc:h2:mem:signature_" + UUID.randomUUID() + ";MODE=PostgreSQL", "sa", "");
        var config = new Configuration(new Environment("test", new JdbcTransactionFactory(), source));
        String resource = "mapper/system/SysUserMapper.xml";
        try (var stream = getClass().getClassLoader().getResourceAsStream(resource))
        { new XMLMapperBuilder(stream, config, resource, config.getSqlFragments()).parse(); }
        try (var session = new SqlSessionFactoryBuilder().build(config).openSession())
        {
            try (var statement = session.getConnection().createStatement())
            {
                statement.execute("create table sys_user(user_id bigint, user_name varchar(100), nick_name varchar(100), del_flag varchar(20), status varchar(1))");
                statement.execute("insert into sys_user values (1,'u1','张三','0','0'),(2,'u2','张三','0','1'),(3,'u3','张三','3','0'),"
                        + "(4,'fallback','','0','0'),(5,'u5','张三丰','0','0'),(6,'张三','别名','0','0')");
            }
            SysUserMapper mapper = session.getMapper(SysUserMapper.class);
            assertEquals(List.of(1L, 2L), mapper.selectSignatureUsersByDisplayNames(List.of("张三")).stream().map(user -> user.getUserId()).sorted().toList());
            assertEquals(4L, mapper.selectSignatureUsersByDisplayNames(List.of("fallback")).get(0).getUserId());
            assertTrue(mapper.selectSignatureUsersByDisplayNames(List.of()).isEmpty());
            assertTrue(mapper.selectSignatureUsersByDisplayNames(List.of("不存在")).isEmpty());
        }
    }
}
