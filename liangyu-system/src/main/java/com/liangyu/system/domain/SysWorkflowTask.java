package com.liangyu.system.domain;

import com.liangyu.common.core.domain.BaseEntity;
import java.util.Date;
import lombok.Data;
import lombok.EqualsAndHashCode;

@Data
@EqualsAndHashCode(callSuper = true)
public class SysWorkflowTask extends BaseEntity
{
    private static final long serialVersionUID = 1L;

    private Long taskId;
    private Long instanceId;
    private Integer recordType;
    private Integer nodeRound;
    private Integer nodeIndex;
    private String nodeCode;
    private String nodeName;
    private Integer signMode;
    private Long assigneeUserId;
    private String assigneeUserName;
    private Long assigneeRoleId;
    private String assigneeRoleName;
    private Integer taskStatus;
    private String actionCode;
    private String opinion;
    private String toNodeCode;
    private String toNodeName;
    private Date operateTime;
    private String delFlag;
}

