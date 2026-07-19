package com.liangyu.system.enums;

/** 核电质量计划状态编码。 */
public enum NuclearQualityPlanStatus
{
    /** 草稿，编码 0。 */
    DRAFT(0, "草稿"),
    /** 编制中，编码 1。 */
    PREPARING(1, "编制中"),
    /** 审批中，编码 2。 */
    APPROVING(2, "审批中"),
    /** 已完成，编码 3。 */
    COMPLETED(3, "已完成"),
    /** 已关闭，编码 4。 */
    CLOSED(4, "已关闭"),
    /** 异常终止，编码 5。 */
    TERMINATED(5, "异常终止");

    private final int code;
    private final String label;

    NuclearQualityPlanStatus(int code, String label)
    {
        this.code = code;
        this.label = label;
    }

    /** 返回数据库使用的计划状态编码。 */
    public int getCode()
    {
        return code;
    }

    /** 返回状态展示文案。 */
    public String getLabel()
    {
        return label;
    }

    /** 按数据库编码解析计划状态。 */
    public static NuclearQualityPlanStatus fromCode(int code)
    {
        for (NuclearQualityPlanStatus status : values())
        {
            if (status.code == code) return status;
        }
        throw new IllegalArgumentException("未知质量计划状态编码: " + code);
    }
}
