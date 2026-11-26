package com.liangyu.system.domain;

import com.alibaba.fastjson2.JSONArray;
import com.fasterxml.jackson.annotation.JsonFormat;
import com.liangyu.common.config.serializer.FlexibleDateDeserializer;
import com.liangyu.common.core.domain.BaseEntity;
import com.liangyu.system.enums.SfRcaStage;
import com.liangyu.system.enums.SfRcaStatus;
import java.util.Date;
import java.util.List;
import lombok.Data;
import lombok.EqualsAndHashCode;
import tools.jackson.databind.annotation.JsonDeserialize;

/** RCA 报告主实体；分阶段表格保存在 formJson，关联用户和字典均以稳定 ID 为权限事实。 */
@Data
@EqualsAndHashCode(callSuper = true)
public class SfRcaReport extends BaseEntity
{
    private static final long serialVersionUID = 1L;
    private Long reportId;
    private String reportNo;
    private Long sourcePlanId;
    private String projectName;
    private String jobNo;
    private String componentName;
    private String productType;
    private Integer issueCategory;
    private Integer issueLevel;
    private Long workContactId;
    private String workContactNo;
    private Long compilerUserId;
    private String compilerUserName;
    @JsonFormat(pattern = "yyyy-MM-dd", timezone = "GMT+8")
    @JsonDeserialize(using = FlexibleDateDeserializer.class)
    private Date compileDate;
    private String problemDescription;
    private Long processDictId;
    private String processName;
    private Long witnessPointDictId;
    private String witnessPointName;
    private Integer status;
    private Integer stage;

    /** 终止态优先展示业务结果；原阶段继续保留用于进度和流程历史。 */
    public String getStageLabel()
    {
        if (Integer.valueOf(SfRcaStatus.TERMINATED.getCode()).equals(status))
        {
            return SfRcaStatus.TERMINATED.getLabel();
        }
        // 已发起流程沿用实例冻结的当前节点名，新名称只来自新实例配置。
        if (workflowInstanceId != null && Integer.valueOf(SfRcaStage.DUTY_MEASURE.getCode()).equals(stage)
                && currentNodeName != null && !currentNodeName.isBlank()) return currentNodeName;
        return stage == null ? "" : SfRcaStage.fromCode(stage).getLabel();
    }

    private Long workflowInstanceId;
    private String formJson;
    private String attachmentJson;
    private String delFlag;

    private String currentNodeCode;
    private String currentNodeName;
    private Integer currentNodeType;

    /** 仅用于展示办理入口，协填身份与流程提交权限仍由详情接口分别判定。 */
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
    private Boolean canWithdraw;
    private Boolean canInviteAnalysis;
    private Boolean canWithdrawAnalysisInvitation;
    private Boolean canInviteExecutors;
    private Boolean measureExecutor;
    private Integer pendingExecutorCount;
    private Boolean canEditProblem;
    private Boolean canEditAnalysisRoster;
    private Boolean canEditAnalysisResponse;
    private Boolean canEditAnalysisCause;
    private Boolean analysisInvited;
    /** 当前制定方案节点真实办理人的方案编辑权限，不落库。 */
    private Boolean canEditMeasurePlan;
    private Boolean canEditMeasureAssignments;
    private Boolean canEditMeasureExecution;
    private Boolean canInviteMeasures;
    private Boolean canWithdrawMeasureInvitation;
    private Boolean measureInvited;
    private Boolean canEditCloseVerify;
    private String submitButtonText;
    private JSONArray workflowNodes;
    private Integer progress;

    /** 以下字段只承载本次查询或流程动作，不落业务表。 */
    private String workflowOpinion;
    /** 当前节点业务内容摘要，详情下发并在协调人写入前持锁比较，不落数据库列。 */
    private String nodeEditVersion;
    /** 当前编辑器读取的共享原因原值，用于并发修改校验，不落业务表。 */
    private String originalDirectCause;
    private String originalRootCause;
    /** 当前编辑器读取的共享附件快照，不落数据库列。 */
    private JSONArray originalRootCauseAttachments;
    private List<Long> additionalTargetAssigneeIds;
    private List<Long> executorUserIds;
    private String rollbackTargetNodeCode;
    private Long[] reportIds;
    private String filter;
    private String equipmentKeyword;
    private String compilerKeyword;
    private Date beginCompileDate;
    private Date endCompileDate;
}
