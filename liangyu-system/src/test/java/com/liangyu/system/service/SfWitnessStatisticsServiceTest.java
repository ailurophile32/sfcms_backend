package com.liangyu.system.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.liangyu.common.exception.ServiceException;
import com.liangyu.system.mapper.SfWitnessStatisticsMapper;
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

/** 执行真实Mapper SQL，验证同集合汇总/分页、跨年、重复关联及数据缺口，不连接业务数据库。 */
class SfWitnessStatisticsServiceTest
{
    private SqlSession session;
    private SfWitnessStatisticsService service;

    @BeforeEach
    void setUp() throws Exception
    {
        var source = new UnpooledDataSource("org.h2.Driver", "jdbc:h2:mem:statistics_" + UUID.randomUUID()
                + ";MODE=MySQL", "sa", "");
        var configuration = new Configuration(new Environment("test", new JdbcTransactionFactory(), source));
        configuration.setMapUnderscoreToCamelCase(false);
        String resource = "mapper/system/SfWitnessStatisticsMapper.xml";
        try (var input = getClass().getClassLoader().getResourceAsStream(resource))
        {
            new XMLMapperBuilder(input, configuration, resource, configuration.getSqlFragments()).parse();
        }
        session = new SqlSessionFactoryBuilder().build(configuration).openSession(true);
        service = new SfWitnessStatisticsService(session.getMapper(SfWitnessStatisticsMapper.class));
        execute("""
                create table sf_internal_witness_plan(plan_id bigint primary key, job_no varchar(100),
                  project_name varchar(100), component_name varchar(100), witness_point_name varchar(100),
                  witness_result int, del_flag varchar(20));
                create table sf_supplier_witness_plan(plan_id bigint primary key, job_no varchar(100),
                  project_name varchar(100), component_name varchar(100), witness_point varchar(100),
                  witness_result int, del_flag varchar(20));
                create table sf_witness_notice(notice_id bigint primary key, internal_plan_id bigint,
                  supplier_plan_id bigint, notice_no varchar(100), execution_json varchar(1000), status int,
                  del_flag varchar(20));
                """);
    }

    @AfterEach
    void close() { session.close(); }

    @Test
    void countsPlansOnceAndExposesMissingInvalidAndConflictingDates() throws Exception
    {
        for (int id = 1; id <= 8; id++) plan(id, 1);
        plan(9, 0);
        plan(10, null);
        notice(11, 1, "2027-01-02", 1, "0");
        notice(12, 1, "2027-01-02", 2, "0");
        notice(13, 1, null, 1, "0");
        notice(21, 2, "2026-12-31", 2, "0");
        notice(31, 3, null, 1, "0");
        notice(41, 4, "2026-02-30", 2, "0");
        notice(51, 5, "2026-09-01", 1, "0");
        notice(52, 5, "2026-10-01", 2, "0");
        notice(61, 6, "2026-09-01", 3, "0");
        notice(71, 7, "2026-09-01", 2, "71");
        notice(81, 8, "2026-09-01", 2, "0");
        execute("update sf_internal_witness_plan set del_flag = '8' where plan_id = 8");
        notice(91, 9, "2026-09-01", 2, "0");
        notice(101, 10, "2026-09-01", 2, "0");

        var summary = service.summary(2027, 1);
        assertEquals(1, summary.witnessCount());
        assertEquals(5, summary.dateIssueCount());
        assertEquals(summary.witnessCount(), summary.trend().stream().mapToLong(SfWitnessStatisticsService.Trend::count).sum());
        var details = service.details(2027, 1, false, 1, 20);
        assertEquals(summary.witnessCount(), details.total());
        assertEquals(3, details.rows().getFirst().notices().size());
        assertEquals(1, service.summary(2026, null).witnessCount());
        var issues = service.details(2020, 4, true, 1, 20);
        assertEquals(5, issues.total());
        assertTrue(issues.rows().stream().allMatch(row -> row.executionDate() == null));
        assertTrue(issues.rows().stream().anyMatch(row -> row.dateIssue().contains("冲突")));

        execute("update sf_witness_notice set execution_json = '{\"executionDate\":\"2027-01-03\"}' where notice_id = 31");
        assertEquals(2, service.summary(2027, 1).witnessCount());
        assertEquals(4, service.summary(2027, 1).dateIssueCount());
        execute("update sf_internal_witness_plan set del_flag = '3' where plan_id = 3");
        assertEquals(1, service.summary(2027, 1).witnessCount());
    }

    @Test
    void keysetBatchesDoNotSplitOrDuplicatePlansAndPaginateTheFullSet() throws Exception
    {
        for (int id = 1; id <= 502; id++)
        {
            plan(id, 1);
            notice(id * 10, id, "2026-09-29", 1, "0");
        }
        notice(5021, 502, "2026-09-29", 2, "0");
        assertEquals(502, service.summary(2026, 9).witnessCount());
        var page = service.details(2026, 9, false, 26, 20);
        assertEquals(502, page.total());
        assertEquals(java.util.List.of(2L, 1L), page.rows().stream().map(SfWitnessStatisticsService.Detail::planId).toList());
        assertEquals(0, service.summary(2025, 9).witnessCount());
        assertEquals(0, service.details(2026, 9, false, Integer.MAX_VALUE, 100).rows().size());
    }

