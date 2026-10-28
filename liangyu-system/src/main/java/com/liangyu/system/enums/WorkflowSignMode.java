package com.liangyu.system.enums;

import com.liangyu.common.exception.ServiceException;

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

    /** 按数值编码解析会签/或签模式，缺失或非法配置以业务异常反馈。 */
    public static WorkflowSignMode fromCode(Integer code)
    {
        return fromCode(code, null);
    }

    /** 解析节点模式并在配置异常时指出节点名称；不得将缺失或非法模式默认为或签。 */
    public static WorkflowSignMode fromCode(Integer code, String nodeName)
    {
        if (code != null)
        {
            for (WorkflowSignMode mode : values())
            {
                if (mode.code == code) return mode;
            }
        }
        String nodeLabel = nodeName == null || nodeName.isBlank()
                ? "流程节点" : "流程节点「" + nodeName.trim() + "」";
        throw new ServiceException(nodeLabel + (code == null ? "未配置节点模式" : "的节点模式配置无效")
                + "，请联系流程管理员在【流程配置】中选择“或签”或“会签”。");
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
