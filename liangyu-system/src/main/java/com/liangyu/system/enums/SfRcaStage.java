package com.liangyu.system.enums;

import com.alibaba.fastjson2.JSONArray;
import com.alibaba.fastjson2.JSONObject;
import java.util.Arrays;

/** RCA 五个业务节点与完成态的稳定阶段编码。 */
public enum SfRcaStage
{
    PROBLEM(0, "问题登记", 10),
    ANALYSIS(1, "组织原因分析", 30),
    CAUSE_REVIEW(2, "原因审核", 50),
    DUTY_MEASURE(3, "责任判定与纠正措施", 75),
    CLOSE_VERIFY(4, "关闭验证", 90),
    COMPLETED(5, "完成", 100);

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

    /** 按稳定数值编码解析阶段。 */
    public static SfRcaStage fromCode(int code)
    {
        return Arrays.stream(values()).filter(value -> value.code == code).findFirst()
                .orElseThrow(() -> new IllegalArgumentException("未知 RCA 阶段编码: " + code));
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
