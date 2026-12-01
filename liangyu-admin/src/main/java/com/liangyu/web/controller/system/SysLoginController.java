package com.liangyu.web.controller.system;

import java.io.IOException;
import java.util.Date;
import java.util.List;
import java.util.Set;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.beans.BeanUtils;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.util.UriComponentsBuilder;
import com.liangyu.common.constant.Constants;
import com.liangyu.common.constant.HttpStatus;
import com.liangyu.common.core.domain.AjaxResult;
import com.liangyu.common.core.domain.entity.SysDept;
import com.liangyu.common.core.domain.entity.SysMenu;
import com.liangyu.common.core.domain.entity.SysUser;
import com.liangyu.common.core.domain.model.LoginBody;
import com.liangyu.common.core.domain.model.LoginUser;
import com.liangyu.common.exception.ServiceException;
import com.liangyu.common.utils.DateUtils;
import com.liangyu.common.utils.SecurityUtils;
import com.liangyu.common.utils.StringUtils;
import com.liangyu.framework.web.service.SysLoginService;
import com.liangyu.framework.web.service.SysPermissionService;
import com.liangyu.framework.web.service.TokenService;
import com.liangyu.framework.web.service.AuthAuditRecorder;
import com.liangyu.framework.web.service.NauthmLoginService;
import com.liangyu.framework.security.AuthCookieUtils;
import com.liangyu.system.domain.vo.RouterVo;
import com.liangyu.system.service.ISysDeptService;
import com.liangyu.system.service.ISysMenuService;
import com.liangyu.system.service.ISysPageStylePreferenceService;
import com.liangyu.system.service.ISysUserMenuSortService;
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
    private AuthAuditRecorder auditRecorder;

    @Autowired
    private NauthmLoginService nauthmLoginService;

    @Autowired
    private ISysPageStylePreferenceService pageStylePreferenceService;

    @Autowired(required = false)
    private ISysUserMenuSortService userMenuSortService;

    @Value("${sso.frontend-login-path:/user/login}")
    private String frontendLoginPath;

    @Value("${sso.enabled:false}")
    private boolean ssoEnabled;

    /**
     * GET 登录入口引导到前端账号密码模式，避免页面自动发起 SSO。
     */
    @GetMapping("/login")
    public void loginPage(HttpServletResponse response) throws IOException
    {
        response.sendRedirect(UriComponentsBuilder.fromUriString(frontendLoginUrl())
                .replaceQueryParam("mode", "password").build(true).toUriString());
    }

    /**
     * 登录方法
     * 
     * @param loginBody 登录信息
     * @return 结果
     */
    @PostMapping("/login")
    public AjaxResult login(@RequestBody LoginBody loginBody, HttpServletRequest request, HttpServletResponse response)
    {
        AjaxResult ajax = AjaxResult.success();
        // 生成令牌
        String token = loginService.login(loginBody.getUsername(), loginBody.getPassword(), loginBody.getCode(),
                loginBody.getUuid());
        ajax.put(Constants.TOKEN, token);
        response.setHeader("Cache-Control", "no-store");
        AuthCookieUtils.writeToken(request, response, token);
        return ajax;
    }

    /** 后端验证门户 LtpaToken 后，以 NAUTHM 返回的工号复用本地用户校验、权限及 JWT 签发。 */
    @PostMapping("/sso/login")
    public AjaxResult ssoLogin(HttpServletRequest request, HttpServletResponse response)
    {
        response.setHeader("Cache-Control", "no-store");
        if (!ssoEnabled) return ssoUnavailable(response);
        if (!AuthCookieUtils.isSameOriginRequest(request))
        {
            auditRecorder.ssoStageFailure("单点登录请求来源无效");
            response.setStatus(403);
            return AjaxResult.error(403, "单点登录请求来源无效，请从系统页面登录");
        }
        final String account;
        try { account = nauthmLoginService.authenticate(request); }
        catch (ServiceException failure)
        {
            auditRecorder.ssoStageFailure(failure.getMessage());
            AuthCookieUtils.clearToken(request, response);
            response.setStatus(failure.getCode());
            return AjaxResult.error(failure.getCode(), failure.getMessage());
        }
        // 本地用户认证结果已有统一审计，不能在外层重复记录同一次失败。
        final String token;
        try { token = loginService.ssoLogin(account); }
        catch (RuntimeException failure)
        {
            AuthCookieUtils.clearToken(request, response);
            throw failure;
        }
        AuthCookieUtils.writeToken(request, response, token);
        return AjaxResult.success().put(Constants.TOKEN, token);
    }

    private AjaxResult ssoUnavailable(HttpServletResponse response)
    {
        response.setStatus(503);
        return AjaxResult.error(503, "单点登录未启用，请用账号密码登录");
    }

    /**
     * 统一前端登录页地址，避免外部配置误写成后端接口路径 /login。
     */
    private String frontendLoginUrl()
    {
        String loginPath = StringUtils.trim(frontendLoginPath);
        if (StringUtils.isEmpty(loginPath))
        {
            return "/user/login";
        }
        UriComponentsBuilder builder = UriComponentsBuilder.fromUriString(loginPath);
        String path = builder.build(true).getPath();
        if (path != null && path.endsWith("/login") && !path.endsWith("/user/login"))
        {
            return builder.replacePath(path.substring(0, path.length() - "/login".length())
                    + "/user/login").build(true).toUriString();
        }
        return loginPath;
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
        // 每次按当前用户资料计算展示和角色；会话对象保留身份，但不能作为业务资料的读取来源。
        SysUser latestUser = userService.selectUserById(user.getUserId());
        if (latestUser == null)
        {
            return AjaxResult.error(HttpStatus.UNAUTHORIZED, "登录状态已过期，请重新登录");
        }
        boolean displayChanged = !java.util.Objects.equals(user.getNickName(), latestUser.getNickName())
                || !java.util.Objects.equals(user.getEmail(), latestUser.getEmail());
        BeanUtils.copyProperties(latestUser, user);
        loginUser.setDeptId(user.getDeptId());
        if (displayChanged)
        {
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
        if (pageStylePreferenceService != null)
        {
            ajax.put("pageStylePreference", pageStylePreferenceService.selectUserPreference(user.getUserId()));
        }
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
        // 部门归属和外部公司可在登录后变更，公司名称也必须使用当次查询结果。
        SysUser user = userService.selectUserById(loginUser.getUser().getUserId());
        if (user == null)
        {
            return AjaxResult.error(HttpStatus.UNAUTHORIZED, "登录状态已过期，请重新登录");
        }
        return AjaxResult.success("查询成功", resolveCurrentUserCompanyName(user));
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
        if (userMenuSortService != null)
        {
            menus = userMenuSortService.applyUserMenuSort(menus, userId);
        }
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
