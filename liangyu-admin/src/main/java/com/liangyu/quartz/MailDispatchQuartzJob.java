package com.liangyu.quartz;

import com.liangyu.system.service.impl.MailDeliveryService;
import com.liangyu.system.service.impl.MailEnqueueService;
import java.util.Date;
import lombok.extern.slf4j.Slf4j;
import org.quartz.DisallowConcurrentExecution;
import org.quartz.JobExecutionContext;
import org.springframework.scheduling.quartz.QuartzJobBean;
import org.springframework.stereotype.Component;

/**
 * 每 30 秒先登记新生效的站内消息，再发送到期邮件。集群内同一时刻只有一个节点执行；
 * 登记失败不阻止发送已登记的邮件，任何异常都不向 Quartz 抛出，避免影响其他作业。
 */
@Slf4j
@Component
@DisallowConcurrentExecution
public class MailDispatchQuartzJob extends QuartzJobBean
{
    private final MailEnqueueService enqueueService;

    private final MailDeliveryService deliveryService;

    public MailDispatchQuartzJob(MailEnqueueService enqueueService, MailDeliveryService deliveryService)
    {
        this.enqueueService = enqueueService;
        this.deliveryService = deliveryService;
    }

    @Override
    protected void executeInternal(JobExecutionContext context)
    {
        Date now = new Date();
        try
        {
            enqueueService.registerNewMessages(now);
        }
        catch (RuntimeException e)
        {
            log.error("邮件登记失败", e);
        }
        try
        {
            deliveryService.dispatch(now);
        }
        catch (RuntimeException e)
        {
            log.error("邮件发送失败", e);
        }
    }
}
