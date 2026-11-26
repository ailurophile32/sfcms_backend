package com.liangyu.web.controller.plan;

import com.liangyu.common.annotation.Log;
import com.liangyu.common.core.controller.BaseController;
import com.liangyu.common.core.domain.AjaxResult;
import com.liangyu.common.core.page.PageDomain;
import com.liangyu.common.core.page.TableDataInfo;
import com.liangyu.common.core.page.TableSupport;
import com.liangyu.common.enums.BusinessType;
import com.liangyu.common.constant.HttpStatus;
import com.liangyu.common.exception.ServiceException;
import com.liangyu.common.utils.PageUtils;
import com.liangyu.common.utils.SecurityUtils;
import com.liangyu.common.utils.StringUtils;
import com.liangyu.framework.web.service.PermissionService;
import com.liangyu.system.domain.SfNuclearQualityPlan;
import com.liangyu.system.domain.vo.SfNuclearQualityPlanUpgradeRequest;
import com.liangyu.system.domain.vo.SfNuclearQualityPlanCurrentViewExportRequest;
import com.liangyu.system.service.ISfNuclearQualityPlanService;
import com.liangyu.system.service.SfNuclearQualityPlanDocumentService;
import com.liangyu.system.utils.SfNuclearQualityPlanOrderBy;
import com.liangyu.system.utils.SupplierBusinessScope;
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

import java.util.List;

/** 核电质量计划业务接口，流程流转统一委托通用工作流服务。 */
@RestController
@RequestMapping({"/planManagement/nuclearQualityPlan", "/planManagement/supplierNuclearQualityPlan"})
public class SfNuclearQualityPlanController extends BaseController
{
    @Autowired
    private SfNuclearQualityPlanDocumentService documentService;

    @PreAuthorize("@supplierBusinessScope.hasPermi('planManagement:nuclearQualityPlan:export') and (@supplierBusinessScope.hasPermi('planManagement:nuclearQualityPlan:query') or @supplierBusinessScope.hasWorkflowViewPermission(T(com.liangyu.system.enums.BusinessFormKey).NUCLEAR_QUALITY_PLAN.code()))")
    @GetMapping("/{planId}/document/check")
    public AjaxResult checkCompleteDocument(@PathVariable Long planId, @RequestParam(defaultValue = "word") String format)
    {
        return success(documentService.checkComplete(planId, getUserId(), getUsername(), format));
    }

    @Log(title = "核电质量计划完整文档", businessType = BusinessType.EXPORT)
    @PreAuthorize("@supplierBusinessScope.hasPermi('planManagement:nuclearQualityPlan:export') and (@supplierBusinessScope.hasPermi('planManagement:nuclearQualityPlan:query') or @supplierBusinessScope.hasWorkflowViewPermission(T(com.liangyu.system.enums.BusinessFormKey).NUCLEAR_QUALITY_PLAN.code()))")
    @GetMapping("/{planId}/document")
    public void exportCompleteDocument(@PathVariable Long planId, @RequestParam(defaultValue = "word") String format, HttpServletResponse response)
    {
        documentService.exportComplete(planId, getUserId(), getUsername(), format, response);
    }

    /** 封面预检与下载同时要求导出和原详情查看权限。 */
    @PreAuthorize("@supplierBusinessScope.hasPermi('planManagement:nuclearQualityPlan:export') and (@supplierBusinessScope.hasPermi('planManagement:nuclearQualityPlan:query') or @supplierBusinessScope.hasWorkflowViewPermission(T(com.liangyu.system.enums.BusinessFormKey).NUCLEAR_QUALITY_PLAN.code()))")
    @GetMapping("/{planId}/cover-word/check")
    public AjaxResult checkCoverWord(@PathVariable Long planId)
    {
        return success(documentService.check(planId, getUserId(), getUsername()));
    }

