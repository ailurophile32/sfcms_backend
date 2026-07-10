package com.liangyu.system.domain;

import com.liangyu.common.core.domain.BaseEntity;
import lombok.Data;
import lombok.EqualsAndHashCode;

@Data
@EqualsAndHashCode(callSuper = true)
public class SysWorkflowInstance extends BaseEntity
{
    private static final long serialVersionUID = 1L;

    private Long instanceId;

    private Long configId;

    private String flowCode;

    private String flowName;

    private Long formType;

    private Integer formKey;

    private String formTypeName;

    private String version;

    private String businessId;

    private String businessNo;

    private Integer currentNodeIndex;

    private String currentNodeCode;

    private Integer currentNodeRound;

    private String currentNodeName;

    private Integer currentNodeType;

    private String currentNodeRole;

    private String currentAssignee;

    private String currentAssigneeName;

    private String currentAction;

    private Integer instanceStatus;

    private Integer historyComplete;

    private String configSnapshot;

    private String delFlag;

    private String filter;
}
