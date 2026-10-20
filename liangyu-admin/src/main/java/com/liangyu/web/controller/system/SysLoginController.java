package com.liangyu.web.controller.system;

import java.io.IOException;
import java.net.HttpURLConnection;
import java.net.URI;
import java.net.URLConnection;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.Date;
import java.util.List;
import java.util.Set;
import java.util.concurrent.TimeUnit;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.web.bind.annotation.CookieValue;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;
import com.liangyu.common.constant.Constants;
import com.liangyu.common.core.domain.AjaxResult;
import com.liangyu.common.core.domain.entity.SysDept;
import com.liangyu.common.core.domain.entity.SysMenu;
import com.liangyu.common.core.domain.entity.SysUser;
import com.liangyu.common.core.domain.model.LoginBody;
import com.liangyu.common.core.domain.model.LoginUser;
import com.liangyu.common.core.redis.RedisCache;
import com.liangyu.common.utils.DateUtils;
import com.liangyu.common.utils.SecurityUtils;
import com.liangyu.common.utils.StringUtils;
import com.liangyu.common.utils.uuid.IdUtils;
import com.liangyu.framework.web.service.SysLoginService;
import com.liangyu.framework.web.service.SysPermissionService;
import com.liangyu.framework.web.service.SsoTicketService;
import com.liangyu.framework.web.service.TokenService;
import com.liangyu.framework.web.service.AuthAuditRecorder;
import com.liangyu.system.domain.vo.RouterVo;
import com.liangyu.system.service.ISysDeptService;
import com.liangyu.system.service.ISysMenuService;
import com.liangyu.system.service.ISysUserService;
import com.liangyu.system.service.IWorkflowDynamicPermissionService;

/**
 * 登录验证
 * 
 * @author liangyu
 */
@RestController
public class SysLoginController
{
    private static final int IIS_CONNECT_TIMEOUT_MS = 1500;
    private static final String PASSWORD_CHAR_TYPE = "0";
    private static final int INIT_PASSWORD_MODIFY = 1;
    private static final int PASSWORD_VALIDATE_DAYS = 0;

    @Autowired
    private SysLoginService loginService;

    @Autowired
    private ISysMenuService menuService;

    @Autowired
    private ISysUserService userService;

    @Autowired
    private ISysDeptService deptService;

    @Autowired
    private SysPermissionService permissionService;

    @Autowired
    private TokenService tokenService;

    @Autowired
    private IWorkflowDynamicPermissionService workflowDynamicPermissionService;

    @Autowired
    private SsoTicketService ssoTicketService;

    @Autowired
    private RedisCache redisCache;

    @Autowired
    private AuthAuditRecorder auditRecorder;

    @Value("${sso.iis-check-url:}")
    private String iisCheckUrl;

    @Value("${sso.frontend-login-path:/user/login}")
    private String frontendLoginPath;

    @Value("${sso.enabled:true}")
    private boolean ssoEnabled = true;

    private static final String SSO_CODE_PREFIX = "sso_login_code:";

    /**
     * 兼容误访问后端登录接口页面的场景，引导到前端登录页。
     */
    @GetMapping("/login")
    public void loginPage(HttpServletResponse response) throws IOException
    {
        response.sendRedirect(frontendLoginUrl());
    }

    /**
     * 登录方法
     * 
     * @param loginBody 登录信息
     * @return 结果
     */
    @PostMapping("/login")
    public AjaxResult login(@RequestBody LoginBody loginBody)
    {
        AjaxResult ajax = AjaxResult.success();
        // 生成令牌
        String token = loginService.login(loginBody.getUsername(), loginBody.getPassword(), loginBody.getCode(),
                loginBody.getUuid());
        ajax.put(Constants.TOKEN, token);
        return ajax;
    }

    @PostMapping("/sso/login")
    public AjaxResult ssoLogin(@CookieValue(value = "AUTH_USER", required = false) String authUser)
    {
        if (!ssoEnabled) return AjaxResult.error("SSO is disabled");
        AjaxResult ajax = AjaxResult.success();
        String token = loginService.ssoLogin(authUser);
        ajax.put(Constants.TOKEN, token);
        return ajax;
    }

    @GetMapping("/sso/start")
    public void ssoStart(@RequestParam(value = "redirect", required = false) String redirect,
            HttpServletRequest request, HttpServletResponse response) throws IOException
    {
        if (!ssoEnabled)
        {
            response.sendRedirect(failedLoginUrl("SSO is disabled"));
            return;
        }
        if (StringUtils.isEmpty(iisCheckUrl))
        {
            auditRecorder.ssoStageFailure("单点登录服务未配置");
            response.sendRedirect(failedLoginUrl("SSO not configured"));
            return;
        }
        if (!canConnectIis())
        {
            auditRecorder.ssoStageFailure("单点登录服务无法连接");
            response.sendRedirect(failedLoginUrl("SSO服务无法连接"));
            return;
        }
        String callback = publicOrigin(request) + callbackPath(request);
        String returnUrl = callback + "?redirect=" + encode(safeRedirect(redirect));
        String separator = iisCheckUrl.contains("?") ? "&" : "?";
        response.sendRedirect(iisCheckUrl + separator + "returnUrl=" + encode(returnUrl));
    }

