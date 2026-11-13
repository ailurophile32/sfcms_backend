package com.liangyu.system.service.impl;

import com.alibaba.fastjson2.JSONArray;
import com.alibaba.fastjson2.JSONObject;
import com.liangyu.common.config.LiangYuConfig;
import com.liangyu.common.exception.ServiceException;
import com.liangyu.common.utils.file.SafeFilePaths;
import com.liangyu.common.utils.file.LimitedStreams;
import com.liangyu.system.domain.SfKnowledgeAttachment;
import com.liangyu.system.domain.SfKnowledgeDocument;
import com.liangyu.system.domain.SfKnowledgeRevision;
import com.liangyu.system.domain.dto.SfKnowledgeActor;
import com.liangyu.system.mapper.SfKnowledgeAttachmentMapper;
import com.liangyu.system.mapper.SfKnowledgeDocumentMapper;
import com.liangyu.system.mapper.SfKnowledgeRevisionMapper;
import com.liangyu.system.service.ISfKnowledgeAttachmentService;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;
import javax.imageio.ImageIO;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

/**
 * 知识库私有附件服务实现。
 *
 * 功能职责：在公开 profile 根目录之外保存私有文件，并用数据库绑定状态隔离临时文件和业务附件。
 * 约束：前端文件名、MIME 和大小均不可信，保存前必须以服务器读取结果和文件头复核。
 */
@Slf4j
@Service
public class SfKnowledgeAttachmentServiceImpl implements ISfKnowledgeAttachmentService
{
    private static final long MAX_FILE_SIZE = 10L * 1024 * 1024;
    private static final long MAX_TOTAL_SIZE = 100L * 1024 * 1024;
    private static final int MAX_FILE_COUNT = 20;
    private static final int TEMP_RETENTION_HOURS = 24;
    private static final Set<String> ALLOWED_EXTENSIONS = Set.of(
            "pdf", "doc", "docx", "xls", "xlsx", "ppt", "pptx", "jpg", "jpeg", "png");

    private final SfKnowledgeAttachmentMapper attachmentMapper;
    private final SfKnowledgeDocumentMapper documentMapper;
    private final SfKnowledgeRevisionMapper revisionMapper;

    public SfKnowledgeAttachmentServiceImpl(SfKnowledgeAttachmentMapper attachmentMapper,
            SfKnowledgeDocumentMapper documentMapper, SfKnowledgeRevisionMapper revisionMapper)
    {
        this.attachmentMapper = attachmentMapper;
        this.documentMapper = documentMapper;
        this.revisionMapper = revisionMapper;
    }

    /**
     * 上传临时附件并只保存服务端可信元数据。
     *
     * @param file 浏览器提交文件
     * @param description 附件说明
     * @param actor 当前登录操作人
     * @return 未绑定附件记录，不包含物理路径
     */
    @Override
    @Transactional
    public SfKnowledgeAttachment uploadTemporary(MultipartFile file, String description, SfKnowledgeActor actor)
    {
        validateUpload(file);
        String originalName = safeOriginalName(file.getOriginalFilename());
        String extension = extensionOf(originalName);
        String storageName = UUID.randomUUID() + "." + extension;
        LocalDate now = LocalDate.now();
        Path relative = Path.of(String.valueOf(now.getYear()), String.format("%02d", now.getMonthValue()), storageName);
        String physicalPath = relative.toString().replace('\\', '/');
        boolean created = false;
        long storedSize;
        String storedMime;
        try
        {
            Path target = resolvePrivatePath(physicalPath, true);
            try (InputStream input = file.getInputStream();
                    var output = Files.newOutputStream(target, StandardOpenOption.CREATE_NEW,
                            StandardOpenOption.WRITE, LinkOption.NOFOLLOW_LINKS))
            {
                created = true;
                LimitedStreams.copy(input, output, MAX_FILE_SIZE);
            }
            storedSize = Files.size(target);
            if (storedSize <= 0 || storedSize > MAX_FILE_SIZE)
            {
                throw new ServiceException("单个附件不能为空且不能超过10MB");
            }
            validateStoredContent(target, extension);
            storedMime = detectStoredMime(target, extension);
        }
        catch (Exception exception)
        {
            if (created) deleteQuietly(physicalPath);
            throw new ServiceException("附件保存失败，请检查文件内容后重试");
        }

        SfKnowledgeAttachment attachment = new SfKnowledgeAttachment();
        attachment.setOriginalName(originalName);
        attachment.setStorageName(storageName);
        attachment.setPhysicalPath(physicalPath);
        attachment.setExtension(extension);
        attachment.setMimeType(storedMime);
        attachment.setFileSize(storedSize);
        attachment.setDescription(trimToNull(description));
        attachment.setBindStatus(0);
        attachment.setUploadedById(actor.userId());
        attachment.setUploadedByName(actor.displayName());
        attachment.setCreateBy(actor.username());
        attachment.setDelFlag("0");
        try
        {
            attachmentMapper.insertKnowledgeAttachment(attachment);
        }
        catch (RuntimeException exception)
        {
            deleteQuietly(physicalPath);
            throw exception;
        }
        return attachment;
    }

