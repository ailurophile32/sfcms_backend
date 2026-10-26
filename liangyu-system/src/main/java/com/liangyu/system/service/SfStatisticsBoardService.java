package com.liangyu.system.service;

import com.liangyu.common.exception.ServiceException;
import com.liangyu.system.domain.vo.SfStatisticsCategoryCount;
import com.liangyu.system.domain.vo.SfStatisticsUnitRow;
import com.liangyu.system.enums.SfCapacityBand;
import com.liangyu.system.enums.SfInternalWitnessResult;
import com.liangyu.system.enums.SfRcaIssueCategory;
import com.liangyu.system.enums.SfWitnessProductClass;
import com.liangyu.system.mapper.SfWitnessStatisticsMapper;
import com.liangyu.system.service.SfWitnessStatisticsService.Detail;
import com.liangyu.system.service.SfWitnessStatisticsService.Subject;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.function.Function;
import java.util.function.IntFunction;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

/**
 * 统计分析看板与月报系统快照：按“统计月份 + 产品分类”一次计算客户 W/H 见证、在制机组、容量档、
 * 工作联系单和 RCA，看板展示与月报快照共用同一计算，保证同月同口径数字一致。
 * 见证去重、归期和结果判定复用 {@link SfWitnessStatisticsService}，本类只负责按月/年/产品/容量聚合。
 */
@Service
public class SfStatisticsBoardService
{
    /** 工作联系单问题分类为空时的分组编码与文案。 */
    static final int UNCATEGORIZED = -1;
    static final String UNCATEGORIZED_LABEL = "未分类";

    private final SfWitnessStatisticsService witnessService;
    private final SfWitnessStatisticsMapper mapper;
    private final ISfWorkContactService workContactService;

    public SfStatisticsBoardService(SfWitnessStatisticsService witnessService, SfWitnessStatisticsMapper mapper,
            ISfWorkContactService workContactService)
    {
        this.witnessService = witnessService;
        this.mapper = mapper;
        this.workContactService = workContactService;
    }

    /** 当前账号的来源授权；无联系单/RCA 列表权限时对应模块为 null，前端显示“—”而不是 0。 */
    public record Access(boolean internalDetails, boolean supplierDetails, boolean contacts, boolean rca,
            boolean units) { }

    /**
     * 见证结果构成：total 为有效判定点（一次通过 + 非一次通过），nonFirst 已含整改中；
     * 越点单列不进分母，分母为 0 时 rate 为空，避免显示伪造的 0%。
     */
    public record PointCounts(long total, long first, long nonFirst, long rectifying, long skipped, Double rate) { }
    /** 某月的本年/上年 × 月度/累计四条通过率序列，累计值按累计分子 ÷ 累计分母计算。 */
    public record RatePoint(int month, PointCounts currentMonthly, PointCounts currentCumulative,
            PointCounts previousMonthly, PointCounts previousCumulative) { }
    /** 某月联系单本年/上年月度与累计数量。 */
    public record ContactPoint(int month, long current, long currentCumulative, long previous,
            long previousCumulative) { }
    public record CategoryCount(int code, String label, long count) { }
    public record MonthTotal(int month, long count) { }
    /** 容量档行：在制台份为本月，见证为本月与本年累计（截至统计月）。 */
    public record CapacityRow(int code, String label, long units, PointCounts month, PointCounts year) { }
    public record ContactBoard(long month, long year, List<CategoryCount> categories, List<ContactPoint> trend) { }
    public record RcaBoard(long month, long year, List<CategoryCount> categories, List<MonthTotal> trend) { }
    /** 看板/快照全部数字；趋势只到统计月，容量档固定按全部产品统计（与纸质月报一致）。 */
    public record Board(int year, int month, Integer productClass, String cutoff, PointCounts monthCounts,
            PointCounts yearCounts, long dateIssueCount, long units, ContactBoard contacts, RcaBoard rca,
            List<RatePoint> overallTrend, List<RatePoint> regularTrend, List<RatePoint> nuclearTrend,
            List<CapacityRow> capacity, Access access, String generatedAt) { }

