package com.liangyu.framework.config.properties;

import java.net.URI;
import lombok.Getter;
import lombok.Setter;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;
import com.liangyu.common.exception.ServiceException;

/** NAUTHM 服务端认证配置；不生成包含密码或网关 Key 的 toString。 */
@Getter
@Setter
@Component
@ConfigurationProperties(prefix = "sso.nauthm")
public class NauthmProperties
{
    private String loginUrl = "";
    private String appCode = "";
    private String username = "";
    private String password = "";
    private String appAuthKey = "";
    private String logHost = "";
    private int connectTimeoutMs = 2000;
    private int readTimeoutMs = 5000;

    /** 调用时校验，未配置 SSO 的环境仍可启动并使用原账号密码登录。 */
    public URI validatedLoginUri()
    {
        URI uri;
        try
        {
            uri = URI.create(loginUrl);
            if (!("http".equals(uri.getScheme()) || "https".equals(uri.getScheme()))
                    || uri.getHost() == null || uri.getUserInfo() != null
                    || uri.getQuery() != null || uri.getFragment() != null)
                throw new IllegalArgumentException();
        }
        catch (RuntimeException invalid)
        {
            throw new ServiceException("NAUTHM登录接口地址配置无效，请联系管理员", 503);
        }
        if (invalidIdentity(appCode) || invalidIdentity(username)
                || password == null || password.isBlank()
                || appAuthKey == null || appAuthKey.isBlank()
                || appAuthKey.chars().anyMatch(c -> c < 33 || c > 126))
            throw new ServiceException("NAUTHM接口认证配置不完整或无效，请联系管理员", 503);
        if (connectTimeoutMs < 1 || connectTimeoutMs > 60000 || readTimeoutMs < 1 || readTimeoutMs > 60000)
            throw new ServiceException("NAUTHM超时配置无效，请联系管理员", 503);
        return uri;
    }

    private boolean invalidIdentity(String value)
    {
        return value == null || value.isBlank() || !value.equals(value.trim())
                || value.contains(":") || value.chars().anyMatch(Character::isISOControl);
    }
}
