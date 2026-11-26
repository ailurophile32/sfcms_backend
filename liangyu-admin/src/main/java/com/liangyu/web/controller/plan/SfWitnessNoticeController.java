package com.liangyu.web.controller.plan;

import com.alibaba.fastjson2.JSONObject;
import com.github.pagehelper.PageHelper;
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
import com.liangyu.common.utils.StringUtils;
import com.liangyu.framework.web.service.PermissionService;
import com.liangyu.system.domain.SfWitnessNotice;
import com.liangyu.system.domain.vo.SfWitnessNoticeCurrentViewExportRequest;
import com.liangyu.system.domain.vo.SfWitnessNoticeCandidatePlan;
import com.liangyu.system.domain.vo.SfWitnessNoticeDocumentRequest;
import com.liangyu.system.domain.vo.SfWitnessNoticeAliasConfigPatch;
import com.liangyu.system.enums.WitnessNoticeTemplateType;
import com.liangyu.system.service.SfWitnessNoticeExportAliasService;
import com.liangyu.system.service.ISfWitnessNoticeService;
import com.liangyu.system.service.SfWitnessNoticeDocumentService;
import com.liangyu.system.service.SfWitnessNoticeGenerationService;
import com.liangyu.system.utils.OptionSearchUtils;
import com.liangyu.system.utils.SfWitnessNoticeOrderBy;
import jakarta.servlet.http.HttpServletResponse;
import java.util.List;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping({"/planManagement/witnessNotice", "/planManagement/supplierWitnessNotice"})
public class SfWitnessNoticeController extends BaseController
{
    @Autowired
    private tools.jackson.databind.ObjectMapper requestObjectMapper;

    @Autowired
    private jakarta.validation.Validator requestValidator;

    /** 首次提交前完成请求绑定和校验元数据初始化；不创建单据，不执行任何业务动作。 */
    @jakarta.annotation.PostConstruct
    public void initializeSubmitBinding()
    {
        requestObjectMapper.readValue("{\"witnessDate\":\"2000-01-01\",\"batchItems\":[{}]}", SfWitnessNotice.class);
        requestValidator.getConstraintsForClass(SfWitnessNotice.class);
    }
    @Autowired
    private ISfWitnessNoticeService witnessNoticeService;

    @Autowired
    private PermissionService permissionService;

    @PreAuthorize("@supplierBusinessScope.hasPermi('planManagement:witnessNotice:query') or @supplierBusinessScope.hasWorkflowViewPermission(T(com.liangyu.system.enums.BusinessFormKey).WITNESS_NOTICE.code())")
    @PostMapping("/{noticeId}/project-manager-invitations")
    public AjaxResult inviteProjectManager(@PathVariable Long noticeId, @RequestBody JSONObject body)
    {
        return success(witnessNoticeService.operateProjectManagerInvitation(noticeId, body, "invite", getUsername(), SecurityUtils.getUserId()));
    }

    @PreAuthorize("@supplierBusinessScope.hasPermi('planManagement:witnessNotice:query') or @supplierBusinessScope.hasWorkflowViewPermission(T(com.liangyu.system.enums.BusinessFormKey).WITNESS_NOTICE.code())")
    @PostMapping("/{noticeId}/project-manager-invitations/withdraw")
    public AjaxResult withdrawProjectManagerInvitation(@PathVariable Long noticeId, @RequestBody JSONObject body)
    {
        return success(witnessNoticeService.operateProjectManagerInvitation(noticeId, body, "withdraw", getUsername(), SecurityUtils.getUserId()));
    }

    @PreAuthorize("@supplierBusinessScope.hasPermi('planManagement:witnessNotice:query') or @supplierBusinessScope.hasWorkflowViewPermission(T(com.liangyu.system.enums.BusinessFormKey).WITNESS_NOTICE.code())")
    @PostMapping("/{noticeId}/project-manager-supplement/submit")
    public AjaxResult submitProjectManagerSupplement(@PathVariable Long noticeId, @RequestBody JSONObject body)
    {
        return success(witnessNoticeService.operateProjectManagerInvitation(noticeId, body, "submit", getUsername(), SecurityUtils.getUserId()));
    }

