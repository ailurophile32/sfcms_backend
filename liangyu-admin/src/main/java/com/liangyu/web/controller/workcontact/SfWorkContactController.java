package com.liangyu.web.controller.workcontact;

import java.io.IOException;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;
import com.liangyu.common.annotation.Log;
import com.liangyu.common.constant.HttpStatus;
import com.liangyu.common.exception.ServiceException;
import com.liangyu.common.core.controller.BaseController;
import com.liangyu.common.core.domain.AjaxResult;
import com.liangyu.common.core.page.TableDataInfo;
import com.liangyu.common.enums.BusinessType;
import com.liangyu.common.utils.PageUtils;
import com.liangyu.common.utils.SecurityUtils;
import com.liangyu.framework.web.service.PermissionService;
import com.liangyu.system.domain.SfWorkContact;
import com.liangyu.system.domain.SysWorkflowInstance;
import com.liangyu.system.domain.dto.SfWorkContactProcessRequest;
import com.liangyu.system.domain.dto.SfWorkContactTerminateRequest;
import com.liangyu.system.domain.vo.SfWorkContactCurrentViewExportRequest;
import com.liangyu.system.service.ISfWorkContactService;

/**
 * 工作联系单草稿控制器。
 *
 * 功能职责：提供内部联系单的元数据、项目候选、列表、详情、草稿保存、流程发起和原子导入接口。
 * 输入：草稿查询条件、信息录入表单、项目候选搜索词及 Excel 文件。
 * 输出：统一 Ajax 响应、分页列表、导入结果或模板文件。
 * 约束：厂内与供方按各自计划校验项目；节点办理均严格按流程快照鉴权。
 */
@RestController
@RequestMapping("/workContact/internalContact")
public class SfWorkContactController extends BaseController
{
    @Autowired
    private ISfWorkContactService workContactService;

    @Autowired
    private PermissionService permissionService;

    /**
     * 获取信息录入页面所需的固定选项和有效部门。
     * 输入：当前登录用户的查询权限。
     * 输出：问题分类及部门候选。
     * 约束：范围选项由后端统一提供，项目候选另行按范围查询。
     */
    @PreAuthorize("@ss.hasAnyPermi('workContact:internalContact:list,workContact:dqtUpload:handle')"
            + " or @workflowDynamicPermissionService.hasWorkflowViewPermission(T(com.liangyu.system.enums.BusinessFormKey).WORK_CONTACT.code())")
    @GetMapping("/meta")
    public AjaxResult meta()
    {
        return success(workContactService.selectWorkContactMeta());
    }

    /**
     * 按所选涉及事业部预览将通知的本部门部长人员（区分已激活与未激活），仅用于页面小字提示。
     */
    @PreAuthorize("@ss.hasAnyPermi('workContact:internalContact:list,workContact:internalContact:query,workContact:internalContact:add,workContact:internalContact:edit,workContact:dqtUpload:handle')"
            + " or @workflowDynamicPermissionService.hasWorkflowViewPermission(T(com.liangyu.system.enums.BusinessFormKey).WORK_CONTACT.code())")
    @GetMapping("/deptHeadPreview")
    public AjaxResult deptHeadPreview(@RequestParam(required = false) Long deptId)
    {
        return success(workContactService.previewDeptHeadNotification(deptId));
    }

    /**
     * 分页查询工作联系单草稿台账。
     * 输入：普通搜索条件和分页参数。
     * 输出：仅包含未删除草稿的分页列表。
     * 约束：当前节点和流程状态由服务端推导。
     */
    @PreAuthorize("@ss.hasPermi('workContact:internalContact:list')"
            + " or @workflowDynamicPermissionService.hasWorkflowViewPermission(T(com.liangyu.system.enums.BusinessFormKey).WORK_CONTACT.code())")
    @GetMapping("/list")
    public TableDataInfo list(SfWorkContact contact)
    {
        PageUtils.startPage("");
        List<SfWorkContact> list = workContactService.selectWorkContactList(
                contact, getUsername(), SecurityUtils.getUserId());
        return getDataTable(list);
    }

