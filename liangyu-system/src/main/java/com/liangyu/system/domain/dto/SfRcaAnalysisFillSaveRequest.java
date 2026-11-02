package com.liangyu.system.domain.dto;

import com.alibaba.fastjson2.JSONArray;
import lombok.Data;

/** RCA 节点 2 协填抽屉保存入参，只承载当前登录分析人员被授权填写的字段。 */
@Data
public class SfRcaAnalysisFillSaveRequest
{
    /** 前端打开编辑器时看到的 RCA 阶段，用于发现流程节点已被他人流转。 */
    private Integer stage;

    /** 打开抽屉时的邀请批次，必须与当前有效邀请一致，不能使用旧批次恢复被撤回的填写。 */
    private Long invitationVersion;

    /** 当前分析人员本人的专业意见。 */
    private String professionalOpinion;

    /** 本人的附件；缺省保留，显式空数组清空。 */
    private JSONArray attachments;

    /** 共享根本原因附件及打开时原值，用于防止覆盖他人刚提交的列表。 */
    private JSONArray rootCauseAttachments;
    private JSONArray originalRootCauseAttachments;

    /** 所有分析人员均可填写的共享直接原因。 */
    private String directCause;

    /** 所有分析人员均可填写的共享根本原因。 */
    private String rootCause;

    /** 打开填写界面时的原因快照，持锁比较以防止覆盖其他人员刚提交的原因。 */
    private String originalDirectCause;
    private String originalRootCause;
}
