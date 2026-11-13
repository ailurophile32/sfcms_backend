package com.liangyu.web.controller.plan;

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
import com.liangyu.common.annotation.Log;
import com.liangyu.common.constant.HttpStatus;
import com.liangyu.common.core.controller.BaseController;
import com.liangyu.common.core.domain.AjaxResult;
import com.liangyu.common.core.page.PageDomain;
import com.liangyu.common.core.page.TableDataInfo;
import com.liangyu.common.core.page.TableSupport;
import com.liangyu.common.enums.BusinessType;
import com.liangyu.common.exception.ServiceException;
import com.liangyu.common.utils.PageUtils;
import com.liangyu.common.utils.SecurityUtils;
import com.liangyu.common.utils.poi.ExcelUtil;
import com.liangyu.framework.web.service.PermissionService;
import com.liangyu.system.domain.SfInternalWitnessPlan;
import com.liangyu.system.domain.dto.SfInternalWitnessBackTemplateRequest;
import com.liangyu.system.domain.dto.SfInternalWitnessAgreementCreateRequest;
import com.liangyu.system.domain.dto.SfInternalWitnessNuclearCreateRequest;
import com.liangyu.system.domain.dto.SfInternalWitnessNuclearJobsValidateRequest;
import com.liangyu.system.domain.dto.SfInternalWitnessPlanIssueRequest;
import com.liangyu.system.domain.vo.SfInternalWitnessPlanCurrentViewExportRequest;
import com.liangyu.system.enums.BusinessFormKey;
import com.liangyu.system.enums.SfInternalWitnessPlanSourceType;
import com.liangyu.system.service.ISfInternalWitnessPlanService;
import com.liangyu.system.utils.SfInternalWitnessPlanOrderBy;

/**
 * 厂内见证计划控制器。
 *
 * 功能职责：提供列表、详情、手工建点、来源选取创建、通知单前置维护、附件保存、反存模板、导出和逻辑删除接口。
 * 输入：查询条件、计划表单、来源候选快照、计划ID集合和附件 JSON。
 * 输出：分页列表、候选列表、操作结果或 Excel 文件。
 * 约束：每个操作接口使用独立 @ss.hasPermi 权限，批量操作复用单条操作权限点。
 */
@RestController
@RequestMapping("/planManagement/internalWitnessPlan")
public class SfInternalWitnessPlanController extends BaseController
{
    @Autowired
    private tools.jackson.databind.ObjectMapper listObjectMapper;

    /** 只预热列表类型的序列化元数据，避免首次完整响应临时解析；不查询或缓存列表。 */
    @jakarta.annotation.PostConstruct
    public void initializeListMetadata()
    {
        SfInternalWitnessPlan shape = new SfInternalWitnessPlan();
        shape.setCreateTime(new java.util.Date(0));
        listObjectMapper.writeValueAsBytes(new TableDataInfo(List.of(shape), 1));
    }

    @Autowired
    private ISfInternalWitnessPlanService internalWitnessPlanService;

    @Autowired
    private PermissionService permissionService;

    @PreAuthorize("@ss.hasPermi('planManagement:internalWitnessPlan:list') or @workflowDynamicPermissionService.hasWorkflowViewPermission(T(com.liangyu.system.enums.BusinessFormKey).INTERNAL_WITNESS_PLAN.code())")
    @GetMapping("/meta")
    public AjaxResult meta()
    {
        return success(internalWitnessPlanService.selectInternalWitnessPlanMeta(SecurityUtils.getUserId()));
    }

