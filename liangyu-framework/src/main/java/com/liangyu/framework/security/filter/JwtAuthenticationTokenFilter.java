package com.liangyu.framework.security.filter;

import java.io.IOException;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.authentication.WebAuthenticationDetailsSource;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;
import com.alibaba.fastjson2.JSON;
import com.liangyu.common.constant.HttpStatus;
import com.liangyu.common.core.domain.AjaxResult;
import com.liangyu.common.core.domain.model.LoginUser;
import com.liangyu.common.utils.SecurityUtils;
import com.liangyu.common.utils.ServletUtils;
import com.liangyu.common.utils.StringUtils;
import com.liangyu.framework.web.service.TokenService;
import com.liangyu.framework.security.AuthCookieUtils;

/**
 * token过滤器 验证token有效性
 * 
 * @author liangyu
 */
@Component
public class JwtAuthenticationTokenFilter extends OncePerRequestFilter
{
    @Autowired
    private TokenService tokenService;

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException
    {
        LoginUser loginUser = tokenService.getLoginUser(request);
        String token = tokenService.getToken(request);
        if (token != null && StringUtils.isNull(loginUser))
        {
            // 仅清除本次选中的失效 Cookie，过期 Header 不应清掉其他窗口的有效 Cookie。
            if (tokenService.usesCookie(request)) AuthCookieUtils.clearToken(request, response);
            ServletUtils.renderString(response, JSON.toJSONString(AjaxResult.error(HttpStatus.UNAUTHORIZED, "登录状态已过期，请重新登录")));
            return;
        }
        if (StringUtils.isNotNull(loginUser) && StringUtils.isNull(SecurityUtils.getAuthentication()))
        {
            // Cookie 通道不能继承 Header 通道无需 CSRF 检查的假设。
            if (tokenService.usesCookie(request) && !AuthCookieUtils.isSafeMethod(request) && !AuthCookieUtils.isSameOriginRequest(request))
            {
                ServletUtils.renderString(response, JSON.toJSONString(AjaxResult.error(HttpStatus.FORBIDDEN, "Cookie请求来源无效")));
                return;
            }
            tokenService.verifyToken(loginUser);
            AuthCookieUtils.writeToken(request, response, token);
            UsernamePasswordAuthenticationToken authenticationToken = new UsernamePasswordAuthenticationToken(loginUser, null, loginUser.getAuthorities());
            authenticationToken.setDetails(new WebAuthenticationDetailsSource().buildDetails(request));
            SecurityContextHolder.getContext().setAuthentication(authenticationToken);
        }
        chain.doFilter(request, response);
    }
}
