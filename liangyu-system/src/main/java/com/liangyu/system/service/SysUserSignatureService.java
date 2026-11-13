package com.liangyu.system.service;

import com.liangyu.common.exception.ServiceException;
import com.liangyu.common.core.domain.entity.SysUser;
import com.liangyu.common.utils.file.SafeFilePaths;
import com.liangyu.system.mapper.SysUserMapper;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.util.Base64;
import java.util.Iterator;
import java.util.UUID;
import javax.imageio.ImageIO;
import javax.imageio.ImageReader;
import javax.imageio.stream.ImageInputStream;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

/**
 * 管理用户私有电子签名文件。
 *
 * 文件位于 profile/electronicSignature，数据库只保存随机文件名；所有读写都再次校验路径边界。
 */
@Service
public class SysUserSignatureService
{
    private static final String PNG_DATA_URL_PREFIX = "data:image/png;base64,";
    private static final int MAX_SIGNATURE_BYTES = 500 * 1024;
    private static final int MAX_SIGNATURE_WIDTH = 4096;
    private static final int MAX_SIGNATURE_HEIGHT = 2048;
    private static final long MAX_SIGNATURE_PIXELS = (long) MAX_SIGNATURE_WIDTH * MAX_SIGNATURE_HEIGHT;
    private static final byte[] PNG_MAGIC = new byte[] {
        (byte) 0x89, 0x50, 0x4e, 0x47, 0x0d, 0x0a, 0x1a, 0x0a
    };

    @Autowired
    private SysUserMapper userMapper;

    /** 兼容旧版前端提交的 Base64 PNG。 */
    public void updateCurrentUserSignature(Long userId, String signatureDataUrl)
    {
        saveCurrentUserSignature(userId, decodeAndValidate(signatureDataUrl));
    }

    /** 保存新版前端提交的 PNG 文件。 */
    public void updateCurrentUserSignature(Long userId, MultipartFile signatureFile)
    {
        if (signatureFile == null || signatureFile.isEmpty())
        {
            throw new ServiceException("电子签名不能为空");
        }
        if (signatureFile.getSize() > MAX_SIGNATURE_BYTES)
        {
            throw new ServiceException("电子签名图片不能超过 500KB");
        }
        try
        {
            saveCurrentUserSignature(userId, validatePng(signatureFile.getBytes()));
        }
        catch (IOException exception)
        {
            throw new ServiceException("电子签名图片读取失败，请重新上传");
        }
    }

    /** 保存当前登录用户的新签名，数据库成功更新后再删除旧文件。 */
    private void saveCurrentUserSignature(Long userId, byte[] imageBytes)
    {
        if (userId == null)
        {
            throw new ServiceException("无法识别当前登录用户");
        }
        String fileName = UUID.randomUUID() + ".png";
        Path target = null;
        Path temporary = null;
        SysUser current = userMapper.selectUserById(userId);
        if (current == null || !"0".equals(current.getDelFlag()))
        {
            throw new ServiceException("当前用户不存在或已失效");
        }

        try
        {
            target = signatureFile(fileName, false, true);
            temporary = signatureFile(fileName + ".tmp", false, true);
            Files.write(temporary, imageBytes, StandardOpenOption.CREATE_NEW, StandardOpenOption.WRITE,
                    LinkOption.NOFOLLOW_LINKS);
            moveSafely(temporary, target);
            if (userMapper.updateUserSignature(userId, fileName) != 1)
            {
                deleteQuietly(target);
                throw new ServiceException("电子签名保存失败，请重试");
            }
            Path oldFile = resolveStoredSignature(current.getSignatureFileName());
            if (oldFile != null && !oldFile.equals(target))
            {
                deleteQuietly(oldFile);
            }
        }
        catch (ServiceException exception)
        {
            deleteQuietly(temporary);
            throw exception;
        }
        catch (IOException exception)
        {
            deleteQuietly(temporary);
            deleteQuietly(target);
            throw new ServiceException("电子签名文件保存失败，请联系管理员");
        }
        catch (RuntimeException exception)
        {
            deleteQuietly(temporary);
            deleteQuietly(target);
            throw exception;
        }
    }

    /** 返回当前用户可读取的签名文件；未设置、越界或文件丢失时返回 null。 */
    public Path findCurrentUserSignature(Long userId)
    {
        SysUser user = userId == null ? null : userMapper.selectUserById(userId);
        return user == null ? null : resolveStoredSignature(user.getSignatureFileName());
    }

