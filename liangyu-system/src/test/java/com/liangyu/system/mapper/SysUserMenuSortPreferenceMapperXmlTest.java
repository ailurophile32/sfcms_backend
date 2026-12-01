package com.liangyu.system.mapper;

import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.InputStream;
import java.util.List;
import java.util.Map;
import org.apache.ibatis.builder.xml.XMLMapperBuilder;
import org.apache.ibatis.mapping.MappedStatement;
import org.apache.ibatis.session.Configuration;
import org.junit.jupiter.api.Test;
import com.liangyu.system.domain.SysUserMenuSortPreference;

/**
 * 个人菜单排序 Mapper XML SQL 契约测试。
 */
class SysUserMenuSortPreferenceMapperXmlTest
{
    @Test
    void mapperStatementsTargetUserMenuSortPreferenceTableWithUserScope() throws Exception
    {
        Configuration configuration = mapperConfiguration();
        String prefix = "com.liangyu.system.mapper.SysUserMenuSortPreferenceMapper.";

        String selectSql = sql(configuration, prefix + "selectByUserId", Map.of("userId", 7L));
        assertTrue(selectSql.contains("sys_user_menu_sort_preference"));
        assertTrue(selectSql.contains("user_id = ?"));
        assertTrue(selectSql.contains("parent_id"));
        assertTrue(selectSql.contains("order_num"));

        String deleteSql = sql(configuration, prefix + "deleteByUserId", Map.of("userId", 7L));
        assertTrue(deleteSql.contains("DELETE FROM sys_user_menu_sort_preference"));
        assertTrue(deleteSql.contains("user_id = ?"));

        SysUserMenuSortPreference item = new SysUserMenuSortPreference();
        item.setUserId(7L);
        item.setMenuId(157L);
        item.setParentId(0L);
        item.setOrderNum(1);
        item.setCreateBy("tester");
        item.setCreateUserId(7L);
        item.setUpdateBy("tester");
        item.setUpdateUserId(7L);

        String insertSql = sql(configuration, prefix + "batchInsert", Map.of("preferences", List.of(item)));
        assertTrue(insertSql.contains("INSERT INTO sys_user_menu_sort_preference"));
        assertTrue(insertSql.contains("menu_id"));
        assertTrue(insertSql.contains("parent_id"));
        assertTrue(insertSql.contains("order_num"));
        assertTrue(insertSql.contains("create_user_id"));
        assertTrue(insertSql.contains("update_user_id"));
    }

    private Configuration mapperConfiguration() throws Exception
    {
        String resource = "mapper/system/SysUserMenuSortPreferenceMapper.xml";
        Configuration configuration = new Configuration();
        try (InputStream input = getClass().getClassLoader().getResourceAsStream(resource))
        {
            assertNotNull(input);
            new XMLMapperBuilder(input, configuration, resource, configuration.getSqlFragments()).parse();
        }
        return configuration;
    }

    private String sql(Configuration configuration, String statementId, Object parameter)
    {
        MappedStatement statement = configuration.getMappedStatement(statementId);
        return statement.getBoundSql(parameter).getSql().replaceAll("\\s+", " ").trim();
    }
}
