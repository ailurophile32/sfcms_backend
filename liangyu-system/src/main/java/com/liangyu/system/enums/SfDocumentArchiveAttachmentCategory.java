package com.liangyu.system.enums;

import java.util.List;
import java.util.Map;

/** 资料归档附件分类，区分见证点资料与其他补充资料。 */
public enum SfDocumentArchiveAttachmentCategory
{
    WITNESS_POINT(0, "见证点资料", "active"),
    OTHER(1, "其他资料", "default");

    private final Integer code;
    private final String label;
    private final String color;

    SfDocumentArchiveAttachmentCategory(Integer code, String label, String color)
    {
        this.code = code;
        this.label = label;
        this.color = color;
    }

    public Integer getCode()
    {
        return code;
    }

    /** 返回前端上传区分类展示所需元数据。 */
    public static List<Map<String, Object>> options()
    {
        return List.of(
                Map.of("value", WITNESS_POINT.code, "label", WITNESS_POINT.label, "color", WITNESS_POINT.color),
                Map.of("value", OTHER.code, "label", OTHER.label, "color", OTHER.color));
    }
}
