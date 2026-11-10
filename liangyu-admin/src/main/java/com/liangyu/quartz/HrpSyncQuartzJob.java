package com.liangyu.quartz;

import com.liangyu.common.exception.ServiceException;
import com.liangyu.system.integration.hrp.HrpProperties;
import com.liangyu.system.integration.hrp.HrpSyncService;
import com.liangyu.system.integration.hrp.HrpSyncWriter;
import lombok.extern.slf4j.Slf4j;
import org.quartz.DisallowConcurrentExecution;
import org.quartz.JobExecutionContext;
import java.util.UUID;
import org.springframework.scheduling.quartz.QuartzJobBean;
import org.springframework.stereotype.Component;

/** 月度同步在关闭或未开放写入时返回，失败不影响现有通知/邮件作业。 */
@Slf4j
@Component
@DisallowConcurrentExecution
public class HrpSyncQuartzJob extends QuartzJobBean
{
    private final HrpProperties properties;
    private final HrpSyncService service;

    public HrpSyncQuartzJob(HrpProperties properties, HrpSyncService service)
    {
        this.properties = properties; this.service = service;
    }

    @Override
    protected void executeInternal(JobExecutionContext context)
    {
        if (!properties.isEnabled() || !properties.isWriteEnabled()) return;
        var data = context.getMergedJobDataMap();
        String executionId = data.getString("hrpExecutionId");
        if (executionId == null) executionId = UUID.randomUUID().toString();
        Long actorId = data.get("hrpActorId") instanceof Number id ? id.longValue() : null;
        String account = data.getString("hrpActorAccount");
        if (account == null) account = "quartz";
        try { service.synchronize(false, new HrpSyncWriter.Actor(account, actorId), executionId); }
        catch (RuntimeException e)
        {
            // 不输出异常链里的SQL参数或原始人事响应。
            log.error("HRP同步失败，executionId={}，原因={}", executionId, e instanceof ServiceException
                    ? e.getMessage() : "本地任务执行失败，请核对配置、权限及数据库连接");
        }
    }
}
