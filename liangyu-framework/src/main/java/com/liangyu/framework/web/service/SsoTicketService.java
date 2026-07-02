package com.liangyu.framework.web.service;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.Base64;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import com.liangyu.common.exception.ServiceException;
import com.liangyu.common.utils.StringUtils;

@Component
public class SsoTicketService
{
    @Value("${sso.ticket-secret:}")
    private String ticketSecret;

    @Value("${sso.ticket-ttl-seconds:60}")
    private long ticketTtlSeconds;

    public String parseUserName(String ticket)
    {
        if (StringUtils.isEmpty(ticketSecret))
        {
            throw new ServiceException("SSO票据密钥未配置");
        }
        String[] parts = StringUtils.trim(ticket).split("\\.", -1);
        if (parts.length != 2 || StringUtils.isEmpty(parts[0]) || StringUtils.isEmpty(parts[1]))
        {
            throw new ServiceException("SSO票据格式错误");
        }
        if (!constantTimeEquals(sign(parts[0]), parts[1]))
        {
            throw new ServiceException("SSO票据签名无效");
        }

        String payload = new String(Base64.getUrlDecoder().decode(parts[0]), StandardCharsets.UTF_8);
        String[] values = payload.split("\\|", -1);
        if (values.length != 2 || StringUtils.isEmpty(values[0]))
        {
            throw new ServiceException("SSO票据内容无效");
        }

        long issuedAt;
        try
        {
            issuedAt = Long.parseLong(values[1]);
        }
        catch (NumberFormatException e)
        {
            throw new ServiceException("SSO票据时间无效");
        }

        long now = Instant.now().getEpochSecond();
        if (issuedAt > now + ticketTtlSeconds || now - issuedAt > ticketTtlSeconds)
        {
            throw new ServiceException("SSO票据已过期");
        }
        return normalizeUserName(values[0]);
    }

    private String normalizeUserName(String value)
    {
        String userName = StringUtils.trim(value);
        int slash = Math.max(userName.lastIndexOf('\\'), userName.lastIndexOf('/'));
        if (slash >= 0)
        {
            userName = userName.substring(slash + 1);
        }
        int at = userName.indexOf('@');
        if (at >= 0)
        {
            userName = userName.substring(0, at);
        }
        if (StringUtils.isEmpty(userName))
        {
            throw new ServiceException("SSO票据账号为空");
        }
        return userName;
    }

    private String sign(String payload)
    {
        try
        {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(ticketSecret.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
            return Base64.getUrlEncoder().withoutPadding()
                    .encodeToString(mac.doFinal(payload.getBytes(StandardCharsets.UTF_8)));
        }
        catch (Exception e)
        {
            throw new ServiceException("SSO票据签名失败");
        }
    }

    private boolean constantTimeEquals(String left, String right)
    {
        return java.security.MessageDigest.isEqual(
                left.getBytes(StandardCharsets.UTF_8),
                right.getBytes(StandardCharsets.UTF_8));
    }
}
