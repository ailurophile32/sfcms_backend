package com.liangyu.system.service;

import java.util.List;
import java.util.Map;
import jakarta.servlet.http.HttpServletResponse;
import com.alibaba.fastjson2.JSONObject;
import com.liangyu.system.domain.SfInternalWitnessPlan;
import com.liangyu.system.domain.dto.SfInternalWitnessBackTemplateRequest;
import com.liangyu.system.domain.vo.SfInternalWitnessBackTemplateResult;
import com.liangyu.system.domain.vo.SfInternalWitnessPlanCurrentViewExportRequest;

/**
 * 厂内见证计划 Service。
 *
 * 功能职责：封装厂内见证计划查询、手工建点、来源选取创建、状态流转、附件保存、模板反存和软删除。
 * 输入：页面查询条件、计划表单、来源候选快照、计划ID集合和当前操作人。
 * 输出：计划列表、详情、选项元数据、候选列表或数据库影响行数。
 * 约束：列表和导出只使用主表快照字段；来源表查询仅服务选取弹框和来源追溯。
 */
public interface ISfInternalWitnessPlanService
{
    Map<String, Object> selectInternalWitnessPlanMeta();

    /** Returns list metadata; workflow operation flags are provided only by detail or submit paths. */
    Map<String, Object> selectInternalWitnessPlanMeta(Long userId);

    List<SfInternalWitnessPlan> selectInternalWitnessPlanList(SfInternalWitnessPlan plan);

    /** Compatibility overload; list rows include the current user's withdraw visibility flag. */
    List<SfInternalWitnessPlan> selectInternalWitnessPlanList(SfInternalWitnessPlan plan, Long userId);

    /** 按当前用户最终可见列、筛选、排序和选择范围导出厂内见证计划列表。 */
    void exportCurrentView(HttpServletResponse response, SfInternalWitnessPlanCurrentViewExportRequest request);

    SfInternalWitnessPlan selectInternalWitnessPlanById(Long planId);

    /** Returns plan detail with runtime workflow summary and operation flags. */
    SfInternalWitnessPlan selectInternalWitnessPlanById(Long planId, Long userId);

    /** Starts the workflow and submits the first node; selected users receive issue notices only. */
    SfInternalWitnessPlan issueInternalWitnessPlan(Long planId, SfInternalWitnessPlan plan, String operName, Long userId,
            boolean hasDraftSubmitPermission);

    /** Confirms receipt at the current workflow node. */
    SfInternalWitnessPlan confirmInternalWitnessPlan(Long planId, SfInternalWitnessPlan plan, String operName, Long userId);

    /** Rejects the current workflow node back to the previous node with a required reason. */
    SfInternalWitnessPlan rejectInternalWitnessPlan(Long planId, SfInternalWitnessPlan plan, String operName, Long userId);

    /** Rolls the current workflow node back to a configured historical node. */
    SfInternalWitnessPlan rollbackInternalWitnessPlan(Long planId, SfInternalWitnessPlan plan, String operName, Long userId);

    /** Completes the notice node and returns the refreshed workflow summary. */
    SfInternalWitnessPlan generateInternalWitnessNotice(Long planId, SfInternalWitnessPlan plan, String operName,
            Long userId);

    /** Returns immutable workflow logs and task history for the plan workflow instance. */
    JSONObject selectWorkflowHistory(Long planId);

    int insertInternalWitnessPlan(SfInternalWitnessPlan plan, String operName);

    int updateInternalWitnessPlan(SfInternalWitnessPlan plan, String operName);

    int deleteInternalWitnessPlanByIds(Long[] planIds, String operName);

    int issueInternalWitnessPlanByIds(Long[] planIds, String operName, Long userId,
            boolean hasDraftSubmitPermission);

    int confirmInternalWitnessPlanByIds(Long[] planIds, String operName);

    int withdrawInternalWitnessPlanByIds(Long[] planIds, String operName, Long userId);

    int updateAttachmentJson(Long planId, String attachmentJson, String operName);

    /** 预检厂内见证计划反存见证点模板的新增、覆盖、跳过和失败明细。 */
    SfInternalWitnessBackTemplateResult previewBackToWitnessTemplate(SfInternalWitnessBackTemplateRequest request);

    /** 按预检同口径执行厂内见证计划反存见证点模板写入。 */
    SfInternalWitnessBackTemplateResult backToWitnessTemplate(SfInternalWitnessBackTemplateRequest request,
            String operName);

    int createFromNuclearPlans(List<SfInternalWitnessPlan> plans, String operName);

    int createFromDispatchPlans(List<SfInternalWitnessPlan> plans, String operName);

    List<SfInternalWitnessPlan> selectNuclearPlanOptions(String filter, Integer pageNum, Integer pageSize);

    List<SfInternalWitnessPlan> selectNuclearPointOptions(Long sourcePlanId);

    List<SfInternalWitnessPlan> selectDispatchJobOptions(String filter, Integer pageNum, Integer pageSize);

    List<SfInternalWitnessPlan> selectDispatchPointOptions(String jobNo);

    /** 查询生产调度计划和部套件计划中的工号远程下拉选项。 */
    List<Map<String, Object>> selectJobOptions(String filter, Integer pageNum, Integer pageSize);

    /** 查询监造协议台账中的工号远程下拉选项。 */
    List<Map<String, Object>> selectAgreementJobOptions(String filter, Integer pageNum, Integer pageSize);

    /** 按工号从监造协议台账回填项目名称。 */
    String selectAgreementProjectName(String jobNo);

    /** 查询工区数据字典中的启用项，作为厂内见证计划普通下拉选项。 */
    List<Map<String, Object>> selectTemplateWorkAreaOptions();

    /** 按关键词远程查询见证点模板已有产品类型去重选项。 */
    List<Map<String, Object>> selectTemplateProductTypeOptions(String keyword, String selectedValue, Integer pageNum,
            Integer pageSize);

    /** 查询见证点模板中的工区-部件级联树。 */
    List<Map<String, Object>> selectTemplateComponentTree();

    /** 按关键词远程查询见证点模板中的部件选项，并优先返回当前选中项。 */
    List<Map<String, Object>> selectTemplateComponentTree(String keyword, String selectedValue, Integer pageNum,
            Integer pageSize);

    /** 按工区和部件查询模板工序普通下拉选项。 */
    List<Map<String, Object>> selectTemplateProcessOptions(String workArea, String componentName);

    /** 按部件查询模板工序选项，可选工区用于进一步过滤并返回工区标签数据。 */
    List<Map<String, Object>> selectTemplateProcessOptionsByComponent(String componentName, String workArea);

    /** 按部件、关键词远程查询模板工序选项，并优先返回当前选中项。 */
    List<Map<String, Object>> selectTemplateProcessOptionsByComponent(String componentName, String workArea,
            String keyword, String selectedValue, Integer pageNum, Integer pageSize);

    /** 按工区、部件和工序查询模板见证点选项，并携带负责人回填信息。 */
    List<Map<String, Object>> selectTemplateWitnessPointOptions(String workArea, String componentName,
            String planProcess);

    /** 按级联条件和关键词远程查询模板见证点，并优先返回当前选中项。 */
    List<Map<String, Object>> selectTemplateWitnessPointOptions(String workArea, String componentName,
            String planProcess, String keyword, String selectedValue, Integer pageNum, Integer pageSize);

    /** 按工区分页查询下达通知可选择的质量员，并优先返回当前选中人员。 */
    List<Map<String, Object>> selectIssueAssigneeOptions(String workArea, String keyword, String selectedValue,
            Integer pageNum, Integer pageSize);
}
