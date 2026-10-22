package com.liangyu.system.domain.dto;

import lombok.Data;

/** RCA 节点 2 协填抽屉保存入参，只承载当前登录分析人员被授权填写的字段。 */
@Data
public class SfRcaAnalysisFillSaveRequest
{
    /** 前端打开编辑器时看到的 RCA 阶段，用于发现流程节点已被他人流转。 */
    private Integer stage;

    /** 当前分析人员本人的专业意见。 */
    private String professionalOpinion;

    /** 所有分析人员均可填写的共享直接原因。 */
    private String directCause;

    /** 所有分析人员均可填写的共享根本原因。 */
    private String rootCause;

    /** 打开填写界面时的原因快照，持锁比较以防止覆盖其他人员刚提交的原因。 */
    private String originalDirectCause;
    private String originalRootCause;
}
