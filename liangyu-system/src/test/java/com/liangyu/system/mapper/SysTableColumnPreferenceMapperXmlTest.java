package com.liangyu.system.mapper;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;

import java.io.InputStream;
import java.util.List;
import java.util.Map;
import org.apache.ibatis.builder.xml.XMLMapperBuilder;
import org.apache.ibatis.mapping.MappedStatement;
import org.apache.ibatis.session.Configuration;
import org.junit.jupiter.api.Test;
import com.liangyu.system.domain.SysTableColumnOverride;

/**
 * 表格列偏好Mapper XML数据库契约测试。
 *
 * 功能职责：验证用户个人偏好SQL只访问个人偏好表实际存在的字段。
 * 输入：Mapper XML及一条最小用户偏好记录。
 * 输出：用户查询、宽度保存和设置保存SQL均不引用系统默认专属字段。
 * 约束：不连接数据库，仅校验MyBatis解析后的SQL结构。
 */
class SysTableColumnPreferenceMapperXmlTest
{
    /** 验证个人偏好SQL不引用系统显示名称和用户可定制性字段。 */
    @Test
    void userPreferenceSqlExcludesSystemDefaultOnlyColumns() throws Exception
    {
        Configuration configuration = mapperConfiguration();
        SysTableColumnOverride value = new SysTableColumnOverride();
        value.setUserId(7L);
        value.setTableName("system-user");
        value.setColumnKey("userName");
        value.setColumnWidth(160);
        value.setColumnVisible("1");
        value.setColumnPosition("none");
        value.setColumnOrder(0);
        Map<String, Object> parameters = Map.of("overrides", List.of(value));

        String selectSql = sql(configuration,
                "com.liangyu.system.mapper.SysTableColumnPreferenceMapper.selectUserOverrides",
                Map.of("userId", 7L, "tableName", "system-user"));
        String allSelectSql = sql(configuration,
                "com.liangyu.system.mapper.SysTableColumnPreferenceMapper.selectAllUserOverrides",
                Map.of("userId", 7L));
        String widthSql = sql(configuration,
                "com.liangyu.system.mapper.SysTableColumnPreferenceMapper.upsertUserWidths",
                parameters);
        String settingsSql = sql(configuration,
                "com.liangyu.system.mapper.SysTableColumnPreferenceMapper.upsertUserSettings",
                parameters);

        for (String userSql : List.of(selectSql, allSelectSql, widthSql, settingsSql))
        {
            assertFalse(userSql.contains("display_name"));
            assertFalse(userSql.contains("user_customizable"));
        }
    }

    /** 加载表格列偏好Mapper配置。 */
    private Configuration mapperConfiguration() throws Exception
    {
        String resource = "mapper/system/SysTableColumnPreferenceMapper.xml";
        Configuration configuration = new Configuration();
        configuration.getTypeAliasRegistry().registerAlias(
                "SysTableColumnOverride", SysTableColumnOverride.class);
        try (InputStream input = getClass().getClassLoader().getResourceAsStream(resource))
        {
            assertNotNull(input);
            new XMLMapperBuilder(input, configuration, resource,
                    configuration.getSqlFragments()).parse();
        }
        return configuration;
    }

    /** 获取规范化后的映射SQL。 */
    private String sql(Configuration configuration, String statementId, Object parameter)
    {
        MappedStatement statement = configuration.getMappedStatement(statementId);
        return statement.getBoundSql(parameter).getSql().replaceAll("\s+", " ").trim();
    }
}
