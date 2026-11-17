package com.liangyu.system.service;

import com.alibaba.fastjson2.JSONArray;
import com.alibaba.fastjson2.JSONObject;
import com.liangyu.common.config.LiangYuConfig;
import com.liangyu.common.exception.ServiceException;
import com.liangyu.common.utils.file.FileUploadUtils;
import com.liangyu.common.utils.file.MimeTypeUtils;
import java.time.Instant;
import java.util.HashSet;
import java.util.Objects;
import java.util.UUID;
import java.util.Base64;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

/** 见证执行资料上传回执；保存时只接受本通知、本办理人的服务器文件快照。 */
@Service
public class SfWitnessMaterialService
{
    public static final String SITE_SECTION = "exec_site";
    private static final long RECEIPT_LIFETIME_MS = 24 * 60 * 60 * 1000L;
    @Value("${token.secret}")
    private String receiptSecret;

    /** 上传原件及预览副本，返回待随通知暂存的回执；不修改通知版本。 */
    public JSONObject upload(Long noticeId, Long userId, String username, MultipartFile file)
    {
        return upload(noticeId, userId, username, file, SITE_SECTION);
    }

    /** 专用补充分区复用签名回执，禁止客户端直接拼接已上传文件地址。 */
    public JSONObject upload(Long noticeId, Long userId, String username, MultipartFile file, String section)
    {
        boolean supplement = com.liangyu.system.utils.WitnessNoticeSupplementSupport.SECTION.equals(section);
        if (file == null || file.isEmpty()) throw new ServiceException(supplement ? "请选择补充附件文件" : "请选择现场资料文件");
        try
        {
            // 现场照片可能连续使用 image.jpg；唯一存储名由服务端生成，补充资料仍保留旧命名。
            var uploaded = SITE_SECTION.equals(section)
                    ? FileUploadUtils.uploadUuidNameWithPreview(uploadDirectory(), file, MimeTypeUtils.DEFAULT_ALLOWED_EXTENSION)
                    : FileUploadUtils.uploadOriginalNameWithPreview(uploadDirectory(), file, MimeTypeUtils.DEFAULT_ALLOWED_EXTENSION);
            JSONObject value = new JSONObject();
            value.put("name", file.getOriginalFilename());
            value.put("originalFilename", file.getOriginalFilename());
            value.put("fileName", uploaded.getFileName());
            value.put("previewFileName", uploaded.getPreviewFileName());
            value.put("url", uploaded.getFileName());
            value.put("size", file.getSize());
            value.put("sectionKey", section);
            value.put("uploadBy", username);
            value.put("uploadTime", Instant.now().toString());
            return issueReceipt(noticeId, userId, value);
        }
        catch (Exception e)
        {
            throw new ServiceException((supplement ? "补充附件上传失败：" : "现场资料上传失败：") + e.getMessage());
        }
    }

    /** 保存查询时核验过的PDF副本及报告事实；客户端只持有回执，不能自行填充报告元数据。 */
    public JSONObject report(Long noticeId, Long userId, String username, SfMeteringReportClient.Report report)
    {
        try
        {
            String name = "计量报告_" + report.metadata().getString("reportId") + ".pdf";
            var uploaded = FileUploadUtils.uploadOriginalNameWithPreview(uploadDirectory(),
                    new ReportFile(name, report.content()), new String[] { "pdf" });
            JSONObject value = JSONObject.parseObject(report.metadata().toJSONString());
            value.put("sectionKey", "exec_report");
            value.put("name", name);
            value.put("originalFilename", name);
            value.put("fileName", uploaded.getFileName());
            value.put("previewFileName", uploaded.getPreviewFileName());
            value.put("url", uploaded.getFileName());
            value.put("size", report.content().length);
            value.put("uploadBy", username);
            value.put("uploadTime", Instant.now().toString());
            return issueReceipt(noticeId, userId, value);
        }
        catch (Exception e) { throw new ServiceException("计量报告副本保存失败，请重试"); }
    }

    private String uploadDirectory()
    {
        // 每份资料使用独立目录，防止并发同名上传覆盖已经关联的报告版本。
        return LiangYuConfig.getUploadPath() + "/witness/" + UUID.randomUUID();
    }

