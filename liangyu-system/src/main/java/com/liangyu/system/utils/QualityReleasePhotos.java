package com.liangyu.system.utils;

import com.alibaba.fastjson2.JSONArray;
import com.alibaba.fastjson2.JSONObject;
import com.liangyu.common.config.LiangYuConfig;
import com.liangyu.common.exception.ServiceException;
import com.liangyu.common.utils.file.FileUtils;
import com.liangyu.common.utils.file.PhotoAttachmentUtils;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.web.multipart.MultipartFile;

/** 原图先独立暂存，再按单据编号/业务明细目录保存；不读取或迁移旧UUID目录。 */
public final class QualityReleasePhotos
{
    private static final Logger LOG = LoggerFactory.getLogger(QualityReleasePhotos.class);
    private static final String PREFIX = "/profile/upload/quality-release-photos/";
    private static final String TEMP_PREFIX = "/profile/upload/quality-release-photo-temp/";

    private QualityReleasePhotos() { }

    /** 临时区按稳定ID隔离并发上传；只存原图，关联仍随业务暂存/提交生效。 */
    public static JSONObject upload(Long releaseId, String rowId, String drawing, String description,
            int sequence, MultipartFile file)
    {
        scope(releaseId, rowId);
        if (sequence < 1 || sequence > 1_000_000) throw new ServiceException("图片序号不合法");
        if (drawing != null && drawing.length() > 500 || description != null && description.length() > 500)
            throw new ServiceException("图片命名字段长度不能超过500个字符");
        try
        {
            Path directory = directory(tempRoot(), releaseId + "/" + rowId, null);
            return PhotoAttachmentUtils.upload(file, directory, stem(drawing, description, sequence), false);
        }
        catch (ServiceException exception) { throw exception; }
        catch (Exception exception) { throw new ServiceException("图片上传失败，请检查文件格式或重试"); }
    }

    /** 在单据行锁和事务内处理全部明细；正式文件只相信旧数据库快照，客户端目录字段无效。 */
    public static JSONArray normalize(Long releaseId, String releaseNo, JSONArray oldRows, JSONArray rows)
    {
        if (!TransactionSynchronizationManager.isSynchronizationActive()
                || !TransactionSynchronizationManager.isActualTransactionActive())
            throw new IllegalStateException("图片整理必须在业务事务内完成");
        String document = documentName(releaseNo);
        Map<String, JSONObject> previous = new HashMap<>();
        Map<Path, String> owners = new HashMap<>();
        for (int i = 0; i < oldRows.size(); i++)
        {
            JSONObject old = oldRows.getJSONObject(i);
            previous.put(old.getString("rowId"), old);
            if (old.getString("photoDirectory") != null)
                for (JSONObject photo : photos(old).toJavaList(JSONObject.class))
                    owners.put(formalPath(releaseNo, old, photo), photo.getString("uid"));
        }
        FileBatch batch = new FileBatch(releaseId);
        Set<String> assigned = new HashSet<>(), retainedUids = new HashSet<>();
        try
        {
            for (int i = 0; i < rows.size(); i++)
            {
                JSONObject row = rows.getJSONObject(i);
                String rowId = row.getString("rowId");
                scope(releaseId, rowId);
                JSONObject old = previous.get(rowId);
                String binding = allocateDirectory(document, row, old, assigned);
                // 曾移除但保留的原件或人工文件不能被新编号覆盖，改用新的同名业务目录。
                if (hasUnownedTarget(binding, row, owners)) binding = allocateDirectory(document, row, null, assigned);
                row.put("photoDirectory", binding);
                directory(root(), binding, batch.createdDirectories);
                Map<String, JSONObject> saved = new HashMap<>();
                if (old != null)
                    for (JSONObject photo : photos(old).toJavaList(JSONObject.class)) saved.put(photo.getString("uid"), photo);
                JSONArray clean = new JSONArray(), incoming = photos(row);
                for (int j = 0; j < incoming.size(); j++)
                {
                    if (!(incoming.get(j) instanceof JSONObject photo)) throw new ServiceException("图片格式不正确");
                    String uid = photo.getString("uid");
                    if (uid == null || !uid.matches("[a-f0-9]{32}") || !retainedUids.add(uid))
                        throw new ServiceException("图片标识不合法或重复");
                    JSONObject persisted = saved.get(uid);
                    Path source;
                    if (persisted != null)
                    {
                        if (!Objects.equals(photo.getString("fileName"), persisted.getString("fileName")))
                            throw new ServiceException("图片已变更，请刷新后重试");
                        source = resolve(releaseNo, old, persisted);
                    }
                    else source = resolveTemporary(releaseId, rowId, photo);
                    String extension = source.getFileName().toString().toLowerCase(Locale.ROOT).endsWith(".png") ? ".png" : ".jpg";
                    String name = stem(row.getString("partDrawingNo"), row.getString("description"), j + 1) + extension;
                    Path target = root().resolve(binding).resolve(name);
                    // 先准备所有原件副本再安装：同目录重新编号时，源路径可能互相交换。
                    if (!source.equals(target) || !source.getFileName().toString().equals(name))
                        batch.prepare(source, target, owners);
                    batch.targets.add(target);
                    JSONObject canonical = new JSONObject(persisted == null ? photo : persisted);
                    canonical.remove("thumbnailFileName");
                    canonical.remove("previewFileName");
                    canonical.remove("url");
                    canonical.put("name", name);
                    canonical.put("originalFilename", name);
                    canonical.put("fileName", PREFIX + binding + "/" + name);
                    canonical.put("size", Files.size(source));
                    clean.add(canonical);
                }
                row.put("photos", clean);
            }
            batch.install(retainedUids);
            return rows;
        }
        catch (IOException exception) { throw new ServiceException("图片整理失败，请重试"); }
    }

