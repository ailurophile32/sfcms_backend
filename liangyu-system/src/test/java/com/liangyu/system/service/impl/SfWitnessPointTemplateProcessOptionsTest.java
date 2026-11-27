package com.liangyu.system.service.impl;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.io.InputStream;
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
import org.springframework.test.util.ReflectionTestUtils;
import com.liangyu.common.exception.ServiceException;
import com.liangyu.system.mapper.SfWitnessPointTemplateMapper;

/** 真实 Mapper + 内存数据库验证产品关联、字典授权及远程分页，不连接业务库。 */
class SfWitnessPointTemplateProcessOptionsTest
{
    private SqlSession session;
    private SfWitnessPointTemplateServiceImpl service;

    @BeforeEach
    void setUp() throws Exception
    {
        var source = new UnpooledDataSource("org.h2.Driver", "jdbc:h2:mem:" + UUID.randomUUID(), "sa", "");
        Configuration configuration = new Configuration(new Environment("test", new JdbcTransactionFactory(), source));
        String resource = "mapper/system/SfWitnessPointTemplateMapper.xml";
        try (InputStream input = getClass().getClassLoader().getResourceAsStream(resource))
        {
            new XMLMapperBuilder(input, configuration, resource, configuration.getSqlFragments()).parse();
        }
        session = new SqlSessionFactoryBuilder().build(configuration).openSession();
        try (var sql = session.getConnection().createStatement())
        {
            sql.execute("""
                create table sf_witness_point_template (
                  template_id bigint primary key, product_type varchar(100), is_nuclear varchar(1),
                  work_area_value varchar(100), work_area_name varchar(100), component_name varchar(100),
                  witness_point_value varchar(100), witness_point_name varchar(100), plan_process_value varchar(100),
                  plan_process_name varchar(100), match_offset int, create_user_id bigint, del_flag varchar(1),
                  create_by varchar(64), create_time timestamp, update_by varchar(64), update_time timestamp,
                  remark varchar(500))
                """);
            sql.execute("create table sf_dict_type (dict_id bigint, dict_type varchar(100), menu_id bigint, status varchar(1), del_flag varchar(1))");
            sql.execute("create table sf_dict_data (dict_code bigint, dict_id bigint, dict_label varchar(100), dict_value varchar(100), list_class varchar(100), dict_sort int, status varchar(1), del_flag varchar(1))");
            sql.execute("create table sf_dict_ref (dict_id bigint, menu_id bigint)");
            // 使用正式菜单 ID，验证跨菜单字典必须经引用才可见。
            Long menuId = (Long) ReflectionTestUtils.getField(SfWitnessPointTemplateServiceImpl.class, "WITNESS_TEMPLATE_MENU_ID");
            sql.execute("insert into sf_dict_type values (1, 'plan_process', 999999, '0', '0'), (2, 'plan_process', 999998, '0', '0')");
            sql.execute("insert into sf_dict_ref values (1, " + menuId + ")");
            sql.execute("""
                insert into sf_dict_data values
                  (1,1,'工序甲','P1','',1,'0','0'), (2,1,'工序乙','P2','',2,'0','0'),
                  (3,1,'停用工序','P3','',3,'1','0'), (4,1,'删除工序','P4','',4,'0','1'),
                  (5,2,'未授权工序','P5','',5,'0','0'), (6,1,'仅产品乙','P6','',6,'0','0'),
                  (7,1,'仅删除模板','P7','',7,'0','0')
                """);
            sql.execute("""
                insert into sf_witness_point_template (template_id,product_type,plan_process_value,del_flag) values
                  (1,'产品 A(甲)','P1','0'), (2,'产品 A(甲)','P1','0'), (3,'产品 A(甲)','P2','0'),
                  (4,'产品 A(甲)','P3','0'), (5,'产品 A(甲)','P4','0'), (6,'产品 A(甲)','P5','0'),
                  (7,'产品 A(甲)','P7','1'), (8,'产品乙','P6','0'), (9,'产品 A(甲)扩展','P6','0')
                """);
        }
        service = new SfWitnessPointTemplateServiceImpl();
        ReflectionTestUtils.setField(service, "templateMapper", session.getMapper(SfWitnessPointTemplateMapper.class));
    }

    @AfterEach
    void tearDown()
    {
        if (session != null) session.close();
    }

