package com.liangyu.system.enums;

/** 流程抄送触发时机编码。 */
public enum WorkflowCcTiming
{
    /** 进入节点时触发。 */
    NODE_ENTERED("node_entered", "进入节点时"),
    /** 节点完成时触发。 */
    NODE_COMPLETED("node_completed", "节点完成时"),
    /** 流程结束时触发。 */
    FLOW_FINISHED("flow_finished", "流程结束时");

    private final String code;
    private final String label;

    WorkflowCcTiming(String code, String label)
    {
        this.code = code;
        this.label = label;
    }

    public String getCode()
    {
        return code;
    }

    public String getLabel()
    {
        return label;
    }

    public static String codeOf(String value)
    {
        if (value == null)
        {
            return null;
        }
        String text = value.trim();
        for (WorkflowCcTiming timing : values())
        {
            if (timing.code.equals(text) || timing.label.equals(text))
            {
                return timing.code;
            }
        }
        return null;
    }
}
