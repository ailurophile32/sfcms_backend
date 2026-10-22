package com.liangyu.framework.security;

import java.net.URI;
import java.time.Duration;
import jakarta.servlet.http.Cookie;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseCookie;

/** 应用 JWT Cookie 的读写与同源保护；AUTH_USER 仅用于登录，不替代业务 JWT。 */
public final class AuthCookieUtils
{
    public static final String TOKEN_COOKIE = "AuthToken";
    private static final Duration COOKIE_AGE = Duration.ofHours(6);

    private AuthCookieUtils() {}

    /** 返回唯一同名 Cookie；缺失返回 null，重复返回空值，避免不同路径 Cookie 的身份歧义。 */
    public static String readCookie(HttpServletRequest request, String name)
    {
        String value = null;
        if (request.getCookies() != null)
        {
            for (Cookie cookie : request.getCookies())
            {
                if (name.equals(cookie.getName()))
                {
                    if (value != null) return "";
                    value = cookie.getValue() == null ? "" : cookie.getValue();
                }
            }
        }
        return value;
    }

    /** 下发同一种 JWT；浏览器保存六小时不改变现有服务端会话有效期。 */
    public static void writeToken(HttpServletRequest request, HttpServletResponse response, String token)
    {
        write(request, response, token, COOKIE_AGE);
    }

    /** 退出或凭据失效时清除应用 Cookie，不删除由客户上游维护的 AUTH_USER。 */
    public static void clearToken(HttpServletRequest request, HttpServletResponse response)
    {
        write(request, response, "", Duration.ZERO);
    }

    private static void write(HttpServletRequest request, HttpServletResponse response, String token, Duration age)
    {
        response.setHeader(HttpHeaders.CACHE_CONTROL, "no-store");
        response.addHeader(HttpHeaders.SET_COOKIE, ResponseCookie.from(TOKEN_COOKIE, token)
                .httpOnly(true).secure(request.isSecure()).sameSite("Lax").path("/").maxAge(age).build().toString());
    }

    /** Cookie 自动随浏览器发送，因此 Cookie 写请求及 SSO/退出必须拒绝跨源请求。 */
    public static boolean isSameOriginRequest(HttpServletRequest request)
    {
        String site = request.getHeader("Sec-Fetch-Site");
        if (site != null && !"same-origin".equals(site) && !"none".equals(site)) return false;
        String origin = request.getHeader("Origin");
        if (origin != null)
        {
            try
            {
                URI uri = URI.create(origin);
                String host = request.getHeader("Host");
                // IIS/反代必须保留原 Host；不信任浏览器可填写的 X-Forwarded-Host。
                return ("http".equals(uri.getScheme()) || "https".equals(uri.getScheme()))
                        && uri.getUserInfo() == null && uri.getQuery() == null && uri.getFragment() == null
                        && (uri.getRawPath() == null || uri.getRawPath().isEmpty())
                        && uri.getRawAuthority() != null && uri.getRawAuthority().equalsIgnoreCase(host);
            }
            catch (IllegalArgumentException ignored) { return false; }
        }
        // 非浏览器 Cookie 客户端可带显式标记；跨源网页不能在无预检时附加此 Header。
        return "same-origin".equals(site) || "1".equals(request.getHeader("X-SFJZ-Request"));
    }

    /** 只对自动携带 Cookie 的写请求应用来源检查，不影响原有显式 Header 客户端。 */
    public static boolean isSafeMethod(HttpServletRequest request)
    {
        return switch (request.getMethod()) { case "GET", "HEAD", "OPTIONS" -> true; default -> false; };
    }
}
