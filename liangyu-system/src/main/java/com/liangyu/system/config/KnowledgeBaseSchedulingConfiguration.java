package com.liangyu.system.config;

import com.liangyu.system.service.ISfKnowledgeAttachmentService;
import com.liangyu.system.service.ISfKnowledgeSearchService;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.scheduling.annotation.Scheduled;

/**
 * 知识库辅助数据清理调度。
 *
 * 功能职责：每天清理超过24小时且从未绑定的临时文件，以及30天窗口外的搜索聚合。
 * 约束：已绑定附件及历史修订引用附件永不进入该清理路径。
 */
@Slf4j
@Configuration
@EnableScheduling
public class KnowledgeBaseSchedulingConfiguration
{
    private final ISfKnowledgeAttachmentService attachmentService;
    private final ISfKnowledgeSearchService searchService;

    public KnowledgeBaseSchedulingConfiguration(ISfKnowledgeAttachmentService attachmentService,
            ISfKnowledgeSearchService searchService)
    {
        this.attachmentService = attachmentService;
        this.searchService = searchService;
    }

    /** 每日02:30执行未绑定临时附件补偿清理。 */
    @Scheduled(cron = "0 30 2 * * *")
    public void cleanupExpiredTemporaryAttachments()
    {
        try
        {
            int cleaned = attachmentService.cleanupExpiredTemporaryAttachments();
            if (cleaned > 0)
            {
                log.info("知识库过期临时附件清理完成 count={}", cleaned);
            }
        }
        catch (Exception exception)
        {
            log.error("知识库过期临时附件清理失败", exception);
        }
    }

    /** 每日02:40物理清理窗口外辅助统计；删除条件幂等，允许多实例重复执行。 */
    @Scheduled(cron = "0 40 2 * * *")
    public void cleanupExpiredSearchStatistics()
    {
        try
        {
            int cleaned = searchService.cleanupExpiredStatistics();
            if (cleaned > 0)
            {
                log.info("知识库过期搜索统计清理完成 count={}", cleaned);
            }
        }
        catch (Exception exception)
        {
            log.error("知识库过期搜索统计清理失败", exception);
        }
    }
}
