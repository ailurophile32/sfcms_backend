package com.liangyu.quartz;

import com.liangyu.system.service.ISysNotificationService;
import org.quartz.DisallowConcurrentExecution;
import org.quartz.JobExecutionContext;
import org.springframework.scheduling.quartz.QuartzJobBean;
import org.springframework.stereotype.Component;

/** 夜间创建全量校准任务，并恢复白天未完成的校准。 */
@Component
@DisallowConcurrentExecution
public class NotificationReconcileQuartzJob extends QuartzJobBean
{
    private final ISysNotificationService notificationService;

    public NotificationReconcileQuartzJob(ISysNotificationService notificationService)
    {
        this.notificationService = notificationService;
    }

    @Override
    protected void executeInternal(JobExecutionContext context)
    {
        notificationService.enqueueReconcile("quartz");
    }
}
