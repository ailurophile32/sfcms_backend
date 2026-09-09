package com.liangyu.system.enums;

import java.util.List;

/** 工作流任务记录类型编码。 */
public enum WorkflowTaskRecordType
{
    /** 流程办理任务，编码 0。 */
    TASK(0),
    /** 抄送或通知记录，编码 2。 */
    CC_NOTICE(2);

    private final int code;

    WorkflowTaskRecordType(int code)
    {
        this.code = code;
    }

    /** 返回数据库使用的任务记录类型编码。 */
    public int getCode()
    {
        return code;
    }

    /** 返回业务列表可见性使用的流程参与记录类型。 */
    public static List<Integer> visibleRecordTypes()
    {
        return List.of(TASK.code, CC_NOTICE.code);
    }
}
