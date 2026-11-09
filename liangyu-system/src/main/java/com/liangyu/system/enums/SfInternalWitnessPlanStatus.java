package com.liangyu.system.enums;

import java.util.Arrays;
import java.util.List;

/** 厂内见证计划从下达到用户确认关闭的业务状态。 */
public enum SfInternalWitnessPlanStatus
{
    TO_ISSUE(0, "待下达"),
    /** 仅用于旧四节点冻结流程的内部路由；对外归并为“待发通知单”且不提供选项。 */
    LEGACY_CONFIRMING(1, "待发通知单"),
    NOTICE_READY(2, "待发通知单"),
    WAIT_EXECUTION(3, "待执行"),
    EXECUTING(4, "执行中"),
    NOTICE_COMPLETED(5, "见证通知已完成"),
    /** 仅兼容旧版“已撤回”迁移数据，不再作为正常业务选项。 */
    LEGACY_CANCELLED(6, "已取消"),
    MANUALLY_CLOSED(7, "手工关闭"),
    REISSUE_REQUIRED(8, "见证不合格请重发通知单");

    private final int code;

    private final String label;

    SfInternalWitnessPlanStatus(int code, String label)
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

    /** 按数据库编码解析计划状态。 */
    public static SfInternalWitnessPlanStatus fromCode(Integer code)
    {
        if (code == null)
        {
            return null;
        }
        return Arrays.stream(values()).filter(item -> item.code == code).findFirst().orElse(null);
    }

    /** 返回前端状态标签选项。 */
    public static List<Option> options()
    {
        return Arrays.stream(values())
                .filter(item -> item != LEGACY_CONFIRMING && item != LEGACY_CANCELLED)
                .map(item -> new Option(item.label, item.code)).toList();
    }

    public static List<Integer> matchingCodes(String keyword)
    {
        String text = keyword == null ? "" : keyword.trim();
        if (text.isEmpty())
        {
            return List.of();
        }
        return Arrays.stream(values())
                .filter(item -> item != LEGACY_CONFIRMING && item != LEGACY_CANCELLED)
                .filter(item -> item.label.contains(text))
                .map(SfInternalWitnessPlanStatus::getCode).toList();
    }

    /** 前端状态选项。 */
    public record Option(String label, int value)
    {
    }
}
