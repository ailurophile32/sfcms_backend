package com.liangyu.system.mapper;

import java.util.List;
import java.util.Map;
import org.apache.ibatis.annotations.Param;
import com.liangyu.system.domain.SfInternalWitnessPlan;
import com.liangyu.system.domain.SfWorkContact;
import com.liangyu.system.domain.vo.WorkContactDeptHeadPreview.UserSummary;
import com.liangyu.system.domain.vo.SfWorkContactCandidate;
import com.liangyu.system.domain.vo.SfStatisticsCategoryCount;

/**
 * 工作联系单 Mapper。
 *
 * 功能职责：提供工作联系单草稿的查询、写入和厂内项目候选查询。
 * 输入：草稿查询条件、草稿实体或项目工号与项目名称。
 * 输出：草稿、项目候选或数据库影响行数。
 * 约束：项目候选只读取未删除、未撤回的厂内见证计划。
 */
public interface SfWorkContactMapper
{
    String selectDeptHeadMemory(Long deptId);

    List<UserSummary> selectEligibleDeptHeads(
            @Param("ids") List<Long> ids);

    int updateDeptHeadSnapshot(SfWorkContact contact);

    int rememberDeptHeads(@Param("deptId") Long deptId, @Param("json") String json,
            @Param("operator") String operator, @Param("userId") Long userId);

    /** 查询未删除草稿列表；输入搜索条件，输出台账行，约束为不读取软删除数据。 */
    List<SfWorkContact> selectWorkContactList(SfWorkContact contact);

    /** 统计看板：发起日期区间内按主体、问题分类、发起月份分组的可见联系单数量。 */
    List<SfStatisticsCategoryCount> selectWorkContactSubmitCounts(SfWorkContact contact);

    /** 查询草稿详情；输入主键，输出草稿，约束为不读取软删除数据。 */
    SfWorkContact selectWorkContactById(Long contactId);

    /** 锁定并查询草稿；输入主键，输出草稿，约束为调用方须处于事务中。 */
    SfWorkContact selectWorkContactByIdForUpdate(Long contactId);

    /** 校验当前用户是否可读取指定联系单；输入身份快照及服务端可见性参数，输出可见记录数。 */
    int countVisibleWorkContact(@Param("contactId") Long contactId,
            @Param("currentUsername") String currentUsername,
            @Param("currentUserId") Long currentUserId,
            @Param("currentUserAdmin") Boolean currentUserAdmin,
            @Param("params") Map<String, Object> params);

    /** 新增草稿；输入已完成校验的实体，输出受影响行数，约束为由数据库回填主键。 */
    int insertWorkContact(SfWorkContact contact);

    /** 原子插入已校验草稿，返回数据库分配的主键与编号供调用方关联，不依赖返回顺序。 */
    List<SfWorkContact> insertWorkContacts(@Param("rows") List<SfWorkContact> rows);

    /** 更新草稿；输入已锁定的实体，输出受影响行数，约束为仅更新未删除数据。 */
    int updateWorkContact(SfWorkContact contact);

    /** 创建电气通草稿后写入已由服务端校验过的反馈附件，不改变草稿版本。 */
    int updateFeedbackAttachmentJson(@Param("contactId") Long contactId,
            @Param("feedbackAttachmentJson") String feedbackAttachmentJson,
            @Param("updateBy") String updateBy);

    /** 软删除未发起草稿；输入已锁定的草稿和操作人，输出影响行数，约束为保留业务表及审计数据。 */
    int softDeleteWorkContact(SfWorkContact contact);

    /**
     * 更新流程办理产生的业务附件和并发版本；输入已锁定联系单，输出受影响行数，
     * 约束为不维护办理人、办理时间、意见或独立状态。
     */
    int updateWorkContactProcessing(SfWorkContact contact);

    /** 校验有效厂内项目；输入工号和项目名，输出匹配数量，约束为排除删除和撤回计划。 */
    int countActiveInternalProject(@Param("jobNo") String jobNo, @Param("projectName") String projectName);

