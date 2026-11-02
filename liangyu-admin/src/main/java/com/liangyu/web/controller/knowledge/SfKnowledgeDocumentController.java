package com.liangyu.web.controller.knowledge;

import com.liangyu.common.annotation.Log;
import com.liangyu.common.core.controller.BaseController;
import com.liangyu.common.core.domain.AjaxResult;
import com.liangyu.common.core.domain.model.LoginUser;
import com.liangyu.common.core.page.TableDataInfo;
import com.liangyu.common.enums.BusinessType;
import com.liangyu.system.domain.SfKnowledgeAttachment;
import com.liangyu.system.domain.SfKnowledgeDocument;
import com.liangyu.system.domain.dto.SfKnowledgeActor;
import com.liangyu.system.domain.dto.SfKnowledgeDocumentSaveRequest;
import com.liangyu.system.domain.dto.SfKnowledgeRcaArchiveRequest;
import com.liangyu.system.service.ISfKnowledgeAttachmentService;
import com.liangyu.system.service.ISfKnowledgeDocumentService;
import com.github.pagehelper.PageHelper;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import java.nio.charset.StandardCharsets;
import java.util.List;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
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
 * 问题知识库控制器。
 *
 * 功能职责：提供普通文档列表、详情、统一保存、修订、私有附件和 PDF 流接口。
 * 输入：列表查询参数、文档保存请求、临时附件和修订标识。
 * 输出：标准分页结果、知识文档聚合、历史快照或受权限保护的文件字节流。
 * 约束：所有接口均由后端权限校验；RCA 候选只返回正常关闭且流程完成的记录。
 */
@RestController
@RequestMapping("/knowledgeBase/document")
public class SfKnowledgeDocumentController extends BaseController
{
    private final ISfKnowledgeDocumentService documentService;
    private final ISfKnowledgeAttachmentService attachmentService;

    public SfKnowledgeDocumentController(ISfKnowledgeDocumentService documentService,
            ISfKnowledgeAttachmentService attachmentService)
    {
        this.documentService = documentService;
        this.attachmentService = attachmentService;
    }

    /** 查询页面字典、筛选和附件限制元数据。 */
    @PreAuthorize("@ss.hasPermi('knowledgeBase:document:list')")
    @GetMapping("/meta")
    public AjaxResult meta()
    {
        return success(documentService.selectKnowledgeMeta());
    }

    /** 远程查询允许沉淀为知识案例的已关闭 RCA。 */
    @PreAuthorize("@ss.hasPermi('knowledgeBase:document:add') and "
            + "(@ss.hasAnyPermi('planManagement:rca:list,planManagement:rca:query') or "
            + "@workflowDynamicPermissionService.hasWorkflowViewPermission(T(com.liangyu.system.enums.BusinessFormKey).RCA.code()))")
    @GetMapping("/rca-options")
    public AjaxResult rcaOptions(@RequestParam(required = false) String keyword,
            @RequestParam(required = false) Long selectedValue,
            @RequestParam(defaultValue = "1") int pageNum,
            @RequestParam(defaultValue = "20") int pageSize)
    {
        return success(documentService.selectRcaCandidates(keyword, selectedValue, pageNum, pageSize));
    }

    /** 按统一搜索、筛选和排序条件查询有效文档。 */
    @PreAuthorize("@ss.hasPermi('knowledgeBase:document:list')")
    @GetMapping("/list")
    public TableDataInfo list(SfKnowledgeDocument query, HttpServletRequest request)
    {
        int pageNum = positiveInteger(request.getParameter("pageNum"), 1);
        int requestedPageSize = positiveInteger(request.getParameter("pageSize"), 12);
        int pageSize = requestedPageSize == 24 || requestedPageSize == 48 ? requestedPageSize : 12;
        PageHelper.startPage(pageNum, pageSize);
        List<SfKnowledgeDocument> list = documentService.selectKnowledgeDocumentList(query);
        return getDataTable(list);
    }

    /** 打开当前详情；countView=false 用于保存后回显等非阅读动作。 */
    @PreAuthorize("@ss.hasPermi('knowledgeBase:document:query')")
    @GetMapping("/{documentId}")
    public AjaxResult getInfo(@PathVariable Long documentId,
            @RequestParam(value = "countView", defaultValue = "true") boolean countView)
    {
        return success(documentService.selectKnowledgeDocumentById(documentId, countView));
    }