    @PreAuthorize("@supplierBusinessScope.hasPermi('planManagement:witnessNotice:query') or @supplierBusinessScope.hasWorkflowViewPermission(T(com.liangyu.system.enums.BusinessFormKey).WITNESS_NOTICE.code())")
    @PostMapping("/{noticeId}/project-manager-supplement/attachments/upload")
    public AjaxResult uploadProjectManagerSupplement(@PathVariable Long noticeId,
            org.springframework.web.multipart.MultipartFile file)
    {
        JSONObject uploaded = witnessNoticeService.uploadProjectManagerSupplement(noticeId, SecurityUtils.getUserId(), getUsername(), file);
        AjaxResult result = AjaxResult.success();
        result.putAll(uploaded);
        return result;
    }

    @PreAuthorize("@supplierBusinessScope.hasPermi('planManagement:witnessNotice:query') or @supplierBusinessScope.hasWorkflowViewPermission(T(com.liangyu.system.enums.BusinessFormKey).WITNESS_NOTICE.code())")
    @PutMapping("/{noticeId}/project-manager-supplement")
    public AjaxResult saveProjectManagerSupplement(@PathVariable Long noticeId, @RequestBody JSONObject body)
    {
        return success(witnessNoticeService.saveProjectManagerSupplement(noticeId, body, getUsername(), SecurityUtils.getUserId()));
    }

    @PreAuthorize("@supplierBusinessScope.hasPermi('planManagement:witnessNotice:query') or @supplierBusinessScope.hasWorkflowViewPermission(T(com.liangyu.system.enums.BusinessFormKey).WITNESS_NOTICE.code())")
    @PostMapping("/{noticeId}/project-manager-supplement/attachments")
    public AjaxResult addProjectManagerSupplementAttachment(@PathVariable Long noticeId, @RequestBody JSONObject body)
    {
        return success(witnessNoticeService.addProjectManagerSupplementAttachment(noticeId, body, getUsername(), SecurityUtils.getUserId()));
    }

    @PreAuthorize("@supplierBusinessScope.hasPermi('planManagement:witnessNotice:query') or @supplierBusinessScope.hasWorkflowViewPermission(T(com.liangyu.system.enums.BusinessFormKey).WITNESS_NOTICE.code())")
    @PostMapping("/{noticeId}/project-manager-supplement/attachments/remove")
    public AjaxResult removeProjectManagerSupplementAttachment(@PathVariable Long noticeId, @RequestBody JSONObject body)
    {
        return success(witnessNoticeService.removeProjectManagerSupplementAttachment(noticeId, body, getUsername(), SecurityUtils.getUserId()));
    }

    @Autowired
    private SfWitnessNoticeDocumentService witnessNoticeDocumentService;

    @Autowired
    private SfWitnessNoticeGenerationService witnessNoticeGenerationService;

    @Autowired
    private SfWitnessNoticeExportAliasService witnessNoticeExportAliasService;

    /** 模板识别沿用文档草稿权限与字段白名单，只读返回本次可选模板。 */
    @PreAuthorize("@supplierBusinessScope.hasPermi('planManagement:witnessNotice:print')")
    @PostMapping("/generate-document/prepare")
    public AjaxResult prepareGenerateDocument(@RequestBody(required = false) SfWitnessNotice notice)
    {
        if (notice == null) throw new ServiceException("通知单生成内容不能为空", HttpStatus.BAD_REQUEST);
        SfWitnessNotice prepared = witnessNoticeService.prepareDocumentNotice(
                notice, getUsername(), SecurityUtils.getUserId(), hasDraftMenuPermission());
        JSONObject result = witnessNoticeGenerationService.prepare(prepared);
        result.put("aliasConfigurations", witnessNoticeExportAliasService.configurations());
        return success(result);
    }

    /** 仅此弹窗提供维护入口，厂内及供方统一复用原打印权限，不增加复杂权限层级。 */
    @PreAuthorize("@supplierBusinessScope.hasPermi('planManagement:witnessNotice:print')")
    @Log(title = "通知单全局导出别名", businessType = BusinessType.UPDATE)
    @PatchMapping("/generate-document/alias-config/{templateType}")
    public AjaxResult saveDocumentAliases(@PathVariable int templateType,
            @RequestBody(required = false) SfWitnessNoticeAliasConfigPatch patch)
    {
        return success(witnessNoticeExportAliasService.save(templateType, patch, SecurityUtils.getUserId()));
    }

