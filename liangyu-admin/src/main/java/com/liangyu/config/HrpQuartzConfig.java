package com.liangyu.config;

import com.liangyu.quartz.HrpSyncQuartzJob;
import com.liangyu.system.integration.hrp.HrpProperties;
import java.util.TimeZone;
import org.quartz.CronScheduleBuilder;
import org.quartz.JobBuilder;
import org.quartz.JobDetail;
import org.quartz.JobKey;
import org.quartz.Trigger;
import org.quartz.TriggerBuilder;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/** 复用现有Quartz表，每月1日02:00执行，错过的任务由管理员补跑。 */
@Configuration
public class HrpQuartzConfig
{
    public static final String CRON = "0 0 2 1 * ?";
    public static final JobKey JOB_KEY = new JobKey("hrpSyncJob", "hrp");

    /** 固定作业标识配合集群互斥，不创建额外业务任务表。 */
    @Bean
    public JobDetail hrpSyncJobDetail()
    {
        return JobBuilder.newJob(HrpSyncQuartzJob.class).withIdentity(JOB_KEY)
                .withDescription("每月同步HRP组织和人员").storeDurably().build();
    }

    /** 显式使用上海时区，不依赖服务器默认时区。 */
    @Bean
    public Trigger hrpSyncTrigger(@Qualifier("hrpSyncJobDetail") JobDetail job)
    {
        return TriggerBuilder.newTrigger().forJob(job).withIdentity("hrpSyncTrigger", "hrp")
                .withSchedule(CronScheduleBuilder.cronSchedule(CRON).inTimeZone(TimeZone.getTimeZone(HrpProperties.ZONE))
                        .withMisfireHandlingInstructionDoNothing()).build();
    }
}