    /**
     * 在文档保存事务中切换当前附件集合。
     *
     * 只允许复用当前文档附件或绑定当前用户上传的临时附件，避免猜测附件 ID 越权绑定。
     */
    @Override
    public List<SfKnowledgeAttachment> replaceCurrentAttachments(Long documentId, List<Long> attachmentIds,
            SfKnowledgeActor actor)
    {
        List<Long> requestedIds = normalizeIds(attachmentIds);
        if (requestedIds.size() > MAX_FILE_COUNT)
        {
            throw new ServiceException("每篇文档最多上传20个附件");
        }
        List<SfKnowledgeAttachment> requested = requestedIds.isEmpty()
                ? List.of() : attachmentMapper.selectAttachmentsByIds(requestedIds);
        if (requested.size() != requestedIds.size())
        {
            throw new ServiceException("附件不存在或已失效，请重新选择");
        }
        long totalSize = 0L;
        Set<String> names = new HashSet<>();
        for (SfKnowledgeAttachment attachment : requested)
        {
            boolean currentDocumentAttachment = documentId.equals(attachment.getDocumentId())
                    && Integer.valueOf(1).equals(attachment.getBindStatus()) && "0".equals(attachment.getDelFlag());
            boolean ownedTemporaryAttachment = attachment.getDocumentId() == null
                    && Integer.valueOf(0).equals(attachment.getBindStatus()) && "0".equals(attachment.getDelFlag())
                    && actor.userId().equals(attachment.getUploadedById());
            if (!currentDocumentAttachment && !ownedTemporaryAttachment)
            {
                throw new ServiceException("附件不属于当前文档或当前编辑会话");
            }
            String normalizedName = attachment.getOriginalName().toLowerCase(Locale.ROOT);
            if (!names.add(normalizedName))
            {
                throw new ServiceException("同一文档不允许存在同名附件：" + attachment.getOriginalName());
            }
            totalSize += attachment.getFileSize();
        }
        if (totalSize > MAX_TOTAL_SIZE)
        {
            throw new ServiceException("每篇文档附件总大小不能超过100MB");
        }

        attachmentMapper.retireCurrentAttachments(documentId, requestedIds, actor.username());
        for (SfKnowledgeAttachment attachment : requested)
        {
            if (Integer.valueOf(0).equals(attachment.getBindStatus()))
            {
                if (attachmentMapper.bindAttachment(attachment.getAttachmentId(), documentId, actor.username()) != 1)
                {
                    throw new ServiceException("附件绑定状态已变化，请刷新后重试");
                }
            }
        }
        return attachmentMapper.selectCurrentAttachments(documentId);
    }

    @Override
    public List<SfKnowledgeAttachment> selectCurrentAttachments(Long documentId)
    {
        return attachmentMapper.selectCurrentAttachments(documentId);
    }

