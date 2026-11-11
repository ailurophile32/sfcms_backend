package com.liangyu.system.service;

import com.liangyu.system.domain.SysWorkflowInstance;
import com.liangyu.system.domain.SysWorkflowConfig;
import com.liangyu.system.domain.SysWorkflowConfigSnapshot;
import com.liangyu.system.domain.SysWorkflowTask;
import com.liangyu.system.domain.SysWorkflowLog;
import com.liangyu.system.domain.SysWorkflowMessage;
import com.liangyu.system.domain.vo.WorkflowFormFieldChange;
import com.alibaba.fastjson2.JSONArray;
import com.alibaba.fastjson2.JSONObject;
import java.util.List;
import java.util.Map;
import java.util.function.BiConsumer;
import java.util.function.Function;
import java.util.function.Predicate;

/** 通用流程运行服务，统一管理快照、实例、任务、流转、日志和待办通知。 */
public interface ISysWorkflowInstanceService
{
    /** 见证执行不合格由当前办理人结束，不借用管理员终止权限。 */
    SysWorkflowInstance finishUnqualifiedWitnessNotice(Long instanceId, Long userId, String operator);
    /** 台账保存/删除/覆盖导入后同步新放行实例，按台账和业务ID排序锁定。 */
    void syncQualityReleaseOwners(List<Long> agreementIds);
    /** 用户有效性变化后同步原负责人名单涉及的台账。 */
    void syncQualityReleaseOwnersForUsers(List<Long> userIds);
    /** 查询流程实例列表。 */
    List<SysWorkflowInstance> selectWorkflowInstanceList(SysWorkflowInstance workflowInstance);

    /** 按主键查询流程实例。 */
    SysWorkflowInstance selectWorkflowInstanceById(Long instanceId);

    /** 仅在本次整批详情或提交预览回调内复用实例、任务及撤回历史；结束或异常时清理，不跨请求缓存权限。 */
    <T> T withWorkflowReadSnapshot(List<Long> instanceIds, java.util.function.Supplier<T> read);

    /** 仅在已锁定完整通知批次的事务内合并实例、任务和日志写入；回调失败时不落库。 */
    <T> T withWorkflowWriteBatch(List<Long> instanceIds, java.util.function.Supplier<T> write);

    /** 已锁定通知集合提交时，同时复用当前操作者与运行规则；userId 必须来自登录上下文。 */
    <T> T withWorkflowWriteBatch(List<Long> instanceIds, Long userId, java.util.function.Supplier<T> write);

    /** 已锁定厂内计划批次的实例、任务和流程日志集中写入，仍由逐单回调检查办理权限。 */
    <T> T withInternalWitnessPlanWriteBatch(List<Long> instanceIds, Long userId, java.util.function.Supplier<T> write);

    /** 当前业务事务中锁定单个实例，原校验、表单留痕和推进共用本次事实，回调返回后集中写入。 */
    <T> T withLockedWorkflowInstance(Integer formKey, Long instanceId, Long userId, java.util.function.Supplier<T> write);

    /** 在原业务事务内落下已校验变更，再使用更新后的事实组装响应；不能在上下文外调用。 */
    void flushWorkflowWriteBatch();

    /** 兼容旧菜单ID调用并查询业务流程实例。 */
    SysWorkflowInstance selectWorkflowInstanceByBusiness(Long formType, Long businessId);

    /** 按稳定业务表单编码和业务主键查询流程实例。 */
    SysWorkflowInstance selectWorkflowInstanceByBusiness(Integer formKey, Long businessId);

    /** 按配置 ID 锁定并重读后自动编号、冻结人员；内容相同时返回原快照，调用方其它字段不作为发布依据。 */
    SysWorkflowConfigSnapshot publishWorkflowConfigSnapshot(SysWorkflowConfig config, String createBy);

    /** 按现有自动发布条件补齐启用配置快照，与手动发布共用编号和去重规则。 */
    SysWorkflowConfigSnapshot ensureEnabledWorkflowSnapshot(Integer formKey, String createBy);

    /** 判断用户是否为指定实例当前节点办理人。 */
    boolean isCurrentAssignee(Integer formKey, Long instanceId, Long userId);

    /** 补齐列表办理权限；业务终态由调用方判定，同页草稿和相同实例只解析一次。 */
    <T> void fillWorkflowListPermissions(Integer formKey, List<T> rows, Long userId,
            Function<T, Long> instanceId, Predicate<T> blocked, BiConsumer<T, Boolean> setCanOperate);

    /** 判断发布流程的办理资格；所有人节点按关联菜单流程按钮实时解析，其余节点按快照名单判断。 */
    boolean isWorkflowAssignee(Integer formKey, Long userId);

