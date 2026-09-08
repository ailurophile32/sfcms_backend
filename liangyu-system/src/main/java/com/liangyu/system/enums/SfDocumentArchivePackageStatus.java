package com.liangyu.system.enums;

import java.util.List;
import java.util.Map;

/** 资料包归档状态，页面只消费稳定编码和后端文案。 */
public enum SfDocumentArchivePackageStatus
{
    ARCHIVING(0, "归档中", "processing"),
    COMPLETED(1, "已完成", "success"),
    DELIVERED(2, "已交付", "active");

    private final Integer code;
    private final String label;
    private final String color;

    SfDocumentArchivePackageStatus(Integer code, String label, String color)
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

    public String getColor()
    {
        return color;
    }

    /** 按稳定编码返回展示文案，未知值不伪造状态。 */
    public static String labelOf(Integer code)
    {
        for (SfDocumentArchivePackageStatus item : values())
        {
            if (item.code.equals(code))
            {
                return item.label;
            }
        }
        return null;
    }

    /** 返回前端元数据下拉和徽标配置。 */
    public static List<Map<String, Object>> options()
    {
        return List.of(
                Map.of("value", ARCHIVING.code, "label", ARCHIVING.label, "color", ARCHIVING.color),
                Map.of("value", COMPLETED.code, "label", COMPLETED.label, "color", COMPLETED.color),
                Map.of("value", DELIVERED.code, "label", DELIVERED.label, "color", DELIVERED.color));
    }
}