    /**
     * 查看单个草稿详情。
     * 输入：联系单主键。
     * 输出：草稿字段和当前用户编辑权限。
     * 约束：已删除记录不可读取。
     */
    @PreAuthorize("@ss.hasPermi('workContact:internalContact:query')"
            + " or @workflowDynamicPermissionService.hasWorkflowViewPermission(T(com.liangyu.system.enums.BusinessFormKey).WORK_CONTACT.code())")
    @GetMapping("/{contactId}")
    public AjaxResult getInfo(@PathVariable Long contactId)
    {
        return success(workContactService.selectWorkContactById(
                contactId, getUsername(), SecurityUtils.getUserId()));
    }

    /**
     * 查询工作联系单的只读流程日志。
     * 输入：联系单主键。
     * 输出：通用流程日志及任务历史投影。
     * 约束：只允许拥有查询或工作流查看权限的用户读取，草稿返回空日志。
     */
    @PreAuthorize("@ss.hasPermi('workContact:internalContact:query')"
            + " or @workflowDynamicPermissionService.hasWorkflowViewPermission(T(com.liangyu.system.enums.BusinessFormKey).WORK_CONTACT.code())")
    @GetMapping("/{contactId}/workflowHistory")
    public AjaxResult workflowHistory(@PathVariable Long contactId)
    {
        return success(workContactService.selectWorkflowHistory(
                contactId, getUsername(), SecurityUtils.getUserId()));
    }

    /**
     * 按联系单范围查询见证计划项目候选，保留原接口路径兼容已有调用方。
     * 输入：可选的工号或项目名称过滤词。
     * 输出：去重后的工号和项目名称快照。
     * 约束：未传范围默认厂内；厂内排除撤回，供方允许执行完毕计划。
     */
    @PreAuthorize("@ss.hasAnyPermi('workContact:internalContact:add,workContact:internalContact:edit,workContact:dqtUpload:handle')")
    @GetMapping("/internalProjectOptions")
    public AjaxResult internalProjectOptions(@RequestParam(required = false) String filter,
            @RequestParam(required = false) String keyword,
            @RequestParam(required = false) Integer pageNum,
            @RequestParam(required = false) Integer pageSize,
            @RequestParam(required = false) String selectedValue,
            @RequestParam(required = false) Integer contactScope)
    {
        return success(workContactService.selectProjectOptions(contactScope, filter, keyword, selectedValue, pageNum, pageSize));
    }

    /** 按项目工号查询可关联的未删除厂内见证计划，value 固定使用计划主键。 */
    @PreAuthorize("@ss.hasAnyPermi('workContact:internalContact:query,workContact:internalContact:add,workContact:internalContact:edit,workContact:dqtUpload:handle')")
    @GetMapping("/internalPlanOptions")
    public AjaxResult internalPlanOptions(@RequestParam(required = false) String jobNo,
            @RequestParam(required = false) String keyword,
            @RequestParam(required = false) Long selectedValue,
            @RequestParam(required = false) Integer pageNum,
            @RequestParam(required = false) Integer pageSize)
    {
        return success(workContactService.selectInternalPlanOptions(jobNo, keyword, selectedValue, pageNum, pageSize));
    }

    /** 所有登录用户均可上传联系单附件；保存和流程办理仍由各业务接口鉴权。 */
    @Log(title = "工作联系单附件上传", businessType = BusinessType.INSERT)
    @PreAuthorize("isAuthenticated()")
    @PostMapping("/attachment/upload")
    public AjaxResult uploadAttachment(@RequestParam("file") MultipartFile file)
    {
        return success(workContactService.uploadAttachment(file, getUsername(), SecurityUtils.getUserId()));
    }

    /**
     * 新增并保存工作联系单草稿。
     * 输入：信息录入表单。
     * 输出：受影响行数及系统生成编号。
     * 约束：仅支持厂内范围，且不启动流程。
     */
    @Log(title = "工作联系单", businessType = BusinessType.INSERT)
    @PreAuthorize("@ss.hasPermi('workContact:internalContact:add')")
    @PostMapping
    public AjaxResult add(@RequestBody SfWorkContact contact)
    {
        int rows = workContactService.addDraft(contact, getUsername(), SecurityUtils.getUserId());
        return rows == 1 ? success(draftSaveResult(contact)) : error("工作联系单草稿保存失败");
    }

