package com.liangyu.web.controller.knowledge;

import com.liangyu.common.exception.ServiceException;
import com.liangyu.common.constant.HttpStatus;
import com.liangyu.system.domain.vo.SfDocumentArchiveCurrentViewExportRequest;
import com.liangyu.common.annotation.Log;
import com.liangyu.common.core.controller.BaseController;
import com.liangyu.common.core.domain.AjaxResult;
import com.liangyu.common.core.domain.model.LoginUser;
import com.liangyu.common.core.page.PageDomain;
import com.liangyu.common.core.page.TableDataInfo;
import com.liangyu.common.core.page.TableSupport;
import com.liangyu.common.enums.BusinessType;
import com.liangyu.common.utils.PageUtils;
import com.liangyu.common.utils.SecurityUtils;
import com.liangyu.system.domain.SfDocumentArchiveAttachment;
import com.liangyu.system.domain.SfDocumentArchivePackage;
import com.liangyu.system.domain.dto.SfDocumentArchiveExportRequest;
import com.liangyu.system.service.ISfDocumentArchiveService;
import com.liangyu.system.utils.SfDocumentArchiveOrderBy;
import jakarta.servlet.http.HttpServletResponse;
import java.util.List;
import org.springframework.security.access.prepost.PreAuthorize;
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

/**
 * 资料归档管理控制器。
 *
 * 功能职责：提供资料包列表、详情、厂内计划来源创建、资料归档专属附件上传、批量导出和打包下载接口。
 * 约束：附件二进制写入 documentArchive 专属目录，旧元数据绑定接口仅兼容归档专属资源。
 */