    /** 见证下钻行：主体、产品分类与容量档均为后端判定结果，前端直接展示。 */
    public record PointDetail(String subject, String subjectLabel, Long planId, String jobNo, String projectName,
            String componentName, String witnessPoint, Integer resultCode, String resultLabel, Integer productClass,
            String productClassLabel, String productType, Integer capacityBand, String capacityLabel,
            LocalDate executionDate, String dateIssue) { }
    /** 在制机组下钻行。 */
    public record UnitDetail(String jobNo, String projectName, Integer productClass, String productClassLabel,
            Integer capacityBand, String capacityLabel, LocalDate planStartDate, LocalDate planFinishDate) { }
    public record Page<T>(List<T> rows, long total) { }

    /**
     * 见证下钻条件：result 为 first/nonFirst/rectifying/skipped，为空表示有效判定点（不含越点）；
     * cumulative 表示本年 1 月至统计月；issuesOnly 只看日期待核对点，不受年月约束。
     */
    public record WitnessQuery(int year, int month, boolean cumulative, Integer productClass, String result,
            Integer capacityBand, boolean issuesOnly, String keyword, int pageNum, int pageSize,
            String orderByColumn, String isAsc) { }

    /**
     * 看板筛选与下钻的选项元数据：产品分类、容量档与见证结果筛选的编码与文案统一由后端下发，
     * 前端不维护业务选项。
     */
    public static Map<String, Object> meta()
    {
        Map<String, Object> meta = new LinkedHashMap<>();
        meta.put("productClasses", Arrays.stream(SfWitnessProductClass.values())
                .map(value -> option(value.getCode(), value.getLabel())).toList());
        meta.put("capacityBands", Arrays.stream(SfCapacityBand.values())
                .map(value -> option(value.getCode(), value.getLabel())).toList());
        meta.put("results", List.of(option("first", SfInternalWitnessResult.FIRST_PASS.getLabel()),
                option("nonFirst", SfInternalWitnessResult.NON_FIRST_PASS.getLabel() + "（含整改中）"),
                option("rectifying", SfInternalWitnessResult.RECTIFYING.getLabel()),
                option("skipped", SfInternalWitnessResult.SKIPPED.getLabel())));
        return meta;
    }

    private static Map<String, Object> option(Object value, String label)
    {
        Map<String, Object> option = new LinkedHashMap<>();
        option.put("value", value);
        option.put("label", label);
        return option;
    }

    /** 看板：联系单按当前账号台账可见范围计数，各模块按来源权限决定是否计算。 */
    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public Board board(int year, int month, Integer productClass, Access access, String username, Long userId)
    {
        return compute(year, month, productClass, access,
                y -> workContactService.selectSubmitCounts(y, username, userId));
    }

    /** 月报快照：全部产品、全部模块，联系单按全量口径计数，保证不同编制人刷新结果一致。 */
    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public Board snapshot(int year, int month)
    {
        return compute(year, month, null, new Access(true, true, true, true, true),
                workContactService::selectReportSubmitCounts);
    }

    private Board compute(int year, int month, Integer productClass, Access access,
            IntFunction<List<SfStatisticsCategoryCount>> contactCounts)
    {
        validate(year, month, productClass);
        // [产品分类 0常规 1核电 2未分类][0本年 1上年][月份]
        Acc[][][] witness = new Acc[3][2][12];
        for (Acc[][] byClass : witness)
            for (Acc[] byYear : byClass) Arrays.setAll(byYear, ignored -> new Acc());
        Acc[] capacityMonth = newAccs(SfCapacityBand.values().length);
        Acc[] capacityYear = newAccs(SfCapacityBand.values().length);
        long[] dateIssues = new long[1];
        for (Subject subject : Subject.values())
        {
            witnessService.forEachCustomerPoint(subject, row -> {
                Integer rowClass = row.productClass();
                LocalDate date = row.executionDate();
                if (date == null)
                {
                    if (productClass == null || Objects.equals(productClass, rowClass)) dateIssues[0]++;
                    return;
                }
                int offset = year - date.getYear();
                if (offset < 0 || offset > 1) return;
                witness[classIndex(rowClass)][offset][date.getMonthValue() - 1].add(row.resultCode());
                if (offset == 0 && date.getMonthValue() <= month)
                {
                    int band = band(rowClass, row.jobNo()).ordinal();
                    capacityYear[band].add(row.resultCode());
                    if (date.getMonthValue() == month) capacityMonth[band].add(row.resultCode());
                }
            });
        }
        List<SfStatisticsUnitRow> units = activeUnits(year, month);
        long[] unitsByBand = new long[SfCapacityBand.values().length];
        units.forEach(unit -> unitsByBand[band(unit.getProductClass(), unit.getJobNo()).ordinal()]++);
        long unitCount = units.stream().filter(unit -> productClass == null
                || Objects.equals(productClass, unit.getProductClass())).count();

        int[] scope = productClass == null ? new int[] { 0, 1, 2 } : new int[] { classIndex(productClass) };
        List<CapacityRow> capacity = new ArrayList<>();
        for (SfCapacityBand band : SfCapacityBand.values())
        {
            int i = band.ordinal();
            // “容量未归档”无数据时不出行，避免月报多一行全零；有数据时单列以保证合计等于总数。
            if (band == SfCapacityBand.UNARCHIVED && unitsByBand[i] == 0 && capacityYear[i].isEmpty()) continue;
            capacity.add(new CapacityRow(band.getCode(), band.getLabel(), unitsByBand[i], capacityMonth[i].freeze(),
                    capacityYear[i].freeze()));
        }
        return new Board(year, month, productClass, cutoff(year, month),
                sum(witness, scope, 0, month, month).freeze(), sum(witness, scope, 0, 1, month).freeze(),
                dateIssues[0], unitCount,
                access.contacts() ? contacts(year, month, productClass, contactCounts) : null,
                access.rca() ? rca(year, month) : null,
                trend(witness, new int[] { 0, 1, 2 }, month), trend(witness, new int[] { 0 }, month),
                trend(witness, new int[] { 1 }, month), capacity, access, Instant.now().toString());
    }

