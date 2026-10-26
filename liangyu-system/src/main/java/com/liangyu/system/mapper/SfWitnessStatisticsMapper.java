package com.liangyu.system.mapper;

import com.liangyu.system.domain.vo.SfStatisticsCategoryCount;
import com.liangyu.system.domain.vo.SfStatisticsUnitRow;
import com.liangyu.system.domain.vo.SfWitnessStatisticsRow;
import com.liangyu.system.domain.vo.SfWitnessResultCount;
import java.time.LocalDate;
import java.util.List;
import org.apache.ibatis.annotations.Param;

/** 只读统计来源查询；按计划键分批，保证一份计划的通知不会被分页切开。 */
public interface SfWitnessStatisticsMapper
{
    /** 全部时间的有效计划存量；不关联通知，避免一份计划被重复累计。 */
    List<SfWitnessResultCount> selectResultCounts();

    /** 返回下一批有结果的有效计划及其通知，不取预填日期，不更改来源记录。 */
    List<SfWitnessStatisticsRow> selectInternalSources(@Param("beforePlanId") long beforePlanId,
            @Param("results") List<Integer> results, @Param("terminatedStatus") int terminatedStatus);

    /** 供方计划使用独立主键空间，仅关联供方来源通知。 */
    List<SfWitnessStatisticsRow> selectSupplierSources(@Param("beforePlanId") long beforePlanId,
            @Param("results") List<Integer> results, @Param("terminatedStatus") int terminatedStatus);

    /** 指定日期区间内按问题归类、编制月份分组的RCA数量，区间左闭右开。 */
    List<SfStatisticsCategoryCount> selectRcaMonthlyCounts(@Param("begin") LocalDate begin, @Param("end") LocalDate end);

    /** 计划区间与 [begin, end] 有交集的生产调度工号（去重），用于在制机组台数与下钻。 */
    List<SfStatisticsUnitRow> selectActiveUnits(@Param("begin") LocalDate begin, @Param("end") LocalDate end);
}