    /** Checks whether the published workflow snapshot has the user in any node CC recipient list. */
    boolean isWorkflowCcRecipient(Integer formKey, Long userId);

    /** 当前办理任务附件与意见在同一事务内保存，附件须由业务层先校验上传归属。 */
    SysWorkflowInstance advanceWorkflowInstanceWithAttachments(Long instanceId, int expectedNodeIndex,
            String action, Long operatorUserId, String operator, String opinion, String updateBy,
            List<Long> additionalTargetAssigneeIds, String attachmentJson);

    /** 首节点办理资格：所有人按关联菜单流程按钮权限实时解析，指定人员按发布快照用户 ID 判断。 */
    boolean isFirstNodeAssignee(Integer formKey, Long userId);

    /** 首节点是否配置了办理授权；所有人即使尚无可用人员也返回 true，禁止退回普通菜单权限兜底。 */
    boolean hasFirstNodeAssignees(Integer formKey);

    /** Checks whether the current enabled workflow config has the user as workflow manager. */
    boolean isWorkflowManager(Integer formKey, Long userId);

    /** 兼容旧菜单ID调用并启动流程实例。 */
    SysWorkflowInstance startWorkflowInstance(Long formType, Long businessId, String businessNo, String createBy);

    /** 使用启用快照启动业务流程并生成首节点任务。 */
    SysWorkflowInstance startWorkflowInstance(Integer formKey, Long businessId, String businessNo, String createBy);

    /** Starts an instance after overriding selected node assignees in this instance snapshot only. */
    SysWorkflowInstance startWorkflowInstance(Integer formKey, Long businessId, String businessNo, String createBy,
            Map<Integer, List<Long>> nodeAssigneeOverrides);

    /** Restarts a cancelled business instance and creates a new first-node task round. */
    SysWorkflowInstance restartWorkflowInstance(Integer formKey, Long businessId, String businessNo, String createBy,
            Map<Integer, List<Long>> nodeAssigneeOverrides);

    /** 办理当前任务；按或签/会签规则决定等待、流转或办结。 */
    SysWorkflowInstance advanceWorkflowInstance(Long instanceId, int expectedNodeIndex, String action, Long operatorUserId,
            String operator, String opinion, String updateBy);

    /** 预览提交后将到达的待办节点和办理人，不改变业务单、实例或任务状态。 */
    /** Advances workflow and appends submit-preview selected assignees to the target node task list. */
    SysWorkflowInstance advanceWorkflowInstance(Long instanceId, int expectedNodeIndex, String action, Long operatorUserId,
            String operator, String opinion, String updateBy, List<Long> additionalTargetAssigneeIds);

    /** 质量监装放行未启用监装时，允许从固定审批节点直接办结。 */
    SysWorkflowInstance advanceWorkflowInstance(Long instanceId, int expectedNodeIndex, String action, Long operatorUserId,
            String operator, String opinion, String updateBy, List<Long> additionalTargetAssigneeIds,
            Integer directEndNodeIndex);

    /**
     * 推进流程并以业务侧确定的人员替换目标节点办理人。
     *
     * 用于“由业务字段决定下一节点办理人”的场景：targetAssigneeIds 非空时取代快照中的默认办理人，
     * 并写回实例冻结快照，保证退回、撤回再进入该节点时仍沿用同一批人；additionalTargetAssigneeIds 仍按追加处理。
     */
    SysWorkflowInstance advanceWorkflowInstanceWithTargetAssignees(Long instanceId, int expectedNodeIndex, String action,
            Long operatorUserId, String operator, String opinion, String updateBy, List<Long> targetAssigneeIds,
            List<Long> additionalTargetAssigneeIds);

    /**
     * 按业务单据所选部门匹配节点“按部门”规则中的人员。
     *
     * 输入：业务表单、业务主键（已发起取实例快照，未发起取当前启用快照）、节点序号和业务所选部门ID。
     * 输出：每个所选部门均命中有效规则人员后的去重并集。
     * 约束：部门必选且任一部门无有效办理人即阻断，不回退默认人员；精确匹配ID，不按上下级展开。
     */
    JSONArray resolveNodeAssigneesByDepartments(Integer formKey, Long businessId, int nodeIndex, List<Long> deptIds);

    /**
     * 为当前会签节点幂等追加办理人。
     *
     * 仅原节点办理人可邀请启用用户；新增任务沿用当前实例轮次且不完成邀请人的任务、不推进节点。
     */
    SysWorkflowInstance appendCurrentNodeAssignees(Long instanceId, int expectedNodeIndex, List<Long> userIds,
            Long operatorUserId, String updateBy);

