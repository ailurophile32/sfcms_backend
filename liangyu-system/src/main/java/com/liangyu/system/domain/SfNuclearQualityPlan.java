package com.liangyu.system.domain;

import com.liangyu.common.core.domain.BaseEntity;
import com.alibaba.fastjson2.JSONArray;
import com.liangyu.system.enums.NuclearQualityPlanStatus;
import lombok.Data;
import lombok.EqualsAndHashCode;
import lombok.AllArgsConstructor;
import jakarta.validation.constraints.Size;
import java.util.List;

/** 核电质量计划业务实体，流程字段用于关联通用工作流并展示当前办理状态。 */
@Data
@EqualsAndHashCode(callSuper = true)
public class SfNuclearQualityPlan extends BaseEntity
{
    private static final long serialVersionUID = 1L;

    private Long planId;

    /** 数据范围：0厂内、1供方，仅由业务入口设置。 */
    private Integer planScope;

    private Integer templateType;

    /** 本次中核人员导入补丁，仅写入入口接收；身份由服务端重匹配，不作为数据库列或详情字段。 */
    @com.fasterxml.jackson.annotation.JsonProperty(access = com.fasterxml.jackson.annotation.JsonProperty.Access.WRITE_ONLY)
    private com.alibaba.fastjson2.JSONObject signatureImport;

    /** 独立维护的见证点模板产品类型，不与监造协议建立持久关联。 */
    @Size(max = 100, message = "产品类型长度不能超过100个字符")
    private String productType;

    private String projectName;

    private String planTitle;

    private String planNo;

    private String subject;

    private String revision;

    /** 升版系列及相邻版本，仅由升版事务维护。 */
    private Long versionRootId;
    private Long previousPlanId;
    private Long nextPlanId;

    public boolean getHistorical() { return nextPlanId != null; }
    public boolean getHasHistory() { return previousPlanId != null || nextPlanId != null; }
    /** 仅已完成的系列最新版可升版；同时供厂内见证计划校验新引用来源。 */
    public boolean getCanUpgrade()
    {
        return planId != null && !getHistorical()
                && Integer.valueOf(NuclearQualityPlanStatus.COMPLETED.getCode()).equals(status);
    }

    /** 业务状态使用 NuclearQualityPlanStatus 数值编码。 */
    private Integer status;

    /** 完成来源：0常规，1手动完成；仅由服务端维护。 */
    private Integer completionMode;
    private Long manualCompletedBy;
    private String manualCompletedName;
    @com.fasterxml.jackson.annotation.JsonFormat(pattern = "yyyy-MM-dd HH:mm:ss", timezone = "GMT+8")
    private java.util.Date manualCompletedAt;

    public boolean isManuallyCompleted() { return Integer.valueOf(1).equals(completionMode); }

    /** 仅表示记录资格，接口和按钮另行校验独立权限及数据访问权。 */
    public boolean getCanManualComplete()
    {
        return planId != null && !Integer.valueOf(1).equals(planScope) && !getHistorical()
                && Integer.valueOf(0).equals(status) && Integer.valueOf(1).equals(stage)
                && workflowInstanceId == null && !isManuallyCompleted();
    }

    public String getManualCompleteDisabledReason()
    {
        return getCanManualComplete() ? "" : planId == null ? "请先暂存" : "仅从未提交的节点1草稿可以手动完成";
    }

    /** SQL 根据当前节点及流程是否已发起派生，同时作为独立筛选参数，不落业务表。 */
    private Integer displayStatus;

    public String getDisplayStatusLabel()
    {
        if (Integer.valueOf(1).equals(planScope)) return "已入库";
        if (isManuallyCompleted() && Integer.valueOf(3).equals(status)) return "手动完成";
        if (displayStatus != null)
        {
            return com.liangyu.system.enums.NuclearQualityPlanDisplayStatus.fromCode(displayStatus).getLabel();
        }
        return status == null ? "" : com.liangyu.system.enums.NuclearQualityPlanStatus.fromCode(status).getLabel();
    }

    /** 当前业务阶段使用 NuclearQualityPlanStage 数值编码。 */
    private Integer stage;

