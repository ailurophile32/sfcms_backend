package com.liangyu.system.config;

import java.time.LocalTime;
import java.util.ArrayList;
import java.util.List;
import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

/**
 * 邮件通知部署配置（sfjz.mail.*）。SMTP 地址和凭据走 spring.mail.*，这里只放业务开关和发送策略。
 * 全部来自部署配置、页面只读；修改后需要重启后端生效。
 */
@Data
@Component
@ConfigurationProperties(prefix = "sfjz.mail")
public class MailProperties
{
    /** 邮件链接落地页，前端按 k 调用邮件入口接口。 */
    private static final String ENTRY_PATH = "/notice-entry?k=";

    /** 总开关；关闭时既不登记也不发送，默认关闭。 */
    private boolean enabled = false;

    /** 暂停发送；任务照常登记，只是不发送。 */
    private boolean paused = false;

    private String fromAddress;

    private String fromName = "上发监造CMS";

    /** 邮件链接的站点地址，例如 https://cms.example.com，不带结尾斜杠也可以。 */
    private String linkBaseUrl;

    /** 每轮最多领取发送的邮件数。 */
    private int batchSize = 50;

    /** 首次发送之外的自动重试次数。 */
    private int maxRetries = 3;

    /** 第 1、2、3 次自动重试前的等待分钟数。 */
    private List<Integer> retryBackoffMinutes = new ArrayList<>(List.of(1, 5, 30));

    /** 生成后超过该小时数仍未发出的任务不再自动发送。 */
    private int expireHours = 72;

    /** 领取后的发送租约；过期仍处于发送中的任务视为结果未知。 */
    private int sendingLeaseMinutes = 5;

    /** 每轮扫描在水位之前多扫的分钟数，覆盖长事务晚提交、时钟差和激活延迟。 */
    private int scanOverlapMinutes = 10;

    /** 登记器每次查询的最大行数，按时间和主键翻页直到扫完窗口。 */
    private int scanPageSize = 500;

    /**
     * 临期、逾期提醒的最早发送时刻。这两类提醒在零点生效，夜间登记的推迟到当天该时刻再发，
     * 避免半夜打扰；留空表示不推迟、登记后立即发送。
     */
    private LocalTime dueReminderSendTime = LocalTime.of(8, 30);

    /** 试运行白名单；非空时只给名单内用户发送，其余任务登记为已取消。 */
    private List<Long> pilotUserIds = new ArrayList<>();

    /** 生成邮件中的链接；未配置站点地址时返回 null，邮件改为提示“请登录上发监造 CMS 查看”。 */
    public String entryLink(String entryKey)
    {
        if (linkBaseUrl == null || linkBaseUrl.isBlank())
        {
            return null;
        }
        String trimmed = linkBaseUrl.trim();
        while (trimmed.endsWith("/"))
        {
            trimmed = trimmed.substring(0, trimmed.length() - 1);
        }
        return trimmed + ENTRY_PATH + entryKey;
    }
}
