package com.liangyu.system.service.impl;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

import java.io.InputStream;
import java.sql.Connection;
import java.sql.Statement;
import org.apache.ibatis.builder.xml.XMLMapperBuilder;
import org.apache.ibatis.datasource.unpooled.UnpooledDataSource;
import org.apache.ibatis.mapping.Environment;
import org.apache.ibatis.session.Configuration;
import org.apache.ibatis.session.SqlSessionFactoryBuilder;
import org.apache.ibatis.transaction.jdbc.JdbcTransactionFactory;
import org.junit.jupiter.api.Test;
import com.liangyu.system.domain.SfWitnessPointTemplate;
import com.liangyu.system.mapper.SfWitnessPointTemplateMapper;

/** 使用真实 Mapper SQL 验证见证点模板六字段查询。 */
class SfWitnessPointTemplateMapperUniqueKeyTest
{
    @Test
    void matchQuerySeparatesWitnessPointAndNuclearFlag() throws Exception
    {
        var dataSource = new UnpooledDataSource("org.h2.Driver",
            "jdbc:h2:mem:witness_template_unique;DB_CLOSE_DELAY=-1", "sa", "");
        try (Connection connection = dataSource.getConnection(); Statement statement = connection.createStatement())
        {
            statement.execute("""
                create table sf_witness_point_template (
                  template_id bigint primary key, product_type varchar(100), is_nuclear tinyint,
                  work_area_value varchar(100), work_area_name varchar(100),
                  component_name varchar(100), witness_point_value varchar(100), witness_point_name varchar(100),
                  plan_process_value varchar(100), plan_process_name varchar(100), match_offset int,
                  create_user_id bigint, del_flag varchar(20), create_by varchar(64), create_time timestamp,
                  update_by varchar(64), update_time timestamp, remark varchar(500))
                """);
            statement.execute("""
                insert into sf_witness_point_template
                  (template_id, product_type, is_nuclear, work_area_value, component_name,
                   witness_point_value, plan_process_value, del_flag)
                values (1, 'product-a', 0, 'area-a', 'component-a', 'point-a', 'process-a', '0'),
                       (2, 'product-a', 0, 'area-a', 'component-a', 'point-b', 'process-a', '0'),
                       (3, 'product-a', 1, 'area-a', 'component-a', 'point-a', 'process-a', '0')
                """);
            statement.execute("update sf_witness_point_template set witness_point_name='检查' where template_id=3");
            statement.execute("""
                insert into sf_witness_point_template (template_id, product_type, is_nuclear, witness_point_name, del_flag)
                values (4, 'product-b', 1, '检查', '0'), (5, 'product-b', 0, '检查', '0'),
                       (6, 'product-b', 1, '检查', '1'), (7, 'product-b', 1, '其它工序', '0')
                """);
            statement.execute("""
                insert into sf_witness_point_template
                  (template_id, product_type, is_nuclear, component_name, witness_point_name, plan_process_value, del_flag)
                values (8, 'product-a', 1, 'component-b', '检查', 'wrong-component', '0'),
                       (9, 'product-a', 1, 'component-a', '其它检查', 'wrong-point', '0'),
                       (10, 'product-a', 1, 'component-a', '检查', 'another-process', '0')
                """);
        }
        Configuration configuration = new Configuration(
            new Environment("test", new JdbcTransactionFactory(), dataSource));
        String resource = "mapper/system/SfWitnessPointTemplateMapper.xml";
        try (InputStream input = getClass().getClassLoader().getResourceAsStream(resource))
        {
            new XMLMapperBuilder(input, configuration, resource, configuration.getSqlFragments()).parse();
        }
        try (var session = new SqlSessionFactoryBuilder().build(configuration).openSession())
        {
            var mapper = session.getMapper(SfWitnessPointTemplateMapper.class);
            SfWitnessPointTemplate key = new SfWitnessPointTemplate();
            key.setProductType("product-a");
            key.setWorkAreaValue("area-a");
            key.setComponentName("component-a");
            key.setPlanProcessValue("process-a");
            key.setIsNuclear(0);
            key.setWitnessPointValue("point-a");
            assertEquals(1L, mapper.selectWitnessPointTemplateByMatchKey(key).getTemplateId());
            key.setWitnessPointValue("point-b");
            assertEquals(2L, mapper.selectWitnessPointTemplateByMatchKey(key).getTemplateId());
            key.setWitnessPointValue("point-a");
            key.setIsNuclear(1);
            assertEquals(3L, mapper.selectWitnessPointTemplateByMatchKey(key).getTemplateId());
            key.setWitnessPointValue("point-c");
            assertNull(mapper.selectWitnessPointTemplateByMatchKey(key));
            // 产品、部件、见证点三项必须全等，缺少条件不得跨产品/部件匹配。
            assertEquals(java.util.List.of(3L, 10L), mapper.selectNuclearTemplatesByProductTypeAndProcess("product-a", "component-a", "检查")
                    .stream().map(SfWitnessPointTemplate::getTemplateId).toList());
            for (String product : new String[] { null, "", "   " })
                assertEquals(java.util.Set.of(), mapper.selectNuclearTemplatesByProductTypeAndProcess(product, "component-a", "检查")
                        .stream().map(SfWitnessPointTemplate::getTemplateId).collect(java.util.stream.Collectors.toSet()));
            for (String component : new String[] { null, "", "   ", "missing-component" })
                assertEquals(0, mapper.selectNuclearTemplatesByProductTypeAndProcess("product-a", component, "检查").size());
            assertEquals(java.util.List.of(8L), mapper.selectNuclearTemplatesByProductTypeAndProcess("product-a", "component-b", "检查")
                    .stream().map(SfWitnessPointTemplate::getTemplateId).toList());
        }
    }
}
