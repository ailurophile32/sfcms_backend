package com.liangyu.system.mapper;

import static org.junit.jupiter.api.Assertions.assertEquals;

import com.github.pagehelper.PageHelper;
import com.github.pagehelper.PageInfo;
import com.github.pagehelper.PageInterceptor;
import com.liangyu.system.domain.vo.SfDocumentArchiveCandidatePlan;
import java.util.List;
import java.util.Properties;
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
 * 资料归档候选工号查询：验证专用计数与列表过滤一致，并保留分页总数。
 */
class SfDocumentArchiveCandidateMapperTest
{
    private SqlSession session;
    private SfDocumentArchiveMapper mapper;

    @BeforeEach
    void setUp() throws Exception
    {
        var dataSource = new UnpooledDataSource("org.h2.Driver",
                "jdbc:h2:mem:archive_candidates_" + UUID.randomUUID() + ";MODE=MySQL", "sa", "");
        var configuration = new Configuration(new Environment("test", new JdbcTransactionFactory(), dataSource));
        var interceptor = new PageInterceptor();
        var properties = new Properties();
        properties.setProperty("helperDialect", "h2");
        interceptor.setProperties(properties);
        configuration.addInterceptor(interceptor);
        String resource = "mapper/system/SfDocumentArchiveMapper.xml";
        try (var input = getClass().getClassLoader().getResourceAsStream(resource))
        {
            new XMLMapperBuilder(input, configuration, resource, configuration.getSqlFragments()).parse();
        }
        session = new SqlSessionFactoryBuilder().build(configuration).openSession(true);
        mapper = session.getMapper(SfDocumentArchiveMapper.class);
        try (var setup = session.getConnection().createStatement())
        {
            setup.execute("""
                    create table sf_internal_witness_plan (
                      plan_id bigint primary key, job_no varchar(100), project_name varchar(200),
                      source_type int, component_name varchar(200), planned_witness_date date,
                      witness_point_type varchar(100), update_time timestamp, del_flag varchar(20))
                    """);
            setup.execute("""
                    create table sf_document_archive_package (
                      package_id bigint primary key, job_no varchar(100), internal_plan_id bigint,
                      del_flag varchar(20))
                    """);
            setup.execute("""
                    insert into sf_internal_witness_plan values
                      (1, 'J-001', '项目甲', 0, '组件甲', current_date, 'HW', current_timestamp, '0'),
                      (2, 'J-001', '项目甲', 0, '组件乙', current_date, 'R', current_timestamp, '0'),
                      (3, 'J-002', '项目乙', 2, '组件丙', current_date, 'H', current_timestamp, '0'),
                      (4, 'J-003', '项目丙', 2, '组件丁', current_date, 'H', current_timestamp, '0'),
                      (5, 'J-004', '项目丁', 2, '组件戊', current_date, 'H', current_timestamp, '9'),
                      (6, null, '项目戊', 2, '组件己', current_date, 'H', current_timestamp, '0')
                    """);
            setup.execute("insert into sf_document_archive_package values (1, 'J-003', 4, '0')");
        }
    }

    @AfterEach
    void tearDown()
    {
        PageHelper.clearPage();
        if (session != null) session.close();
    }

    @Test
    void countMatchesCandidateGroupsForAllFilterCases()
    {
        assertCandidates(null, List.of("J-001", "J-002"));
        assertCandidates("项目甲", List.of("J-001"));
        assertCandidates("组件乙", List.of("J-001"));
        assertCandidates("J-002", List.of("J-002"));
        assertCandidates("不存在", List.of());
    }

    @Test
    void manuallyCountedPagesKeepTotalAndRespectPageNumber()
    {
        long total = mapper.countCandidatePlans(null);
        PageHelper.startPage(1, 1).setCount(false).setTotal(total);
        List<SfDocumentArchiveCandidatePlan> first = mapper.selectCandidatePlans(null);
        assertEquals(1, first.size());
        assertEquals(-1, new PageInfo<>(first).getTotal());

        PageHelper.startPage(2, 1).setCount(false).setTotal(total);
        List<SfDocumentArchiveCandidatePlan> second = mapper.selectCandidatePlans(null);
        assertEquals(1, second.size());
        assertEquals(-1, new PageInfo<>(second).getTotal());
        assertEquals(List.of("J-001", "J-002"),
                List.of(first.get(0).getJobNo(), second.get(0).getJobNo()).stream().sorted().toList());

        PageHelper.startPage(9, 1).setReasonable(true).setCount(false).setTotal(total);
        List<SfDocumentArchiveCandidatePlan> clamped = mapper.selectCandidatePlans(null);
        assertEquals(second.get(0).getJobNo(), clamped.get(0).getJobNo());
    }

    private void assertCandidates(String filter, List<String> expectedJobNos)
    {
        List<String> actual = mapper.selectCandidatePlans(filter).stream()
                .map(SfDocumentArchiveCandidatePlan::getJobNo).sorted().toList();
        assertEquals(expectedJobNos, actual);
        assertEquals(actual.size(), mapper.countCandidatePlans(filter));
    }
}