    /** 下载只读服务端的全局别名；旧 documentAliases 参数不再覆盖全局配置。 */
    @PreAuthorize("@supplierBusinessScope.hasPermi('planManagement:witnessNotice:print')")
    @PostMapping("/generate-document")
    public void generateDocument(@RequestBody(required = false) SfWitnessNoticeDocumentRequest notice,
            @RequestParam(value = "templateType", required = false) Integer templateType, HttpServletResponse response)
    {
        if (notice == null) throw new ServiceException("通知单生成内容不能为空", HttpStatus.BAD_REQUEST);
        SfWitnessNotice prepared = witnessNoticeService.prepareDocumentNotice(
                notice, getUsername(), SecurityUtils.getUserId(), hasDraftMenuPermission());
        Integer selected = templateType == null
                ? witnessNoticeGenerationService.prepare(prepared).getInteger("detectedTemplateType") : templateType;
        if (selected == null) throw new ServiceException("无法识别通知单模板类型，请手动选择模板");
        var config = witnessNoticeExportAliasService.configuration(WitnessNoticeTemplateType.fromCode(selected),
                notice.getExpectedAliasVersion());
        witnessNoticeGenerationService.generate(prepared, selected, config.aliases(), response);
    }

    @PreAuthorize("@supplierBusinessScope.hasPermi('planManagement:witnessNotice:query') or @supplierBusinessScope.hasWorkflowViewPermission(T(com.liangyu.system.enums.BusinessFormKey).WITNESS_NOTICE.code())")
    @GetMapping("/meta")
    public AjaxResult meta(@RequestParam(defaultValue = "false") boolean includeWorkflow)
    {
        return success(witnessNoticeService.selectWitnessNoticeMeta(includeWorkflow, SecurityUtils.getUserId()));
    }

    @PreAuthorize("@supplierBusinessScope.hasPermi('planManagement:witnessNotice:query') or @supplierBusinessScope.hasWorkflowViewPermission(T(com.liangyu.system.enums.BusinessFormKey).WITNESS_NOTICE.code())")
    @GetMapping("/list")
    public TableDataInfo list(SfWitnessNotice notice)
    {
        startWitnessNoticeListPage();
        List<SfWitnessNotice> list = witnessNoticeService.selectWitnessNoticeList(notice);
        return getDataTable(list);
    }

    @PreAuthorize("@supplierBusinessScope.hasPermi('planManagement:witnessNotice:add')")
    @GetMapping("/candidate-plans")
    public TableDataInfo candidatePlans(SfWitnessNoticeCandidatePlan plan,
            @RequestParam(defaultValue = "1") Integer pageNum,
            @RequestParam(defaultValue = "20") Integer pageSize)
    {
        boolean unpaged = Integer.valueOf(-1).equals(pageNum) || Integer.valueOf(-1).equals(pageSize);
        if (!unpaged)
        {
            int safePageNum = pageNum == null ? 1 : Math.max(pageNum, 1);
            int safePageSize = OptionSearchUtils.normalizePageSize(pageSize);
            PageHelper.startPage(safePageNum, safePageSize).setReasonable(true);
        }
        return getDataTable(witnessNoticeService.selectCandidateWitnessPlanList(plan));
    }

    /** 日志关联查看可关闭批次展开，仍沿用同一详情鉴权入口。 */
    @PreAuthorize("@supplierBusinessScope.hasPermi('planManagement:witnessNotice:query') or @supplierBusinessScope.hasWorkflowViewPermission(T(com.liangyu.system.enums.BusinessFormKey).WITNESS_NOTICE.code())")
    @GetMapping("/{noticeId}")
    public AjaxResult getInfo(@PathVariable Long noticeId,
            @RequestParam(defaultValue = "true") boolean expandBatch)
    {
        return success(witnessNoticeService.selectWitnessNoticeById(noticeId, SecurityUtils.getUserId(), expandBatch));
    }

    @PreAuthorize("@supplierBusinessScope.hasPermi('planManagement:witnessNotice:query') or @supplierBusinessScope.hasWorkflowViewPermission(T(com.liangyu.system.enums.BusinessFormKey).WITNESS_NOTICE.code())")
    @GetMapping("/{noticeId}/workflowHistory")
    public AjaxResult workflowHistory(@PathVariable Long noticeId)
    {
        return success(witnessNoticeService.selectWorkflowHistory(noticeId));
    }

