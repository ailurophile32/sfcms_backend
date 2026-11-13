package com.liangyu.common.utils.http;

import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.util.Locale;
import org.springframework.web.util.UriComponentsBuilder;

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

    /** 已通过服务端白名单校验的目标端点（不含动态查询参数）。 */
    public record AllowedEndpoint(Origin origin, int explicitPort, String path, String query) { }

    private record AuthorityParts(Origin origin, int explicitPort) { }

    private record UrlParts(Origin origin, int explicitPort, String path, String query) { }

    private HttpEndpointPolicy() { }

    /** 解析仅包含 scheme://host[:port]（可选单个末尾斜杠）的严格来源，避免调用 URI.create 处理请求头。 */
    public static Origin parseOrigin(String value, boolean allowTrailingSlash)
    {
        return parseUrlParts(value, allowTrailingSlash, false).origin();
    }

    /** 解析带路径或查询串的 HTTP/HTTPS URL 来源（例如 Referer），仍拒绝用户信息、片段、换行和非法主机。 */
    public static Origin parseUrlOrigin(String value)
    {
        return parseUrlParts(value, true, true).origin();
    }

    private static UrlParts parseUrlParts(String value, boolean allowTrailingSlash, boolean allowPathAndQuery)
    {
        validateNoUnsafeChars(value, false);
        int sep = value.indexOf("://");
        if (sep <= 0) throw new IllegalArgumentException("非法地址");
        String rawScheme = value.substring(0, sep);
        String scheme;
        if ("http".equalsIgnoreCase(rawScheme)) scheme = "http";
        else if ("https".equalsIgnoreCase(rawScheme)) scheme = "https";
        else throw new IllegalArgumentException("非法地址");

        int authStart = sep + 3;
        int pathStart = -1;
        int queryStart = -1;
        for (int i = authStart; i < value.length(); i++)
        {
            char c = value.charAt(i);
            if (c == '/' && pathStart < 0 && queryStart < 0) pathStart = i;
            else if (c == '?' && queryStart < 0) queryStart = i;
        }
        int authEnd = value.length();
        if (pathStart >= 0) authEnd = pathStart;
        if (queryStart >= 0 && queryStart < authEnd) authEnd = queryStart;
        if (authEnd < value.length() && !allowPathAndQuery)
        {
            if (!(allowTrailingSlash && "/".equals(value.substring(authEnd))))
                throw new IllegalArgumentException("非法地址");
        }
        AuthorityParts authority = parseRawAuthority(scheme, value.substring(authStart, authEnd));
        String path = pathStart >= 0 ? value.substring(pathStart, queryStart >= 0 ? queryStart : value.length()) : "";
        String query = queryStart >= 0 ? value.substring(queryStart + 1) : null;
        return new UrlParts(authority.origin(), authority.explicitPort(), path, query);
    }

    private static AuthorityParts parseRawAuthority(String scheme, String authority)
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
        return new AuthorityParts(new Origin(scheme, host, effectivePort), port);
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

    /** 解析并重构为合法 HTTP/HTTPS URI，仅使用逐字符解析，避免直接对外部输入调用 URI.create。 */
    public static URI httpUri(String value)
    {
        UrlParts parts = parseUrlParts(value, true, true);
        return buildUri(parts.origin(), parts.explicitPort(), parts.path(), parts.query());
    }

    public static boolean sameOrigin(URI first, URI second)
    {
        return first.getScheme().equalsIgnoreCase(second.getScheme())
                && first.getHost().equalsIgnoreCase(second.getHost()) && port(first) == port(second);
    }

    public static URI requireAllowed(String value, String allowedOrigins)
    {
        AllowedEndpoint endpoint = requireAllowedEndpoint(value, allowedOrigins);
        return buildUri(endpoint.origin(), endpoint.explicitPort(), endpoint.path(), endpoint.query());
    }

    /** 校验静态端点必须命中服务端白名单，并绑定白名单中的标准来源，供后续仅追加安全查询参数。 */
    public static AllowedEndpoint requireAllowedEndpoint(String value, String allowedOrigins)
    {
        UrlParts actual = parseUrlParts(value, true, true);
        Origin allowed = matchAllowedOrigin(actual.origin(), allowedOrigins);
        int port = actual.explicitPort() > 0 ? allowed.port() : -1;
        return new AllowedEndpoint(allowed, port, actual.path(), actual.query());
    }

    /** 基于已鉴权端点重新装配查询串，不允许查询参数改变协议、主机、端口或路径。 */
    public static URI appendAllowedQuery(AllowedEndpoint endpoint, String encodedQuery)
    {
        if (endpoint == null) throw new IllegalArgumentException("非法地址");
        String combinedQuery = endpoint.query();
        if (encodedQuery != null && !encodedQuery.isEmpty())
        {
            validateNoUnsafeChars(encodedQuery, true);
            combinedQuery = (combinedQuery == null || combinedQuery.isEmpty())
                    ? encodedQuery
                    : combinedQuery + "&" + encodedQuery;
        }
        return buildUri(endpoint.origin(), endpoint.explicitPort(), endpoint.path(), combinedQuery);
    }

    private static Origin matchAllowedOrigin(Origin actual, String allowedOrigins)
    {
        if (allowedOrigins != null)
        {
            for (String origin : allowedOrigins.split(","))
            {
                Origin allowed = parseAllowedOrigin(origin.trim());
                if (actual.sameOrigin(allowed)) return allowed;
            }
        }
        throw new IllegalArgumentException("目标未授权");
    }

    private static Origin parseAllowedOrigin(String value)
    {
        UrlParts allowed = parseUrlParts(value, true, true);
        if ((allowed.path() != null && !allowed.path().isEmpty() && !"/".equals(allowed.path()))
                || allowed.query() != null)
            throw new IllegalArgumentException("白名单必须为来源地址");
        return allowed.origin();
    }

    private static void validateNoUnsafeChars(String value, boolean allowEmpty)
    {
        if (value == null || (!allowEmpty && value.isEmpty()) || value.length() > MAX_LENGTH)
            throw new IllegalArgumentException("非法地址");
        for (int i = 0; i < value.length(); i++)
        {
            char c = value.charAt(i);
            if (Character.isISOControl(c) || Character.isWhitespace(c) || c == '\\' || c == '#')
                throw new IllegalArgumentException("非法地址");
        }
    }

    private static URI buildUri(Origin origin, int explicitPort, String path, String query)
    {
        UriComponentsBuilder builder = UriComponentsBuilder.newInstance()
                .scheme(origin.scheme())
                .host(origin.host());
        if (explicitPort > 0)
            builder.port(explicitPort);
        if (path != null && !path.isEmpty())
            builder.path(percentEncodeNonAscii(path));
        if (query != null)
            builder.query(percentEncodeNonAscii(query));
        return builder.build(true).toUri();
    }

    private static String percentEncodeNonAscii(String value)
    {
        boolean hasNonAscii = false;
        for (int i = 0; i < value.length(); i++)
        {
            if (value.charAt(i) > 0x7F)
            {
                hasNonAscii = true;
                break;
            }
        }
        if (!hasNonAscii) return value;
        byte[] bytes = value.getBytes(StandardCharsets.UTF_8);
        StringBuilder encoded = new StringBuilder(bytes.length + 16);
        for (byte b : bytes)
        {
            int v = b & 0xFF;
            if (v <= 0x7F) encoded.append((char) v);
            else appendPercentByte(encoded, v);
        }
        return encoded.toString();
    }

    private static void appendPercentByte(StringBuilder target, int byteValue)
    {
        target.append('%');
        target.append(Character.toUpperCase(Character.forDigit((byteValue >>> 4) & 0xF, 16)));
        target.append(Character.toUpperCase(Character.forDigit(byteValue & 0xF, 16)));
    }

    private static int port(URI uri)
    {
        return uri.getPort() == -1 ? ("https".equalsIgnoreCase(uri.getScheme()) ? 443 : 80) : uri.getPort();
    }
}
