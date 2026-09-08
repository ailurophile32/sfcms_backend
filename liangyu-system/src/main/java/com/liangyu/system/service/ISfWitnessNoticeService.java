package com.liangyu.system.service;

import com.alibaba.fastjson2.JSONObject;
import com.liangyu.system.domain.SfInternalWitnessPlan;
import com.liangyu.system.domain.SfWitnessNotice;
import com.liangyu.system.domain.vo.SfWitnessNoticeCurrentViewExportRequest;
import com.liangyu.system.domain.vo.SfWitnessNoticeExportVo;
import jakarta.servlet.http.HttpServletResponse;
import java.util.List;

public interface ISfWitnessNoticeService
{
    JSONObject selectWitnessNoticeMeta(boolean includeWorkflow, Long userId);

    List<SfWitnessNotice> selectWitnessNoticeList(SfWitnessNotice notice);

    List<SfWitnessNoticeExportVo> selectWitnessNoticeExportList(SfWitnessNotice notice);

    /**
     * 按当前可见列导出全部匹配或所选见证通知。
     *
     * @param response HTTP响应
     * @param request 当前视图、范围、筛选和排序参数
     */
    void exportCurrentView(HttpServletResponse response, SfWitnessNoticeCurrentViewExportRequest request);

    List<SfInternalWitnessPlan> selectCandidateInternalWitnessPlanList(SfInternalWitnessPlan plan);

    SfWitnessNotice selectWitnessNoticeById(Long noticeId, Long userId);

    JSONObject selectWorkflowHistory(Long noticeId);

    SfWitnessNotice createFromInternalPlan(Long planId, String operName, Long userId);

    /** 按供方见证计划当前版本幂等创建或返回有效通知草稿。 */
    SfWitnessNotice createFromSupplierPlan(Long planId, String operName, Long userId);

    /** Creates or opens a draft notice from the internal witness workflow notice node without advancing that source node. */
    SfWitnessNotice createFromInternalPlanWorkflowTask(Long planId, String operName, Long userId);

    int updateWitnessNotice(SfWitnessNotice notice, String operName, Long userId, boolean hasDraftMenuPermission);

    SfWitnessNotice copyWitnessNotice(Long noticeId, String operName, Long userId);

    /** Links an unstarted copied draft back to one available internal witness plan point. */
    SfWitnessNotice linkInternalWitnessPlan(Long noticeId, Long planId, String operName, Long userId,
            boolean hasDraftMenuPermission);

    SfWitnessNotice submitWitnessNotice(Long noticeId, SfWitnessNotice notice, String operName, Long userId,
            boolean hasDraftSubmitPermission);

    /** Previews the target node and assignees before submitting the current witness notice node. */
    JSONObject previewWitnessNoticeSubmit(Long noticeId, Long userId, boolean hasDraftSubmitPermission);

    /** Saves the current form and rolls an allowed approval node back to its immediate predecessor. */
    SfWitnessNotice rejectWitnessNotice(Long noticeId, SfWitnessNotice notice, String operName, Long userId);

    /** Rolls the current workflow node back to a configured historical node. */
    SfWitnessNotice rollbackWitnessNotice(Long noticeId, SfWitnessNotice notice, String operName, Long userId);

    /** Withdraws the running workflow to the previous node when the current user handled that previous node. */
    SfWitnessNotice withdrawWitnessNotice(Long noticeId, SfWitnessNotice notice, String operName, Long userId);

    SfWitnessNotice terminateWitnessNotice(Long noticeId, SfWitnessNotice notice, String operName, Long userId);

    int deleteWitnessNoticeByIds(Long[] noticeIds, String operName, Long userId);
}