    @Log(title = "见证通知", businessType = BusinessType.INSERT)
    @PreAuthorize("@supplierBusinessScope.hasPermi('planManagement:witnessNotice:add')")
    @PostMapping("/from-internal-plan/{planId}")
    public AjaxResult createFromInternalPlan(@PathVariable Long planId)
    {
        return success(witnessNoticeService.createFromInternalPlan(planId, getUsername(), SecurityUtils.getUserId()));
    }

    /** 保留历史通知快照，并从厂内计划当前值新建一张通知单。 */
    @Log(title = "厂内见证计划再开通知单", businessType = BusinessType.INSERT)
    @PreAuthorize("@supplierBusinessScope.hasPermi('planManagement:witnessNotice:add')")
    @PostMapping("/from-internal-plan/{planId}/reopen")
    public AjaxResult reopenFromInternalPlan(@PathVariable Long planId)
    {
        return success(witnessNoticeService.reopenFromInternalPlan(planId, getUsername(), SecurityUtils.getUserId()));
    }

    /** 厂内计划待发通知单节点办理入口；具体实例、节点和办理人由服务层再次校验。 */
    @Log(title = "厂内见证计划发通知单", businessType = BusinessType.INSERT)
    @PreAuthorize("@supplierBusinessScope.hasPermi('planManagement:witnessNotice:add')")
    @PostMapping("/from-internal-plan/{planId}/workflow-task")
    public AjaxResult createFromInternalPlanWorkflowTask(@PathVariable Long planId,
            @RequestBody(required = false) SfWitnessNotice notice)
    {
        return success(witnessNoticeService.createFromInternalPlanWorkflowTask(planId, notice, getUsername(),
                SecurityUtils.getUserId()));
    }

    /** 只读预填；来源当前任务权限由服务层按具体计划校验。 */
    @PreAuthorize("@supplierBusinessScope.hasPermi('planManagement:witnessNotice:add')")
    @GetMapping("/from-internal-plan/{planId}/workflow-task/prepare")
    public AjaxResult prepareFromInternalPlanWorkflowTask(@PathVariable Long planId)
    {
        JSONObject prepared = witnessNoticeService.prepareFromInternalPlanWorkflowTask(planId, getUsername(), SecurityUtils.getUserId());
        SfWitnessNotice notice = (SfWitnessNotice) prepared.get("notice");
        String nickName = getLoginUser().getUser() == null ? null : getLoginUser().getUser().getNickName();
        notice.setCreateByName(StringUtils.defaultIfEmpty(nickName, getUsername()));
        return success(prepared);
    }

    /** 未落库通知的提交预览，不能为预览生成草稿或实例。 */
    @PreAuthorize("@supplierBusinessScope.hasPermi('planManagement:witnessNotice:add')")
    @GetMapping("/from-internal-plan/{planId}/workflow-task/submitPreview")
    public AjaxResult previewInternalPlanWorkflowTaskSubmit(@PathVariable Long planId)
    {
        return success(witnessNoticeService.previewInternalPlanWorkflowTaskSubmit(planId, SecurityUtils.getUserId()));
    }

    /** 直接提交在同一事务内创建通知、启动通知流程并办结来源办理任务。 */
    @Log(title = "厂内计划创建并提交见证通知", businessType = BusinessType.INSERT)
    @PreAuthorize("@supplierBusinessScope.hasPermi('planManagement:witnessNotice:add')")
    @PostMapping("/from-internal-plan/{planId}/workflow-task/submit")
    public AjaxResult submitFromInternalPlanWorkflowTask(@PathVariable Long planId,
            @Validated @RequestBody SfWitnessNotice notice)
    {
        return success(witnessNoticeService.submitFromInternalPlanWorkflowTask(planId, notice, getUsername(), SecurityUtils.getUserId()));
    }

    /** 重发准备不占用单号，也不修改原通知。 */
    @PreAuthorize("@supplierBusinessScope.hasAnyPermi('planManagement:witnessNotice:add,planManagement:supplierWitnessPlan:notice')")
    @GetMapping("/{noticeId}/reissue-prepare")
    public AjaxResult prepareReissue(@PathVariable Long noticeId)
    {
        return success(witnessNoticeService.prepareReissue(noticeId, SecurityUtils.getUserId(), hasDraftSubmitPermission()));
    }

