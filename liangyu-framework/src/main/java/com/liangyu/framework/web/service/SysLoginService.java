package com.liangyu.framework.web.service;

import jakarta.annotation.Resource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Component;
import com.liangyu.common.constant.CacheConstants;
import com.liangyu.common.constant.UserConstants;
import com.liangyu.common.core.domain.entity.SysUser;
import com.liangyu.common.core.domain.model.LoginUser;
import com.liangyu.common.core.redis.RedisCache;
import com.liangyu.common.enums.UserStatus;
import com.liangyu.common.enums.AuthLoginMethod;
import com.liangyu.common.exception.ServiceException;
import com.liangyu.common.exception.user.BlackListException;
import com.liangyu.common.exception.user.CaptchaException;
import com.liangyu.common.exception.user.CaptchaExpireException;
import com.liangyu.common.exception.user.UserNotExistsException;
import com.liangyu.common.exception.user.UserPasswordNotMatchException;
import com.liangyu.common.utils.DateUtils;
import com.liangyu.common.utils.StringUtils;
import com.liangyu.common.utils.ip.IpUtils;
import com.liangyu.framework.security.context.AuthenticationContextHolder;
import com.liangyu.system.service.ISysUserService;

/**
 * 登录校验方法
 * 
 * @author liangyu
 */
@Component
public class SysLoginService
{
    @Autowired
    private TokenService tokenService;

    @Autowired
    private UserDetailsServiceImpl userDetailsService;

    @Resource
    private AuthenticationManager authenticationManager;

    @Autowired
    private RedisCache redisCache;
    
    @Autowired
    private ISysUserService userService;

    @Autowired
    private AuthAuditRecorder auditRecorder;

    /**
     * 登录验证
     * 
     * @param username 用户名
     * @param password 密码
     * @param code 兼容旧客户端的验证码参数，登录不再校验
     * @param uuid 兼容旧客户端的验证码唯一标识，登录不再校验
     * @return 结果
     */
    public String login(String username, String password, String code, String uuid)
    {
        try {
            String token = authenticatePassword(username, password);
            auditRecorder.login(username, AuthLoginMethod.PASSWORD, true, null);
            return token;
        } catch (RuntimeException failure) {
            auditRecorder.login(username, AuthLoginMethod.PASSWORD, false, failure);
            throw failure;
        }
    }

    /** 保留现有认证、异常转换与签发行为，审计在外层覆盖前置校验失败。 */
    private String authenticatePassword(String username, String password)
    {
        // 登录前置校验
        loginPreCheck(username, password);
        // 用户验证
        Authentication authentication = null;
        try
        {
            UsernamePasswordAuthenticationToken authenticationToken = new UsernamePasswordAuthenticationToken(username, password);
            AuthenticationContextHolder.setContext(authenticationToken);
            // 该方法会去调用UserDetailsServiceImpl.loadUserByUsername
            authentication = authenticationManager.authenticate(authenticationToken);
        }
        catch (Exception e)
        {
            if (e instanceof BadCredentialsException)
            {
                throw new UserPasswordNotMatchException();
            }
            else
            {
                throw new ServiceException(e.getMessage());
            }
        }
        finally
        {
            AuthenticationContextHolder.clearContext();
        }
        LoginUser loginUser = (LoginUser) authentication.getPrincipal();
        loginUser.setLoginMethod(AuthLoginMethod.PASSWORD.getCode());
        recordLoginInfo(loginUser.getUserId());
        // 生成token
        return tokenService.createToken(loginUser);
    }

    /** SSO 直接登录和回调共用唯一认证记录点。 */
    public String ssoLogin(String username)
    {
        try {
            String token = authenticateSso(username);
            auditRecorder.login(username, AuthLoginMethod.SSO, true, null);
            return token;
        } catch (RuntimeException failure) {
            auditRecorder.login(username, AuthLoginMethod.SSO, false, failure);
            throw failure;
        }
    }

    private String authenticateSso(String username)
    {
        String userName = StringUtils.trim(username);
        if (StringUtils.isEmpty(userName))
        {
            throw new ServiceException("尚未授权，请用账号密码登录");
        }
        SysUser user = userService.selectUserByUserName(userName);
        if (StringUtils.isNull(user))
        {
            throw new ServiceException("工号" + userName + "不存在");
        }
        if (!UserStatus.OK.getCode().equals(user.getDelFlag()))
        {
            throw new ServiceException("SSO user deleted");
        }
        if (UserStatus.DISABLE.getCode().equals(user.getStatus()))
        {
            throw new ServiceException("SSO user disabled");
        }
        LoginUser loginUser = (LoginUser) userDetailsService.createLoginUser(user);
        loginUser.setLoginMethod(AuthLoginMethod.SSO.getCode());
        recordLoginInfo(loginUser.getUserId());
        return tokenService.createToken(loginUser);
    }

    /**
     * 校验验证码
     * 
     * @param username 用户名
     * @param code 验证码
     * @param uuid 唯一标识
     * @return 结果
     */
    public void validateCaptcha(String username, String code, String uuid)
    {
        boolean captchaEnabled = true;
        if (captchaEnabled)
        {
            String verifyKey = CacheConstants.CAPTCHA_CODE_KEY + StringUtils.nvl(uuid, "");
            String captcha = redisCache.getCacheObject(verifyKey);
            if (captcha == null)
            {
                throw new CaptchaExpireException();
            }
            redisCache.deleteObject(verifyKey);
            if (!code.equalsIgnoreCase(captcha))
            {
                throw new CaptchaException();
            }
        }
    }

    /**
     * 登录前置校验
     * @param username 用户名
     * @param password 用户密码
     */
    public void loginPreCheck(String username, String password)
    {
        // 用户名或密码为空 错误
        if (StringUtils.isEmpty(username) || StringUtils.isEmpty(password))
        {
            throw new UserNotExistsException();
        }
        // 密码如果不在指定范围内 错误
        if (password.length() < UserConstants.PASSWORD_MIN_LENGTH
                || password.length() > UserConstants.PASSWORD_MAX_LENGTH)
        {
            throw new UserPasswordNotMatchException();
        }
        // 用户名不在指定范围内 错误
        if (username.length() < UserConstants.USERNAME_MIN_LENGTH
                || username.length() > UserConstants.USERNAME_MAX_LENGTH)
        {
            throw new UserPasswordNotMatchException();
        }
        // IP黑名单校验
        String blackStr = "";
        if (IpUtils.isMatchedIp(blackStr, IpUtils.getIpAddr()))
        {
            throw new BlackListException();
        }
    }

    /**
     * 记录登录信息
     *
     * @param userId 用户ID
     */
    public void recordLoginInfo(Long userId)
    {
        userService.updateLoginInfo(userId, IpUtils.getIpAddr(), DateUtils.getNowDate());
    }
}
