package com.liangyu.system.domain.dto;

import java.util.List;
import lombok.Data;

/** RCA 节点 4 协填抽屉保存入参，只承载当前登录执行人的本人措施字段。 */
@Data
public class SfRcaMeasureFillSaveRequest
{
    /** 前端打开编辑器时看到的 RCA 阶段，用于发现流程节点已被他人流转。 */
    private Integer stage;

    /** 当前执行人名下所有本轮措施行，服务端按 rowId 和 executorUserId 双重校验。 */
    private List<Row> measures;

    /** 单条纠正措施执行字段，分派字段和其它执行人字段不可由该请求覆盖。 */
    @Data
    public static class Row
    {
        private String rowId;

        private String content;

        private String planCompleteDate;

        private Integer status;
    }
}