    /** 重发首次提交预览，不占号、不生成通知或流程实例。 */
    @PreAuthorize("@supplierBusinessScope.hasAnyPermi('planManagement:witnessNotice:add,planManagement:supplierWitnessPlan:notice')")
    @GetMapping("/{noticeId}/reissue/submitPreview")
    public AjaxResult previewReissueSubmit(@PathVariable Long noticeId)
    {
        return success(witnessNoticeService.previewReissueSubmit(noticeId, SecurityUtils.getUserId(), hasDraftSubmitPermission()));
    }

    /** 同一事务内生成重发通知并首次提交；仅有供方通知权限时仍按首节点办理人校验。 */
    @Log(title = "不合格见证通知重发并提交", businessType = BusinessType.INSERT)
    @PreAuthorize("@supplierBusinessScope.hasAnyPermi('planManagement:witnessNotice:add,planManagement:supplierWitnessPlan:notice')")
    @PostMapping("/{noticeId}/reissue/submit")
    public AjaxResult reissueAndSubmit(@PathVariable Long noticeId, @Validated @RequestBody SfWitnessNotice notice)
    {
        return success(witnessNoticeService.reissueAndSubmit(noticeId, notice, getUsername(), SecurityUtils.getUserId(),
                hasDraftSubmitPermission()));
    }

    /** 原通知和新通知在同一事务内建立版本关系。 */
    @Log(title = "不合格见证通知重发", businessType = BusinessType.INSERT)
    @PreAuthorize("@supplierBusinessScope.hasAnyPermi('planManagement:witnessNotice:add,planManagement:supplierWitnessPlan:notice')")
    @PostMapping("/{noticeId}/reissue")
    public AjaxResult reissue(@PathVariable Long noticeId, @Validated @RequestBody SfWitnessNotice notice)
    {
        return success(witnessNoticeService.reissue(noticeId, notice, getUsername(), SecurityUtils.getUserId()));
    }

    @PreAuthorize("@supplierBusinessScope.hasPermi('planManagement:witnessNotice:query') or @supplierBusinessScope.hasWorkflowViewPermission(T(com.liangyu.system.enums.BusinessFormKey).WITNESS_NOTICE.code())")
    @GetMapping("/{noticeId}/versions")
    public AjaxResult versions(@PathVariable Long noticeId)
    {
        return success(witnessNoticeService.selectVersions(noticeId));
    }

    @Log(title = "供方见证通知", businessType = BusinessType.INSERT)
    @PreAuthorize("@supplierBusinessScope.hasAnyPermi('planManagement:witnessNotice:add,planManagement:supplierWitnessPlan:notice')")
    @PostMapping("/from-supplier-plan/{planId}")
    public AjaxResult createFromSupplierPlan(@PathVariable Long planId)
    {
        return success(witnessNoticeService.createFromSupplierPlan(planId, getUsername(), SecurityUtils.getUserId()));
    }

    @Log(title = "见证通知", businessType = BusinessType.UPDATE)
    @PreAuthorize("@supplierBusinessScope.hasWorkflowActionPermission(T(com.liangyu.system.enums.BusinessFormKey).WITNESS_NOTICE.code()) or @supplierBusinessScope.hasPermi('planManagement:witnessNotice:edit')")
    @PutMapping("/{noticeId}")
    public AjaxResult edit(@PathVariable Long noticeId, @Validated @RequestBody SfWitnessNotice notice)
    {
        notice.setNoticeId(noticeId);
        return toAjax(witnessNoticeService.updateWitnessNotice(notice, getUsername(), SecurityUtils.getUserId(),
                hasDraftMenuPermission()));
    }

    /** 查询会生成待保存的本地报告副本，因此采用POST且校验当前执行办理人。 */
    @Log(title = "见证通知关联计量报告", businessType = BusinessType.INSERT)
    @PreAuthorize("@supplierBusinessScope.hasWorkflowActionPermission(T(com.liangyu.system.enums.BusinessFormKey).WITNESS_NOTICE.code())")
    @PostMapping("/{noticeId}/metering-report")
    public AjaxResult meteringReport(@PathVariable Long noticeId, @RequestParam String gaugeNo)
    {
        return success(witnessNoticeService.queryMeteringReport(noticeId, SecurityUtils.getUserId(), getUsername(), gaugeNo));
    }

