package com.liangyu.common.utils.http;

import java.net.URI;

/** HTTP 目标及来源校验；白名单必须来自服务端配置，不接受请求提供。 */
public final class HttpEndpointPolicy
{
    private HttpEndpointPolicy() { }

    public static URI httpUri(String value)
    {
        if (value == null || value.length() > 8192
                || value.chars().anyMatch(Character::isISOControl)) throw new IllegalArgumentException("非法地址");
        URI uri = URI.create(value);
        if (!("http".equalsIgnoreCase(uri.getScheme()) || "https".equalsIgnoreCase(uri.getScheme()))
                || uri.getHost() == null || uri.getUserInfo() != null || uri.getFragment() != null
                || uri.getPort() < -1 || uri.getPort() == 0 || uri.getPort() > 65535)
            throw new IllegalArgumentException("非法地址");
        return uri;
    }

    public static boolean sameOrigin(URI first, URI second)
    {
        return first.getScheme().equalsIgnoreCase(second.getScheme())
                && first.getHost().equalsIgnoreCase(second.getHost()) && port(first) == port(second);
    }

    public static URI requireAllowed(String value, String allowedOrigins)
    {
        URI actual = httpUri(value);
        if (allowedOrigins != null)
            for (String origin : allowedOrigins.split(","))
            {
                URI allowed = httpUri(origin.trim());
                if (allowed.getRawQuery() != null || (allowed.getRawPath() != null
                        && !allowed.getRawPath().isEmpty() && !"/".equals(allowed.getRawPath())))
                    throw new IllegalArgumentException("白名单必须为来源地址");
                if (sameOrigin(actual, allowed)) return actual;
            }
        throw new IllegalArgumentException("目标未授权");
    }

    private static int port(URI uri)
    {
        return uri.getPort() == -1 ? ("https".equalsIgnoreCase(uri.getScheme()) ? 443 : 80) : uri.getPort();
    }
}
