package com.liangyu.system.mapper;

import java.util.List;
import org.apache.ibatis.annotations.Param;
import com.liangyu.system.domain.SfComponentPlan;
import com.liangyu.system.domain.SfComponentPlanDetail;

/**
 * 部套件计划 Mapper。
 *
 * 功能职责：提供部套件月计划和工序明细的查询、新增、修改、删除和统计刷新能力。
 * 输入：月计划实体、明细实体、计划ID、明细ID和当前操作人。
 * 输出：月计划、明细列表或数据库影响行数。
 * 约束：业务校验和错误提示由 Service 层处理，Mapper 只表达持久化操作。
 *
 * @author codex
 */
public interface SfComponentPlanMapper
{
    List<SfComponentPlan> selectComponentPlanList(SfComponentPlan plan);

    SfComponentPlan selectComponentPlanById(Long planId);

    SfComponentPlan selectComponentPlanByMonth(String planMonth);

    int insertComponentPlan(SfComponentPlan plan);

    int updateComponentPlan(SfComponentPlan plan);

    int deleteComponentPlanByIds(Long[] planIds);

    List<SfComponentPlanDetail> selectComponentPlanDetailList(SfComponentPlanDetail detail);

    SfComponentPlanDetail selectComponentPlanDetailById(Long detailId);

    SfComponentPlanDetail selectComponentPlanDetailByUniqueKey(SfComponentPlanDetail detail);

    int insertComponentPlanDetail(SfComponentPlanDetail detail);

    int updateComponentPlanDetail(SfComponentPlanDetail detail);

    int deleteComponentPlanDetailByIds(Long[] detailIds);

    int deleteComponentPlanDetailByPlanIds(Long[] planIds);

    int deleteComponentPlanDetailByPlanId(Long planId);

    int refreshComponentPlanStats(@Param("planId") Long planId, @Param("updateBy") String updateBy);
}