    /** 上传仅限当前执行节点办理人；业务归属和文件回执由服务层校验。 */
    @Log(title = "见证通知现场资料", businessType = BusinessType.INSERT)
    @PreAuthorize("@supplierBusinessScope.hasWorkflowActionPermission(T(com.liangyu.system.enums.BusinessFormKey).WITNESS_NOTICE.code())")
    @PostMapping("/{noticeId}/site-materials")
    public AjaxResult uploadSiteMaterial(@PathVariable Long noticeId,
            @RequestParam("file") org.springframework.web.multipart.MultipartFile file)
    {
        AjaxResult result = success();
        result.putAll(witnessNoticeService.uploadSiteMaterial(noticeId, SecurityUtils.getUserId(), getUsername(), file));
        return result;
    }

    @Log(title = "见证通知复制", businessType = BusinessType.INSERT)
    @PreAuthorize("@supplierBusinessScope.hasPermi('planManagement:witnessNotice:copy')")
    @PostMapping("/{noticeId}/copy")
    public AjaxResult copy(@PathVariable Long noticeId)
    {
        return success(witnessNoticeService.copyWitnessNotice(noticeId, getUsername(), SecurityUtils.getUserId()));
    }

    @Log(title = "见证通知关联厂内计划", businessType = BusinessType.UPDATE)
    @PreAuthorize("@supplierBusinessScope.hasAnyPermi('planManagement:witnessNotice:add,planManagement:witnessNotice:copy,planManagement:witnessNotice:edit')")
    @PostMapping("/{noticeId}/internal-plan/{planId}")
    public AjaxResult linkInternalPlan(@PathVariable Long noticeId, @PathVariable Long planId)
    {
        return success(witnessNoticeService.linkInternalWitnessPlan(noticeId, planId, getUsername(),
                SecurityUtils.getUserId(), hasDraftMenuPermission()));
    }

    @Log(title = "见证通知办理", businessType = BusinessType.UPDATE)
    @PreAuthorize("@supplierBusinessScope.hasWorkflowActionPermission(T(com.liangyu.system.enums.BusinessFormKey).WITNESS_NOTICE.code()) or @supplierBusinessScope.hasAnyPermi('planManagement:witnessNotice:add,planManagement:witnessNotice:edit')")
    @PostMapping("/{noticeId}/submit")
    public AjaxResult submit(@PathVariable Long noticeId,
            @Validated @RequestBody(required = false) SfWitnessNotice notice)
    {
        return success(witnessNoticeService.submitWitnessNotice(noticeId, notice, getUsername(),
                SecurityUtils.getUserId(), hasDraftSubmitPermission()));
    }

    /** 预览提交后将到达的待办节点和办理人。 */
    @PreAuthorize("@supplierBusinessScope.hasWorkflowActionPermission(T(com.liangyu.system.enums.BusinessFormKey).WITNESS_NOTICE.code()) or @supplierBusinessScope.hasAnyPermi('planManagement:witnessNotice:add,planManagement:witnessNotice:edit')")
    @GetMapping("/{noticeId}/submitPreview")
    public AjaxResult submitPreview(@PathVariable Long noticeId)
    {
        return success(witnessNoticeService.previewWitnessNoticeSubmit(noticeId, SecurityUtils.getUserId(),
                hasDraftSubmitPermission()));
    }

    /** 使用当前表单结论预览，避免尚未暂存的不合格条目进入审核关闭预览。 */
    @PreAuthorize("@supplierBusinessScope.hasWorkflowActionPermission(T(com.liangyu.system.enums.BusinessFormKey).WITNESS_NOTICE.code()) or @supplierBusinessScope.hasAnyPermi('planManagement:witnessNotice:add,planManagement:witnessNotice:edit')")
    @PostMapping("/{noticeId}/submitPreview")
    public AjaxResult submitPreview(@PathVariable Long noticeId, @RequestBody SfWitnessNotice notice)
    {
        return success(witnessNoticeService.previewWitnessNoticeSubmit(noticeId, notice, SecurityUtils.getUserId(),
                hasDraftSubmitPermission()));
    }

