package com.liangyu.system.enums;

/** 流程实例运行状态编码。 */
public enum WorkflowInstanceStatus
{
    /** 运行中，编码 0。 */
    RUNNING(0),
    /** 已完成，编码 1。 */
    COMPLETED(1),
    /** 已拒绝，编码 2。 */
    REJECTED(2),
    /** 异常终止，编码 3。 */
    TERMINATED(3),
    /** 已取消，编码 4。 */
    CANCELLED(4);

    private final int code;

    WorkflowInstanceStatus(int code)
    {
        this.code = code;
    }

    /** 返回数据库使用的实例状态编码。 */
    public int getCode()
    {
        return code;
    }
}
