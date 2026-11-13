package com.liangyu.common.filter;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import jakarta.servlet.Filter;
import jakarta.servlet.FilterChain;
import jakarta.servlet.FilterConfig;
import jakarta.servlet.ServletException;
import jakarta.servlet.ServletRequest;
import jakarta.servlet.ServletResponse;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import com.liangyu.common.utils.StringUtils;
import com.liangyu.common.enums.HttpMethod;

/**
 * 防止XSS攻击的过滤器
 * 
 * @author liangyu
 */
public class XssFilter implements Filter
{
    /**
     * 排除链接
     */
    public List<String> excludes = new ArrayList<>();
    private final List<SafePathPattern> excludePatterns = new ArrayList<>();

    @Override
    public void init(FilterConfig filterConfig) throws ServletException
    {
        String tempExcludes = filterConfig.getInitParameter("excludes");
        excludes.clear();
        excludePatterns.clear();
        if (StringUtils.isNotEmpty(tempExcludes))
        {
            String[] urls = tempExcludes.split(",");
            if (urls.length > 64) throw new ServletException("XSS 排除规则不能超过64条");
            for (String url : urls)
            {
                try
                {
                    String pattern = url.trim();
                    excludePatterns.add(new SafePathPattern(pattern));
                    excludes.add(pattern);
                }
                catch (IllegalArgumentException invalid) { throw new ServletException("XSS 排除规则格式无效"); }
            }
        }
    }

    @Override
    public void doFilter(ServletRequest request, ServletResponse response, FilterChain chain)
            throws IOException, ServletException
    {
        HttpServletRequest req = (HttpServletRequest) request;
        HttpServletResponse resp = (HttpServletResponse) response;
        if (req.getServletPath() != null && req.getServletPath().length() > SafePathPattern.MAX_PATH_LENGTH)
        {
            resp.sendError(HttpServletResponse.SC_REQUEST_URI_TOO_LONG);
            return;
        }
        if (handleExcludeURL(req, resp))
        {
            chain.doFilter(request, response);
            return;
        }
        XssHttpServletRequestWrapper xssRequest = new XssHttpServletRequestWrapper((HttpServletRequest) request);
        chain.doFilter(xssRequest, response);
    }

    private boolean handleExcludeURL(HttpServletRequest request, HttpServletResponse response)
    {
        String url = request.getServletPath();
        String method = request.getMethod();
        // GET DELETE 不过滤
        HttpMethod resolved = method == null ? null : HttpMethod.resolve(method);
        if (method == null || resolved == HttpMethod.GET || resolved == HttpMethod.DELETE)
        {
            return true;
        }
        return excludePatterns.stream().anyMatch(pattern -> pattern.matches(url));
    }

    @Override
    public void destroy()
    {

    }
}
