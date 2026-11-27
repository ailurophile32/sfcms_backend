package com.liangyu.system.mapper;

import com.liangyu.system.domain.SysWorkflowTask;
import java.util.Date;
import java.util.List;
import org.apache.ibatis.annotations.Param;

/** 流程用户任务及其办理历史的数据访问接口。 */
public interface SysWorkflowTaskMapper
{
    boolean existsLegacySupplierParticipant(@org.apache.ibatis.annotations.Param("userId") Long userId);
    boolean existsLegacySupplierStandardParticipant(@org.apache.ibatis.annotations.Param("userId") Long userId);
    /** 独立补充人员只有查看和字段权限，不生成办理任务。 */
    boolean existsWorkflowSupplementParticipant(@Param("formKey") Integer formKey, @Param("userId") Long userId);

    /** 按传入任务类型和状态查询用户在实例当前轮次的唯一待办。 */
    SysWorkflowTask selectPendingWorkflowTask(@Param("instanceId") Long instanceId,
            @Param("nodeRound") Integer nodeRound, @Param("userId") Long userId,
            @Param("recordType") Integer recordType, @Param("taskStatus") Integer taskStatus,
            @Param("activeNotifyStatus") Integer activeNotifyStatus);

    /** 按传入任务类型和状态查询节点轮次尚未处理的全部任务。 */
    List<SysWorkflowTask> selectPendingWorkflowTasks(@Param("instanceId") Long instanceId,
            @Param("nodeRound") Integer nodeRound, @Param("recordType") Integer recordType,
            @Param("taskStatus") Integer taskStatus);

    /** 查询实例指定轮次的全部任务状态，用于当前节点追加办理人时做稳定去重。 */
    List<SysWorkflowTask> selectWorkflowTasksByRound(@Param("instanceId") Long instanceId,
            @Param("nodeRound") Integer nodeRound, @Param("recordType") Integer recordType);

    /** 查询实例全部任务历史。 */
    List<SysWorkflowTask> selectWorkflowTaskHistory(Long instanceId);

    /** 整批详情共用任务历史，避免每张通知重复查询当前待办和会签状态。 */
    List<SysWorkflowTask> selectWorkflowTaskHistoryByInstanceIds(@Param("instanceIds") List<Long> instanceIds);

    /** 列表判权只读当前用户在本页实例当前轮的有效办理待办，协填身份仍由服务层隔离。 */
    List<SysWorkflowTask> selectUserPendingTasksByInstanceIds(@Param("instanceIds") List<Long> instanceIds,
            @Param("userId") Long userId, @Param("recordType") Integer recordType,
            @Param("taskStatus") Integer taskStatus, @Param("activeNotifyStatus") Integer activeNotifyStatus);

    /** 整批办理先锁定任务历史，避免读取到其它请求正在修改的办理事实。 */
    List<SysWorkflowTask> selectWorkflowTasksByInstanceIdsForUpdate(@Param("instanceIds") List<Long> instanceIds);

    /** 集中更新本事务中已锁定、已复验的任务及取消目标。 */
    int updateWorkflowTasks(@Param("rows") List<SysWorkflowTask> rows);

    /** 抄送幂等校验包含软删除记录，因为唯一键仍覆盖这些历史行。 */
    List<SysWorkflowTask> selectCcNotificationHistory(@Param("instanceId") Long instanceId,
            @Param("recordType") Integer recordType);

    /** 整批抄送幂等判断仍包含软删除记录，不能复用只含有效任务的读取视图。 */
    List<SysWorkflowTask> selectCcNotificationHistoryByInstanceIds(@Param("instanceIds") List<Long> instanceIds,
            @Param("recordType") Integer recordType);

    /** 查询实例下指定动作编码的未删除通知记录，用于跨轮次补发防重与详情快照展示。 */
    List<SysWorkflowTask> selectWorkflowNoticesByAction(@Param("instanceId") Long instanceId,
            @Param("recordType") Integer recordType, @Param("actionCode") String actionCode);

    /**
     * 判断用户是否参与过指定业务表单的冻结流程实例。
     *
     * 输入：业务表单编码、用户 ID 以及任务和抄送记录类型。
     * 输出：存在未删除的任务或抄送记录时返回 true。
     * 约束：任务状态不限制，已办、取消和已关闭实例的历史参与人仍保留查看权限。
     */
    boolean existsWorkflowParticipant(@Param("formKey") Integer formKey, @Param("userId") Long userId,
            @Param("taskRecordType") Integer taskRecordType,
            @Param("ccNoticeRecordType") Integer ccNoticeRecordType,
            @Param("pendingStatus") Integer pendingStatus);

