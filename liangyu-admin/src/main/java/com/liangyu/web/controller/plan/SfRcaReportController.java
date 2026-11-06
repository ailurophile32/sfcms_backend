package com.liangyu.web.controller.plan;

import com.liangyu.common.exception.ServiceException;
import com.liangyu.common.constant.HttpStatus;
import com.liangyu.system.domain.vo.SfRcaReportCurrentViewExportRequest;
import com.liangyu.common.annotation.Log;
import com.liangyu.common.core.controller.BaseController;
import com.liangyu.common.core.domain.AjaxResult;
import com.liangyu.common.core.page.PageDomain;
import com.liangyu.common.core.page.TableDataInfo;
import com.liangyu.common.core.page.TableSupport;
import com.liangyu.common.enums.BusinessType;
import com.liangyu.common.utils.PageUtils;
import com.liangyu.common.utils.SecurityUtils;
import com.liangyu.common.utils.StringUtils;
import com.liangyu.common.utils.poi.ExcelUtil;
import com.liangyu.framework.web.service.PermissionService;
import com.liangyu.system.domain.SfRcaReport;
import com.liangyu.system.domain.dto.SfRcaAnalysisAutosaveRequest;
import com.liangyu.system.domain.dto.SfRcaAnalysisFillSaveRequest;
import com.liangyu.system.domain.dto.SfRcaInvitationRequest;
import com.liangyu.system.domain.dto.SfRcaMeasureExecutionAutosaveRequest;
import com.liangyu.system.domain.dto.SfRcaMeasureFillSaveRequest;
import com.liangyu.system.domain.vo.SfRcaReportExportVo;
import com.liangyu.system.service.ISfRcaReportService;
import com.liangyu.system.utils.SfRcaReportOrderBy;
import jakarta.servlet.http.HttpServletResponse;
import java.util.List;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

/** RCA 菜单业务接口；普通按钮走菜单权限，流程动作走动态工作流权限。 */
@RestController
@RequestMapping("/planManagement/rca")
public class SfRcaReportController extends BaseController
{
    /** 按完整筛选结果或勾选 ID 导出当前可见列，沿用菜单导出权限与审计日志。 */
    @Log(title = "意见整改单当前列表", businessType = BusinessType.EXPORT)
    @PreAuthorize("@ss.hasPermi('planManagement:rca:export')")
    @PostMapping("/export/current-view")
    public Object exportCurrentView(HttpServletResponse response,
            @RequestBody(required = false) SfRcaReportCurrentViewExportRequest request)
    {
        try
        {
            if (request == null) throw new ServiceException("导出参数不能为空", HttpStatus.BAD_REQUEST);
            rcaService.exportCurrentView(response, request);
            return null;
        }
        catch (ServiceException exception)
        {
            int status = Integer.valueOf(HttpStatus.BAD_REQUEST).equals(exception.getCode())
                ? HttpStatus.BAD_REQUEST : HttpStatus.ERROR;
            if (!response.isCommitted())
            {
                response.reset();
                response.setStatus(status);
            }
            return AjaxResult.error(status, exception.getMessage());
        }
    }

    @Autowired
    private ISfRcaReportService rcaService;

    @Autowired
    private PermissionService permissionService;

    /** 分页查询 RCA 列表并附加流程摘要。 */
    @PreAuthorize("@ss.hasPermi('planManagement:rca:list') or @workflowDynamicPermissionService.hasWorkflowViewPermission(T(com.liangyu.system.enums.BusinessFormKey).RCA.code())")
    @GetMapping("/list")
    public TableDataInfo list(SfRcaReport report)
    {
        PageDomain page = TableSupport.buildPageRequest();
        PageUtils.startPage(SfRcaReportOrderBy.resolve(page.getOrderByColumn(), page.getIsAsc()));
        return getDataTable(rcaService.selectRcaReportList(report));
    }

    /** options 与列表复用可见权限，避免无业务入口用户枚举办理规则。 */
    @PreAuthorize("@ss.hasPermi('planManagement:rca:list') or @workflowDynamicPermissionService.hasWorkflowViewPermission(T(com.liangyu.system.enums.BusinessFormKey).RCA.code())")
    @GetMapping("/options")
    public AjaxResult options() { return success(rcaService.selectRcaOptions(SecurityUtils.getUserId(), getUsername(), operatorDisplayName())); }

    /** 删除确认前查询关联知识库影响；真正软删除仍由删除事务兜底。 */
    @PreAuthorize("@ss.hasPermi('planManagement:rca:remove')")
    @GetMapping("/delete-impact")
    public AjaxResult deleteImpact(@RequestParam Long[] reportIds)
    { return success(rcaService.selectRcaDeleteImpact(reportIds)); }

