package com.liangyu.system.domain;

import com.liangyu.common.core.domain.BaseEntity;
import lombok.Data;
import lombok.EqualsAndHashCode;
import java.util.List;

/** 核电质量计划业务实体，流程字段用于关联通用工作流并展示当前办理状态。 */
@Data
@EqualsAndHashCode(callSuper = true)
public class SfNuclearQualityPlan extends BaseEntity
{
    private static final long serialVersionUID = 1L;

    private Long planId;

    private Integer templateType;

    private String projectName;

    private String planTitle;

    private String planNo;

    private String subject;

    private String revision;

    /** 业务状态使用 NuclearQualityPlanStatus 数值编码。 */
    private Integer status;

    /** 当前业务阶段使用 NuclearQualityPlanStage 数值编码。 */
    private Integer stage;

    /** 通用流程实例ID，流程启动后禁止删除业务单。 */
    private Long workflowInstanceId;

    private String currentNodeCode;

    private String currentNodeName;

    private List<Long> currentAssigneeIds;

    private String currentAssigneeName;

    private Integer signMode;

    private Integer completedAssigneeCount;

    private Integer totalAssigneeCount;

    private Integer historyComplete;

    private Boolean canOperate;

    /** 仅用于本次流程动作，不落业务表。 */
    private String workflowOpinion;

    /** 不同模板的业务表单内容，流程只控制其分阶段编辑和校验。 */
    private String formJson;

    private String attachmentJson;

    private String delFlag;

    private String filter;
}
