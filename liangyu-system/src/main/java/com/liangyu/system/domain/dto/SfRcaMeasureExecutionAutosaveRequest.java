package com.liangyu.system.domain.dto;

import com.alibaba.fastjson2.JSONArray;
import java.util.List;
import lombok.Data;

/** RCA 纠正措施执行字段自动保存入参，只承载当前登录人可写的本人措施字段。 */
@Data
public class SfRcaMeasureExecutionAutosaveRequest
{
    /** 前端打开编辑器时看到的 RCA 阶段，用于发现流程节点已被他人流转。 */
    private Integer stage;

    /** 打开抽屉时的邀请批次，必须与当前有效邀请一致，不能使用旧批次恢复被撤回的填写。 */
    private Long invitationVersion;

    private List<Row> measures;

    @Data
    public static class Row
    {
        private String rowId;

        private String content;

        private String planCompleteDate;

        /** 完成依据文字，最多 500 字；状态由后端按依据自动派生。 */
        private String completionEvidence;

        /** 已上传成功的依据附件，沿用公共附件元数据。 */
        private JSONArray completionAttachments;
    }
}