    /** 保存驳回意见，并按实例快照驳回上一节点。 */
    @Log(title = "见证通知驳回", businessType = BusinessType.UPDATE)
    @PreAuthorize("@supplierBusinessScope.hasWorkflowActionPermission(T(com.liangyu.system.enums.BusinessFormKey).WITNESS_NOTICE.code())")
    @PostMapping("/{noticeId}/reject")
    public AjaxResult reject(@PathVariable Long noticeId,
            @Validated @RequestBody(required = false) SfWitnessNotice notice)
    {
        return success(witnessNoticeService.rejectWitnessNotice(noticeId, notice, getUsername(), SecurityUtils.getUserId()));
    }

    /** 按流程配置回退到指定历史节点。 */
    @Log(title = "见证通知回退", businessType = BusinessType.UPDATE)
    @PreAuthorize("@supplierBusinessScope.hasWorkflowActionPermission(T(com.liangyu.system.enums.BusinessFormKey).WITNESS_NOTICE.code())")
    @PostMapping("/{noticeId}/rollback")
    public AjaxResult rollback(@PathVariable Long noticeId,
            @Validated @RequestBody(required = false) SfWitnessNotice notice)
    {
        return success(witnessNoticeService.rollbackWitnessNotice(noticeId, notice, getUsername(), SecurityUtils.getUserId()));
    }

    /** 撤回到上一已办理节点，仅上一节点实际办理人可执行。 */
    @Log(title = "见证通知撤回", businessType = BusinessType.UPDATE)
    @PreAuthorize("@supplierBusinessScope.hasPermi('planManagement:witnessNotice:query') or @supplierBusinessScope.hasWorkflowViewPermission(T(com.liangyu.system.enums.BusinessFormKey).WITNESS_NOTICE.code())")
    @PostMapping("/{noticeId}/withdraw")
    public AjaxResult withdraw(@PathVariable Long noticeId,
            @Validated @RequestBody(required = false) SfWitnessNotice notice)
    {
        return success(witnessNoticeService.withdrawWitnessNotice(noticeId, notice, getUsername(), SecurityUtils.getUserId()));
    }

    @Log(title = "见证通知终止", businessType = BusinessType.UPDATE)
    @PreAuthorize("@supplierBusinessScope.hasWorkflowTerminatePermission(T(com.liangyu.system.enums.BusinessFormKey).WITNESS_NOTICE.code())")
    @PostMapping("/{noticeId}/terminate")
    public AjaxResult terminate(@PathVariable Long noticeId,
            @Validated @RequestBody(required = false) SfWitnessNotice notice)
    {
        return success(witnessNoticeService.terminateWitnessNotice(noticeId, notice, getUsername(), SecurityUtils.getUserId()));
    }

    @PreAuthorize("@supplierBusinessScope.hasPermi('planManagement:witnessNotice:print')")
    @GetMapping("/{noticeId}/print")
    public AjaxResult print(@PathVariable Long noticeId)
    {
        return success(witnessNoticeService.selectWitnessNoticeById(noticeId, SecurityUtils.getUserId()));
    }

    /** 使用固定模板导出已完成的见证通知单，并在原签名区嵌入参加人个人签名。 */
    @Log(title = "见证通知单导出", businessType = BusinessType.EXPORT)
    @PreAuthorize("@supplierBusinessScope.hasPermi('planManagement:witnessNotice:print')")
    @GetMapping("/{noticeId}/export-document")
    public void exportDocument(@PathVariable Long noticeId, HttpServletResponse response)
    {
        witnessNoticeService.selectWitnessNoticeById(noticeId, SecurityUtils.getUserId(), false);
        witnessNoticeDocumentService.exportDocument(noticeId, response);
    }

