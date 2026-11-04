package com.liangyu.system.service;

import com.liangyu.common.exception.ServiceException;
import com.liangyu.system.domain.vo.SfWitnessStatisticsRow;
import com.liangyu.system.enums.BusinessYesNo;
import com.liangyu.system.enums.SfInternalWitnessPointType;
import com.liangyu.system.enums.SfInternalWitnessResult;
import com.liangyu.system.enums.SfWitnessProductClass;
import com.liangyu.system.enums.SfWitnessNoticeStatus;
import com.liangyu.system.mapper.SfWitnessStatisticsMapper;
import com.liangyu.system.utils.SfWitnessExecutionDate;
import com.liangyu.system.utils.SfStatisticsPeriod;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.TreeSet;
import java.util.function.Consumer;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

/** 双主体见证量只读查询；汇总、趋势和下钻共享计划级归并与日期规则，不冻结历史。 */
@Service
public class SfWitnessStatisticsService
{
    /** 主体是来源表边界，同一ID在两个主体中分别计数。 */
    public enum Subject { INTERNAL, SUPPLIER }
    private final SfWitnessStatisticsMapper mapper;

    public SfWitnessStatisticsService(SfWitnessStatisticsMapper mapper)
    {
        this.mapper = mapper;
    }

    /** 同一事务内汇总当前有效数据；月份为空表示全年，缺口总数始终不受年月归属约束。 */
    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public Summary summary(int year, Integer month)
    {
        return summary(Subject.INTERNAL, year, month);
    }

    /** 指定主体的汇总；两个主体复用同一日期归并规则。 */
    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public Summary summary(Subject subject, int year, Integer month)
    {
        validatePeriod(year, month);
        long[] counts = new long[12];
        long[] issues = new long[1];
        forEachPlan(subject, row -> {
            if (row.executionDate() == null) issues[0]++;
            else if (SfStatisticsPeriod.contains(row.executionDate(), year, month, false))
                counts[SfStatisticsPeriod.monthOf(row.executionDate()).getMonthValue() - 1]++;
        });
        List<Trend> trend = new ArrayList<>();
        for (int m = 1; m <= 12; m++)
            if (month == null || m == month) trend.add(new Trend(m, counts[m - 1]));
        return new Summary(year, month, Arrays.stream(counts).sum(), issues[0], trend, Instant.now().toString());
    }

    /** 对同一统计集合分页；日期缺口使用独立入口且不强行归属年份，最多返回100条明细。 */
    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public Details details(int year, Integer month, boolean issuesOnly, int pageNum, int pageSize)
    {
        return details(Subject.INTERNAL, year, month, issuesOnly, pageNum, pageSize);
    }

    /** 按主体分页，不能用另一主体的查询权限读取本主体记录。 */
    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public Details details(Subject subject, int year, Integer month, boolean issuesOnly, int pageNum, int pageSize)
    {
        return details(subject, new Filter(year, month, subject, null), null, issuesOnly, pageNum, pageSize,
                null, null);
    }

    /** 兼容无需排序的看板调用和既有测试。 */
    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public Details details(Subject subject, Filter filter, String productType, boolean issuesOnly,
            int pageNum, int pageSize)
    {
        return details(subject, filter, productType, issuesOnly, pageNum, pageSize, null, null);
    }

    /**
     * 看板下钻分页：与 board 使用同一筛选和产品分类判定，保证点开的记录数等于卡片数字。
     * productType 为空表示不限；“未填写”匹配空产品类型，与看板分组文案一致。
     */
    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public Details details(Subject subject, Filter filter, String productType, boolean issuesOnly,
            int pageNum, int pageSize, String orderByColumn, String isAsc)
    {
        validatePeriod(filter.year(), filter.month());
        if (pageNum < 1 || pageSize < 1 || pageSize > 100)
            throw new ServiceException("页码必须大于0，每页条数必须为1至100");
        int offset = Math.toIntExact(Math.min((long) Integer.MAX_VALUE, ((long) pageNum - 1) * pageSize));
        List<Detail> matchedRows = new ArrayList<>();
        forEachPlan(subject, row -> {
            if (!filter.accepts(row) || productType != null && !productType.equals(productTypeLabel(row.productType())))
                return;
            boolean matched = issuesOnly ? row.executionDate() == null : filter.inPeriod(row.executionDate());
            if (matched)
                matchedRows.add(row);
        });
        Comparator<Detail> comparator = detailComparator(orderByColumn, isAsc);
        if (comparator != null) matchedRows.sort(comparator.thenComparing(Detail::planId, Comparator.reverseOrder()));
        int fromIndex = Math.min(offset, matchedRows.size());
        int toIndex = Math.min(fromIndex + pageSize, matchedRows.size());
        return new Details(new ArrayList<>(matchedRows.subList(fromIndex, toIndex)), matchedRows.size());
    }