    /** 知识库权限下读取文档真实绑定的完整 RCA，只读且不接受任意 RCA ID。 */
    @PreAuthorize("@ss.hasPermi('knowledgeBase:document:query')")
    @GetMapping("/{documentId}/rca-detail")
    public AjaxResult rcaDetail(@PathVariable Long documentId)
    {
        return success(documentService.selectLinkedRcaDetail(documentId));
    }

    /** 知识库权限下预览文档绑定 RCA 的附件，附件索引仍由服务端校验归属。 */
    @PreAuthorize("@ss.hasPermi('knowledgeBase:document:query') and @ss.hasPermi('knowledgeBase:attachment:preview')")
    @GetMapping("/{documentId}/rca-attachment/{attachmentIndex}/preview")
    public ResponseEntity<byte[]> previewRcaAttachment(@PathVariable Long documentId,
            @PathVariable int attachmentIndex, @RequestParam(defaultValue = "false") boolean download)
    {
        ISfKnowledgeDocumentService.RcaAttachmentContent content =
                documentService.loadLinkedRcaAttachment(documentId, attachmentIndex, download);
        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(download ? MediaType.APPLICATION_OCTET_STREAM : MediaType.parseMediaType(content.mimeType()));
        headers.setContentDisposition((download ? ContentDisposition.attachment() : ContentDisposition.inline())
                .filename(content.originalName(), StandardCharsets.UTF_8).build());
        headers.setContentLength(content.bytes().length);
        headers.setCacheControl("no-store, no-cache, must-revalidate");
        return ResponseEntity.ok().headers(headers).body(content.bytes());
    }

    /** 新建正式知识文档并生成首个系统修订。 */
    @Log(title = "问题知识库", businessType = BusinessType.INSERT)
    @PreAuthorize("@ss.hasPermi('knowledgeBase:document:add')")
    @PostMapping
    public AjaxResult add(@Valid @RequestBody SfKnowledgeDocumentSaveRequest request)
    {
        return success(documentService.createKnowledgeDocument(request, currentActor()));
    }

    /** 从 RCA 编辑页归档到唯一 RCA 知识文档，存在则更新并追加修订。 */
    @Log(title = "问题知识库", businessType = BusinessType.INSERT)
    @PreAuthorize("@ss.hasPermi('knowledgeBase:document:add') and "
            + "(@ss.hasAnyPermi('planManagement:rca:list,planManagement:rca:query') or "
            + "@workflowDynamicPermissionService.hasWorkflowViewPermission(T(com.liangyu.system.enums.BusinessFormKey).RCA.code()))")
    @PostMapping("/archive-rca")
    public AjaxResult archiveRca(@Valid @RequestBody SfKnowledgeRcaArchiveRequest request)
    {
        return success(documentService.archiveRcaDocument(request, currentActor()));
    }

    /** 统一保存文档当前态并追加一个不可变修订。 */
    @Log(title = "问题知识库", businessType = BusinessType.UPDATE)
    @PreAuthorize("@ss.hasPermi('knowledgeBase:document:edit')")
    @PutMapping
    public AjaxResult edit(@Valid @RequestBody SfKnowledgeDocumentSaveRequest request)
    {
        return success(documentService.updateKnowledgeDocument(request, currentActor()));
    }

    /** 普通软删除没有 RCA 活跃引用的文档；RCA 引用治理暂不在本接口伪造。 */
    @Log(title = "问题知识库", businessType = BusinessType.DELETE)
    @PreAuthorize("@ss.hasPermi('knowledgeBase:document:remove')")
    @DeleteMapping("/{documentIds}")
    public AjaxResult remove(@PathVariable Long[] documentIds)
    {
        return toAjax(documentService.softDeleteKnowledgeDocuments(documentIds, currentActor()));
    }

    /** 查询不可变修订列表。 */
    @PreAuthorize("@ss.hasPermi('knowledgeBase:document:query')")
    @GetMapping("/{documentId}/revisions")
    public AjaxResult revisions(@PathVariable Long documentId)
    {
        return success(documentService.selectRevisionList(documentId));
    }

