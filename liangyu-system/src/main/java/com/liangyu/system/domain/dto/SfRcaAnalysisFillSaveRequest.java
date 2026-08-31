package com.liangyu.system.domain.dto;

import lombok.Data;

/** RCA 节点 2 协填抽屉保存入参，只承载当前登录分析人员被授权填写的字段。 */
@Data
public class SfRcaAnalysisFillSaveRequest
{
    /** 前端打开编辑器时看到的 RCA 阶段，用于发现流程节点已被他人流转。 */
    private Integer stage;

    /** 普通分析员和主分析员均需填写的专业意见。 */
    private String professionalOpinion;

    /** 主分析员可填写的共享直接原因，普通分析员提交时会被服务端忽略。 */
    private String directCause;

    /** 主分析员可填写的共享根本原因，普通分析员提交时会被服务端忽略。 */
    private String rootCause;
}