    /** 下载前复验已保存数据与流程状态，不保存或推进业务。 */
    @Log(title = "核电质量计划封面", businessType = BusinessType.EXPORT)
    @PreAuthorize("@supplierBusinessScope.hasPermi('planManagement:nuclearQualityPlan:export') and (@supplierBusinessScope.hasPermi('planManagement:nuclearQualityPlan:query') or @supplierBusinessScope.hasWorkflowViewPermission(T(com.liangyu.system.enums.BusinessFormKey).NUCLEAR_QUALITY_PLAN.code()))")
    @GetMapping("/{planId}/cover-word")
    public void exportCoverWord(@PathVariable Long planId, HttpServletResponse response)
    {
        documentService.exportDocument(planId, getUserId(), getUsername(), response);
    }

    @Autowired
    private ISfNuclearQualityPlanService planService;

    @Autowired
    private PermissionService permissionService;

    /** 分页查询质量计划并返回当前流程摘要。 */
    @PreAuthorize("@supplierBusinessScope.hasPermi('planManagement:nuclearQualityPlan:list') or @supplierBusinessScope.hasWorkflowViewPermission(T(com.liangyu.system.enums.BusinessFormKey).NUCLEAR_QUALITY_PLAN.code())")
    @GetMapping("/list")
    public TableDataInfo list(SfNuclearQualityPlan plan,
            @RequestParam(defaultValue = "false") boolean onlyMine)
    {
        // 仅供方列表支持创建人筛选；归属从登录会话取得并覆盖客户端内部参数。
        plan.getParams().put("ledgerCreatorUserId", SupplierBusinessScope.supplier() && onlyMine ? getUserId() : null);
        startNuclearQualityPlanListPage(plan);
        List<SfNuclearQualityPlan> list = planService.selectNuclearQualityPlanList(plan, SecurityUtils.getUserId());
        return getDataTable(list);
    }

    private void startNuclearQualityPlanListPage(SfNuclearQualityPlan plan)
    {
        PageDomain pageDomain = TableSupport.buildPageRequest();
        String column = pageDomain.getOrderByColumn();
        String orderBy = SupplierBusinessScope.supplier() && "productType".equals(column) ? ""
                : SfNuclearQualityPlanOrderBy.resolveListOrderBy(column, pageDomain.getIsAsc());
        // 覆盖客户端内部参数；排序由 Mapper 输出，避免分页插件再次解析。
        plan.getParams().put("pageOrderBy", orderBy);
        PageUtils.startPage("");
    }

    /** 返回质量计划页面所需模板和业务选项。 */
    @PreAuthorize("@supplierBusinessScope.hasPermi('planManagement:nuclearQualityPlan:list') or @supplierBusinessScope.hasWorkflowViewPermission(T(com.liangyu.system.enums.BusinessFormKey).NUCLEAR_QUALITY_PLAN.code())")
    @GetMapping("/options")
    public AjaxResult options()
    {
        return success(planService.selectNuclearQualityPlanOptions(SecurityUtils.getUserId()));
    }

    /** 查询本模块可选的当前有效见证点模板产品类型。 */
    @PreAuthorize("@supplierBusinessScope.hasPermi('planManagement:nuclearQualityPlan:list')")
    @GetMapping("/product-type-options")
    public AjaxResult productTypeOptions(@RequestParam(required = false) String keyword,
            @RequestParam(required = false) String selectedValue,
            @RequestParam(required = false) Integer pageNum,
            @RequestParam(required = false) Integer pageSize)
    {
        return success(planService.selectProductTypeOptions(keyword, selectedValue, pageNum, pageSize));
    }

    /** 查询详情并计算当前登录用户的办理权限。 */
    @PreAuthorize("@supplierBusinessScope.hasPermi('planManagement:nuclearQualityPlan:query') or @supplierBusinessScope.hasWorkflowViewPermission(T(com.liangyu.system.enums.BusinessFormKey).NUCLEAR_QUALITY_PLAN.code())")
    @GetMapping("/{planId}")
    public AjaxResult getInfo(@PathVariable Long planId)
    {
        return success(planService.selectNuclearQualityPlanById(planId, SecurityUtils.getUserId(), getUsername()));
    }

