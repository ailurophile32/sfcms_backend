package com.liangyu.system.domain;

import com.alibaba.fastjson2.JSONArray;
import com.liangyu.common.core.domain.BaseEntity;
import java.util.List;
import lombok.Data;
import lombok.EqualsAndHashCode;

/** 中核质量计划变更单实体，保存源质量计划快照并关联通用流程实例。 */
@Data
@EqualsAndHashCode(callSuper = true)
public class SfCnncQualityPlanChange extends BaseEntity
{
    private static final long serialVersionUID = 1L;

    private Long changeId;
    private Long sourcePlanId;
    private String changeNo;
    private String qualityPlanName;
    private String qualityPlanNo;
    private String version;
    private String supplierName;
    private String qaGrade;
    private String specGrade;
    private String contractNo;
    private String equipmentName;
    private String partName;
    private String reasonDesc;
    private String categoryProcess;
    private String categoryStandard;
    private String categoryControlPoint;
    private String signJson;

    /** 业务状态使用 CnncQualityPlanChangeStatus 数值编码。 */
    private Integer status;

    /** 当前办理阶段使用 CnncQualityPlanChangeStage 数值编码。 */
    private Integer stage;

    /** 通用流程实例ID，流程启动后禁止普通删除业务单。 */
    private Long workflowInstanceId;

    private String currentNodeCode;
    private String currentNodeName;
    private Integer currentNodeType;

    /** 仅用于展示办理入口，实际可执行动作由工作流运行权限接口判定。 */
    public String getWorkflowEntryLabel()
    {
        return com.liangyu.system.enums.WorkflowNodeType.entryLabel(currentNodeType, workflowInstanceId);
    }
    private List<Long> currentAssigneeIds;
    private String currentAssigneeName;
    private Integer signMode;
    private Integer completedAssigneeCount;
    private Integer totalAssigneeCount;
    private Boolean canOperate;
    private Boolean canTerminate;
    private Boolean canReject;
    /** Whether the current user may withdraw the workflow from the previous handled node. */
    private Boolean canWithdraw;
    private String submitButtonText;

    /** 当前业务单使用的流程节点快照，仅用于前端统一展示节点名称。 */
    private JSONArray workflowNodes;

    /** 仅用于本次流程动作，不落业务表。 */
    private String workflowOpinion;

    /** Additional next-node assignees selected from submit preview; not persisted to business table. */
    private List<Long> additionalTargetAssigneeIds;

    /** 回退动作选择的目标节点编码，仅用于本次流程动作。 */
    private String rollbackTargetNodeCode;

    private String formJson;
    private String attachmentJson;
    private String delFlag;
    private String filter;

    /** Batch export selection filter, not persisted. */
    private String changeIds;
}
