package com.liangyu.web.controller.common;

import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;
import com.alibaba.fastjson2.JSON;
import com.liangyu.common.annotation.Log;
import com.liangyu.common.core.domain.AjaxResult;
import com.liangyu.common.enums.BusinessType;
import com.liangyu.system.service.DocumentTemplateService;
import com.liangyu.system.service.DocumentTemplateService.ExportRequest;
import com.liangyu.system.service.DocumentTemplateService.ExportResult;
import com.liangyu.system.service.DocumentTemplateService.TemplateValidationException;

/**
 * 通用 Word 模板导出控制器。
 *
 * <p>职责：提供模板实时列表、上传、永久删除和二进制导出；所有真实权限和目录均由服务端业务适配器解析。</p>
 */
@RestController
@RequestMapping("/common/document-template")
public class DocumentTemplateController
{
    private static final MediaType DOCX = MediaType.parseMediaType(
            "application/vnd.openxmlformats-officedocument.wordprocessingml.document");
    private final DocumentTemplateService documentTemplateService;

    /** 注入唯一的通用模板服务。 */
    public DocumentTemplateController(DocumentTemplateService documentTemplateService)
    {
        this.documentTemplateService = documentTemplateService;
    }

    /** 实时列举并预检业务目录下的模板。 */
    @PreAuthorize("@documentTemplateService.hasPermission(#businessCode)")
    @GetMapping("/list")
    public AjaxResult list(@RequestParam String businessCode)
    {
        return AjaxResult.success(documentTemplateService.list(businessCode));
    }

    /** 上传单个 DOCX 模板；同业务文件名忽略大小写判重。 */
    @Log(title = "文档导出模板上传", businessType = BusinessType.INSERT)
    @PreAuthorize("@documentTemplateService.hasPermission(#businessCode)")
    @PostMapping("/upload")
    public AjaxResult upload(@RequestParam String businessCode, @RequestParam("file") MultipartFile file)
    {
        return AjaxResult.success(documentTemplateService.upload(businessCode, file));
    }

    /** 二次确认由前端完成，服务端永久删除白名单业务目录内的目标模板。 */
    @Log(title = "文档导出模板删除", businessType = BusinessType.DELETE)
    @PreAuthorize("@documentTemplateService.hasPermission(#businessCode)")
    @DeleteMapping
    public AjaxResult delete(@RequestParam String businessCode, @RequestParam String templateName)
    {
        documentTemplateService.delete(businessCode, templateName);
        return AjaxResult.success();
    }

    /** 导出 DOCX；模板问题以结构化 JSON 返回，成功时携带文件名和非图片附件警告头。 */
    @Log(title = "文档模板导出", businessType = BusinessType.EXPORT)
    @PreAuthorize("#request != null and @documentTemplateService.hasPermission(#request.businessCode())")
    @PostMapping("/export")
    public ResponseEntity<?> export(@RequestBody ExportRequest request)
    {
        try
        {
            ExportResult result = documentTemplateService.export(request);
            HttpHeaders headers = new HttpHeaders();
            headers.setContentType(DOCX);
            headers.set(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename*=UTF-8''"
                    + encode(result.fileName()));
            if (!result.warnings().isEmpty())
            {
                headers.set("X-Export-Warnings", encode(JSON.toJSONString(result.warnings())));
                headers.set(HttpHeaders.ACCESS_CONTROL_EXPOSE_HEADERS,
                        "Content-Disposition, X-Export-Warnings");
            }
            return ResponseEntity.ok().headers(headers).body(result.bytes());
        }
        catch (TemplateValidationException e)
        {
            return ResponseEntity.status(HttpStatus.BAD_REQUEST)
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(AjaxResult.error(e.getMessage(), e.getIssues()));
        }
    }

    private String encode(String value)
    {
        return URLEncoder.encode(value, StandardCharsets.UTF_8).replace("+", "%20");
    }
}
