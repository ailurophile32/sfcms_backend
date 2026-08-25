package com.liangyu.system.enums;

/** 质量监装放行流程阶段编码。 */
public enum QualityMonitorReleaseStage
{
    /** 物流发起阶段，编码 1。 */
    LOGISTICS_START(1, "物流发起"),
    /** 放行准备阶段，编码 2。 */
    RELEASE_PREPARATION(2, "放行准备"),
    /** 外检执行阶段，编码 3。 */
    EXTERNAL_EXECUTION(3, "外检执行"),
    /** 项目经理审批阶段，编码 4。 */
    PROJECT_MANAGER_APPROVAL(4, "项目经理审批"),
    /** 监造专员审批阶段，编码 5。 */
    SUPERVISOR_APPROVAL(5, "监造专员审批"),
    /** 完成阶段，编码 6。 */
    COMPLETED(6, "完成");

    private final int code;
    private final String label;

    QualityMonitorReleaseStage(int code, String label)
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

    /** 按数据库编码解析阶段。 */
    public static QualityMonitorReleaseStage fromCode(int code)
    {
        for (QualityMonitorReleaseStage stage : values())
        {
            if (stage.code == code)
            {
                return stage;
            }
        }
        throw new IllegalArgumentException("未知质量监装放行阶段编码: " + code);
    }
}
