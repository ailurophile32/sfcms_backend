package com.liangyu.system.service;

import com.alibaba.fastjson2.JSONObject;
import com.liangyu.common.exception.ServiceException;
import com.liangyu.common.utils.LogSanitizer;
import com.liangyu.common.utils.http.HttpEndpointPolicy;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URI;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

/** 向档案系统申请浏览器查看链接，不上传文件或保存档案数据。 */
@Service
public class SfArchiveLinkClient
{
    private static final Logger log = LoggerFactory.getLogger(SfArchiveLinkClient.class);
    private static final int MAX_RESPONSE_BYTES = 1024 * 1024;

    @Value("${archive.generateLinkUrl:http://10.16.88.214:8080/fm2/api/open/bom/generateLink}")
    private String generateLinkUrl;
    @Value("${archive.allowed-origins:http://10.16.88.214:8080}")
    private String allowedOrigins = "http://10.16.88.214:8080";
    @Value("${archive.connect-timeout-ms:5000}")
    private int connectTimeout;
    @Value("${archive.read-timeout-ms:10000}")
    private int readTimeout;

    /** 使用服务端登录账号和前端按图号规则处理后的编号查询，失败沿用统一业务异常。 */
    public String generateLink(String account, String msCode)
    {
        if (msCode == null || msCode.isBlank())
            throw new ServiceException("文件编号不能为空");
        if (msCode.length() > 256 || hasUnsafeParamChar(msCode))
            throw new ServiceException("文件编号格式无效");
        if (account == null || account.length() > 128 || hasUnsafeParamChar(account))
            throw new ServiceException("用户信息格式无效");

        HttpURLConnection connection = null;
        try
        {
            HttpEndpointPolicy.AllowedEndpoint endpoint = validateEndpoint();
            // 分别编码参数，保留编号中的 +、&、/ 等字符含义，仅附加到已校验端点的查询串。
            String query = "account=" + URLEncoder.encode(account, StandardCharsets.UTF_8)
                    + "&msCode=" + URLEncoder.encode(msCode, StandardCharsets.UTF_8);
            URI uri = HttpEndpointPolicy.appendAllowedQuery(endpoint, query);
            connection = (HttpURLConnection) uri.toURL().openConnection();
            connection.setRequestMethod("GET");
            connection.setInstanceFollowRedirects(false);
            connection.setConnectTimeout(Math.max(1000, Math.min(connectTimeout, 60000)));
            connection.setReadTimeout(Math.max(1000, Math.min(readTimeout, 60000)));
            int status = connection.getResponseCode();
            if (status != 200)
                throw new ServiceException("档案系统查询失败（HTTP " + status + "）");
            if (connection.getContentLengthLong() > MAX_RESPONSE_BYTES)
                throw new ServiceException("档案系统响应超过允许大小");

            try (InputStream stream = connection.getInputStream())
            {
                byte[] bytes = stream.readNBytes(MAX_RESPONSE_BYTES + 1);
                if (bytes.length > MAX_RESPONSE_BYTES)
                    throw new ServiceException("档案系统响应超过允许大小");
                String body = new String(bytes, StandardCharsets.UTF_8);
                JSONObject response = body.isBlank() ? null : JSONObject.parseObject(body);
                if (response == null) throw new ServiceException("档案系统未返回数据");
                Object code = response.get("code");
                if (!(code instanceof Number number) || number.intValue() != 200 || response.get("data") == null)
                {
                    String message = response.getString("msg");
                    throw new ServiceException(message == null ? "档案系统查询失败" : message);
                }
                String link = response.getString("data");
                // 返回值将用于浏览器导航，只接受 HTTP(S) 查看地址。
                URI linkUri = URI.create(link);
                if (!("http".equalsIgnoreCase(linkUri.getScheme()) || "https".equalsIgnoreCase(linkUri.getScheme()))
                        || linkUri.getHost() == null)
                    throw new ServiceException("档案系统未返回有效查看链接");
                return link;
            }
        }
        catch (ServiceException e) { throw e; }
        catch (java.net.SocketTimeoutException e) { throw new ServiceException("档案系统响应超时，请稍后重试"); }
        catch (Exception e)
        {
            log.error("档案系统查看链接生成失败 endpoint={}, errorType={}",
                    LogSanitizer.endpoint(generateLinkUrl), e.getClass().getSimpleName());
            throw new ServiceException("档案系统查看链接生成失败，请稍后重试");
        }
        finally { if (connection != null) connection.disconnect(); }
    }

    private static boolean hasUnsafeParamChar(String value)
    {
        for (int i = 0; i < value.length(); i++)
        {
            char c = value.charAt(i);
            if (Character.isISOControl(c) || c == '\\' || c == '#')
                return true;
        }
        return false;
    }

    private HttpEndpointPolicy.AllowedEndpoint validateEndpoint()
    {
        try
        {
            return HttpEndpointPolicy.requireAllowedEndpoint(generateLinkUrl, allowedOrigins);
        }
        catch (IllegalArgumentException | NullPointerException e)
        {
            throw new ServiceException("档案系统接口地址配置无效，请联系管理员");
        }
    }
}
