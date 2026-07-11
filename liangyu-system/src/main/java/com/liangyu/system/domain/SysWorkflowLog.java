package com.liangyu.system.domain;

import com.liangyu.common.core.domain.BaseEntity;
import java.util.Date;
import lombok.Data;
import lombok.EqualsAndHashCode;

/** 流程流转的只追加审计记录，保存流程、节点和处理人的历史快照。 */
@Data
@EqualsAndHashCode(callSuper = true)
public class SysWorkflowLog extends BaseEntity
{
    private static final long serialVersionUID = 1L;

    private Long logId;
    private Long instanceId;
    private Long taskId;
    private Long configId;
    private String flowCode;
    private String flowName;
    private String flowVersion;
    private Integer formKey;
    private String businessId;
    private String businessNo;
    private Integer nodeRound;
    private Integer nodeIndex;
    private String nodeCode;
    private String nodeName;
    private Integer nodeType;
    private String toNodeCode;
    private String toNodeName;
    private Integer operatorType;
    private Long operatorUserId;
    private String operatorUserName;
    private Long operatorRoleId;
    private String operatorRoleName;
    /** 事件类型使用 WorkflowLogEventType 数值编码。 */
    private Integer eventType;
    /** 处理结果使用 WorkflowLogResultType 数值编码。 */
    private Integer resultType;
    private String processContent;
    private String opinion;
    /** 业务模块可选扩展，不保存整份业务表单快照。 */
    private String detailJson;
    /** 0 为实时日志，1 为旧任务迁移生成的基线日志。 */
    private Integer recordType;
    private Date operateTime;
    private String delFlag;
}
