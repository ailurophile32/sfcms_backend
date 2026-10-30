package com.liangyu.system.enums;

import java.util.Arrays;
import java.util.List;
import java.util.Map;

/**
 * 监造协议见证计划分解状态。
 *
 * 功能职责：统一维护监造协议分解状态的固定编码和显示名称。
 * 输入：数据库中的状态编码。
 * 输出：状态编码、显示名称、匹配状态和前端只读选项。
 * 约束：由系统按工号是否出现在有效生产调度明细或厂内见证计划中自动计算，不允许手工维护；
 * 原“部分分解”(1) 已停用，升级脚本会将其重算为 0 或 2。
 */
public enum SfSupervisionAgreementDecomposeStatus
{
    UNDECOMPOSED("0", "未分解"),
    DECOMPOSED("2", "已分解");

    private final String code;

    private final String label;

    SfSupervisionAgreementDecomposeStatus(String code, String label)
    {
        this.code = code;
        this.label = label;
    }

    public String getCode()
    {
        return code;
    }

    public String getLabel()
    {
        return label;
    }

    /**
     * 按状态编码查找枚举项。
     *
     * @param code 状态编码
     * @return 匹配的状态；编码为空或不存在时返回 null
     */
    public static SfSupervisionAgreementDecomposeStatus fromCode(String code)
    {
        if (code == null)
        {
            return null;
        }
        return Arrays.stream(values())
            .filter(item -> item.code.equals(code))
            .findFirst()
            .orElse(null);
    }

    /** 供列表筛选和展示使用的选项，前端不再自行维护状态文案。 */
    public static List<Map<String, String>> options()
    {
        return Arrays.stream(values())
            .map(item -> Map.of("label", item.label, "value", item.code))
            .toList();
    }
}
