package com.liangyu.system.service;

import com.alibaba.fastjson2.JSON;
import com.alibaba.fastjson2.JSONObject;
import com.liangyu.common.exception.ServiceException;
import com.liangyu.system.integration.metering.WitnessReportEnvelope;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URI;
import org.apache.commons.codec.digest.DigestUtils;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.Base64;
import javax.crypto.SecretKey;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

/** 计量服务客户端；地址与凭据仅驻留后端，文件和元数据均有大小及超时限制。 */
@Service
public class SfMeteringReportClient
{
    @Value("${integration.metering.base-url:}")
    private String baseUrl;
    @Value("${integration.metering.api-key:}")
    private String apiKey;
    @Value("${integration.metering.encryption-key:${METERING_REPORT_ENCRYPTION_KEY:}}")
    private String encryptionKey;
    @Value("${integration.metering.connect-timeout-ms:5000}")
    private int connectTimeout;
    @Value("${integration.metering.read-timeout-ms:30000}")
    private int readTimeout;
    private static final int MAX_METADATA_BYTES = 1024 * 1024;
    private static final int MAX_FILE_BYTES = 50 * 1024 * 1024;
    private static final byte[] PDF_HEADER = "%PDF-".getBytes(StandardCharsets.US_ASCII);

    /** 已核验内容摘要的远端正式报告，供本地文件快照保存使用。 */
    public record Report(JSONObject metadata, byte[] content) {}

    /** 查询最新正式报告并读取同一摘要的文件；更新竞态时明确失败，不悄悄切换版本。 */
    public Report fetch(String gaugeNo)
    {
        if (gaugeNo == null || gaugeNo.isBlank() || gaugeNo.length() > 100)
            throw new ServiceException("请输入有效量具编号");
        SecretKey key = transportKey();
        String metadataNonce = key == null ? null : WitnessReportEnvelope.nonce();
        JSONObject response = JSONObject.parseObject(new String(get("latest?no=" + encode(gaugeNo.trim()),
                key == null ? MAX_METADATA_BYTES : MAX_METADATA_BYTES * 2, metadataNonce, false), StandardCharsets.UTF_8));
        JSONObject status = response.getJSONObject("status");
        if (status == null || status.getIntValue("code") != 20000)
            throw new ServiceException("计量系统：" + response.getString("body"));
        JSONObject data = response.getJSONObject("body");
        if (key != null) data = decryptMetadata(data, key, metadataNonce, gaugeNo.trim());
        if (data == null || !gaugeNo.trim().equals(data.getString("gaugeNo"))
                || !digits(data.getString("reportId")) || !digits(data.getString("recordId"))
                || data.getString("sha256") == null || !data.getString("sha256").matches("[a-f0-9]{64}"))
            throw new ServiceException("计量报告返回数据不完整");
        String fileNonce = key == null ? null : WitnessReportEnvelope.nonce();
        byte[] bytes = get("file?recordId=" + data.getString("recordId") + "&reportId="
                + data.getString("reportId") + "&sha256=" + data.getString("sha256"),
                MAX_FILE_BYTES + (key == null ? 0 : WitnessReportEnvelope.OVERHEAD), fileNonce, key != null);
        if (key != null)
        {
            try
            {
                bytes = WitnessReportEnvelope.decrypt(key, "file", fileNonce, bytes, MAX_FILE_BYTES,
                        data.getString("recordId"), data.getString("reportId"), data.getString("sha256"));
            }
            catch (Exception e) { throw encryptionFailure(); }
        }
        // 保留已有文件版本摘要；内容来源与防篡改由启用后的GCM认证标签保证。
        String actual = DigestUtils.sha256Hex(bytes);
        if (!actual.equals(data.getString("sha256"))
                || !isPdfHeader(bytes))
            throw new ServiceException("报告文件已变化或不是有效PDF，请重新查询");
        return new Report(data, bytes);
    }

    private SecretKey transportKey()
    {
        if (encryptionKey == null || encryptionKey.isBlank()) return null;
        try { return WitnessReportEnvelope.key(encryptionKey); }
        catch (IllegalArgumentException e) { throw new ServiceException("计量报告加密配置无效，请检查独立传输密钥"); }
    }

