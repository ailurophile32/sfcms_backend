package com.liangyu.system.domain;

import com.liangyu.system.enums.BusinessYesNo;

import com.alibaba.fastjson2.JSONArray;
import com.alibaba.fastjson2.JSONObject;
import com.fasterxml.jackson.annotation.JsonFormat;
import com.liangyu.common.annotation.Excel;
import com.liangyu.common.config.serializer.FlexibleDateDeserializer;
import com.liangyu.common.core.domain.BaseEntity;
import java.util.Date;
import java.util.List;
import lombok.Data;
import lombok.EqualsAndHashCode;
import tools.jackson.databind.annotation.JsonDeserialize;

@Data
@EqualsAndHashCode(callSuper = true)
public class SfWitnessNotice extends BaseEntity
{
    private static final long serialVersionUID = 1L;

    private Long noticeId;

    /** 业务重发版本链；独立于保存时递增的 version。 */
    private Long revisionRootId;
    private Long previousNoticeId;
    private Integer revisionNo;
    /** 历史版本只读，不能经批次入口重新办理。 */
    private Boolean historicalVersion;

    public boolean getCanReissue()
    {
        return Integer.valueOf(com.liangyu.system.enums.SfWitnessNoticeStatus.UNQUALIFIED.getCode()).equals(status)
                && !Boolean.TRUE.equals(historicalVersion);
    }

    /** 服务端生成的固定批次标识；历史非批量数据为空。 */
    private String batchId;

    /** 整批表单明细，按节点接受成员身份、版本及逐单见证点/工序或执行情况/结论。 */
    private List<SfWitnessNotice> batchItems;
    /** 整批动作交集及阻断原因，由后端运行时计算，不落库。 */
    private com.alibaba.fastjson2.JSONObject batchRuntimeActions;
    private String batchBlockedReason;
    /** 未落库重发草稿的首节点动作，按当前用户运行时计算，不落库。 */
    private com.alibaba.fastjson2.JSONObject reissueRuntimeActions;
    /** 未落库批次是否为整批再开，服务端逐个校验来源终态。 */
    private Boolean batchReopen;
    private com.liangyu.system.domain.dto.SysWorkflowTransferRequest batchTransfer;
    private com.liangyu.system.domain.dto.SysWorkflowCommunicateRequest batchCommunication;

    /** 批次标记由关联事实派生，不允许客户端单独设置。 */
    public Integer getIsBatch() { return batchId == null ? BusinessYesNo.NO.getCode() : BusinessYesNo.YES.getCode(); }
    private Long internalPlanId;

    /** 供方见证计划来源ID；与 internalPlanId 互斥。 */
    private Long supplierPlanId;

    /** 创建通知时的供方计划内容版本快照，用于审计及迟到回调保护。 */
    private Integer supplierPlanVersion;
    private Long workflowInstanceId;

    /** 响应中的实际实例类型；旧供方实例仍为4，新供方实例为8。 */
    private Integer workflowFormKey;
    private String activeKey;

    @Excel(name = "通知单编号")
    private String noticeNo;

    /** 来源厂内见证计划实时展示文本，不落库。 */
    private String sourcePlanText;

    @Excel(name = "大分类")
    private String categoryTypeLabel;
    private Integer categoryType;

    @Excel(name = "产品类型")
    private String productTypeLabel;
    private Integer productType;

    /** 来源计划实际产品类型快照，仅用于知识库精确匹配，不改变通知常规/核电分类。 */
    private String sourceProductType;

    @Excel(name = "项目工号", importAliases = {"工号"})
    private String jobNo;

    @Excel(name = "项目名称", importAliases = {"项目"})
    private String projectName;

    private Integer planBasis;

    @Excel(name = "部件名称", importAliases = {"见证部件"})
    private String componentName;

    @Excel(name = "供方名称")
    private String supplierName;

    @Excel(name = "工序名称", importAliases = {"工序"})
    private String planProcess;

    @Excel(name = "见证点")
    private String witnessPoint;

    @JsonFormat(pattern = "yyyy-MM-dd", timezone = "GMT+8")
    @JsonDeserialize(using = FlexibleDateDeserializer.class)
    private Date plannedWitnessDate;

