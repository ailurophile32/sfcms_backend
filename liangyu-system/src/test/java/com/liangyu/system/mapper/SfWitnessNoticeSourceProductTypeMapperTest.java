package com.liangyu.system.mapper;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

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

/**
 * 见证通知来源产品类型回归测试。
 * 供方来源读取台账产品快照，协议数量和工号是否匹配均不改变已保存事实。
 */
class SfWitnessNoticeSourceProductTypeMapperTest
{
    private SqlSession session;
    private SfWitnessNoticeMapper mapper;

    @BeforeEach
    void setUp() throws Exception
    {
        var dataSource = new UnpooledDataSource("org.h2.Driver",
                "jdbc:h2:mem:witness_notice_source_product_" + UUID.randomUUID() + ";MODE=MySQL", "sa", "");
        var configuration = new Configuration(new Environment("test", new JdbcTransactionFactory(), dataSource));
        String resource = "mapper/system/SfWitnessNoticeMapper.xml";
        try (var input = getClass().getClassLoader().getResourceAsStream(resource))
        {
            new XMLMapperBuilder(input, configuration, resource, configuration.getSqlFragments()).parse();
        }
        session = new SqlSessionFactoryBuilder().build(configuration).openSession(true);
        mapper = session.getMapper(SfWitnessNoticeMapper.class);
        try (var setup = session.getConnection().createStatement())
        {
            setup.execute("""
                    create table sf_supplier_witness_plan (
                      plan_id bigint primary key, job_no varchar(100), project_name varchar(200), del_flag varchar(20), product_type varchar(100)
                    )
                    """);
            setup.execute("""
                    create table sf_supervision_agreement (
                      agreement_id bigint primary key, factory_job_no_capacity varchar(100),
                      project_name varchar(200), product_type varchar(100), del_flag varchar(20)
                    )
                    """);
            setup.execute("insert into sf_supplier_witness_plan values (1, 'JOB-1', 'PROJECT-1', '0', '供方独立产品')");
        }
    }

    @AfterEach
    void tearDown()
    {
        if (session != null) session.close();
    }

    @Test
    void supplierProductSnapshotDoesNotDependOnMatchingAgreement() throws Exception
    {
        assertEquals("供方独立产品", mapper.selectSupplierSourceProductType(1L));
        try (var statement = session.getConnection().createStatement())
        {
            statement.execute("insert into sf_supervision_agreement values (10, 'JOB-1', 'PROJECT-1', ' Transformer ', '0')");
        }
        session.clearCache();
        assertEquals("供方独立产品", mapper.selectSupplierSourceProductType(1L));

        try (var statement = session.getConnection().createStatement())
        {
            statement.execute("insert into sf_supervision_agreement values (11, 'JOB-1', 'PROJECT-1', 'Turbine', '0')");
        }
        session.clearCache();
        assertEquals("供方独立产品", mapper.selectSupplierSourceProductType(1L));

        try (var statement = session.getConnection().createStatement())
        {
            statement.execute("update sf_supervision_agreement set del_flag = '11' where agreement_id = 11");
        }
        session.clearCache();
        assertEquals("供方独立产品", mapper.selectSupplierSourceProductType(1L));
        try (var statement = session.getConnection().createStatement())
        {
            statement.execute("update sf_supplier_witness_plan set del_flag = '1' where plan_id = 1");
        }
        session.clearCache();
        assertNull(mapper.selectSupplierSourceProductType(1L));
    }
}