    /**
     * 见证下钻：与看板同一客户 W/H 范围、产品分类与容量判定，保证点开记录数等于卡片数字；
     * 只返回有来源查询权限的主体，另一主体由前端提示未包含。
     */
    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public Page<PointDetail> witnessDetails(WitnessQuery query, Access access)
    {
        validate(query.year(), query.month(), query.productClass());
        validatePage(query.pageNum(), query.pageSize());
        SfInternalWitnessResult result = resultFilter(query.result());
        SfCapacityBand band = query.capacityBand() == null ? null : SfCapacityBand.fromCode(query.capacityBand());
        if (query.capacityBand() != null && band == null) throw new ServiceException("容量档参数不正确");
        String keyword = query.keyword() == null ? "" : query.keyword().trim();
        List<PointDetail> rows = new ArrayList<>();
        for (Subject subject : Subject.values())
        {
            if (subject == Subject.INTERNAL ? !access.internalDetails() : !access.supplierDetails()) continue;
            witnessService.forEachCustomerPoint(subject, row -> {
                if (query.productClass() != null && !Objects.equals(query.productClass(), row.productClass())) return;
                LocalDate date = row.executionDate();
                if (query.issuesOnly())
                {
                    if (date != null) return;
                }
                else if (date == null || date.getYear() != query.year() || date.getMonthValue() > query.month()
                        || !query.cumulative() && date.getMonthValue() != query.month())
                    return;
                if (!query.issuesOnly() && !resultMatches(result, query.result(), row.resultCode())) return;
                SfCapacityBand rowBand = band(row.productClass(), row.jobNo());
                if (band != null && band != rowBand) return;
                if (!keyword.isEmpty() && !contains(keyword, row.jobNo(), row.projectName(), row.componentName(),
                        row.witnessPoint()))
                    return;
                rows.add(pointDetail(subject, row, rowBand));
            });
        }
        rows.sort(pointComparator(query.orderByColumn(), query.isAsc()));
        return page(rows, query.pageNum(), query.pageSize());
    }

    /** 在制机组下钻：与卡片同一工号集合，可按产品分类与容量档细分。 */
    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public Page<UnitDetail> unitDetails(int year, int month, Integer productClass, Integer capacityBand,
            String keyword, int pageNum, int pageSize)
    {
        validate(year, month, productClass);
        validatePage(pageNum, pageSize);
        SfCapacityBand band = capacityBand == null ? null : SfCapacityBand.fromCode(capacityBand);
        if (capacityBand != null && band == null) throw new ServiceException("容量档参数不正确");
        String text = keyword == null ? "" : keyword.trim();
        List<UnitDetail> rows = activeUnits(year, month).stream()
                .filter(unit -> productClass == null || Objects.equals(productClass, unit.getProductClass()))
                .map(unit -> {
                    SfCapacityBand rowBand = band(unit.getProductClass(), unit.getJobNo());
                    return new UnitDetail(unit.getJobNo(), unit.getProjectName(), unit.getProductClass(),
                            productClassLabel(unit.getProductClass()), rowBand.getCode(), rowBand.getLabel(),
                            unit.getPlanStartDate(), unit.getPlanFinishDate());
                })
                .filter(unit -> band == null || unit.capacityBand() == band.getCode())
                .filter(unit -> text.isEmpty() || contains(text, unit.jobNo(), unit.projectName()))
                .toList();
        return page(rows, pageNum, pageSize);
    }

