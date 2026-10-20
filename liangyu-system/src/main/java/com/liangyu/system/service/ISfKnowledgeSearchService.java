package com.liangyu.system.service;

import java.util.List;

/** 知识库辅助搜索热度服务；不改变文档查询、浏览量和业务数据。 */
public interface ISfKnowledgeSearchService
{
    /** 返回今天及前29个自然日内的前8个热词，无数据或读取失败时返回空集合。 */
    List<String> selectHotKeywords();

    /** 校验并累计一次显式搜索，统计存储失败不影响主检索。 */
    void recordSearch(String keyword);

    /** 物理清理30天窗口外的辅助统计数据，返回删除条数。 */
    int cleanupExpiredStatistics();
}
