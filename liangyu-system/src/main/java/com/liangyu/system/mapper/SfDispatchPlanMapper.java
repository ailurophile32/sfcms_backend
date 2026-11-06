package com.liangyu.system.mapper;

import java.util.List;
import org.apache.ibatis.annotations.Param;
import com.liangyu.system.domain.SfDispatchPlan;
import com.liangyu.system.domain.SfDispatchPlanDetail;

/**
 * 生产调度计划 Mapper。
 *
 * 功能职责：提供生产调度计划台账和制造作业明细的查询、新增、修改、软删除和统计刷新能力。
 * 输入：台账实体、明细实体、计划ID、明细ID和当前操作人。
 * 输出：计划台账、明细列表或数据库影响行数。
 * 约束：重复导入、引用校验和只读字段保护由 Service 层统一处理。
 *
 * @author codex
 */
public interface SfDispatchPlanMapper
{
    List<SfDispatchPlan> selectDispatchPlanList(SfDispatchPlan plan);

    SfDispatchPlan selectDispatchPlanById(Long planId);

    SfDispatchPlan selectDispatchPlanByCycleAndTitle(@Param("planCycle") String planCycle,
            @Param("meetingTitle") String meetingTitle);

    int insertDispatchPlan(SfDispatchPlan plan);

    int updateDispatchPlan(SfDispatchPlan plan);

    int softDeleteDispatchPlanByIds(@Param("planIds") Long[] planIds, @Param("updateBy") String updateBy);

    List<SfDispatchPlanDetail> selectDispatchPlanDetailList(SfDispatchPlanDetail detail);

    /** 当前计划与其他列条件下的去重筛选候选，不读取全量业务行。 */
    List<java.util.Map<String, String>> selectDispatchPlanDetailFilterOptions(SfDispatchPlanDetail detail);

    SfDispatchPlanDetail selectDispatchPlanDetailById(Long detailId);

    int insertDispatchPlanDetail(SfDispatchPlanDetail detail);

    int updateDispatchPlanDetail(SfDispatchPlanDetail detail);

    int softDeleteDispatchPlanDetailByIds(@Param("detailIds") Long[] detailIds, @Param("updateBy") String updateBy);

    int softDeleteDispatchPlanDetailByPlanIds(@Param("planIds") Long[] planIds, @Param("updateBy") String updateBy);

    /** 查询仍关联厂内见证计划的生产调度计划数量。 */
    int countActiveInternalWitnessPlansBySourcePlanId(@Param("planId") Long planId);

    /** 查询仍关联厂内见证计划的生产调度明细数量。 */
    int countActiveInternalWitnessPlansBySourceDetailId(@Param("detailId") Long detailId);

    int refreshDispatchPlanStats(@Param("planId") Long planId, @Param("updateBy") String updateBy);

    int updateWitnessPlanStatusByDetailIds(@Param("detailIds") Long[] detailIds,
            @Param("witnessPlanStatus") Integer witnessPlanStatus, @Param("updateBy") String updateBy);
}