    @PreAuthorize("@ss.hasPermi('planManagement:internalWitnessPlan:list') or @workflowDynamicPermissionService.hasWorkflowViewPermission(T(com.liangyu.system.enums.BusinessFormKey).INTERNAL_WITNESS_PLAN.code())")
    @GetMapping("/list")
    public TableDataInfo list(SfInternalWitnessPlan plan,
            @RequestParam(defaultValue = "false") boolean onlyMine)
    {
        // 创建人来自登录会话，覆盖客户端查询上下文，避免伪造“仅自己”的归属。
        plan.getParams().put("ledgerCreatorUserId", onlyMine ? getUserId() : null);
        startInternalWitnessListPage(plan);
        List<SfInternalWitnessPlan> list = internalWitnessPlanService.selectInternalWitnessPlanList(plan,
                SecurityUtils.getUserId());
        return getDataTable(list);
    }

    private void startInternalWitnessListPage(SfInternalWitnessPlan plan)
    {
        PageDomain pageDomain = TableSupport.buildPageRequest();
        String orderBy = SfInternalWitnessPlanOrderBy.resolveListOrderBy(
                pageDomain.getOrderByColumn(), pageDomain.getIsAsc());
        // 覆盖客户端内部参数；排序由 Mapper 输出，避免分页插件再次解析。
        plan.getParams().put("pageOrderBy", orderBy);
        PageUtils.startPage("");
    }

    @PreAuthorize("@ss.hasPermi('planManagement:internalWitnessPlan:query') or @workflowDynamicPermissionService.hasWorkflowViewPermission(T(com.liangyu.system.enums.BusinessFormKey).INTERNAL_WITNESS_PLAN.code())")
    @GetMapping("/{planId}")
    public AjaxResult getInfo(@PathVariable Long planId)
    {
        return success(internalWitnessPlanService.selectInternalWitnessPlanById(planId, SecurityUtils.getUserId()));
    }

    @PreAuthorize("@ss.hasPermi('planManagement:internalWitnessPlan:query') or @workflowDynamicPermissionService.hasWorkflowViewPermission(T(com.liangyu.system.enums.BusinessFormKey).INTERNAL_WITNESS_PLAN.code())")
    @GetMapping("/{planId}/workflowHistory")
    public AjaxResult workflowHistory(@PathVariable Long planId)
    {
        return success(internalWitnessPlanService.selectWorkflowHistory(planId));
    }

    /** 查询下达弹窗中当前工区可通知的质量员远程候选。 */
    @PreAuthorize("@ss.hasPermi('planManagement:internalWitnessPlan:query') or @workflowDynamicPermissionService.hasWorkflowViewPermission(T(com.liangyu.system.enums.BusinessFormKey).INTERNAL_WITNESS_PLAN.code())")
    @GetMapping("/issue-assignee-options")
    public AjaxResult issueAssigneeOptions(@RequestParam(required = false) String workArea,
            @RequestParam(required = false) String keyword,
            @RequestParam(required = false) Integer pageNum,
            @RequestParam(required = false) Integer pageSize,
            @RequestParam(required = false) String selectedValue)
    {
        return success(internalWitnessPlanService.selectIssueAssigneeOptions(workArea, keyword, selectedValue,
                pageNum, pageSize));
    }

    /** 准备未落库的复制草稿，最终新增仍由新增接口完成。 */
    @PreAuthorize("@ss.hasPermi('planManagement:internalWitnessPlan:copy') and @ss.hasPermi('planManagement:internalWitnessPlan:add')")
    @GetMapping("/{planId}/copy")
    public AjaxResult copy(@PathVariable Long planId)
    {
        return success(internalWitnessPlanService.copyInternalWitnessPlan(planId));
    }

    @Log(title = "厂内见证计划", businessType = BusinessType.INSERT)
    @PreAuthorize("@ss.hasPermi('planManagement:internalWitnessPlan:add')")
    @PostMapping
    public AjaxResult add(@Validated @RequestBody SfInternalWitnessPlan plan,
            @RequestParam(defaultValue = "false") boolean confirmDuplicate)
    {
        // 普通新增接口只代表手工建点，自动来源必须走各自的服务端重建接口。
        plan.setSourceType(SfInternalWitnessPlanSourceType.MANUAL.getCode());
        return toAjax(internalWitnessPlanService.insertInternalWitnessPlan(plan, getUsername(), confirmDuplicate));
    }

