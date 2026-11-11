package com.liangyu.system.service;

import java.util.List;
import java.util.Map;
import com.alibaba.fastjson2.JSONObject;
import jakarta.servlet.http.HttpServletResponse;
import com.liangyu.system.domain.SfInternalWitnessPlan;
import com.liangyu.system.domain.dto.SfInternalWitnessBackTemplateRequest;
import com.liangyu.system.domain.dto.SfInternalWitnessAgreementCreateRequest;
import com.liangyu.system.domain.dto.SfInternalWitnessNuclearCreateRequest;
import com.liangyu.system.domain.dto.SfInternalWitnessNuclearJobsValidateRequest;
import com.liangyu.system.domain.dto.SfInternalWitnessPlanIssueRequest;
import com.liangyu.system.domain.vo.SfInternalWitnessBackTemplateResult;
import com.liangyu.system.domain.vo.SfInternalWitnessPlanCurrentViewExportRequest;

/**
 * 厂内见证计划 Service。
 *
 * 功能职责：封装厂内见证计划查询、手工建点、来源选取创建、附件保存、模板反存和软删除。
 * 输入：页面查询条件、计划表单、来源候选快照、计划ID集合和当前操作人。
 * 输出：计划列表、详情、选项元数据、候选列表或数据库影响行数。
 * 约束：列表和导出只使用主表快照字段；来源表查询仅服务选取弹框和来源追溯。
 */
public interface ISfInternalWitnessPlanService
{
    Map<String, Object> selectInternalWitnessPlanMeta();

    /** 返回流程节点元数据；动态任务用户可在没有静态菜单权限时加载页面。 */
    Map<String, Object> selectInternalWitnessPlanMeta(Long userId);

    List<SfInternalWitnessPlan> selectInternalWitnessPlanList(SfInternalWitnessPlan plan);

    /** 查询列表并补充当前用户的流程撤回能力。 */
    List<SfInternalWitnessPlan> selectInternalWitnessPlanList(SfInternalWitnessPlan plan, Long userId);

    /** 按当前用户最终可见列、筛选、排序和选择范围导出厂内见证计划列表。 */
    void exportCurrentView(HttpServletResponse response, SfInternalWitnessPlanCurrentViewExportRequest request);

    SfInternalWitnessPlan selectInternalWitnessPlanById(Long planId);

    /** 查询详情并按当前用户和实例冻结快照补充节点、办理人及流程按钮摘要。 */
    SfInternalWitnessPlan selectInternalWitnessPlanById(Long planId, Long userId);

    /** 启动或续接计划流程，完成首节点后把业务状态写为待发通知单。 */
    SfInternalWitnessPlan issueInternalWitnessPlan(Long planId, SfInternalWitnessPlanIssueRequest request, String operName,
            Long userId, boolean hasDraftSubmitPermission);

    /** 在一个事务中批量下达；任一计划失败时整批回滚。 */
    int issueInternalWitnessPlanByIds(Long[] planIds, SfInternalWitnessPlanIssueRequest request, String operName, Long userId,
            boolean hasDraftSubmitPermission);

    /** 查询指定工区可接收下达通知的启用人员候选。 */
    List<Map<String, Object>> selectIssueAssigneeOptions(String workArea, String keyword, String selectedValue,
            Integer pageNum, Integer pageSize);

    /** 仅兼容旧四节点冻结实例中的待确认节点。 */
    SfInternalWitnessPlan confirmInternalWitnessPlan(Long planId, SfInternalWitnessPlan request, String operName,
            Long userId);

    /** 由当前节点办理人按实例冻结规则驳回到上一节点。 */
    SfInternalWitnessPlan rejectInternalWitnessPlan(Long planId, SfInternalWitnessPlan request, String operName,
            Long userId);

    /** 由当前节点办理人按实例配置回退到所选历史节点。 */
    SfInternalWitnessPlan rollbackInternalWitnessPlan(Long planId, SfInternalWitnessPlan request, String operName,
            Long userId);

    /** 由上一节点实际办理人撤回一条或多条运行中计划。 */
    int withdrawInternalWitnessPlanByIds(Long[] planIds, String operName, Long userId);

    /** 返回冻结实例的任务轮次、不可变流程日志和沟通记录。 */
    JSONObject selectWorkflowHistory(Long planId);

    /** 准备未落库的复制草稿；只保留可复用业务字段和附件。 */
    SfInternalWitnessPlan copyInternalWitnessPlan(Long planId);

