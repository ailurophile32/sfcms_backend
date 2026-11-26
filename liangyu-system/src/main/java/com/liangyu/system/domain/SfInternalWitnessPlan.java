package com.liangyu.system.domain;

import com.liangyu.system.enums.BusinessYesNo;

import java.util.Date;
import java.util.List;
import java.util.Map;
import com.alibaba.fastjson2.JSONArray;
import com.fasterxml.jackson.annotation.JsonFormat;
import com.fasterxml.jackson.annotation.JsonIgnore;
import com.liangyu.common.annotation.Excel;
import com.liangyu.common.annotation.Excel.Type;
import com.liangyu.common.config.serializer.FlexibleDateDeserializer;
import com.liangyu.common.core.domain.BaseEntity;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.Data;
import lombok.EqualsAndHashCode;
import tools.jackson.databind.annotation.JsonDeserialize;

/**
 * 厂内见证计划对象 sf_internal_witness_plan。
 *
 * 功能职责：承载厂内见证计划列表、来源快照、通知关联状态、附件元数据和历史流程引用。
 * 输入：手工建点、核电质量计划选取、监造协议选取、历史生产调度计划来源、列表筛选和导出操作。
 * 输出：列表、详情和导出 Excel 行。
 * 约束：列表、排序和导出不实时 join 来源计划表；核电来源版本按来源 ID 批量补齐。
 */
@Data
@EqualsAndHashCode(callSuper = true)
public class SfInternalWitnessPlan extends BaseEntity
{
    private static final long serialVersionUID = 1L;

    /** 厂内见证计划ID */
    @Excel(name = "厂内见证计划ID", type = Type.IMPORT)
    private Long planId;

    /** 待重发用于列表整行提示，草稿保存期间仍保留。 */
    public boolean getRequiresReissue()
    {
        return Integer.valueOf(com.liangyu.system.enums.SfInternalWitnessPlanStatus.REISSUE_REQUIRED.getCode()).equals(planStatus);
    }


    /** 服务端生成的固定批次标识；历史非批量数据为空。 */
    private String batchId;

    /** 批次标记由关联事实派生，不允许客户端单独设置。 */
    public Integer getIsBatch() { return batchId == null ? BusinessYesNo.NO.getCode() : BusinessYesNo.YES.getCode(); }

    /** 来源类型（0核电计划 1历史调度计划 2手工建点 3监造协议） */
    private Integer sourceType;

    /** 来源计划ID */
    private Long sourcePlanId;

    /** 来源明细ID */
    private Long sourceDetailId;

    /** 来源候选行稳定标识；协议来源同时编码实际计划类别、计划、明细和模板。 */
    private String sourceRowKey;

    /** 核电创建预览行标识，区分目标工号、见证点及实际日期来源；仅用于预览和提交校验。 */
    private String candidateKey;

    /** 原引用核电质量计划的 revision；批量读取，非核电来源为空，不参与完整台账导出。 */
    private String nuclearPlanRevision;

    /** 来源核电质量计划名称，仅用于候选展示，不落库。 */
    private String planTitle;

    /** 核电/监造协议候选实际匹配的计划来源类型，仅用于候选计算。 */
    private Integer matchedPlanSourceType;

    /** 核电/监造协议候选实际匹配的计划来源名称，仅用于展示。 */
    private String matchedPlanSourceLabel;

    /** 候选实际匹配的计划开工日期，仅用于候选展示和部套件见证日期计算。 */
    @JsonFormat(pattern = "yyyy-MM-dd", timezone = "GMT+8")
    private Date planStartDate;

    /** 候选实际匹配的计划完工日期，仅用于候选展示和生产调度见证日期计算。 */
    @JsonFormat(pattern = "yyyy-MM-dd", timezone = "GMT+8")
    private Date planFinishDate;

    /** 匹配计划的日期基数：调度完工/部套件开工，仅供预览，不落库。 */
    @JsonFormat(pattern = "yyyy-MM-dd", timezone = "GMT+8")
    private Date matchedPlanBaseDate;

    /** 见证点模板ID */
    private Long templateId;

    /** 通用流程实例ID */
    private Long workflowInstanceId;

    /** 未删除数据唯一键，逻辑删除时置空。 */
    private String activeKey;

