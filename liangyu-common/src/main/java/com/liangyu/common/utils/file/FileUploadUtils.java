package com.liangyu.common.utils.file;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.LinkOption;
import java.nio.file.StandardOpenOption;
import java.nio.file.FileAlreadyExistsException;
import java.util.Objects;
import org.apache.commons.io.FilenameUtils;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDDocumentInformation;
import org.springframework.web.multipart.MultipartFile;
import com.liangyu.common.config.LiangYuConfig;
import com.liangyu.common.constant.Constants;
import com.liangyu.common.exception.file.FileNameLengthLimitExceededException;
import com.liangyu.common.exception.file.FileSizeLimitExceededException;
import com.liangyu.common.exception.file.InvalidExtensionException;
import com.liangyu.common.utils.DateUtils;
import com.liangyu.common.utils.StringUtils;
import com.liangyu.common.utils.uuid.IdUtils;
import com.liangyu.common.utils.uuid.Seq;

/**
 * 文件上传工具类
 * 
 * @author liangyu
 */
public class FileUploadUtils
{
    /**
     * 默认大小 10M，与 Spring 单文件上传限制保持一致。
     */
    public static final long DEFAULT_MAX_SIZE = 10 * 1024 * 1024L;

    /**
     * 默认的文件名最大长度 100
     */
    public static final int DEFAULT_FILE_NAME_LENGTH = 100;

    /**
     * 默认上传的地址
     */
    private static String defaultBaseDir = LiangYuConfig.getProfile();

    /**
     * PDF 预览副本目录。副本与原件同日目录保存，但独立放置，避免改变上传原件。
     */
    private static final String PDF_PREVIEW_DIR = "_preview";

    public static void setDefaultBaseDir(String defaultBaseDir)
    {
        FileUploadUtils.defaultBaseDir = defaultBaseDir;
    }

    public static String getDefaultBaseDir()
    {
        return defaultBaseDir;
    }

    /**
     * 以默认配置进行文件上传
     *
     * @param file 上传的文件
     * @return 文件名称
     * @throws Exception
     */
    public static final String upload(MultipartFile file) throws IOException
    {
        try
        {
            return upload(getDefaultBaseDir(), file, MimeTypeUtils.DEFAULT_ALLOWED_EXTENSION);
        }
        catch (Exception e)
        {
            throw new IOException(e.getMessage(), e);
        }
    }

    /**
     * 根据文件路径上传
     *
     * @param baseDir 相对应用的基目录
     * @param file 上传的文件
     * @return 文件名称
     * @throws IOException
     */
    public static final String upload(String baseDir, MultipartFile file) throws IOException
    {
        try
        {
            return upload(baseDir, file, MimeTypeUtils.DEFAULT_ALLOWED_EXTENSION);
        }
        catch (Exception e)
        {
            throw new IOException(e.getMessage(), e);
        }
    }

    /**
     * 文件上传
     *
     * @param baseDir 相对应用的基目录
     * @param file 上传的文件
     * @param allowedExtension 上传文件类型
     * @return 返回上传成功的文件名
     * @throws FileSizeLimitExceededException 如果超出最大大小
     * @throws FileNameLengthLimitExceededException 文件名太长
     * @throws IOException 比如读写文件出错时
     * @throws InvalidExtensionException 文件校验异常
     */
    public static final String upload(String baseDir, MultipartFile file, String[] allowedExtension)
            throws FileSizeLimitExceededException, IOException, FileNameLengthLimitExceededException,
            InvalidExtensionException
    {
        return upload(baseDir, file, allowedExtension, false);
    }
    
