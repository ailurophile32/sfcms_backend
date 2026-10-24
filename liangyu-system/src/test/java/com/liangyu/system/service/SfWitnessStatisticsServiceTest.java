package com.liangyu.system.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.liangyu.common.exception.ServiceException;
import com.liangyu.system.domain.vo.SfStatisticsCategoryCount;
import com.liangyu.system.enums.SfWitnessProductClass;
import com.liangyu.system.mapper.SfWitnessStatisticsMapper;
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
                  witness_result int, is_over_point int default 0, del_flag varchar(20),
                  product_type varchar(100) default '');
                create table sf_supplier_witness_plan(plan_id bigint primary key, job_no varchar(100),
                  project_name varchar(100), component_name varchar(100), witness_point varchar(100),
                  witness_result int, del_flag varchar(20));
                create table sf_witness_notice(notice_id bigint primary key, internal_plan_id bigint,
                  supplier_plan_id bigint, notice_no varchar(100), execution_json varchar(1000), status int,
                  del_flag varchar(20), product_type int default 0);
                create table sf_supervision_agreement(agreement_id bigint primary key,
                  factory_job_no_capacity varchar(100), project_name varchar(200), product_type varchar(100),
                  del_flag varchar(20));
                create table sf_rca_report(report_id bigint primary key, issue_category int, compile_date date,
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
        execute("insert into sf_witness_notice(notice_id, internal_plan_id, supplier_plan_id, notice_no, execution_json, status, del_flag) values(20, null, 1, 'SUPPLIER-NOTICE', '{\"executionDate\":\"2026-08-01\"}', 1, '0'), (21, null, 1, 'SAME-DATE', '{\"executionDate\":\"2026-08-01\"}', 2, '0'), (22, 1, 1, 'AMBIGUOUS-SOURCE', '{\"executionDate\":\"2026-10-01\"}', 1, '0')");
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

    @Test
    void boardSplitsSubjectsClassesAndProductTypesAndExcludesSkippedFromPassRate() throws Exception
    {
        classified(1, 1, "汽轮机", 0, "2026-09-05");
        classified(2, 2, "汽轮机", 0, "2026-09-10");
        classified(3, 1, "发电机", 1, "2026-09-12");
        execute("update sf_internal_witness_plan set is_over_point = 1 where plan_id = 3");
        classified(4, 3, "", 1, "2026-08-01");
        classified(5, 1, "发电机", 1, null);
        plan(6, 1);
        supplierWithAgreement();

        var board = service.board(new SfWitnessStatisticsService.Filter(2026, 9, null, null));
        var total = board.total();
        assertEquals(4, total.witnessCount());
        assertEquals(2, total.firstPassCount());
        assertEquals(1, total.nonFirstPassCount());
        assertEquals(1, total.skippedCount());
        assertEquals(3, total.judgedCount());
        assertEquals(2.0 / 3, total.passRate(), 1e-9);
        assertEquals(2, total.dateIssueCount());
        assertEquals(3, board.subjects().internal().witnessCount());
        assertEquals(1, board.subjects().supplier().witnessCount());
        assertEquals(3, board.trend().get(8).internal());
        assertEquals(1, board.trend().get(8).supplier());
        assertEquals(1, board.trend().get(7).internal());

        var regular = board.classes().get(0);
        assertEquals("常规", regular.label());
        assertEquals(3, regular.total().witnessCount());
        assertEquals("汽轮机", regular.productTypes().getFirst().productType());
        assertEquals(2, regular.productTypes().getFirst().counts().witnessCount());
        assertEquals("阀门", regular.productTypes().get(1).productType());
        var nuclear = board.classes().get(1);
        assertEquals(1, nuclear.total().witnessCount());
        assertEquals(1, nuclear.total().skippedCount());
        assertEquals(0, nuclear.total().firstPassCount());
        assertNull(nuclear.total().passRate());
        assertEquals(1, nuclear.total().dateIssueCount());
        assertEquals(1, nuclear.trend().get(7).internal());
        var unclassified = board.classes().get(2);
        assertNull(unclassified.productClass());
        assertEquals("未分类", unclassified.label());
        assertEquals(1, unclassified.total().dateIssueCount());

        var nuclearOnly = service.board(new SfWitnessStatisticsService.Filter(2026, 9, null, SfWitnessProductClass.NUCLEAR));
        assertEquals(1, nuclearOnly.total().witnessCount());
        assertEquals(1, nuclearOnly.total().dateIssueCount());
        assertEquals(0, nuclearOnly.trend().get(8).supplier());
        var supplierOnly = service.board(new SfWitnessStatisticsService.Filter(2026, 9,
                SfWitnessStatisticsService.Subject.SUPPLIER, null));
        assertNull(supplierOnly.subjects().internal());
        assertEquals(1, supplierOnly.total().witnessCount());
        assertEquals(0, supplierOnly.total().dateIssueCount());
        var internalNuclear = service.details(SfWitnessStatisticsService.Subject.INTERNAL,
                new SfWitnessStatisticsService.Filter(2026, 9, null, SfWitnessProductClass.NUCLEAR),
                null, false, 1, 20);
        assertEquals(4, internalNuclear.rows().getFirst().resultCode());
        assertEquals("越点", internalNuclear.rows().getFirst().resultLabel());
    }

    @Test
    void filteredDetailsMatchBoardCountsAndSupplierTypeComesFromActiveAgreement() throws Exception
    {
        classified(1, 1, "汽轮机", 0, "2026-09-05");
        classified(2, 2, "汽轮机", 0, "2026-09-10");
        classified(4, 3, "", 1, "2026-08-01");
        supplierWithAgreement();
        var regular = new SfWitnessStatisticsService.Filter(2026, 9, null, SfWitnessProductClass.REGULAR);
        assertEquals(2, service.details(SfWitnessStatisticsService.Subject.INTERNAL, regular, null, false, 1, 20).total());
        assertEquals(2, service.details(SfWitnessStatisticsService.Subject.INTERNAL, regular, "汽轮机", false, 1, 20).total());
        var year = new SfWitnessStatisticsService.Filter(2026, null, null, null);
        var empty = service.details(SfWitnessStatisticsService.Subject.INTERNAL, year, "未填写", false, 1, 20);
        assertEquals(1, empty.total());
        assertEquals("核电", empty.rows().getFirst().productClassLabel());
        var supplier = service.details(SfWitnessStatisticsService.Subject.SUPPLIER, regular, null, false, 1, 20);
        assertEquals(1, supplier.total());
        assertEquals("阀门", supplier.rows().getFirst().productType());
        assertEquals(1, supplier.rows().getFirst().resultCode());
    }

    @Test
    void dashboardCountsRcaByCompileMonthAndContactsBySubjectWithinOneFilter() throws Exception
    {
        execute("""
                insert into sf_rca_report values(1, 0, '2026-09-03', '0'), (2, 1, '2026-09-30', '0'),
                  (3, 0, '2026-10-01', '0'), (4, 2, '2026-09-10', '4'), (5, 3, '2025-09-10', '0');
                """);
        var contacts = mock(ISfWorkContactService.class);
        when(contacts.selectSubmitCounts(2026, "tester", 7L)).thenReturn(List.of(
                count(1, 0, 9, 2), count(0, 1, 9, 1), count(1, 2, 8, 5)));
        var dashboard = new SfStatisticsDashboardService(service, session.getMapper(SfWitnessStatisticsMapper.class), contacts);
        var all = new SfStatisticsDashboardService.Access(true, true, true, true, true);

        var result = dashboard.dashboard(new SfWitnessStatisticsService.Filter(2026, 9, null, null), all, "tester", 7L);
        assertEquals(2, result.rca().total());
        assertEquals(List.of(1L, 1L, 0L, 0L), result.rca().categories().stream()
                .map(SfStatisticsDashboardService.CategoryCount::count).toList());
        assertEquals(1, result.rca().trend().get(9).count());
        assertNull(result.rca().internal());
        assertEquals(3, result.contacts().total());
        assertEquals(2L, result.contacts().internal());
        assertEquals(1L, result.contacts().supplier());
        assertEquals(5, result.contacts().trend().get(7).count());

        var supplier = dashboard.dashboard(new SfWitnessStatisticsService.Filter(2026, 9,
                SfWitnessStatisticsService.Subject.SUPPLIER, null), all, "tester", 7L);
        assertEquals(1, supplier.contacts().total());
        assertNull(supplier.contacts().internal());
        assertEquals("supplier", supplier.subject());

        var denied = dashboard.dashboard(new SfWitnessStatisticsService.Filter(2026, null, null, null),
                new SfStatisticsDashboardService.Access(true, true, true, false, false), "tester", 7L);
        assertNull(denied.contacts());
        assertNull(denied.rca());
        verify(contacts, times(2)).selectSubmitCounts(2026, "tester", 7L);
    }

    @Test
    void monthlyReportRendersChineseSectionsAndToleratesGlyphsOutsideTheSubset() throws Exception
    {
        classified(1, 1, "汽轮机", 0, "2026-09-05");
        classified(2, 2, "汽轮机", 0, "2026-09-10");
        classified(3, 1, "发电机", 1, null);
        execute("update sf_internal_witness_plan set project_name = '罕见字\uD840\uDC00项目' where plan_id = 3");
        var contacts = mock(ISfWorkContactService.class);
        var dashboard = new SfStatisticsDashboardService(service, session.getMapper(SfWitnessStatisticsMapper.class), contacts);
        var report = new SfStatisticsMonthlyReportService(dashboard, service);
        byte[] pdf = report.export(new SfWitnessStatisticsService.Filter(2026, 9, null, null),
                new SfStatisticsDashboardService.Access(true, false, true, false, true), "tester", 7L);
        try (var document = org.apache.pdfbox.pdmodel.PDDocument.load(pdf))
        {
            String text = new org.apache.pdfbox.text.PDFTextStripper().getText(document);
            assertTrue(text.contains("质控部监造管理月报"));
            assertTrue(text.contains("2026年9月"));
            assertTrue(text.contains("50.0%"));
            assertTrue(text.contains("汽轮机"));
            assertTrue(text.contains("当前账号无联系单列表权限"));
            assertTrue(text.contains("供方：当前账号无见证计划查询权限"));
            assertTrue(text.contains("罕见字□项目"));
            assertTrue(text.contains("第 1 / " + document.getNumberOfPages() + " 页"));
        }
        verifyNoInteractions(contacts);
    }

    private static SfStatisticsCategoryCount count(Integer scope, int category, int month, long total)
    {
        var row = new SfStatisticsCategoryCount();
        row.setScope(scope);
        row.setCategory(category);
        row.setMonth(month);
        row.setTotal(total);
        return row;
    }

    /** 厂内计划 + 一份带产品分类的通知；date 为空表示通知未取得执行日期。 */
    private void classified(int id, int result, String productType, Integer productClass, String date) throws Exception
    {
        plan(id, result);
        execute("update sf_internal_witness_plan set product_type = '" + productType + "' where plan_id = " + id);
        notice(id * 10, id, date, 1, "0");
        execute("update sf_witness_notice set product_type = " + productClass + " where notice_id = " + id * 10);
    }

    /** 同工号两条有效台账（项目不同）只命中项目一致的那条，不放大计划行。 */
    private void supplierWithAgreement() throws Exception
    {
        execute("""
                insert into sf_supplier_witness_plan values(1, 'SJ', 'SP', '阀体', 'R', 1, '0');
                insert into sf_supervision_agreement values(1, 'SJ', 'SP', '阀门', '0'), (2, 'SJ', 'OTHER', '泵', '0'),
                  (3, 'SJ', 'SP', '旧类型', '3');
                insert into sf_witness_notice(notice_id, internal_plan_id, supplier_plan_id, notice_no, execution_json,
                  status, del_flag, product_type) values(900, null, 1, 'S-900', '{"executionDate":"2026-09-20"}', 1, '0', 0);
                """);
    }

    private void plan(int id, Integer result) throws Exception
    {
        execute("insert into sf_internal_witness_plan(plan_id, job_no, project_name, component_name, witness_point_name, witness_result, del_flag) values("
                + id + ", 'JOB', '项目', '部件', '见证点', " + result + ", '0')");
    }

    private void notice(int id, int planId, String date, int status, String deleted) throws Exception
    {
        try (var statement = session.getConnection().prepareStatement("insert into sf_witness_notice(notice_id, internal_plan_id, supplier_plan_id, notice_no, execution_json, status, del_flag) values(?, ?, null, ?, ?, ?, ?)"))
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

