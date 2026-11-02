package com.liangyu.system.service;

import com.liangyu.system.domain.vo.SfRcaReportCurrentViewExportRequest;
import com.alibaba.fastjson2.JSONObject;
import com.liangyu.system.domain.SfRcaReport;
import com.liangyu.system.domain.dto.SfRcaAnalysisAutosaveRequest;
import com.liangyu.system.domain.dto.SfRcaAnalysisFillSaveRequest;
import com.liangyu.system.domain.dto.SfRcaInvitationRequest;
import com.liangyu.system.domain.dto.SfRcaMeasureExecutionAutosaveRequest;
import com.liangyu.system.domain.dto.SfRcaMeasureFillSaveRequest;
import com.liangyu.system.domain.vo.SfRcaReportExportVo;
import com.liangyu.system.domain.vo.SfRcaSourcePlanOptionVo;
import jakarta.servlet.http.HttpServletResponse;
import java.util.List;
import org.springframework.web.multipart.MultipartFile;

/** RCA 报告业务服务，负责五阶段表单、动态执行人会签、导入导出和通用流程衔接。 */
public interface ISfRcaReportService
{
    /** 按当前页或勾选ID导出可见业务列，任一记录不可用时整次失败。 */
    void exportCurrentView(HttpServletResponse response, SfRcaReportCurrentViewExportRequest request);

    /** 查询 RCA 列表并派生流程进度。 */
    List<SfRcaReport> selectRcaReportList(SfRcaReport report);
    /** 查询导出行，展示文案全部由后端枚举转换。 */
    List<SfRcaReportExportVo> selectRcaReportExportList(SfRcaReport report);
    /** 查询详情并计算当前用户的流程与合并节点角色能力。 */
    SfRcaReport selectRcaReportById(Long reportId, Long userId);

    /** 查询详情时融合首节点静态菜单权限，避免草稿展示不可执行的假动作。 */
    SfRcaReport selectRcaReportById(Long reportId, Long userId, boolean hasDraftSubmitPermission);
    /** 查询流程任务、日志和沟通历史。 */
    JSONObject selectWorkflowHistory(Long reportId);
    /** 返回枚举、流程节点和当前用户元数据。 */
    JSONObject selectRcaOptions(Long userId, String userName, String nickName);
    /** 远程查询厂内见证计划来源项。 */
    List<SfRcaSourcePlanOptionVo> selectSourcePlanOptions(String keyword, int pageNum, int pageSize, Long selectedValue);
    /** 分页检索厂内见证计划中的唯一项目名称。 */
    List<JSONObject> selectProjectOptions(String keyword, int pageNum, int pageSize, String selectedValue);

