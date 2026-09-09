package com.liangyu.system.enums;

import java.util.List;

/** 通知规则存量校准任务状态编码。 */
public enum SysNotificationSyncJobStatus
{
    /** 待处理，编码 0。 */
    PENDING(0),
    /** 处理中，编码 1。 */
    RUNNING(1),
    /** 已完成，编码 2。 */
    COMPLETED(2),
    /** 处理失败且可按重试次数再次认领，编码 3。 */
    FAILED(3);

    private final int code;

    SysNotificationSyncJobStatus(int code)
    {
        this.code = code;
    }

    /** 返回数据库使用的校准任务状态编码。 */
    public int getCode()
    {
        return code;
    }

    /** 返回调度器可认领的任务状态编码。 */
    public static List<Integer> retryableCodes()
    {
        return List.of(PENDING.code, FAILED.code);
    }
}
