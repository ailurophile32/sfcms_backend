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

    /** 返回数据库使用的节点类型编码。 */
    public int getCode()
    {
        return code;
    }

    /** 返回节点类型展示文案。 */
    public String getLabel()
    {
        return label;
    }

    /** 列表办理入口只按实例节点类型命名，不授予办理权限；尚未启动的业务草稿进入填报。 */
    public static String entryLabel(Integer nodeType, Long instanceId)
    {
        if (Integer.valueOf(APPROVAL.code).equals(nodeType)) return "审批";
        if (Integer.valueOf(FILL.code).equals(nodeType) || (nodeType == null && instanceId == null)) return "处理";
        return null;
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
        throw new IllegalArgumentException("未知流程节点类型: " + text);
    }

    /** 按数值编码解析节点类型。 */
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