    /** 通用流程实例ID，流程启动后禁止删除业务单。 */
    private Long workflowInstanceId;

    private String currentNodeCode;

    private String currentNodeName;

    /** 当前流程节点类型编码，仅用于前端按填报/审批/结束渲染按钮。 */
    private Integer currentNodeType;

    /** 仅用于展示办理入口，实际可执行动作由工作流运行权限接口判定。 */
    public String getWorkflowEntryLabel()
    {
        if (isManuallyCompleted()) return null;
        return com.liangyu.system.enums.WorkflowNodeType.entryLabel(currentNodeType, workflowInstanceId);
    }

    private List<Long> currentAssigneeIds;

    private String currentAssigneeName;

    /** 创建账号对应的用户昵称，仅用于列表展示和导出，不落业务表。 */
    private String createByName;

    private Integer signMode;

    private Integer completedAssigneeCount;

    private Integer totalAssigneeCount;

    private Boolean canOperate;

    /** 当前审批节点办理人可编辑前置正文和附件，仅由服务端计算，不落库。 */
    private Boolean canEditBody;

    /** 业务可编辑性不包含用户授权；供方入库终态仍允许维护最新版。 */
    public boolean getCanDirectEdit()
    {
        return Integer.valueOf(1).equals(planScope) && planId != null && !getHistorical()
                && workflowInstanceId == null
                && Integer.valueOf(NuclearQualityPlanStatus.COMPLETED.getCode()).equals(status);
    }

    /** 详情按当前有效供方引用派生；保存时必须重新查询，不信任请求回传值。 */
    private Boolean sourceDefinitionLocked;
    private String sourceDefinitionLockedReason;

    /** 当前用户是否为流程管理员且可终止运行中的流程。 */
    private Boolean canTerminate;

    /** 当前节点是否允许退回，仅用于按钮展示；服务端退回仍独立校验。 */
    private Boolean canReject;

    /** Whether the current user may withdraw the workflow from the previous handled node. */
    private Boolean canWithdraw;

    /** 当前节点提交至下一节点的按钮文案，来源于流程配置快照。 */
    private String submitButtonText;

    /** 当前业务单使用的流程节点快照，仅用于前端统一展示节点名称。 */
    private JSONArray workflowNodes;

    /** 仅用于本次流程动作，不落业务表。 */
    private String workflowOpinion;

    /** Additional next-node assignees selected from submit preview; not persisted to business table. */
    private List<Long> additionalTargetAssigneeIds;

    /** 回退动作选择的目标节点编码，仅用于本次流程动作。 */
    private String rollbackTargetNodeCode;

    /** 不同模板的业务表单内容，流程只控制其分阶段编辑和校验。 */
    private String formJson;

    private String attachmentJson;

    private String delFlag;

    private String filter;

    /** 批量导出或批量查询的计划ID集合，不落业务表。 */
    private Long[] planIds;

    /** 中核计划是否存在未删除变更单；广核计划保持 null。 */
    private Integer hasChange;

    /** 当前计划关联的未删除中核变更单，按变更单ID倒序。 */
    private List<RelatedChange> relatedChanges = List.of();

    /** 返回后端统一的是/否展示文案，广核计划固定为短横线。 */
    public String getHasChangeLabel()
    {
        if (!Integer.valueOf(com.liangyu.system.enums.NuclearTemplateType.CNNC.getCode()).equals(templateType))
        {
            return "-";
        }
        return Integer.valueOf(1).equals(hasChange) ? "是" : "否";
    }

    /** 返回全部有效关联变更单编号，供列表搜索结果和当前视图导出复用。 */
    public String getRelatedChangeNo()
    {
        if (relatedChanges == null || relatedChanges.isEmpty())
        {
            return "-";
        }
        return relatedChanges.stream().map(RelatedChange::getChangeNo)
                .filter(value -> value != null && !value.isBlank())
                .collect(java.util.stream.Collectors.joining("、"));
    }

    /** 核电计划列表跳转中核变更单详情所需的轻量关联对象。 */
    @Data
    @AllArgsConstructor
    public static class RelatedChange
    {
        private Long changeId;
        private String changeNo;
    }
}
