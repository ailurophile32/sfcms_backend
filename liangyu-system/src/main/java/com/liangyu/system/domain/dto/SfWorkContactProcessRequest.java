package com.liangyu.system.domain.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import jakarta.validation.Valid;
import lombok.Data;
import com.liangyu.system.domain.SfWorkContact;
import java.util.List;

/**
 * 工作联系单当前节点办理请求。
 *
 * 功能职责：承载客户端读取版本、节点序号、办理意见和业务回复附件。
 * 输入：详情页当前版本及当前节点表单。
 * 输出：供工作联系单服务完成项目经理或业务节点流转。
 * 约束：不接收办理部门、办理人员、流程动作或状态。
 */
@Data
public class SfWorkContactProcessRequest
{
    /** 读取详情时的联系单版本。 */
    @NotNull(message = "工作联系单版本不能为空")
    private Integer expectedRevision;

    /** 读取详情时的当前流程节点序号。 */
    @NotNull(message = "当前流程节点不能为空")
    private Integer expectedNodeIndex;

    /** 当前节点办理意见。 */
    @NotBlank(message = "办理意见不能为空")
    @Size(max = 1000, message = "办理意见不能超过1000字")
    private String opinion;

    /** Additional next-node assignees selected from submit preview; not persisted to business table. */
    private List<Long> additionalTargetAssigneeIds;

    /** 回退动作选择的目标节点编码；仅 rollback 动作读取，驳回不接收目标。 */
    private String rollbackTargetNodeCode;

    /** 本次个人办理的回复附件元数据 JSON，仅业务部门节点接收；不含其他办理人附件。 */
    private String businessReplyAttachmentJson;

    /**
     * 退回至信息录入后再次提交的基础信息。
     * 约束：仅服务端确认当前冻结快照为信息录入节点时读取，其他节点忽略该字段。
     */
    @Valid
    private SfWorkContact information;
}