    @GetMapping("/sso/callback")
    public void ssoCallback(@RequestParam(value = "ticket", required = false) String ticket,
            @RequestParam(value = "redirect", required = false) String redirect,
            HttpServletResponse response) throws IOException
    {
        if (!ssoEnabled)
        {
            response.sendRedirect(failedLoginUrl("SSO is disabled"));
            return;
        }
        boolean authenticationStarted = false;
        boolean authenticated = false;
        try
        {
            String userName = ssoTicketService.parseUserName(ticket);
            authenticationStarted = true;
            String token = loginService.ssoLogin(userName);
            authenticated = true;
            String code = IdUtils.fastSimpleUUID();
            redisCache.setCacheObject(SSO_CODE_PREFIX + code, token, 2, TimeUnit.MINUTES);
            response.sendRedirect(successLoginUrl(code, safeRedirect(redirect)));
        }
        catch (Exception e)
        {
            // 用户认证异常已由服务记录；这里只补充边界阶段，避免同一次异常双写。
            if (!authenticationStarted) auditRecorder.ssoStageFailure("单点登录票据校验失败");
            else if (authenticated) auditRecorder.ssoStageFailure("单点登录凭证交接失败");
            response.sendRedirect(failedLoginUrl(e.getMessage()));
        }
    }

    @PostMapping("/sso/exchange")
    public AjaxResult ssoExchange(@RequestParam("code") String code)
    {
        if (!ssoEnabled) return AjaxResult.error("SSO is disabled");
        try {
            return exchangeSsoCode(code);
        } catch (RuntimeException failure) {
            auditRecorder.ssoStageFailure("单点登录凭证交换处理失败");
            throw failure;
        }
    }

    /** 保持原凭证交换返回行为，外层仅补记存储读取/消费失败，不泄露 code。 */
    private AjaxResult exchangeSsoCode(String code)
    {
        String key = SSO_CODE_PREFIX + StringUtils.trim(code);
        String token = redisCache.getCacheObject(key);
        if (StringUtils.isEmpty(token))
        {
            auditRecorder.ssoStageFailure("单点登录交换凭证已失效");
            return AjaxResult.error("SSO login expired");
        }
        redisCache.deleteObject(key);
        AjaxResult ajax = AjaxResult.success();
        ajax.put(Constants.TOKEN, token);
        return ajax;
    }

    private String successLoginUrl(String code, String redirect)
    {
        return frontendLoginUrl() + "?ssoCode=" + encode(code) + "&redirect=" + encode(redirect);
    }

    private String failedLoginUrl(String message)
    {
        String text = StringUtils.isEmpty(message) ? "SSO login failed" : message;
        return frontendLoginUrl() + "?sso=failed&msg=" + encode(text);
    }

    /**
     * 统一前端登录页地址，避免外部配置误写成后端接口路径 /login。
     */
    private String frontendLoginUrl()
    {
        String loginPath = StringUtils.trim(frontendLoginPath);
        if (StringUtils.isEmpty(loginPath) || "/login".equals(loginPath))
        {
            return "/user/login";
        }
        if (loginPath.endsWith("/login") && !loginPath.endsWith("/user/login"))
        {
            return loginPath.substring(0, loginPath.length() - "/login".length()) + "/user/login";
        }
        return loginPath;
    }

    private boolean canConnectIis()
    {
        try
        {
            URLConnection connection = URI.create(iisCheckUrl).toURL().openConnection();
            connection.setConnectTimeout(IIS_CONNECT_TIMEOUT_MS);
            connection.setReadTimeout(IIS_CONNECT_TIMEOUT_MS);
            if (connection instanceof HttpURLConnection http)
            {
                http.setRequestMethod("HEAD");
                http.getResponseCode();
                http.disconnect();
            }
            else
            {
                connection.connect();
            }
            return true;
        }
        catch (Exception e)
        {
            return false;
        }
    }

    private String safeRedirect(String redirect)
    {
        String value = StringUtils.trim(redirect);
        if (StringUtils.isEmpty(value) || !value.startsWith("/") || value.startsWith("//") || value.startsWith("/\\"))
        {
            return "/";
        }
        return value;
    }

    private String publicOrigin(HttpServletRequest request)
    {
        String proto = firstHeader(request, "X-Forwarded-Proto");
        if (StringUtils.isEmpty(proto))
        {
            proto = request.getScheme();
        }
        String host = firstHeader(request, "X-Forwarded-Host");
        if (StringUtils.isEmpty(host))
        {
            host = request.getHeader("Host");
        }
        if (StringUtils.isEmpty(host))
        {
            host = request.getServerName() + ":" + request.getServerPort();
        }
        return proto + "://" + host;
    }

    private String callbackPath(HttpServletRequest request)
    {
        String uri = request.getRequestURI();
        String suffix = "/sso/start";
        if (uri.endsWith(suffix))
        {
            return uri.substring(0, uri.length() - suffix.length()) + "/sso/callback";
        }
        return request.getContextPath() + "/sso/callback";
    }

