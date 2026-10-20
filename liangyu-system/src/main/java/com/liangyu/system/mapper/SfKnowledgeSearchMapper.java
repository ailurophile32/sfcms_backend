package com.liangyu.system.mapper;

import java.time.LocalDate;
import java.util.List;
import org.apache.ibatis.annotations.Param;

/** 知识库每日关键词聚合持久化接口；独立于文档、用户和附件数据。 */
public interface SfKnowledgeSearchMapper
{
    /** 按日期及关键词原子累加一次搜索，避免并发读改写丢失计数。 */
    int incrementDailyCount(@Param("statDate") LocalDate statDate, @Param("keyword") String keyword);

    /** 返回闭区间内按次数、最近搜索时间和关键词稳定排序的前limit个词。 */
    List<String> selectHotKeywords(@Param("startDate") LocalDate startDate,
            @Param("endDate") LocalDate endDate, @Param("limit") int limit);

    /** 物理清理窗口外的辅助聚合数据；重复执行不会影响有效窗口。 */
    int deleteExpiredStatistics(@Param("cutoffDate") LocalDate cutoffDate);
}