    /** 锁定 RCA 分析节点并返回当前真实办理人，供协填完成通知使用。 */
    List<SysWorkflowTask> selectCurrentRcaAnalysisHandlers(Long instanceId, int expectedNodeIndex);

    /** 锁定 RCA 纠正措施节点并核对轮次，只返回真实办理人供单条措施完成通知使用。 */
    List<SysWorkflowTask> selectCurrentRcaMeasureHandlers(Long instanceId, int expectedNodeIndex, int expectedNodeRound);

    /** Appends notification-only records for current-node fill participants without granting workflow handling rights. */
    SysWorkflowInstance appendCurrentNodeNotices(Long instanceId, int expectedNodeIndex, List<Long> userIds,
            String actionCode, String remark, Long operatorUserId, String updateBy);

    /** Cancels matching pending current-round notification records without touching real handler tasks. */
    int cancelCurrentNodeNotices(Long instanceId, int expectedNodeIndex, String actionCode, String remark,
            String cancelRemark, String updateBy);

    /** Cancels current-round RCA assist-fill records even when the collaborator already finished their fill task. */
    int cancelCurrentNodeRcaAssistFillTasks(Long instanceId, int expectedNodeIndex, String actionCode,
            String noticeRemark, String legacyRemark, String cancelRemark, String updateBy);

    /** Cancels pending current-round dynamically added handler tasks while preserving original node assignees. */
    int cancelCurrentNodeAddedAssigneeTasks(Long instanceId, int expectedNodeIndex, String cancelRemark, String updateBy);

    /** Archives legacy RCA analysis participant tasks so coordinator confirmation is not blocked by fill notices. */
    int finishRcaAnalysisParticipantTasks(Long instanceId, Integer nodeRound, List<Long> participantIds, String updateBy);

    /** Archives RCA assist-fill notice tasks and compatible legacy added-assignee rows. */
    int finishRcaAssistFillTasks(Long instanceId, Integer nodeRound, List<Long> userIds,
            String actionCode, String noticeRemark, String legacyRemark, String updateBy);

    /** 当前待办人将本人任务转给启用用户，节点和轮次保持不变。 */
    SysWorkflowInstance transferCurrentWorkflowTask(Long instanceId, int expectedNodeIndex, Long targetUserId,
            Long operatorUserId, String operator, String opinion, String updateBy);

    JSONObject previewSubmit(Integer formKey, Long businessId, Long userId);

    /** 只读解析未落库表单的首节点权限和动作，不发布快照或创建实例。 */
    JSONObject prepareUnstartedWorkflow(Integer formKey, Long userId, boolean hasDraftSubmitPermission);

    /** 未落库表单首次提交预览，不使用占位业务ID。 */
    JSONObject previewStartSubmit(Integer formKey, Long userId, boolean hasDraftSubmitPermission);

    JSONObject previewWitnessNoticeStartSubmit(String jobNo, Long userId);

    /** 按提交时尚未保存的监装选择预览固定结束节点。 */
    JSONObject previewSubmit(Integer formKey, Long businessId, Long userId, Integer directEndNodeIndex);

    /** 查询当前业务记录在指定页面场景下可展示、可点击的流程运行时动作。 */
    JSONObject selectWorkflowRuntimeActions(Integer formKey, Long businessId, Long instanceId, String scene, Long userId);

    /** Checks whether the user is the actual previous-node handler allowed to withdraw this running instance. */
    boolean canWithdrawWorkflowInstance(Long instanceId, Long userId);

    /** 将当前节点驳回上一节点，并取消同轮其他待办。 */
    SysWorkflowInstance rollbackWorkflowInstance(Long instanceId, int expectedNodeIndex, int targetNodeIndex, String action,
            Long operatorUserId, String operator, String opinion, String updateBy);

    /** 按节点回退配置退回到指定历史节点，并保存重新提交上下文。 */
    SysWorkflowInstance rollbackWorkflowInstance(Long instanceId, int expectedNodeIndex, String targetNodeCode,
            Long operatorUserId, String operator, String opinion, String updateBy);

    /** 流程管理员将已完成的质量监装放行退回到实际办结前节点。 */
    SysWorkflowInstance reopenCompletedQualityRelease(Long instanceId, Long operatorUserId, String operator,
            String opinion, String updateBy);

    /** 由当前启用配置的流程管理员终止运行中实例，并取消当前待办。 */
    SysWorkflowInstance terminateWorkflowInstance(Long instanceId, Long operatorUserId, String operator,
            String reason, String updateBy);

