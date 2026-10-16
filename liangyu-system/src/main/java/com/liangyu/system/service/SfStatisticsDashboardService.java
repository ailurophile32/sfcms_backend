package com.liangyu.system.service;

import com.liangyu.system.domain.vo.SfStatisticsCategoryCount;
import com.liangyu.system.enums.SfRcaIssueCategory;
import com.liangyu.system.mapper.SfWitnessStatisticsMapper;
import com.liangyu.system.service.SfWitnessStatisticsService.Filter;
import com.liangyu.system.service.SfWitnessStatisticsService.Subject;
import com.liangyu.system.service.SfWitnessStatisticsService.WitnessBoard;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

/**
 * 统计看板聚合：见证、工作联系单、RCA 在同一只读事务内按同一筛选计算，页面和PDF月报共用，
 * 保证需求“筛选条件统一作用于卡片、图表和导出结果”。产品分类只存在于见证通知，不作用于联系单和RCA。
 */
@Service
public class SfStatisticsDashboardService
{
    /** 联系单主体编码，与 sf_work_contact.contact_scope 一致。 */
    private static final int SCOPE_SUPPLIER = 0;
    private static final int SCOPE_INTERNAL = 1;

    private final SfWitnessStatisticsService witnessService;
    private final SfWitnessStatisticsMapper mapper;
    private final ISfWorkContactService workContactService;

    public SfStatisticsDashboardService(SfWitnessStatisticsService witnessService, SfWitnessStatisticsMapper mapper,
            ISfWorkContactService workContactService)
    {
        this.witnessService = witnessService;
        this.mapper = mapper;
        this.workContactService = workContactService;
    }

    /** 由控制器按当前授权构造；无来源列表权限的模块不查询、返回 null，前端显示“—”而不是0。 */
    public record Access(boolean internalDetails, boolean supplierDetails, boolean notices, boolean contacts,
            boolean rca) { }

    /** 问题分类计数，四类固定全部返回以保持图表稳定。 */
    public record CategoryCount(int code, String label, long count) { }
    /** 所选年份某月数量。 */
    public record MonthTotal(int month, long count) { }
    /** 联系单/RCA 模块；RCA 不拆主体，internal/supplier 为 null。 */
    public record CategoryBoard(long total, Long internal, Long supplier, List<CategoryCount> categories,
            List<MonthTotal> trend) { }
    /** 看板整体结果。 */
    public record Dashboard(int year, Integer month, Integer productClass, String subject, WitnessBoard witness,
            CategoryBoard contacts, CategoryBoard rca, Access access, String generatedAt) { }

    /** 一次请求返回看板全部数字；明细仍走各自分页接口与来源权限。 */
    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public Dashboard dashboard(Filter filter, Access access, String currentUsername, Long currentUserId)
    {
        WitnessBoard witness = witnessService.board(filter);
        CategoryBoard contacts = access.contacts()
                ? contacts(filter, workContactService.selectSubmitCounts(filter.year(), currentUsername, currentUserId))
                : null;
        CategoryBoard rca = access.rca()
                ? board(filter, mapper.selectRcaMonthlyCounts(LocalDate.of(filter.year(), 1, 1),
                        LocalDate.of(filter.year() + 1, 1, 1)), false)
                : null;
        return new Dashboard(filter.year(), filter.month(),
                filter.productClass() == null ? null : filter.productClass().getCode(),
                filter.subject() == null ? null : filter.subject().name().toLowerCase(),
                witness, contacts, rca, access, Instant.now().toString());
    }

    /** 联系单按主体筛选后再汇总；筛掉的主体拆分为 null。 */
    private static CategoryBoard contacts(Filter filter, List<SfStatisticsCategoryCount> rows)
    {
        List<SfStatisticsCategoryCount> visible = rows.stream().filter(row -> filter.subject() == null
                || row.getScope() != null && row.getScope() == scope(filter.subject())).toList();
        return board(filter, visible, true);
    }

    private static int scope(Subject subject)
    {
        return subject == Subject.INTERNAL ? SCOPE_INTERNAL : SCOPE_SUPPLIER;
    }

    /** 卡片与分类按所选期间计数，趋势始终覆盖所选年份12个月，与见证趋势口径一致。 */
    private static CategoryBoard board(Filter filter, List<SfStatisticsCategoryCount> rows, boolean splitSubject)
    {
        Map<Integer, Long> categories = new LinkedHashMap<>();
        Arrays.stream(SfRcaIssueCategory.values()).forEach(value -> categories.put(value.getCode(), 0L));
        long[] months = new long[12];
        long total = 0;
        long internal = 0;
        long supplier = 0;
        for (SfStatisticsCategoryCount row : rows)
        {
            if (row.getMonth() == null) continue;
            months[row.getMonth() - 1] += row.getTotal();
            if (filter.month() != null && filter.month().intValue() != row.getMonth()) continue;
            total += row.getTotal();
            categories.merge(row.getCategory() == null ? -1 : row.getCategory(), row.getTotal(), Long::sum);
            if (row.getScope() != null && row.getScope() == SCOPE_INTERNAL) internal += row.getTotal();
            else if (row.getScope() != null && row.getScope() == SCOPE_SUPPLIER) supplier += row.getTotal();
        }
        List<CategoryCount> categoryCounts = new ArrayList<>();
        categories.forEach((code, count) -> categoryCounts.add(new CategoryCount(code, categoryLabel(code), count)));
        List<MonthTotal> trend = new ArrayList<>();
        for (int m = 1; m <= 12; m++) trend.add(new MonthTotal(m, months[m - 1]));
        boolean internalShown = splitSubject && (filter.subject() == null || filter.subject() == Subject.INTERNAL);
        boolean supplierShown = splitSubject && (filter.subject() == null || filter.subject() == Subject.SUPPLIER);
        return new CategoryBoard(total, internalShown ? internal : null, supplierShown ? supplier : null,
                categoryCounts, trend);
    }

    /** 联系单问题分类与RCA问题归类使用同一编码（0质量 1技术 2管理 3其他）；未知编码原样展示不并入“其他”。 */
    private static String categoryLabel(int code)
    {
        return Arrays.stream(SfRcaIssueCategory.values()).filter(value -> value.getCode() == code)
                .map(SfRcaIssueCategory::getLabel).findFirst().orElse("未识别（" + code + "）");
    }
}
