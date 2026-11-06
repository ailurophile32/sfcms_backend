package com.liangyu.system.service;

import com.alibaba.fastjson2.JSONObject;
import com.liangyu.system.domain.SfCnncQualityPlanChange;
import com.liangyu.system.domain.SfNuclearQualityPlan;
import com.liangyu.system.domain.vo.SfCnncQualityPlanChangeCurrentViewExportRequest;
import com.liangyu.system.domain.vo.SfCnncQualityPlanChangeExportVo;
import jakarta.servlet.http.HttpServletResponse;
import java.util.List;

/** 中核质量计划变更单业务服务，负责源计划继承、表单保存和通用流程衔接。 */
public interface ISfCnncQualityPlanChangeService
{
    /** 查询变更单列表；详情快照和流程审批权限只在详情/办理路径补充。 */
    List<SfCnncQualityPlanChange> selectCnncQualityPlanChangeList(SfCnncQualityPlanChange change);

    /** Export the current change-list query as spreadsheet rows. */
    List<SfCnncQualityPlanChangeExportVo> selectCnncQualityPlanChangeExportList(SfCnncQualityPlanChange change);

    /**
     * 将全部匹配或所选中核质量计划变更单导出为附录 5 格式的 Word。
     *
     * @param response HTTP响应
     * @param request 当前视图、范围、筛选和排序参数
     */
    void exportCurrentView(HttpServletResponse response, SfCnncQualityPlanChangeCurrentViewExportRequest request);

    /** 查询可选中核质量计划来源。 */
    List<SfNuclearQualityPlan> selectCnncSourcePlanList(SfNuclearQualityPlan plan);

    /** 查询详情并计算当前用户是否可办理。 */
    SfCnncQualityPlanChange selectCnncQualityPlanChangeById(Long changeId, Long userId);

    /** 查询任务历史和只追加流程日志。 */
    JSONObject selectWorkflowHistory(Long changeId);

    /** 返回列表状态选项；新建弹窗需要流程节点时再显式加载。 */
    JSONObject selectCnncQualityPlanChangeOptions(boolean includeWorkflow, Long userId);

    /** 新增草稿并从源中核质量计划继承名称和编号。 */
    SfCnncQualityPlanChange insertCnncQualityPlanChange(SfCnncQualityPlanChange change, String operName, Long userId);

    /** 更新当前用户有权编辑的变更单。 */
    int updateCnncQualityPlanChange(SfCnncQualityPlanChange change, String operName, Long userId);

    /** 准备不带主键、编号、流程和审计信息的未落库复制草稿。 */
    SfCnncQualityPlanChange copyCnncQualityPlanChange(Long changeId, String operName, Long userId);

    /** 保存本阶段内容并发起或推进通用流程。 */
    SfCnncQualityPlanChange submitCnncQualityPlanChange(Long changeId, SfCnncQualityPlanChange change, String operName,
            Long userId, boolean hasDraftSubmitPermission);

    /** 预览提交后将到达的待办节点和办理人。 */
    JSONObject previewCnncQualityPlanChangeSubmit(Long changeId, Long userId, boolean hasDraftSubmitPermission);

    /** 保存退回意见并将流程退回上一节点。 */
    SfCnncQualityPlanChange rejectCnncQualityPlanChange(Long changeId, SfCnncQualityPlanChange change, String operName,
            Long userId);

    /** 按当前节点回退配置回退到指定历史节点。 */
    SfCnncQualityPlanChange rollbackCnncQualityPlanChange(Long changeId, SfCnncQualityPlanChange change, String operName,
            Long userId);

    /** Withdraws the running workflow to the previous node when the current user handled that previous node. */
    SfCnncQualityPlanChange withdrawCnncQualityPlanChange(Long changeId, SfCnncQualityPlanChange change,
            String operName, Long userId);

    /** 流程管理员填写原因后终止非首尾节点的变更单流程。 */
    SfCnncQualityPlanChange terminateCnncQualityPlanChange(Long changeId, SfCnncQualityPlanChange change,
            String operName, Long userId);

    /** 仅允许逻辑删除未关闭且未异常终止的变更单。 */
    int deleteCnncQualityPlanChangeByIds(Long[] changeIds);
}
