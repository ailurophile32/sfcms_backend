package com.liangyu.system.domain;

import java.util.Date;
import java.util.List;
import com.alibaba.fastjson2.JSONArray;
import com.liangyu.common.core.domain.BaseEntity;
import com.liangyu.system.domain.SysWorkflowTask;
import com.liangyu.system.domain.vo.WorkContactDeptHeadPreview;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.Data;
import lombok.EqualsAndHashCode;

/**
 * 工作联系单对象 sf_work_contact。
 *
 * 功能职责：承载内部联系单信息录入草稿、列表展示和项目/部门快照。
 * 输入：厂内项目、主题、问题分类、涉及事业部、监造意见和附件元数据。
 * 输出：草稿详情、分页列表及厂内项目候选。
 * 约束：本话题仅允许厂内范围，不维护独立流程状态字段。
 */
@Data
@EqualsAndHashCode(callSuper = true)
public class SfWorkContact extends BaseEntity
{
    private static final long serialVersionUID = 1L;

    /** 工作联系单ID。 */
    private Long contactId;

    /** 工作联系单编号，由表单编码规则生成。 */
    private String contactNo;

    /** 联系单范围：1厂内，0供方。 */
    @NotNull(message = "联系单范围不能为空")
    private Integer contactScope;

    /** 项目工号。 */
    @NotBlank(message = "项目工号不能为空")
    @Size(max = 100, message = "项目工号长度不能超过100个字符")
    private String jobNo;

    /** 项目名称快照。 */
    @NotBlank(message = "项目名称不能为空")
    @Size(max = 200, message = "项目名称长度不能超过200个字符")
    private String projectName;

    /** 可选关联的厂内见证计划ID，仅厂内联系单允许保存。 */
    private Long internalPlanId;

    /** 联系单主题。 */
    @NotBlank(message = "主题不能为空")
    @Size(max = 255, message = "主题长度不能超过255个字符")
    private String subject;

    /** 问题分类：0质量，1技术，2管理，3其他。 */
    @NotNull(message = "问题分类不能为空")
    private Integer problemCategory;

    /** 涉及事业部快照 JSON。 */
    private String involvedDeptJson;

    /** 供前端提交的涉及事业部ID列表。 */
    private List<Long> involvedDeptIds;

    /** NULL 表示从未指定，空数组表示明确清空。 */
    private String involvedDeptHeadJson;
    private List<Long> involvedDeptHeadIds;
    private List<WorkContactDeptHeadPreview.UserSummary> involvedDeptHeads;
    private boolean deptHeadsManuallyChanged;

    /** 监造意见。 */
    @NotBlank(message = "监造意见不能为空")
    private String supervisionOpinion;

    /** 反馈附件元数据 JSON。 */
    private String feedbackAttachmentJson;

    /** 业务部门回复附件元数据 JSON。 */
    private String businessReplyAttachmentJson;

    /** 软删除标记。 */
    private String delFlag;

    /** 乐观并发版本号。 */
    private Integer revision;

    /** 普通搜索关键字。 */
    private String filter;

    /** 当前节点展示值，由流程状态推导。 */
    private String currentNode;

    /** 流程状态展示值，由草稿和流程实例状态推导。 */
    private String workflowStatus;

    /** 通用流程实例ID，仅用于接口展示，不落工作联系单表。 */
    private Long workflowInstanceId;

    /** 批量导出的主键ID数组。 */
    private Long[] contactIds;

    /** 流程发起日期起（含），统计下钻按发起月份归属；设置后草稿（无流程实例）不命中。 */
    private Date beginSubmitDate;

    /** 流程发起日期止（含当天）。 */
    private Date endSubmitDate;

    /** 统计下钻的产品分类（0常规 1核电），按工号关联监造协议台账 is_nuclear 判定，仅用于查询。 */
    private Integer productClass;

    /** 列表和当前视图导出的受控排序字段，仅用于查询。 */
    private String orderByColumn;

    /** 列表和当前视图导出的受控排序方向，仅用于查询。 */
    private String isAsc;

    /** 当前流程节点序号，仅用于接口展示。 */
    private Integer currentNodeIndex;

    /** 当前流程节点编码，仅用于接口展示。 */
    private String currentNodeCode;

    /** 实例当前节点类型，仅用于列表和详情入口展示，不落业务表。 */
    private Integer currentNodeType;

    /** 仅用于展示办理入口，实际可执行动作由工作流运行权限接口判定。 */
    public String getWorkflowEntryLabel()
    {
        return com.liangyu.system.enums.WorkflowNodeType.entryLabel(currentNodeType, workflowInstanceId);
    }

    /** 当前节点办理人名称快照，仅用于接口展示。 */
    private String currentAssigneeName;

    /** 流程实例状态编码，仅用于服务端推导展示状态。 */
    private Integer instanceStatus;

    /** 当前业务单使用的流程节点快照，仅用于详情页渲染。 */
    private JSONArray workflowNodes;

    /** 当前流程实例的任务历史，仅用于详情页展示办理意见、办理人和办理时间。 */
    private List<SysWorkflowTask> workflowTaskHistory;

    /** 本工作联系单已发送的涉及事业部负责人通知快照，仅用于详情展示，不落业务表。 */
    private List<WorkContactDeptHeadPreview.UserSummary> deptHeadNotices;

    /** 当前用户是否可以编辑草稿或办理当前节点。 */
    private Boolean canEdit;

    /** 当前用户是否为当前流程节点办理人。 */
    private Boolean canOperate;

    /** 当前用户是否可以发起尚未启动的草稿。 */
    private Boolean canStart;

    /** 当前草稿是否由电气通创建，仅用于前端判断电气通处理权限的发起入口。 */
    private Boolean dqtCreatedSource;

    /** 当前用户是否为可终止运行中实例的流程管理员，仅用于详情页按钮禁用状态。 */
    private Boolean canTerminate;

    /** Whether the current user may withdraw the workflow from the previous handled node. */
    private Boolean canWithdraw;

    /** 列表权限推导使用的当前用户ID，不落库。 */
    private Long currentUserId;

    /** 列表权限推导使用的当前用户名，不落库。 */
    private String currentUsername;

    /** 列表权限推导使用的超级管理员标记，不落库。 */
    private Boolean currentUserAdmin;
}
