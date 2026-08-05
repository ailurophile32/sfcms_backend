package com.liangyu.system.enums;

import java.util.Arrays;
import java.util.List;

/** 电气通上传记录处理状态。 */
public enum SfDqtUploadProcessStatus
{
    PENDING(0, "待处理", "warning"),
    CREATED_INTERNAL_DRAFT(1, "已创建内部单", "success"),
    LINKED_EXISTING_CONTACT(2, "已关联已有单", "success"),
    IGNORED(3, "已忽略", "default");

    private final int code;

    private final String label;

    private final String listClass;

    SfDqtUploadProcessStatus(int code, String label, String listClass)
    {
        this.code = code;
        this.label = label;
        this.listClass = listClass;
    }

    public int getCode()
    {
        return code;
    }

    public String getLabel()
    {
        return label;
    }

    public String getListClass()
    {
        return listClass;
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
        return Arrays.stream(values()).map(item -> new Option(item.label, item.code, item.listClass)).toList();
    }

    public record Option(String label, int value, String listClass)
    {
    }
}