    /** 查询任务历史和不可变流程日志。 */
    @PreAuthorize("@supplierBusinessScope.hasPermi('planManagement:nuclearQualityPlan:query') or @supplierBusinessScope.hasWorkflowViewPermission(T(com.liangyu.system.enums.BusinessFormKey).NUCLEAR_QUALITY_PLAN.code())")
    @GetMapping("/{planId}/workflowHistory")
    public AjaxResult workflowHistory(@PathVariable Long planId)
    {
        planService.checkNuclearQualityPlanReadAccess(planId, SecurityUtils.getUserId(), getUsername());
        return success(planService.selectWorkflowHistory(planId));
    }

    /** 修改记录按需分页，先校验计划再开启分页，避免详情查询消耗分页上下文。 */
    @PreAuthorize("@supplierBusinessScope.hasPermi('planManagement:nuclearQualityPlan:query') or @supplierBusinessScope.hasWorkflowViewPermission(T(com.liangyu.system.enums.BusinessFormKey).NUCLEAR_QUALITY_PLAN.code())")
    @GetMapping("/{planId}/editRecords")
    public TableDataInfo editRecords(@PathVariable Long planId)
    {
        planService.checkNuclearQualityPlanReadAccess(planId, SecurityUtils.getUserId(), getUsername());
        PageDomain pageDomain = TableSupport.buildPageRequest();
        PageUtils.startPage(SfNuclearQualityPlanOrderBy.resolveEditRecordOrderBy(
                pageDomain.getOrderByColumn(), pageDomain.getIsAsc()));
        return getDataTable(planService.selectEditRecords(planId));
    }

    /** 查看同一计划的正文及附件前后快照，沿用详情查看权限。 */
    @PreAuthorize("@supplierBusinessScope.hasPermi('planManagement:nuclearQualityPlan:query') or @supplierBusinessScope.hasWorkflowViewPermission(T(com.liangyu.system.enums.BusinessFormKey).NUCLEAR_QUALITY_PLAN.code())")
    @GetMapping("/{planId}/editRecords/{recordId}")
    public AjaxResult editRecord(@PathVariable Long planId, @PathVariable Long recordId)
    {
        planService.checkNuclearQualityPlanReadAccess(planId, SecurityUtils.getUserId(), getUsername());
        return success(planService.selectEditRecord(planId, recordId));
    }

    /** 新增质量计划草稿。 */
    @Log(title = "核电质量计划", businessType = BusinessType.INSERT)
    @PreAuthorize("@supplierBusinessScope.hasPermi('planManagement:nuclearQualityPlan:add')")
    @PostMapping
    public AjaxResult add(@Validated @RequestBody SfNuclearQualityPlan plan)
    {
        return success(planService.insertNuclearQualityPlan(plan, getUsername(), SecurityUtils.getUserId()));
    }

    /** 更新当前用户有权编辑的质量计划。 */
    @Log(title = "核电质量计划", businessType = BusinessType.UPDATE)
    @PreAuthorize("@supplierBusinessScope.hasPermi('planManagement:nuclearQualityPlan:edit') or @supplierBusinessScope.hasWorkflowActionPermission(T(com.liangyu.system.enums.BusinessFormKey).NUCLEAR_QUALITY_PLAN.code())")
    @PutMapping
    public AjaxResult edit(@Validated @RequestBody SfNuclearQualityPlan plan)
    {
        // 动态办理权限只补充运行中单据的暂存，不借此开放普通草稿维护权限。
        if (!permissionService.hasPermi(com.liangyu.system.utils.SupplierBusinessScope.permission("planManagement:nuclearQualityPlan:edit"))
                && planService.selectNuclearQualityPlanById(plan.getPlanId(), SecurityUtils.getUserId(), getUsername())
                        .getWorkflowInstanceId() == null)
        {
            throw new ServiceException("当前用户没有草稿编辑权限");
        }
        return toAjax(planService.updateNuclearQualityPlan(plan, getUsername(), SecurityUtils.getUserId()));
    }

