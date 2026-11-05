package com.liangyu.common.utils.file;

import com.alibaba.fastjson2.JSONObject;
import com.liangyu.common.config.LiangYuConfig;
import com.liangyu.common.exception.ServiceException;
import com.liangyu.common.utils.uuid.IdUtils;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.Iterator;
import javax.imageio.ImageIO;
import javax.imageio.ImageReadParam;
import javax.imageio.ImageReader;
import javax.imageio.stream.ImageInputStream;
import org.springframework.web.multipart.MultipartFile;

/** 现场照片的原件、缩略图和受限路径校验；不修改通用文档上传行为。 */
public final class PhotoAttachmentUtils
{
    private static final String PREFIX = "/profile/upload/logistics-photos/";
    private static final String[] EXTENSIONS = { "jpg", "jpeg", "png" };

    private PhotoAttachmentUtils() { }

    /** 校验真实图片格式，独立保存原件和缩略图，返回可直接写入表单的附件元数据。 */
    public static JSONObject upload(MultipartFile file) throws Exception
    {
        return upload(file, Path.of(LiangYuConfig.getUploadPath(), "logistics-photos"), null);
    }

    /** 业务专属上传复用图片解码与缩略图；目录和不含扩展名的名称只能由业务服务生成。 */
    public static JSONObject upload(MultipartFile file, Path baseDirectory, String businessName) throws Exception
    {
        return upload(file, baseDirectory, businessName, true);
    }

    /** 原图存储可关闭缩略图；现有调用默认继续生成预览图，不改变其它模块行为。 */
    public static JSONObject upload(MultipartFile file, Path baseDirectory, String businessName, boolean createThumbnail) throws Exception
    {
        if (file == null || file.isEmpty()) throw new ServiceException("请选择需要上传的图片");
        if (file.getSize() > 10 * 1024 * 1024) throw new ServiceException("图片不能超过10MB");
        FileUploadUtils.assertAllowed(file, EXTENSIONS);
        BufferedImage image;
        String extension;
        // 按需抽样解码，避免四张高像素原图并发时把整幅位图装入 JVM 堆。
        try (java.io.InputStream source = file.getInputStream();
                ImageInputStream input = ImageIO.createImageInputStream(source))
        {
            Iterator<ImageReader> readers = ImageIO.getImageReaders(input);
            if (!readers.hasNext()) throw new ServiceException("图片已损坏或格式不支持");
            ImageReader reader = readers.next();
            try
            {
                reader.setInput(input, true, true);
                String format = reader.getFormatName();
                if (!"JPEG".equalsIgnoreCase(format) && !"PNG".equalsIgnoreCase(format))
                    throw new ServiceException("仅支持 JPG、JPEG、PNG 图片");
                extension = "PNG".equalsIgnoreCase(format) ? ".png" : ".jpg";
                int width = reader.getWidth(0);
                int height = reader.getHeight(0);
                if (width <= 0 || height <= 0 || (long) width * height > 100_000_000L)
                    throw new ServiceException("图片尺寸过大或不合法");
                ImageReadParam param = reader.getDefaultReadParam();
                int sample = Math.max(1, Math.max(width, height) / 800);
                param.setSourceSubsampling(sample, sample, 0, 0);
                image = reader.read(0, param);
                if (image == null) throw new ServiceException("图片无法解码");
            }
            finally { reader.dispose(); }
        }
        String uid = IdUtils.fastSimpleUUID();
        Path uploadBase = Path.of(LiangYuConfig.getUploadPath()).toAbsolutePath().normalize();
        Path directory = baseDirectory.toAbsolutePath().normalize().resolve(uid);
        if (!directory.startsWith(uploadBase)) throw new ServiceException("图片上传目录不合法");
        String original = null;
        Path thumbnail = directory.resolve(businessName == null ? uid + "_thumb.jpg" : "thumbnail.jpg");
        try
        {
            if (businessName == null)
            {
                original = FileUploadUtils.uploadOriginalNameOnly(directory.toString(), file, EXTENSIONS, false)
                        .getFileName().replace('\\', '/');
            }
            else
            {
                Path target = directory.resolve(businessName + extension).normalize();
                if (!target.getParent().equals(directory)) throw new ServiceException("图片文件名不合法");
                Files.createDirectories(directory);
                try (java.io.InputStream source = file.getInputStream()) { Files.copy(source, target); }
                original = resource(target);
            }
            if (createThumbnail)
            {
                double scale = Math.min(1, 400.0 / Math.max(image.getWidth(), image.getHeight()));
                BufferedImage small = new BufferedImage(Math.max(1, (int) (image.getWidth() * scale)),
                        Math.max(1, (int) (image.getHeight() * scale)), BufferedImage.TYPE_INT_RGB);
                Graphics2D graphics = small.createGraphics();
                try
                {
                    graphics.setColor(Color.WHITE);
                    graphics.fillRect(0, 0, small.getWidth(), small.getHeight());
                    graphics.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
                    graphics.drawImage(image, 0, 0, small.getWidth(), small.getHeight(), null);
                }
                finally { graphics.dispose(); }
                // 每张照片的独立目录与缩略图名称都使用服务端 UID，避免同名照片互相覆盖。
                if (!ImageIO.write(small, "jpg", thumbnail.toFile())) throw new IOException("图片缩略图生成失败");
            }
            JSONObject item = new JSONObject();
            item.put("uid", uid);
            String name = businessName == null ? file.getOriginalFilename() : businessName + extension;
            item.put("name", name);
            item.put("originalFilename", name);
            item.put("fileName", original);
            if (createThumbnail) item.put("thumbnailFileName", resource(thumbnail));
            item.put("size", file.getSize());
            item.put("uploadTime", LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss")));
            return item;
        }
        catch (Exception exception)
        {
            // 只清理此次新建的独立目录，专属目录不能经过旧照片 resolver。
            if (Files.isDirectory(directory))
            {
                try (var files = Files.list(directory))
                {
                    for (Path path : files.toList()) Files.deleteIfExists(path);
                }
            }
            Files.deleteIfExists(thumbnail);
            Files.deleteIfExists(directory);
            throw exception;
        }
    }

    /** 将服务端受限上传路径转换为系统附件资源地址。 */
    private static String resource(Path path)
    {
        return "/profile/" + Path.of(LiangYuConfig.getProfile()).toAbsolutePath().normalize()
                .relativize(path.toAbsolutePath().normalize()).toString().replace('\\', '/');
    }

    /** 仅解析本功能上传目录内的真实文件，拒绝外部 URL、目录穿越和符号链接逃逸。 */
    public static Path resolve(String resource) throws IOException
    {
        if (resource == null || !resource.startsWith(PREFIX) || resource.contains("\\"))
            throw new ServiceException("现场照片资源路径不合法");
        Path base = Path.of(LiangYuConfig.getUploadPath(), "logistics-photos").toAbsolutePath().normalize();
        Path file = base.resolve(resource.substring(PREFIX.length())).normalize();
        if (!file.startsWith(base) || !Files.isRegularFile(file) || !file.toRealPath().startsWith(base.toRealPath()))
            throw new ServiceException("现场照片文件不存在或无法访问");
        return file;
    }
}
