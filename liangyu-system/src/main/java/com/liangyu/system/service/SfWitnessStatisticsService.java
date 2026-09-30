package com.liangyu.system.service;

import com.liangyu.common.exception.ServiceException;
import com.liangyu.system.domain.vo.SfWitnessStatisticsRow;
import com.liangyu.system.enums.SfInternalWitnessResult;
import com.liangyu.system.enums.SfWitnessNoticeStatus;
import com.liangyu.system.mapper.SfWitnessStatisticsMapper;
import com.liangyu.system.utils.SfWitnessExecutionDate;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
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
            else if (row.executionDate().getYear() == year
                    && (month == null || row.executionDate().getMonthValue() == month))
                counts[row.executionDate().getMonthValue() - 1]++;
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
        validatePeriod(year, month);
        if (pageNum < 1 || pageSize < 1 || pageSize > 100)
            throw new ServiceException("页码必须大于0，每页条数必须为1至100");
        long offset = ((long) pageNum - 1) * pageSize;
        long[] total = new long[1];
        List<Detail> rows = new ArrayList<>();
        forEachPlan(subject, row -> {
            boolean matched = issuesOnly ? row.executionDate() == null
                    : row.executionDate() != null && row.executionDate().getYear() == year
                    && (month == null || row.executionDate().getMonthValue() == month);
            if (matched)
            {
                long position = total[0]++;
                if (position >= offset && rows.size() < pageSize) rows.add(row);
            }
        });
        return new Details(rows, total[0]);
    }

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
            plans.values().forEach(rows -> consume.accept(resolve(rows)));
            long next = batch.getLast().getPlanId();
            if (next >= before) throw new ServiceException("统计来源分页异常，请联系管理员");
            before = next;
        }
    }

    /** 同点只有一个有效日期时计一次；多个日期或完全没有有效日期时单列，不猜测实际月份。 */
    private Detail resolve(List<SfWitnessStatisticsRow> rows)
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
        SfInternalWitnessResult result = SfInternalWitnessResult.fromCode(plan.getWitnessResult());
        return new Detail(plan.getPlanId(), plan.getJobNo(), plan.getProjectName(), plan.getComponentName(),
                plan.getWitnessPoint(), result == null ? null : result.getLabel(), date, issue, notices);
    }

    /** 对外汇总：只包含数字和期间，不暴露业务明细。 */
    public record Summary(int year, Integer month, long witnessCount, long dateIssueCount,
            List<Trend> trend, String generatedAt) { }
    /** 与当前筛选相同的月度分桶。 */
    public record Trend(int month, long count) { }
    /** 计划级下钻行，不因多份通知重复。 */
    public record Detail(Long planId, String jobNo, String projectName, String componentName,
            String witnessPoint, String resultLabel, LocalDate executionDate, String dateIssue,
            List<Notice> notices) { }
    /** 通知定位信息；打开来源仍调用来源自己的详情与权限接口。 */
    public record Notice(Long noticeId, String noticeNo, LocalDate executionDate, String dateIssue) { }
    /** 分页明细及同集合总数。 */
    public record Details(List<Detail> rows, long total) { }
}


