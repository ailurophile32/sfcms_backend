package com.liangyu.system.domain;

import java.util.Date;
import lombok.Data;

/** 前端轻量版本探测及公告关闭状态。 */
@Data
public class SysNotificationUserState
{
    private Long userId;
    private Long contentVersion;
    private Long attentionVersion;
    private Long dismissedAttentionVersion;
    private Integer dismissedLevel;
    private Date dismissedTime;
    private Integer highestLevel;
    private Integer activeCount;
    private Integer unreadCount;
    private Boolean bannerVisible;
}