    @Override
    @Transactional
    public void cancelTemporary(Long attachmentId, SfKnowledgeActor actor)
    {
        SfKnowledgeAttachment attachment = attachmentMapper.selectKnowledgeAttachmentById(attachmentId);
        if (attachment == null || !Integer.valueOf(0).equals(attachment.getBindStatus())
                || !actor.userId().equals(attachment.getUploadedById()) || !"0".equals(attachment.getDelFlag()))
        {
            throw new ServiceException("临时附件不存在或无权取消");
        }
        if (attachmentMapper.retireTemporaryAttachment(attachmentId, actor.userId(), actor.username()) != 1)
        {
            throw new ServiceException("临时附件状态已变化");
        }
        if (deleteQuietly(attachment.getPhysicalPath()))
        {
            attachmentMapper.deleteTemporaryAttachment(attachmentId);
        }
    }

    /**
     * 读取私有附件前重新校验文档状态、当前引用或历史修订引用。
     */
    @Override
    public AttachmentContent loadContent(Long documentId, Long attachmentId, Integer revisionNo,
            boolean preview, SfKnowledgeActor actor)
    {
        int operationType = preview ? 0 : 1;
        try
        {
            SfKnowledgeDocument document = documentMapper.selectKnowledgeDocumentById(documentId);
            if (document == null)
            {
                throw new ServiceException("知识文档不存在或已删除");
            }
            SfKnowledgeAttachment attachment = attachmentMapper.selectKnowledgeAttachmentById(attachmentId);
            if (attachment == null || !documentId.equals(attachment.getDocumentId())
                    || !isReferenced(documentId, attachmentId, revisionNo))
            {
                throw new ServiceException("附件不属于当前文档或指定修订");
            }
            boolean pdf = "pdf".equals(attachment.getExtension());
            if (preview && !pdf)
            {
                throw new ServiceException("该文件类型暂不支持在线预览，请下载后查看");
            }
            Path path = resolvePrivatePath(attachment.getPhysicalPath(), false);
            Path root = SafeFilePaths.profileParent();
            path = SafeFilePaths.existingFile(root, root.relativize(path).toString());
            byte[] bytes;
            try (var input = Files.newInputStream(path, LinkOption.NOFOLLOW_LINKS))
            {
                bytes = LimitedStreams.limit(input, MAX_FILE_SIZE).readAllBytes();
            }
            attachmentMapper.insertAccessAudit(documentId, revisionNo, attachmentId, actor.userId(),
                    actor.displayName(), operationType, 0, "成功");
            return new AttachmentContent(bytes, attachment.getOriginalName(), attachment.getMimeType(), pdf);
        }
        catch (ServiceException exception)
        {
            attachmentMapper.insertAccessAudit(documentId, revisionNo, attachmentId, actor.userId(),
                    actor.displayName(), operationType, 1, limitMessage(exception.getMessage()));
            throw exception;
        }
        catch (IOException exception)
        {
            attachmentMapper.insertAccessAudit(documentId, revisionNo, attachmentId, actor.userId(),
                    actor.displayName(), operationType, 1, "文件读取失败");
            throw new ServiceException("附件读取失败，请联系管理员");
        }
    }

    /**
     * 清理过期临时文件；数据库记录保留软删除痕迹，只有未绑定物理文件允许删除。
     */
    @Override
    @Transactional
    public int cleanupExpiredTemporaryAttachments()
    {
        List<SfKnowledgeAttachment> expired = attachmentMapper.selectExpiredTemporaryAttachments(TEMP_RETENTION_HOURS);
        int cleaned = 0;
        for (SfKnowledgeAttachment attachment : expired)
        {
            boolean retired = !"0".equals(attachment.getDelFlag())
                    || attachmentMapper.retireTemporaryAttachment(attachment.getAttachmentId(),
                            attachment.getUploadedById(), "system") == 1;
            if (retired && deleteQuietly(attachment.getPhysicalPath()))
            {
                attachmentMapper.deleteTemporaryAttachment(attachment.getAttachmentId());
                cleaned++;
            }
        }
        return cleaned;
    }

    private boolean isReferenced(Long documentId, Long attachmentId, Integer revisionNo)
    {
        if (revisionNo == null)
        {
            return attachmentMapper.selectCurrentAttachments(documentId).stream()
                    .anyMatch(item -> attachmentId.equals(item.getAttachmentId()));
        }
        SfKnowledgeRevision revision = revisionMapper.selectKnowledgeRevision(documentId, revisionNo);
        if (revision == null)
        {
            return false;
        }
        JSONArray attachments = JSONObject.parseObject(revision.getSnapshotJson()).getJSONArray("attachments");
        if (attachments == null)
        {
            return false;
        }
        return attachments.stream().map(JSONObject.class::cast)
                .anyMatch(item -> attachmentId.equals(item.getLong("attachmentId")));
    }

