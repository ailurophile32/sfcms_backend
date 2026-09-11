package com.liangyu.common.enums;

import java.util.Arrays;
import java.util.List;
import java.util.Map;

/** 认证执行结果的编码及展示来源；空编码用于无法识别的历史会话。 */
public enum AuthAuditStatus
{
    SUCCESS(0, "成功"),
    FAILURE(1, "失败");
    private final int code;
    private final String label;

    AuthAuditStatus(int code, String label) { this.code = code; this.label = label; }

    /** 返回持久化编码。 */
    public int getCode() { return code; }

    /** 返回展示名称。 */
    public String getLabel() { return label; }

    /** 根据存储编码显示，未知值不猜测为其他事件。 */
    public static String labelOf(Integer code)
    {
        return Arrays.stream(values()).filter(v -> Integer.valueOf(v.code).equals(code))
            .map(v -> v.label).findFirst().orElse("未识别");
    }

    /** 校验请求中的非空枚举编码。 */
    public static boolean accepts(Integer code)
    {
        return code == null || Arrays.stream(values()).anyMatch(v -> v.code == code);
    }

    /** 提供前端使用的有序选项，避免页面维护重复业务文案。 */
    public static List<Map<String, Object>> options()
    {
        return Arrays.stream(values()).map(v -> Map.<String, Object>of("value", v.code, "label", v.label)).toList();
    }
}