    /**
     * 更新当前创建人的工作联系单草稿。
     * 输入：携带联系单主键的表单。
     * 输出：受影响行数。
     * 约束：非创建人或已删除草稿不可更新。
     */
    @Log(title = "工作联系单", businessType = BusinessType.UPDATE)
    @PreAuthorize("@ss.hasPermi('workContact:internalContact:edit')")
    @PutMapping
    public AjaxResult edit(@RequestBody SfWorkContact contact)
    {
        int rows = workContactService.updateDraft(contact, getUsername(), SecurityUtils.getUserId());
        return rows == 1 ? success(draftSaveResult(contact)) : error("工作联系单草稿保存失败");
    }

    /**
     * 软删除尚未发起流程的草稿或已结束的工作联系单。
     * 输入：一个或多个联系单主键。
     * 输出：删除结果。
     * 约束：草稿仅创建人可删除；已结束单据保留流程审计且不回退电气通上传状态。
     */
    @Log(title = "工作联系单", businessType = BusinessType.DELETE)
    @PreAuthorize("@ss.hasPermi('workContact:internalContact:remove')")
    @DeleteMapping("/{contactIds}")
    public AjaxResult remove(@PathVariable Long[] contactIds)
    {
        return toAjax(workContactService.removeDraftByIds(contactIds, getUsername(), SecurityUtils.getUserId()));
    }

    /**
     * 使用原导出路径按工作联系单当前最终可见列导出。
     *
     * @param response HTTP响应
     * @param request 严格JSON当前视图请求
     * @return 参数或文件生成错误；成功时文件已写入响应并返回null
     */
    @Log(title = "工作联系单", businessType = BusinessType.EXPORT)
    @PreAuthorize("@ss.hasPermi('workContact:internalContact:export')")
    @PostMapping("/export")
    public Object export(HttpServletResponse response,
            @RequestBody(required = false) SfWorkContactCurrentViewExportRequest request)
    {
        try
        {
            if (request == null)
            {
                throw new ServiceException("导出参数不能为空", HttpStatus.BAD_REQUEST);
            }
            request.assertNoUnknownFields();
            workContactService.exportCurrentView(response, request, getUsername(), SecurityUtils.getUserId());
            return null;
        }
        catch (ServiceException exception)
        {
            int status = Integer.valueOf(HttpStatus.BAD_REQUEST).equals(exception.getCode())
                ? HttpStatus.BAD_REQUEST : HttpStatus.ERROR;
            response.reset();
            response.setStatus(status);
            return AjaxResult.error(status, exception.getMessage());
        }
    }
    /**
     * 发起工作联系单流程并进入项目经理协调。
     * 输入：当前创建人的草稿主键及读取详情时的版本号。
     * 输出：通用流程实例当前节点摘要。
     * 约束：版本不一致时拒绝发起；选人参数由通用流程按目标节点策略重新校验，不接受部门分派参数。
     */
    @Log(title = "工作联系单发起流程", businessType = BusinessType.UPDATE)
    @PreAuthorize("@ss.hasAnyPermi('workContact:internalContact:add,workContact:internalContact:edit,workContact:dqtUpload:handle')")
    @PostMapping("/{contactId}/start")
    public AjaxResult start(@PathVariable Long contactId, @RequestParam Integer expectedRevision,
            @RequestParam(required = false) List<Long> additionalTargetAssigneeIds)
    {
        SysWorkflowInstance instance = workContactService.startWorkflow(
                contactId, expectedRevision, getUsername(), SecurityUtils.getUserId(), hasDraftSubmitPermission(),
                hasDqtHandlePermission(), additionalTargetAssigneeIds);
        Map<String, Object> summary = new LinkedHashMap<>();
        summary.put("instanceId", instance.getInstanceId());
        summary.put("currentNodeIndex", instance.getCurrentNodeIndex());
        summary.put("currentNodeName", instance.getCurrentNodeName());
        return success(summary);
    }