    /**
     * 文件上传
     *
     * @param baseDir 相对应用的基目录
     * @param file 上传的文件
     * @param useCustomNaming 系统自定义文件名
     * @param allowedExtension 上传文件类型
     * @return 返回上传成功的文件名
     * @throws FileSizeLimitExceededException 如果超出最大大小
     * @throws FileNameLengthLimitExceededException 文件名太长
     * @throws IOException 比如读写文件出错时
     * @throws InvalidExtensionException 文件校验异常
     */
    public static final String upload(String baseDir, MultipartFile file, String[] allowedExtension, boolean useCustomNaming)
            throws FileSizeLimitExceededException, IOException, FileNameLengthLimitExceededException,
            InvalidExtensionException
    {
        int fileNameLength = Objects.requireNonNull(file.getOriginalFilename()).length();
        if (fileNameLength > FileUploadUtils.DEFAULT_FILE_NAME_LENGTH)
        {
            throw new FileNameLengthLimitExceededException(FileUploadUtils.DEFAULT_FILE_NAME_LENGTH);
        }

        assertAllowed(file, allowedExtension);

        String fileName = useCustomNaming ? uuidFilename(file) : extractFilename(file);

        writeNewFile(baseDir, fileName, file);
        return getPathFileName(baseDir, fileName);
    }

    /**
     * 使用原始文件名保存业务附件，并为 PDF 生成标题回填为文件名的预览副本。
     * 输入：上传目录、文件和扩展名白名单。
     * 输出：原件静态资源路径，PDF 额外返回预览副本静态资源路径。
     * 约束：仅供业务附件接口显式调用；不会改变通用 upload 的历史命名行为。
     */
    public static final UploadedFile uploadOriginalNameWithPreview(String baseDir, MultipartFile file,
            String[] allowedExtension) throws FileSizeLimitExceededException, IOException,
            FileNameLengthLimitExceededException, InvalidExtensionException
    {
        return uploadOriginalNameWithPreview(baseDir, file, allowedExtension, true);
    }

    /**
     * 显式采用服务端 UUID 保存附件原件；显示名及 PDF 预览标题仍采用原始名称。
     * 只供需要唯一文件名的业务入口使用，保留原子写入、流大小限制及预览失败清理。
     */
    public static final UploadedFile uploadUuidNameWithPreview(String baseDir, MultipartFile file,
            String[] allowedExtension) throws FileSizeLimitExceededException, IOException,
            FileNameLengthLimitExceededException, InvalidExtensionException
    {
        if (Objects.requireNonNull(file.getOriginalFilename()).length() > DEFAULT_FILE_NAME_LENGTH)
            throw new FileNameLengthLimitExceededException(DEFAULT_FILE_NAME_LENGTH);
        assertAllowed(file, allowedExtension);
        String fileName = uuidFilename(file);
        writeNewFile(baseDir, fileName, file);
        try
        {
            String preview = createPdfPreviewFile(baseDir, fileName, file.getOriginalFilename(),
                    getAbsoluteFile(baseDir, fileName));
            return new UploadedFile(getPathFileName(baseDir, fileName), preview);
        }
        catch (IOException failure)
        {
            Files.deleteIfExists(SafeFilePaths.uploadFile(baseDir, fileName));
            throw failure;
        }
    }

    /**
     * 使用原始文件名保存业务附件，可由业务决定是否继续追加日期目录。
     */
    public static final UploadedFile uploadOriginalNameWithPreview(String baseDir, MultipartFile file,
            String[] allowedExtension, boolean useDatePath) throws FileSizeLimitExceededException, IOException,
            FileNameLengthLimitExceededException, InvalidExtensionException
    {
        int fileNameLength = Objects.requireNonNull(file.getOriginalFilename()).length();
        if (fileNameLength > FileUploadUtils.DEFAULT_FILE_NAME_LENGTH)
        {
            throw new FileNameLengthLimitExceededException(FileUploadUtils.DEFAULT_FILE_NAME_LENGTH);
        }
        assertAllowed(file, allowedExtension);
        String original = originalNameFilename(file, useDatePath);
        for (int attempt = 0; attempt < 100; attempt++)
        {
            String fileName = resolveAvailableOriginalNameFilename(baseDir, original);
            try { writeNewFile(baseDir, fileName, file); }
            catch (FileAlreadyExistsException concurrentUpload) { continue; }
            try
            {
                String previewFileName = createPdfPreviewFile(baseDir, fileName, file.getOriginalFilename(),
                        getAbsoluteFile(baseDir, fileName));
                return new UploadedFile(getPathFileName(baseDir, fileName), previewFileName);
            }
            catch (IOException failure)
            {
                Files.deleteIfExists(SafeFilePaths.uploadFile(baseDir, fileName));
                throw failure;
            }
        }
        throw new IOException("同名文件正在上传，请稍后重试");
    }

