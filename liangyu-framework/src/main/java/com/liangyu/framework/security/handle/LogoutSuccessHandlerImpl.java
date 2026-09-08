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