    @Log(title = "厂内见证计划", businessType = BusinessType.UPDATE)
    @PreAuthorize("@ss.hasPermi('planManagement:internalWitnessPlan:edit')")
    @PutMapping
    public AjaxResult edit(@Validated @RequestBody SfInternalWitnessPlan plan)
    {
        return toAjax(internalWitnessPlanService.updateInternalWitnessPlan(plan, getUsername()));
    }

    @Log(title = "厂内见证计划手工关闭", businessType = BusinessType.UPDATE)
    @PreAuthorize("@ss.hasPermi('planManagement:internalWitnessPlan:edit')")
    @PostMapping("/manual-close")
    public AjaxResult manualClose(@RequestBody Long[] planIds)
    {
        return toAjax(internalWitnessPlanService.manuallyCloseInternalWitnessPlanByIds(planIds, getUsername()));
    }

    @Log(title = "厂内见证计划", businessType = BusinessType.DELETE)
    @PreAuthorize("@ss.hasPermi('planManagement:internalWitnessPlan:remove')")
    @DeleteMapping("/{planIds}")
    public AjaxResult remove(@PathVariable Long[] planIds)
    {
        return toAjax(internalWitnessPlanService.deleteInternalWitnessPlanByIds(planIds, getUsername()));
    }

    @Log(title = "厂内见证计划下达", businessType = BusinessType.UPDATE)
    @PreAuthorize("@workflowDynamicPermissionService.hasWorkflowActionPermission(T(com.liangyu.system.enums.BusinessFormKey).INTERNAL_WITNESS_PLAN.code()) or @ss.hasAnyPermi('planManagement:internalWitnessPlan:add,planManagement:internalWitnessPlan:edit')")
    @PostMapping("/issue")
    public AjaxResult issue(@RequestBody SfInternalWitnessPlanIssueRequest request)
    {
        Long[] planIds = request == null ? null : request.getPlanIds();
        return toAjax(internalWitnessPlanService.issueInternalWitnessPlanByIds(planIds, request, getUsername(),
                SecurityUtils.getUserId(), hasDraftSubmitPermission()));
    }

    @Log(title = "厂内见证计划下达", businessType = BusinessType.UPDATE)
    @PreAuthorize("@workflowDynamicPermissionService.hasWorkflowActionPermission(T(com.liangyu.system.enums.BusinessFormKey).INTERNAL_WITNESS_PLAN.code()) or @ss.hasAnyPermi('planManagement:internalWitnessPlan:add,planManagement:internalWitnessPlan:edit')")
    @PostMapping("/{planId}/issue")
    public AjaxResult issueOne(@PathVariable Long planId,
            @RequestBody(required = false) SfInternalWitnessPlanIssueRequest plan)
    {
        return success(internalWitnessPlanService.issueInternalWitnessPlan(planId, plan, getUsername(),
                SecurityUtils.getUserId(), hasDraftSubmitPermission()));
    }

    /** 仅供仍停留在旧四节点冻结实例“待确认”节点的历史任务办理。 */
    @Log(title = "厂内见证计划确认", businessType = BusinessType.UPDATE)
    @PreAuthorize("@workflowDynamicPermissionService.hasWorkflowActionPermission(T(com.liangyu.system.enums.BusinessFormKey).INTERNAL_WITNESS_PLAN.code())")
    @PostMapping("/{planId}/confirm")
    public AjaxResult confirm(@PathVariable Long planId,
            @RequestBody(required = false) SfInternalWitnessPlan plan)
    {
        return success(internalWitnessPlanService.confirmInternalWitnessPlan(planId, plan, getUsername(),
                SecurityUtils.getUserId()));
    }