    /** 候选接口只返回稳定计划 ID，名称等字段作为快照元数据。 */
    @PreAuthorize("@ss.hasAnyPermi('planManagement:rca:add,planManagement:rca:edit')")
    @GetMapping("/sourcePlanOptions")
    public AjaxResult sourcePlanOptions(@RequestParam(required = false) String keyword,
            @RequestParam(defaultValue = "1") int pageNum, @RequestParam(defaultValue = "20") int pageSize,
            @RequestParam(required = false) Long selectedValue)
    { return success(rcaService.selectSourcePlanOptions(keyword, pageNum, pageSize, selectedValue)); }

    /** RCA 项目候选取自厂内见证计划并去重；项目只能选择不能自由新增。 */
    @PreAuthorize("@ss.hasAnyPermi('planManagement:rca:add,planManagement:rca:edit')")
    @GetMapping("/projectOptions")
    public AjaxResult projectOptions(@RequestParam(required = false) String keyword,
            @RequestParam(defaultValue = "1") int pageNum, @RequestParam(defaultValue = "20") int pageSize,
            @RequestParam(required = false) String selectedValue)
    { return success(rcaService.selectProjectOptions(keyword, pageNum, pageSize, selectedValue)); }

    /** RCA 工号候选必须限定到已选项目；沿用新增、编辑权限，不要求见证计划菜单权限。 */
    @PreAuthorize("@ss.hasAnyPermi('planManagement:rca:add,planManagement:rca:edit')")
    @GetMapping("/jobNoOptions")
    public AjaxResult jobNoOptions(@RequestParam String projectName,
            @RequestParam(required = false) String keyword,
            @RequestParam(defaultValue = "1") int pageNum, @RequestParam(defaultValue = "20") int pageSize,
            @RequestParam(required = false) String selectedValue)
    { return success(rcaService.selectJobNoOptions(projectName, keyword, pageNum, pageSize, selectedValue)); }

    /** 产品类型复用 RCA 编辑权限，从厂内见证计划台账去重取值。 */
    @PreAuthorize("@ss.hasAnyPermi('planManagement:rca:add,planManagement:rca:edit')")
    @GetMapping("/productTypeOptions")
    public AjaxResult productTypeOptions(@RequestParam(required = false) String keyword,
            @RequestParam(defaultValue = "1") int pageNum, @RequestParam(defaultValue = "20") int pageSize,
            @RequestParam(required = false) String selectedValue)
    { return success(rcaService.selectProductTypeOptions(keyword, pageNum, pageSize, selectedValue)); }

    /** 工作联系单候选同样以稳定 ID 作为关联事实。 */
    @PreAuthorize("@ss.hasAnyPermi('planManagement:rca:add,planManagement:rca:edit')")
    @GetMapping("/workContactOptions")
    public AjaxResult workContactOptions(@RequestParam(required = false) String keyword,
            @RequestParam(defaultValue = "1") int pageNum, @RequestParam(defaultValue = "20") int pageSize,
            @RequestParam(required = false) Long selectedValue)
    { return success(rcaService.selectWorkContactOptions(keyword, pageNum, pageSize, selectedValue)); }

    /** 详情由服务端收窄到节点、角色和行级编辑权限。 */
    @PreAuthorize("@ss.hasPermi('planManagement:rca:query') or @workflowDynamicPermissionService.hasWorkflowViewPermission(T(com.liangyu.system.enums.BusinessFormKey).RCA.code())")
    @GetMapping("/{reportId}")
    public AjaxResult getInfo(@PathVariable Long reportId)
    { return success(rcaService.selectRcaReportById(reportId, SecurityUtils.getUserId(), hasDraftSubmitPermission())); }

    /** 业务事件与不可变流程历史分开返回，避免伪造工作流日志。 */
    @PreAuthorize("@ss.hasPermi('planManagement:rca:query') or @workflowDynamicPermissionService.hasWorkflowViewPermission(T(com.liangyu.system.enums.BusinessFormKey).RCA.code())")
    @GetMapping("/{reportId}/workflowHistory")
    public AjaxResult workflowHistory(@PathVariable Long reportId)
    { return success(rcaService.selectWorkflowHistory(reportId)); }