    /** 准备未落库的复制草稿，最终新增仍由新增接口完成。 */
    @PreAuthorize("@supplierBusinessScope.hasPermi('planManagement:nuclearQualityPlan:copy') and @supplierBusinessScope.hasPermi('planManagement:nuclearQualityPlan:add')")
    @GetMapping("/{planId}/copy")
    public AjaxResult copy(@PathVariable Long planId)
    {
        return success(planService.copyNuclearQualityPlan(planId, getUsername(), SecurityUtils.getUserId()));
    }

    /** 只读准备升版编辑内容；打开或退出编辑页均不产生新版本。 */
    @PreAuthorize("@supplierBusinessScope.hasPermi('planManagement:nuclearQualityPlan:edit')")
    @GetMapping("/{planId}/upgrade/prepare")
    public AjaxResult prepareUpgrade(@PathVariable Long planId)
    {
        return success(planService.prepareNuclearQualityPlanUpgrade(planId, getUsername(), SecurityUtils.getUserId()));
    }

    /** 保存升版为独立草稿，原版已有流程继续使用原版本。 */
    @Log(title = "核电质量计划升版", businessType = BusinessType.INSERT)
    @PreAuthorize("@supplierBusinessScope.hasPermi('planManagement:nuclearQualityPlan:edit')")
    @PostMapping("/{planId}/upgrade")
    public AjaxResult upgrade(@PathVariable Long planId, @RequestBody SfNuclearQualityPlanUpgradeRequest request)
    {
        return success(planService.upgradeNuclearQualityPlan(planId, request, getUsername(),
                operatorDisplayName(), SecurityUtils.getUserId()));
    }

    /** 历史摘要按需分页，查看沿用原详情权限。 */
    @PreAuthorize("@supplierBusinessScope.hasPermi('planManagement:nuclearQualityPlan:query') or @supplierBusinessScope.hasWorkflowViewPermission(T(com.liangyu.system.enums.BusinessFormKey).NUCLEAR_QUALITY_PLAN.code())")
    @GetMapping("/{planId}/versions")
    public TableDataInfo versions(@PathVariable Long planId)
    {
        planService.checkNuclearQualityPlanReadAccess(planId, SecurityUtils.getUserId(), getUsername());
        return getDataTable(planService.selectVersionHistory(planId, SecurityUtils.getUserId(),
                TableSupport.buildPageRequest()));
    }

    @PreAuthorize("@ss.hasPermi('planManagement:nuclearQualityPlan:manualComplete')")
    @PostMapping("/{planId}/manualComplete/check")
    public AjaxResult checkManualComplete(@PathVariable Long planId,
            @Validated @RequestBody(required = false) SfNuclearQualityPlan plan)
    {
        planService.checkManualComplete(planId, plan, getUsername(), SecurityUtils.getUserId());
        return success();
    }

    @Log(title = "厂内核电质量计划手动完成", businessType = BusinessType.UPDATE)
    @PreAuthorize("@ss.hasPermi('planManagement:nuclearQualityPlan:manualComplete')")
    @PostMapping("/{planId}/manualComplete")
    public AjaxResult manualComplete(@PathVariable Long planId,
            @Validated @RequestBody(required = false) SfNuclearQualityPlan plan)
    {
        return success(planService.manualComplete(planId, plan, getUsername(), operatorDisplayName(),
                SecurityUtils.getUserId()));
    }

