package com.liangyu.system.domain.vo;

import java.util.ArrayList;
import java.util.List;
import lombok.Data;

/**
 * 厂内见证计划反存见证点模板结果。
 *
 * 功能职责：返回预检和确认反存的汇总计数与逐行分类。
 * 输入：Service 对每条计划和目标模板的比对结果。
 * 输出：前端弹窗表格和操作反馈使用的结构化结果。
 * 约束：result 仅使用 create、overwrite、skip、failed 四种稳定值。
 */
@Data
public class SfInternalWitnessBackTemplateResult
{
    private int total;
    private int created;
    private int overwritten;
    private int skipped;
    private int failed;
    private List<Row> rows = new ArrayList<>();

    /** 单条厂内见证计划反存模板的预检或执行结果。 */
    @Data
    public static class Row
    {
        private Long planId;
        private Long templateId;
        private String productType;
        private String workArea;
        private String componentName;
        private String witnessPoint;
        private String planProcess;
        private Integer matchOffset;
        private String result;
        private String resultLabel;
        private String message;
    }
}