    /** 新增只产生草稿，不隐式启动工作流。 */
    @Log(title = "意见整改单", businessType = BusinessType.INSERT)
    @PreAuthorize("@ss.hasPermi('planManagement:rca:add')")
    @PostMapping
    public AjaxResult add(@Validated @RequestBody SfRcaReport report)
    { return success(rcaService.insertRcaReport(report, getUsername(), operatorDisplayName(), SecurityUtils.getUserId(), hasDraftSubmitPermission())); }

    /** 普通修改仅允许未启动流程的草稿，节点办理必须走动作接口。 */
    @Log(title = "意见整改单", businessType = BusinessType.UPDATE)
    @PreAuthorize("@ss.hasPermi('planManagement:rca:edit')")
    @PutMapping
    public AjaxResult edit(@Validated @RequestBody SfRcaReport report)
    { return toAjax(rcaService.updateRcaReport(report, getUsername(), SecurityUtils.getUserId())); }

    /** 准备未落库的复制草稿，最终新增仍由新增接口完成。 */
    @PreAuthorize("@ss.hasPermi('planManagement:rca:copy') and @ss.hasPermi('planManagement:rca:add')")
    @GetMapping("/{reportId}/copy")
    public AjaxResult copy(@PathVariable Long reportId)
    { return success(rcaService.copyRcaReport(reportId, getUsername(), operatorDisplayName(), SecurityUtils.getUserId())); }

    /** 同一提交入口由服务识别协调人、分析人和措施执行人身份。 */
    @Log(title = "意见整改单办理", businessType = BusinessType.UPDATE)
    @PreAuthorize("@workflowDynamicPermissionService.hasWorkflowActionPermission(T(com.liangyu.system.enums.BusinessFormKey).RCA.code()) or @ss.hasAnyPermi('planManagement:rca:add,planManagement:rca:edit')")
    @PostMapping("/{reportId}/submit")
    public AjaxResult submit(@PathVariable Long reportId, @RequestBody(required = false) SfRcaReport report)
    { return success(rcaService.submitRcaReport(reportId, report, getUsername(), operatorDisplayName(), SecurityUtils.getUserId(), hasDraftSubmitPermission())); }

    /** 当前节点真实办理人暂存当前节点表单字段，不推进流程也不写流程日志。 */
    @Log(title = "意见整改单暂存", businessType = BusinessType.UPDATE)
    @PreAuthorize("@workflowDynamicPermissionService.hasWorkflowActionPermission(T(com.liangyu.system.enums.BusinessFormKey).RCA.code()) or @ss.hasAnyPermi('planManagement:rca:add,planManagement:rca:edit')")
    @PostMapping("/{reportId}/draft")
    public AjaxResult draft(@PathVariable Long reportId, @RequestBody(required = false) SfRcaReport report)
    { return success(rcaService.saveRcaDraft(reportId, report, getUsername(), SecurityUtils.getUserId(), hasDraftSubmitPermission())); }

    /** 原因分析协填抽屉保存本人字段，不推进流程也不写流程日志。 */
    @Log(title = "意见整改单原因分析协填保存", businessType = BusinessType.UPDATE)
    @PreAuthorize("@sfRcaReportServiceImpl.canSaveAnalysisFill(#reportId, T(com.liangyu.common.utils.SecurityUtils).getUserId())")
    @PostMapping("/{reportId}/analysisFill")
    public AjaxResult analysisFill(@PathVariable Long reportId,
            @RequestBody(required = false) SfRcaAnalysisFillSaveRequest request)
    { return success(rcaService.saveAnalysisFill(reportId, request, getUsername(), SecurityUtils.getUserId())); }

    /** 纠正措施协填抽屉保存本人措施字段，不推进流程也不写流程日志。 */
    @Log(title = "意见整改单纠正措施协填保存", businessType = BusinessType.UPDATE)
    @PreAuthorize("@sfRcaReportServiceImpl.canSaveMeasureFill(#reportId, T(com.liangyu.common.utils.SecurityUtils).getUserId())")
    @PostMapping("/{reportId}/measureFill")
    public AjaxResult measureFill(@PathVariable Long reportId,
            @RequestBody(required = false) SfRcaMeasureFillSaveRequest request)
    { return success(rcaService.saveMeasureFill(reportId, request, getUsername(), SecurityUtils.getUserId())); }

    /** 兼容旧原因分析失焦保存；新前端只调用 analysisFill。 */
    @Log(title = "意见整改单原因分析自动保存", businessType = BusinessType.UPDATE)
    @PreAuthorize("@sfRcaReportServiceImpl.canAutosaveAnalysis(#reportId, T(com.liangyu.common.utils.SecurityUtils).getUserId())")
    @PostMapping("/{reportId}/analysisAutosave")
    public AjaxResult analysisAutosave(@PathVariable Long reportId,
            @RequestBody(required = false) SfRcaAnalysisAutosaveRequest request)
    { return success(rcaService.autosaveAnalysis(reportId, request, getUsername(), SecurityUtils.getUserId())); }