    /** 仅将数据库中的随机文件标识解析到私有目录，优先新目录并兼容历史目录。 */
    public Path resolveStoredSignature(String fileName)
    {
        if (fileName == null || fileName.isBlank() || !fileName.endsWith(".png"))
        {
            return null;
        }
        for (boolean legacy : new boolean[] { false, true })
        {
            try
            {
                Path file = signatureFile(fileName, legacy, false);
                if (Files.isRegularFile(file, LinkOption.NOFOLLOW_LINKS)) return file;
            }
            catch (IOException | ServiceException | IllegalArgumentException ignored)
            {
                // 缺失或不安全的存量签名按未设置处理，仍兼容历史私有目录。
            }
        }
        return null;
    }

    private byte[] decodeAndValidate(String dataUrl)
    {
        if (dataUrl == null || !dataUrl.startsWith(PNG_DATA_URL_PREFIX))
        {
            throw new ServiceException("电子签名必须是 PNG 图片");
        }
        byte[] bytes;
        try
        {
            bytes = Base64.getDecoder().decode(dataUrl.substring(PNG_DATA_URL_PREFIX.length()));
        }
        catch (IllegalArgumentException exception)
        {
            throw new ServiceException("电子签名 Base64 数据无效");
        }
        return validatePng(bytes);
    }

    private byte[] validatePng(byte[] bytes)
    {
        if (bytes == null || bytes.length == 0)
        {
            throw new ServiceException("电子签名不能为空");
        }
        if (bytes.length > MAX_SIGNATURE_BYTES)
        {
            throw new ServiceException("电子签名图片不能超过 500KB");
        }
        for (int index = 0; index < PNG_MAGIC.length; index++)
        {
            if (bytes.length <= index || bytes[index] != PNG_MAGIC[index])
            {
                throw new ServiceException("电子签名图片内容不是有效 PNG");
            }
        }
        try (ImageInputStream input = ImageIO.createImageInputStream(new ByteArrayInputStream(bytes)))
        {
            Iterator<ImageReader> readers = ImageIO.getImageReaders(input);
            if (!readers.hasNext())
            {
                throw new ServiceException("电子签名图片内容无效");
            }
            ImageReader reader = readers.next();
            try
            {
                reader.setInput(input, true, true);
                int width = reader.getWidth(0);
                int height = reader.getHeight(0);
                long pixels = (long) width * height;
                if (width <= 0 || height <= 0 || width > MAX_SIGNATURE_WIDTH || height > MAX_SIGNATURE_HEIGHT
                    || pixels > MAX_SIGNATURE_PIXELS)
                {
                    throw new ServiceException("电子签名图片尺寸无效");
                }
                BufferedImage image = reader.read(0);
                if (image == null)
                {
                    throw new ServiceException("电子签名图片内容无效");
                }
            }
            finally
            {
                reader.dispose();
            }
        }
        catch (IOException exception)
        {
            throw new ServiceException("电子签名图片内容无效");
        }
        return bytes;
    }

    /** 新目录以 profile 为根；历史 signatures 目录以 profile 的受信父目录为根。 */
    private Path signatureFile(String fileName, boolean legacy, boolean writable) throws IOException
    {
        Path root = legacy ? SafeFilePaths.profileParent() : SafeFilePaths.profileRoot();
        String relative = (legacy ? "signatures/" : "electronicSignature/") + SafeFilePaths.fileName(fileName);
        return writable ? SafeFilePaths.writableFile(root, relative) : SafeFilePaths.deletableFile(root, relative);
    }

    private void moveSafely(Path source, Path target) throws IOException
    {
        try
        {
            Files.move(source, target, StandardCopyOption.ATOMIC_MOVE);
        }
        catch (AtomicMoveNotSupportedException exception)
        {
            Files.move(source, target);
        }
    }

    private void deleteQuietly(Path file)
    {
        if (file == null)
        {
            return;
        }
        try
        {
            boolean legacy = file.getParent().equals(SafeFilePaths.profileParent().resolve("signatures"));
            Path checked = signatureFile(file.getFileName().toString(), legacy, false);
            if (checked.equals(file.toAbsolutePath().normalize())) Files.deleteIfExists(checked);
        }
        catch (IOException | RuntimeException ignored)
        {
            // 新文件清理失败不覆盖原始业务错误，运维可按随机临时文件名清理。
        }
    }
}
