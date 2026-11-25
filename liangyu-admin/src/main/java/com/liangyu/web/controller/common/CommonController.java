package com.liangyu.web.controller.common;

import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.core.io.ClassPathResource;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;
import com.liangyu.common.annotation.Anonymous;
import com.liangyu.common.config.LiangYuConfig;
import com.liangyu.common.core.domain.AjaxResult;
import com.liangyu.common.exception.ServiceException;
import com.liangyu.common.utils.ExceptionMessages;
import com.liangyu.common.utils.SecurityUtils;
import com.liangyu.common.utils.StringUtils;
import com.liangyu.common.utils.file.FileUploadUtils;
import com.liangyu.common.utils.file.FileUtils;
import com.liangyu.common.utils.file.MimeTypeUtils;
import com.liangyu.common.utils.file.SafeFilePaths;
import com.liangyu.common.utils.file.TemporaryDownloadService;
import com.liangyu.framework.config.ServerConfig;

/**
 * 通用请求处理
 * 
 * @author liangyu
 */
@RestController
@RequestMapping("/common")
public class CommonController
{
    private static final Logger log = LoggerFactory.getLogger(CommonController.class);

    @Autowired
    private ServerConfig serverConfig;

    @Autowired
    private TemporaryDownloadService temporaryDownloads;

    private static final String FILE_DELIMITER = ",";

    /** 登录用户下载固定操作手册，不接受客户端文件路径，也不开放整个 doc 目录。 */
    @GetMapping("/manual")
    public void manualDownload(HttpServletResponse response)
    {
        try
        {
            SecurityUtils.getUserId();
            String fileName = "上发监造管理平台用户手册v1.1.pdf";
            var manual = new ClassPathResource("doc/" + fileName);
            if (!manual.exists())
            {
                throw new ServiceException("操作手册不存在，请联系管理员", HttpServletResponse.SC_NOT_FOUND);
            }
            try (var input = manual.getInputStream())
            {
                response.setHeader("Cache-Control", "no-store");
                response.setContentType(MediaType.APPLICATION_PDF_VALUE);
                response.setContentLengthLong(manual.contentLength());
                FileUtils.setAttachmentResponseHeader(response, fileName);
                input.transferTo(response.getOutputStream());
            }
        }
        catch (Exception e)
        {
            throw fileFailure(response, e);
        }
    }

    /** 专用照片上传：真实解码并生成缩略图，原件与元数据随业务表单关联。 */
    @PostMapping("/upload/photo")
    public AjaxResult uploadPhoto(MultipartFile file)
    {
        try
        {
            return AjaxResult.success(com.liangyu.common.utils.file.PhotoAttachmentUtils.upload(file));
        }
        catch (Exception exception)
        {
            log.error("图片上传失败", exception);
            return AjaxResult.error(ExceptionMessages.uploadMessage(exception));
        }
    }

    /**
     * 通用下载请求
     * 
     * @param fileName 文件名称
     * @param delete 是否删除
     */
    @GetMapping("/download")
    public void fileDownload(String fileName, Boolean delete, HttpServletResponse response, HttpServletRequest request)
    {
        try
        {
            Path file = temporaryDownloads.requireFile(fileName, SecurityUtils.getUserId());
            String realFileName = buildDownloadFileName(fileName, System.currentTimeMillis());

            response.setHeader("Cache-Control", "no-store");
            response.setContentType(MediaType.APPLICATION_OCTET_STREAM_VALUE);
            FileUtils.setAttachmentResponseHeader(response, realFileName);
            Files.copy(file, response.getOutputStream());
            if (Boolean.TRUE.equals(delete))
            {
                Files.deleteIfExists(file);
                temporaryDownloads.revoke(fileName);
            }
        }
        catch (Exception e)
        {
            throw fileFailure(response, e);
        }
    }

    /**
     * 将服务端临时前缀从用户下载名中移除，并把时间戳放到扩展名前，避免下载文件按技术前缀排序。
     */
    static String buildDownloadFileName(String storedFileName, long timestamp)
    {
        String displayName = StringUtils.nvl(storedFileName, "");
        int delimiterIndex = displayName.indexOf("_");
        if (delimiterIndex >= 0 && delimiterIndex < displayName.length() - 1
            && isTemporaryDownloadPrefix(displayName.substring(0, delimiterIndex)))
        {
            displayName = displayName.substring(delimiterIndex + 1);
        }
        int extensionIndex = displayName.lastIndexOf(".");
        if (extensionIndex <= 0)
        {
            return displayName + "_" + timestamp;
        }
        return displayName.substring(0, extensionIndex) + "_" + timestamp + displayName.substring(extensionIndex);
    }

    private static boolean isTemporaryDownloadPrefix(String prefix)
    {
        return prefix.matches("[0-9a-fA-F-]{36}") || prefix.matches("\\d+");
    }

    /**
     * 通用上传请求（单个）
     */
    @PostMapping("/upload")
    public AjaxResult uploadFile(MultipartFile file) throws Exception
    {
        try
        {
            // 上传文件路径
            String filePath = LiangYuConfig.getUploadPath();
            // 上传并返回新文件名称
            String fileName = FileUploadUtils.upload(filePath, file);
            String url = serverConfig.getUrl() + fileName;
            AjaxResult ajax = AjaxResult.success();
            ajax.put("url", url);
            ajax.put("fileName", fileName);
            ajax.put("newFileName", FileUtils.getName(fileName));
            ajax.put("originalFilename", file.getOriginalFilename());
            ajax.put("size", file.getSize());
            return ajax;
        }
        catch (Exception e)
        {
            log.error("文件上传失败", e);
            return AjaxResult.error(ExceptionMessages.uploadMessage(e));
        }
    }

