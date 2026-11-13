package com.liangyu.common.utils.file;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.util.Locale;
import com.liangyu.common.config.LiangYuConfig;
import com.liangyu.common.constant.Constants;
import com.liangyu.common.constant.HttpStatus;
import com.liangyu.common.exception.ServiceException;

/** 受信文件根目录的统一边界；禁止目录上跳、Windows 路径别名和链接逃逸。 */
public final class SafeFilePaths
{
    private SafeFilePaths() { }

    public static Path profileRoot()
    {
        String profile = LiangYuConfig.getProfile();
        if (profile == null || profile.isBlank()) throw new ServiceException("系统文件目录未配置");
        return Path.of(profile).toAbsolutePath().normalize();
    }

    /** 同级私有存储从配置的父目录校验，不能把可能已被替换的专用目录当作可信根。 */
    public static Path profileParent()
    {
        Path parent = profileRoot().getParent();
        if (parent == null) throw denied();
        return parent;
    }

    /** 文件标识只能是单个文件名，不能携带任何目录。 */
    public static String fileName(String name)
    {
        String relative = relative(name);
        if (relative.contains("/")) throw denied();
        return relative;
    }

    /** ZIP 路径遵循统一相对路径规则；目录条目允许一个结尾斜杠。 */
    public static String zipEntryName(String name)
    {
        if (name == null) throw denied();
        String value = name.replace('\\', '/');
        if (value.endsWith("/")) value = value.substring(0, value.length() - 1);
        return relative(value);
    }

    /** 解析已有正规文件，并逐层检查实际路径仍在根目录内。 */
    public static Path existingFile(Path root, String name) throws IOException
    {
        Path file = resolve(root, name, false);
        if (!Files.isRegularFile(file, LinkOption.NOFOLLOW_LINKS))
            throw new ServiceException("文件不存在或已过期，请重新生成", HttpStatus.NOT_FOUND);
        return file.toRealPath();
    }

    /** 创建受控父目录；目标若已存在，同样拒绝链接或目录。 */
    public static Path writableFile(Path root, String name) throws IOException
    {
        Path file = resolve(root, name, true);
        if (Files.exists(file, LinkOption.NOFOLLOW_LINKS)
                && !Files.isRegularFile(file, LinkOption.NOFOLLOW_LINKS)) throw denied();
        return file;
    }

    /** 清理允许文件已缺失，但不创建目录，也不允许删除链接或目录。 */
    public static Path deletableFile(Path root, String name) throws IOException
    {
        Path file = resolve(root, name, false);
        if (Files.exists(file, LinkOption.NOFOLLOW_LINKS)
                && !Files.isRegularFile(file, LinkOption.NOFOLLOW_LINKS)) throw denied();
        return file;
    }

    /** 校验专用目录及其父节点；创建后再次校验目录本身。 */
    public static Path directory(Path root, String name, boolean create) throws IOException
    {
        Path directory = resolve(root, name, create);
        if (create && !Files.exists(directory, LinkOption.NOFOLLOW_LINKS)) Files.createDirectory(directory);
        if (!Files.isDirectory(directory, LinkOption.NOFOLLOW_LINKS)) throw denied();
        return resolve(root, name, false);
    }

    /** 上传子目录由服务端选择，但仍须位于配置的数据根目录中。 */
    public static Path uploadFile(String directory, String name) throws IOException
    {
        Path root = profileRoot();
        Path base = Path.of(directory).toAbsolutePath().normalize();
        if (!base.startsWith(root)) throw denied();
        String prefix = root.relativize(base).toString().replace('\\', '/');
        return writableFile(root, (prefix.isEmpty() ? "" : prefix + "/") + relative(name));
    }

    /** 通用下载和文本预览只接受 profile 资源标识，不能读取专用私有目录。 */
    public static Path publicResource(String resource) throws IOException
    {
        String prefix = Constants.RESOURCE_PREFIX + "/";
        if (resource == null || !resource.startsWith(prefix)) throw denied();
        String name = relative(resource.substring(prefix.length()));
        requirePublic(name);
        return publicProfileFile(profileRoot().resolve(name));
    }

    /** 静态资源解析完成后也检查文件本身，防止大小写别名或链接绕过 URL 规则。 */
    public static Path publicProfileFile(Path candidate) throws IOException
    {
        Path root = profileRoot();
        Path file = candidate.toAbsolutePath().normalize();
        if (!file.startsWith(root)) throw denied();
        String name = relative(root.relativize(file).toString());
        requirePublic(name);
        Path realFile = existingFile(root, name);
        requirePublic(root.toRealPath().relativize(realFile).toString().replace('\\', '/'));
        return realFile;
    }

    /** 只删除头像目录内的旧文件；外部 URL、污染的存量路径均不能作为删除依据。 */
    public static boolean deleteAvatar(String resource) throws IOException
    {
        String prefix = Constants.RESOURCE_PREFIX + "/avatar/";
        if (resource == null || !resource.startsWith(prefix)) throw denied();
        Path file = existingFile(profileRoot(), "avatar/" + relative(resource.substring(prefix.length())));
        return Files.deleteIfExists(file);
    }

    private static Path resolve(Path directory, String name, boolean createParents) throws IOException
    {
        String relative = relative(name);
        Path root = directory.toAbsolutePath().normalize();
        if (Files.isSymbolicLink(root)) throw denied();
        if (createParents) Files.createDirectories(root);
        Path realRoot = root.toRealPath();
        Path target = root.resolve(relative).normalize();
        if (!target.startsWith(root) || target.equals(root)) throw denied();
        Path current = root;
        for (Path part : root.relativize(target))
        {
            current = current.resolve(part);
            if (createParents && !current.equals(target)
                    && !Files.exists(current, LinkOption.NOFOLLOW_LINKS))
            {
                try { Files.createDirectory(current); }
                catch (java.nio.file.FileAlreadyExistsException concurrentCreation)
                {
                    if (!Files.isDirectory(current, LinkOption.NOFOLLOW_LINKS)) throw denied();
                }
            }
            if (Files.isSymbolicLink(current)) throw denied();
            if (Files.exists(current, LinkOption.NOFOLLOW_LINKS))
            {
                // Windows junction 不一定被识别为 symbolic link；根内跳转同样会跨越头像/临时文件边界。
                Path expected = realRoot.resolve(root.relativize(current));
                if (!current.toRealPath().equals(expected)) throw denied();
            }
        }
        return target;
    }

    private static String relative(String value)
    {
        if (value == null || value.isBlank()) throw denied();
        String path = value.replace('\\', '/');
        if (path.startsWith("/") || path.indexOf(':') >= 0
                || path.chars().anyMatch(c -> Character.isISOControl(c))) throw denied();
        for (String segment : path.split("/", -1))
        {
            if (segment.isEmpty() || segment.equals(".") || segment.equals("..")
                    || segment.endsWith(".") || segment.endsWith(" ")) throw denied();
            String stem = segment.split("\\.", 2)[0].toUpperCase(Locale.ROOT);
            if (stem.matches("CON|PRN|AUX|NUL|COM[1-9]|LPT[1-9]")) throw denied();
        }
        return path;
    }

    private static void requirePublic(String path)
    {
        String first = path.split("/", 2)[0];
        if ("electronicSignature".equalsIgnoreCase(first) || "download".equalsIgnoreCase(first)
                || "export-templates".equalsIgnoreCase(first)) throw denied();
    }

    private static ServiceException denied()
    {
        return new ServiceException("文件路径无效或不允许访问", HttpStatus.FORBIDDEN);
    }
}
