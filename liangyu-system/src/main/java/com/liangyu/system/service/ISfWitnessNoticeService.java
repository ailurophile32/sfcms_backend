package com.liangyu.system.service;

import com.alibaba.fastjson2.JSONObject;
import com.liangyu.system.domain.SfWitnessNotice;
import com.liangyu.system.domain.vo.SfWitnessNoticeCandidatePlan;
import com.liangyu.system.domain.vo.SfWitnessNoticeCurrentViewExportRequest;
import com.liangyu.system.domain.vo.SfWitnessNoticeExportVo;
import jakarta.servlet.http.HttpServletResponse;
import java.util.List;

public interface ISfWitnessNoticeService
{
    JSONObject uploadProjectManagerSupplement(Long noticeId, Long userId, String username,
            org.springframework.web.multipart.MultipartFile file);

    SfWitnessNotice saveProjectManagerSupplement(Long noticeId, JSONObject body, String username, Long userId);

    SfWitnessNotice addProjectManagerSupplementAttachment(Long noticeId, JSONObject body, String username, Long userId);

    SfWitnessNotice removeProjectManagerSupplementAttachment(Long noticeId, JSONObject body, String username, Long userId);

    /** 不占号、不落库的重发草稿。 */
    SfWitnessNotice prepareReissue(Long noticeId, Long userId);
    /** 重发草稿附带当前用户的首节点提交动作，仍不占号、不落库。 */
    SfWitnessNotice prepareReissue(Long noticeId, Long userId, boolean hasDraftSubmitPermission);
    /** 保存重发通知并关联上一版本。 */
    SfWitnessNotice reissue(Long noticeId, SfWitnessNotice incoming, String operator, Long userId);
    /** 预览重发通知的首次提交，不生成通知或流程实例。 */
    JSONObject previewReissueSubmit(Long noticeId, Long userId, boolean hasDraftSubmitPermission);
    /** 同一事务内生成重发通知并首次提交，任一步失败都不留下新通知。 */
    SfWitnessNotice reissueAndSubmit(Long noticeId, SfWitnessNotice incoming, String operator, Long userId,
            boolean hasDraftSubmitPermission);
    /** 查询同一通知的业务版本，原始表单和流程仍通过单张详情读取。 */
    List<SfWitnessNotice> selectVersions(Long noticeId);
    /** 只读合并当前节点允许编辑的屏幕字段，供文档生成使用，不占号、不写库。 */
    SfWitnessNotice prepareDocumentNotice(SfWitnessNotice incoming, String username, Long userId,
            boolean hasDraftMenuPermission);

    /** 当前执行节点办理人上传现场资料，返回待保存附件回执。 */
    JSONObject uploadSiteMaterial(Long noticeId, Long userId, String username,
            org.springframework.web.multipart.MultipartFile file);

    /** 当前执行办理人按编号查询报告并生成固定版本副本。 */
    JSONObject queryMeteringReport(Long noticeId, Long userId, String username, String gaugeNo);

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

    /** 查询可创建见证通知的厂内、供方统一候选计划。 */
    List<SfWitnessNoticeCandidatePlan> selectCandidateWitnessPlanList(SfWitnessNoticeCandidatePlan plan);

    SfWitnessNotice selectWitnessNoticeById(Long noticeId, Long userId);

    /** 日志关联查看可只读单张；既有入口默认展开完整批次。 */
    SfWitnessNotice selectWitnessNoticeById(Long noticeId, Long userId, boolean expandBatch);

    JSONObject selectWorkflowHistory(Long noticeId);

    SfWitnessNotice createFromInternalPlan(Long planId, String operName, Long userId);

    /** 从已有终态通知的厂内计划当前值重新创建一张通知单。 */
    SfWitnessNotice reopenFromInternalPlan(Long planId, String operName, Long userId);

    /** 从厂内计划待发通知单节点按计划当前值创建新草稿，并在同一事务完成来源节点。 */
    SfWitnessNotice createFromInternalPlanWorkflowTask(Long planId, SfWitnessNotice incoming, String operName, Long userId);

    /** 待办只读预填，未保存退出不产生通知记录。 */
    JSONObject prepareFromInternalPlanWorkflowTask(Long planId, String operName, Long userId);

    /** 预览未落库通知的首次提交。 */
    JSONObject previewInternalPlanWorkflowTaskSubmit(Long planId, Long userId);

    /** 原子生成通知、首次提交并办结来源待办。 */
    SfWitnessNotice submitFromInternalPlanWorkflowTask(Long planId, SfWitnessNotice incoming, String operName, Long userId);

    /** 按供方见证计划当前版本幂等创建或返回有效通知草稿。 */
    SfWitnessNotice createFromSupplierPlan(Long planId, String operName, Long userId);

    int updateWitnessNotice(SfWitnessNotice notice, String operName, Long userId, boolean hasDraftMenuPermission);

    SfWitnessNotice copyWitnessNotice(Long noticeId, String operName, Long userId);

    SfWitnessNotice operateProjectManagerInvitation(Long noticeId, JSONObject body, String action,
            String operName, Long userId);

    /** Links an unstarted copied draft back to one available internal witness plan point. */
    SfWitnessNotice linkSupplierWitnessPlan(Long noticeId, Long planId, String operName, Long userId);

    SfWitnessNotice linkInternalWitnessPlan(Long noticeId, Long planId, String operName, Long userId,
            boolean hasDraftMenuPermission);

    SfWitnessNotice submitWitnessNotice(Long noticeId, SfWitnessNotice notice, String operName, Long userId,
            boolean hasDraftSubmitPermission);

    /** Previews the target node and assignees before submitting the current witness notice node. */
    JSONObject previewWitnessNoticeSubmit(Long noticeId, Long userId, boolean hasDraftSubmitPermission);

    JSONObject previewWitnessNoticeSubmit(Long noticeId, SfWitnessNotice incoming, Long userId, boolean hasDraftSubmitPermission);

    /** Saves the current form and rolls an allowed approval node back to its immediate predecessor. */
    SfWitnessNotice rejectWitnessNotice(Long noticeId, SfWitnessNotice notice, String operName, Long userId);

    /** Rolls the current workflow node back to a configured historical node. */
    SfWitnessNotice rollbackWitnessNotice(Long noticeId, SfWitnessNotice notice, String operName, Long userId);

    /** Withdraws the running workflow to the previous node when the current user handled that previous node. */
    SfWitnessNotice withdrawWitnessNotice(Long noticeId, SfWitnessNotice notice, String operName, Long userId);

    SfWitnessNotice terminateWitnessNotice(Long noticeId, SfWitnessNotice notice, String operName, Long userId);

    int deleteWitnessNoticeByIds(Long[] noticeIds, String operName, Long userId);
    /** 三个建单入口的只读批次准备，非批量来源返回null。 */
    com.alibaba.fastjson2.JSONObject prepareBatchNotices(Long planId, String operator, Long userId, boolean reopen);

    /** 按完整成员、版本与逐单运行权限执行原子批次操作。 */
    SfWitnessNotice operateBatchNotices(Long noticeId, SfWitnessNotice incoming, String action,
            String operator, Long userId, boolean draftPermission);
}