    private List<SfStatisticsUnitRow> activeUnits(int year, int month)
    {
        LocalDate begin = LocalDate.of(year, month, 1);
        return mapper.selectActiveUnits(begin, begin.withDayOfMonth(begin.lengthOfMonth()));
    }

    /** 联系单：按工号关联台账判定产品分类，指定产品时未匹配台账的联系单不计入。 */
    private static ContactBoard contacts(int year, int month, Integer productClass,
            IntFunction<List<SfStatisticsCategoryCount>> source)
    {
        List<SfStatisticsCategoryCount> currentRows = source.apply(year);
        long[] current = monthTotals(currentRows, productClass);
        long[] previous = monthTotals(source.apply(year - 1), productClass);
        Map<Integer, Long> categories = categoryMap();
        currentRows.stream()
                .filter(row -> row.getMonth() != null && row.getMonth() == month)
                .filter(row -> productClass == null || Objects.equals(productClass, row.getProductClass()))
                .forEach(row -> categories.merge(row.getCategory() == null ? UNCATEGORIZED : row.getCategory(),
                        row.getTotal(), Long::sum));
        List<ContactPoint> trend = new ArrayList<>();
        long currentSum = 0;
        long previousSum = 0;
        for (int m = 1; m <= month; m++)
        {
            currentSum += current[m - 1];
            previousSum += previous[m - 1];
            trend.add(new ContactPoint(m, current[m - 1], currentSum, previous[m - 1], previousSum));
        }
        return new ContactBoard(current[month - 1], currentSum, categoryCounts(categories), trend);
    }

    /** RCA 按编制日期归月，不区分产品分类（RCA 台账无产品分类来源）。 */
    private RcaBoard rca(int year, int month)
    {
        List<SfStatisticsCategoryCount> rows = mapper.selectRcaMonthlyCounts(LocalDate.of(year, 1, 1),
                LocalDate.of(year + 1, 1, 1));
        long[] months = monthTotals(rows, null);
        Map<Integer, Long> categories = categoryMap();
        rows.stream().filter(row -> row.getMonth() != null && row.getMonth() == month)
                .forEach(row -> categories.merge(row.getCategory() == null ? UNCATEGORIZED : row.getCategory(),
                        row.getTotal(), Long::sum));
        List<MonthTotal> trend = new ArrayList<>();
        long yearTotal = 0;
        for (int m = 1; m <= month; m++)
        {
            yearTotal += months[m - 1];
            trend.add(new MonthTotal(m, months[m - 1]));
        }
        return new RcaBoard(months[month - 1], yearTotal, categoryCounts(categories), trend);
    }

    private static long[] monthTotals(List<SfStatisticsCategoryCount> rows, Integer productClass)
    {
        long[] months = new long[12];
        for (SfStatisticsCategoryCount row : rows)
        {
            if (row.getMonth() == null) continue;
            if (productClass != null && !Objects.equals(productClass, row.getProductClass())) continue;
            months[row.getMonth() - 1] += row.getTotal();
        }
        return months;
    }

    /** 四类问题分类固定全部返回以保持图表稳定；空分类只在有数据时追加“未分类”。 */
    private static Map<Integer, Long> categoryMap()
    {
        Map<Integer, Long> categories = new LinkedHashMap<>();
        Arrays.stream(SfRcaIssueCategory.values()).forEach(value -> categories.put(value.getCode(), 0L));
        return categories;
    }

    private static List<CategoryCount> categoryCounts(Map<Integer, Long> categories)
    {
        List<CategoryCount> rows = new ArrayList<>();
        categories.forEach((code, count) -> {
            if (code == UNCATEGORIZED && count == 0) return;
            rows.add(new CategoryCount(code, categoryLabel(code), count));
        });
        return rows;
    }

