package com.liangyu.system.enums;

import java.util.Arrays;
import java.util.List;

/** 工作联系单由流程实例推导的展示状态。 */
public enum SfWorkContactWorkflowStatus
{
    DRAFT("草稿"),
    PROCESSING("审批中"),
    CLOSED("已关闭"),
    TERMINATED("已终止");

    private final String label;

    SfWorkContactWorkflowStatus(String label)
    {
        this.label = label;
    }

    public String getLabel()
    {
        return label;
    }

    public static List<SfWorkContactWorkflowStatus> matchingStatuses(String keyword)
    {
        String text = keyword == null ? "" : keyword.trim();
        if (text.isEmpty())
        {
            return List.of();
        }
        return Arrays.stream(values()).filter(item -> item.label.contains(text)).toList();
    }
}
