package com.liangyu.system.domain;

import com.alibaba.fastjson2.JSONArray;
import com.liangyu.common.core.domain.BaseEntity;
import java.util.List;
import lombok.Data;
import lombok.EqualsAndHashCode;

/** 质量监装放行业务实体，承载质量放行主流程和可选监装放行子流程。 */
@Data
@EqualsAndHashCode(callSuper = true)
public class SfQualityMonitorRelease extends BaseEntity
{
    private static final long serialVersionUID = 1L;

    private Long releaseId;

    private String releaseNo;

    private String projectName;

    private String contractNo;

    private String purchasePackageNo;

    private String boxNo;

    private String supplier;

    private String manufacturer;

    private String initiator;

    private String releaseConclusion;

    /** 是否开启监装放行，0 否、1 是。 */
    private Integer enableMonitor;

    /** 监装子流程状态，0 未开启、1 办理中、2 已关闭。 */
    private Integer monitorStatus;

    /** 业务状态使用 QualityMonitorReleaseStatus 数值编码。 */
    private Integer status;

    /** 列表和导出使用的业务节点状态文案，不落业务表。 */
    private String statusLabel;

    /** 当前业务阶段使用 QualityMonitorReleaseStage 数值编码。 */
    private Integer stage;

    /** 通用流程实例 ID，流程启动后禁止按草稿口径删除业务单。 */
    private Long workflowInstanceId;

    /** 首次发起绑定的监造协议台账稳定ID，历史实例不回填。 */
    private Long supervisionAgreementId;
    /** 新规则实例发起后工号只读，服务端也校验。 */
    private Boolean jobNoLocked;
    /** 无有效原负责人时的业务提示，不落库。 */
    private String workflowBlockReason;

    private String currentNodeCode;

    private String currentNodeName;

    /** 当前流程节点类型编码，仅用于前端按填报/审批/结束渲染按钮。 */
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

    /** 当前用户为第4或第8填报节点办理人时可关联和移除本节点附件。 */
    private Boolean canUploadNodeAttachment;

    /** 当前用户是否为流程管理员且可终止运行中的流程。 */
    private Boolean canTerminate;

    /** 当前节点是否允许退回，仅用于按钮展示；服务端退回仍独立校验。 */
    private Boolean canReject;

    /** 当前用户是否可从上一已办理节点撤回流程。 */
    private Boolean canWithdraw;

    /** 当前节点提交至下一节点的按钮文案，来源于流程配置快照。 */
    private String submitButtonText;

    /** 当前业务单使用的流程节点快照，仅用于前端统一展示节点名称。 */
    private JSONArray workflowNodes;

    /** 仅用于本次流程动作，不落业务表。 */
    private String workflowOpinion;

    /** 提交预览选择的下一节点补充办理人，不落业务表。 */
    private List<Long> additionalTargetAssigneeIds;

    /** 回退动作选择的目标节点编码，仅用于本次流程动作。 */
    private String rollbackTargetNodeCode;

    /** 各节点表单内容，业务服务按阶段校验。 */
    private String formJson;

    /** 物流发起阶段的放行附件 JSON，可保存多个附件。 */
    private String attachmentJson;

    private String delFlag;

    private String filter;

    /** 列表按稳定流程节点编码筛选，不落业务表。 */
    private String nodeStatus;

    /** 批量导出或批量查询的放行单 ID 集合，不落业务表。 */
    private Long[] releaseIds;
}