    /**
     * 业务附件上传请求（单个）。
     * 约束：仅附件入口使用原始文件名保存；PDF 额外生成不改动原件的预览副本。
     */
    @PostMapping("/upload/attachment")
    public AjaxResult uploadAttachmentFile(MultipartFile file) throws Exception
    {
        try
        {
            String filePath = LiangYuConfig.getUploadPath();
            FileUploadUtils.UploadedFile uploadedFile = FileUploadUtils
                    .uploadOriginalNameWithPreview(filePath, file, MimeTypeUtils.DEFAULT_ALLOWED_EXTENSION);
            String fileName = uploadedFile.getFileName();
            AjaxResult ajax = AjaxResult.success();
            ajax.put("url", serverConfig.getUrl() + fileName);
            ajax.put("fileName", fileName);
            ajax.put("previewFileName", uploadedFile.getPreviewFileName());
            ajax.put("newFileName", FileUtils.getName(fileName));
            ajax.put("originalFilename", file.getOriginalFilename());
            ajax.put("size", file.getSize());
            return ajax;
        }
        catch (Exception e)
        {
            log.error("附件上传失败", e);
            return AjaxResult.error(ExceptionMessages.uploadMessage(e));
        }
    }

    /**
     * 通用上传请求（多个）
     */
    @PostMapping("/uploads")
    public AjaxResult uploadFiles(List<MultipartFile> files) throws Exception
    {
        try
        {
            // 上传文件路径
            String filePath = LiangYuConfig.getUploadPath();
            List<String> urls = new ArrayList<String>();
            List<String> fileNames = new ArrayList<String>();
            List<String> newFileNames = new ArrayList<String>();
            List<String> originalFilenames = new ArrayList<String>();
            List<Long> sizes = new ArrayList<Long>();
            for (MultipartFile file : files)
            {
                // 上传并返回新文件名称
                String fileName = FileUploadUtils.upload(filePath, file);
                String url = serverConfig.getUrl() + fileName;
                urls.add(url);
                fileNames.add(fileName);
                newFileNames.add(FileUtils.getName(fileName));
                originalFilenames.add(file.getOriginalFilename());
                sizes.add(file.getSize());
            }
            AjaxResult ajax = AjaxResult.success();
            ajax.put("urls", StringUtils.join(urls, FILE_DELIMITER));
            ajax.put("fileNames", StringUtils.join(fileNames, FILE_DELIMITER));
            ajax.put("newFileNames", StringUtils.join(newFileNames, FILE_DELIMITER));
            ajax.put("originalFilenames", StringUtils.join(originalFilenames, FILE_DELIMITER));
            ajax.put("sizes", sizes);
            return ajax;
        }
        catch (Exception e)
        {
            log.error("批量文件上传失败", e);
            return AjaxResult.error(ExceptionMessages.uploadMessage(e));
        }
    }

    /**
     * 本地资源通用下载
     */
    @GetMapping("/download/resource")
    public void resourceDownload(String resource, HttpServletRequest request, HttpServletResponse response)
            throws Exception
    {
        try
        {
            if (!FileUtils.checkAllowDownload(resource))
            {
                throw new ServiceException("文件类型不允许下载", HttpServletResponse.SC_FORBIDDEN);
            }
            Path file = SafeFilePaths.publicResource(resource);
            String downloadName = file.getFileName().toString();
            response.setContentType(MediaType.APPLICATION_OCTET_STREAM_VALUE);
            FileUtils.setAttachmentResponseHeader(response, downloadName);
            Files.copy(file, response.getOutputStream());
        }
        catch (Exception e)
        {
            throw fileFailure(response, e);
        }
    }

    /**
     * 以内联 UTF-8 文本响应预览上传目录中的 txt 附件。
     *
     * @param resource 仅允许 {@code /profile/} 下的 txt 资源地址
     * @param response HTTP 响应
     * @throws Exception 资源地址越界或文件读取失败时抛出
     */
    @Anonymous
    @GetMapping("/preview/text")
    public void textResourcePreview(String resource, HttpServletResponse response) throws Exception
    {
        try
        {
            if (!StringUtils.endsWithIgnoreCase(resource, ".txt"))
                throw new ServiceException("文件类型不允许预览", HttpServletResponse.SC_FORBIDDEN);
            Path previewPath = SafeFilePaths.publicResource(resource);
            response.setCharacterEncoding(StandardCharsets.UTF_8.name());
            response.setContentType(MediaType.TEXT_PLAIN_VALUE + ";charset=UTF-8");
            response.setHeader("Content-Disposition", "inline");
            response.setHeader("X-Content-Type-Options", "nosniff");
            Files.copy(previewPath, response.getOutputStream());
        }
        catch (Exception e)
        {
            throw fileFailure(response, e);
        }
    }

    private ServiceException fileFailure(HttpServletResponse response, Exception exception)
    {
        log.error("文件读取失败", exception);
        ServiceException failure = exception instanceof ServiceException serviceException ? serviceException
                : new ServiceException("文件读取失败，请联系管理员", HttpServletResponse.SC_INTERNAL_SERVER_ERROR);
        if (!response.isCommitted())
        {
            response.reset();
            response.setStatus(failure.getCode() == null ? HttpServletResponse.SC_INTERNAL_SERVER_ERROR : failure.getCode());
        }
        return failure;
    }
}
