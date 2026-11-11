package com.liangyu.web.controller.plan;

import com.liangyu.common.exception.ServiceException;
import com.liangyu.common.constant.HttpStatus;
import com.liangyu.system.domain.vo.SfQualityMonitorReleaseCurrentViewExportRequest;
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
import com.liangyu.system.domain.SfQualityMonitorRelease;
import com.liangyu.system.domain.vo.SfQualityMonitorReleaseExportVo;
import com.liangyu.system.service.ISfQualityMonitorReleaseService;
import com.liangyu.system.service.SfQualityMonitorReleaseDocumentService;
import com.liangyu.system.utils.SfQualityMonitorReleaseOrderBy;
import jakarta.servlet.http.HttpServletResponse;
import java.util.List;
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

/** 质量监装放行业务接口，流程流转统一委托通用工作流服务。 */
@RestController
@RequestMapping("/planManagement/qualityMonitorRelease")
public class SfQualityMonitorReleaseController extends BaseController
{
    @Autowired
    private SfQualityMonitorReleaseDocumentService documentService;

    /** 单张固定 Word 导出，同时校验导出权限和原详情查看权限。 */
    @PreAuthorize("@ss.hasPermi('planManagement:qualityMonitorRelease:export') and (@ss.hasPermi('planManagement:qualityMonitorRelease:query') or @workflowDynamicPermissionService.hasWorkflowViewPermission(T(com.liangyu.system.enums.BusinessFormKey).QUALITY_RELEASE.code()))")
    @Log(title = "设备监装放行单", businessType = BusinessType.EXPORT)
    @GetMapping("/{releaseId}/export-document")
    public void exportDocument(@PathVariable Long releaseId, HttpServletResponse response)
    {
        documentService.exportDocument(releaseId, getUserId(), response);
    }

    /** 复用放行填报权限读取必要的台账字段，无需另行授予台账菜单权限。 */
    @PreAuthorize("@ss.hasAnyPermi('planManagement:qualityMonitorRelease:add,planManagement:qualityMonitorRelease:edit') or @workflowDynamicPermissionService.hasWorkflowActionPermission(T(com.liangyu.system.enums.BusinessFormKey).QUALITY_RELEASE.code())")
    @GetMapping("/agreement")
    public AjaxResult agreementFields(@RequestParam String jobNo)
    {
        return success(releaseService.selectAgreementFields(jobNo));
    }

    /** 首节点上传只保存已校验的原件与识别结果，不办理流程。 */
    @PreAuthorize("@ss.hasAnyPermi('planManagement:qualityMonitorRelease:add,planManagement:qualityMonitorRelease:edit') or @workflowDynamicPermissionService.hasWorkflowActionPermission(T(com.liangyu.system.enums.BusinessFormKey).QUALITY_RELEASE.code())")
    @PostMapping("/packingList/parse")
    public AjaxResult parsePackingList(@RequestParam("file") MultipartFile file)
    {
        return success(releaseService.parsePackingList(file));
    }

    /** 业务服务独立校验当前节点和真实办理人。 */
    @Log(title = "质量放行装箱明细解析", businessType = BusinessType.UPDATE)
    @PreAuthorize("@ss.hasPermi('planManagement:qualityMonitorRelease:query') or @workflowDynamicPermissionService.hasWorkflowViewPermission(T(com.liangyu.system.enums.BusinessFormKey).QUALITY_RELEASE.code())")
    @PostMapping("/{releaseId}/packingList/initialize")
    public AjaxResult initializePackingList(@PathVariable Long releaseId)
    {
        return success(releaseService.initializePackingList(releaseId, getUsername(), SecurityUtils.getUserId()));
    }

    /** 导出范围来自已保存的行关联，不能用请求体指定资源路径。 */
    @Log(title = "质量放行装箱明细照片", businessType = BusinessType.EXPORT)
    @PreAuthorize("@ss.hasPermi('planManagement:qualityMonitorRelease:query') or @workflowDynamicPermissionService.hasWorkflowViewPermission(T(com.liangyu.system.enums.BusinessFormKey).QUALITY_RELEASE.code())")
    @PostMapping("/{releaseId}/packingRows/{rowId}/photos/export")
    public Object exportPackingRowPhotos(@PathVariable Long releaseId, @PathVariable String rowId,
            @RequestBody(required = false) com.alibaba.fastjson2.JSONObject body, HttpServletResponse response)
    {
        try
        {
            if (body == null) throw new ServiceException("导出参数不能为空");
            com.alibaba.fastjson2.JSONArray selected = body.getJSONArray("uids");
            releaseService.exportPackingRowPhotos(releaseId, rowId,
                    selected == null ? null : selected.toJavaList(String.class), response);
            return null;
        }
        catch (ServiceException exception)
        {
            if (response.isCommitted()) throw exception;
            response.reset();
            response.setStatus(HttpStatus.ERROR);
            return AjaxResult.error(exception.getMessage());
        }
    }