    /** 将前端字段映射为固定比较器；未知字段和方向直接拒绝，不能进入动态 SQL 或静默换列。 */
    private static Comparator<Detail> detailComparator(String orderByColumn, String isAsc)
    {
        if (orderByColumn == null || orderByColumn.isBlank()) return null;
        boolean ascending = switch (isAsc == null ? "" : isAsc)
        {
            case "asc", "ascending" -> true;
            case "desc", "descending" -> false;
            default -> throw new ServiceException("排序方向只能为升序或降序");
        };
        return switch (orderByColumn)
        {
            case "jobNo" -> Comparator.comparing(Detail::jobNo, valueComparator(ascending));
            case "projectName" -> Comparator.comparing(Detail::projectName, valueComparator(ascending));
            case "componentName" -> Comparator.comparing(Detail::componentName, valueComparator(ascending));
            case "witnessPoint" -> Comparator.comparing(Detail::witnessPoint, valueComparator(ascending));
            case "resultLabel" -> Comparator.comparing(Detail::resultLabel, valueComparator(ascending));
            case "executionDate" -> Comparator.comparing(Detail::executionDate, valueComparator(ascending));
            case "productClassLabel" -> Comparator.comparing(Detail::productClassLabel, valueComparator(ascending));
            case "productType" -> Comparator.comparing(Detail::productType, valueComparator(ascending));
            case "dateIssue" -> Comparator.comparing(Detail::dateIssue, valueComparator(ascending));
            default -> throw new ServiceException("不支持按该字段排序");
        };
    }

    private static <T extends Comparable<? super T>> Comparator<T> valueComparator(boolean ascending)
    {
        Comparator<T> values = ascending ? Comparator.naturalOrder() : Comparator.reverseOrder();
        return Comparator.nullsLast(values);
    }

    /**
     * 看板见证部分：每个主体只遍历一次来源，同时累计期间数量、结果构成、全年趋势、产品分类与产品类型分组，
     * 避免卡片、图表和导出各自扫描导致数字来自不同快照。
     */
    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public WitnessBoard board(Filter filter)
    {
        validatePeriod(filter.year(), filter.month());
        Acc total = new Acc();
        Map<Subject, Acc> subjects = new EnumMap<>(Subject.class);
        Map<Subject, long[]> trend = new EnumMap<>(Subject.class);
        // LinkedHashMap 允许 null 键，null 表示未分类；固定顺序保证页面与PDF分类排列一致。
        Map<SfWitnessProductClass, ClassAcc> classes = new LinkedHashMap<>();
        for (SfWitnessProductClass value : SfWitnessProductClass.values()) classes.put(value, new ClassAcc());
        classes.put(null, new ClassAcc());
        for (Subject subject : filter.subjects())
        {
            subjects.put(subject, new Acc());
            trend.put(subject, new long[12]);
            forEachPlan(subject, row -> {
                if (!filter.accepts(row)) return;
                ClassAcc group = classes.get(SfWitnessProductClass.fromCode(row.productClass()));
                LocalDate date = row.executionDate();
                if (SfStatisticsPeriod.contains(date, filter.year(), null, false))
                {
                    int monthIndex = SfStatisticsPeriod.monthOf(date).getMonthValue() - 1;
                    trend.get(subject)[monthIndex]++;
                    group.trend.computeIfAbsent(subject, ignored -> new long[12])[monthIndex]++;
                }
                if (date != null && !filter.inPeriod(date)) return;
                total.add(row);
                subjects.get(subject).add(row);
                group.total.add(row);
                group.subjects.computeIfAbsent(subject, ignored -> new Acc()).add(row);
                group.productTypes.computeIfAbsent(productTypeLabel(row.productType()), ignored -> new Acc()).add(row);
            });
        }
        List<ClassBoard> classBoards = new ArrayList<>();
        classes.forEach((productClass, group) -> classBoards.add(new ClassBoard(
                productClass == null ? null : productClass.getCode(),
                productClass == null ? SfWitnessProductClass.UNCLASSIFIED_LABEL : productClass.getLabel(),
                group.total.freeze(), subjectCounts(filter, group.subjects), months(filter, group.trend),
                group.productTypes.entrySet().stream()
                        .map(entry -> new ProductTypeCounts(entry.getKey(), entry.getValue().freeze()))
                        .sorted(Comparator.comparingLong((ProductTypeCounts item) -> item.counts().witnessCount())
                                .thenComparingLong(item -> item.counts().dateIssueCount()).reversed()
                                .thenComparing(ProductTypeCounts::productType))
                        .toList())));
        return new WitnessBoard(total.freeze(), subjectCounts(filter, subjects), months(filter, trend), classBoards);
    }

