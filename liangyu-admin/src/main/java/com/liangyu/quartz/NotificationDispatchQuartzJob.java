package com.liangyu.quartz;

import com.liangyu.system.service.ISysNotificationService;
import org.quartz.DisallowConcurrentExecution;
import org.quartz.JobExecutionContext;
import org.springframework.scheduling.quartz.QuartzJobBean;
import org.springframework.stereotype.Component;

/** 每分钟批量激活已到发送时刻的通知。 */
@Component
@DisallowConcurrentExecution
public class NotificationDispatchQuartzJob extends QuartzJobBean
{
    private final ISysNotificationService notificationService;

    public NotificationDispatchQuartzJob(ISysNotificationService notificationService)
    {
        this.notificationService = notificationService;
    }

    @Override
    protected void executeInternal(JobExecutionContext context)
    {
        notificationService.dispatchDueNotifications();
    }
}
