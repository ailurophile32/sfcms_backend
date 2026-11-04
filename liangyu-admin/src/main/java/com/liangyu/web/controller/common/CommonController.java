package com.liangyu.web.controller.common;

import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.List;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;
import com.liangyu.common.annotation.Anonymous;
import com.liangyu.common.config.LiangYuConfig;
import com.liangyu.common.constant.Constants;
import com.liangyu.common.core.domain.AjaxResult;
import com.liangyu.common.utils.StringUtils;
import com.liangyu.common.utils.file.FileUploadUtils;
import com.liangyu.common.utils.file.FileUtils;
import com.liangyu.common.utils.file.MimeTypeUtils;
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

    private static final String FILE_DELIMITER = ",";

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
            return AjaxResult.error(exception.getMessage() == null ? "图片上传失败" : exception.getMessage());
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
            if (!FileUtils.checkAllowDownload(fileName))
            {
                throw new Exception(StringUtils.format("文件名称({})非法，不允许下载。 ", fileName));
            }
            String realFileName = buildDownloadFileName(fileName, System.currentTimeMillis());
            String filePath = LiangYuConfig.getDownloadPath() + fileName;

            response.setContentType(MediaType.APPLICATION_OCTET_STREAM_VALUE);
            FileUtils.setAttachmentResponseHeader(response, realFileName);
            FileUtils.writeBytes(filePath, response.getOutputStream());
            if (delete)
            {
                FileUtils.deleteFile(filePath);
            }
        }
        catch (Exception e)
        {
            log.error("下载文件失败", e);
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
            return AjaxResult.error(e.getMessage());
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
            return AjaxResult.error(e.getMessage());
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
            return AjaxResult.error(e.getMessage());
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
                throw new Exception(StringUtils.format("资源文件({})非法，不允许下载。 ", resource));
            }
            // 本地资源路径
            String localPath = LiangYuConfig.getProfile();
            // 数据库资源地址
            String downloadPath = localPath + FileUtils.stripPrefix(resource);
            // 下载名称
            String downloadName = StringUtils.substringAfterLast(downloadPath, "/");
            response.setContentType(MediaType.APPLICATION_OCTET_STREAM_VALUE);
            FileUtils.setAttachmentResponseHeader(response, downloadName);
            FileUtils.writeBytes(downloadPath, response.getOutputStream());
        }
        catch (Exception e)
        {
            log.error("下载文件失败", e);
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
        if (!StringUtils.startsWith(resource, Constants.RESOURCE_PREFIX + "/")
                || !StringUtils.endsWithIgnoreCase(resource, ".txt")
                || !FileUtils.checkAllowDownload(resource))
        {
            throw new Exception(StringUtils.format("资源文件({})非法，不允许预览。 ", resource));
        }

        Path profilePath = Paths.get(LiangYuConfig.getProfile()).toAbsolutePath().normalize();
        Path previewPath = profilePath.resolve(FileUtils.stripPrefix(resource).replaceFirst("^[\\\\/]+", ""))
                .normalize();
        if (!previewPath.startsWith(profilePath))
        {
            throw new Exception(StringUtils.format("资源文件({})非法，不允许预览。 ", resource));
        }

        response.setCharacterEncoding(StandardCharsets.UTF_8.name());
        response.setContentType(MediaType.TEXT_PLAIN_VALUE + ";charset=UTF-8");
        response.setHeader("Content-Disposition", "inline");
        FileUtils.writeBytes(previewPath.toString(), response.getOutputStream());
    }
}