    private String firstHeader(HttpServletRequest request, String name)
    {
        String value = request.getHeader(name);
        if (StringUtils.isEmpty(value))
        {
            return "";
        }
        int comma = value.indexOf(',');
        return comma >= 0 ? value.substring(0, comma).trim() : value.trim();
    }

    private String encode(String value)
    {
        return URLEncoder.encode(value, StandardCharsets.UTF_8);
    }

    /**
     * 获取用户信息
     * 
     * @return 用户信息
     */
    @GetMapping("getInfo")
    public AjaxResult getInfo()
    {
        LoginUser loginUser = SecurityUtils.getLoginUser();
        SysUser user = loginUser.getUser();
        // 管理员修改姓名后，旧 token 中的用户快照仍是登录时的昵称。
        SysUser latestUser = userService.selectUserById(user.getUserId());
        if (latestUser != null && !java.util.Objects.equals(user.getNickName(), latestUser.getNickName()))
        {
            user.setNickName(latestUser.getNickName());
            tokenService.setLoginUser(loginUser);
        }
        // 角色集合
        Set<String> roles = permissionService.getRolePermission(user);
        // 权限集合
        Set<String> permissions = permissionService.getMenuPermission(user);
        permissions.addAll(workflowDynamicPermissionService.selectDynamicPermissions(user.getUserId()));
        if (!loginUser.getPermissions().equals(permissions))
        {
            loginUser.setPermissions(permissions);
            tokenService.refreshToken(loginUser);
        }
        AjaxResult ajax = AjaxResult.success();
        ajax.put("user", user);
        ajax.put("roles", roles);
        ajax.put("permissions", permissions);
        ajax.put("pwdChrtype", getSysAccountChrtype());
        ajax.put("isDefaultModifyPwd", initPasswordIsModify(user.getPwdUpdateDate()));
        ajax.put("isPasswordExpired", passwordIsExpiration(user.getPwdUpdateDate()));
        return ajax;
    }

    /**
     * Get current user's company name only, without calculating roles, permissions or dynamic menus.
     *
     * @return current user's company name
     */
    @GetMapping("getCurrentUserCompanyName")
    public AjaxResult getCurrentUserCompanyName()
    {
        LoginUser loginUser = SecurityUtils.getLoginUser();
        return AjaxResult.success("查询成功", resolveCurrentUserCompanyName(loginUser.getUser()));
    }

    /**
     * Resolve company name from the current user's department chain.
     */
    private String resolveCurrentUserCompanyName(SysUser user)
    {
        if (user == null)
        {
            return "";
        }
        if (StringUtils.isNotBlank(user.getExternalCompany()))
        {
            return user.getExternalCompany();
        }
        SysDept dept = user.getDept();
        if (dept == null)
        {
            return StringUtils.isNotBlank(user.getCompanyName()) ? user.getCompanyName() : "";
        }
        String ancestors = dept.getAncestors();
        Long companyDeptId = dept.getDeptId();
        try
        {
            if (!StringUtils.isBlank(ancestors) && !"0".equals(ancestors))
            {
                String[] ancestorIds = StringUtils.split(ancestors, ",");
                if (ancestorIds == null || ancestorIds.length < 2)
                {
                    return StringUtils.isNotBlank(user.getCompanyName()) ? user.getCompanyName() : "";
                }
                companyDeptId = Long.valueOf(ancestorIds[1]);
            }
            SysDept companyDept = deptService.selectDeptById(companyDeptId);
            if (companyDept != null)
            {
                return companyDept.getDeptName();
            }
        }
        catch (NumberFormatException ignored)
        {
            // Keep this lightweight endpoint safe when legacy ancestors data is malformed.
        }
        return StringUtils.isNotBlank(user.getCompanyName()) ? user.getCompanyName() : "";
    }

    /**
     * 获取路由信息
     * 
     * @return 路由信息
     */
    @GetMapping("getRouters")
    public AjaxResult getRouters()
    {
        Long userId = SecurityUtils.getUserId();
        List<SysMenu> menus = menuService.selectMenuTreeByUserId(userId);
        menus = workflowDynamicPermissionService.mergeDynamicMenus(menus, userId);
        List<RouterVo> routers = menuService.buildMenus(menus);
        return AjaxResult.success(routers);
    }

    // 获取用户密码自定义配置规则
    public String getSysAccountChrtype()
    {
        return PASSWORD_CHAR_TYPE;
    }

    // 检查初始密码是否提醒修改
    public boolean initPasswordIsModify(Date pwdUpdateDate)
    {
        return INIT_PASSWORD_MODIFY == 1 && pwdUpdateDate == null;
    }

    // 检查密码是否过期
    public boolean passwordIsExpiration(Date pwdUpdateDate)
    {
        if (PASSWORD_VALIDATE_DAYS > 0)
        {
            if (StringUtils.isNull(pwdUpdateDate))
            {
                // 如果从未修改过初始密码，直接提醒过期
                return true;
            }
            Date nowDate = DateUtils.getNowDate();
            return DateUtils.differentDaysByMillisecond(nowDate, pwdUpdateDate) > PASSWORD_VALIDATE_DAYS;
        }
        return false;
    }
}