    /** 将已限流并校验摘要的远端字节交给项目统一文件/预览保存机制。 */
    private record ReportFile(String filename, byte[] bytes) implements MultipartFile
    {
        public String getName() { return "file"; }
        public String getOriginalFilename() { return filename; }
        public String getContentType() { return "application/pdf"; }
        public boolean isEmpty() { return bytes.length == 0; }
        public long getSize() { return bytes.length; }
        public byte[] getBytes() { return bytes; }
        public java.io.InputStream getInputStream() { return new java.io.ByteArrayInputStream(bytes); }
        public void transferTo(java.io.File destination) throws java.io.IOException
        { java.nio.file.Files.write(destination.toPath(), bytes); }
    }

    /** 使用现有服务端签名密钥签发24小时回执，重启后仍可保存且无需新建回执表。 */
    public JSONObject issueReceipt(Long noticeId, Long userId, JSONObject value)
    {
        long now = System.currentTimeMillis();
        String uid = UUID.randomUUID().toString();
        value.put("uid", uid);
        JSONObject payload = new JSONObject();
        payload.put("noticeId", noticeId);
        payload.put("userId", userId);
        payload.put("expiresAt", now + RECEIPT_LIFETIME_MS);
        payload.put("value", JSONObject.parseObject(value.toJSONString()));
        String encoded = Base64.getUrlEncoder().withoutPadding().encodeToString(payload.toJSONString().getBytes(StandardCharsets.UTF_8));
        value.put("receiptToken", encoded + "." + Base64.getUrlEncoder().withoutPadding().encodeToString(sign(encoded)));
        return value;
    }

    private byte[] sign(String encoded)
    {
        try
        {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(receiptSecret.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
            return mac.doFinal(("witness-material:" + encoded).getBytes(StandardCharsets.UTF_8));
        }
        catch (Exception e) { throw new ServiceException("执行资料签名配置不可用"); }
    }

    private JSONObject readReceipt(String token, Long noticeId, Long userId, String uid)
    {
        try
        {
            if (token == null || token.length() > 32768) throw new IllegalArgumentException();
            String[] parts = token.split("\\.", -1);
            if (parts.length != 2 || !MessageDigest.isEqual(sign(parts[0]), Base64.getUrlDecoder().decode(parts[1])))
                throw new IllegalArgumentException();
            JSONObject payload = JSONObject.parseObject(new String(Base64.getUrlDecoder().decode(parts[0]), StandardCharsets.UTF_8));
            JSONObject value = payload.getJSONObject("value");
            if (payload.getLongValue("expiresAt") < System.currentTimeMillis()
                    || !Objects.equals(noticeId, payload.getLong("noticeId"))
                    || !Objects.equals(userId, payload.getLong("userId")) || value == null
                    || !Objects.equals(uid, value.getString("uid"))) throw new IllegalArgumentException();
            return value;
        }
        catch (Exception e) { throw new ServiceException("资料回执无效或已过期，请重新上传或重新查询报告"); }
    }

    /** 只信任已落库快照或有效回执，客户端不能伪造文件路径、报告来源和上传人。 */
    public JSONArray resolve(Long noticeId, Long userId, JSONArray incoming, JSONArray previous)
    {
        if (incoming.size() > 50) throw new ServiceException("每类执行资料最多关联50项");
        JSONArray result = new JSONArray();
        var seen = new HashSet<String>();
        for (int i = 0; i < incoming.size(); i++)
        {
            JSONObject item = incoming.getJSONObject(i);
            String uid = item == null ? null : item.getString("uid");
            if (uid == null || !seen.add(uid)) throw new ServiceException("资料引用无效或重复");
            JSONObject trusted = null;
            for (int j = 0; j < previous.size(); j++)
                if (Objects.equals(uid, previous.getJSONObject(j).getString("uid")))
                    trusted = previous.getJSONObject(j);
            if (trusted == null)
            {
                trusted = readReceipt(item.getString("receiptToken"), noticeId, userId, uid);
            }
            if (!Objects.equals(trusted.getString("sectionKey"), item.getString("sectionKey")))
                throw new ServiceException("资料所属区域不匹配");
            if (trusted.containsKey("gaugeNo") && !Objects.equals(trusted.getString("gaugeNo"), item.getString("gaugeNo")))
                throw new ServiceException("量具编号已变化，请重新查询报告");
            result.add(JSONObject.parseObject(trusted.toJSONString()));
        }
        return result;
    }
}
