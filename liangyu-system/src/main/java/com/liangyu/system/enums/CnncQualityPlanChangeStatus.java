package com.liangyu.system.enums;

/** 中核质量计划变更单状态编码。 */
public enum CnncQualityPlanChangeStatus
{
    /** 草稿，编码 0。 */
    DRAFT(0, "草稿"),
    /** 待审核，编码 1。 */
    WAIT_REVIEW(1, "待审核"),
    /** 待批准，编码 2。 */
    WAIT_APPROVAL(2, "待批准"),
    /** 待监造确认，编码 3。 */
    WAIT_SUPERVISION(3, "待监造确认"),
    /** 已批准，编码 4。 */
    APPROVED(4, "已批准"),
    /** 已关闭，编码 5。 */
    CLOSED(5, "已关闭"),
    /** 异常终止，编码 6。 */
    TERMINATED(6, "异常终止");

    private final int code;
    private final String label;

    CnncQualityPlanChangeStatus(int code, String label)
    {
        this.code = code;
        this.label = label;
    }

    /** 返回数据库使用的状态编码。 */
    public int getCode()
    {
        return code;
    }

    /** 返回状态展示文案。 */
    public String getLabel()
    {
        return label;
    }

    /** 按数据库编码解析变更单状态。 */
    public static CnncQualityPlanChangeStatus fromCode(int code)
    {
        for (CnncQualityPlanChangeStatus status : values())
        {
            if (status.code == code) return status;
        }
        throw new IllegalArgumentException("未知中核质量计划变更单状态编码: " + code);
    }
}