    private void validateUpload(MultipartFile file)
    {
        if (file == null || file.isEmpty() || file.getSize() <= 0)
        {
            throw new ServiceException("附件不能为空");
        }
        if (file.getSize() > MAX_FILE_SIZE)
        {
            throw new ServiceException("单个附件不能超过10MB");
        }
        String originalName = safeOriginalName(file.getOriginalFilename());
        String extension = extensionOf(originalName);
        if (!ALLOWED_EXTENSIONS.contains(extension))
        {
            throw new ServiceException("不支持该附件格式");
        }
        String mime = file.getContentType();
        if (mime != null && !mime.isBlank() && !"application/octet-stream".equalsIgnoreCase(mime)
                && !mimeMatchesExtension(mime, extension))
        {
            throw new ServiceException("附件 MIME 类型与扩展名不一致");
        }
    }

    private void validateStoredContent(Path path, String extension) throws IOException
    {
        byte[] header;
        try (var input = Files.newInputStream(SafeFilePaths.existingFile(SafeFilePaths.profileParent(),
                SafeFilePaths.profileParent().relativize(path).toString()), LinkOption.NOFOLLOW_LINKS))
        {
            header = input.readNBytes(8);
        }
        boolean valid = switch (extension)
        {
            case "pdf" -> startsWith(header, "%PDF-".getBytes());
            case "doc", "xls", "ppt" -> startsWith(header,
                    new byte[] {(byte) 0xD0, (byte) 0xCF, 0x11, (byte) 0xE0, (byte) 0xA1, (byte) 0xB1, 0x1A, (byte) 0xE1});
            case "docx", "xlsx", "pptx" -> startsWith(header, new byte[] {0x50, 0x4B, 0x03, 0x04});
            case "jpg", "jpeg", "png" -> isReadableImage(path);
            default -> false;
        };
        if (!valid)
        {
            throw new ServiceException("附件内容与扩展名不一致或文件已损坏");
        }
        if (startsWith(header, new byte[] {0x4D, 0x5A}))
        {
            throw new ServiceException("禁止上传可执行文件");
        }
    }

    private boolean isReadableImage(Path path) throws IOException
    {
        BufferedImage image = ImageIO.read(path.toFile());
        return image != null && image.getWidth() > 0 && image.getHeight() > 0;
    }

    private boolean mimeMatchesExtension(String mime, String extension)
    {
        String normalized = mime.toLowerCase(Locale.ROOT);
        return switch (extension)
        {
            case "pdf" -> normalized.equals("application/pdf");
            case "doc" -> normalized.contains("msword") || normalized.contains("oleobject");
            case "docx" -> normalized.contains("wordprocessingml");
            case "xls" -> normalized.contains("ms-excel") || normalized.contains("oleobject");
            case "xlsx" -> normalized.contains("spreadsheetml");
            case "ppt" -> normalized.contains("ms-powerpoint") || normalized.contains("oleobject");
            case "pptx" -> normalized.contains("presentationml");
            case "jpg", "jpeg" -> normalized.equals("image/jpeg");
            case "png" -> normalized.equals("image/png");
            default -> false;
        };
    }

    private String normalizeMime(String mime, String extension)
    {
        if (mime != null && !mime.isBlank() && !"application/octet-stream".equalsIgnoreCase(mime))
        {
            return mime;
        }
        return switch (extension)
        {
            case "pdf" -> "application/pdf";
            case "doc" -> "application/msword";
            case "docx" -> "application/vnd.openxmlformats-officedocument.wordprocessingml.document";
            case "xls" -> "application/vnd.ms-excel";
            case "xlsx" -> "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet";
            case "ppt" -> "application/vnd.ms-powerpoint";
            case "pptx" -> "application/vnd.openxmlformats-officedocument.presentationml.presentation";
            case "jpg", "jpeg" -> "image/jpeg";
            case "png" -> "image/png";
            default -> "application/octet-stream";
        };
    }