    /** 下载仅使用服务端已保存的行目录与照片关联，拒绝临时区和旧UUID目录。 */
    public static Path resolve(String releaseNo, JSONObject row, JSONObject photo)
    {
        return realFile(root(), formalPath(releaseNo, row, photo));
    }

    /** 取消行位置前缀，使用服务端分配的后缀区分同名明细。 */
    public static String folderName(JSONObject row)
    {
        String binding = row.getString("photoDirectory");
        return binding == null ? folderBase(row) : binding.substring(binding.lastIndexOf('/') + 1);
    }

    /** 响应前验证全部原件和所选UID；整单ZIP按业务目录名组织并保留空目录。 */
    public static void export(Long releaseId, String releaseNo, JSONArray rows, String rowId,
            List<String> uids, HttpServletResponse response)
    {
        Set<String> selected = uids == null ? null : new HashSet<>(uids);
        if (selected != null && (selected.isEmpty() || selected.contains(null) || selected.contains("")))
            throw new ServiceException("请先选择需要导出的照片");
        Map<String, Path> files = new LinkedHashMap<>();
        List<String> folders = new ArrayList<>();
        Set<String> used = new HashSet<>();
        boolean found = rowId == null;
        for (int i = 0; i < rows.size(); i++)
        {
            JSONObject row = rows.getJSONObject(i);
            String folder = uniqueName(folderName(row), used) + "/";
            if (rowId != null && !rowId.equals(row.getString("rowId"))) continue;
            found = true;
            if (rowId == null) folders.add(folder);
            for (JSONObject photo : photos(row).toJavaList(JSONObject.class))
            {
                if (selected != null && !selected.remove(photo.getString("uid"))) continue;
                Path path = resolve(releaseNo, row, photo);
                String entry = (rowId == null ? folder : "") + path.getFileName();
                if (files.putIfAbsent(entry, path) != null) throw new ServiceException("图片名称重复，请暂存后重试");
            }
        }
        if (!found) throw new ServiceException("装箱明细行不存在或尚未暂存");
        if (selected != null && !selected.isEmpty()) throw new ServiceException("所选照片已变更，请刷新后重试");
        if (files.isEmpty()) throw new ServiceException("暂无可下载的图片");
        response.setContentType("application/zip");
        try
        {
            FileUtils.setAttachmentResponseHeader(response, documentName(releaseNo) + "_装箱明细照片.zip");
            try (ZipOutputStream zip = new ZipOutputStream(response.getOutputStream(), StandardCharsets.UTF_8))
            {
                for (String folder : folders) { zip.putNextEntry(new ZipEntry(folder)); zip.closeEntry(); }
                for (var entry : files.entrySet())
                {
                    zip.putNextEntry(new ZipEntry(entry.getKey()));
                    Files.copy(entry.getValue(), zip);
                    zip.closeEntry();
                }
            }
        }
        catch (IOException exception) { throw new ServiceException("图片打包失败，请重试"); }
    }

