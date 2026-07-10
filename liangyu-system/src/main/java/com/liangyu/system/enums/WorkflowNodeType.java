package com.liangyu.system.enums;

/** 流程节点类型编码；数据库和 JSON 只保存 code，label 仅用于展示。 */
public enum WorkflowNodeType
{
    /** 填报节点，编码 0。 */
    FILL(0, "填报"),
    /** 审批节点，编码 1。 */
    APPROVAL(1, "审批"),
    /** 抄送节点，编码 2。 */
    CC(2, "抄送"),
    /** 结束节点，编码 3。 */
    END(3, "结束");

    private final int code;
    private final String label;

    WorkflowNodeType(int code, String label)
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

    public static WorkflowNodeType fromValue(Object value)
    {
        if (value instanceof Number)
        {
            Number number = (Number) value;
            int code = number.intValue();
            if (number.doubleValue() != code)
            {
                throw new IllegalArgumentException("未知流程节点类型编码: " + value);
            }
            return fromCode(code);
        }
        String text = value == null ? "" : String.valueOf(value).trim();
        if (text.matches("[0-9]+"))
        {
            return fromCode(Integer.parseInt(text));
        }
        for (WorkflowNodeType type : values())
        {
            if (type.label.equals(text))
            {
                return type;
            }
        }
        if ("end".equalsIgnoreCase(text))
        {
            return END;
        }
        throw new IllegalArgumentException("未知流程节点类型: " + text);
    }

    public static WorkflowNodeType fromCode(int code)
    {
        for (WorkflowNodeType type : values())
        {
            if (type.code == code)
            {
                return type;
            }
        }
        throw new IllegalArgumentException("未知流程节点类型编码: " + code);
    }
}