    @Log(title = "厂内见证计划驳回", businessType = BusinessType.UPDATE)
    @PreAuthorize("@workflowDynamicPermissionService.hasWorkflowActionPermission(T(com.liangyu.system.enums.BusinessFormKey).INTERNAL_WITNESS_PLAN.code())")
    @PostMapping("/{planId}/reject")
    public AjaxResult reject(@PathVariable Long planId, @RequestBody SfInternalWitnessPlan plan)
    {
        return success(internalWitnessPlanService.rejectInternalWitnessPlan(planId, plan, getUsername(),
                SecurityUtils.getUserId()));
    }

    @Log(title = "厂内见证计划回退", businessType = BusinessType.UPDATE)
    @PreAuthorize("@workflowDynamicPermissionService.hasWorkflowActionPermission(T(com.liangyu.system.enums.BusinessFormKey).INTERNAL_WITNESS_PLAN.code())")
    @PostMapping("/{planId}/rollback")
    public AjaxResult rollback(@PathVariable Long planId,
            @RequestBody(required = false) SfInternalWitnessPlan plan)
    {
        return success(internalWitnessPlanService.rollbackInternalWitnessPlan(planId, plan, getUsername(),
                SecurityUtils.getUserId()));
    }

    @Log(title = "厂内见证计划撤回", businessType = BusinessType.UPDATE)
    @PreAuthorize("@ss.hasPermi('planManagement:internalWitnessPlan:query') or @workflowDynamicPermissionService.hasWorkflowViewPermission(T(com.liangyu.system.enums.BusinessFormKey).INTERNAL_WITNESS_PLAN.code())")
    @PostMapping("/withdraw")
    public AjaxResult withdraw(@RequestBody Long[] planIds)
    {
        return toAjax(internalWitnessPlanService.withdrawInternalWitnessPlanByIds(planIds, getUsername(),
                SecurityUtils.getUserId()));
    }

    @Log(title = "厂内见证计划附件", businessType = BusinessType.UPDATE)
    @PreAuthorize("@ss.hasPermi('planManagement:internalWitnessPlan:attachment')")
    @PostMapping("/{planId}/attachment")
    public AjaxResult attachment(@PathVariable Long planId, @RequestBody Map<String, String> body)
    {
        return toAjax(internalWitnessPlanService.updateAttachmentJson(planId, body.get("attachmentJson"), getUsername()));
    }

    /** 预检厂内见证计划反存到见证点模板的新增、覆盖、跳过和失败明细。 */
    @Log(title = "厂内见证计划反存模板预检", businessType = BusinessType.OTHER)
    @PreAuthorize("@ss.hasPermi('planManagement:internalWitnessPlan:backTemplate')")
    @PostMapping("/backTemplate/preview")
    public AjaxResult backTemplatePreview(@RequestBody SfInternalWitnessBackTemplateRequest request)
    {
        return success(internalWitnessPlanService.previewBackToWitnessTemplate(request));
    }

    /** 按预检口径执行厂内见证计划反存到见证点模板写入。 */
    @Log(title = "厂内见证计划反存模板", businessType = BusinessType.INSERT)
    @PreAuthorize("@ss.hasPermi('planManagement:internalWitnessPlan:backTemplate')")
    @PostMapping("/backTemplate")
    public AjaxResult backTemplate(@RequestBody SfInternalWitnessBackTemplateRequest request)
    {
        return success(internalWitnessPlanService.backToWitnessTemplate(request, getUsername()));
    }

    @Log(title = "从核电质量计划创建厂内见证计划", businessType = BusinessType.INSERT)
    @PreAuthorize("@ss.hasPermi('planManagement:internalWitnessPlan:createFromNuclear')")
    @PostMapping("/createFromNuclear")
    public AjaxResult createFromNuclear(@RequestBody SfInternalWitnessNuclearCreateRequest request,
            @RequestParam(defaultValue = "false") boolean confirmDuplicate)
    {
        return toAjax(internalWitnessPlanService.createFromNuclearPlans(request, getUsername(), confirmDuplicate));
    }