    /** 当前办理人可上传尚未暂存的新行；资源归属和节点权限由服务端复验。 */
    @PreAuthorize("@ss.hasPermi('planManagement:qualityMonitorRelease:query') or @workflowDynamicPermissionService.hasWorkflowViewPermission(T(com.liangyu.system.enums.BusinessFormKey).QUALITY_RELEASE.code())")
    @PostMapping("/{releaseId}/packingRows/{rowId}/photos/upload")
    public AjaxResult uploadPackingPhoto(@PathVariable Long releaseId, @PathVariable String rowId,
            @RequestParam("file") MultipartFile file, @RequestParam(defaultValue = "") String partDrawingNo,
            @RequestParam(defaultValue = "") String description, @RequestParam int sequence,
            @RequestParam(defaultValue = "") String rowSequence)
    {
        return success(releaseService.uploadPackingPhoto(releaseId, rowId, rowSequence, partDrawingNo, description,
                sequence, file, SecurityUtils.getUserId()));
    }

    /** 全部图片按已保存明细生成文件夹，仅授予业务查看权限。 */
    @Log(title = "质量放行全部图片", businessType = BusinessType.EXPORT)
    @PreAuthorize("@ss.hasPermi('planManagement:qualityMonitorRelease:query') or @workflowDynamicPermissionService.hasWorkflowViewPermission(T(com.liangyu.system.enums.BusinessFormKey).QUALITY_RELEASE.code())")
    @PostMapping("/{releaseId}/packingPhotos/export")
    public Object exportPackingPhotos(@PathVariable Long releaseId, HttpServletResponse response)
    {
        try
        {
            releaseService.exportPackingPhotos(releaseId, response);
            return null;
        }
        catch (ServiceException exception)
        {
            if (response.isCommitted()) throw exception;
            response.reset();
            response.setStatus(HttpStatus.ERROR);
            return AjaxResult.error(exception.getMessage());
        }
    }

    /** 单张下载同样只接收业务标识，下载名取实际磁盘名称。 */
    @PreAuthorize("@ss.hasPermi('planManagement:qualityMonitorRelease:query') or @workflowDynamicPermissionService.hasWorkflowViewPermission(T(com.liangyu.system.enums.BusinessFormKey).QUALITY_RELEASE.code())")
    @GetMapping("/{releaseId}/packingRows/{rowId}/photos/{uid}/download")
    public Object downloadPackingPhoto(@PathVariable Long releaseId, @PathVariable String rowId,
            @PathVariable String uid, HttpServletResponse response)
    {
        try
        {
            releaseService.downloadPackingPhoto(releaseId, rowId, uid, response);
            return null;
        }
        catch (ServiceException exception)
        {
            if (response.isCommitted()) throw exception;
            response.reset();
            response.setStatus(HttpStatus.ERROR);
            return AjaxResult.error(exception.getMessage());
        }
    }

