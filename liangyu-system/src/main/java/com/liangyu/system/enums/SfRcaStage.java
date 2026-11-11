package com.liangyu.system.enums;

import com.alibaba.fastjson2.JSONArray;
import com.alibaba.fastjson2.JSONObject;
import java.util.Arrays;

/** 意见整改单七节点阶段；编码同时用于业务保存、筛选和流程顺序。 */
public enum SfRcaStage
{
    PROBLEM(0, "问题登记", 10),
    ANALYSIS(1, "组织原因分析", 30),
    MEASURE_PLAN(2, "制定纠正方案", 45),
    MEASURE_PLAN_APPROVAL(3, "纠正方案审批", 60),
    DUTY_MEASURE(4, "纠正措施", 75),
    CLOSE_VERIFY(5, "关闭验证", 90),
    COMPLETED(6, "完成", 100);

    private final int code;
    private final String label;
    private final int progress;

    SfRcaStage(int code, String label, int progress)
    {
        this.code = code;
        this.label = label;
        this.progress = progress;
    }

    public int getCode() { return code; }
    public String getLabel() { return label; }
    public int getProgress() { return progress; }

    /** 发布及启动共用七节点结构校验，不将旧节点模板当作可用流程。 */
    public static void requireWorkflowNodes(JSONArray nodes)
    {
        if (nodes == null || nodes.size() != values().length)
            throw new com.liangyu.common.exception.ServiceException("意见整改单流程必须重新配置并发布为七节点流程");
        for (SfRcaStage stage : values())
        {
            JSONObject node = nodes.getJSONObject(stage.code);
            int type = stage == COMPLETED ? WorkflowNodeType.END.getCode()
                    : stage == MEASURE_PLAN_APPROVAL ? WorkflowNodeType.APPROVAL.getCode() : WorkflowNodeType.FILL.getCode();
            JSONArray keys = node == null ? null : node.getJSONArray("sectionKeys");
            if (node == null || !stage.name().equals(node.getString("nodeCode"))
                    || !Integer.valueOf(type).equals(node.getInteger("type"))
                    || (stage != COMPLETED && (keys == null || keys.size() != 1
                        || !stage.name().toLowerCase(java.util.Locale.ROOT).equals(keys.getString(0))))
                    || (stage == COMPLETED && keys != null && !keys.isEmpty()))
                throw new com.liangyu.common.exception.ServiceException("意见整改单流程节点顺序、类型或分区映射不正确");
        }
    }

    /** 按稳定数值编码解析阶段。 */
    public static SfRcaStage fromCode(int code)
    {
        return Arrays.stream(values()).filter(value -> value.code == code).findFirst()
                .orElseThrow(() -> new IllegalArgumentException("未知 意见整改单 阶段编码: " + code));
    }

    /** 返回前端步骤和筛选使用的阶段元数据，进度只派生不落库。 */
    public static JSONArray options()
    {
        JSONArray options = new JSONArray();
        int order = 0;
        for (SfRcaStage value : values())
        {
            JSONObject option = new JSONObject();
            option.put("label", value.label);
            option.put("value", value.code);
            option.put("progress", value.progress);
            option.put("default", value == PROBLEM);
            option.put("order", order++);
            options.add(option);
        }
        return options;
    }
}
