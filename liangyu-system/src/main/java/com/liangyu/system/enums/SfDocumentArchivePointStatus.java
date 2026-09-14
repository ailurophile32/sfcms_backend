package com.liangyu.system.enums;

import java.util.List;
import java.util.Map;

/** 见证点目录资料上传状态，由后端按应上传数和已上传数计算。 */
public enum SfDocumentArchivePointStatus
{
    PENDING(0, "待上传", "warning"),
    PARTIAL(1, "部分上传", "processing"),
    COMPLETED(2, "已完成", "success");

    private final Integer code;
    private final String label;
    private final String color;

    SfDocumentArchivePointStatus(Integer code, String label, String color)
    {
        this.code = code;
        this.label = label;
        this.color = color;
    }

    public Integer getCode()
    {
        return code;
    }

    public String getLabel()
    {
        return label;
    }

    /** 返回稳定编码的显示文案。 */
    public static String labelOf(Integer code)
    {
        for (SfDocumentArchivePointStatus item : values())
        {
            if (item.code.equals(code))
            {
                return item.label;
            }
        }
        return null;
    }

    /** 返回前端只读展示所需元数据。 */
    public static List<Map<String, Object>> options()
    {
        return List.of(
                Map.of("value", PENDING.code, "label", PENDING.label, "color", PENDING.color),
                Map.of("value", PARTIAL.code, "label", PARTIAL.label, "color", PARTIAL.color),
                Map.of("value", COMPLETED.code, "label", COMPLETED.label, "color", COMPLETED.color));
    }
}
