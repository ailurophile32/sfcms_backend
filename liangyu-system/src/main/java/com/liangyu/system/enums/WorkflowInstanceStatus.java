package com.liangyu.system.enums;

import java.util.Arrays;
import java.util.List;

/** 流程实例运行状态编码。 */
public enum WorkflowInstanceStatus
{
    /** 运行中，编码 0。 */
    RUNNING(0, "运行中"),
    /** 已完成，编码 1。 */
    COMPLETED(1, "已完成"),
    /** 已拒绝，编码 2。 */
    REJECTED(2, "已拒绝"),
    /** 异常终止，编码 3。 */
    TERMINATED(3, "异常终止"),
    /** 已取消，编码 4。 */
    CANCELLED(4, "已取消");

    private final int code;

    private final String label;

    WorkflowInstanceStatus(int code, String label)
    {
        this.code = code;
        this.label = label;
    }

    /** 返回数据库使用的实例状态编码。 */
    public int getCode()
    {
        return code;
    }

    /** 返回状态展示文案。 */
    public String getLabel()
    {
        return label;
    }

    public String getTaskNodeLabel()
    {
        return this == COMPLETED ? "完成" : label;
    }

    public static WorkflowInstanceStatus fromCode(Integer code)
    {
        if (code == null)
        {
            return null;
        }
        return Arrays.stream(values()).filter(item -> item.code == code).findFirst().orElse(null);
    }

    public static List<Integer> matchingCodes(String keyword)
    {
        String text = keyword == null ? "" : keyword.trim();
        if (text.isEmpty())
        {
            return List.of();
        }
        return Arrays.stream(values()).filter(item -> item.label.contains(text)).map(WorkflowInstanceStatus::getCode)
                .toList();
    }
}