    /**
     * 使用原始文件名单份保存业务附件；同目录已有同名文件时直接失败，不生成预览副本或自动改名。
     */
    public static final UploadedFile uploadOriginalNameOnly(String baseDir, MultipartFile file,
            String[] allowedExtension, boolean useDatePath) throws FileSizeLimitExceededException, IOException,
            FileNameLengthLimitExceededException, InvalidExtensionException
    {
        int fileNameLength = Objects.requireNonNull(file.getOriginalFilename()).length();
        if (fileNameLength > FileUploadUtils.DEFAULT_FILE_NAME_LENGTH)
        {
            throw new FileNameLengthLimitExceededException(FileUploadUtils.DEFAULT_FILE_NAME_LENGTH);
        }
        assertAllowed(file, allowedExtension);
        String fileName = originalNameFilename(file, useDatePath);
        try { writeNewFile(baseDir, fileName, file); }
        catch (FileAlreadyExistsException duplicate) { throw new IOException("同名文件已存在"); }
        return new UploadedFile(getPathFileName(baseDir, fileName), "");
    }

    private static void writeNewFile(String baseDir, String fileName, MultipartFile file) throws IOException
    {
        Path target = SafeFilePaths.uploadFile(baseDir, fileName);
        boolean created = false;
        try (var input = file.getInputStream();
                var output = Files.newOutputStream(target, StandardOpenOption.CREATE_NEW,
                        StandardOpenOption.WRITE, LinkOption.NOFOLLOW_LINKS))
        {
            created = true;
            LimitedStreams.copy(input, output, DEFAULT_MAX_SIZE);
        }
        catch (IOException failure)
        {
            if (created) Files.deleteIfExists(SafeFilePaths.uploadFile(baseDir, fileName));
            throw failure;
        }
    }

    /**
     * 编码文件名(日期格式目录 + 原文件名 + 序列值 + 后缀)
     */
    public static final String extractFilename(MultipartFile file)
    {
        return StringUtils.format("{}/{}_{}.{}", DateUtils.datePath(), FilenameUtils.getBaseName(file.getOriginalFilename()), Seq.getId(Seq.uploadSeqType), getExtension(file));
    }

    /**
     * 编编码文件名(日期格式目录 + UUID + 后缀)
     */
    public static final String uuidFilename(MultipartFile file)
    {
        return StringUtils.format("{}/{}.{}", DateUtils.datePath(), IdUtils.fastSimpleUUID(), getExtension(file));
    }

    /**
     * 根据原件路径生成 PDF 预览副本路径；非 PDF 返回空字符串。
     */
    public static final String buildPdfPreviewFileName(String fileName)
    {
        String normalized = StringUtils.defaultString(fileName).replace('\\', '/');
        boolean resourcePath = normalized.startsWith(Constants.RESOURCE_PREFIX + "/");
        String relativePath = resourcePath ? normalized.substring((Constants.RESOURCE_PREFIX + "/").length()) : normalized;
        if (!"pdf".equalsIgnoreCase(FilenameUtils.getExtension(relativePath)))
        {
            return "";
        }
        int splitIndex = relativePath.lastIndexOf('/');
        String directory = splitIndex >= 0 ? relativePath.substring(0, splitIndex) : "";
        String name = splitIndex >= 0 ? relativePath.substring(splitIndex + 1) : relativePath;
        String previewPath = StringUtils.isBlank(directory)
                ? PDF_PREVIEW_DIR + "/" + name
                : directory + "/" + PDF_PREVIEW_DIR + "/" + name;
        return resourcePath ? Constants.RESOURCE_PREFIX + "/" + previewPath : previewPath;
    }

