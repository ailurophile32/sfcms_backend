package com.liangyu.system.enums;

import java.util.Arrays;
import java.util.List;

/** 电气通对外展示状态；由来源处置和内部流程推导，不写入原始处置状态字段。 */
public enum SfDqtUploadDisplayStatus
{
    PENDING(0, "待处理"),
    PROCESSING(1, "处理中"),
    CLOSED(4, "已关闭"),
    NO_TRANSFER(3, "确认无需转开");

    private final int code;
    private final String label;

    SfDqtUploadDisplayStatus(int code, String label)
    {
        this.code = code;
        this.label = label;
    }

    /** 返回筛选和展示共用的编码文案。 */
    public static List<Option> options()
    {
        return Arrays.stream(values()).map(item -> new Option(item.label, item.code)).toList();
    }

    /** 将普通搜索词转换为展示状态过滤条件。 */
    public static List<Integer> matchingCodes(String keyword)
    {
        String text = keyword == null ? "" : keyword.trim();
        return text.isEmpty() ? List.of() : Arrays.stream(values())
                .filter(item -> item.label.contains(text)).map(item -> item.code).toList();
    }

    /** 上传列表的状态选项。 */
    public record Option(String label, int value) {}
}
