package com.liangyu.system.domain.dto;

import java.util.List;
import lombok.Data;

/** RCA 纠正措施执行字段自动保存入参，只承载当前登录人可写的本人措施字段。 */
@Data
public class SfRcaMeasureExecutionAutosaveRequest
{
    /** 前端打开编辑器时看到的 RCA 阶段，用于发现流程节点已被他人流转。 */
    private Integer stage;

    private List<Row> measures;

    @Data
    public static class Row
    {
        private String rowId;

        private String content;

        private String planCompleteDate;

        private Integer status;
    }
}
