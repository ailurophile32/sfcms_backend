package com.liangyu.system.enums;

import com.liangyu.common.exception.ServiceException;

/** 节点办理人策略的持久化编码；配置、发布与实例快照共用，不接受旧文字编码。 */
public enum WorkflowOperatorStrategy
{
    ALL(0, "所有人"),
    ROLE(1, "按角色"),
    WORK_AREA(2, "按工区"),
    DEPARTMENT(3, "按部门"),
    EXTERNAL_COMPANY(4, "按外部公司"),
    INITIATOR(5, "流程发起人"),
    INITIATOR_DEPARTMENT_ASSIGNEE(6, "按提交人部门分发"),
    PREVIOUS_NODE_SPECIFIED(7, "由上一节点指定");

    private final int code;
    private final String label;

    WorkflowOperatorStrategy(int code, String label)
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

    /** JSON 对象键只能是字符串，operatorConfigs 使用数值编码的十进制键。 */
    public String key()
    {
        return Integer.toString(code);
    }

    /** 解析 JSON 数值策略；拒绝文字、缺失和小数，避免把无效策略回落成其他办理方式。 */
    public static WorkflowOperatorStrategy fromValue(Object value)
    {
        if (value instanceof Number number)
        {
            for (WorkflowOperatorStrategy strategy : values())
            {
                if (number.doubleValue() == strategy.code) return strategy;
            }
        }
        throw new ServiceException("办理人策略必须使用有效数值编码，请重新配置并发布流程");
    }
}
