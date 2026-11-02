package com.liangyu.system.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;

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
                  product_type varchar(100) default '', witness_point_type varchar(10) default 'W');
                create table sf_supplier_witness_plan(plan_id bigint primary key, job_no varchar(100),
                  project_name varchar(100), component_name varchar(100), witness_point varchar(100),
                  witness_result int, del_flag varchar(20));
                create table sf_witness_notice(notice_id bigint primary key, internal_plan_id bigint,
                  supplier_plan_id bigint, notice_no varchar(100), execution_json varchar(1000), status int,
                  del_flag varchar(20), product_type int default 0, customer_witness int default 1);
                create table sf_supervision_agreement(agreement_id bigint primary key,
                  factory_job_no_capacity varchar(100), project_name varchar(200), product_type varchar(100),
                  del_flag varchar(20), is_nuclear int default 0);
                create table sf_dispatch_plan(plan_id bigint primary key, del_flag varchar(20));
                create table sf_dispatch_plan_detail(detail_id bigint primary key, plan_id bigint, job_no varchar(100),
                  plan_start_date date, plan_finish_date date, del_flag varchar(20));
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
        assertEquals(2, summary.witnessCount());
        assertEquals(5, summary.dateIssueCount());
        assertEquals(summary.witnessCount(), summary.trend().stream().mapToLong(SfWitnessStatisticsService.Trend::count).sum());
        var details = service.details(2027, 1, false, 1, 20);
        assertEquals(summary.witnessCount(), details.total());
        assertEquals(3, details.rows().stream().filter(row -> row.planId() == 1L).findFirst().orElseThrow().notices().size());
        assertEquals(0, service.summary(2026, null).witnessCount());
        var issues = service.details(2020, 4, true, 1, 20);
        assertEquals(5, issues.total());
        assertTrue(issues.rows().stream().allMatch(row -> row.executionDate() == null));
        assertTrue(issues.rows().stream().anyMatch(row -> row.dateIssue().contains("冲突")));

        execute("update sf_witness_notice set execution_json = '{\"executionDate\":\"2027-01-03\"}' where notice_id = 31");
        assertEquals(3, service.summary(2027, 1).witnessCount());
        assertEquals(4, service.summary(2027, 1).dateIssueCount());
        execute("update sf_internal_witness_plan set del_flag = '3' where plan_id = 3");
        assertEquals(2, service.summary(2027, 1).witnessCount());
    }

    @Test
    void keysetBatchesDoNotSplitOrDuplicatePlansAndPaginateTheFullSet() throws Exception
    {
        for (int id = 1; id <= 502; id++)
        {
            plan(id, 1);
            notice(id * 10, id, "2026-09-25", 1, "0");
        }
        notice(5021, 502, "2026-09-25", 2, "0");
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
    void boardCountsOnlyCustomerWhPointsAndSplitsCapacityBands() throws Exception
    {
        customerPoint(1, "B1000W30C169", 1, 0, "2026-09-05");
        customerPoint(2, "B0700W30C023", 2, 0, "2026-09-10");
        customerPoint(3, "NE250C30N003", 3, 1, "2026-09-12");
        customerPoint(4, "B1000W30C170", 1, 0, "2026-09-12");
        execute("update sf_internal_witness_plan set witness_point_type = 'R' where plan_id = 4");
        customerPoint(5, "B1000W30C171", 1, 0, "2026-09-12");
        execute("update sf_witness_notice set customer_witness = 0 where notice_id = 50");
        customerPoint(6, "B0900W30C001", 1, 0, "2026-08-03");
        customerPoint(7, "B0300W30C002", 1, 0, "2026-09-20");
        execute("update sf_internal_witness_plan set is_over_point = 1 where plan_id = 7");
        customerPoint(8, "B1000W30C001", 1, 0, "2025-09-01");
        customerPoint(9, "B1000W30C002", 1, 0, null);
        execute("""
                insert into sf_dispatch_plan values(1, '0'), (2, '2');
                insert into sf_dispatch_plan_detail values(1, 1, 'B1000W30C169', '2026-08-20', '2026-09-03', '0'),
                  (2, 1, 'B1000W30C169', '2026-09-10', '2026-10-30', '0'), (3, 1, 'NE250C30N003', '2026-09-25', '2026-11-01', '0'),
                  (4, 1, 'B0600W30C009', '2026-10-01', '2026-10-30', '0'), (5, 2, 'B0300W30C002', '2026-09-01', '2026-09-30', '0'),
                  (6, 1, 'B0450W30C003', '2026-09-01', '2026-09-30', '6');
                insert into sf_supervision_agreement(agreement_id, factory_job_no_capacity, project_name, del_flag, is_nuclear)
                  values(10, 'NE250C30N003', '核电项目', '0', 1), (11, 'NE250C30N003', '核电项目二期', '0', 1);
                insert into sf_rca_report values(1, 0, '2026-09-03', '0'), (2, 1, '2026-09-25', '0'),
                  (3, 0, '2026-08-01', '0'), (4, 2, '2026-09-10', '4');
                """);
        var contacts = mock(ISfWorkContactService.class);
        when(contacts.selectSubmitCounts(2026, "tester", 7L)).thenReturn(List.of(
                count(1, 0, 9, 2, 0), count(0, 1, 9, 1, 1), count(1, null, 9, 1, null), count(1, 2, 8, 5, 0)));
        when(contacts.selectSubmitCounts(2025, "tester", 7L)).thenReturn(List.of(count(1, 0, 9, 4, 0)));
        var board = boardService(contacts);
        var all = new SfStatisticsBoardService.Access(true, true, true, true, true);

        var result = board.board(2026, 9, null, all, "tester", 7L);
        assertEquals(3, result.monthCounts().total());
        assertEquals(1, result.monthCounts().first());
        assertEquals(2, result.monthCounts().nonFirst());
        assertEquals(1, result.monthCounts().rectifying());
        assertEquals(1, result.monthCounts().skipped());
        assertEquals(1.0 / 3, result.monthCounts().rate(), 1e-9);
        assertEquals(4, result.yearCounts().total());
        assertEquals(1, result.dateIssueCount());
        assertEquals(2, result.units());
        assertEquals(9, result.overallTrend().size());
        assertEquals(1, result.overallTrend().get(8).previousMonthly().total());
        assertEquals(1, result.overallTrend().get(7).currentMonthly().total());
        assertEquals(1, result.nuclearTrend().get(8).currentMonthly().total());
        assertEquals(0.0, result.nuclearTrend().get(8).currentMonthly().rate(), 1e-9);

        var capacity = result.capacity();
        assertEquals(List.of("10–250MW", "300–450MW", "500–800MW", "1000MW", "核电", "容量未归档"),
                capacity.stream().map(SfStatisticsBoardService.CapacityRow::label).toList());
        assertEquals(1, capacity.get(1).month().skipped());
        assertEquals(0, capacity.get(1).month().total());
        assertEquals(1, capacity.get(2).month().total());
        assertEquals(1, capacity.get(3).month().first());
        assertEquals(1, capacity.get(3).units());
        assertEquals(1, capacity.get(4).month().rectifying());
        assertEquals(1, capacity.get(4).units());
        assertEquals(0, capacity.get(5).month().total());
        assertEquals(1, capacity.get(5).year().total());

        assertEquals(4, result.contacts().month());
        assertEquals(9, result.contacts().year());
        assertEquals(4, result.contacts().trend().get(8).previous());
        assertEquals("未分类", result.contacts().categories().getLast().label());
        assertEquals(2, result.rca().month());
        assertEquals(3, result.rca().year());

        var nuclear = board.board(2026, 9, 1, all, "tester", 7L);
        assertEquals(1, nuclear.monthCounts().total());
        assertEquals(1, nuclear.units());
        assertEquals(1, nuclear.contacts().month());
        assertEquals(0, nuclear.dateIssueCount());
        var denied = board.board(2026, 9, null, new SfStatisticsBoardService.Access(true, true, false, false, true),
                "tester", 7L);
        assertNull(denied.contacts());
        assertNull(denied.rca());
        assertThrows(ServiceException.class, () -> board.board(2026, 13, null, all, "tester", 7L));
        assertThrows(ServiceException.class, () -> board.board(2026, 9, 5, all, "tester", 7L));

        String json = com.alibaba.fastjson2.JSON.toJSONString(result);
        var parsed = com.alibaba.fastjson2.JSON.parseObject(json);
        assertEquals(3, parsed.getJSONObject("monthCounts").getLongValue("total"));
        assertEquals("核电", parsed.getJSONArray("capacity").getJSONObject(4).getString("label"));
    }

    @Test
    void boardDetailsMatchCardsAndRespectSubjectAccess() throws Exception
    {
        customerPoint(1, "B1000W30C169", 1, 0, "2026-09-05");
        customerPoint(2, "B0700W30C023", 2, 0, "2026-09-10");
        customerPoint(3, "NE250C30N003", 3, 1, "2026-09-12");
        customerPoint(6, "B0900W30C001", 1, 0, "2026-08-03");
        customerPoint(9, "B1000W30C002", 1, 0, null);
        supplierWithAgreement();
        var board = boardService(mock(ISfWorkContactService.class));
        var all = new SfStatisticsBoardService.Access(true, true, false, false, true);
        assertEquals(4, board.board(2026, 9, null, all, "tester", 7L).monthCounts().total());
        assertEquals(4, details(board, false, null, null, false, all).total());
        assertEquals(2, details(board, false, "nonFirst", null, false, all).total());
        assertEquals(1, details(board, false, "rectifying", null, false, all).total());
        assertEquals(5, details(board, true, null, null, false, all).total());
        assertEquals(1, details(board, false, null, 3, false, all).total());
        assertEquals(1, details(board, false, null, null, true, all).total());
        var internalOnly = new SfStatisticsBoardService.Access(true, false, false, false, true);
        var rows = details(board, false, null, null, false, internalOnly);
        assertEquals(3, rows.total());
        assertEquals("2026-09-12", rows.rows().getFirst().executionDate().toString());
        assertEquals("核电", rows.rows().getFirst().capacityLabel());
        assertEquals("厂内", rows.rows().getFirst().subjectLabel());
        var sorted = board.witnessDetails(new SfStatisticsBoardService.WitnessQuery(2026, 9, false, null, null, null,
                false, "B07", 1, 20, "jobNo", "ascending"), all);
        assertEquals(1, sorted.total());
        assertThrows(ServiceException.class, () -> details(board, false, "bad", null, false, all));
        assertThrows(ServiceException.class, () -> board.witnessDetails(new SfStatisticsBoardService.WitnessQuery(
                2026, 9, false, null, null, null, false, null, 1, 20, "planId", "ascending"), all));
    }

    @Test
    void fixedPeriodsKeepAnnualTrendsCardsAndDrillsAlignedAcrossYearBoundaries() throws Exception
    {
        String[] dates = { "2025-12-25", "2025-12-26", "2026-01-25", "2026-01-26",
                "2026-02-25", "2026-02-26", "2026-12-25", "2026-12-26" };
        execute("insert into sf_dispatch_plan values(1, '0')");
        for (int i = 0; i < dates.length; i++)
        {
            int id = i + 1;
            customerPoint(id, "B1000W30C" + id, id % 2 == 1 ? 1 : 2, 0, dates[i]);
            execute("insert into sf_rca_report values(" + id + ", 0, '" + dates[i] + "', '0')");
            execute("insert into sf_dispatch_plan_detail values(" + id + ", 1, 'UNIT-" + id + "', '"
                    + dates[i] + "', '" + dates[i] + "', '0')");
        }
        var annual = service.summary(2026, null);
        assertEquals(6, annual.witnessCount());
        assertEquals(List.of(2L, 2L, 1L, 0L, 0L, 0L, 0L, 0L, 0L, 0L, 0L, 1L),
                annual.trend().stream().map(SfWitnessStatisticsService.Trend::count).toList());
        var legacyBoard = service.board(new SfWitnessStatisticsService.Filter(2026, null, null, null));
        assertEquals(6, legacyBoard.total().witnessCount());
        assertEquals(2, legacyBoard.trend().getFirst().internal());
        assertEquals(2, legacyBoard.classes().getFirst().trend().getFirst().internal());
        assertEquals(2, service.details(2026, 1, false, 1, 20).total());

        var board = boardService(mock(ISfWorkContactService.class));
        var all = new SfStatisticsBoardService.Access(true, true, true, true, true);
        for (int month = 1; month <= 12; month++)
        {
            var result = board.board(2026, month, null, all, "tester", 7L);
            var monthly = board.witnessDetails(new SfStatisticsBoardService.WitnessQuery(2026, month, false,
                    null, null, null, false, null, 1, 20, null, null), all);
            var cumulative = board.witnessDetails(new SfStatisticsBoardService.WitnessQuery(2026, month, true,
                    null, null, null, false, null, 1, 20, null, null), all);
            assertEquals(annual.trend().get(month - 1).count(), result.monthCounts().total());
            assertEquals(result.monthCounts().total(), monthly.total());
            assertEquals(result.yearCounts().total(), cumulative.total());
            assertEquals(result.monthCounts().total(), result.rca().month());
            assertEquals(result.yearCounts().total(), result.rca().year());
            assertEquals(result.monthCounts().total(), result.units());
            assertEquals(result.units(), board.unitDetails(2026, month, null, null, null, 1, 20).total());
            assertEquals(result.yearCounts().total(), result.capacity().stream().mapToLong(row -> row.year().total()).sum());
            assertEquals(result.monthCounts().total(), result.capacity().stream().mapToLong(row -> row.month().total()).sum());
        }
        var january = board.board(2026, 1, null, all, "tester", 7L);
        assertEquals(0.5, january.monthCounts().rate(), 1e-9);
        assertEquals("2026-01-25", january.cutoff());
        var nextJanuary = board.board(2027, 1, null, all, "tester", 7L);
        assertEquals(1, nextJanuary.monthCounts().total());
        assertEquals(january.monthCounts(), nextJanuary.overallTrend().getFirst().previousMonthly());
    }

    @Test
    void leapFebruaryAndCurrentCutoffUseFixedCalendarBoundaries() throws Exception
    {
        customerPoint(1, "B1000W30C1", 1, 0, "2024-02-25");
        customerPoint(2, "B1000W30C2", 1, 0, "2024-02-26");
        customerPoint(3, "B1000W30C3", 1, 0, "2024-02-29");
        assertEquals(1, service.summary(2024, 2).witnessCount());
        assertEquals(2, service.summary(2024, 3).witnessCount());
        assertEquals(java.time.LocalDate.of(2024, 2, 26),
                com.liangyu.system.utils.SfStatisticsPeriod.begin(2024, 3));
        var today = java.time.LocalDate.now();
        var cutoff = today.getDayOfMonth() <= 25 ? today : today.withDayOfMonth(25);
        var result = boardService(mock(ISfWorkContactService.class)).snapshot(today.getYear(), today.getMonthValue());
        assertEquals(cutoff.toString(), result.cutoff());
    }

    @Test
    void monthlyReportSnapshotsRemainSavedUntilExplicitRefresh() throws Exception
    {
        var reports = mock(com.liangyu.system.mapper.SfMonthlyReportMapper.class);
        var statistics = mock(SfStatisticsBoardService.class);
        var reportService = new SfMonthlyReportService(reports, statistics);
        var saved = new com.liangyu.system.domain.SfMonthlyReport();
        saved.setReportId(9L);
        saved.setReportYear(2026);
        saved.setReportMonth(9);
        saved.setRevision(1);
        saved.setSnapshotJson("{\"cutoff\":\"2026-09-30\",\"units\":7}");
        saved.setReceivedMonth(3);
        saved.setSummaryText("保留正文");
        saved.setAttachmentJson("[]");
        when(reports.selectReportById(9L)).thenReturn(saved);
        when(reports.selectStaffByReportId(9L)).thenReturn(List.of());
        when(reports.updateReport(any())).thenReturn(1);

        var detail = reportService.detail(9L);
        assertEquals("2026-09-30", ((com.alibaba.fastjson2.JSONObject) detail.getSnapshot()).getString("cutoff"));
        reportService.save(saved, "tester");
        verifyNoInteractions(statistics);
        assertTrue(saved.getSnapshotJson().contains("2026-09-30"));
        String attachments = "[{\"fileName\":\"/profile/upload/existing.pdf\"}]";
        saved.setAttachmentJson(attachments);
        var staff = new com.liangyu.system.domain.SfMonthlyReportStaff();
        staff.setUnitName("原有监造单位");
        staff.setResidentCount(2);
        when(reports.selectStaffByReportId(9L)).thenReturn(List.of(staff));

        customerPoint(1, "B1000W30C1", 1, 0, "2026-08-26");
        var currentSnapshot = boardService(mock(ISfWorkContactService.class)).snapshot(2026, 9);
        when(statistics.snapshot(2026, 9)).thenReturn(currentSnapshot);
        doAnswer(invocation -> {
            saved.setSnapshotJson(invocation.getArgument(1));
            return 1;
        }).when(reports).updateSnapshot(eq(9L), any(), any(), eq(1), eq("tester"));
        var refreshed = reportService.refresh(9L, 1, "tester");
        var snapshot = (com.alibaba.fastjson2.JSONObject) refreshed.getSnapshot();
        assertEquals("2026-09-25", snapshot.getString("cutoff"));
        assertEquals(1, snapshot.getJSONObject("monthCounts").getLongValue("total"));
        assertEquals(3, refreshed.getReceivedMonth());
        assertEquals("保留正文", refreshed.getSummaryText());
        assertEquals(attachments, refreshed.getAttachmentJson());
        assertEquals(List.of(staff), refreshed.getStaff());

        doAnswer(invocation -> {
            com.liangyu.system.domain.SfMonthlyReport created = invocation.getArgument(0);
            created.setReportId(10L);
            assertEquals(com.alibaba.fastjson2.JSON.toJSONString(currentSnapshot), created.getSnapshotJson());
            return 1;
        }).when(reports).insertReport(any());
        assertEquals(true, reportService.create(2026, 9, "tester").get("created"));
        when(reports.selectReportByPeriod(2026, 9)).thenReturn(saved);
        assertEquals(false, reportService.create(2026, 9, "tester").get("created"));
        verify(statistics, org.mockito.Mockito.times(2)).snapshot(2026, 9);
    }

    @Test
    void capacityBandFollowsJobNumberRules()
    {
        assertEquals(1000, com.liangyu.system.enums.SfCapacityBand.parseCapacity("B1000W30C169"));
        assertEquals(700, com.liangyu.system.enums.SfCapacityBand.parseCapacity("B0700W30C023"));
        assertEquals(250, com.liangyu.system.enums.SfCapacityBand.parseCapacity("NE250C30N003"));
        assertEquals(50, com.liangyu.system.enums.SfCapacityBand.parseCapacity("AN050A15J001"));
        assertEquals(1000, com.liangyu.system.enums.SfCapacityBand.parseCapacity("Z-1307B1000W30C169"));
        assertNull(com.liangyu.system.enums.SfCapacityBand.parseCapacity("JOB"));
        assertNull(com.liangyu.system.enums.SfCapacityBand.parseCapacity("B0000W30C001"));
        assertEquals("10–250MW", com.liangyu.system.enums.SfCapacityBand.resolve(false, "NE250C30N003").getLabel());
        assertEquals("容量未归档", com.liangyu.system.enums.SfCapacityBand.resolve(false, "B0260W30C001").getLabel());
        assertEquals("容量未归档", com.liangyu.system.enums.SfCapacityBand.resolve(false, "B1100W30C001").getLabel());
        assertEquals("核电", com.liangyu.system.enums.SfCapacityBand.resolve(true, "B1000W30C001").getLabel());
    }

    private SfStatisticsBoardService boardService(ISfWorkContactService contacts)
    {
        return new SfStatisticsBoardService(service, session.getMapper(SfWitnessStatisticsMapper.class), contacts);
    }

    private static SfStatisticsBoardService.Page<SfStatisticsBoardService.PointDetail> details(
            SfStatisticsBoardService board, boolean cumulative, String result, Integer capacityBand, boolean issuesOnly,
            SfStatisticsBoardService.Access access)
    {
        return board.witnessDetails(new SfStatisticsBoardService.WitnessQuery(2026, 9, cumulative, null, result,
                capacityBand, issuesOnly, null, 1, 20, null, null), access);
    }

    /** 厂内客户 W 点：真实格式工号 + 一份客户参与的通知；date 为空表示未取得执行日期。 */
    private void customerPoint(int id, String jobNo, int result, int productClass, String date) throws Exception
    {
        plan(id, result);
        execute("update sf_internal_witness_plan set job_no = '" + jobNo + "' where plan_id = " + id);
        notice(id * 10, id, date, 1, "0");
        execute("update sf_witness_notice set product_type = " + productClass + " where notice_id = " + id * 10);
    }

    private static SfStatisticsCategoryCount count(Integer scope, Integer category, int month, long total,
            Integer productClass)
    {
        var row = count(scope, category == null ? 0 : category, month, total);
        row.setCategory(category);
        row.setProductClass(productClass);
        return row;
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
                insert into sf_supervision_agreement(agreement_id, factory_job_no_capacity, project_name, product_type,
                  del_flag) values(1, 'SJ', 'SP', '阀门', '0'), (2, 'SJ', 'OTHER', '泵', '0'), (3, 'SJ', 'SP', '旧类型', '3');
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