    private static String originalNameFilename(MultipartFile file, boolean useDatePath)
    {
        String originalFilename = FilenameUtils.getName(file.getOriginalFilename());
        if (StringUtils.isBlank(originalFilename) || originalFilename.contains(".."))
        {
            throw new IllegalArgumentException("文件名不合法");
        }
        String extension = getExtension(file);
        if (StringUtils.isBlank(FilenameUtils.getExtension(originalFilename)) && !StringUtils.isBlank(extension))
        {
            originalFilename = originalFilename + "." + extension;
        }
        return useDatePath ? StringUtils.format("{}/{}", DateUtils.datePath(), originalFilename) : originalFilename;
    }

    /**
     * 为业务附件选择可落盘的原名路径；同日目录已有同名文件时追加序号，避免跨单据物理文件撞名。
     */
    private static String resolveAvailableOriginalNameFilename(String baseDir, String fileName) throws IOException
    {
        if (!getAbsoluteFile(baseDir, fileName).exists())
        {
            return fileName;
        }
        String normalized = StringUtils.defaultString(fileName).replace('\\', '/');
        int splitIndex = normalized.lastIndexOf('/');
        String directory = splitIndex >= 0 ? normalized.substring(0, splitIndex) : "";
        String name = splitIndex >= 0 ? normalized.substring(splitIndex + 1) : normalized;
        String baseName = FilenameUtils.getBaseName(name);
        String extension = FilenameUtils.getExtension(name);
        for (int index = 1; index < 10000; index++)
        {
            String candidateName = baseName + "_" + index
                    + (StringUtils.isBlank(extension) ? "" : "." + extension);
            String candidate = StringUtils.isBlank(directory) ? candidateName : directory + "/" + candidateName;
            if (!getAbsoluteFile(baseDir, candidate).exists())
            {
                return candidate;
            }
        }
        String fallbackName = baseName + "_" + IdUtils.fastSimpleUUID()
                + (StringUtils.isBlank(extension) ? "" : "." + extension);
        return StringUtils.isBlank(directory) ? fallbackName : directory + "/" + fallbackName;
    }

    /**
     * 生成独立 PDF 预览副本并回填 Title；副本不保留加密设置，上传原件保持不变。
     */
    private static String createPdfPreviewFile(String baseDir, String fileName, String displayName, File sourceFile)
            throws IOException
    {
        String previewFileName = buildPdfPreviewFileName(fileName);
        if (StringUtils.isBlank(previewFileName))
        {
            return "";
        }
        File previewFile = getAbsoluteFile(baseDir, previewFileName);
        if (previewFile.exists())
        {
            previewFileName = resolveAvailableOriginalNameFilename(baseDir, previewFileName);
            previewFile = getAbsoluteFile(baseDir, previewFileName);
        }
        try (PDDocument document = PDDocument.load(sourceFile))
        {
            // 可直接打开的 PDF 仍可能带权限加密；另存预览副本前需显式移除其加密字典。
            document.setAllSecurityToBeRemoved(true);
            PDDocumentInformation information = document.getDocumentInformation();
            if (information == null)
            {
                information = new PDDocumentInformation();
            }
            information.setTitle(FilenameUtils.getName(StringUtils.defaultIfBlank(displayName, fileName)));
            document.setDocumentInformation(information);
            boolean created = false;
            try (var output = Files.newOutputStream(previewFile.toPath(), StandardOpenOption.CREATE_NEW,
                    StandardOpenOption.WRITE, LinkOption.NOFOLLOW_LINKS))
            {
                created = true;
                document.save(output);
            }
            catch (IOException failure)
            {
                if (created) Files.deleteIfExists(SafeFilePaths.uploadFile(baseDir, previewFileName));
                throw failure;
            }
        }
        catch (IOException e)
        {
            throw new IOException("PDF预览副本生成失败，请检查文件是否受保护或已损坏", e);
        }
        return getPathFileName(baseDir, previewFileName);
    }

