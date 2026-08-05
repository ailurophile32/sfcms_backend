package com.liangyu.system.enums;

import java.util.Arrays;
import java.util.List;
import java.util.stream.Collectors;

/**
 * 生产调度计划明细中的厂内见证计划状态。
 *
 * 功能职责：统一维护编辑页面可选择的手工标记状态。
 * 输入：数据库中的数值编码或页面提交的数值编码。
 * 输出：状态编码、显示文本和前端选项列表。
 * 约束：该状态只作为 M-03 手工标记，不触发 M-08 见证计划创建或关联。
 */
public enum SfDispatchPlanWitnessStatus
{
    UNLINKED(0, "-"),
    CREATED(1, "已创建");

    private final int code;

    private final String label;

    SfDispatchPlanWitnessStatus(int code, String label)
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

    /**
     * 按数值编码查找状态。
     *
     * @param code 状态编码
     * @return 状态；编码为空或不存在时返回 null
     */
    public static SfDispatchPlanWitnessStatus fromCode(Integer code)
    {
        if (code == null)
        {
            return null;
        }
        return Arrays.stream(values()).filter(item -> item.code == code).findFirst().orElse(null);
    }

    /**
     * 构造前端 Select 所需的状态选项。
     *
     * @return 状态选项列表
     */
    public static List<Option> options()
    {
        return Arrays.stream(values()).map(item -> new Option(item.label, item.code))
            .collect(Collectors.toList());
    }

    public static List<Integer> matchingCodes(String keyword)
    {
        String text = keyword == null ? "" : keyword.trim();
        if (text.isEmpty())
        {
            return List.of();
        }
        return Arrays.stream(values()).filter(item -> item.label.contains(text))
                .map(SfDispatchPlanWitnessStatus::getCode).toList();
    }

    /** 前端状态选项。 */
    public static class Option
    {
        private final String label;

        private final int value;

        public Option(String label, int value)
        {
            this.label = label;
            this.value = value;
        }

        public String getLabel()
        {
            return label;
        }

        public int getValue()
        {
            return value;
        }
    }
}