    /** 被筛掉的主体返回 null 而不是 0，前端据此显示“—”，不把未统计伪装成零。 */
    private static SubjectCounts subjectCounts(Filter filter, Map<Subject, Acc> values)
    {
        List<Subject> included = filter.subjects();
        return new SubjectCounts(
                included.contains(Subject.INTERNAL) ? values.getOrDefault(Subject.INTERNAL, new Acc()).freeze() : null,
                included.contains(Subject.SUPPLIER) ? values.getOrDefault(Subject.SUPPLIER, new Acc()).freeze() : null);
    }

    private static List<MonthCount> months(Filter filter, Map<Subject, long[]> values)
    {
        long[] internal = values.getOrDefault(Subject.INTERNAL, new long[12]);
        long[] supplier = values.getOrDefault(Subject.SUPPLIER, new long[12]);
        List<MonthCount> rows = new ArrayList<>();
        for (int m = 1; m <= 12; m++) rows.add(new MonthCount(m, internal[m - 1], supplier[m - 1]));
        return rows;
    }

    /** 产品类型为自由文本，空值统一归为“未填写”，下钻按同一文案匹配。 */
    private static String productTypeLabel(String productType)
    {
        return productType == null || productType.isBlank() ? PRODUCT_TYPE_EMPTY : productType.trim();
    }

    /** 产品类型为空时的分组文案。 */
    public static final String PRODUCT_TYPE_EMPTY = "未填写";

    /** 总览在同一只读事务中读取两个主体，保持同一查询条件与数据库快照。 */
    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public Overview overview(int year, Integer month)
    {
        return new Overview(summary(Subject.INTERNAL, year, month), summary(Subject.SUPPLIER, year, month));
    }

    /** 总览独立保留主体数字，不混加日期缺口。 */
    public record Overview(Summary internal, Summary supplier) { }

    /** 存量独立于执行年月；不把未登记结果的计划计为已见证，不推导通过率。 */
    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public Stock stock()
    {
        var counts = mapper.selectResultCounts();
        Map<String, PlanStock> subjects = new LinkedHashMap<>();
        for (String subject : List.of("internal", "supplier"))
        {
            List<ResultCount> results = counts.stream().filter(row -> subject.equals(row.getSubject()))
                    .map(row -> {
                        var result = SfInternalWitnessResult.fromCode(row.getResultCode());
                        String label = row.getResultCode() == null ? "未登记结果"
                                : result == null ? "未识别结果（" + row.getResultCode() + "）" : result.getLabel();
                        return new ResultCount(row.getResultCode(), label, row.getCount());
                    }).sorted(java.util.Comparator.comparing(ResultCount::code,
                            java.util.Comparator.nullsFirst(java.util.Comparator.naturalOrder()))).toList();
            long total = results.stream().mapToLong(ResultCount::count).sum();
            long registered = results.stream().filter(row -> row.code() != null && row.code() >= 1 && row.code() <= 4)
                    .mapToLong(ResultCount::count).sum();
            subjects.put(subject, new PlanStock(total, registered, results));
        }
        return new Stock(subjects.get("internal"), subjects.get("supplier"), Instant.now().toString());
    }

    /** 两主体存量只返回聚合数字，明细仍受各自来源权限控制。 */
    public record Stock(PlanStock internal, PlanStock supplier, String generatedAt) { }
    public record PlanStock(long total, long registeredCount, List<ResultCount> results) { }
    public record ResultCount(Integer code, String label, long count) { }

    private void validatePeriod(int year, Integer month)
    {
        if (year < 1900 || year > 9999 || month != null && (month < 1 || month > 12))
            throw new ServiceException("请选择有效年份（1900至9999）和月份（1至12）");
    }

    /** 按主键批量扫描而非逐条查通知；内存只保留一批来源和调用方需要的统计/分页结果。 */
    private void forEachPlan(Subject subject, Consumer<Detail> consume)
    {
        forEachPlanRows(subject, rows -> consume.accept(resolve(subject, rows)));
    }

