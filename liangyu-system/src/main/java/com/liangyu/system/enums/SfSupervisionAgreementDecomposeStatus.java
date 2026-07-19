package com.liangyu.system.enums;

import java.util.Arrays;

/**
 * 监造协议见证计划分解状态。
 *
 * 功能职责：统一维护监造协议分解状态的固定编码和显示名称。
 * 输入：数据库中的状态编码或页面提交的状态编码。
 * 输出：状态编码、显示名称或匹配状态。
 * 约束：状态属于系统核心机制，只允许 0、1、2 三个编码，不通过业务字典维护。
 */
public enum SfSupervisionAgreementDecomposeStatus
{
    UNDECOMPOSED("0", "未分解"),
    PARTIALLY_DECOMPOSED("1", "部分分解"),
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
}