    /** 兼容旧纠正措施失焦保存；新前端只调用 measureFill。 */
    @Log(title = "意见整改单纠正措施自动保存", businessType = BusinessType.UPDATE)
    @PreAuthorize("@sfRcaReportServiceImpl.canAutosaveMeasureExecution(#reportId, T(com.liangyu.common.utils.SecurityUtils).getUserId())")
    @PostMapping("/{reportId}/measureExecutionAutosave")
    public AjaxResult measureExecutionAutosave(@PathVariable Long reportId,
            @RequestBody(required = false) SfRcaMeasureExecutionAutosaveRequest request)
    { return success(rcaService.autosaveMeasureExecution(reportId, request, getUsername(), SecurityUtils.getUserId())); }

    /** 分析名单只在分析节点由当前协调人保存并追加本轮真实待办。 */
    @Log(title = "意见整改单邀请分析人员", businessType = BusinessType.UPDATE)
    @PreAuthorize("@workflowDynamicPermissionService.hasWorkflowActionPermission(T(com.liangyu.system.enums.BusinessFormKey).RCA.code())")
    @PostMapping("/{reportId}/analysisInvitations")
    public AjaxResult analysisInvitations(@PathVariable Long reportId, @RequestBody SfRcaReport report)
    { return AjaxResult.success("分析人员邀请成功", rcaService.inviteAnalysisParticipants(reportId, report, getUsername(), SecurityUtils.getUserId())); }

    /** 撤回当前分析轮协填邀请，保留名单并取消待办。 */
    @Log(title = "意见整改单撤回分析人员邀请", businessType = BusinessType.UPDATE)
    @PreAuthorize("@workflowDynamicPermissionService.hasWorkflowActionPermission(T(com.liangyu.system.enums.BusinessFormKey).RCA.code())")
    @PostMapping("/{reportId}/analysisInvitations/withdraw")
    public AjaxResult withdrawAnalysisInvitations(@PathVariable Long reportId, @RequestBody(required = false) SfRcaInvitationRequest request)
    { return AjaxResult.success("分析人员邀请已撤回", rcaService.withdrawAnalysisInvitation(reportId, request, getUsername(), SecurityUtils.getUserId())); }

    /** 邀请在当前会签轮次追加真实待办，重复请求不会重复建任务。 */
    @Log(title = "意见整改单邀请措施执行人", businessType = BusinessType.UPDATE)
    @PreAuthorize("@workflowDynamicPermissionService.hasWorkflowActionPermission(T(com.liangyu.system.enums.BusinessFormKey).RCA.code())")
    @PostMapping("/{reportId}/measureInvitations")
    public AjaxResult measureInvitations(@PathVariable Long reportId, @RequestBody SfRcaReport report)
    { return AjaxResult.success("纠正措施执行人邀请成功", rcaService.inviteMeasureExecutors(reportId, report, getUsername(), SecurityUtils.getUserId())); }

    /** 撤回当前措施执行人邀请，保留责任/执行人分派并取消追加待办。 */
    @Log(title = "意见整改单撤回措施执行人邀请", businessType = BusinessType.UPDATE)
    @PreAuthorize("@workflowDynamicPermissionService.hasWorkflowActionPermission(T(com.liangyu.system.enums.BusinessFormKey).RCA.code())")
    @PostMapping("/{reportId}/measureInvitations/withdraw")
    public AjaxResult withdrawMeasureInvitations(@PathVariable Long reportId, @RequestBody(required = false) SfRcaInvitationRequest request)
    { return AjaxResult.success("纠正措施执行人邀请已撤回", rcaService.withdrawMeasureInvitation(reportId, request, getUsername(), SecurityUtils.getUserId())); }

    /** 提交预览复用服务端办理人解析，避免前端猜测后继节点。 */
    @PreAuthorize("@workflowDynamicPermissionService.hasWorkflowActionPermission(T(com.liangyu.system.enums.BusinessFormKey).RCA.code()) or @ss.hasAnyPermi('planManagement:rca:add,planManagement:rca:edit')")
    @GetMapping("/{reportId}/submitPreview")
    public AjaxResult submitPreview(@PathVariable Long reportId)
    { return success(rcaService.previewRcaSubmit(reportId, SecurityUtils.getUserId(), hasDraftSubmitPermission())); }