    /** 查询指定修订的完整逻辑快照。 */
    @PreAuthorize("@ss.hasPermi('knowledgeBase:document:query')")
    @GetMapping("/{documentId}/revisions/{revisionNo}")
    public AjaxResult revision(@PathVariable Long documentId, @PathVariable Integer revisionNo)
    {
        return success(documentService.selectRevisionSnapshot(documentId, revisionNo));
    }

    /** 比较两个系统修订的业务字段差异。 */
    @PreAuthorize("@ss.hasPermi('knowledgeBase:document:query')")
    @GetMapping("/{documentId}/revision-diff")
    public AjaxResult revisionDiff(@PathVariable Long documentId,
            @RequestParam Integer leftRevisionNo, @RequestParam Integer rightRevisionNo)
    {
        return success(documentService.compareRevisions(documentId, leftRevisionNo, rightRevisionNo));
    }

    /** 上传当前编辑会话的未绑定私有附件。 */
    @Log(title = "知识库附件", businessType = BusinessType.INSERT)
    @PreAuthorize("@ss.hasPermi('knowledgeBase:attachment:upload')")
    @PostMapping("/attachment/temp")
    public AjaxResult uploadTemporary(@RequestParam("file") MultipartFile file,
            @RequestParam(value = "description", required = false) String description)
    {
        SfKnowledgeAttachment attachment = attachmentService.uploadTemporary(file, description, currentActor());
        return success(attachment);
    }

    /** 取消并清理本人尚未绑定的临时附件。 */
    @PreAuthorize("@ss.hasPermi('knowledgeBase:attachment:upload')")
    @DeleteMapping("/attachment/temp/{attachmentId}")
    public AjaxResult cancelTemporary(@PathVariable Long attachmentId)
    {
        attachmentService.cancelTemporary(attachmentId, currentActor());
        return success();
    }

    /** 返回当前或历史修订中的 PDF 私有字节流。 */
    @PreAuthorize("@ss.hasPermi('knowledgeBase:document:query') and @ss.hasPermi('knowledgeBase:attachment:preview')")
    @GetMapping("/{documentId}/attachment/{attachmentId}/preview")
    public ResponseEntity<byte[]> preview(@PathVariable Long documentId, @PathVariable Long attachmentId,
            @RequestParam(value = "revisionNo", required = false) Integer revisionNo)
    {
        return fileResponse(attachmentService.loadContent(documentId, attachmentId, revisionNo,
                true, currentActor()), false);
    }

    /** 返回当前或历史修订中的附件下载字节流。 */
    @PreAuthorize("@ss.hasPermi('knowledgeBase:document:query') and @ss.hasPermi('knowledgeBase:attachment:download')")
    @GetMapping("/{documentId}/attachment/{attachmentId}/download")
    public ResponseEntity<byte[]> download(@PathVariable Long documentId, @PathVariable Long attachmentId,
            @RequestParam(value = "revisionNo", required = false) Integer revisionNo)
    {
        return fileResponse(attachmentService.loadContent(documentId, attachmentId, revisionNo,
                false, currentActor()), true);
    }

    private ResponseEntity<byte[]> fileResponse(ISfKnowledgeAttachmentService.AttachmentContent content,
            boolean attachment)
    {
        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.parseMediaType(content.mimeType()));
        ContentDisposition disposition = (attachment ? ContentDisposition.attachment() : ContentDisposition.inline())
                .filename(content.originalName(), StandardCharsets.UTF_8).build();
        headers.setContentDisposition(disposition);
        headers.setContentLength(content.bytes().length);
        headers.setCacheControl("no-store, no-cache, must-revalidate");
        return ResponseEntity.ok().headers(headers).body(content.bytes());
    }

    /** 只接受正整数分页参数，非法值使用知识库默认值。 */
    private int positiveInteger(String value, int defaultValue)
    {
        try
        {
            int parsed = Integer.parseInt(value);
            return parsed > 0 ? parsed : defaultValue;
        }
        catch (Exception ignored)
        {
            return defaultValue;
        }
    }

    private SfKnowledgeActor currentActor()
    {
        LoginUser loginUser = com.liangyu.common.utils.SecurityUtils.getLoginUser();
        String displayName = loginUser.getUser() == null || loginUser.getUser().getNickName() == null
                ? loginUser.getUsername() : loginUser.getUser().getNickName();
        return new SfKnowledgeActor(loginUser.getUserId(), loginUser.getUsername(), displayName);
    }
}
