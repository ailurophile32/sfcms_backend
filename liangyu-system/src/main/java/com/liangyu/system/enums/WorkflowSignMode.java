package com.liangyu.system.enums;

/** 流程节点会签模式编码。 */
public enum WorkflowSignMode
{
    /** 或签，编码 0。 */
    OR_SIGN(0, "或签"),
    /** 会签，编码 1。 */
    ALL_SIGN(1, "会签");

    private final int code;
    private final String label;

    WorkflowSignMode(int code, String label)
    {
        this.code = code;
        this.label = label;
    }

    public int getCode()
    {
        return code;
    }

    public String getLabel()
    {
        return label;
    }

    public static WorkflowSignMode fromCode(Integer code)
    {
        for (WorkflowSignMode mode : values())
        {
            if (mode.code == code) return mode;
        }
        throw new IllegalArgumentException("未知会签模式编码: " + code);
    }
    public static WorkflowSignMode fromCodeOrDefault(Integer code, WorkflowSignMode defaultMode)
    {
        return code == null ? defaultMode : fromCode(code);
    }

    public static boolean isValid(Integer code)
    {
        if (code == null)
        {
            return false;
        }
        for (WorkflowSignMode mode : values())
        {
            if (mode.code == code)
            {
                return true;
            }
        }
        return false;
    }
}