    /** 按当前页或勾选ID导出当前列表列，沿用菜单导出权限与审计日志。 */
    @Log(title = "质量监装放行当前列表", businessType = BusinessType.EXPORT)
    @PreAuthorize("@ss.hasPermi('planManagement:qualityMonitorRelease:export')")
    @PostMapping("/export/current-view")
    public Object exportCurrentView(HttpServletResponse response,
            @RequestBody(required = false) SfQualityMonitorReleaseCurrentViewExportRequest request)
    {
        try
        {
            if (request == null) throw new ServiceException("导出参数不能为空", HttpStatus.BAD_REQUEST);
            releaseService.exportCurrentView(response, request);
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
    private ISfQualityMonitorReleaseService releaseService;

    @Autowired
    private PermissionService permissionService;

    /** 分页查询质量监装放行并返回当前流程摘要。 */
    @PreAuthorize("@ss.hasPermi('planManagement:qualityMonitorRelease:list') or @workflowDynamicPermissionService.hasWorkflowViewPermission(T(com.liangyu.system.enums.BusinessFormKey).QUALITY_RELEASE.code())")
    @GetMapping("/list")
    public TableDataInfo list(SfQualityMonitorRelease release)
    {
        startQualityMonitorReleaseListPage();
        List<SfQualityMonitorRelease> list = releaseService.selectQualityMonitorReleaseList(release);
        return getDataTable(list);
    }

    private void startQualityMonitorReleaseListPage()
    {
        PageDomain pageDomain = TableSupport.buildPageRequest();
        String orderBy = SfQualityMonitorReleaseOrderBy.resolveListOrderBy(
                pageDomain.getOrderByColumn(), pageDomain.getIsAsc());
        PageUtils.startPage(orderBy);
    }

    /** 返回质量监装放行页面所需业务选项。 */
    @PreAuthorize("@ss.hasPermi('planManagement:qualityMonitorRelease:list') or @workflowDynamicPermissionService.hasWorkflowViewPermission(T(com.liangyu.system.enums.BusinessFormKey).QUALITY_RELEASE.code())")
    @GetMapping("/options")
    public AjaxResult options()
    {
        return success(releaseService.selectQualityMonitorReleaseOptions(SecurityUtils.getUserId()));
    }

    /** 查询详情并计算当前登录用户的办理权限。 */
    @PreAuthorize("@ss.hasPermi('planManagement:qualityMonitorRelease:query') or @workflowDynamicPermissionService.hasWorkflowViewPermission(T(com.liangyu.system.enums.BusinessFormKey).QUALITY_RELEASE.code())")
    @GetMapping("/{releaseId}")
    public AjaxResult getInfo(@PathVariable Long releaseId)
    {
        return success(releaseService.selectQualityMonitorReleaseById(releaseId, SecurityUtils.getUserId()));
    }

    /** 查询任务历史和不可变流程日志。 */
    @PreAuthorize("@ss.hasPermi('planManagement:qualityMonitorRelease:query') or @workflowDynamicPermissionService.hasWorkflowViewPermission(T(com.liangyu.system.enums.BusinessFormKey).QUALITY_RELEASE.code())")
    @GetMapping("/{releaseId}/workflowHistory")
    public AjaxResult workflowHistory(@PathVariable Long releaseId)
    {
        return success(releaseService.selectWorkflowHistory(releaseId));
    }

    /** 新增质量监装放行草稿。 */
    @Log(title = "质量监装放行", businessType = BusinessType.INSERT)
    @PreAuthorize("@ss.hasPermi('planManagement:qualityMonitorRelease:add')")
    @PostMapping
    public AjaxResult add(@Validated @RequestBody SfQualityMonitorRelease release)
    {
        return success(releaseService.insertQualityMonitorRelease(release, getUsername(), operatorDisplayName(),
                SecurityUtils.getUserId()));
    }

    /** 更新当前用户有权编辑的质量监装放行单。 */
    @Log(title = "质量监装放行", businessType = BusinessType.UPDATE)
    @PreAuthorize("@ss.hasPermi('planManagement:qualityMonitorRelease:edit') or @workflowDynamicPermissionService.hasWorkflowActionPermission(T(com.liangyu.system.enums.BusinessFormKey).QUALITY_RELEASE.code())")
    @PutMapping
    public AjaxResult edit(@Validated @RequestBody SfQualityMonitorRelease release)
    {
        return toAjax(releaseService.updateQualityMonitorRelease(release, getUsername(), SecurityUtils.getUserId(),
                permissionService.hasPermi("planManagement:qualityMonitorRelease:edit")));
    }

    /** 节点附件入口只授予当前项目经理填报节点办理人，不沿用整单编辑权限。 */
    @Log(title = "质量监装放行节点附件", businessType = BusinessType.UPDATE)
    @PreAuthorize("@ss.hasPermi('planManagement:qualityMonitorRelease:query') or @workflowDynamicPermissionService.hasWorkflowViewPermission(T(com.liangyu.system.enums.BusinessFormKey).QUALITY_RELEASE.code())")
    @PostMapping("/{releaseId}/nodeAttachments")
    public AjaxResult addNodeAttachment(@PathVariable Long releaseId, @RequestBody(required = false) com.alibaba.fastjson2.JSONObject attachment)
    {
        return success(releaseService.addNodeAttachment(releaseId, attachment, getUsername(), SecurityUtils.getUserId()));
    }

    /** 项目经理只能在自己的当前填报节点移除本节点附件。 */
    @Log(title = "质量监装放行节点附件", businessType = BusinessType.UPDATE)
    @PreAuthorize("@ss.hasPermi('planManagement:qualityMonitorRelease:query') or @workflowDynamicPermissionService.hasWorkflowViewPermission(T(com.liangyu.system.enums.BusinessFormKey).QUALITY_RELEASE.code())")
    @PostMapping("/{releaseId}/nodeAttachments/remove")
    public AjaxResult removeNodeAttachment(@PathVariable Long releaseId, @RequestBody(required = false) com.alibaba.fastjson2.JSONObject body)
    {
        return success(releaseService.removeNodeAttachment(releaseId, body == null ? null : body.getString("uid"),
                getUsername(), SecurityUtils.getUserId()));
    }

    /** 准备未落库的复制草稿，最终新增仍由新增接口完成。 */
    @PreAuthorize("@ss.hasPermi('planManagement:qualityMonitorRelease:copy') and @ss.hasPermi('planManagement:qualityMonitorRelease:add')")
    @GetMapping("/{releaseId}/copy")
    public AjaxResult copy(@PathVariable Long releaseId)
    {
        return success(releaseService.copyQualityMonitorRelease(releaseId, getUsername(), operatorDisplayName(),
                SecurityUtils.getUserId()));
    }

    /** 保存本阶段内容并发起或推进流程。 */
    @Log(title = "质量监装放行办理", businessType = BusinessType.UPDATE)
    @PreAuthorize("@workflowDynamicPermissionService.hasWorkflowActionPermission(T(com.liangyu.system.enums.BusinessFormKey).QUALITY_RELEASE.code()) or @ss.hasAnyPermi('planManagement:qualityMonitorRelease:add,planManagement:qualityMonitorRelease:edit')")
    @PostMapping("/{releaseId}/submit")
    public AjaxResult submit(@PathVariable Long releaseId,
            @Validated @RequestBody(required = false) SfQualityMonitorRelease release)
    {
        return success(releaseService.submitQualityMonitorRelease(releaseId, release, getUsername(), operatorDisplayName(),
                SecurityUtils.getUserId(), hasDraftSubmitPermission()));
    }

    /** 预览提交后将到达的待办节点和办理人。 */
    @PreAuthorize("@workflowDynamicPermissionService.hasWorkflowActionPermission(T(com.liangyu.system.enums.BusinessFormKey).QUALITY_RELEASE.code()) or @ss.hasAnyPermi('planManagement:qualityMonitorRelease:add,planManagement:qualityMonitorRelease:edit')")
    @GetMapping("/{releaseId}/submitPreview")
    public AjaxResult submitPreview(@PathVariable Long releaseId,
            @RequestParam(required = false) Integer enableMonitor)
    {
        return success(releaseService.previewQualityMonitorReleaseSubmit(releaseId, SecurityUtils.getUserId(),
                hasDraftSubmitPermission(), enableMonitor));
    }

    /** 保存必填驳回意见并驳回上一节点。 */
    @Log(title = "质量监装放行驳回", businessType = BusinessType.UPDATE)
    @PreAuthorize("@workflowDynamicPermissionService.hasWorkflowActionPermission(T(com.liangyu.system.enums.BusinessFormKey).QUALITY_RELEASE.code())")
    @PostMapping("/{releaseId}/reject")
    public AjaxResult reject(@PathVariable Long releaseId,
            @Validated @RequestBody(required = false) SfQualityMonitorRelease release)
    {
        return success(releaseService.rejectQualityMonitorRelease(releaseId, release, getUsername(), SecurityUtils.getUserId()));
    }

    /** 按流程配置回退到指定历史节点。 */
    @Log(title = "质量监装放行回退", businessType = BusinessType.UPDATE)
    @PreAuthorize("@workflowDynamicPermissionService.hasWorkflowActionPermission(T(com.liangyu.system.enums.BusinessFormKey).QUALITY_RELEASE.code()) or @workflowDynamicPermissionService.hasWorkflowTerminatePermission(T(com.liangyu.system.enums.BusinessFormKey).QUALITY_RELEASE.code())")
    @PostMapping("/{releaseId}/rollback")
    public AjaxResult rollback(@PathVariable Long releaseId,
            @Validated @RequestBody(required = false) SfQualityMonitorRelease release)
    {
        return success(releaseService.rollbackQualityMonitorRelease(releaseId, release, getUsername(), SecurityUtils.getUserId()));
    }

    /** 撤回到上一已办理节点，仅上一节点实际办理人可执行。 */
    @Log(title = "质量监装放行撤回", businessType = BusinessType.UPDATE)
    @PreAuthorize("@ss.hasPermi('planManagement:qualityMonitorRelease:query') or @workflowDynamicPermissionService.hasWorkflowViewPermission(T(com.liangyu.system.enums.BusinessFormKey).QUALITY_RELEASE.code())")
    @PostMapping("/{releaseId}/withdraw")
    public AjaxResult withdraw(@PathVariable Long releaseId,
            @Validated @RequestBody(required = false) SfQualityMonitorRelease release)
    {
        return success(releaseService.withdrawQualityMonitorRelease(releaseId, release, getUsername(), SecurityUtils.getUserId()));
    }

    /** 流程管理员填写原因后终止运行中的质量监装放行流程。 */
    @Log(title = "质量监装放行终止流程", businessType = BusinessType.UPDATE)
    @PreAuthorize("@workflowDynamicPermissionService.hasWorkflowTerminatePermission(T(com.liangyu.system.enums.BusinessFormKey).QUALITY_RELEASE.code())")
    @PostMapping("/{releaseId}/terminate")
    public AjaxResult terminate(@PathVariable Long releaseId,
            @Validated @RequestBody(required = false) SfQualityMonitorRelease release)
    {
        return success(releaseService.terminateQualityMonitorRelease(releaseId, release, getUsername(), SecurityUtils.getUserId()));
    }

    /** 导出当前筛选条件下的质量监装放行列表。 */
    @Log(title = "质量监装放行", businessType = BusinessType.EXPORT)
    @PreAuthorize("@ss.hasPermi('planManagement:qualityMonitorRelease:export')")
    @PostMapping("/export")
    public void export(HttpServletResponse response, SfQualityMonitorRelease release)
    {
        List<SfQualityMonitorReleaseExportVo> list = releaseService.selectQualityMonitorReleaseExportList(release);
        ExcelUtil<SfQualityMonitorReleaseExportVo> util = new ExcelUtil<>(SfQualityMonitorReleaseExportVo.class);
        util.exportExcel(response, list, "质量监装放行");
    }

    /** 导入基础单据并保存为草稿，流程资料仍按节点上传。 */
    @Log(title = "质量监装放行导入", businessType = BusinessType.IMPORT)
    @PreAuthorize("@ss.hasPermi('planManagement:qualityMonitorRelease:import')")
    @PostMapping("/importData")
    public AjaxResult importData(@RequestParam("file") MultipartFile file)
    {
        return success(releaseService.importQualityMonitorReleaseDrafts(file, getUsername(), SecurityUtils.getUserId()));
    }

    /** 下载质量监装放行导入模板。 */
    @Log(title = "质量监装放行导入模板", businessType = BusinessType.EXPORT)
    @PreAuthorize("@ss.hasPermi('planManagement:qualityMonitorRelease:import')")
    @PostMapping("/importTemplate")
    public void importTemplate(HttpServletResponse response)
    {
        releaseService.writeImportTemplate(response);
    }

    /** 逻辑删除未启动流程或已正常关闭的质量监装放行单。 */
    @Log(title = "质量监装放行", businessType = BusinessType.DELETE)
    @PreAuthorize("@ss.hasPermi('planManagement:qualityMonitorRelease:remove')")
    @DeleteMapping("/{releaseIds}")
    public AjaxResult remove(@PathVariable Long[] releaseIds)
    {
        return toAjax(releaseService.deleteQualityMonitorReleaseByIds(releaseIds));
    }

    /** 首节点无办理人提交兜底只认新增/编辑菜单权限。 */
    private boolean hasDraftSubmitPermission()
    {
        return permissionService.hasAnyPermi(
                "planManagement:qualityMonitorRelease:add,planManagement:qualityMonitorRelease:edit");
    }

    /** 返回流程操作人展示快照，优先使用员工名，缺失时回退工号。 */
    private String operatorDisplayName()
    {
        String nickName = getLoginUser().getUser() == null ? null : getLoginUser().getUser().getNickName();
        return StringUtils.isEmpty(nickName) ? getUsername() : nickName;
    }
}