    /** 一批文件替换：准备全部副本和受信目标备份，失败逆序恢复，成功只清理本次替换原件。 */
    private static final class FileBatch implements TransactionSynchronization
    {
        private final Long releaseId;
        private final Path work = tempRoot().resolve("work").resolve(UUID.randomUUID().toString());
        private final List<Path> createdDirectories = new ArrayList<>();
        private final List<Replacement> replacements = new ArrayList<>();
        private final Set<Path> targets = new HashSet<>();

        private FileBatch(Long releaseId)
        {
            this.releaseId = releaseId;
            TransactionSynchronizationManager.registerSynchronization(this);
        }

        /** 只可覆盖旧数据库快照确认归本单据的文件；准备阶段不修改正式原件。 */
        private void prepare(Path source, Path target, Map<Path, String> owners) throws IOException
        {
            Files.createDirectories(work);
            Path oldTarget = Files.exists(target) ? realFile(root(), target) : null;
            if (oldTarget != null && !owners.containsKey(oldTarget))
                throw new ServiceException("目标图片已存在且不属于当前明细，不能覆盖");
            Path staged = work.resolve(replacements.size() + ".new");
            Path backup = work.resolve(replacements.size() + ".old");
            Replacement change = new Replacement(source, target, staged, oldTarget, backup,
                    oldTarget == null ? null : owners.get(oldTarget));
            replacements.add(change);
            Files.copy(source, staged);
            if (oldTarget != null) Files.copy(oldTarget, backup);
        }

        /** 全部副本准备就绪后安装；只有已备份且受信的目标允许覆盖。 */
        private void install(Set<String> retainedUids) throws IOException
        {
            for (Replacement change : replacements)
            {
                change.preserveBackup = change.oldUid != null && !retainedUids.contains(change.oldUid);
                if (change.oldTarget == null)
                {
                    Files.move(change.staged, change.target);
                    change.installed = true;
                }
                else
                {
                    // 已备份的目标即使替换失败，也要通过备份恢复，不能依赖文件系统失败后的残留状态。
                    change.installed = true;
                    Files.move(change.staged, change.target, StandardCopyOption.REPLACE_EXISTING);
                }
            }
        }

        /** 按数据库事务结果恢复文件或清理本批副本，异常时保留恢复所需备份。 */
        @Override
        public void afterCompletion(int status)
        {
            if (status != STATUS_COMMITTED && status != STATUS_ROLLED_BACK) return;
            boolean restored = true;
            for (int i = replacements.size() - 1; i >= 0; i--)
            {
                Replacement change = replacements.get(i);
                try
                {
                    if (status == STATUS_ROLLED_BACK && change.installed)
                    {
                        Files.deleteIfExists(change.target);
                        if (change.oldTarget != null) Files.move(change.backup, change.oldTarget);
                    }
                    if (status == STATUS_COMMITTED)
                    {
                        if (change.preserveBackup)
                        {
                            // 保持移除关联仍保留原件：编号复用时，将已移除照片的备份移入内部保留区。
                            Path retained = tempRoot().resolve("retained").resolve(releaseId.toString()).resolve(work.getFileName());
                            Files.createDirectories(retained);
                            Files.move(change.backup, retained.resolve(change.oldUid + "_" + change.oldTarget.getFileName()));
                        }
                        if (!targets.contains(change.source))
                        {
                            Files.deleteIfExists(change.source);
                            deleteEmpty(change.source.getParent());
                        }
                    }
                }
                catch (IOException exception)
                {
                    restored = false;
                    LOG.error("质量放行图片事务文件处理失败，保留备份：{}", work, exception);
                }
            }
            // 恢复失败保留工作区，不能继续删除可能仅存的原件备份。
            if (restored)
            {
                try
                {
                    if (Files.isDirectory(work))
                    {
                        try (var entries = Files.list(work))
                        { for (Path entry : entries.toList()) Files.deleteIfExists(entry); }
                        Files.deleteIfExists(work);
                    }
                    if (status == STATUS_ROLLED_BACK)
                        for (int i = createdDirectories.size() - 1; i >= 0; i--) deleteEmpty(createdDirectories.get(i));
                }
                catch (IOException exception) { LOG.error("质量放行图片工作区清理失败：{}", work, exception); }
            }
        }
    }