    /** 从一条监造协议及其产品类型下的当前模板生成厂内见证计划。 */
    @Log(title = "从监造协议创建厂内见证计划", businessType = BusinessType.INSERT)
    @PreAuthorize("@ss.hasPermi('planManagement:internalWitnessPlan:createFromAgreement')")
    @PostMapping("/createFromAgreement")
    public AjaxResult createFromAgreement(@RequestBody SfInternalWitnessAgreementCreateRequest request,
            @RequestParam(defaultValue = "false") boolean confirmDuplicate)
    {
        return toAjax(internalWitnessPlanService.createFromAgreement(request, getUsername(), confirmDuplicate));
    }

    @Log(title = "从生产调度计划创建厂内见证计划", businessType = BusinessType.INSERT)
    @PreAuthorize("@ss.hasPermi('planManagement:internalWitnessPlan:createFromDispatch')")
    @PostMapping("/createFromDispatch")
    public AjaxResult createFromDispatch(@RequestBody List<SfInternalWitnessPlan> plans)
    {
        return toAjax(internalWitnessPlanService.createFromDispatchPlans(plans, getUsername()));
    }

    /** 只读预览，复用创建时的工号、核电来源及日期匹配规则。 */
    @PreAuthorize("@ss.hasPermi('planManagement:internalWitnessPlan:createFromNuclear')")
    @PostMapping("/nuclear/preview")
    public AjaxResult previewNuclearPlans(@RequestBody(required = false) SfInternalWitnessNuclearCreateRequest request)
    {
        return success(internalWitnessPlanService.previewNuclearPlans(request));
    }

    /** 只读预校验合并后的全部工号，失败文案直接用于界面修正输入。 */
    @PreAuthorize("@ss.hasPermi('planManagement:internalWitnessPlan:createFromNuclear')")
    @PostMapping("/nuclear/validate-jobs")
    public AjaxResult validateNuclearJobs(@RequestBody(required = false) SfInternalWitnessNuclearJobsValidateRequest request)
    {
        if (request == null || request.getSourcePlanId() == null)
        {
            return AjaxResult.error("请选择核电质量计划");
        }
        if (request.getJobNos() == null || request.getJobNos().isEmpty())
        {
            return AjaxResult.error("请指定工号");
        }
        internalWitnessPlanService.validateNuclearTargetJobs(request);
        return success();
    }

    @PreAuthorize("@ss.hasPermi('planManagement:internalWitnessPlan:createFromNuclear')")
    @GetMapping("/nuclear/projects")
    public AjaxResult nuclearProjects(@RequestParam(required = false) String filter,
            @RequestParam(required = false) Integer pageNum,
            @RequestParam(required = false) Integer pageSize)
    {
        return success(internalWitnessPlanService.selectNuclearProjectOptions(filter, pageNum, pageSize));
    }

    @PreAuthorize("@ss.hasPermi('planManagement:internalWitnessPlan:createFromNuclear')")
    @GetMapping("/nuclear/plans")
    public AjaxResult nuclearPlans(@RequestParam(required = false) String filter,
            @RequestParam(required = false) Integer pageNum,
            @RequestParam(required = false) Integer pageSize,
            @RequestParam(required = false) String projectName)
    {
        return success(internalWitnessPlanService.selectNuclearPlanOptions(filter, pageNum, pageSize, projectName));
    }

    @PreAuthorize("@ss.hasPermi('planManagement:internalWitnessPlan:createFromNuclear')")
    @GetMapping("/nuclear/{sourcePlanId}/points")
    public AjaxResult nuclearPoints(@PathVariable Long sourcePlanId)
    {
        return success(internalWitnessPlanService.selectNuclearPointOptions(sourcePlanId));
    }

    @PreAuthorize("@ss.hasPermi('planManagement:internalWitnessPlan:createFromDispatch')")
    @GetMapping("/dispatch/jobs")
    public AjaxResult dispatchJobs(@RequestParam(required = false) String filter,
            @RequestParam(required = false) Integer pageNum,
            @RequestParam(required = false) Integer pageSize)
    {
        return success(internalWitnessPlanService.selectDispatchJobOptions(filter, pageNum, pageSize));
    }