    /** 批量查询用户参与过的业务表单编码，用于登录和动态菜单接口避免逐表单 exists。 */
    List<Integer> selectWorkflowParticipantFormKeys(@Param("userId") Long userId,
            @Param("taskRecordType") Integer taskRecordType,
            @Param("ccNoticeRecordType") Integer ccNoticeRecordType);

    /** 判断用户是否仍有指定业务表单的冻结办理待办，避免流程重新发布后在途实例失去办理入口。 */
    boolean existsPendingWorkflowAssignee(@Param("formKey") Integer formKey, @Param("userId") Long userId,
            @Param("taskRecordType") Integer taskRecordType, @Param("pendingStatus") Integer pendingStatus);

    /** 批量查询用户当前仍有待办的业务表单编码，用于登录和动态菜单接口避免逐表单 exists。 */
    List<Integer> selectPendingWorkflowAssigneeFormKeys(@Param("userId") Long userId,
            @Param("taskRecordType") Integer taskRecordType, @Param("pendingStatus") Integer pendingStatus);

    /** 厂内见证计划待发通知单办理人可临时进入见证通知页面，具体处理权仍由原待办校验。 */
    boolean existsPendingInternalNoticeTask(@Param("userId") Long userId,
            @Param("formKey") Integer formKey, @Param("planStatus") Integer planStatus,
            @Param("pendingStatus") Integer pendingStatus);

    /** 判断用户是否仍有任意业务表单的未处理办理待办，用于删除、停用和失活前阻断用户失效。 */
    boolean existsAnyPendingWorkflowAssignee(@Param("userId") Long userId,
            @Param("taskRecordType") Integer taskRecordType, @Param("pendingStatus") Integer pendingStatus);

    /** 按传入业务编码查询指定用户当前仍可办理的顶部待办通知。 */
    List<SysWorkflowTask> selectPendingTaskNotices(@Param("userId") Long userId,
            @Param("pendingStatus") Integer pendingStatus, @Param("taskRecordType") Integer taskRecordType,
            @Param("ccNoticeRecordType") Integer ccNoticeRecordType,
            @Param("rejectedStatus") Integer rejectedStatus,
            @Param("workflowCompletedStatus") Integer workflowCompletedStatus,
            @Param("workflowTerminatedStatus") Integer workflowTerminatedStatus,
            @Param("workflowCancelledStatus") Integer workflowCancelledStatus,
            @Param("workflowCompletedLabel") String workflowCompletedLabel,
            @Param("workflowTerminatedLabel") String workflowTerminatedLabel,
            @Param("workflowCancelledLabel") String workflowCancelledLabel,
            @Param("nuclearQualityPlanFormKey") Integer nuclearQualityPlanFormKey,
            @Param("rcaFormKey") Integer rcaFormKey,
            @Param("internalWitnessPlanFormKey") Integer internalWitnessPlanFormKey,
            @Param("cnncQualityPlanChangeFormKey") Integer cnncQualityPlanChangeFormKey);

    /** 按传入业务编码查询指定用户通知待办页的任务列表。 */
    List<SysWorkflowTask> selectWorkflowTaskPage(@Param("userId") Long userId, @Param("query") SysWorkflowTask query,
            @Param("pendingStatus") Integer pendingStatus, @Param("doneStatus") Integer doneStatus,
            @Param("taskRecordType") Integer taskRecordType, @Param("ccNoticeRecordType") Integer ccNoticeRecordType,
            @Param("rejectedStatus") Integer rejectedStatus,
            @Param("unreadStatus") Integer unreadStatus,
            @Param("workflowCompletedStatus") Integer workflowCompletedStatus,
            @Param("workflowTerminatedStatus") Integer workflowTerminatedStatus,
            @Param("workflowCancelledStatus") Integer workflowCancelledStatus,
            @Param("workflowCompletedLabel") String workflowCompletedLabel,
            @Param("workflowTerminatedLabel") String workflowTerminatedLabel,
            @Param("workflowCancelledLabel") String workflowCancelledLabel,
            @Param("nuclearQualityPlanFormKey") Integer nuclearQualityPlanFormKey,
            @Param("rcaFormKey") Integer rcaFormKey,
            @Param("internalWitnessPlanFormKey") Integer internalWitnessPlanFormKey,
            @Param("cnncQualityPlanChangeFormKey") Integer cnncQualityPlanChangeFormKey);

