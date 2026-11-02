package com.liangyu.system.domain.dto;

import com.alibaba.fastjson2.JSONArray;
import lombok.Data;

/** RCA 原因分析自动保存入参，承载当前登录人可写的意见、共享原因及附件快照。 */
@Data
public class SfRcaAnalysisAutosaveRequest
{
    /** 前端打开编辑器时看到的 RCA 阶段，用于发现流程节点已被他人流转。 */
    private Integer stage;

    /** 打开抽屉时的邀请批次，必须与当前有效邀请一致，不能使用旧批次恢复被撤回的填写。 */
    private Long invitationVersion;

    private String professionalOpinion;

    /** 本人的附件；缺省保留，显式空数组清空。 */
    private JSONArray attachments;

    /** 共享根本原因附件及打开时原值，用于防止覆盖他人刚提交的列表。 */
    private JSONArray rootCauseAttachments;
    private JSONArray originalRootCauseAttachments;

    private String directCause;

    private String rootCause;

    /** 共享原因原值；旧客户端缺失时不允许覆盖已有不同原因。 */
    private String originalDirectCause;
    private String originalRootCause;
}
