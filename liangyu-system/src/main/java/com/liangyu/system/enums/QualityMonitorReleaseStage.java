package com.liangyu.system.enums;

import java.util.Arrays;
import java.util.List;

/** 质量监装放行流程阶段编码。 */
public enum QualityMonitorReleaseStage
{
    /** 物流发起阶段，编码 1。 */
    LOGISTICS_START(1, "LOGISTICS_START", "物流发起"),
    /** 放行准备阶段，编码 2。 */
    RELEASE_PREPARATION(2, "RELEASE_PREPARATION", "放行准备"),
    /** 质量放行阶段，编码 3。 */
    EXTERNAL_INSPECTION(3, "EXTERNAL_INSPECTION", "质量放行"),
    /** 项目经理审批放行填报阶段，编码 4。 */
    APPROVAL_RELEASE(4, "APPROVAL_RELEASE", "审批放行"),
    /** 监造专员审批确认阶段，编码 5。 */
    APPROVAL_CONFIRM(5, "APPROVAL_CONFIRM", "审批确认"),
    /** 监装准备阶段，编码 6。 */
    MONITOR_PREPARATION(6, "MONITOR_PREPARATION", "监装准备"),
    /** 监装执行阶段，编码 7。 */
    MONITOR_RETURN(7, "MONITOR_RETURN", "监装执行"),
    /** 项目经理监装审批放行填报阶段，编码 8。 */
    MONITOR_APPROVAL_RELEASE(8, "MONITOR_APPROVAL_RELEASE", "监装审批放行"),
    /** 监造专员监装审批确认阶段，编码 9。 */
    MONITOR_APPROVAL_CONFIRM(9, "MONITOR_APPROVAL_CONFIRM", "监装审批确认"),
    /** 完成阶段，编码 10。 */
    COMPLETED(10, "COMPLETED", "完成");

    private final int code;
    private final String nodeCode;
    private final String label;

    QualityMonitorReleaseStage(int code, String nodeCode, String label)
    {
        this.code = code;
        this.nodeCode = nodeCode;
        this.label = label;
    }

    /** 返回数据库使用的阶段编码。 */
    public int getCode()
    {
        return code;
    }

    /** 返回流程配置和列表筛选共用的稳定节点编码。 */
    public String getNodeCode()
    {
        return nodeCode;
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

    /** 按稳定节点编码解析业务阶段。 */
    public static QualityMonitorReleaseStage fromNodeCode(String nodeCode)
    {
        String value = nodeCode == null ? "" : nodeCode.trim();
        for (QualityMonitorReleaseStage stage : values())
        {
            if (stage.nodeCode.equalsIgnoreCase(value))
            {
                return stage;
            }
        }
        throw new IllegalArgumentException("未知质量监装放行节点编码: " + nodeCode);
    }

    /** 返回包含关键词的业务节点阶段编码，技术结束节点不参与列表业务状态搜索。 */
    public static List<Integer> matchingBusinessCodes(String keyword)
    {
        String text = keyword == null ? "" : keyword.trim();
        if (text.isEmpty())
        {
            return List.of();
        }
        return Arrays.stream(values()).filter(stage -> stage != COMPLETED && stage.label.contains(text))
                .map(QualityMonitorReleaseStage::getCode).toList();
    }
}
