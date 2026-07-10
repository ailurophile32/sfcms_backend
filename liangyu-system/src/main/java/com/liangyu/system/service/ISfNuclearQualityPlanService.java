package com.liangyu.system.service;

import com.liangyu.system.domain.SfNuclearQualityPlan;
import com.alibaba.fastjson2.JSONObject;
import org.springframework.web.multipart.MultipartFile;
import java.util.List;

public interface ISfNuclearQualityPlanService
{
    List<SfNuclearQualityPlan> selectNuclearQualityPlanList(SfNuclearQualityPlan plan);

    SfNuclearQualityPlan selectNuclearQualityPlanById(Long planId, Long userId, boolean admin);

    JSONObject selectWorkflowHistory(Long planId);

    JSONObject selectNuclearQualityPlanOptions();

    SfNuclearQualityPlan insertNuclearQualityPlan(SfNuclearQualityPlan plan, String operName, Long userId, boolean admin);

    int updateNuclearQualityPlan(SfNuclearQualityPlan plan, String operName, Long userId, boolean admin);

    SfNuclearQualityPlan copyNuclearQualityPlan(Long planId, String operName, Long userId, boolean admin);

    SfNuclearQualityPlan submitNuclearQualityPlan(Long planId, SfNuclearQualityPlan plan, String operName,
            Long userId, boolean admin);

    SfNuclearQualityPlan rejectNuclearQualityPlan(Long planId, SfNuclearQualityPlan plan, String operName,
            Long userId, boolean admin);

    JSONObject importProcessRows(MultipartFile file, Integer templateType);

    int deleteNuclearQualityPlanByIds(Long[] planIds);
}
