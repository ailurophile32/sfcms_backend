package com.liangyu.config;

import com.liangyu.quartz.NotificationDispatchQuartzJob;
import com.liangyu.quartz.NotificationReconcileQuartzJob;
import org.quartz.CronScheduleBuilder;
import org.quartz.JobBuilder;
import org.quartz.JobDetail;
import org.quartz.Trigger;
import org.quartz.TriggerBuilder;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/** 通知模块仅注册两个固定持久化作业。 */
@Configuration
public class NotificationQuartzConfig
{
    @Bean
    public JobDetail notificationDispatchJobDetail()
    {
        return JobBuilder.newJob(NotificationDispatchQuartzJob.class)
                .withIdentity("notificationDispatchJob", "notification")
                .withDescription("批量派发到期通知")
                .storeDurably()
                .build();
    }

    @Bean
    public Trigger notificationDispatchTrigger(JobDetail notificationDispatchJobDetail)
    {
        return TriggerBuilder.newTrigger()
                .forJob(notificationDispatchJobDetail)
                .withIdentity("notificationDispatchTrigger", "notification")
                .withSchedule(CronScheduleBuilder.cronSchedule("0 * * * * ?")
                        .withMisfireHandlingInstructionDoNothing())
                .build();
    }

    @Bean
    public JobDetail notificationReconcileJobDetail()
    {
        return JobBuilder.newJob(NotificationReconcileQuartzJob.class)
                .withIdentity("notificationReconcileJob", "notification")
                .withDescription("夜间校准业务通知")
                .storeDurably()
                .build();
    }

    @Bean
    public Trigger notificationReconcileTrigger(JobDetail notificationReconcileJobDetail)
    {
        return TriggerBuilder.newTrigger()
                .forJob(notificationReconcileJobDetail)
                .withIdentity("notificationReconcileTrigger", "notification")
                .withSchedule(CronScheduleBuilder.cronSchedule("0 20 2 * * ?")
                        .withMisfireHandlingInstructionDoNothing())
                .build();
    }
}