    /** 保存本阶段内容并发起或推进流程。 */
    @Log(title = "核电质量计划办理", businessType = BusinessType.UPDATE)
    @PreAuthorize("@supplierBusinessScope.hasWorkflowActionPermission(T(com.liangyu.system.enums.BusinessFormKey).NUCLEAR_QUALITY_PLAN.code()) or @supplierBusinessScope.hasAnyPermi('planManagement:nuclearQualityPlan:add,planManagement:nuclearQualityPlan:edit')")
    @PostMapping("/{planId}/submit")
    public AjaxResult submit(@PathVariable Long planId,
            @Validated @RequestBody(required = false) SfNuclearQualityPlan plan)
    {
        return success(planService.submitNuclearQualityPlan(planId, plan, getUsername(), operatorDisplayName(),
                SecurityUtils.getUserId(), hasDraftSubmitPermission()));
    }

    /** 预览提交后将到达的待办节点和办理人。 */
    @PreAuthorize("@supplierBusinessScope.hasWorkflowActionPermission(T(com.liangyu.system.enums.BusinessFormKey).NUCLEAR_QUALITY_PLAN.code()) or @supplierBusinessScope.hasAnyPermi('planManagement:nuclearQualityPlan:add,planManagement:nuclearQualityPlan:edit')")
    @GetMapping("/{planId}/submitPreview")
    public AjaxResult submitPreview(@PathVariable Long planId)
    {
        return success(planService.previewNuclearQualityPlanSubmit(planId, SecurityUtils.getUserId(),
                hasDraftSubmitPermission(), getUsername()));
    }

    /** 保存必填驳回意见并驳回上一节点。 */
    @Log(title = "核电质量计划驳回", businessType = BusinessType.UPDATE)
    @PreAuthorize("@supplierBusinessScope.hasWorkflowActionPermission(T(com.liangyu.system.enums.BusinessFormKey).NUCLEAR_QUALITY_PLAN.code())")
    @PostMapping("/{planId}/reject")
    public AjaxResult reject(@PathVariable Long planId,
            @Validated @RequestBody(required = false) SfNuclearQualityPlan plan)
    {
        return success(planService.rejectNuclearQualityPlan(planId, plan, getUsername(), SecurityUtils.getUserId()));
    }

    /** 按流程配置回退到指定历史节点。 */
    @Log(title = "核电质量计划回退", businessType = BusinessType.UPDATE)
    @PreAuthorize("@supplierBusinessScope.hasWorkflowActionPermission(T(com.liangyu.system.enums.BusinessFormKey).NUCLEAR_QUALITY_PLAN.code())")
    @PostMapping("/{planId}/rollback")
    public AjaxResult rollback(@PathVariable Long planId,
            @Validated @RequestBody(required = false) SfNuclearQualityPlan plan)
    {
        return success(planService.rollbackNuclearQualityPlan(planId, plan, getUsername(), SecurityUtils.getUserId()));
    }

    /** 撤回到上一已办理节点，仅上一节点实际办理人可执行。 */
    @Log(title = "核电质量计划撤回", businessType = BusinessType.UPDATE)
    @PreAuthorize("@supplierBusinessScope.hasPermi('planManagement:nuclearQualityPlan:query') or @supplierBusinessScope.hasWorkflowViewPermission(T(com.liangyu.system.enums.BusinessFormKey).NUCLEAR_QUALITY_PLAN.code())")
    @PostMapping("/{planId}/withdraw")
    public AjaxResult withdraw(@PathVariable Long planId,
            @Validated @RequestBody(required = false) SfNuclearQualityPlan plan)
    {
        return success(planService.withdrawNuclearQualityPlan(planId, plan, getUsername(), SecurityUtils.getUserId()));
    }