    /** installed区分准备失败与实际写入后的回滚，保留目标原来的大小写拼写。 */
    private static final class Replacement
    {
        private final Path source, target, staged, oldTarget, backup;
        private final String oldUid;
        private boolean installed, preserveBackup;

        private Replacement(Path source, Path target, Path staged, Path oldTarget, Path backup, String oldUid)
        {
            this.source = source; this.target = target; this.staged = staged;
            this.oldTarget = oldTarget; this.backup = backup; this.oldUid = oldUid;
        }
    }

    /** 绑定只从旧数据库快照继承；新增和改名分配未占用目录，避免覆盖其它行和旧照片。 */
    private static String allocateDirectory(String document, JSONObject row, JSONObject old, Set<String> assigned)
    {
        String base = folderBase(row);
        if (old != null && base.equals(folderBase(old)) && old.getString("photoDirectory") != null)
        {
            String binding = old.getString("photoDirectory");
            validateBinding(document, binding);
            if (!assigned.add(binding.toLowerCase(Locale.ROOT))) throw new ServiceException("明细目录关联重复，请刷新后重试");
            return binding;
        }
        String name = base;
        int suffix = 2;
        while (Files.exists(root().resolve(document).resolve(name))
                || !assigned.add((document + "/" + name).toLowerCase(Locale.ROOT)))
            name = base + "（" + suffix++ + "）";
        return document + "/" + name;
    }

    private static String uniqueName(String base, Set<String> assigned)
    {
        String result = base;
        int suffix = 2;
        while (!assigned.add(result.toLowerCase(Locale.ROOT))) result = base + "（" + suffix++ + "）";
        return result;
    }

    /** 预检重新编号是否占用未关联原件，存在冲突时让整行切换到未占用目录。 */
    private static boolean hasUnownedTarget(String binding, JSONObject row, Map<Path, String> owners)
    {
        JSONArray images = photos(row);
        for (int i = 0; i < images.size(); i++)
        {
            if (!(images.get(i) instanceof JSONObject image)) throw new ServiceException("图片格式不正确");
            String source = image.getString("fileName");
            String extension = source != null && source.toLowerCase(Locale.ROOT).endsWith(".png") ? ".png" : ".jpg";
            Path target = root().resolve(binding).resolve(stem(row.getString("partDrawingNo"), row.getString("description"), i + 1) + extension);
            if (Files.exists(target) && !owners.containsKey(target)) return true;
        }
        return false;
    }

    private static String folderBase(JSONObject row)
    {
        return segment(row.getString("partDrawingNo"), "未填图号", 40) + "_" + segment(row.getString("description"), "未填品名", 40);
    }

    private static String stem(String drawing, String description, int sequence)
    {
        return segment(drawing, "未填图号", 40) + "_" + segment(description, "未填品名", 40)
                + "_" + String.format(Locale.ROOT, "%03d", sequence);
    }

    private static String documentName(String releaseNo)
    {
        if (releaseNo == null || releaseNo.isBlank()) throw new ServiceException("单据编号为空，无法保存图片目录");
        return segment(releaseNo, "单据", 64);
    }

    /** 清理Windows保留字符、名称和尾部句点，限制长度时不截断UTF-16代理对。 */
    private static String segment(String text, String fallback, int max)
    {
        String value = text == null ? "" : text.trim().replaceAll("[\\\\/\\p{Cc}:*?\"<>|]", "_");
        if (value.length() > max) value = value.substring(0, Character.isHighSurrogate(value.charAt(max - 1)) ? max - 1 : max);
        value = value.replaceAll("[. ]+$", "");
        if (value.isEmpty()) return fallback;
        return value.matches("(?i)(CON|PRN|AUX|NUL|COM[1-9]|LPT[1-9])(\\..*)?") ? "_" + value : value;
    }

    private static JSONArray photos(JSONObject row)
    {
        JSONArray result = row.getJSONArray("photos");
        return result == null ? new JSONArray() : result;
    }

