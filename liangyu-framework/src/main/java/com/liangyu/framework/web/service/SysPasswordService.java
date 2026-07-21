package com.liangyu.framework.web.service;

import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Component;
import com.liangyu.common.core.domain.entity.SysUser;
import com.liangyu.common.exception.user.UserPasswordNotMatchException;
import com.liangyu.common.utils.SecurityUtils;
import com.liangyu.framework.security.context.AuthenticationContextHolder;

/**
 * 登录密码方法
 * 
 * @author liangyu
 */
@Component
public class SysPasswordService
{
    public void validate(SysUser user)
    {
        Authentication usernamePasswordAuthenticationToken = AuthenticationContextHolder.getContext();
        String password = usernamePasswordAuthenticationToken.getCredentials().toString();

        if (!matches(user, password))
        {
            throw new UserPasswordNotMatchException();
        }
    }

    public boolean matches(SysUser user, String rawPassword)
    {
        return SecurityUtils.matchesPassword(rawPassword, user.getPassword());
    }
}