    /** 流程管理员填写原因后终止运行中的质量计划流程。 */
    @Log(title = "核电质量计划终止流程", businessType = BusinessType.UPDATE)
    @PreAuthorize("@supplierBusinessScope.hasWorkflowTerminatePermission(T(com.liangyu.system.enums.BusinessFormKey).NUCLEAR_QUALITY_PLAN.code())")
    @PostMapping("/{planId}/terminate")
    public AjaxResult terminate(@PathVariable Long planId,
            @Validated @RequestBody(required = false) SfNuclearQualityPlan plan)
    {
        return success(planService.terminateNuclearQualityPlan(planId, plan, getUsername(), SecurityUtils.getUserId()));
    }

    /**
     * 使用原导出路径按核电质量计划当前最终可见列导出。
     *
     * @param response HTTP响应
     * @param request 严格JSON当前视图请求
     * @return 参数或文件生成错误；成功时文件已写入响应并返回null
     */
    @Log(title = "核电质量计划", businessType = BusinessType.EXPORT)
    @PreAuthorize("@supplierBusinessScope.hasPermi('planManagement:nuclearQualityPlan:export')")
    @PostMapping("/export")
    public Object export(HttpServletResponse response,
            @RequestBody(required = false) SfNuclearQualityPlanCurrentViewExportRequest request)
    {
        try
        {
            if (request == null)
            {
                throw new ServiceException("导出参数不能为空", HttpStatus.BAD_REQUEST);
            }
            request.assertNoUnknownFields();
            planService.exportCurrentView(response, request, SecurityUtils.getUserId());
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

    /** 导入并校验质量计划明细，不直接保存业务单。 */
    @Log(title = "核电质量计划明细导入", businessType = BusinessType.IMPORT)
    @PreAuthorize("@supplierBusinessScope.hasPermi('planManagement:nuclearQualityPlan:import')")
    @PostMapping("/importRows")
    public AjaxResult importRows(@RequestParam("file") MultipartFile file,
            @RequestParam("templateType") Integer templateType)
    {
        return success(planService.importProcessRows(file, templateType));
    }

    /** 导入广核质量计划模板，不影响中核后续独立导入入口。 */
    @Log(title = "广核质量计划明细导入", businessType = BusinessType.IMPORT)
    @PreAuthorize("@supplierBusinessScope.hasPermi('planManagement:nuclearQualityPlan:import')")
    @PostMapping("/import/cgn")
    public AjaxResult importCgn(@RequestParam("file") MultipartFile file)
    {
        return success(planService.importCgnProcessRows(file));
    }

    /** 导入中核质量计划 Word 模板。 */
    @Log(title = "中核质量计划明细导入", businessType = BusinessType.IMPORT)
    @PreAuthorize("@supplierBusinessScope.hasPermi('planManagement:nuclearQualityPlan:import')")
    @PostMapping("/import/cnnc")
    public AjaxResult importCnnc(@RequestParam("file") MultipartFile file)
    {
        return success(planService.importCnncProcessRows(file));
    }

    /** 逻辑删除未启动流程或已正常完成的质量计划。 */
    @Log(title = "核电质量计划", businessType = BusinessType.DELETE)
    @PreAuthorize("@supplierBusinessScope.hasPermi('planManagement:nuclearQualityPlan:remove')")
    @DeleteMapping("/{planIds}")
    public AjaxResult remove(@PathVariable Long[] planIds)
    {
        return toAjax(planService.deleteNuclearQualityPlanByIds(planIds));
    }

    /** 首节点无办理人提交兜底只认新增/编辑菜单权限。 */
    private boolean hasDraftSubmitPermission()
    {
        return permissionService.hasAnyPermi(
                com.liangyu.system.utils.SupplierBusinessScope.permission(
                "planManagement:nuclearQualityPlan:add,planManagement:nuclearQualityPlan:edit"));
    }

    /** 返回流程封面操作人展示快照，优先使用员工名，缺失时回退工号。 */
    private String operatorDisplayName()
    {
        String nickName = getLoginUser().getUser() == null ? null : getLoginUser().getUser().getNickName();
        return StringUtils.isEmpty(nickName) ? getUsername() : nickName;
    }
}
