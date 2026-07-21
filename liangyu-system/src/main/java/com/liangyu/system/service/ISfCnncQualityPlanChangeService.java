package com.liangyu.system.service;

import com.alibaba.fastjson2.JSONObject;
import com.liangyu.system.domain.SfCnncQualityPlanChange;
import com.liangyu.system.domain.SfNuclearQualityPlan;
import com.liangyu.system.domain.vo.SfCnncQualityPlanChangeExportVo;
import java.util.List;

/** 中核质量计划变更单业务服务，负责源计划继承、表单保存和通用流程衔接。 */
public interface ISfCnncQualityPlanChangeService
{
    /** 查询变更单列表并补充当前流程摘要。 */
    List<SfCnncQualityPlanChange> selectCnncQualityPlanChangeList(SfCnncQualityPlanChange change);

    /** Export the current change-list query as spreadsheet rows. */
    List<SfCnncQualityPlanChangeExportVo> selectCnncQualityPlanChangeExportList(SfCnncQualityPlanChange change);

    /** 查询可选中核质量计划来源。 */
    List<SfNuclearQualityPlan> selectCnncSourcePlanList(SfNuclearQualityPlan plan);

    /** 查询详情并计算当前用户是否可办理。 */
    SfCnncQualityPlanChange selectCnncQualityPlanChangeById(Long changeId, Long userId);

    /** 查询任务历史和只追加流程日志。 */
    JSONObject selectWorkflowHistory(Long changeId);

    /** 返回状态、阶段和当前用户初始办理权限。 */
    JSONObject selectCnncQualityPlanChangeOptions(Long userId);

    /** 新增草稿并从源中核质量计划继承名称和编号。 */
    SfCnncQualityPlanChange insertCnncQualityPlanChange(SfCnncQualityPlanChange change, String operName, Long userId);

    /** 更新当前用户有权编辑的变更单。 */
    int updateCnncQualityPlanChange(SfCnncQualityPlanChange change, String operName, Long userId);

    /** 复制为不带流程实例的新草稿。 */
    SfCnncQualityPlanChange copyCnncQualityPlanChange(Long changeId, String operName, Long userId);

    /** 保存本阶段内容并发起或推进通用流程。 */
    SfCnncQualityPlanChange submitCnncQualityPlanChange(Long changeId, SfCnncQualityPlanChange change, String operName,
            Long userId);

    /** 保存退回意见并将流程退回上一节点。 */
    SfCnncQualityPlanChange rejectCnncQualityPlanChange(Long changeId, SfCnncQualityPlanChange change, String operName,
            Long userId);

    /** 仅允许逻辑删除尚未批准的变更单。 */
    int deleteCnncQualityPlanChangeByIds(Long[] changeIds);
}
