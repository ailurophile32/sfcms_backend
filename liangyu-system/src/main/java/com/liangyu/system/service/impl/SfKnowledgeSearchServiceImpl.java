package com.liangyu.system.service.impl;

import com.liangyu.common.exception.ServiceException;
import com.liangyu.system.domain.dto.SfKnowledgeSearchRequest;
import com.liangyu.system.mapper.SfKnowledgeSearchMapper;
import com.liangyu.system.service.ISfKnowledgeSearchService;
import java.time.Clock;
import java.time.LocalDate;
import java.util.List;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

/**
 * 知识库每日搜索聚合服务，提供近30天top8及窗口外物理清理。
 * 约束：只统计显式提交的关键词；辅助存储故障不阻断知识库检索，不记录用户或关键词明细日志。
 */
@Slf4j
@Service
public class SfKnowledgeSearchServiceImpl implements ISfKnowledgeSearchService
{
    private static final int WINDOW_DAYS = 30;
    private static final int HOT_KEYWORD_LIMIT = 8;

    private final SfKnowledgeSearchMapper searchMapper;
    private final Clock clock;

    @Autowired
    public SfKnowledgeSearchServiceImpl(SfKnowledgeSearchMapper searchMapper)
    {
        this(searchMapper, Clock.systemDefaultZone());
    }

    SfKnowledgeSearchServiceImpl(SfKnowledgeSearchMapper searchMapper, Clock clock)
    {
        this.searchMapper = searchMapper;
        this.clock = clock;
    }

    @Override
    public List<String> selectHotKeywords()
    {
        LocalDate today = LocalDate.now(clock);
        try
        {
            return searchMapper.selectHotKeywords(today.minusDays(WINDOW_DAYS - 1), today, HOT_KEYWORD_LIMIT);
        }
        catch (Exception exception)
        {
            log.warn("读取知识库热门搜索失败", exception);
            return List.of();
        }
    }

    @Override
    public void recordSearch(String keyword)
    {
        String normalized = keyword == null ? "" : keyword.trim();
        if (normalized.isBlank())
        {
            throw new ServiceException("搜索关键词不能为空");
        }
        if (normalized.length() > SfKnowledgeSearchRequest.MAX_KEYWORD_LENGTH)
        {
            throw new ServiceException("搜索关键词长度不能超过100个字符");
        }
        try
        {
            searchMapper.incrementDailyCount(LocalDate.now(clock), normalized);
        }
        catch (Exception exception)
        {
            log.warn("记录知识库搜索热度失败", exception);
        }
    }

    @Override
    public int cleanupExpiredStatistics()
    {
        return searchMapper.deleteExpiredStatistics(LocalDate.now(clock).minusDays(WINDOW_DAYS - 1));
    }
}
