package com.liangyu.system.domain.vo;

import lombok.Data;

/**
 * 电气通人工关联的工作联系单候选。
 *
 * 功能职责：向专员返回最小必要的候选辨识信息。
 * 输入：由联系单范围和项目工号筛选。
 * 输出：联系单编号、主题与流程当前状态。
 * 约束：只返回未删除联系单，不暴露候选单的表单正文和附件。
 */
@Data
public class SfWorkContactCandidate
{
    /** 工作联系单ID。 */
    private Long contactId;

    /** 工作联系单编号。 */
    private String contactNo;

    /** 联系单主题。 */
    private String subject;

    /** 由草稿和流程实例推导的当前状态。 */
    private String workflowStatus;
}
