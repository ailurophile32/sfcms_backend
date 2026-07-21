package com.liangyu.system.enums;

/** 中核质量计划变更单流程阶段编码。 */
public enum CnncQualityPlanChangeStage
{
    /** 变更申请编制阶段，编码 1。 */
    CHANGE_DRAFT(1, "变更申请编制"),
    /** 编制确认阶段，编码 2。 */
    SUPPLIER_PREPARE(2, "编制确认"),
    /** 审核确认阶段，编码 3。 */
    SUPPLIER_REVIEW(3, "审核确认"),
    /** 批准确认阶段，编码 4。 */
    SUPPLIER_APPROVAL(4, "批准确认"),
    /** 监造确认阶段，编码 5。 */
    SUPERVISION_CONFIRM(5, "监造确认"),
    /** 完成阶段，编码 6。 */
    COMPLETED(6, "完成");

    private final int code;
    private final String label;

    CnncQualityPlanChangeStage(int code, String label)
    {
        this.code = code;
        this.label = label;
    }

    /** 返回数据库使用的阶段编码。 */
    public int getCode()
    {
        return code;
    }

    /** 返回阶段展示文案。 */
    public String getLabel()
    {
        return label;
    }
}
