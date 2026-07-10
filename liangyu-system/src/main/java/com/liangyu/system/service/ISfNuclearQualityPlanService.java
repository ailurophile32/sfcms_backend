package com.liangyu.system.service;

import com.liangyu.system.domain.SfNuclearQualityPlan;
import com.alibaba.fastjson2.JSONObject;
import org.springframework.web.multipart.MultipartFile;
import java.util.List;

public interface ISfNuclearQualityPlanService
{
    List<SfNuclearQualityPlan> selectNuclearQualityPlanList(SfNuclearQualityPlan plan);

    SfNuclearQualityPlan selectNuclearQualityPlanById(Long planId);

    JSONObject selectNuclearQualityPlanOptions();

    SfNuclearQualityPlan insertNuclearQualityPlan(SfNuclearQualityPlan plan, String operName);

    int updateNuclearQualityPlan(SfNuclearQualityPlan plan, String operName);

    SfNuclearQualityPlan copyNuclearQualityPlan(Long planId, String operName);

    SfNuclearQualityPlan submitNuclearQualityPlan(Long planId, SfNuclearQualityPlan plan, String operName);

    SfNuclearQualityPlan rejectNuclearQualityPlan(Long planId, SfNuclearQualityPlan plan, String operName);

    JSONObject importProcessRows(MultipartFile file, Integer templateType);

    int deleteNuclearQualityPlanByIds(Long[] planIds);
}