    /** 联系单问题分类与 RCA 问题归类同一编码（0质量 1技术 2管理 3其他）；未知编码原样展示不并入“其他”。 */
    private static String categoryLabel(int code)
    {
        if (code == UNCATEGORIZED) return UNCATEGORIZED_LABEL;
        return Arrays.stream(SfRcaIssueCategory.values()).filter(value -> value.getCode() == code)
                .map(SfRcaIssueCategory::getLabel).findFirst().orElse("未识别（" + code + "）");
    }

    /** 本年/上年月度与累计四条序列；累计由累计分子分母重算，不平均各月百分比。 */
    private static List<RatePoint> trend(Acc[][][] witness, int[] classes, int month)
    {
        List<RatePoint> points = new ArrayList<>();
        for (int m = 1; m <= month; m++)
            points.add(new RatePoint(m, sum(witness, classes, 0, m, m).freeze(), sum(witness, classes, 0, 1, m).freeze(),
                    sum(witness, classes, 1, m, m).freeze(), sum(witness, classes, 1, 1, m).freeze()));
        return points;
    }

    /** 合并指定产品分类、年份偏移在 [from, to] 月份内的累加器。 */
    private static Acc sum(Acc[][][] witness, int[] classes, int yearOffset, int from, int to)
    {
        Acc total = new Acc();
        for (int c : classes)
            for (int m = from; m <= to; m++) total.merge(witness[c][yearOffset][m - 1]);
        return total;
    }

    private static Acc[] newAccs(int size)
    {
        Acc[] values = new Acc[size];
        Arrays.setAll(values, ignored -> new Acc());
        return values;
    }

    /** 0常规 1核电 2未分类（无通知或分类编码未识别）。 */
    private static int classIndex(Integer productClass)
    {
        SfWitnessProductClass value = SfWitnessProductClass.fromCode(productClass);
        return value == null ? 2 : value.ordinal();
    }

    private static SfCapacityBand band(Integer productClass, String jobNo)
    {
        return SfCapacityBand.resolve(Objects.equals(productClass, SfWitnessProductClass.NUCLEAR.getCode()), jobNo);
    }

    private static String productClassLabel(Integer productClass)
    {
        SfWitnessProductClass value = SfWitnessProductClass.fromCode(productClass);
        return value == null ? SfWitnessProductClass.UNCLASSIFIED_LABEL : value.getLabel();
    }

    /** 当前月的数据截至今天，历史月截至月末；月报据此标注统计截止日期。 */
    private static String cutoff(int year, int month)
    {
        LocalDate today = LocalDate.now();
        LocalDate end = LocalDate.of(year, month, 1).withDayOfMonth(LocalDate.of(year, month, 1).lengthOfMonth());
        return (today.isBefore(end) ? today : end).toString();
    }

    private static void validate(int year, int month, Integer productClass)
    {
        if (year < 1900 || year > 9999 || month < 1 || month > 12)
            throw new ServiceException("请选择有效的统计月份");
        if (productClass != null && SfWitnessProductClass.fromCode(productClass) == null)
            throw new ServiceException("产品分类只能为常规或核电");
    }

    private static void validatePage(int pageNum, int pageSize)
    {
        if (pageNum < 1 || pageSize < 1 || pageSize > 100)
            throw new ServiceException("页码必须大于0，每页条数必须为1至100");
    }

    /** 结果筛选只接受固定值；非法值直接拒绝而不是静默返回全部。 */
    private static SfInternalWitnessResult resultFilter(String result)
    {
        if (result == null || result.isBlank() || "nonFirst".equals(result)) return null;
        return switch (result)
        {
            case "first" -> SfInternalWitnessResult.FIRST_PASS;
            case "rectifying" -> SfInternalWitnessResult.RECTIFYING;
            case "skipped" -> SfInternalWitnessResult.SKIPPED;
            default -> throw new ServiceException("见证结果参数不正确");
        };
    }

    /** 空结果为有效判定点（不含越点）；nonFirst 同时包含非一次通过与整改中，与卡片“含整改中”一致。 */
    private static boolean resultMatches(SfInternalWitnessResult filter, String raw, Integer code)
    {
        SfInternalWitnessResult value = SfInternalWitnessResult.fromCode(code);
        if ("nonFirst".equals(raw))
            return value == SfInternalWitnessResult.NON_FIRST_PASS || value == SfInternalWitnessResult.RECTIFYING;
        if (filter != null) return value == filter;
        return value == SfInternalWitnessResult.FIRST_PASS || value == SfInternalWitnessResult.NON_FIRST_PASS
                || value == SfInternalWitnessResult.RECTIFYING;
    }

