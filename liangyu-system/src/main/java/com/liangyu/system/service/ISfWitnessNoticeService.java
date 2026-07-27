package com.liangyu.system.service;

import com.alibaba.fastjson2.JSONObject;
import com.liangyu.system.domain.SfInternalWitnessPlan;
import com.liangyu.system.domain.SfWitnessNotice;
import com.liangyu.system.domain.vo.SfWitnessNoticeExportVo;
import java.util.List;

public interface ISfWitnessNoticeService
{
    JSONObject selectWitnessNoticeMeta(boolean includeWorkflow, Long userId);

    List<SfWitnessNotice> selectWitnessNoticeList(SfWitnessNotice notice);

    List<SfWitnessNoticeExportVo> selectWitnessNoticeExportList(SfWitnessNotice notice);

    List<SfInternalWitnessPlan> selectCandidateInternalWitnessPlanList(SfInternalWitnessPlan plan);

    SfWitnessNotice selectWitnessNoticeById(Long noticeId, Long userId);

    JSONObject selectWorkflowHistory(Long noticeId);

    SfWitnessNotice createFromInternalPlan(Long planId, String operName, Long userId);

    /** Creates or opens a notice from the internal witness workflow notice node and completes that node. */
    SfWitnessNotice createFromInternalPlanWorkflowTask(Long planId, String operName, Long userId);

    int updateWitnessNotice(SfWitnessNotice notice, String operName, Long userId);

    SfWitnessNotice copyWitnessNotice(Long noticeId, String operName, Long userId);

    SfWitnessNotice submitWitnessNotice(Long noticeId, SfWitnessNotice notice, String operName, Long userId);

    SfWitnessNotice terminateWitnessNotice(Long noticeId, SfWitnessNotice notice, String operName, Long userId);

    int deleteWitnessNoticeByIds(Long[] noticeIds, String operName);
}
