package com.liangyu.system.enums;

import java.util.List;

/** 业务通知当前状态编码。 */
public enum SysBusinessNotificationStatus
{
    /** 待触发，编码 0。 */
    PENDING(0),
    /** 已激活且对用户有效，编码 1。 */
    ACTIVE(1),
    /** 业务条件已解决，编码 2。 */
    RESOLVED(2),
    /** 业务条件变化后取消，编码 3。 */
    CANCELLED(3);

    private final int code;

    SysBusinessNotificationStatus(int code)
    {
        this.code = code;
    }

    /** 返回数据库使用的通知状态编码。 */
    public int getCode()
    {
        return code;
    }

    /** 返回当前对业务同步仍开放的状态编码。 */
    public static List<Integer> openCodes()
    {
        return List.of(PENDING.code, ACTIVE.code);
    }

    /** 返回已关闭、重新命中时需要重新激活的状态编码。 */
    public static List<Integer> closedCodes()
    {
        return List.of(RESOLVED.code, CANCELLED.code);
    }

    /** 返回已激活通知状态编码。 */
    public static int activeCode()
    {
        return ACTIVE.code;
    }
}