    /**
     * 办理项目经理协调或业务部门处理节点。
     * 输入：详情版本、当前节点序号、办理意见及可选业务回复附件。
     * 输出：推进后的当前节点摘要和新联系单版本。
     * 约束：接口不接收流程动作或办理部门，指定人员与最终权限由通用流程及当前待办校验。
     */
    @Log(title = "工作联系单节点办理", businessType = BusinessType.UPDATE)
    @PreAuthorize("@ss.hasPermi('workContact:internalContact:query')"
            + " or @workflowDynamicPermissionService.hasWorkflowViewPermission(T(com.liangyu.system.enums.BusinessFormKey).WORK_CONTACT.code())")
    @PostMapping("/{contactId}/process")
    public AjaxResult process(@PathVariable Long contactId,
            @Validated @RequestBody SfWorkContactProcessRequest request)
    {
        SysWorkflowInstance instance = workContactService.processCurrentNode(
                contactId, request, getUsername(), SecurityUtils.getUserId());
        Map<String, Object> summary = new LinkedHashMap<>();
        summary.put("instanceId", instance.getInstanceId());
        summary.put("currentNodeIndex", instance.getCurrentNodeIndex());
        summary.put("currentNodeName", instance.getCurrentNodeName());
        summary.put("revision", request.getExpectedRevision() + 1);
        return success(summary);
    }

    /** 预览当前办理提交后的目标节点和办理人。 */
    @PreAuthorize("@ss.hasAnyPermi('workContact:internalContact:query,workContact:internalContact:add,workContact:internalContact:edit,workContact:dqtUpload:handle')"
            + " or @workflowDynamicPermissionService.hasWorkflowViewPermission(T(com.liangyu.system.enums.BusinessFormKey).WORK_CONTACT.code())")
    @GetMapping("/{contactId}/submitPreview")
    public AjaxResult submitPreview(@PathVariable Long contactId)
    {
        return success(workContactService.previewWorkContactSubmit(contactId, getUsername(), SecurityUtils.getUserId(),
                hasDraftSubmitPermission(), hasDqtHandlePermission()));
    }

    /**
     * 退回当前工作联系单节点至冻结快照中的上一节点。
     * 输入：联系单ID、详情版本、当前节点和退回意见。
     * 输出：退回后的流程节点摘要。
     * 约束：目标节点、动作和办理人均不从客户端接收，由服务端快照和当前任务决定。
     */
    @Log(title = "工作联系单退回", businessType = BusinessType.UPDATE)
    @PreAuthorize("@ss.hasPermi('workContact:internalContact:query')"
            + " or @workflowDynamicPermissionService.hasWorkflowViewPermission(T(com.liangyu.system.enums.BusinessFormKey).WORK_CONTACT.code())")
    @PostMapping("/{contactId}/reject")
    public AjaxResult reject(@PathVariable Long contactId,
            @Validated @RequestBody SfWorkContactProcessRequest request)
    {
        SysWorkflowInstance instance = workContactService.rejectCurrentNode(
                contactId, request, getUsername(), SecurityUtils.getUserId());
        Map<String, Object> summary = new LinkedHashMap<>();
        summary.put("instanceId", instance.getInstanceId());
        summary.put("currentNodeIndex", instance.getCurrentNodeIndex());
        summary.put("currentNodeName", instance.getCurrentNodeName());
        summary.put("revision", request.getExpectedRevision() + 1);
        return success(summary);
    }

    /** 回退到当前节点配置允许的历史节点，目标节点由后端快照最终校验。 */
    @Log(title = "工作联系单回退", businessType = BusinessType.UPDATE)
    @PreAuthorize("@ss.hasPermi('workContact:internalContact:query')"
            + " or @workflowDynamicPermissionService.hasWorkflowViewPermission(T(com.liangyu.system.enums.BusinessFormKey).WORK_CONTACT.code())")
    @PostMapping("/{contactId}/rollback")
    public AjaxResult rollback(@PathVariable Long contactId,
            @Validated @RequestBody SfWorkContactProcessRequest request)
    {
        SysWorkflowInstance instance = workContactService.rollbackCurrentNode(
                contactId, request, getUsername(), SecurityUtils.getUserId());
        Map<String, Object> summary = new LinkedHashMap<>();
        summary.put("instanceId", instance.getInstanceId());
        summary.put("currentNodeIndex", instance.getCurrentNodeIndex());
        summary.put("currentNodeName", instance.getCurrentNodeName());
        summary.put("revision", request.getExpectedRevision() + 1);
        return success(summary);
    }

