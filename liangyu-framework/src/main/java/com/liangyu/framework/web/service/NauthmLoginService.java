package com.liangyu.framework.web.service;

import java.io.IOException;
import java.net.HttpURLConnection;
import java.net.SocketTimeoutException;
import java.net.URI;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.Map;
import jakarta.servlet.http.Cookie;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.stereotype.Service;
import com.alibaba.fastjson2.JSON;
import com.alibaba.fastjson2.JSONObject;
import com.liangyu.common.exception.ServiceException;
import com.liangyu.common.utils.ip.IpUtils;
import com.liangyu.framework.config.properties.NauthmProperties;

/** 仅将门户 Cookie 交给 NAUTHM 验证，返回已验证工号；不签发本地会话或创建用户。 */
@Service
public class NauthmLoginService
{
    private static final int MAX_TOKEN_LENGTH = 8192;
    private static final int MAX_RESPONSE_BYTES = 64 * 1024;
    private final NauthmProperties properties;

    public NauthmLoginService(NauthmProperties properties)
    {
        this.properties = properties;
    }

    /** 调用方先做同源检查；失败只抛出固定文案，不暴露上游响应、令牌或接口凭据。 */
    public String authenticate(HttpServletRequest request)
    {
        String token = readPortalToken(request);
        URI baseUri = properties.validatedLoginUri();
        // NAUTHM_ACCOUNT_01 将网关 Key 放在查询参数，单独配置并编码，避免特殊字符改变参数边界。
        URI endpoint = URI.create(baseUri.toASCIIString() + "?X-Sec-App-Auth-Key="
                + URLEncoder.encode(properties.getAppAuthKey(), StandardCharsets.UTF_8));
        String host = properties.getLogHost();
        if (host == null || host.isBlank()) host = request.getLocalAddr();
        String ip = IpUtils.getIpAddr(request);
        if (host == null || host.isBlank() || ip == null || ip.isBlank())
            throw new ServiceException("无法确定NAUTHM登录日志中的客户端IP或服务器地址", 503);
        byte[] body = JSON.toJSONBytes(Map.of("token", token, "hasCompanyInfo", false, "hasAuthInfo", false,
                "logInfo", Map.of("ip", ip, "host", host)));
        // NAUTHM 文档要求三段拼接，不能使用只接受普通 username:password 的 Basic 封装。
        String basic = Base64.getEncoder().encodeToString((properties.getAppCode() + ":"
                + properties.getUsername() + ":" + properties.getPassword()).getBytes(StandardCharsets.UTF_8));
        HttpURLConnection connection = null;
        try
        {
            connection = (HttpURLConnection) endpoint.toURL().openConnection();
            // 登录不自动重试或跟随重定向，避免把门户令牌和接口凭据发送到其他地址。
            connection.setInstanceFollowRedirects(false);
            connection.setRequestMethod("POST");
            connection.setConnectTimeout(properties.getConnectTimeoutMs());
            connection.setReadTimeout(properties.getReadTimeoutMs());
            connection.setRequestProperty("Content-Type", "application/json;charset=UTF-8");
            connection.setRequestProperty("Accept", "application/json");
            connection.setRequestProperty("Authorization", "Basic " + basic);
            connection.setDoOutput(true);
            connection.setFixedLengthStreamingMode(body.length);
            try (var stream = connection.getOutputStream()) { stream.write(body); }
            if (connection.getResponseCode() != 200)
                throw new ServiceException("NAUTHM登录接口请求失败，请联系管理员", 502);
            if (connection.getContentLengthLong() > MAX_RESPONSE_BYTES) throw invalidResponse();
            try (var stream = connection.getInputStream())
            {
                byte[] bytes = stream.readNBytes(MAX_RESPONSE_BYTES + 1);
                if (bytes.length > MAX_RESPONSE_BYTES) throw invalidResponse();
                return verifiedAccount(bytes);
            }
        }
        catch (SocketTimeoutException timeout)
        {
            throw new ServiceException("NAUTHM登录接口响应超时，请稍后重试或使用账号密码登录", 504);
        }
        catch (IOException unavailable)
        {
            throw new ServiceException("NAUTHM登录接口无法连接，请联系管理员", 502);
        }
        finally
        {
            if (connection != null) connection.disconnect();
        }
    }

    private String readPortalToken(HttpServletRequest request)
    {
        String token = null;
        if (request.getCookies() != null)
        {
            for (Cookie cookie : request.getCookies())
            {
                // 接口资料与门户示例的 Cookie 名大小写不同；多个匹配项一律拒绝，避免身份歧义。
                if ("LtpaToken".equalsIgnoreCase(cookie.getName()))
                {
                    if (token != null) throw new ServiceException("门户令牌Cookie重复，请重新登录门户", 403);
                    token = cookie.getValue() == null ? "" : cookie.getValue();
                }
            }
        }
        if (token == null || token.isBlank())
            throw new ServiceException("未收到门户LtpaToken，请从门户进入或使用账号密码登录", 403);
        if (token.length() > MAX_TOKEN_LENGTH || token.chars().anyMatch(Character::isISOControl))
            throw new ServiceException("门户令牌格式无效，请重新登录门户", 403);
        // 令牌是不透明凭据，不能 trim、URL decode 或把其中的 '+' 改为空格。
        return token;
    }

    private String verifiedAccount(byte[] bytes)
    {
        JSONObject result;
        try { result = JSON.parseObject(new String(bytes, StandardCharsets.UTF_8)); }
        catch (RuntimeException invalid) { throw invalidResponse(); }
        if (result == null || !(result.get("isError") instanceof Boolean)) throw invalidResponse();
        if (Boolean.TRUE.equals(result.get("isError")))
            throw new ServiceException("门户身份验证失败，请重新登录门户或使用账号密码登录", 403);
        if (!(result.get("account") instanceof JSONObject account)) throw invalidResponse();
        if (!(account.get("isLocked") instanceof Boolean) || !(account.get("isLeaved") instanceof Boolean))
            throw invalidResponse();
        if (Boolean.TRUE.equals(account.get("isLocked")) || Boolean.TRUE.equals(account.get("isLeaved")))
            throw new ServiceException("门户账号已锁定或离职，无法单点登录", 403);
        if (!(account.get("code") instanceof String code) || code.isBlank() || code.length() > 64
                || code.chars().anyMatch(Character::isISOControl)) throw invalidResponse();
        // 工号始终按字符串处理，保留前导零和字母，禁止回退到浏览器提交的身份。
        return code.trim();
    }

    private ServiceException invalidResponse()
    {
        return new ServiceException("NAUTHM登录接口返回数据不完整或格式异常，请联系管理员", 502);
    }
}
