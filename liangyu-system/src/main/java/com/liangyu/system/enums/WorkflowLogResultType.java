package com.liangyu.system.enums;

/** 流程日志处理结果编码，与任务状态分离，表达本次事件对流程的影响。 */
public enum WorkflowLogResultType
{
    HANDLED(0),
    ADVANCED(1),
    REJECTED(2),
    CANCELLED(3),
    COMPLETED(4),
    TERMINATED(5),
    ROLLED_BACK(6);

    private final int code;

    WorkflowLogResultType(int code) { this.code = code; }

    /** 返回数据库使用的处理结果编码。 */
    public int getCode() { return code; }
}
