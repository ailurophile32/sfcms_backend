package com.liangyu.common.filter;

import java.io.IOException;
import java.net.URI;
import com.liangyu.common.utils.http.HttpEndpointPolicy;
import java.util.Arrays;
import java.util.List;
import jakarta.servlet.Filter;
import jakarta.servlet.FilterChain;
import jakarta.servlet.FilterConfig;
import jakarta.servlet.ServletException;
import jakarta.servlet.ServletRequest;
import jakarta.servlet.ServletResponse;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

/**
 * 防盗链过滤器
 * 
 * @author liangyu
 */
public class RefererFilter implements Filter
{
    /**
     * 允许的域名列表
     */
    public List<String> allowedDomains;

    @Override
    public void init(FilterConfig filterConfig) throws ServletException
    {
        String domains = filterConfig.getInitParameter("allowedDomains");
        this.allowedDomains = domains == null ? List.of() : Arrays.stream(domains.split(","))
                .map(String::trim).filter(domain -> !domain.isEmpty()).toList();
    }

    @Override
    public void doFilter(ServletRequest request, ServletResponse response, FilterChain chain)
            throws IOException, ServletException
    {
        HttpServletRequest req = (HttpServletRequest) request;
        HttpServletResponse resp = (HttpServletResponse) response;

        String referer = req.getHeader("Referer");

        // 如果Referer为空，拒绝访问
        if (referer == null || referer.isEmpty())
        {
            resp.sendError(HttpServletResponse.SC_FORBIDDEN, "Access denied: Referer header is required");
            return;
        }

        // 检查Referer是否在允许的域名列表中
        boolean allowed = false;
        for (String domain : allowedDomains)
        {
            if (matchesOrigin(referer, domain))
            {
                allowed = true;
                break;
            }
        }

        // 根据检查结果决定是否放行
        if (allowed)
        {
            chain.doFilter(request, response);
        }
        else
        {
            resp.sendError(HttpServletResponse.SC_FORBIDDEN, "Access denied: Referer is not allowed");
        }
    }

    private boolean matchesOrigin(String referer, String domain)
    {
        try
        {
            URI actual = HttpEndpointPolicy.httpUri(referer);
            boolean hasScheme = domain.contains("://");
            URI expected = HttpEndpointPolicy.httpUri(hasScheme ? domain : actual.getScheme() + "://" + domain);
            String scheme = actual.getScheme();
            if (!("http".equalsIgnoreCase(scheme) || "https".equalsIgnoreCase(scheme))
                    || actual.getHost() == null || expected.getHost() == null
                    || actual.getRawUserInfo() != null || expected.getRawUserInfo() != null
                    || expected.getRawQuery() != null || expected.getRawFragment() != null
                    || (expected.getRawPath() != null && !expected.getRawPath().isEmpty() && !"/".equals(expected.getRawPath())))
                return false;
            if (hasScheme && !scheme.equalsIgnoreCase(expected.getScheme())) return false;
            int defaultPort = "https".equalsIgnoreCase(scheme) ? 443 : 80;
            int actualPort = actual.getPort() == -1 ? defaultPort : actual.getPort();
            int expectedPort = expected.getPort() == -1 ? defaultPort : expected.getPort();
            return actual.getHost().equalsIgnoreCase(expected.getHost()) && actualPort == expectedPort;
        }
        catch (IllegalArgumentException exception)
        {
            return false;
        }
    }

    @Override
    public void destroy()
    {

    }
}