    /** 驳回意见和目标节点均由通用工作流校验。 */
    @PreAuthorize("@workflowDynamicPermissionService.hasWorkflowActionPermission(T(com.liangyu.system.enums.BusinessFormKey).RCA.code())")
    @PostMapping("/{reportId}/reject")
    public AjaxResult reject(@PathVariable Long reportId, @RequestBody(required = false) SfRcaReport report)
    { return success(rcaService.rejectRcaReport(reportId, report, getUsername(), SecurityUtils.getUserId())); }

    /** 回退仅接受通用工作流允许的历史节点。 */
    @PreAuthorize("@workflowDynamicPermissionService.hasWorkflowActionPermission(T(com.liangyu.system.enums.BusinessFormKey).RCA.code())")
    @PostMapping("/{reportId}/rollback")
    public AjaxResult rollback(@PathVariable Long reportId, @RequestBody(required = false) SfRcaReport report)
    { return success(rcaService.rollbackRcaReport(reportId, report, getUsername(), SecurityUtils.getUserId())); }

    /** 撤回身份最终由通用工作流的实际办理记录校验。 */
    @PreAuthorize("@workflowDynamicPermissionService.hasWorkflowActionPermission(T(com.liangyu.system.enums.BusinessFormKey).RCA.code())")
    @PostMapping("/{reportId}/withdraw")
    public AjaxResult withdraw(@PathVariable Long reportId, @RequestBody(required = false) SfRcaReport report)
    { return success(rcaService.withdrawRcaReport(reportId, report, getUsername(), SecurityUtils.getUserId())); }

    /** 终止仅开放给配置的流程管理员并要求原因。 */
    @PreAuthorize("@workflowDynamicPermissionService.hasWorkflowTerminatePermission(T(com.liangyu.system.enums.BusinessFormKey).RCA.code())")
    @PostMapping("/{reportId}/terminate")
    public AjaxResult terminate(@PathVariable Long reportId, @RequestBody(required = false) SfRcaReport report)
    { return success(rcaService.terminateRcaReport(reportId, report, getUsername(), SecurityUtils.getUserId())); }

    /** 导出沿用列表筛选并使用受控排序字段。 */
    @Log(title = "意见整改单", businessType = BusinessType.EXPORT)
    @PreAuthorize("@ss.hasPermi('planManagement:rca:export')")
    @PostMapping("/export")
    public void export(HttpServletResponse response, SfRcaReport report)
    { List<SfRcaReportExportVo> rows = rcaService.selectRcaReportExportList(report); new ExcelUtil<>(SfRcaReportExportVo.class).exportExcel(response, rows, "意见整改单"); }

    /** 导入先全批次校验，任一错误时返回保留原数据的错误工作簿。 */
    @Log(title = "意见整改单", businessType = BusinessType.IMPORT)
    @PreAuthorize("@ss.hasPermi('planManagement:rca:import')")
    @PostMapping("/importData")
    public AjaxResult importData(@RequestParam("file") MultipartFile file)
    { return success(rcaService.importRcaDrafts(file, getUsername(), operatorDisplayName(), SecurityUtils.getUserId())); }

    /** 模板与导入 DTO 共用列定义，防止列契约漂移。 */
    @PreAuthorize("@ss.hasPermi('planManagement:rca:import')")
    @PostMapping("/importTemplate")
    public void importTemplate(HttpServletResponse response) { rcaService.writeImportTemplate(response); }

    /** 删除只做逻辑删除并阻断运行中或异常终止记录。 */
    @Log(title = "意见整改单", businessType = BusinessType.DELETE)
    @PreAuthorize("@ss.hasPermi('planManagement:rca:remove')")
    @DeleteMapping("/{reportIds}")
    public AjaxResult remove(@PathVariable Long[] reportIds)
    { return toAjax(rcaService.deleteRcaReportByIds(reportIds, getUsername(), operatorDisplayName(), SecurityUtils.getUserId())); }

    /** 首节点提交兜底仅认可新增或编辑菜单权限。 */
    private boolean hasDraftSubmitPermission() { return permissionService.hasAnyPermi("planManagement:rca:add,planManagement:rca:edit"); }

    /** 操作人名称只作展示快照，稳定身份始终使用 SecurityUtils.getUserId()。 */
    private String operatorDisplayName()
    { String nickName = getLoginUser().getUser() == null ? null : getLoginUser().getUser().getNickName(); return StringUtils.isEmpty(nickName) ? getUsername() : nickName; }
}
