package com.liangyu.system.enums;

/** 沟通接收人的独立办理状态，不参与流程节点推进或办理人权限判断。 */
public enum WorkflowMessageHandleStatus
{
    PENDING(0, "待回复"), DONE(1, "已办理"), ARCHIVED(2, "流程已结束，无需回复");

    private final int code;
    private final String label;

    WorkflowMessageHandleStatus(int code, String label)
    {
        this.code = code;
        this.label = label;
    }

    /** 返回沟通办理状态的稳定存储编码。 */
    public int getCode()
    {
        return code;
    }

    /** 返回对应状态的展示文案，未知状态不授予待办能力。 */
    public static String label(Integer code)
    {
        for (WorkflowMessageHandleStatus status : values())
            if (Integer.valueOf(status.code).equals(code)) return status.label;
        return "状态未知";
    }
}
