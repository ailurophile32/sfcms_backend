package com.liangyu.system.mapper;

import java.util.List;
import java.util.Map;
import org.apache.ibatis.annotations.Param;
import com.liangyu.system.domain.SfInternalWitnessPlan;

/**
 * 厂内见证计划 Mapper。
 *
 * 功能职责：提供厂内见证计划主表查询、写入、软删除、附件和来源候选查询。
 * 输入：计划实体、计划ID集合、来源筛选条件和当前操作人。
 * 输出：计划列表、详情、候选快照或数据库影响行数。
 * 约束：列表查询只使用 sf_internal_witness_plan 快照字段，不 join 来源业务表。
 */
public interface SfInternalWitnessPlanMapper
{

    /** 从来源成员直接定位并锁定完整来源批次，省去一次未锁定的锚点读取。 */
    List<SfInternalWitnessPlan> selectSourceBatchPlansForUpdate(@org.apache.ibatis.annotations.Param("planId") Long planId);
    List<SfInternalWitnessPlan> selectInternalWitnessPlanList(SfInternalWitnessPlan plan);

    /** 同次读取列表字典、有效负责人昵称和原引用版本；复用各单项查询的条件与排序。 */
    String selectListReadContext(@Param("workAreaType") String workAreaType,
            @Param("planProcessType") String planProcessType, @Param("witnessPointType") String witnessPointType,
            @Param("userIds") List<Long> userIds, @Param("sourcePlanIds") List<Long> sourcePlanIds,
            @Param("planIds") List<Long> planIds, @Param("instanceIds") List<Long> instanceIds,
            @Param("formKey") Integer formKey, @Param("menuId") Long menuId, @Param("userId") Long userId);

    SfInternalWitnessPlan selectInternalWitnessPlanById(Long planId);

    /** 同一 SQL 快照读取详情关联单据及启用字典，保留原单项查询契约。 */
    String selectDetailReadContext(@Param("internalPlanId") Long internalPlanId,
            @Param("workAreaType") String workAreaType, @Param("planProcessType") String planProcessType,
            @Param("witnessPointType") String witnessPointType);

    /** 同工号、同来源版本的有效计划，供下达完整前序校验；不依赖列表权限或分页。 */
    List<SfInternalWitnessPlan> selectNuclearSequencePlans(@Param("sourcePlanId") Long sourcePlanId, @Param("jobNo") String jobNo);

    SfInternalWitnessPlan selectInternalWitnessPlanByIdForUpdate(Long planId);

    SfInternalWitnessPlan selectInternalWitnessPlanByActiveKey(String activeKey);

    /** 复用有效记录工号索引，四字段规范化比较由服务层完成。 */
    List<SfInternalWitnessPlan> selectActiveInternalWitnessPlansByJobNo(String jobNo);

    /** 同一次批量创建集中读取全部工号的有效记录，仍按原业务判重字段逐项比较。 */
    List<SfInternalWitnessPlan> selectActiveInternalWitnessPlansByJobNos(@Param("jobNos") List<String> jobNos);

    /** 一次写入已逐项校验的计划，按有效键返回各自主键，供同事务通知和来源联动使用。 */
    List<SfInternalWitnessPlan> insertInternalWitnessPlans(@Param("plans") List<SfInternalWitnessPlan> plans);


    /** 统计工号下全部未删除计划，用于满意度提醒的全量完成判定。 */
    int countActiveInternalWitnessPlansByJobNo(@Param("jobNo") String jobNo);

    /** 统计工号下尚未手工关闭的未删除计划。 */
    int countIncompleteInternalWitnessPlansByJobNo(@Param("jobNo") String jobNo,
            @Param("completedStatus") Integer completedStatus);

    /** 读取完整固定批次，写操作逐行按ID顺序加锁。 */
    List<SfInternalWitnessPlan> selectBatchPlans(@Param("batchId") String batchId);

    /** 仅允许未组批计划首次绑定，禁止覆盖已存在的批次关系。 */
    int assignBatch(@Param("planId") Long planId, @Param("batchId") String batchId);

    int insertInternalWitnessPlan(SfInternalWitnessPlan plan);

    int updateInternalWitnessPlan(SfInternalWitnessPlan plan);

    /** 仅写回流程推进维护的实例、状态和兼容旧确认节点允许校正的日期。 */
    int updateWorkflowState(SfInternalWitnessPlan plan);

    int softDeleteInternalWitnessPlanByIds(@Param("planIds") Long[] planIds, @Param("updateBy") String updateBy);

    int updateAttachmentJson(@Param("planId") Long planId, @Param("attachmentJson") String attachmentJson,
            @Param("updateBy") String updateBy);

    /** 查询目标模板是否被本次选择之外的未删除厂内见证计划引用。 */
    int countActivePlansByTemplateIdExcluding(@Param("templateId") Long templateId, @Param("planIds") Long[] planIds);

    List<SfInternalWitnessPlan> selectNuclearPlanOptions(@Param("filter") String filter,
            @Param("completedStatus") Integer completedStatus, @Param("pageSize") Integer pageSize,
            @Param("offset") Long offset, @Param("projectName") String projectName);

    List<Map<String, Object>> selectNuclearProjectOptions(@Param("filter") String filter,
            @Param("completedStatus") Integer completedStatus, @Param("pageSize") Integer pageSize,
            @Param("offset") Long offset);

    SfInternalWitnessPlan selectNuclearPlanSnapshot(@Param("sourcePlanId") Long sourcePlanId);

    /** 按原来源 ID 一次读取版本，包含已升版的历史来源，不限定最新版或审批状态。 */
    List<SfInternalWitnessPlan> selectNuclearPlanRevisions(@Param("sourcePlanIds") List<Long> sourcePlanIds);

    String selectNuclearPlanFormJson(@Param("sourcePlanId") Long sourcePlanId);

    /**
     * 按工号查询最新有效监造协议台账负责人快照。
     *
     * @param jobNo 工号
     * @return 台账负责人姓名快照，不存在时返回 null
     */
    String selectAgreementOwnerNameByJobNo(@Param("jobNo") String jobNo);

    List<SfInternalWitnessPlan> selectDispatchJobOptions(@Param("filter") String filter,
            @Param("pageSize") Integer pageSize, @Param("offset") Long offset);

    List<SfInternalWitnessPlan> selectDispatchPointOptions(@Param("jobNo") String jobNo);

    /** 按工号读取监造协议候选匹配所需的生产调度和部套件有效明细。 */
    List<SfInternalWitnessPlan> selectAgreementRelatedPlanRows(@Param("jobNo") String jobNo);

    /**
     * 查询生产调度计划和部套件计划中的工号下拉选项。
     *
     * @param filter 工号关键字
     * @return 工号、选项值和来源标签
     */
    List<Map<String, Object>> selectJobOptions(@Param("filter") String filter,
            @Param("pageSize") Integer pageSize, @Param("offset") Long offset);
}