    @PreAuthorize("@ss.hasPermi('planManagement:internalWitnessPlan:createFromDispatch')")
    @GetMapping("/dispatch/{jobNo}/points")
    public AjaxResult dispatchPoints(@PathVariable String jobNo)
    {
        return success(internalWitnessPlanService.selectDispatchPointOptions(jobNo));
    }

    /** 查询手工新建页工号远程下拉选项。 */
    @PreAuthorize("@ss.hasPermi('planManagement:internalWitnessPlan:list')")
    @GetMapping("/job-options")
    public AjaxResult jobOptions(@RequestParam(required = false) String filter,
            @RequestParam(required = false) Integer pageNum,
            @RequestParam(required = false) Integer pageSize)
    {
        return success(internalWitnessPlanService.selectJobOptions(filter, pageNum, pageSize));
    }

    /** 查询监造协议台账工号远程下拉选项。 */
    @PreAuthorize("@ss.hasPermi('planManagement:internalWitnessPlan:createFromNuclear')")
    @GetMapping("/agreement/jobs")
    public AjaxResult agreementJobs(@RequestParam(required = false) String filter,
            @RequestParam(required = false) Integer pageNum,
            @RequestParam(required = false) Integer pageSize,
            @RequestParam(required = false) String productType)
    {
        return success(internalWitnessPlanService.selectAgreementJobOptions(filter, pageNum, pageSize, productType));
    }

    /** 查询可作为生成来源的唯一有效监造协议记录。 */
    @PreAuthorize("@ss.hasPermi('planManagement:internalWitnessPlan:createFromAgreement')")
    @GetMapping("/agreement/records")
    public AjaxResult agreementRecords(@RequestParam(required = false) String filter,
            @RequestParam(required = false) Integer pageNum,
            @RequestParam(required = false) Integer pageSize)
    {
        return success(internalWitnessPlanService.selectAgreementRecordOptions(filter, pageNum, pageSize));
    }

    /** 按监造协议产品类型加载当前有效见证点模板。 */
    @PreAuthorize("@ss.hasPermi('planManagement:internalWitnessPlan:createFromAgreement')")
    @GetMapping("/agreement/{agreementId}/points")
    public AjaxResult agreementPoints(@PathVariable Long agreementId)
    {
        return success(internalWitnessPlanService.selectAgreementPointOptions(agreementId));
    }

    /** 按工号查询监造协议台账项目名称。 */
    @PreAuthorize("@ss.hasPermi('planManagement:internalWitnessPlan:list')")
    @GetMapping("/agreement-project")
    public AjaxResult agreementProject(@RequestParam String jobNo)
    {
        return success(internalWitnessPlanService.selectAgreementProjectName(jobNo));
    }

    @PreAuthorize("@ss.hasPermi('planManagement:internalWitnessPlan:list')")
    @GetMapping("/template/work-areas")
    public AjaxResult templateWorkAreas()
    {
        return success(internalWitnessPlanService.selectTemplateWorkAreaOptions());
    }

    /** 查询反存见证点模板产品类型远程下拉选项。 */
    @PreAuthorize("@ss.hasPermi('planManagement:internalWitnessPlan:list')")
    @GetMapping("/template/product-type-options")
    public AjaxResult templateProductTypes(@RequestParam(required = false) String keyword,
            @RequestParam(required = false) String selectedValue,
            @RequestParam(required = false) Integer pageNum,
            @RequestParam(required = false) Integer pageSize)
    {
        return success(internalWitnessPlanService.selectTemplateProductTypeOptions(keyword, selectedValue, pageNum,
                pageSize));
    }

    @PreAuthorize("@ss.hasPermi('planManagement:internalWitnessPlan:list')")
    @GetMapping("/template/component-tree")
    public AjaxResult templateComponentTree(@RequestParam(required = false) String keyword,
            @RequestParam(required = false) String selectedValue,
            @RequestParam(required = false) Integer pageNum,
            @RequestParam(required = false) Integer pageSize)
    {
        return success(internalWitnessPlanService.selectTemplateComponentTree(keyword, selectedValue, pageNum, pageSize));
    }