    private JSONObject decryptMetadata(JSONObject envelope, SecretKey key, String nonce, String gaugeNo)
    {
        try
        {
            if (envelope == null || !WitnessReportEnvelope.VERSION.equals(envelope.getString("encryption")))
                throw encryptionFailure();
            byte[] packet = Base64.getDecoder().decode(envelope.getString("payload"));
            byte[] plaintext = WitnessReportEnvelope.decrypt(key, "latest", nonce, packet, MAX_METADATA_BYTES, gaugeNo);
            return parseAndClearMetadata(plaintext);
        }
        catch (Exception e) { throw encryptionFailure(); }
    }

    private static JSONObject parseAndClearMetadata(byte[] plaintext)
    {
        try
        {
            // 直接按 UTF-8 字节解析并用后清零，避免将解密明文构造为不可变 String 滞留堆内存。
            return JSON.parseObject(plaintext, 0, plaintext.length, StandardCharsets.UTF_8);
        }
        finally
        {
            if (plaintext != null) Arrays.fill(plaintext, (byte) 0);
        }
    }

    private static boolean isPdfHeader(byte[] bytes)
    {
        return bytes != null && bytes.length >= PDF_HEADER.length
                && Arrays.equals(bytes, 0, PDF_HEADER.length, PDF_HEADER, 0, PDF_HEADER.length);
    }

    private static ServiceException encryptionFailure()
    {
        return new ServiceException("计量报告加密校验失败，请检查两端配置或重新查询");
    }

    private byte[] get(String endpoint, int maxBytes, String nonce, boolean encryptedFile)
    {
        if (baseUrl == null || baseUrl.isBlank() || apiKey == null || apiKey.length() < 16)
            throw new ServiceException("计量报告集成尚未配置，请联系管理员设置服务地址和API Key");
        HttpURLConnection connection = null;
        try
        {
            URI base = URI.create(baseUrl.trim());
            if (!("http".equals(base.getScheme()) || "https".equals(base.getScheme()))
                    || base.getHost() == null || base.getUserInfo() != null || base.getFragment() != null
                    || base.getRawQuery() != null)
                throw new ServiceException("计量服务地址配置无效");
            // 独立密钥不随请求发送；启用加密仍要求TLS保护原API Key，本机联调例外。
            if (nonce != null && !"https".equals(base.getScheme()) && !loopback(base.getHost()))
                throw new ServiceException("计量报告加密模式要求HTTPS服务地址");
            URI uri = URI.create(base.toString().replaceAll("/+$", "") + "/api/integration/witness-reports/" + endpoint);
            connection = (HttpURLConnection) uri.toURL().openConnection();
            // 禁止重定向，避免服务间凭据发送到另一个地址。
            connection.setInstanceFollowRedirects(false);
            connection.setConnectTimeout(Math.max(1000, Math.min(connectTimeout, 60000)));
            connection.setReadTimeout(Math.max(1000, Math.min(readTimeout, 60000)));
            connection.setRequestProperty("X-Witness-Api-Key", apiKey);
            if (nonce != null)
            {
                connection.setRequestProperty(WitnessReportEnvelope.VERSION_HEADER, WitnessReportEnvelope.VERSION);
                connection.setRequestProperty(WitnessReportEnvelope.NONCE_HEADER, nonce);
            }
            int code = connection.getResponseCode();
            if (code == 401 || code == 403) throw new ServiceException("计量接口鉴权失败，请检查API Key");
            if (code != 200) throw new ServiceException("计量服务暂不可用（HTTP " + code + "）");
            if (encryptedFile && !WitnessReportEnvelope.VERSION.equals(connection.getHeaderField(WitnessReportEnvelope.VERSION_HEADER)))
                throw encryptionFailure();
            if (connection.getContentLengthLong() > maxBytes) throw new ServiceException("计量响应超过允许大小");
            try (InputStream stream = connection.getInputStream())
            {
                byte[] bytes = stream.readNBytes(maxBytes + 1);
                if (bytes.length > maxBytes) throw new ServiceException("计量响应超过允许大小");
                return bytes;
            }
        }
        catch (ServiceException e) { throw e; }
        catch (java.net.SocketTimeoutException e) { throw new ServiceException("计量服务响应超时，请重试"); }
        catch (Exception e) { throw new ServiceException("无法连接计量服务，请检查配置或稍后重试"); }
        finally { if (connection != null) connection.disconnect(); }
    }

    private static boolean digits(String value) { return value != null && value.matches("[0-9]{1,20}"); }
    private static boolean loopback(String host)
    {
        return "localhost".equalsIgnoreCase(host) || "127.0.0.1".equals(host)
                || "::1".equals(host) || "[::1]".equals(host);
    }
    private static String encode(String value) { return URLEncoder.encode(value, StandardCharsets.UTF_8); }
}