    /** Queries task and communication notices in a single pageable result set. */
    List<SysWorkflowTask> selectWorkflowNoticePage(@Param("userId") Long userId, @Param("query") SysWorkflowTask query,
            @Param("pendingStatus") Integer pendingStatus, @Param("doneStatus") Integer doneStatus,
            @Param("taskRecordType") Integer taskRecordType, @Param("ccNoticeRecordType") Integer ccNoticeRecordType,
            @Param("rejectedStatus") Integer rejectedStatus,
            @Param("unreadStatus") Integer unreadStatus,
            @Param("workflowCompletedStatus") Integer workflowCompletedStatus,
            @Param("workflowTerminatedStatus") Integer workflowTerminatedStatus,
            @Param("workflowCancelledStatus") Integer workflowCancelledStatus,
            @Param("workflowCompletedLabel") String workflowCompletedLabel,
            @Param("workflowTerminatedLabel") String workflowTerminatedLabel,
            @Param("workflowCancelledLabel") String workflowCancelledLabel,
            @Param("nuclearQualityPlanFormKey") Integer nuclearQualityPlanFormKey,
            @Param("rcaFormKey") Integer rcaFormKey,
            @Param("internalWitnessPlanFormKey") Integer internalWitnessPlanFormKey,
            @Param("cnncQualityPlanChangeFormKey") Integer cnncQualityPlanChangeFormKey,
            @Param("activeBusinessNotificationStatus") Integer activeBusinessNotificationStatus);

    /** 查询跨待办、已办和通知来源的最近动态，调用方不启用分页插件。 */
    List<SysWorkflowTask> selectWorkflowTaskDynamics(@Param("userId") Long userId,
            @Param("query") SysWorkflowTask query, @Param("limit") Integer limit,
            @Param("pendingStatus") Integer pendingStatus, @Param("doneStatus") Integer doneStatus,
            @Param("taskRecordType") Integer taskRecordType, @Param("ccNoticeRecordType") Integer ccNoticeRecordType,
            @Param("rejectedStatus") Integer rejectedStatus, @Param("unreadStatus") Integer unreadStatus,
            @Param("workflowCompletedStatus") Integer workflowCompletedStatus,
            @Param("workflowTerminatedStatus") Integer workflowTerminatedStatus,
            @Param("workflowCancelledStatus") Integer workflowCancelledStatus,
            @Param("workflowCompletedLabel") String workflowCompletedLabel,
            @Param("workflowTerminatedLabel") String workflowTerminatedLabel,
            @Param("workflowCancelledLabel") String workflowCancelledLabel,
            @Param("nuclearQualityPlanFormKey") Integer nuclearQualityPlanFormKey,
            @Param("rcaFormKey") Integer rcaFormKey,
            @Param("internalWitnessPlanFormKey") Integer internalWitnessPlanFormKey,
            @Param("cnncQualityPlanChangeFormKey") Integer cnncQualityPlanChangeFormKey,
            @Param("activeBusinessNotificationStatus") Integer activeBusinessNotificationStatus);
    /** Workflow task summary. */
    SysWorkflowTask selectWorkflowTaskSummary(@Param("userId") Long userId,
            @Param("pendingStatus") Integer pendingStatus, @Param("doneStatus") Integer doneStatus,
            @Param("rejectedStatus") Integer rejectedStatus,
            @Param("taskRecordType") Integer taskRecordType, @Param("ccNoticeRecordType") Integer ccNoticeRecordType,
            @Param("unreadStatus") Integer unreadStatus,
            @Param("rcaFormKey") Integer rcaFormKey, @Param("witnessNoticeFormKey") Integer witnessNoticeFormKey,
            @Param("internalWitnessPlanFormKey") Integer internalWitnessPlanFormKey,
            @Param("internalWitnessManuallyClosedStatus") Integer internalWitnessManuallyClosedStatus,
            @Param("witnessNoticeClosedStatus") Integer witnessNoticeClosedStatus,
            @Param("witnessNoticeTerminatedStatus") Integer witnessNoticeTerminatedStatus,
            @Param("witnessNoticeUnqualifiedStatus") Integer witnessNoticeUnqualifiedStatus,
            @Param("yesterdayStart") Date yesterdayStart, @Param("todayStart") Date todayStart,
            @Param("tomorrowStart") Date tomorrowStart, @Param("lastMonthStart") Date lastMonthStart,
            @Param("monthStart") Date monthStart, @Param("nextMonthStart") Date nextMonthStart,
            @Param("activeBusinessNotificationStatus") Integer activeBusinessNotificationStatus);

    /** 按传入任务类型和状态统计会签节点仍未完成的任务数。 */
    int countPendingWorkflowTasks(@Param("instanceId") Long instanceId, @Param("nodeRound") Integer nodeRound,
            @Param("recordType") Integer recordType, @Param("taskStatus") Integer taskStatus);