    /** 撤回到上一已办理节点，仅上一节点实际办理人可执行。 */
    @Log(title = "工作联系单撤回", businessType = BusinessType.UPDATE)
    @PreAuthorize("@ss.hasPermi('workContact:internalContact:query')"
            + " or @workflowDynamicPermissionService.hasWorkflowViewPermission(T(com.liangyu.system.enums.BusinessFormKey).WORK_CONTACT.code())")
    @PostMapping("/{contactId}/withdraw")
    public AjaxResult withdraw(@PathVariable Long contactId,
            @RequestBody SfWorkContactProcessRequest request)
    {
        SysWorkflowInstance instance = workContactService.withdrawCurrentNode(
                contactId, request, getUsername(), SecurityUtils.getUserId());
        Map<String, Object> summary = new LinkedHashMap<>();
        summary.put("instanceId", instance.getInstanceId());
        summary.put("currentNodeIndex", instance.getCurrentNodeIndex());
        summary.put("currentNodeName", instance.getCurrentNodeName());
        summary.put("revision", request.getExpectedRevision() + 1);
        return success(summary);
    }

    /**
     * 由流程管理员终止运行中的工作联系单流程。
     * 输入：联系单ID、详情版本和终止原因。
     * 输出：终止后的流程实例摘要。
     * 约束：接口权限只提供入口控制，最终管理员资格仍由通用流程服务按配置校验。
     */
    @Log(title = "工作联系单终止流程", businessType = BusinessType.UPDATE)
    @PreAuthorize("@workflowDynamicPermissionService.hasWorkflowTerminatePermission(T(com.liangyu.system.enums.BusinessFormKey).WORK_CONTACT.code())")
    @PostMapping("/{contactId}/terminate")
    public AjaxResult terminate(@PathVariable Long contactId,
            @Validated @RequestBody SfWorkContactTerminateRequest request)
    {
        SysWorkflowInstance instance = workContactService.terminateWorkflow(
                contactId, request, getUsername(), SecurityUtils.getUserId());
        Map<String, Object> summary = new LinkedHashMap<>();
        summary.put("instanceId", instance.getInstanceId());
        summary.put("currentNodeIndex", instance.getCurrentNodeIndex());
        summary.put("currentNodeName", instance.getCurrentNodeName());
        summary.put("revision", request.getExpectedRevision() + 1);
        return success(summary);
    }

    /**
     * 原子导入工作联系单草稿。
     * 输入：单个 Excel 文件。
     * 输出：整批成功统计，或整批失败的错误位置和标注文件。
     * 约束：任一字段错误时所有行均不落库。
     */
    @Log(title = "工作联系单", businessType = BusinessType.IMPORT)
    @PreAuthorize("@ss.hasPermi('workContact:internalContact:import')")
    @PostMapping("/importData")
    public AjaxResult importData(@RequestParam("file") MultipartFile file)
    {
        return AjaxResult.success("导入完成", workContactService.importDrafts(file, getUsername()));
    }

    /**
     * 下载工作联系单草稿导入模板。
     * 输入：HTTP 响应。
     * 输出：只包含一期可导入字段的 Excel 模板。
     */
    @PreAuthorize("@ss.hasPermi('workContact:internalContact:import')")
    @PostMapping("/importTemplate")
    public void importTemplate(HttpServletResponse response) throws IOException
    {
        workContactService.writeImportTemplate(response);
    }

    /** 首节点无办理人发起兜底只认新增/编辑菜单权限。 */
    private boolean hasDraftSubmitPermission()
    {
        return permissionService.hasAnyPermi("workContact:internalContact:add,workContact:internalContact:edit");
    }

    /** 电气通处理权限只能发起存在有效创建来源关系的本人草稿，服务层负责校验来源关系。 */
    private boolean hasDqtHandlePermission()
    {
        return permissionService.hasPermi("workContact:dqtUpload:handle");
    }

    /** 保存接口仅返回前端后续发起流程所需的并发标识，避免重复读取完整草稿。 */
    private Map<String, Object> draftSaveResult(SfWorkContact contact)
    {
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("contactId", contact.getContactId());
        result.put("revision", contact.getRevision());
        return result;
    }
}
