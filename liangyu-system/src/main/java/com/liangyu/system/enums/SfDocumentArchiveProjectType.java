package com.liangyu.system.enums;

import java.util.List;
import java.util.Map;

/** 资料归档项目类型，负责把稳定编码转换为后端统一展示元数据。 */
public enum SfDocumentArchiveProjectType
{
    NORMAL(0, "常规", "default"),
    NUCLEAR(1, "核电", "warning");

    private final Integer code;
    private final String label;
    private final String color;

    SfDocumentArchiveProjectType(Integer code, String label, String color)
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

    /** 按稳定编码返回展示文案，未知值不伪造中文标签。 */
    public static String labelOf(Integer code)
    {
        for (SfDocumentArchiveProjectType item : values())
        {
            if (item.code.equals(code))
            {
                return item.label;
            }
        }
        return null;
    }

    /** 返回前端筛选和状态徽标使用的后端元数据。 */
    public static List<Map<String, Object>> options()
    {
        return List.of(
                Map.of("value", "", "label", "全部类型", "color", "default"),
                Map.of("value", NORMAL.code, "label", NORMAL.label, "color", NORMAL.color),
                Map.of("value", NUCLEAR.code, "label", NUCLEAR.label, "color", NUCLEAR.color));
    }
}