    private static PointDetail pointDetail(Subject subject, Detail row, SfCapacityBand band)
    {
        return new PointDetail(subject.name().toLowerCase(), subject == Subject.INTERNAL ? "厂内" : "供方",
                row.planId(), row.jobNo(), row.projectName(), row.componentName(), row.witnessPoint(),
                row.resultCode(), row.resultLabel(), row.productClass(), row.productClassLabel(), row.productType(),
                band.getCode(), band.getLabel(), row.executionDate(), row.dateIssue());
    }

    private static boolean contains(String keyword, String... values)
    {
        String text = keyword.toLowerCase();
        return Arrays.stream(values).anyMatch(value -> value != null && value.toLowerCase().contains(text));
    }

    /** 默认按执行日期倒序；排序字段只接受固定列，未知字段拒绝而不是静默换列。 */
    private static Comparator<PointDetail> pointComparator(String orderByColumn, String isAsc)
    {
        Comparator<PointDetail> fallback = Comparator.comparing(PointDetail::executionDate,
                Comparator.nullsLast(Comparator.<LocalDate>reverseOrder()))
                .thenComparing(PointDetail::planId, Comparator.nullsLast(Comparator.<Long>reverseOrder()));
        if (orderByColumn == null || orderByColumn.isBlank()) return fallback;
        boolean ascending = switch (isAsc == null ? "" : isAsc)
        {
            case "asc", "ascending" -> true;
            case "desc", "descending" -> false;
            default -> throw new ServiceException("排序方向只能为升序或降序");
        };
        Comparator<PointDetail> comparator = switch (orderByColumn)
        {
            case "subjectLabel" -> by(PointDetail::subjectLabel, ascending);
            case "jobNo" -> by(PointDetail::jobNo, ascending);
            case "projectName" -> by(PointDetail::projectName, ascending);
            case "componentName" -> by(PointDetail::componentName, ascending);
            case "witnessPoint" -> by(PointDetail::witnessPoint, ascending);
            case "resultLabel" -> by(PointDetail::resultLabel, ascending);
            case "executionDate" -> by(PointDetail::executionDate, ascending);
            case "productClassLabel" -> by(PointDetail::productClassLabel, ascending);
            case "productType" -> by(PointDetail::productType, ascending);
            case "capacityLabel" -> by(PointDetail::capacityBand, ascending);
            case "dateIssue" -> by(PointDetail::dateIssue, ascending);
            default -> throw new ServiceException("不支持按该字段排序");
        };
        return comparator.thenComparing(fallback);
    }

    private static <U extends Comparable<? super U>> Comparator<PointDetail> by(Function<PointDetail, U> key,
            boolean ascending)
    {
        return Comparator.comparing(key, Comparator.nullsLast(ascending ? Comparator.<U>naturalOrder()
                : Comparator.<U>reverseOrder()));
    }

    private static <T> Page<T> page(List<T> rows, int pageNum, int pageSize)
    {
        long offset = (long) (pageNum - 1) * pageSize;
        int from = (int) Math.min(offset, rows.size());
        int to = Math.min(from + pageSize, rows.size());
        return new Page<>(new ArrayList<>(rows.subList(from, to)), rows.size());
    }

    /** 单次扫描内的可变累加器，对外统一冻结为不可变 PointCounts。 */
    private static final class Acc
    {
        private long first;
        private long nonFirst;
        private long rectifying;
        private long skipped;

        void add(Integer resultCode)
        {
            SfInternalWitnessResult result = SfInternalWitnessResult.fromCode(resultCode);
            if (result == SfInternalWitnessResult.FIRST_PASS) first++;
            else if (result == SfInternalWitnessResult.NON_FIRST_PASS) nonFirst++;
            else if (result == SfInternalWitnessResult.RECTIFYING) rectifying++;
            else if (result == SfInternalWitnessResult.SKIPPED) skipped++;
        }

        void merge(Acc other)
        {
            first += other.first;
            nonFirst += other.nonFirst;
            rectifying += other.rectifying;
            skipped += other.skipped;
        }

        boolean isEmpty()
        {
            return first + nonFirst + rectifying + skipped == 0;
        }

        PointCounts freeze()
        {
            long total = first + nonFirst + rectifying;
            return new PointCounts(total, first, nonFirst + rectifying, rectifying, skipped,
                    total == 0 ? null : (double) first / total);
        }
    }
}
