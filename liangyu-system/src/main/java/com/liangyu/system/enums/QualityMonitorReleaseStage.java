package com.liangyu.system.enums;

/** 质量监装放行流程阶段编码。 */
public enum QualityMonitorReleaseStage
{
    /** 物流发起阶段，编码 1。 */
    LOGISTICS_START(1, "物流发起"),
    /** 放行准备阶段，编码 2。 */
    RELEASE_PREPARATION(2, "放行准备"),
    /** 外检执行阶段，编码 3。 */
    EXTERNAL_INSPECTION(3, "外检执行"),
    /** 审批关闭阶段，编码 4。 */
    APPROVAL_CLOSE(4, "审批关闭"),
    /** 监装准备阶段，编码 5。 */
    MONITOR_PREPARATION(5, "监装准备"),
    /** 监装执行阶段，编码 6。 */
    MONITOR_RETURN(6, "监装执行"),
    /** 监装审批关闭阶段，编码 7。 */
    MONITOR_APPROVAL_CLOSE(7, "监装审批关闭"),
    /** 完成阶段，编码 8。 */
    COMPLETED(8, "完成");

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
