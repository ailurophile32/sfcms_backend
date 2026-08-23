package com.liangyu.system.domain;

import com.liangyu.common.core.domain.BaseEntity;
import lombok.Data;
import lombok.EqualsAndHashCode;

/** 业务单对应的流程运行实例，保存当前节点状态和发布配置快照。 */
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

    private Long businessId;

    private String businessNo;

    private Integer currentNodeIndex;

    private String currentNodeCode;

    /** 节点每次进入均递增，用于区分退回后重新办理。 */
    private Integer currentNodeRound;

    private String currentNodeName;

    private Integer currentNodeType;

    private String currentNodeRole;

    private String currentAssignee;

    private String currentAssigneeName;

    private String currentAction;

    /** 实例状态使用 WorkflowInstanceStatus 数值编码。 */
    private Integer instanceStatus;

    /** 启动时冻结的流程运行配置，不再读取实时配置表。 */
    private String configSnapshot;

    /** 当前有效回退上下文；仅用于回退后重新提交的流向和历史办理人解析。 */
    private String rollbackContextJson;

    private String delFlag;

    private String filter;
}