    /** 校验供方项目来源；未删除计划均有效，包括执行完毕的计划。 */
    int countActiveSupplierProject(@Param("jobNo") String jobNo, @Param("projectName") String projectName);

    /** 查询供方项目远程候选，按工号和项目名称去重、分页并优先补回已选值。 */
    List<SfWorkContact> selectSupplierProjectOptionPage(@Param("filter") String filter,
            @Param("selectedValue") String selectedValue, @Param("offset") long offset, @Param("pageSize") int pageSize);

    /** 查询项目候选；输入过滤词，输出去重工号与项目名，约束为允许已完成计划。 */
    List<SfWorkContact> selectInternalProjectOptions(@Param("filter") String filter);

    /** 查询项目远程候选；输入搜索词、已选值和分页，输出去重工号与项目名。 */
    List<SfWorkContact> selectInternalProjectOptionPage(@Param("filter") String filter,
            @Param("selectedValue") String selectedValue, @Param("offset") long offset, @Param("pageSize") int pageSize);

    /** 精确匹配工号的未删除计划候选；搜索、分页和已选ID补回均不可越过工号限制。 */
    List<SfInternalWitnessPlan> selectInternalPlanOptionPage(@Param("jobNo") String jobNo,
            @Param("keyword") String keyword,
            @Param("selectedValue") Long selectedValue, @Param("offset") long offset, @Param("pageSize") int pageSize);

    /** 查询厂内见证计划详情页的全部未删除关联工作联系单。 */
    List<Map<String, Object>> selectLinkedWorkContactsByInternalPlanId(@Param("internalPlanId") Long internalPlanId);

    /** 查询可供电气通记录人工关联的既有联系单；仅返回未删除记录的最小辨识信息。 */
    List<SfWorkContactCandidate> selectContactCandidates(@Param("contactScope") Integer contactScope,
            @Param("jobNo") String jobNo, @Param("workflowRunningStatus") Integer workflowRunningStatus,
            @Param("workflowCompletedStatus") Integer workflowCompletedStatus,
            @Param("workflowTerminatedStatus") Integer workflowTerminatedStatus,
            @Param("workflowCancelledStatus") Integer workflowCancelledStatus,
            @Param("workflowDraftLabel") String workflowDraftLabel,
            @Param("workflowProcessingLabel") String workflowProcessingLabel,
            @Param("workflowClosedLabel") String workflowClosedLabel,
            @Param("workflowTerminatedLabel") String workflowTerminatedLabel);

    /** 查询电气通人工关联的既有联系单远程候选，按工号限定并支持分页搜索。 */
    List<SfWorkContactCandidate> selectContactCandidateOptions(@Param("contactScope") Integer contactScope,
            @Param("jobNo") String jobNo, @Param("keyword") String keyword,
            @Param("selectedIds") List<Long> selectedIds, @Param("offset") long offset, @Param("pageSize") int pageSize,
            @Param("workflowRunningStatus") Integer workflowRunningStatus,
            @Param("workflowCompletedStatus") Integer workflowCompletedStatus,
            @Param("workflowTerminatedStatus") Integer workflowTerminatedStatus,
            @Param("workflowCancelledStatus") Integer workflowCancelledStatus,
            @Param("workflowDraftLabel") String workflowDraftLabel,
            @Param("workflowProcessingLabel") String workflowProcessingLabel,
            @Param("workflowClosedLabel") String workflowClosedLabel,
            @Param("workflowTerminatedLabel") String workflowTerminatedLabel);

    /** 查询电气通人工关联可选择的既有厂内单项目工号。 */
    List<SfWorkContact> selectDqtLinkJobOptions(@Param("filter") String filter);

    /** 查询电气通人工关联可选择的既有厂内单项目工号远程候选。 */
    List<SfWorkContact> selectDqtLinkJobOptionPage(@Param("filter") String filter,
            @Param("selectedValue") String selectedValue, @Param("offset") long offset, @Param("pageSize") int pageSize);
}