    /**
     * 使用原导出路径按见证通知当前最终可见列导出。
     *
     * @param response HTTP响应
     * @param request 严格JSON当前视图请求
     * @return 参数或文件生成错误；成功时文件已写入响应并返回null
     */
    @Log(title = "见证通知", businessType = BusinessType.EXPORT)
    @PreAuthorize("@supplierBusinessScope.hasPermi('planManagement:witnessNotice:export')")
    @PostMapping("/export")
    public Object export(HttpServletResponse response,
            @RequestBody(required = false) SfWitnessNoticeCurrentViewExportRequest request)
    {
        try
        {
            if (request == null)
            {
                throw new ServiceException("导出参数不能为空", HttpStatus.BAD_REQUEST);
            }
            request.assertNoUnknownFields();
            witnessNoticeService.exportCurrentView(response, request);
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

    @Log(title = "见证通知", businessType = BusinessType.DELETE)
    @PreAuthorize("@supplierBusinessScope.hasPermi('planManagement:witnessNotice:remove')")
    @DeleteMapping("/{noticeIds}")
    public AjaxResult remove(@PathVariable Long[] noticeIds)
    {
        return toAjax(witnessNoticeService.deleteWitnessNoticeByIds(noticeIds, getUsername(), SecurityUtils.getUserId()));
    }

    @PreAuthorize("@supplierBusinessScope.hasAnyPermi('planManagement:witnessNotice:add,planManagement:witnessNotice:edit')")
    @PostMapping("/{noticeId}/supplier-plan/{planId}")
    public AjaxResult linkSupplierPlan(@PathVariable Long noticeId, @PathVariable Long planId)
    {
        return success(witnessNoticeService.linkSupplierWitnessPlan(noticeId, planId, getUsername(), SecurityUtils.getUserId()));
    }

    /** 任一厂内批次成员都可只读展开完整表单；非批次返回空供旧单张入口继续处理。 */
    @PreAuthorize("@supplierBusinessScope.hasAnyPermi('planManagement:witnessNotice:add,planManagement:internalWitnessPlan:notice')")
    @GetMapping("/from-internal-plan/{planId}/batch-prepare")
    public AjaxResult prepareBatch(@PathVariable Long planId,
            @org.springframework.web.bind.annotation.RequestParam(defaultValue = "false") boolean reopen)
    {
        return success(witnessNoticeService.prepareBatchNotices(planId, getUsername(), SecurityUtils.getUserId(), reopen));
    }

    /** 转办整批仍由每张实例验证当前待办和目标用户。 */
    @Log(title = "见证通知整批转办", businessType = BusinessType.UPDATE)
    @PreAuthorize("@supplierBusinessScope.hasWorkflowActionPermission(T(com.liangyu.system.enums.BusinessFormKey).WITNESS_NOTICE.code())")
    @PostMapping("/{noticeId}/batch/transfer")
    public AjaxResult transferBatch(@PathVariable Long noticeId, @RequestBody SfWitnessNotice notice)
    {
        return success(witnessNoticeService.operateBatchNotices(noticeId, notice, "transfer", getUsername(), SecurityUtils.getUserId(), false));
    }

    /** 沟通只记录留言，不完成待办，接收人在各实例中分别验证。 */
    @Log(title = "见证通知整批沟通", businessType = BusinessType.UPDATE)
    @PreAuthorize("@supplierBusinessScope.hasPermi('planManagement:witnessNotice:query') or @supplierBusinessScope.hasWorkflowViewPermission(T(com.liangyu.system.enums.BusinessFormKey).WITNESS_NOTICE.code())")
    @PostMapping("/{noticeId}/batch/communicate")
    public AjaxResult communicateBatch(@PathVariable Long noticeId, @RequestBody SfWitnessNotice notice)
    {
        return success(witnessNoticeService.operateBatchNotices(noticeId, notice, "communicate", getUsername(), SecurityUtils.getUserId(), false));
    }

    private void startWitnessNoticeListPage()
    {
        PageDomain pageDomain = TableSupport.buildPageRequest();
        String orderBy = SfWitnessNoticeOrderBy.resolveListOrderBy(pageDomain.getOrderByColumn(), pageDomain.getIsAsc());
        PageUtils.startPage(orderBy);
    }

    private boolean hasDraftMenuPermission()
    {
        return permissionService.hasAnyPermi(
                com.liangyu.system.utils.SupplierBusinessScope.permission(
                "planManagement:witnessNotice:add,planManagement:witnessNotice:copy,"
                        + "planManagement:witnessNotice:edit"));
    }

    /** 首节点无办理人提交兜底只认新增/编辑菜单权限，复制权限不能替代提交权限。 */
    private boolean hasDraftSubmitPermission()
    {
        return permissionService.hasAnyPermi(com.liangyu.system.utils.SupplierBusinessScope.permission("planManagement:witnessNotice:add,planManagement:witnessNotice:edit"));
    }
}
