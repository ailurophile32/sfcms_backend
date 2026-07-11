package com.liangyu.system.enums;

/** 流程配置启停状态编码。 */
public enum WorkflowConfigStatus
{
    /** 启用，编码 0。 */
    ENABLED("0", "启用"),
    /** 停用，编码 1。 */
    DISABLED("1", "停用");

    private final String code;
    private final String label;

    WorkflowConfigStatus(String code, String label)
    {
        this.code = code;
        this.label = label;
    }

    /** 返回配置状态编码。 */
    public String getCode()
    {
        return code;
    }

    /** 返回配置状态展示文案。 */
    public String getLabel()
    {
        return label;
    }

    /** 按数据库编码解析配置状态。 */
    public static WorkflowConfigStatus fromCode(String code)
    {
        for (WorkflowConfigStatus status : values())
        {
            if (status.code.equals(code)) return status;
        }
        throw new IllegalArgumentException("未知流程配置状态编码: " + code);
    }
}
