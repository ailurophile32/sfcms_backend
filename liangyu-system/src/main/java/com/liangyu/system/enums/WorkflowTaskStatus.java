package com.liangyu.system.enums;

/** 流程任务办理状态编码。 */
public enum WorkflowTaskStatus
{
    /** 待办，编码 0。 */
    PENDING(0),
    /** 已办，编码 1。 */
    DONE(1),
    /** 已退回，编码 2。 */
    REJECTED(2),
    /** 已取消，编码 3。 */
    CANCELLED(3);

    private final int code;

    WorkflowTaskStatus(int code)
    {
        this.code = code;
    }

    /** 返回数据库使用的任务状态编码。 */
    public int getCode()
    {
        return code;
    }
}
