package com.liangyu.common.utils.http;

import java.net.URI;
import java.util.Locale;

/** HTTP 目标及来源校验；白名单必须来自服务端配置，不接受请求提供。 */
public final class HttpEndpointPolicy
{
    private static final int MAX_LENGTH = 8192;

    /** 标准化 HTTP/HTTPS 来源（协议、小写主机、归一化端口），供请求头与白名单比对使用。 */
    public record Origin(String scheme, String host, int port)
    {
        public boolean sameOrigin(Origin other)
        {
            return other != null && scheme.equalsIgnoreCase(other.scheme)
                    && host.equalsIgnoreCase(other.host) && port == other.port;
        }
    }

    private HttpEndpointPolicy() { }

    /** 解析仅包含 scheme://host[:port]（可选单个末尾斜杠）的严格来源，避免调用 URI.create 处理请求头。 */
    public static Origin parseOrigin(String value, boolean allowTrailingSlash)
    {
        return parseOriginInternal(value, allowTrailingSlash, false);
    }

    /** 解析带路径或查询串的 HTTP/HTTPS URL 来源（例如 Referer），仍拒绝用户信息、片段、换行和非法主机。 */
    public static Origin parseUrlOrigin(String value)
    {
        return parseOriginInternal(value, true, true);
    }

    private static Origin parseOriginInternal(String value, boolean allowTrailingSlash, boolean allowPathAndQuery)
    {
        if (value == null || value.isEmpty() || value.length() > MAX_LENGTH)
            throw new IllegalArgumentException("非法地址");
        for (int i = 0; i < value.length(); i++)
        {
            char c = value.charAt(i);
            if (Character.isISOControl(c) || Character.isWhitespace(c) || c == '\\')
                throw new IllegalArgumentException("非法地址");
        }
        int sep = value.indexOf("://");
        if (sep <= 0) throw new IllegalArgumentException("非法地址");
        String rawScheme = value.substring(0, sep);
        String scheme;
        if ("http".equalsIgnoreCase(rawScheme)) scheme = "http";
        else if ("https".equalsIgnoreCase(rawScheme)) scheme = "https";
        else throw new IllegalArgumentException("非法地址");

        int authStart = sep + 3;
        int authEnd = value.length();
        for (int i = authStart; i < value.length(); i++)
        {
            char c = value.charAt(i);
            if (c == '#') throw new IllegalArgumentException("非法地址");
            if (c == '/' || c == '?')
            {
                if (authEnd == value.length()) authEnd = i;
            }
        }
        if (authEnd < value.length() && !allowPathAndQuery)
        {
            if (!(allowTrailingSlash && value.substring(authEnd).equals("/")))
                throw new IllegalArgumentException("非法地址");
        }
        return parseAuthority(scheme, value.substring(authStart, authEnd));
    }

    private static Origin parseAuthority(String scheme, String authority)
    {
        if (authority.isEmpty() || authority.indexOf('@') >= 0 || authority.indexOf(',') >= 0)
            throw new IllegalArgumentException("非法地址");
        String host;
        int port = -1;
        if (authority.startsWith("["))
        {
            int close = authority.indexOf(']');
            if (close <= 1) throw new IllegalArgumentException("非法地址");
            host = authority.substring(0, close + 1).toLowerCase(Locale.ROOT);
            if (!isValidIpv6BracketHost(host)) throw new IllegalArgumentException("非法地址");
            String rest = authority.substring(close + 1);
            if (!rest.isEmpty())
            {
                if (!rest.startsWith(":")) throw new IllegalArgumentException("非法地址");
                port = parsePort(rest.substring(1));
            }
        }
        else
        {
            int colon = authority.indexOf(':');
            if (colon >= 0)
            {
                if (authority.indexOf(':', colon + 1) >= 0) throw new IllegalArgumentException("非法地址");
                host = authority.substring(0, colon);
                port = parsePort(authority.substring(colon + 1));
            }
            else
            {
                host = authority;
            }
            if (!isValidHostname(host)) throw new IllegalArgumentException("非法地址");
            host = host.toLowerCase(Locale.ROOT);
        }
        int effectivePort = port > 0 ? port : ("https".equals(scheme) ? 443 : 80);
        return new Origin(scheme, host, effectivePort);
    }

    private static boolean isValidHostname(String host)
    {
        if (host.isEmpty() || host.length() > 255
                || host.startsWith(".") || host.endsWith(".")
                || host.startsWith("-") || host.endsWith("-")
                || host.contains("..")) return false;
        for (int i = 0; i < host.length(); i++)
        {
            char c = host.charAt(i);
            boolean allowed = (c >= 'a' && c <= 'z') || (c >= 'A' && c <= 'Z')
                    || (c >= '0' && c <= '9') || c == '.' || c == '-';
            if (!allowed) return false;
        }
        return true;
    }

    private static boolean isValidIpv6BracketHost(String host)
    {
        String inner = host.substring(1, host.length() - 1);
        if (inner.isEmpty() || inner.indexOf(':') < 0) return false;
        for (int i = 0; i < inner.length(); i++)
        {
            char c = inner.charAt(i);
            boolean hex = (c >= '0' && c <= '9') || (c >= 'a' && c <= 'f') || (c >= 'A' && c <= 'F');
            if (!hex && c != ':' && c != '.') return false;
        }
        return true;
    }

    private static int parsePort(String text)
    {
        if (text.isEmpty() || text.length() > 5) throw new IllegalArgumentException("非法地址");
        int value = 0;
        for (int i = 0; i < text.length(); i++)
        {
            char c = text.charAt(i);
            if (c < '0' || c > '9') throw new IllegalArgumentException("非法地址");
            value = value * 10 + (c - '0');
        }
        if (value < 1 || value > 65535) throw new IllegalArgumentException("非法地址");
        return value;
    }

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