    @Test
    void rejectsInvalidPeriodAndUnboundedPaging()
    {
        assertThrows(ServiceException.class, () -> service.summary(0, 1));
        assertThrows(ServiceException.class, () -> service.summary(2026, 13));
        assertThrows(ServiceException.class, () -> service.details(2026, null, false, 0, 20));
        assertThrows(ServiceException.class, () -> service.details(2026, null, false, 1, 101));
    }

    @Test
    void separatesSubjectKeysAndKeepsOverviewAlignedWithSubjectDetails() throws Exception
    {
        plan(1, 1);
        notice(10, 1, "2026-09-01", 1, "0");
        execute("insert into sf_supplier_witness_plan values(1, 'SUPPLIER', '供方项目', '铸件', 'R', 2, '0'), (2, 'SUPPLIER-2', '供方项目', '铸件', 'R', 1, '0')");
        execute("insert into sf_witness_notice values(20, null, 1, 'SUPPLIER-NOTICE', '{\"executionDate\":\"2026-08-01\"}', 1, '0'), (21, null, 1, 'SAME-DATE', '{\"executionDate\":\"2026-08-01\"}', 2, '0'), (22, 1, 1, 'AMBIGUOUS-SOURCE', '{\"executionDate\":\"2026-10-01\"}', 1, '0')");
        var overview = service.overview(2026, null);
        assertEquals(1, overview.internal().witnessCount());
        assertEquals(1, overview.supplier().witnessCount());
        assertEquals(1, overview.supplier().dateIssueCount());
        var supplier = service.details(SfWitnessStatisticsService.Subject.SUPPLIER, 2026, 8, false, 1, 20);
        assertEquals(1, supplier.total());
        assertEquals("SUPPLIER", supplier.rows().getFirst().jobNo());
        assertEquals(2, supplier.rows().getFirst().notices().size());
        assertEquals("非一次通过", supplier.rows().getFirst().resultLabel());
        assertEquals(0, service.summary(SfWitnessStatisticsService.Subject.SUPPLIER, 2026, 9).witnessCount());
        assertEquals(1, service.summary(2026, 9).witnessCount());
        assertEquals(1, service.details(SfWitnessStatisticsService.Subject.SUPPLIER, 1900, 1, true, 1, 20).total());
        execute("update sf_witness_notice set execution_json = '{\"executionDate\":\"2026-09-01\"}' where notice_id = 21");
        assertEquals(0, service.summary(SfWitnessStatisticsService.Subject.SUPPLIER, 2026, null).witnessCount());
        assertEquals(2, service.summary(SfWitnessStatisticsService.Subject.SUPPLIER, 2026, null).dateIssueCount());
        execute("update sf_supplier_witness_plan set del_flag = '1' where plan_id = 2");
        assertEquals(1, service.summary(SfWitnessStatisticsService.Subject.SUPPLIER, 2026, null).dateIssueCount());
    }

    @Test
    void stockKeepsNullAndUnwitnessedSeparateAndExcludesDeletedPlans() throws Exception
    {
        plan(1, null);
        plan(2, 0);
        plan(3, 1);
        plan(4, 2);
        plan(5, 3);
        plan(6, 4);
        plan(7, 99);
        plan(8, 1);
        execute("update sf_internal_witness_plan set del_flag = '8' where plan_id = 8");
        execute("insert into sf_supplier_witness_plan values(1, 'S', '供方', '部件', 'R', 0, '0')");
        notice(10, 3, "2026-09-01", 1, "0");
        notice(11, 3, "2026-09-01", 2, "0");
        var stock = service.stock();
        assertEquals(7, stock.internal().total());
        assertEquals(4, stock.internal().registeredCount());
        assertEquals(7, stock.internal().results().size());
        assertEquals("未登记结果", stock.internal().results().getFirst().label());
        assertEquals("未见证", stock.internal().results().get(1).label());
        assertEquals("未识别结果（99）", stock.internal().results().getLast().label());
        assertEquals(1, stock.supplier().total());
        assertEquals(0, stock.supplier().registeredCount());
        execute("update sf_supplier_witness_plan set del_flag = '1'");
        assertEquals(0, service.stock().supplier().total());
        assertTrue(service.stock().supplier().results().isEmpty());
    }

    private void plan(int id, Integer result) throws Exception
    {
        execute("insert into sf_internal_witness_plan values(" + id + ", 'JOB', '项目', '部件', '见证点', " + result + ", '0')");
    }

    private void notice(int id, int planId, String date, int status, String deleted) throws Exception
    {
        try (var statement = session.getConnection().prepareStatement("insert into sf_witness_notice values(?, ?, null, ?, ?, ?, ?)"))
        {
            statement.setInt(1, id); statement.setInt(2, planId); statement.setString(3, "NOTICE-" + id);
            statement.setString(4, date == null ? "{\"witnessDate\":\"2026-09-29\"}" : "{\"executionDate\":\"" + date + "\"}");
            statement.setInt(5, status); statement.setString(6, deleted); statement.executeUpdate();
        }
    }

    private void execute(String sql) throws Exception
    {
        try (var statement = session.getConnection().createStatement()) { statement.execute(sql); }
        // 测试直接用JDBC改变来源，模拟下一次HTTP查询前须清除本测试复用会话的一级缓存。
        session.clearCache();
    }
}