    /**
     * 统计分析与月报的客户 W/H 现场见证点：最新有效通知标记客户参与，厂内计划另限 W/H 类型（R 点不是现场见证）；
     * 供方计划没有见证类型字段，只按客户参与判断。归期、去重与结果判定与其他统计共用 resolve。
     */
    public void forEachCustomerPoint(Subject subject, Consumer<Detail> consume)
    {
        forEachPlanRows(subject, rows -> {
            SfWitnessStatisticsRow latest = rows.stream().filter(row -> row.getNoticeId() != null).findFirst().orElse(null);
            if (latest == null || !Objects.equals(latest.getCustomerWitness(), BusinessYesNo.YES.getCode())) return;
            String pointType = rows.getFirst().getPointType();
            if (subject == Subject.INTERNAL && !SfInternalWitnessPointType.W.getValue().equals(pointType)
                    && !SfInternalWitnessPointType.H.getValue().equals(pointType))
                return;
            consume.accept(resolve(subject, rows));
        });
    }

    /** 按计划键分批读取并按计划分组回调，一个计划的全部通知行总在同一组。 */
    private void forEachPlanRows(Subject subject, Consumer<List<SfWitnessStatisticsRow>> consume)
    {
        List<Integer> results = Arrays.stream(SfInternalWitnessResult.values())
                .filter(value -> value != SfInternalWitnessResult.NOT_WITNESSED)
                .map(SfInternalWitnessResult::getCode).toList();
        long before = Long.MAX_VALUE;
        while (true)
        {
            List<SfWitnessStatisticsRow> batch = subject == Subject.INTERNAL
                    ? mapper.selectInternalSources(before, results, SfWitnessNoticeStatus.TERMINATED.getCode())
                    : mapper.selectSupplierSources(before, results, SfWitnessNoticeStatus.TERMINATED.getCode());
            if (batch.isEmpty()) return;
            Map<Long, List<SfWitnessStatisticsRow>> plans = new LinkedHashMap<>();
            for (SfWitnessStatisticsRow row : batch)
                plans.computeIfAbsent(row.getPlanId(), ignored -> new ArrayList<>()).add(row);
            plans.values().forEach(consume);
            long next = batch.getLast().getPlanId();
            if (next >= before) throw new ServiceException("统计来源分页异常，请联系管理员");
            before = next;
        }
    }

    /** 厂内查询已收敛为最新审核通知；供方仍按全部有效通知检查日期冲突，缺失日期不猜测月份。 */
    private Detail resolve(Subject subject, List<SfWitnessStatisticsRow> rows)
    {
        SfWitnessStatisticsRow plan = rows.getFirst();
        TreeSet<LocalDate> dates = new TreeSet<>();
        List<Notice> notices = new ArrayList<>();
        String issue = null;
        for (SfWitnessStatisticsRow row : rows)
        {
            var value = SfWitnessExecutionDate.read(row.getExecutionJson());
            if (value.date() != null) dates.add(value.date());
            else issue = value.issue();
            if (row.getNoticeId() != null)
                notices.add(new Notice(row.getNoticeId(), row.getNoticeNo(), value.date(), value.issue()));
        }
        if (dates.size() > 1) issue = "多份有效通知的执行日期冲突";
        LocalDate date = dates.size() == 1 ? dates.first() : null;
        if (date != null) issue = null;
        // 厂内独立越点标记优先于见证状态；供方仍沿用共享结果编码。
        SfInternalWitnessResult result = subject == Subject.INTERNAL
                && Objects.equals(plan.getIsOverPoint(), BusinessYesNo.YES.getCode())
                ? SfInternalWitnessResult.SKIPPED
                : SfInternalWitnessResult.fromCode(plan.getWitnessResult());
        // 行按通知ID倒序，取最新有效通知的产品分类；无通知的计划没有分类来源，归入未分类。
        SfWitnessStatisticsRow latest = rows.stream().filter(row -> row.getNoticeId() != null).findFirst().orElse(null);
        // 最新通知未分类时保留 null；不能筛掉空分类再借用旧通知的值。
        Integer productClass = latest == null ? null : latest.getProductClass();
        SfWitnessProductClass resolvedClass = SfWitnessProductClass.fromCode(productClass);
        return new Detail(plan.getPlanId(), plan.getJobNo(), plan.getProjectName(), plan.getComponentName(),
                plan.getWitnessPoint(), result == null ? plan.getWitnessResult() : result.getCode(),
                result == null ? null : result.getLabel(),
                resolvedClass == null ? null : resolvedClass.getCode(),
                resolvedClass == null ? SfWitnessProductClass.UNCLASSIFIED_LABEL : resolvedClass.getLabel(),
                productTypeLabel(plan.getProductType()), date, issue, notices);
    }