    /** 使用服务器文件探测结果记录 MIME；探测不到时回退到已校验扩展名的标准 MIME。 */
    private String detectStoredMime(Path path, String extension) throws IOException
    {
        String detected = Files.probeContentType(path);
        if (detected != null && !detected.isBlank() && !mimeMatchesExtension(detected, extension))
        {
            throw new ServiceException("服务器检测到的附件 MIME 类型与扩展名不一致");
        }
        return normalizeMime(detected, extension);
    }

    private Path privateRoot()
    {
        String configuredPath = LiangYuConfig.getKnowledgeBasePrivatePath();
        if (configuredPath == null || configuredPath.isBlank())
        {
            throw new ServiceException("未配置知识库私有附件存储路径");
        }
        Path root = Path.of(configuredPath).toAbsolutePath().normalize();
        Path publicProfile = Path.of(LiangYuConfig.getProfile()).toAbsolutePath().normalize();
        if (root.startsWith(publicProfile))
        {
            throw new ServiceException("知识库私有附件路径不能位于公开 profile 目录内");
        }
        return root;
    }

    private Path resolvePrivatePath(String relativePath, boolean writable) throws IOException
    {
        Path root = privateRoot();
        String name = root.getFileName() + "/" + (relativePath == null ? "" : relativePath);
        return writable ? SafeFilePaths.writableFile(SafeFilePaths.profileParent(), name)
                : SafeFilePaths.deletableFile(SafeFilePaths.profileParent(), name);
    }

    private String safeOriginalName(String originalName)
    {
        try
        {
            String name = originalName == null ? "" : Path.of(originalName).getFileName().toString().trim();
            if (name.isEmpty() || name.length() > 100 || name.contains(".."))
            {
                throw new ServiceException("附件文件名不能为空且不能超过100个字符");
            }
            return name;
        }
        catch (ServiceException exception)
        {
            throw exception;
        }
        catch (RuntimeException exception)
        {
            throw new ServiceException("附件文件名包含非法字符");
        }
    }

    private String extensionOf(String name)
    {
        int index = name.lastIndexOf('.');
        if (index <= 0 || index == name.length() - 1)
        {
            throw new ServiceException("附件缺少有效扩展名");
        }
        // 只返回编译期固定字面量，切断原始文件名到服务端存储路径的数据流。
        return switch (name.substring(index + 1).toLowerCase(Locale.ROOT))
        {
            case "pdf" -> "pdf";
            case "doc" -> "doc";
            case "docx" -> "docx";
            case "xls" -> "xls";
            case "xlsx" -> "xlsx";
            case "ppt" -> "ppt";
            case "pptx" -> "pptx";
            case "jpg" -> "jpg";
            case "jpeg" -> "jpeg";
            case "png" -> "png";
            default -> throw new ServiceException("不支持该附件格式");
        };
    }

    private boolean startsWith(byte[] content, byte[] prefix)
    {
        if (content.length < prefix.length)
        {
            return false;
        }
        for (int index = 0; index < prefix.length; index++)
        {
            if (content[index] != prefix[index])
            {
                return false;
            }
        }
        return true;
    }

    private List<Long> normalizeIds(List<Long> values)
    {
        if (values == null || values.isEmpty())
        {
            return new ArrayList<>();
        }
        List<Long> result = values.stream().filter(value -> value != null && value > 0).distinct().toList();
        if (result.size() != values.size())
        {
            throw new ServiceException("附件列表包含空值或重复项");
        }
        return result;
    }

    private String trimToNull(String value)
    {
        String trimmed = value == null ? null : value.trim();
        return trimmed == null || trimmed.isEmpty() ? null : trimmed;
    }

    private String limitMessage(String message)
    {
        if (message == null)
        {
            return "失败";
        }
        return message.length() <= 500 ? message : message.substring(0, 500);
    }

    private boolean deleteQuietly(String relativePath)
    {
        try
        {
            Files.deleteIfExists(resolvePrivatePath(relativePath, false));
            return true;
        }
        catch (Exception exception)
        {
            log.warn("知识库临时附件物理清理失败", exception);
            return false;
        }
    }
}
