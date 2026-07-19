package com.liangyu.system.enums;

/** 核电质量计划流程阶段编码。 */
public enum NuclearQualityPlanStage
{
    /** 导入分发阶段，编码 1。 */
    IMPORT_DISTRIBUTION(1, "导入分发"),
    /** 工艺编制阶段，编码 2。 */
    PROCESS_PREPARATION(2, "工艺编制"),
    /** 工艺内部编审核阶段，编码 3。 */
    PROCESS_INTERNAL_REVIEW(3, "工艺内部编审核"),
    /** 工艺内部编批准阶段，编码 4。 */
    PROCESS_INTERNAL_APPROVAL(4, "工艺内部编批准"),
    /** 质控会签阶段，编码 5。 */
    QUALITY_COUNTERSIGN(5, "质控会签"),
    /** 完成阶段，编码 6。 */
    COMPLETED(6, "完成");

    private final int code;
    private final String label;

    NuclearQualityPlanStage(int code, String label)
    {
        this.code = code;
        this.label = label;
    }

    /** 返回数据库使用的办理阶段编码。 */
    public int getCode()
    {
        return code;
    }

    /** 返回阶段展示文案。 */
    public String getLabel()
    {
        return label;
    }

    /** 按数据库编码解析办理阶段。 */
    public static NuclearQualityPlanStage fromCode(int code)
    {
        for (NuclearQualityPlanStage stage : values())
        {
            if (stage.code == code) return stage;
        }
        throw new IllegalArgumentException("未知质量计划阶段编码: " + code);
    }
}