    int insertInternalWitnessPlan(SfInternalWitnessPlan plan, String operName);

    /** 手工建点；确认重复时保留业务记录并改用盐值唯一键。 */
    int insertInternalWitnessPlan(SfInternalWitnessPlan plan, String operName, boolean confirmDuplicate);

    int updateInternalWitnessPlan(SfInternalWitnessPlan plan, String operName);

    int deleteInternalWitnessPlanByIds(Long[] planIds, String operName);

    /** 原子校验并手工关闭一条或多条见证通知均已终态的计划。 */
    int manuallyCloseInternalWitnessPlanByIds(Long[] planIds, String operName);

    int updateAttachmentJson(Long planId, String attachmentJson, String operName);

    /** 预检厂内见证计划反存见证点模板的新增、覆盖、跳过和失败明细。 */
    SfInternalWitnessBackTemplateResult previewBackToWitnessTemplate(SfInternalWitnessBackTemplateRequest request);

    /** 按预检同口径执行厂内见证计划反存见证点模板写入。 */
    SfInternalWitnessBackTemplateResult backToWitnessTemplate(SfInternalWitnessBackTemplateRequest request,
            String operName);

    int createFromNuclearPlans(SfInternalWitnessNuclearCreateRequest request, String operName);

    /** 从核电质量计划整批创建，判重失败时不得产生部分写入。 */
    int createFromNuclearPlans(SfInternalWitnessNuclearCreateRequest request, String operName,
            boolean confirmDuplicate);

    /** 只读校验全部目标工号，复用创建时的协议规则且不生成计划。 */
    void validateNuclearTargetJobs(SfInternalWitnessNuclearJobsValidateRequest request);

    /** 只读生成核电见证点 × 工号 × 匹配日期来源的创建候选。 */
    List<SfInternalWitnessPlan> previewNuclearPlans(SfInternalWitnessNuclearCreateRequest request);

    /** 从监造协议及其产品类型的当前模板生成厂内见证计划。 */
    int createFromAgreement(SfInternalWitnessAgreementCreateRequest request, String operName);

    /** 从监造协议整批创建，判重失败时不得产生部分写入。 */
    int createFromAgreement(SfInternalWitnessAgreementCreateRequest request, String operName,
            boolean confirmDuplicate);

    int createFromDispatchPlans(List<SfInternalWitnessPlan> plans, String operName);

    List<SfInternalWitnessPlan> selectNuclearPlanOptions(String filter, Integer pageNum, Integer pageSize);

    List<SfInternalWitnessPlan> selectNuclearPlanOptions(String filter, Integer pageNum, Integer pageSize,
            String projectName);

    List<Map<String, Object>> selectNuclearProjectOptions(String filter, Integer pageNum, Integer pageSize);

    List<SfInternalWitnessPlan> selectNuclearPointOptions(Long sourcePlanId);

    /** 查询可供来源选择的监造协议记录。 */
    List<Map<String, Object>> selectAgreementRecordOptions(String filter, Integer pageNum, Integer pageSize);

    /** 按监造协议产品类型查询当前有效模板候选点。 */
    List<SfInternalWitnessPlan> selectAgreementPointOptions(Long agreementId);

    List<SfInternalWitnessPlan> selectDispatchJobOptions(String filter, Integer pageNum, Integer pageSize);

    List<SfInternalWitnessPlan> selectDispatchPointOptions(String jobNo);

    /** 查询生产调度计划和部套件计划中的工号远程下拉选项。 */
    List<Map<String, Object>> selectJobOptions(String filter, Integer pageNum, Integer pageSize);

    /** 查询唯一有效协议的工号；指定产品类型时只返回精确匹配的候选。 */
    List<Map<String, Object>> selectAgreementJobOptions(String filter, Integer pageNum, Integer pageSize,
            String productType);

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

    /** 按部件和工序查询模板见证点选项，并携带负责人回填信息。 */
    List<Map<String, Object>> selectTemplateWitnessPointOptions(String workArea, String componentName,
            String planProcess);

    /** 按部件、工序和关键词远程查询模板见证点，并优先返回当前选中项。 */
    List<Map<String, Object>> selectTemplateWitnessPointOptions(String workArea, String componentName,
            String planProcess, String keyword, String selectedValue, Integer pageNum, Integer pageSize);

}