    @Test
    void returnsAllEnabledAuthorizedProcessesWithProductAssociatedFirst()
    {
        assertEquals(List.of("P1", "P2", "P6", "P7"), values(" 产品Ａ（甲） ", null, 1, 50, null));
        assertEquals(List.of("P6", "P1", "P2", "P7"), values("产品乙", null, 1, 50, null));
        // 无任何已有模板的新产品仍可检索并选用全部启用工序字典。
        assertEquals(List.of("P1", "P2", "P6", "P7"), values("未知产品", null, 1, 50, null));
        assertThrows(ServiceException.class, () -> values(" ", null, 1, 50, null));
    }

    @Test
    void searchesLabelsAndValuesIncludingUnassociatedAndPaginatesWithSelectedValueFirst() throws Exception
    {
        try (var sql = session.getConnection().createStatement())
        {
            sql.execute("insert into sf_dict_data values (636,1,'ceshigongxu','636','',636,'0','0')");
        }
        assertEquals(List.of("P2"), values("产品 A(甲)", "工序 乙", 1, 50, null));
        assertEquals(List.of("P1"), values("产品 A(甲)", "p1", 1, 50, null));
        assertEquals(List.of("636"), values("产品 A(甲)", "ces", 1, 50, null));
        assertEquals(List.of("636"), values("产品 A(甲)", "636", 1, 50, null));
        assertEquals(List.of("636"), values("产品 A(甲)", null, 1, 1, "636"));
        assertEquals(List.of("P1"), values("产品 A(甲)", null, 2, 1, "636"));
        assertEquals(List.of("P2"), values("产品 A(甲)", null, 1, 1, "P2"));
        assertEquals(List.of("P1"), values("产品 A(甲)", null, 2, 1, "P2"));
        assertEquals(List.of(), values("产品 A(甲)", null, 6, 1, null));
        assertEquals(List.of("P6", "P1", "P2", "P7", "636"), values("产品 A(甲)", null, 1, 50, "P6"));
        assertEquals(List.of("P1"), values("产品 A(甲)", "P1", 1, 50, "P2"));
        assertEquals(List.of("P1", "P2", "P6", "P7", "636"), values("产品 A(甲)", null, 0, null, null));
    }

    private List<Object> values(String product, String keyword, Integer page, Integer size, String selected)
    {
        return service.selectProductProcessOptions(product, keyword, page, size, selected).stream()
            .map(option -> option.get("value")).toList();
    }

    @Test
    void defaultsToFiftyAndCapsLargePagesWithoutLosingLaterOptions() throws Exception
    {
        try (var sql = session.getConnection().createStatement())
        {
            for (int i = 10; i < 65; i++)
            {
                sql.execute("insert into sf_dict_data values (" + i + ",1,'工序" + i + "','P" + i
                    + "',''," + i + ",'0','0')");
                sql.execute("insert into sf_witness_point_template (template_id,product_type,plan_process_value,del_flag)"
                    + " values (" + i + ",'多工序产品','P" + i + "','0')");
            }
        }
        // 共 55 条关联工序 + 4 条基础启用工序 = 59 条，每页上限 50 条，第 2 页余 9 条。
        assertEquals(50, values("多工序产品", null, 1, null, null).size());
        assertEquals(50, values("多工序产品", null, 1, 1000, null).size());
        assertEquals(9, values("多工序产品", null, 2, 50, null).size());
        assertEquals(List.of("P64"), values("多工序产品", null, 1, 1, "P64"));
    }

    @Test
    void exactAndPrefixMatchesPrecedeContainsMatchesAndPreferAssociatedWithinSameRank() throws Exception
    {
        try (var sql = session.getConnection().createStatement())
        {
            sql.execute("""
                insert into sf_dict_data values
                  (80,1,'甲工序','P80','',0,'0','0'),
                  (81,1,'工序','P81','',9,'0','0'),
                  (82,1,'工序丙','P82','',0,'0','0')
                """);
            sql.execute("insert into sf_witness_point_template (template_id,product_type,plan_process_value,del_flag)"
                + " values (80,'产品 A(甲)','P80','0'), (81,'产品 A(甲)','P81','0')");
        }
        // 完全匹配 P81 > 前缀匹配(已关联 P1, P2 > 未关联 P82) > 包含匹配 P80。
        assertEquals(List.of("P81", "P1", "P2", "P82", "P80"), values("产品 A(甲)", "工序", 1, 50, null));
    }
}
