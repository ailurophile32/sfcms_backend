package com.liangyu.config;

import com.liangyu.quartz.MailDispatchQuartzJob;
import org.quartz.CronScheduleBuilder;
import org.quartz.JobBuilder;
import org.quartz.JobDetail;
import org.quartz.Trigger;
import org.quartz.TriggerBuilder;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/** 邮件通知只注册一个持久化作业；总开关关闭时作业照常触发但立即返回。 */
@Configuration
public class MailQuartzConfig
{
    /** 调度间隔；运行状态页展示的“每 N 秒一轮”也取这个值。 */
    public static final int DISPATCH_INTERVAL_SECONDS = 30;

    @Bean
    public JobDetail mailDispatchJobDetail()
    {
        return JobBuilder.newJob(MailDispatchQuartzJob.class)
                .withIdentity("mailDispatchJob", "mail")
                .withDescription("登记并发送邮件通知")
                .storeDurably()
                .build();
    }

    /** 错过的触发直接丢弃：下一轮会扫描整个窗口，补跑没有意义。 */
    @Bean
    public Trigger mailDispatchTrigger(JobDetail mailDispatchJobDetail)
    {
        return TriggerBuilder.newTrigger()
                .forJob(mailDispatchJobDetail)
                .withIdentity("mailDispatchTrigger", "mail")
                .withSchedule(CronScheduleBuilder.cronSchedule("0/" + DISPATCH_INTERVAL_SECONDS + " * * * * ?")
                        .withMisfireHandlingInstructionDoNothing())
                .build();
    }
}