    @PreAuthorize("@ss.hasPermi('planManagement:internalWitnessPlan:list')")
    @GetMapping("/template/process-options")
    public AjaxResult templateProcesses(@RequestParam String workArea, @RequestParam String componentName)
    {
        return success(internalWitnessPlanService.selectTemplateProcessOptions(workArea, componentName));
    }

    /** 按部件返回模板工序和所属工区，供厂内见证计划级联下拉使用。 */
    @PreAuthorize("@ss.hasPermi('planManagement:internalWitnessPlan:list')")
    @GetMapping("/template/process-options-by-component")
    public AjaxResult templateProcessesByComponent(@RequestParam String componentName,
            @RequestParam(required = false) String workArea,
            @RequestParam(required = false) String keyword,
            @RequestParam(required = false) String selectedValue,
            @RequestParam(required = false) Integer pageNum,
            @RequestParam(required = false) Integer pageSize)
    {
        return success(internalWitnessPlanService.selectTemplateProcessOptionsByComponent(componentName, workArea,
                keyword, selectedValue, pageNum, pageSize));
    }

    @PreAuthorize("@ss.hasPermi('planManagement:internalWitnessPlan:list')")
    @GetMapping("/template/witness-point-options")
    public AjaxResult templateWitnessPoints(@RequestParam String workArea, @RequestParam String componentName,
            @RequestParam String planProcess, @RequestParam(required = false) String keyword,
            @RequestParam(required = false) String selectedValue,
            @RequestParam(required = false) Integer pageNum,
            @RequestParam(required = false) Integer pageSize)
    {
        return success(internalWitnessPlanService.selectTemplateWitnessPointOptions(workArea, componentName,
                planProcess, keyword, selectedValue, pageNum, pageSize));
    }

    @Log(title = "厂内见证计划", businessType = BusinessType.EXPORT)
    @PreAuthorize("@ss.hasPermi('planManagement:internalWitnessPlan:export')")
    @PostMapping("/export")
    public void export(HttpServletResponse response, SfInternalWitnessPlan plan)
    {
        // 旧导出直接绑定查询对象，不能消费仅供分页入口生成的内部 SQL 排序。
        plan.getParams().remove("pageOrderBy");
        List<SfInternalWitnessPlan> list = internalWitnessPlanService.selectInternalWitnessPlanList(plan);
        ExcelUtil<SfInternalWitnessPlan> util = new ExcelUtil<SfInternalWitnessPlan>(SfInternalWitnessPlan.class);
        util.exportExcel(response, list, BusinessFormKey.INTERNAL_WITNESS_PLAN.formName(), "上发厂客户质量见证计划（厂内）");
    }

    /**
     * 按当前列表最终可见列导出厂内见证计划。
     *
     * @param response HTTP响应
     * @param request 强类型当前视图请求
     * @return 参数或文件生成错误；成功时文件已写入响应并返回null
     */
    @Log(title = "厂内见证计划当前视图", businessType = BusinessType.EXPORT)
    @PreAuthorize("@ss.hasPermi('planManagement:internalWitnessPlan:export')")
    @PostMapping("/export/current-view")
    public Object exportCurrentView(HttpServletResponse response,
            @RequestBody(required = false) SfInternalWitnessPlanCurrentViewExportRequest request)
    {
        try
        {
            if (request == null)
            {
                throw new ServiceException("导出参数不能为空", HttpStatus.BAD_REQUEST);
            }
            request.assertNoUnknownFields();
            internalWitnessPlanService.exportCurrentView(response, request);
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

    private boolean hasDraftSubmitPermission()
    {
        return permissionService.hasAnyPermi(
                "planManagement:internalWitnessPlan:add,planManagement:internalWitnessPlan:edit");
    }

}