    /** 产品类型候选来自厂内见证计划台账。 */
    List<JSONObject> selectProductTypeOptions(String keyword, int pageNum, int pageSize, String selectedValue);
    /** 按项目分页检索去重工号，并返回可选来源计划及设备快照。 */
    List<JSONObject> selectJobNoOptions(String projectName, String keyword, int pageNum, int pageSize, String selectedValue);
    /** 远程查询既有工作联系单，返回稳定 contactId 和编号快照。 */
    List<SfRcaSourcePlanOptionVo> selectWorkContactOptions(String keyword, int pageNum, int pageSize, Long selectedValue);
    /** 新增 RCA 草稿，编制人由登录态覆盖；服务端草稿权限用于返回与详情一致的编辑能力。 */
    SfRcaReport insertRcaReport(SfRcaReport report, String operName, String operatorDisplayName, Long userId,
            boolean hasDraftSubmitPermission);
    /** 更新未结束且当前用户有权编辑的 RCA。 */
    int updateRcaReport(SfRcaReport report, String operName, Long userId);
    /** 准备不带主键、编号、流程和审计信息的未落库复制草稿。 */
    SfRcaReport copyRcaReport(Long reportId, String operName, String operatorDisplayName, Long userId);
    /** 保存当前阶段并发起或办理流程；合并节点执行人只合并自己的措施行。 */
    SfRcaReport submitRcaReport(Long reportId, SfRcaReport incoming, String operName,
            String operatorDisplayName, Long userId, boolean hasDraftSubmitPermission);
    /** 当前节点真实流程办理人暂存当前节点表单字段，不推进工作流或生成流程日志。 */
    SfRcaReport saveRcaDraft(Long reportId, SfRcaReport incoming, String operName, Long userId,
            boolean hasDraftSubmitPermission);
    /** 分析协填人通过抽屉保存本人授权字段，不推进工作流或生成流程日志。 */
    SfRcaReport saveAnalysisFill(Long reportId, SfRcaAnalysisFillSaveRequest request, String operName, Long userId);
    /** 判断当前用户是否持有当前轮原因分析协填待办，可用于 Controller 权限。 */
    boolean canSaveAnalysisFill(Long reportId, Long userId);
    /** 措施执行人通过抽屉保存本人所有措施行执行字段，不推进工作流或生成流程日志。 */
    SfRcaReport saveMeasureFill(Long reportId, SfRcaMeasureFillSaveRequest request, String operName, Long userId);
    /** 判断当前用户是否持有当前轮纠正措施协填待办，可用于 Controller 权限。 */
    boolean canSaveMeasureFill(Long reportId, Long userId);
    /** 自动保存组织原因分析文本字段，不推进工作流或生成流程日志。 */
    SfRcaReport autosaveAnalysis(Long reportId, SfRcaAnalysisAutosaveRequest request, String operName, Long userId);
    /** 判断当前用户是否持有当前轮原因分析协填待办。 */
    boolean canAutosaveAnalysis(Long reportId, Long userId);
    /** 自动保存当前执行人的纠正措施执行字段，不推进工作流或生成流程日志。 */
    SfRcaReport autosaveMeasureExecution(Long reportId, SfRcaMeasureExecutionAutosaveRequest request,
            String operName, Long userId);
    /** 判断当前用户是否持有当前轮纠正措施协填待办。 */
    boolean canAutosaveMeasureExecution(Long reportId, Long userId);
    /** 分析协调人保存名单并幂等邀请当前分析轮次的分析人员。 */
    SfRcaReport inviteAnalysisParticipants(Long reportId, SfRcaReport incoming, String operName, Long userId);
    /** 分析协调人撤回已发协填邀请，保留名单并清空协填内容。 */
    SfRcaReport withdrawAnalysisInvitation(Long reportId, SfRcaInvitationRequest request, String operName, Long userId);
    /** 协调人保存责任/措施表并幂等邀请当前会签节点执行人。 */
    SfRcaReport inviteMeasureExecutors(Long reportId, SfRcaReport incoming, String operName, Long userId);
    /** 协调人撤回措施执行人邀请，保留分派并清空执行人填写内容。 */
    SfRcaReport withdrawMeasureInvitation(Long reportId, SfRcaInvitationRequest request, String operName, Long userId);
    /** 预览通用流程下一节点和办理人。 */
    JSONObject previewRcaSubmit(Long reportId, Long userId, boolean hasDraftSubmitPermission);
    /** 退回上一业务节点。 */
    SfRcaReport rejectRcaReport(Long reportId, SfRcaReport incoming, String operName, Long userId);
    /** 按冻结快照回退规则回退历史节点。 */
    SfRcaReport rollbackRcaReport(Long reportId, SfRcaReport incoming, String operName, Long userId);
    /** 上一节点实际办理人撤回流程。 */
    SfRcaReport withdrawRcaReport(Long reportId, SfRcaReport incoming, String operName, Long userId);
    /** 流程管理员填写原因后终止流程。 */
    SfRcaReport terminateRcaReport(Long reportId, SfRcaReport incoming, String operName, Long userId);
    /** 原子导入基础字段并统一创建草稿，不启动流程。 */
    JSONObject importRcaDrafts(MultipartFile file, String operName, String operatorDisplayName, Long userId);
    /** 输出 RCA 草稿导入模板。 */
    void writeImportTemplate(HttpServletResponse response);

    /** 查询 RCA 删除会同步影响的知识库文档摘要。 */
    JSONObject selectRcaDeleteImpact(Long[] reportIds);

    /** 逻辑删除草稿或已正常关闭 RCA。 */
    int deleteRcaReportByIds(Long[] reportIds, String operName, String operatorDisplayName, Long userId);
}
