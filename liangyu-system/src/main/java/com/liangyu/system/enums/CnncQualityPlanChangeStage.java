package com.liangyu.system.enums;

/** 中核质量计划变更单流程阶段编码。 */
public enum CnncQualityPlanChangeStage
{
    /** 变更申请编制阶段，编码 1。 */
    CHANGE_DRAFT(1, "变更申请编制"),
    /** 编审签确认阶段，编码 2。 */
    SUPPLIER_SIGN(2, "编审签确认"),
    /** 监造确认阶段，编码 3。 */
    SUPERVISION_CONFIRM(3, "监造确认"),
    /** 完成阶段，编码 4。 */
    COMPLETED(4, "完成");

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
