package com.liangyu.system.mapper;

import com.liangyu.system.domain.SfNuclearQualityPlan;
import java.util.List;

public interface SfNuclearQualityPlanMapper
{
    List<SfNuclearQualityPlan> selectNuclearQualityPlanList(SfNuclearQualityPlan plan);

    SfNuclearQualityPlan selectNuclearQualityPlanById(Long planId);

    SfNuclearQualityPlan selectNuclearQualityPlanByIdForUpdate(Long planId);

    int insertNuclearQualityPlan(SfNuclearQualityPlan plan);

    int updateNuclearQualityPlan(SfNuclearQualityPlan plan);

    int deleteNuclearQualityPlanByIds(Long[] planIds);
}