    /** 节点1见证日期范围开始日期；实际执行日期独立保存在 executionJson。 */
    @Excel(name = "见证日期", dateFormat = "yyyy-MM-dd")
    @JsonFormat(pattern = "yyyy-MM-dd", timezone = "GMT+8")
    @JsonDeserialize(using = FlexibleDateDeserializer.class)
    private Date witnessDate;

    /** 提前通知天数 */
    private Integer noticeDays;

    /** 提前通知日期 */
    @JsonFormat(pattern = "yyyy-MM-dd", timezone = "GMT+8")
    @JsonDeserialize(using = FlexibleDateDeserializer.class)
    private Date noticeDate;

    private String workArea;
    private String serialNo;
    private Integer isAb;
    private Integer matchOffset;

    @Excel(name = "客户见证")
    private String customerWitnessLabel;
    private Integer customerWitness;

    @Excel(name = "是否核电")
    private String isNuclearLabel;
    /** 兼容字段，业务值只由 productType 派生；作为列表入参时仍表示核电筛选。 */
    private Integer isNuclear;

    /** 兼容字段，业务值只由 categoryType 派生，不作为来源计划身份。 */
    private Integer supplierWitness;
    private String supplierContact;
    private String supplierPhone;
    private String customerAttendJson;
    /** 本次明确编辑的项目经理意见补丁；缺省时保留数据库最新值，不落独立列。 */
    private JSONObject projectManagerSupplement;
    /** 补充分区权限独立于 canOperate，不授予任何流程动作。 */
    private Boolean canEditProjectManagerSupplement;
    /** 第二节点项目经理邀请及抽屉权限，由后端计算，不落库。 */
    private JSONObject projectManagerInvitation;
    private String internalAttendJson;

    @JsonFormat(pattern = "yyyy-MM-dd", timezone = "GMT+8")
    @JsonDeserialize(using = FlexibleDateDeserializer.class)
    private Date customerAttendDate;

    private String executionJson;
    private Integer witnessResult;
    /** 厂内审核关闭见证状态：1一次通过、2非一次通过；执行结论仍使用 witnessResult。 */
    private Integer witnessStatus;
    private String witnessStatusLabel;
    /** 厂内审核关闭越点标记：0否、1是，默认否。 */
    private Integer isOverPoint;
    private String isOverPointLabel;
    private String auditJson;
    private Integer auditResult;
    private String formJson;
    private String attachmentJson;

    @Excel(name = "当前阶段")
    private String stageLabel;
    private Integer stage;

    @Excel(name = "进度")
    private Integer progress;

    @Excel(name = "状态")
    private String statusLabel;
    private Integer status;

    private Integer version;
    private String delFlag;
    private String filter;
    private String noticeIds;
    /** 创建时间区间筛选，仅用于列表与导出查询、不落库；结束日期在 SQL 中按整天包含。 */
    private Date beginCreateTime;
    private Date endCreateTime;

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
    /** 创建人展示名，仅用于响应展示；createBy 仍保存登录名。 */
    private String createByName;
    private Integer signMode;
    private Integer completedAssigneeCount;
    private Integer totalAssigneeCount;
    private Boolean canOperate;
    private Boolean canTerminate;
    private Boolean canReject;
    /** Whether the current user may withdraw the workflow from the previous handled node. */
    private Boolean canWithdraw;
    private String submitButtonText;
    private JSONArray workflowNodes;
    private String workflowOpinion;
    /** Additional next-node assignees selected from submit preview; not persisted to business table. */
    private List<Long> additionalTargetAssigneeIds;
    /** 回退动作选择的目标节点编码，仅用于本次流程动作。 */
    private String rollbackTargetNodeCode;
    /** 按项目工号匹配的监造协议台账监理人及联系方式，仅供客户出席节点展示和预填，不持久化。 */
    private JSONObject ledgerSupervisor;
    /** 从厂内见证计划待办进入时返回给前端的幂等处理提示，不持久化到业务表。 */
    private String workflowTaskMessage;
}
