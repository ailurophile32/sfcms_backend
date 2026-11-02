package com.liangyu.system.enums;

import java.util.Arrays;
import java.util.List;

/** 电气通上传记录处理状态。 */
public enum SfDqtUploadProcessStatus
{
    PENDING(0, "待处理"),
    CREATED_INTERNAL_DRAFT(1, "已创建内部单"),
    LINKED_EXISTING_CONTACT(2, "已关联已有单"),
    IGNORED(3, "确认无需转开");

    private final int code;

    private final String label;

    SfDqtUploadProcessStatus(int code, String label)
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

    public static SfDqtUploadProcessStatus fromCode(Integer code)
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
        return Arrays.stream(values()).filter(item -> item.label.contains(text))
                .map(SfDqtUploadProcessStatus::getCode).toList();
    }

    public static List<Option> options()
    {
        return Arrays.stream(values()).map(item -> new Option(item.label, item.code)).toList();
    }

    public record Option(String label, int value)
    {
    }
}