    private static void scope(Long releaseId, String rowId)
    {
        if (releaseId == null || releaseId <= 0 || rowId == null || !rowId.matches("[a-zA-Z0-9-]{1,64}"))
            throw new ServiceException("单据或装箱明细行标识不合法");
    }

    private static void validateBinding(String document, String binding)
    {
        String[] parts = binding.split("/", -1);
        if (parts.length != 2 || !document.equals(parts[0]) || !safeFileName(parts[1]))
            throw new ServiceException("明细图片目录关联不合法，请重新上传");
    }

    private static boolean safeFileName(String value)
    {
        return value != null && !value.isBlank() && !value.equals(".") && !value.equals("..")
                && !value.matches(".*[\\\\/\\p{Cc}:*?\"<>|].*");
    }

    /** 正式资源同时命中服务端行目录和附件快照，不能按请求体的目录字段授予访问。 */
    private static Path formalPath(String releaseNo, JSONObject row, JSONObject photo)
    {
        String binding = row.getString("photoDirectory");
        if (binding == null) throw new ServiceException("图片不属于当前可读目录，请重新上传");
        validateBinding(documentName(releaseNo), binding);
        String resource = photo.getString("fileName");
        String expected = PREFIX + binding + "/";
        if (resource == null || !resource.startsWith(expected)) throw new ServiceException("图片不属于当前单据或明细行");
        String name = resource.substring(expected.length());
        if (!safeFileName(name) || !name.matches("(?i).+\\.(jpg|png)$")) throw new ServiceException("图片资源路径不合法");
        return root().resolve(binding).resolve(name).normalize();
    }

    private static Path resolveTemporary(Long releaseId, String rowId, JSONObject photo)
    {
        String expected = TEMP_PREFIX + releaseId + "/" + rowId + "/" + photo.getString("uid") + "/";
        String resource = photo.getString("fileName");
        if (resource == null || !resource.startsWith(expected)) throw new ServiceException("图片不属于当前单据或明细行，请重新上传");
        String name = resource.substring(expected.length());
        if (!safeFileName(name) || !name.matches("(?i).+\\.(jpg|png)$")) throw new ServiceException("图片资源路径不合法");
        return realFile(tempRoot(), tempRoot().resolve(resource.substring(TEMP_PREFIX.length())).normalize());
    }

    private static Path realFile(Path base, Path path)
    {
        try
        {
            if (!path.startsWith(base) || !Files.isRegularFile(path)
                    || !path.toRealPath().equals(base.toRealPath().resolve(base.relativize(path))))
                throw new ServiceException("图片文件不存在或无法访问：" + path.getFileName());
            return path.toRealPath();
        }
        catch (IOException exception) { throw new ServiceException("图片文件无法读取：" + path.getFileName()); }
    }

    /** 逐级检查已有目录，不能先跟随符号链接写入再校验；只记录本批创建的目录。 */
    private static Path directory(Path base, String relative, List<Path> created) throws IOException
    {
        Files.createDirectories(base);
        Path current = base;
        for (String part : relative.split("/"))
        {
            if (!safeFileName(part)) throw new ServiceException("图片目录不合法");
            current = current.resolve(part);
            if (Files.isSymbolicLink(current)) throw new ServiceException("图片目录不能使用符号链接");
            if (!Files.exists(current))
            {
                try { Files.createDirectory(current); if (created != null) created.add(current); }
                catch (FileAlreadyExistsException ignored) { /* 并发上传可共同创建同一单据的临时父目录。 */ }
            }
            if (Files.isSymbolicLink(current) || !Files.isDirectory(current)) throw new ServiceException("图片目录不可用");
        }
        return current;
    }

    private static void deleteEmpty(Path directory) throws IOException
    {
        try { Files.deleteIfExists(directory); }
        catch (DirectoryNotEmptyException ignored) { /* 仍有其它图片或明确保留的原件使用此目录。 */ }
    }

    private static Path root()
    {
        return Path.of(LiangYuConfig.getUploadPath(), "quality-release-photos").toAbsolutePath().normalize();
    }

    private static Path tempRoot()
    {
        return Path.of(LiangYuConfig.getUploadPath(), "quality-release-photo-temp").toAbsolutePath().normalize();
    }
}
