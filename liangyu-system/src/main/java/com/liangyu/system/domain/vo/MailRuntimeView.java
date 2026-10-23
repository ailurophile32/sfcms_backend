package com.liangyu.system.domain.vo;

import java.util.Date;
import java.util.List;

/**
 * 运行状态页数据。开关、发送策略和 SMTP 配置都来自部署配置，页面只读；
 * openCounts 只含未结束的状态，异常汇总统计最近 anomalyDays 天生成的邮件。
 */
public record MailRuntimeView(boolean enabled, boolean paused, boolean smtpConfigured, List<MailStatusCount> openCounts,
        long acceptedToday, Date oldestPendingTime, Strategy strategy, Smtp smtp, ConnectionCheck lastCheck,
        Anomalies anomalies, List<ScanProgress> scans)
{
    public record Strategy(int dispatchIntervalSeconds, int batchSize, int maxRetries, List<Integer> retryBackoffMinutes,
            int expireHours, int pilotUserCount)
    {
    }

    public record Smtp(String host, Integer port, String protocol, boolean credentialsConfigured, String fromAddress,
            String fromName, String linkBaseUrl)
    {
    }

    /** 最近一次“检测连接”的结果，只保存在当前节点内存中，重启后为空。 */
    public record ConnectionCheck(Date checkTime, boolean ok, String message)
    {
    }

    public record Anomalies(int anomalyDays, List<MailStatusCount> counts, List<String> noEmailRecipients)
    {
    }

    /** 登记器各类扫描已扫到的时间，落后过多说明登记出错或调度未运行。 */
    public record ScanProgress(int scanType, String label, Date watermarkTime)
    {
    }
}