    /** 对外汇总：只包含数字和期间，不暴露业务明细。 */
    public record Summary(int year, Integer month, long witnessCount, long dateIssueCount,
            List<Trend> trend, String generatedAt) { }
    /** 与当前筛选相同的月度分桶。 */
    public record Trend(int month, long count) { }
    /** 计划级下钻行，不因多份通知重复。 */
    public record Detail(Long planId, String jobNo, String projectName, String componentName,
            String witnessPoint, Integer resultCode, String resultLabel, Integer productClass,
            String productClassLabel, String productType, LocalDate executionDate, String dateIssue,
            List<Notice> notices)
    {
        /** 无通知查询权限时裁掉通知编号和ID，其余计划字段仍按计划授权返回。 */
        public Detail withoutNotices()
        {
            return new Detail(planId, jobNo, projectName, componentName, witnessPoint, resultCode, resultLabel,
                    productClass, productClassLabel, productType, executionDate, dateIssue, List.of());
        }
    }
    /** 通知定位信息；打开来源仍调用来源自己的详情与权限接口。 */
    public record Notice(Long noticeId, String noticeNo, LocalDate executionDate, String dateIssue) { }
    /** 分页明细及同集合总数。 */
    public record Details(List<Detail> rows, long total) { }

    /**
     * 看板与下钻共用筛选：主体或产品分类为空表示全部；指定产品分类时未分类记录不计入，
     * 日期缺口不归属任何年月，只受主体和产品分类约束。
     */
    public record Filter(int year, Integer month, Subject subject, SfWitnessProductClass productClass)
    {
        List<Subject> subjects()
        {
            return subject == null ? List.of(Subject.INTERNAL, Subject.SUPPLIER) : List.of(subject);
        }

        boolean accepts(Detail row)
        {
            return productClass == null || Objects.equals(productClass.getCode(), row.productClass());
        }

        boolean inPeriod(LocalDate date)
        {
            return SfStatisticsPeriod.contains(date, year, month, false);
        }
    }

    /**
     * 期间见证量及结果构成。一次通过率 = 一次通过 /（一次通过 + 非一次通过 + 不通过整改中），
     * 越点没有实际见证，不进分子分母而单列；分母为0时通过率为空，避免显示伪造的0%。
     */
    public record Counts(long witnessCount, long firstPassCount, long nonFirstPassCount, long rectifyingCount,
            long skippedCount, long judgedCount, Double passRate, long dateIssueCount) { }
    /** 两主体拆分；被筛掉的主体为 null。 */
    public record SubjectCounts(Counts internal, Counts supplier) { }
    /** 所选年份某月两主体的见证量。 */
    public record MonthCount(int month, long internal, long supplier) { }
    /** 产品类型分组。 */
    public record ProductTypeCounts(String productType, Counts counts) { }
    /** 常规/核电/未分类分组；productClass 为 null 表示未分类。 */
    public record ClassBoard(Integer productClass, String label, Counts total, SubjectCounts subjects,
            List<MonthCount> trend, List<ProductTypeCounts> productTypes) { }
    /** 看板见证部分。 */
    public record WitnessBoard(Counts total, SubjectCounts subjects, List<MonthCount> trend, List<ClassBoard> classes) { }

    /** 单次遍历内的可变累加器，只在 board 内部使用，对外统一冻结为不可变 Counts。 */
    private static final class Acc
    {
        private long witness;
        private long firstPass;
        private long nonFirstPass;
        private long rectifying;
        private long skipped;
        private long issues;

        void add(Detail row)
        {
            if (row.executionDate() == null)
            {
                issues++;
                return;
            }
            witness++;
            SfInternalWitnessResult result = SfInternalWitnessResult.fromCode(row.resultCode());
            if (result == SfInternalWitnessResult.FIRST_PASS) firstPass++;
            else if (result == SfInternalWitnessResult.NON_FIRST_PASS) nonFirstPass++;
            else if (result == SfInternalWitnessResult.RECTIFYING) rectifying++;
            else if (result == SfInternalWitnessResult.SKIPPED) skipped++;
        }

        Counts freeze()
        {
            long judged = firstPass + nonFirstPass + rectifying;
            return new Counts(witness, firstPass, nonFirstPass, rectifying, skipped, judged,
                    judged == 0 ? null : (double) firstPass / judged, issues);
        }
    }

    /** 产品分类分组的累加器。 */
    private static final class ClassAcc
    {
        private final Acc total = new Acc();
        private final Map<Subject, Acc> subjects = new EnumMap<>(Subject.class);
        private final Map<Subject, long[]> trend = new EnumMap<>(Subject.class);
        private final Map<String, Acc> productTypes = new HashMap<>();
    }
}
