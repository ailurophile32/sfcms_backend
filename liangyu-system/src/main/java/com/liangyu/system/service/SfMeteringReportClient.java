package com.liangyu.system.service;

import com.alibaba.fastjson2.JSONObject;
import com.liangyu.common.exception.ServiceException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URI;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.HexFormat;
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
    @Value("${integration.metering.connect-timeout-ms:5000}")
    private int connectTimeout;
    @Value("${integration.metering.read-timeout-ms:30000}")
    private int readTimeout;

    /** 已核验内容摘要的远端正式报告，供本地文件快照保存使用。 */
    public record Report(JSONObject metadata, byte[] content) {}

    /** 查询最新正式报告并读取同一摘要的文件；更新竞态时明确失败，不悄悄切换版本。 */
    public Report fetch(String gaugeNo)
    {
        if (gaugeNo == null || gaugeNo.isBlank() || gaugeNo.length() > 100)
            throw new ServiceException("请输入有效量具编号");
        JSONObject response = JSONObject.parseObject(new String(get("latest?no=" + encode(gaugeNo.trim()),
                1024 * 1024), StandardCharsets.UTF_8));
        JSONObject status = response.getJSONObject("status");
        if (status == null || status.getIntValue("code") != 20000)
            throw new ServiceException("计量系统：" + response.getString("body"));
        JSONObject data = response.getJSONObject("body");
        if (data == null || !gaugeNo.trim().equals(data.getString("gaugeNo"))
                || !digits(data.getString("reportId")) || !digits(data.getString("recordId"))
                || data.getString("sha256") == null || !data.getString("sha256").matches("[a-f0-9]{64}"))
            throw new ServiceException("计量报告返回数据不完整");
        byte[] bytes = get("file?recordId=" + data.getString("recordId") + "&reportId="
                + data.getString("reportId") + "&sha256=" + data.getString("sha256"), 50 * 1024 * 1024);
        try
        {
            String actual = HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes));
            if (!actual.equals(data.getString("sha256")) || bytes.length < 5
                    || !new String(bytes, 0, 5, StandardCharsets.US_ASCII).equals("%PDF-"))
                throw new ServiceException("报告文件已变化或不是有效PDF，请重新查询");
            return new Report(data, bytes);
        }
        catch (java.security.NoSuchAlgorithmException e)
        {
            throw new IllegalStateException(e);
        }
    }

    private byte[] get(String endpoint, int maxBytes)
    {
        if (baseUrl == null || baseUrl.isBlank() || apiKey == null || apiKey.length() < 16)
            throw new ServiceException("计量报告集成尚未配置，请联系管理员设置服务地址和API Key");
        HttpURLConnection connection = null;
        try
        {
            URI uri = URI.create(baseUrl.replaceAll("/+$", "") + "/api/integration/witness-reports/" + endpoint);
            if (!("http".equals(uri.getScheme()) || "https".equals(uri.getScheme()))
                    || uri.getHost() == null || uri.getUserInfo() != null || uri.getFragment() != null)
                throw new ServiceException("计量服务地址配置无效");
            connection = (HttpURLConnection) uri.toURL().openConnection();
            // 禁止重定向，避免服务间凭据发送到另一个地址。
            connection.setInstanceFollowRedirects(false);
            connection.setConnectTimeout(Math.max(1000, Math.min(connectTimeout, 60000)));
            connection.setReadTimeout(Math.max(1000, Math.min(readTimeout, 60000)));
            connection.setRequestProperty("X-Witness-Api-Key", apiKey);
            int code = connection.getResponseCode();
            if (code == 401 || code == 403) throw new ServiceException("计量接口鉴权失败，请检查API Key");
            if (code != 200) throw new ServiceException("计量服务暂不可用（HTTP " + code + "）");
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
    private static String encode(String value) { return URLEncoder.encode(value, StandardCharsets.UTF_8); }
}
