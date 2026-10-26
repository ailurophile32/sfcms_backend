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
    /** 外检执行阶段，编码 3。 */
    EXTERNAL_INSPECTION(3, "EXTERNAL_INSPECTION", "外检执行"),
    /** 审批关闭阶段，编码 4。 */
    APPROVAL_CLOSE(4, "APPROVAL_CLOSE", "审批关闭"),
    /** 监装准备阶段，编码 5。 */
    MONITOR_PREPARATION(5, "MONITOR_PREPARATION", "监装准备"),
    /** 监装执行阶段，编码 6。 */
    MONITOR_RETURN(6, "MONITOR_RETURN", "监装执行"),
    /** 监装审批关闭阶段，编码 7。 */
    MONITOR_APPROVAL_CLOSE(7, "MONITOR_APPROVAL_CLOSE", "监装审批关闭"),
    /** 完成阶段，编码 8。 */
    COMPLETED(8, "COMPLETED", "完成");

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