    /** 工号 */
    @Excel(name = "项目工号", importAliases = {"工号"})
    @NotBlank(message = "项目工号不能为空")
    @Size(max = 100, message = "项目工号长度不能超过100个字符")
    private String jobNo;

    /** 根据工号规则生成并持久化的 MW 容量；无法可靠识别时为空。 */
    private Integer capacityMw;

    /** 项目 */
    @Excel(name = "项目名称", importAliases = {"项目"})
    @NotBlank(message = "项目不能为空")
    @Size(max = 100, message = "项目长度不能超过100个字符")
    private String projectName;

    /** 产品类型快照。 */
    @Excel(name = "产品类型")
    @Size(max = 100, message = "产品类型长度不能超过100个字符")
    private String productType;

    /** 签订情况（取监造协议agreement_status） */
    @Excel(name = "计划依据类型", importAliases = {"计划依据"}, readConverterExp = "0=监造协议已签订,1=监造协议待签订,2=监造协议洽谈中,3=无监造,4=核电MQCP,5=项目MPP，由服务事业部负责,6=预投工号，事业部负责")
    private Integer planBasis;

    /** 部件名称 */
    @Excel(name = "部件名称")
    @Size(max = 100, message = "部件名称长度不能超过100个字符")
    private String componentName;

    /** 作业计划工序字典值。 */
    private String planProcessValue;

    /** 作业计划工序名称快照。 */
    @Excel(name = "工序名称", importAliases = {"工序"})
    @Size(max = 255, message = "作业计划工序名称长度不能超过255个字符")
    private String planProcessName;

    /** 见证点字典值。 */
    private String witnessPointValue;

    /** 见证点名称快照。 */
    @Excel(name = "见证点")
    @Size(max = 255, message = "见证点名称长度不能超过255个字符")
    private String witnessPointName;

    /** 见证类型；默认 W，手工可选 W/H/R，核电及监造协议来源允许保留组合值。 */
    @Size(max = 10, message = "见证类型长度不能超过10个字符")
    private String witnessPointType;

    /** 客户来源代码，如 B、C、II。 */
    private String sourcePointName;

    /** 核电质量计划候选控制点串，仅用于选取弹窗筛选和展示。 */
    private String sourcePointType;

    /** 核电质量计划候选作业依据文件编号，仅用于选取弹窗展示。 */
    private String basisFileNo;

    /** 核电质量计划候选版本，仅用于选取弹窗展示。 */
    private String version;

    /** 核电质量计划候选记录编号，仅用于选取弹窗展示。 */
    private String recordNo;

    /** 计划见证日期 */
    @Excel(name = "计划见证日期", dateFormat = "yyyy-MM-dd")
    @JsonFormat(pattern = "yyyy-MM-dd", timezone = "GMT+8")
    @JsonDeserialize(using = FlexibleDateDeserializer.class)
    private Date plannedWitnessDate;

    /** 提前通知天数 */
    @Excel(name = "提前通知天数")
    private Integer noticeDays;

    /** 提前通知日期 */
    @Excel(name = "提前通知日期", dateFormat = "yyyy-MM-dd")
    @JsonFormat(pattern = "yyyy-MM-dd", timezone = "GMT+8")
    @JsonDeserialize(using = FlexibleDateDeserializer.class)
    private Date noticeDate;

    /** 负责人用户ID */
    private Long ownerUserId;

    /** 负责人原始值：新协议为用户ID，历史协议可能为姓名。 */
    @Size(max = 64, message = "负责人长度不能超过64个字符")
    private String ownerName;

    /** 负责人展示值；用户ID按昵称翻译，历史姓名原样展示。 */
    @Excel(name = "负责人")
    private String ownerDisplayName;

    /** 计划状态 */
    private Integer planStatus;

    /** 计划状态展示文本，仅用于导出。 */
    @Excel(name = "计划状态")
    private String planStatusLabel;

    /** 是否AB类（0否 1是） */
    private Integer isAb;

    /** 是否AB展示文本，仅用于导出。 */
    @Excel(name = "是否AB")
    private String isAbLabel;

    /** 是否核电（0否 1是）；从监造协议选取带出协议值，从核电质量计划选取为是，任何来源都可手动修改。 */
    private Integer isNuclear;

    /** 是否核电展示文本，仅用于导出。 */
    @Excel(name = "是否核电")
    private String isNuclearLabel;

    /** 工区字典值。 */
    private String workAreaValue;