    /** 取消运行中实例，并保留实例、待办和日志历史。 */
    SysWorkflowInstance cancelWorkflowInstance(Long instanceId, Long operatorUserId, String operator, String updateBy);

    /** Withdraws a running instance after validating the frozen previous node and its actual submitter. */
    SysWorkflowInstance withdrawWorkflowInstance(Long instanceId, Long operatorUserId, String operator, String updateBy);

    /** 查询实例的任务办理历史。 */
    List<SysWorkflowTask> selectWorkflowTaskHistory(Long instanceId);

    /** Sends a workflow communication message without advancing the instance. */
    SysWorkflowMessage communicateWorkflowInstance(Long instanceId, int expectedNodeIndex, Long replyToMessageId,
            List<Long> recipientUserIds, String content, String attachmentJson, Long operatorUserId, String operator,
            String updateBy);

    /** Lists communication messages for an instance. */
    List<SysWorkflowMessage> selectWorkflowMessagesByInstanceId(Long instanceId, Long userId);

    /** 按实例所属菜单的已有查看权限只读校验接收人，返回无效用户 ID 与提示。 */
    JSONObject validateWorkflowCommunicationRecipients(Long instanceId, List<Long> recipientUserIds, Long userId);

    /** 查询当前用户的流程待办通知。 */
    List<SysWorkflowTask> selectPendingTaskNotices(Long userId);

    /** 查询当前用户通知待办页的任务列表。 */
    List<SysWorkflowTask> selectWorkflowTaskPage(Long userId, SysWorkflowTask query);

    /** 查询当前用户跨待办、已办和通知来源的最近动态，不计算分页总数。 */
    List<SysWorkflowTask> selectWorkflowTaskDynamics(Long userId, Integer limit);

    /** 查询当前用户通知待办页顶部统计。 */
    SysWorkflowTask selectWorkflowTaskSummary(Long userId);

    /** 标记当前用户自己的指定待办为已读。 */
    int markWorkflowTaskRead(Long taskId, Long userId);

    /** 标记当前用户自己的指定待办为未读。 */
    int markWorkflowTaskUnread(Long taskId, Long userId);

    /** 批量标记当前用户自己的指定待办为已读。 */
    int markWorkflowTasksRead(Long[] taskIds, Long userId);

    /** Marks a workflow communication notice as read. */
    int markWorkflowMessageNoticeRead(Long recipientId, Long userId);

    /** Marks a workflow communication notice as unread. */
    int markWorkflowMessageNoticeUnread(Long recipientId, Long userId);

    /** Batch marks workflow communication notices as read. */
    int markWorkflowMessageNoticesRead(Long[] recipientIds, Long userId);

    /** 标记当前用户自己的全部待办为已读。 */
    int markAllWorkflowTasksRead(Long userId);

    /** 查询统一流程日志中心列表。 */
    List<SysWorkflowLog> selectWorkflowLogList(SysWorkflowLog workflowLog);

    /** 查询单个流程实例的时间线日志。 */
    List<SysWorkflowLog> selectWorkflowLogsByInstanceId(Long instanceId);

    /**
     * 把节点内一次表单保存的字段变化追加为"保存"流程日志。
     *
     * 或签节点多名办理人都能改同一表单，流转日志只记录最终提交人；由业务在加锁读出旧数据和写库之间
     * 比对后调用，与业务写库同事务。无变化或实例已结束时不写，source 为保存入口名称（暂存、提交、协填保存等）。
     */
    void recordFormSave(Long instanceId, Long operatorUserId, String operator, String source,
            List<WorkflowFormFieldChange> changes);

    /** 使用服务端在同一事务内冻结的来源节点留痕，供流转后才能确定的表单变更归属原提交节点。 */
    void recordFormSaveAtNode(SysWorkflowInstance sourceNode, Long operatorUserId, String operator, String source,
            List<WorkflowFormFieldChange> changes);

    /** 逻辑删除流程实例。 */
    int deleteWorkflowInstanceByIds(Long[] instanceIds);
    /** 仅为指定 RCA 分析批次创建或复用通知，保护其他批次与真实办理人。 */
    SysWorkflowInstance appendRcaAnalysisBatchNotices(Long instanceId, int expectedNodeIndex, List<Long> userIds,
            long batchId, Long operatorUserId, String updateBy);

    /** 按批次完成或取消分析协填任务；取消同时覆盖该批已办任务。 */
    int updateRcaAnalysisBatchTasks(Long instanceId, int expectedNodeIndex, long batchId, List<Long> userIds,
            boolean cancel, String updateBy);
}
