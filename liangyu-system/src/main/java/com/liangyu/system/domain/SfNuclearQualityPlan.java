package com.liangyu.system.domain;

import com.liangyu.common.core.domain.BaseEntity;
import lombok.Data;
import lombok.EqualsAndHashCode;
import java.util.List;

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

    private Integer status;

    private Integer stage;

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

    private String formJson;

    private String attachmentJson;

    private String delFlag;

    private String filter;
}