@RestController
@RequestMapping("/knowledgeBase/documentArchive")
public class SfDocumentArchiveController extends BaseController
{
    /** 按当前页或勾选ID导出当前列表列，沿用菜单导出权限与审计日志。 */
    @Log(title = "资料归档当前列表", businessType = BusinessType.EXPORT)
    @PreAuthorize("@ss.hasPermi('knowledgeBase:documentArchive:export')")
    @PostMapping("/export/current-view")
    public Object exportCurrentView(HttpServletResponse response,
            @RequestBody(required = false) SfDocumentArchiveCurrentViewExportRequest request)
    {
        try
        {
            if (request == null) throw new ServiceException("导出参数不能为空", HttpStatus.BAD_REQUEST);
            documentArchiveService.exportCurrentView(response, request, getUsername());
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

    private final ISfDocumentArchiveService documentArchiveService;

    public SfDocumentArchiveController(ISfDocumentArchiveService documentArchiveService)
    {
        this.documentArchiveService = documentArchiveService;
    }

    /** 查询页面筛选项、状态和时间范围元数据。 */
    @PreAuthorize("@ss.hasPermi('knowledgeBase:documentArchive:list')")
    @GetMapping("/meta")
    public AjaxResult meta()
    {
        return success(documentArchiveService.selectMeta());
    }

    /** 按项目类型、设备类型、期间、关键字和快捷筛选查询资料包。 */
    @PreAuthorize("@ss.hasPermi('knowledgeBase:documentArchive:list')")
    @GetMapping("/list")
    public TableDataInfo list(SfDocumentArchivePackage query)
    {
        startDocumentArchivePage();
        List<SfDocumentArchivePackage> list = documentArchiveService.selectPackageList(query);
        return getDataTable(list);
    }

    /** 查询仍可归档的厂内见证计划工号。 */
    @PreAuthorize("@ss.hasPermi('knowledgeBase:documentArchive:add')")
    @GetMapping("/candidate-plans")
    public TableDataInfo candidatePlans(@RequestParam(required = false) String filter)
    {
        long total = documentArchiveService.countCandidatePlans(filter);
        PageDomain pageDomain = TableSupport.buildPageRequest();
        PageUtils.startPage(SfDocumentArchiveOrderBy.resolveCandidateOrderBy(
                pageDomain.getOrderByColumn(), pageDomain.getIsAsc()));
        PageUtils.getLocalPage().setCount(false);
        PageUtils.getLocalPage().setTotal(total);
        TableDataInfo result = getDataTable(documentArchiveService.selectCandidatePlans(filter));
        // PageHelper 在跳过自动 count 后会将 Page.total 重置为 -1。
        result.setTotal(total);
        return result;
    }

    /** 查看资料包详情、见证点目录和附件列表。 */
    @PreAuthorize("@ss.hasPermi('knowledgeBase:documentArchive:query')")
    @GetMapping("/{packageId}")
    public AjaxResult getInfo(@PathVariable Long packageId)
    {
        return success(documentArchiveService.selectPackageById(packageId));
    }

    /** 从厂内见证计划工号创建唯一资料包骨架。 */
    @Log(title = "资料归档管理", businessType = BusinessType.INSERT)
    @PreAuthorize("@ss.hasPermi('knowledgeBase:documentArchive:add')")
    @PostMapping("/from-internal-plan/{planId}")
    public AjaxResult createFromInternalPlan(@PathVariable Long planId)
    {
        LoginUser actor = getLoginUser();
        return success(documentArchiveService.createFromInternalPlan(planId, actor.getUserId(),
                actor.getUsername(), displayName(actor)));
    }

    /** 编辑资料包基础信息。 */
    @Log(title = "资料归档管理", businessType = BusinessType.UPDATE)
    @PreAuthorize("@ss.hasPermi('knowledgeBase:documentArchive:edit')")
    @PutMapping("/{packageId}")
    public AjaxResult edit(@PathVariable Long packageId, @RequestBody SfDocumentArchivePackage request)
    {
        return toAjax(documentArchiveService.updatePackage(packageId, request, getUsername()));
    }

    /** 批量逻辑删除资料包及其目录、附件记录。 */
    @Log(title = "资料归档管理", businessType = BusinessType.DELETE)
    @PreAuthorize("@ss.hasPermi('knowledgeBase:documentArchive:remove')")
    @DeleteMapping("/{packageIds}")
    public AjaxResult remove(@PathVariable Long[] packageIds)
    {
        return toAjax(documentArchiveService.deletePackages(packageIds, getUsername()));
    }

    /** 上传并登记见证点资料附件。 */
    @Log(title = "资料归档附件", businessType = BusinessType.INSERT)
    @PreAuthorize("@ss.hasPermi('knowledgeBase:documentArchive:upload')")
    @PostMapping("/{packageId}/points/{pointId}/attachments/upload")
    public AjaxResult uploadPointAttachment(@PathVariable Long packageId, @PathVariable Long pointId,
            @RequestParam("file") MultipartFile file)
    {
        LoginUser actor = getLoginUser();
        return success(documentArchiveService.uploadPointAttachment(packageId, pointId, file,
                actor.getUserId(), actor.getUsername(), displayName(actor)));
    }

    /** 上传并登记其他资料附件。 */
    @Log(title = "资料归档附件", businessType = BusinessType.INSERT)
    @PreAuthorize("@ss.hasPermi('knowledgeBase:documentArchive:upload')")
    @PostMapping("/{packageId}/attachments/upload")
    public AjaxResult uploadOtherAttachment(@PathVariable Long packageId, @RequestParam("file") MultipartFile file)
    {
        LoginUser actor = getLoginUser();
        return success(documentArchiveService.uploadOtherAttachment(packageId, file,
                actor.getUserId(), actor.getUsername(), displayName(actor)));
    }

    /** 绑定一次资料归档专属资源为见证点资料。 */
    @Log(title = "资料归档附件", businessType = BusinessType.INSERT)
    @PreAuthorize("@ss.hasPermi('knowledgeBase:documentArchive:upload')")
    @PostMapping("/{packageId}/points/{pointId}/attachments")
    public AjaxResult addPointAttachment(@PathVariable Long packageId, @PathVariable Long pointId,
            @RequestBody SfDocumentArchiveAttachment request)
    {
        LoginUser actor = getLoginUser();
        return success(documentArchiveService.addPointAttachment(packageId, pointId, request,
                actor.getUserId(), actor.getUsername(), displayName(actor)));
    }

    /** 绑定一次资料归档专属资源为其他资料。 */
    @Log(title = "资料归档附件", businessType = BusinessType.INSERT)
    @PreAuthorize("@ss.hasPermi('knowledgeBase:documentArchive:upload')")
    @PostMapping("/{packageId}/attachments")
    public AjaxResult addOtherAttachment(@PathVariable Long packageId,
            @RequestBody SfDocumentArchiveAttachment request)
    {
        LoginUser actor = getLoginUser();
        return success(documentArchiveService.addOtherAttachment(packageId, request,
                actor.getUserId(), actor.getUsername(), displayName(actor)));
    }

    /** 删除附件元数据并重新计算资料包完成度。 */
    @Log(title = "资料归档附件", businessType = BusinessType.DELETE)
    @PreAuthorize("@ss.hasPermi('knowledgeBase:documentArchive:upload')")
    @DeleteMapping("/attachments/{attachmentId}")
    public AjaxResult removeAttachment(@PathVariable Long attachmentId)
    {
        return toAjax(documentArchiveService.deleteAttachment(attachmentId, getUsername()));
    }

    /** 按当前查询或所选资料包导出归档清单。 */
    @Log(title = "资料归档清单", businessType = BusinessType.EXPORT)
    @PreAuthorize("@ss.hasPermi('knowledgeBase:documentArchive:export')")
    @PostMapping("/export")
    public void export(HttpServletResponse response,
            @RequestBody(required = false) SfDocumentArchiveExportRequest request)
    {
        SfDocumentArchiveExportRequest exportRequest = request == null ? new SfDocumentArchiveExportRequest()
                : request;
        documentArchiveService.exportPackages(response, exportRequest.getQuery(), exportRequest.getIds(),
                getUsername());
    }

    /** POST 打包下载入口，供后续 fetch blob 调用保持接口契约。 */
    @Log(title = "资料包打包下载", businessType = BusinessType.EXPORT)
    @PreAuthorize("@ss.hasPermi('knowledgeBase:documentArchive:download')")
    @PostMapping("/download")
    public void download(@RequestBody Long[] packageIds, HttpServletResponse response)
    {
        documentArchiveService.downloadPackages(response, packageIds, getUsername());
    }

    /** GET 打包下载入口，兼容现有公共 zip 下载工具。 */
    @Log(title = "资料包打包下载", businessType = BusinessType.EXPORT)
    @PreAuthorize("@ss.hasPermi('knowledgeBase:documentArchive:download')")
    @GetMapping("/download")
    public void downloadByQuery(@RequestParam Long[] ids, HttpServletResponse response)
    {
        documentArchiveService.downloadPackages(response, ids, getUsername());
    }

    private void startDocumentArchivePage()
    {
        PageDomain pageDomain = TableSupport.buildPageRequest();
        PageUtils.startPage(SfDocumentArchiveOrderBy.resolveListOrderBy(
                pageDomain.getOrderByColumn(), pageDomain.getIsAsc()));
    }

    private String displayName(LoginUser actor)
    {
        if (actor.getUser() != null && actor.getUser().getNickName() != null)
        {
            return actor.getUser().getNickName();
        }
        return SecurityUtils.getUsername();
    }
}
