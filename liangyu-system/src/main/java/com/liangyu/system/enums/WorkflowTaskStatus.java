package com.liangyu.system.enums;

/** 流程任务办理状态编码。 */
public enum WorkflowTaskStatus
{
    /** 待办，编码 0。 */
    PENDING(0, "待办理"),
    /** 已办，编码 1。 */
    DONE(1, "已完成"),
    /** 已退回，编码 2。 */
    REJECTED(2, "已退回"),
    /** 已取消，编码 3。 */
    CANCELLED(3, "已取消");

    private final int code;
    private final String label;

    WorkflowTaskStatus(int code, String label)
    {
        this.code = code;
        this.label = label;
    }

    /** 返回数据库使用的任务状态编码。 */
    public int getCode()
    {
        return code;
    }

    public static String labelOf(Integer code)
    {
        for (WorkflowTaskStatus status : values())
        {
            if (Integer.valueOf(status.code).equals(code)) return status.label;
        }
        return "";
    }
}
