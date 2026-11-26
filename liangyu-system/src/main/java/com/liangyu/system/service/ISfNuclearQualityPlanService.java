package com.liangyu.system.service;

import com.liangyu.system.domain.SfNuclearQualityPlan;
import com.liangyu.system.domain.vo.SfNuclearQualityPlanUpgradeRequest;
import com.liangyu.system.domain.SfNuclearQualityPlanEditRecord;
import com.liangyu.system.domain.vo.SfNuclearQualityPlanExportVo;
import com.liangyu.system.domain.vo.SfNuclearQualityPlanCurrentViewExportRequest;
import jakarta.servlet.http.HttpServletResponse;
import com.alibaba.fastjson2.JSONObject;
import org.springframework.web.multipart.MultipartFile;
import java.util.List;
import java.util.Map;

/** 核电质量计划业务服务，负责表单校验、导入及通用流程衔接。 */
public interface ISfNuclearQualityPlanService
{
    void checkManualComplete(Long planId, SfNuclearQualityPlan incoming, String operName, Long userId);

    SfNuclearQualityPlan manualComplete(Long planId, SfNuclearQualityPlan incoming, String operName,
            String operatorDisplayName, Long userId);

    /** 查询质量计划列表并按当前登录人隔离草稿。 */
    List<SfNuclearQualityPlan> selectNuclearQualityPlanList(SfNuclearQualityPlan plan, String currentUsername);

    List<SfNuclearQualityPlan> selectNuclearQualityPlanList(SfNuclearQualityPlan plan, Long currentUserId);

    /** 查询核电质量计划导出列表，沿用主列表草稿可见性。 */
    List<SfNuclearQualityPlanExportVo> selectNuclearQualityPlanExportList(SfNuclearQualityPlan plan,
            String currentUsername);

    /** 按当前可见列导出全部匹配或所选核电质量计划。 */
    void exportCurrentView(HttpServletResponse response, SfNuclearQualityPlanCurrentViewExportRequest request,
            String currentUsername);

    void exportCurrentView(HttpServletResponse response, SfNuclearQualityPlanCurrentViewExportRequest request,
            Long currentUserId);

    /** 查询详情，校验草稿创建人并计算当前用户是否可办理。 */
    SfNuclearQualityPlan selectNuclearQualityPlanById(Long planId, Long userId, String currentUsername);

    /** 历史、版本和修改记录入口仅校验存在性及草稿创建人，不加载整份详情。 */
    void checkNuclearQualityPlanReadAccess(Long planId, Long userId, String currentUsername);

    /** 查询任务历史和只追加流程日志。 */
    JSONObject selectWorkflowHistory(Long planId);

    /** 查询修改记录摘要；调用方在开启分页前验证计划存在及详情访问权限。 */
    List<SfNuclearQualityPlanEditRecord> selectEditRecords(Long planId);

    /** 查询指定计划内的修改前后快照，不允许跨计划读取记录。 */
    SfNuclearQualityPlanEditRecord selectEditRecord(Long planId, Long recordId);

    /** 返回模板、状态、阶段和业务字典选项。 */
    JSONObject selectNuclearQualityPlanOptions(Long userId);

    /** 按关键词远程查询当前有效模板产品类型。 */
    List<Map<String, Object>> selectProductTypeOptions(String keyword, String selectedValue, Integer pageNum,
            Integer pageSize);

    /** 新增草稿并执行模板和业务字段校验。 */
    SfNuclearQualityPlan insertNuclearQualityPlan(SfNuclearQualityPlan plan, String operName, Long userId);

    /** 更新当前用户有权编辑的质量计划。 */
    int updateNuclearQualityPlan(SfNuclearQualityPlan plan, String operName, Long userId);

    /** 只读准备未落库的升版草稿，不创建版本链或流程实例。 */
    SfNuclearQualityPlan prepareNuclearQualityPlanUpgrade(Long planId, String operName, Long userId);

    /** 保存升版内容为独立草稿，来源版本的已有流程及内容保持独立。 */
    SfNuclearQualityPlan upgradeNuclearQualityPlan(Long planId, SfNuclearQualityPlanUpgradeRequest request,
            String operName, String operatorDisplayName, Long userId);

    /** 查询系列历史摘要并批量计算当前用户的原流程办理资格。 */
    List<SfNuclearQualityPlan> selectVersionHistory(Long planId, Long userId);

    /** 校验来源后才开启历史分页，避免前置详情查询消费分页或触发复杂 SQL 解析。 */
    List<SfNuclearQualityPlan> selectVersionHistory(Long planId, Long userId,
            com.liangyu.common.core.page.PageDomain page);

    /** 准备不带主键、编号、流程和审计信息的未落库复制草稿。 */
    SfNuclearQualityPlan copyNuclearQualityPlan(Long planId, String operName, Long userId);

    /** 保存本阶段内容并发起或推进通用流程。 */
    SfNuclearQualityPlan submitNuclearQualityPlan(Long planId, SfNuclearQualityPlan plan, String operName,
            String operatorDisplayName, Long userId, boolean hasDraftSubmitPermission);

    /** 预览提交后将到达的待办节点和办理人。 */
    JSONObject previewNuclearQualityPlanSubmit(Long planId, Long userId, boolean hasDraftSubmitPermission,
            String currentUsername);

    /** 保存退回意见并将流程退回上一节点。 */
    SfNuclearQualityPlan rejectNuclearQualityPlan(Long planId, SfNuclearQualityPlan plan, String operName,
            Long userId);

    /** 按当前节点回退配置回退到指定历史节点。 */
    SfNuclearQualityPlan rollbackNuclearQualityPlan(Long planId, SfNuclearQualityPlan plan, String operName,
            Long userId);

    /** Withdraws the running workflow to the previous node when the current user handled that previous node. */
    SfNuclearQualityPlan withdrawNuclearQualityPlan(Long planId, SfNuclearQualityPlan plan, String operName,
            Long userId);

    /** 流程管理员填写原因后终止运行中的质量计划流程。 */
    SfNuclearQualityPlan terminateNuclearQualityPlan(Long planId, SfNuclearQualityPlan plan, String operName,
            Long userId);

    /** 解析并校验 Excel/CSV 质量计划明细。 */
    JSONObject importProcessRows(MultipartFile file, Integer templateType);

    /** 解析并校验广核质量计划导入模板。 */
    JSONObject importCgnProcessRows(MultipartFile file);

    /** 解析并校验中核质量计划 Word 导入模板。 */
    JSONObject importCnncProcessRows(MultipartFile file);

    /** 仅允许逻辑删除尚未启动流程或已正常完成的质量计划。 */
    int deleteNuclearQualityPlanByIds(Long[] planIds);
}
