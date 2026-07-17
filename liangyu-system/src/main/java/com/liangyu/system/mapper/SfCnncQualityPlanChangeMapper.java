package com.liangyu.system.mapper;

import com.liangyu.system.domain.SfCnncQualityPlanChange;
import com.liangyu.system.domain.SfNuclearQualityPlan;
import java.util.List;

/** 中核质量计划变更单业务表的数据访问接口。 */
public interface SfCnncQualityPlanChangeMapper
{
    /** 查询变更单分页列表。 */
    List<SfCnncQualityPlanChange> selectCnncQualityPlanChangeList(SfCnncQualityPlanChange change);

    /** 查询可作为变更来源的中核质量计划。 */
    List<SfNuclearQualityPlan> selectCnncSourcePlanList(SfNuclearQualityPlan plan);

    /** 按主键查询变更单。 */
    SfCnncQualityPlanChange selectCnncQualityPlanChangeById(Long changeId);

    /** 流程办理前加行锁读取业务单，防止阶段并发推进。 */
    SfCnncQualityPlanChange selectCnncQualityPlanChangeByIdForUpdate(Long changeId);

    /** 统计同一源质量计划已创建的未删除变更单数量。 */
    int countChangeBySourcePlanId(Long sourcePlanId);

    /** 新增变更单草稿。 */
    int insertCnncQualityPlanChange(SfCnncQualityPlanChange change);

    /** 更新变更单和流程摘要字段。 */
    int updateCnncQualityPlanChange(SfCnncQualityPlanChange change);

    /** 批量逻辑删除变更单。 */
    int deleteCnncQualityPlanChangeByIds(Long[] changeIds);
}