    /** 批量创建节点办理人任务。 */
    int insertWorkflowTasks(List<SysWorkflowTask> tasks);

    /** 更新单个任务的办理结果。 */
    int updateWorkflowTask(SysWorkflowTask task);

    /** 同步台账负责人资格和提醒批次，不修改办理时限。 */
    int syncOwnerWorkflowTask(SysWorkflowTask task);

    /** 撤回后重邀时复用同轮同人的协填任务，并恢复为新的待办通知。 */
    int reactivateWorkflowTask(SysWorkflowTask task);

    /** 仅允许任务办理人将自己的待办通知标记为已读。 */
    int markWorkflowTaskRead(@Param("taskId") Long taskId, @Param("userId") Long userId,
            @Param("pendingStatus") Integer pendingStatus, @Param("readStatus") Integer readStatus);

    /** 仅允许任务办理人将自己的待办通知标记为未读。 */
    int markWorkflowTaskUnread(@Param("taskId") Long taskId, @Param("userId") Long userId,
            @Param("pendingStatus") Integer pendingStatus, @Param("unreadStatus") Integer unreadStatus);

    /** 批量标记当前用户自己的待办通知为已读。 */
    int markWorkflowTasksRead(@Param("taskIds") Long[] taskIds, @Param("userId") Long userId,
            @Param("pendingStatus") Integer pendingStatus, @Param("readStatus") Integer readStatus);

    /** 仅标记当前用户的普通通知为已读，排除流程及协作待办。 */
    int markAllWorkflowTasksRead(@Param("userId") Long userId, @Param("pendingStatus") Integer pendingStatus,
            @Param("readStatus") Integer readStatus, @Param("ccNoticeRecordType") Integer ccNoticeRecordType,
            @Param("rcaFormKey") Integer rcaFormKey);

    /** 或签完成或退回时取消同轮其他待办并保留历史。 */
    int cancelPendingWorkflowTasks(@Param("instanceId") Long instanceId, @Param("nodeRound") Integer nodeRound,
            @Param("excludeTaskId") Long excludeTaskId, @Param("taskStatus") Integer taskStatus,
            @Param("pendingStatus") Integer pendingStatus,
            @Param("remark") String remark,
            @Param("updateBy") String updateBy,
            @Param("taskRecordType") Integer taskRecordType);

    /** 取消同轮待处理通知；首节点提交时 preserveCc 保留已发送的抄送。 */
    int cancelPendingWorkflowNotices(@Param("instanceId") Long instanceId, @Param("nodeRound") Integer nodeRound,
            @Param("taskStatus") Integer taskStatus, @Param("pendingStatus") Integer pendingStatus,
            @Param("remark") String remark,
            @Param("updateBy") String updateBy,
            @Param("ccNoticeRecordType") Integer ccNoticeRecordType,
            @Param("preserveCc") boolean preserveCc);

    /** 归档 RCA 分析协填人员的历史办理型待办，保留通知和历史但不再阻塞协调人确认。 */
    int finishRcaAnalysisParticipantTasks(@Param("instanceId") Long instanceId,
            @Param("nodeRound") Integer nodeRound, @Param("participantIds") List<Long> participantIds,
            @Param("doneStatus") Integer doneStatus, @Param("pendingStatus") Integer pendingStatus,
            @Param("remark") String remark, @Param("updateBy") String updateBy,
            @Param("taskRecordType") Integer taskRecordType);

    /** 归档 RCA 协填通知型待办，并兼容历史追加办理人任务。 */
    int finishRcaAssistFillTasks(@Param("instanceId") Long instanceId,
            @Param("nodeRound") Integer nodeRound, @Param("userIds") List<Long> userIds,
            @Param("actionCode") String actionCode, @Param("noticeRemark") String noticeRemark,
            @Param("legacyRemark") String legacyRemark, @Param("doneStatus") Integer doneStatus,
            @Param("pendingStatus") Integer pendingStatus, @Param("updateBy") String updateBy,
            @Param("taskRecordType") Integer taskRecordType,
            @Param("ccNoticeRecordType") Integer ccNoticeRecordType);

    /** 为已取消任务补充与实际办理任务一致的流转目标。 */
    int updateCancelledWorkflowTaskTarget(@Param("instanceId") Long instanceId,
            @Param("nodeRound") Integer nodeRound, @Param("toNodeCode") String toNodeCode,
            @Param("toNodeName") String toNodeName, @Param("taskStatus") Integer taskStatus,
            @Param("recordType") Integer recordType);
}
