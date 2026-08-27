package com.liangyu.system.domain.dto;

import lombok.Data;

/** RCA 组织原因分析字段自动保存入参，只承载当前登录人可写的轻量文本内容。 */
@Data
public class SfRcaAnalysisAutosaveRequest
{
    /** 前端打开编辑器时看到的 RCA 阶段，用于发现流程节点已被他人流转。 */
    private Integer stage;

    private String professionalOpinion;

    private String directCause;

    private String rootCause;
}
