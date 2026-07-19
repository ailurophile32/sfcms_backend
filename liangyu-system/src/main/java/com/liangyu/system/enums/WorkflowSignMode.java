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

    /** 返回节点模式编码。 */
    public int getCode()
    {
        return code;
    }

    /** 返回节点模式展示文案。 */
    public String getLabel()
    {
        return label;
    }

    /** 按数值编码解析会签/或签模式。 */
    public static WorkflowSignMode fromCode(Integer code)
    {
        for (WorkflowSignMode mode : values())
        {
            if (mode.code == code) return mode;
        }
        throw new IllegalArgumentException("未知会签模式编码: " + code);
    }
    /** 编码缺失时按调用方提供的兼容默认值解析。 */
    public static WorkflowSignMode fromCodeOrDefault(Integer code, WorkflowSignMode defaultMode)
    {
        return code == null ? defaultMode : fromCode(code);
    }

    /** 判断编码是否属于受支持的节点模式。 */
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