    /** 工区名称快照。 */
    @Excel(name = "工区")
    @Size(max = 100, message = "工区名称长度不能超过100个字符")
    private String workAreaName;

    /** 匹配修正天数 */
    @Excel(name = "匹配修正天数", importAliases = {"匹配修正"})
    private Integer matchOffset;

    /** 启动网上见证流程（0否 1是） */
    private Integer onlineFlowFlag;

    /** 启动网上见证流程展示文本，仅用于导出。 */
    @Excel(name = "启动网上见证流程")
    private String onlineFlowLabel;

    /** 责任工区/处室 JSON */
    private String responsibleAreaJson;

    /** 责任工区/处室展示文本，仅用于导出。 */
    @Excel(name = "责任工区/处室")
    private String responsibleAreaLabel;

    /** 原因 */
    @Excel(name = "原因")
    @Size(max = 500, message = "原因长度不能超过500个字符")
    private String reason;

    /** 序号 */
    @Excel(name = "序号")
    @Size(max = 100, message = "序号长度不能超过100个字符")
    private String serialNo;

    /** 见证通知日期 */
    @Excel(name = "见证通知日期", dateFormat = "yyyy-MM-dd")
    @JsonFormat(pattern = "yyyy-MM-dd", timezone = "GMT+8")
    @JsonDeserialize(using = FlexibleDateDeserializer.class)
    private Date witnessNoticeDate;

    /** 关联通知单 */
    @Excel(name = "关联通知单")
    private String linkedNoticeNo;

    /** 最新一条未删除的关联通知单ID，仅用于列表和详情展示。 */
    private Long latestNoticeId;

    /** 最新一条未删除的关联通知单编号，仅用于列表和详情展示。 */
    private String latestNoticeNo;

    /** 是否存在未删除的关联通知单。 */
    private Boolean hasNoticeHistory;

    /** 当前计划是否关联未删除的工作联系单，供列表显示。 */
    private Boolean hasLinkedWorkContact;

    /** 是否存在草稿或流程进行中的关联通知单。 */
    private Boolean hasOngoingNotice;

    /** 详情页展示的全部未删除关联见证通知单，按通知 ID 倒序。 */
    private List<Map<String, Object>> linkedNotices;

    /** 详情页展示的全部未删除关联工作联系单，按联系单ID倒序。 */
    private List<Map<String, Object>> linkedWorkContacts;

    /** 详情页经工作联系单关联的全部未删除 RCA，按报告ID倒序。 */
    private List<Map<String, Object>> linkedRcas;

    /** 关联工作联系单 */
    @Excel(name = "关联工作联系单")
    private String linkedWorkOrderNo;

    /** 附件 JSON */
    @Excel(name = "附件")
    private String attachmentJson;

    /** 计划匹配状态 */
    private Integer matchStatus;

    /** 计划匹配状态展示文本，仅用于导出。 */
    @Excel(name = "计划匹配状态")
    private String matchStatusLabel;

    /** 来源计划表单 JSON，仅用于选取弹窗服务端计算候选点状态，不输出给前端。 */
    @JsonIgnore
    private String sourceFormJson;

    /** 删除标记：0未删除，删除后写入本行计划ID */
    private String delFlag;

    /** 列表通用搜索关键字，仅用于查询。 */
    private String filter;

    /** 批量导出或批量查询的计划ID集合。 */
    private Long[] planIds;

    /** 流程动作意见，仅用于本次提交、驳回、回退或撤回。 */
    private String workflowOpinion;

    /** 回退动作选择的目标节点编码，仅用于本次流程动作。 */
    private String rollbackTargetNodeCode;

    /** 当前实例冻结的流程节点摘要。 */
    private JSONArray workflowNodes;

    private String currentNodeCode;

    private String currentNodeName;

    private Integer currentNodeType;

    private List<Long> currentAssigneeIds;

    private String currentAssigneeName;

    private Integer signMode;

    private Integer completedAssigneeCount;

    private Integer totalAssigneeCount;

    private Boolean canOperate;

    private Boolean canReject;

    private Boolean canWithdraw;

    private String submitButtonText;

    /** 待下达弹窗按工区默认选中的通知人员。 */
    private List<Long> defaultIssueAssigneeUserIds;

    /** 待下达弹窗当前工区的通知人员候选。 */
    private JSONArray issueAssigneeOptions;
}
