package com.liangyu.framework.security.handle;

import java.io.IOException;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.core.Authentication;
import org.springframework.security.web.authentication.logout.LogoutSuccessHandler;
import com.alibaba.fastjson2.JSON;
import com.liangyu.common.core.domain.AjaxResult;
import com.liangyu.common.core.domain.model.LoginUser;
import com.liangyu.common.utils.MessageUtils;
import com.liangyu.common.utils.ServletUtils;
import com.liangyu.common.utils.StringUtils;
import com.liangyu.framework.web.service.TokenService;
import com.liangyu.framework.web.service.AuthAuditRecorder;
import com.liangyu.framework.security.AuthCookieUtils;

/**
 * 自定义退出处理类 返回成功
 * 
 * @author liangyu
 */
@Configuration
public class LogoutSuccessHandlerImpl implements LogoutSuccessHandler
{
    @Autowired
    private TokenService tokenService;

    @Autowired
    private AuthAuditRecorder auditRecorder;

    /**
     * 退出处理
     * 
     * @return
     */
    @Override
    public void onLogoutSuccess(HttpServletRequest request, HttpServletResponse response, Authentication authentication)
            throws IOException, ServletException
    {
        // 跨站表单可能不携带 Lax Cookie，但仍能接收清 Cookie 响应，不能只检查“已有 Cookie”。
        if (!tokenService.hasTokenHeader(request) && !AuthCookieUtils.isSameOriginRequest(request))
        {
            ServletUtils.renderString(response, JSON.toJSONString(AjaxResult.error(403, "Cookie请求来源无效")));
            return;
        }
        // 即使服务端撤销失败，响应也必须尝试清除 HttpOnly Cookie；客户端另保留退出保护。
        AuthCookieUtils.clearToken(request, response);
        LoginUser loginUser = tokenService.getLoginUser(request);
        if (StringUtils.isNotNull(loginUser))
        {
            try {
                tokenService.delLoginUser(loginUser.getToken());
            } catch (RuntimeException failure) {
                auditRecorder.logout(loginUser, false);
                throw failure;
            }
            auditRecorder.logout(loginUser, true);
        }
        ServletUtils.renderString(response, JSON.toJSONString(AjaxResult.success(MessageUtils.message("user.logout.success"))));
    }
}