    public static final File getAbsoluteFile(String uploadDir, String fileName) throws IOException
    {
        return SafeFilePaths.uploadFile(uploadDir, fileName).toFile();
    }

    public static final String getPathFileName(String uploadDir, String fileName) throws IOException
    {
        int dirLastIndex = LiangYuConfig.getProfile().length() + 1;
        String currentDir = StringUtils.substring(uploadDir, dirLastIndex);
        return Constants.RESOURCE_PREFIX + "/" + currentDir + "/" + fileName;
    }

    /**
     * 文件大小校验
     *
     * @param file 上传的文件
     * @return
     * @throws FileSizeLimitExceededException 如果超出最大大小
     * @throws InvalidExtensionException
     */
    public static final void assertAllowed(MultipartFile file, String[] allowedExtension)
            throws FileSizeLimitExceededException, InvalidExtensionException
    {
        long size = file.getSize();
        if (size > DEFAULT_MAX_SIZE)
        {
            throw new FileSizeLimitExceededException(DEFAULT_MAX_SIZE / 1024 / 1024);
        }

        String fileName = file.getOriginalFilename();
        String extension = getExtension(file);
        if (allowedExtension != null && !isAllowedExtension(extension, allowedExtension))
        {
            if (allowedExtension == MimeTypeUtils.IMAGE_EXTENSION)
            {
                throw new InvalidExtensionException.InvalidImageExtensionException(allowedExtension, extension,
                        fileName);
            }
            else if (allowedExtension == MimeTypeUtils.FLASH_EXTENSION)
            {
                throw new InvalidExtensionException.InvalidFlashExtensionException(allowedExtension, extension,
                        fileName);
            }
            else if (allowedExtension == MimeTypeUtils.MEDIA_EXTENSION)
            {
                throw new InvalidExtensionException.InvalidMediaExtensionException(allowedExtension, extension,
                        fileName);
            }
            else if (allowedExtension == MimeTypeUtils.VIDEO_EXTENSION)
            {
                throw new InvalidExtensionException.InvalidVideoExtensionException(allowedExtension, extension,
                        fileName);
            }
            else
            {
                throw new InvalidExtensionException(allowedExtension, extension, fileName);
            }
        }
    }

    /**
     * 判断MIME类型是否是允许的MIME类型
     *
     * @param extension
     * @param allowedExtension
     * @return
     */
    public static final boolean isAllowedExtension(String extension, String[] allowedExtension)
    {
        for (String str : allowedExtension)
        {
            if (str.equalsIgnoreCase(extension))
            {
                return true;
            }
        }
        return false;
    }

    /**
     * 获取文件名的后缀
     * 
     * @param file 表单文件
     * @return 后缀名
     */
    public static final String getExtension(MultipartFile file)
    {
        String extension = FilenameUtils.getExtension(file.getOriginalFilename());
        if (StringUtils.isEmpty(extension))
        {
            extension = MimeTypeUtils.getExtension(Objects.requireNonNull(file.getContentType()));
        }
        return extension;
    }

    /**
     * 上传结果快照：fileName 指向原件，previewFileName 在业务需要 PDF 预览副本时返回，否则为空。
     */
    public static class UploadedFile
    {
        private final String fileName;

        private final String previewFileName;

        public UploadedFile(String fileName, String previewFileName)
        {
            this.fileName = fileName;
            this.previewFileName = previewFileName;
        }

        public String getFileName()
        {
            return fileName;
        }

        public String getPreviewFileName()
        {
            return previewFileName;
        }
    }
}
