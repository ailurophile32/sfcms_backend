package com.liangyu.web.controller.system;

import static org.mockito.Mockito.*;
import static org.mockito.ArgumentMatchers.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;
import jakarta.servlet.http.Cookie;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import com.liangyu.framework.web.service.AuthAuditRecorder;
import com.liangyu.framework.web.service.NauthmLoginService;
import com.liangyu.framework.config.properties.NauthmProperties;
import com.liangyu.common.exception.ServiceException;
import com.liangyu.framework.web.service.SysLoginService;
import com.liangyu.framework.web.service.SysPermissionService;
import com.liangyu.framework.web.service.TokenService;
import com.liangyu.common.core.domain.entity.SysUser;
import com.liangyu.common.core.domain.model.LoginUser;
import com.liangyu.common.utils.SecurityUtils;
import com.liangyu.system.service.ISysUserService;
import com.liangyu.system.service.IWorkflowDynamicPermissionService;
import java.util.Set;

/** 门户令牌验证后复用原 JWT；保护输入边界、密码登录、Cookie 属性及单次审计。 */
class SysLoginControllerSsoTest
{
    private SysLoginController controller;
    private SysLoginService login;
    private AuthAuditRecorder audit;
    private NauthmLoginService nauthm;
    private MockMvc mvc;

    @BeforeEach
    void setup()
    {
        controller = new SysLoginController();
        login = mock(SysLoginService.class);
        audit = mock(AuthAuditRecorder.class);
        nauthm = spy(new NauthmLoginService(new NauthmProperties()));
        ReflectionTestUtils.setField(controller, "loginService", login);
        ReflectionTestUtils.setField(controller, "auditRecorder", audit);
        ReflectionTestUtils.setField(controller, "nauthmLoginService", nauthm);
        ReflectionTestUtils.setField(controller, "ssoEnabled", true);
        mvc = MockMvcBuilders.standaloneSetup(controller).build();
    }

    @Test
    void userInfoRefreshesEmailWithoutLosingNicknameSync()
    {
        // 同时覆盖补填、修改、清空、未变化的邮箱，以及已有昵称同步路径。
        String[][] cases = {
            {null, "current@example.com", "name", "name"},
            {"old@example.com", "current@example.com", "name", "name"},
            {"old@example.com", "", "name", "name"},
            {"old@example.com", null, "name", "name"},
            {"current@example.com", "current@example.com", "old name", "new name"},
            {"current@example.com", "current@example.com", "name", "name"}
        };
        for (String[] item : cases)
        {
            SysUser cached = new SysUser(86L);
            cached.setEmail(item[0]);
            cached.setNickName(item[2]);
            SysUser latest = new SysUser(86L);
            latest.setEmail(item[1]);
            latest.setNickName(item[3]);
            LoginUser session = new LoginUser(cached, Set.of());
            ISysUserService users = mock(ISysUserService.class);
            SysPermissionService permissions = mock(SysPermissionService.class);
            TokenService tokens = mock(TokenService.class);
            IWorkflowDynamicPermissionService dynamic = mock(IWorkflowDynamicPermissionService.class);
            ReflectionTestUtils.setField(controller, "userService", users);
            ReflectionTestUtils.setField(controller, "permissionService", permissions);
            ReflectionTestUtils.setField(controller, "tokenService", tokens);
            ReflectionTestUtils.setField(controller, "workflowDynamicPermissionService", dynamic);
            when(users.selectUserById(86L)).thenReturn(latest);
            when(permissions.getRolePermission(cached)).thenReturn(Set.of());
            when(permissions.getMenuPermission(cached)).thenReturn(new java.util.HashSet<>());
            when(dynamic.selectDynamicPermissions(86L)).thenReturn(Set.of());
            try (var security = mockStatic(SecurityUtils.class))
            {
                security.when(SecurityUtils::getLoginUser).thenReturn(session);
                assertSame(cached, controller.getInfo().get("user"));
                assertEquals(item[1], cached.getEmail());
                assertEquals(item[3], cached.getNickName());
                boolean changed = !java.util.Objects.equals(item[0], item[1])
                        || !java.util.Objects.equals(item[2], item[3]);
                verify(tokens, times(changed ? 1 : 0)).setLoginUser(session);
            }
        }
    }

    @Test
    void getLoginRedirectsToPasswordModeWithoutAuthentication() throws Exception
    {
        for (String path : new String[] {"", "/login", "/user/login"})
        {
            ReflectionTestUtils.setField(controller, "frontendLoginPath", path);
            mvc.perform(get("/login"))
                .andExpect(status().isFound())
                .andExpect(redirectedUrl("/user/login?mode=password"));
        }
        ReflectionTestUtils.setField(controller, "frontendLoginPath",
                "https://cms.example/login?redirect=%2Fworkbench&mode=sso#form");
        mvc.perform(get("/login"))
            .andExpect(status().isFound())
            .andExpect(redirectedUrl("https://cms.example/user/login?redirect=%2Fworkbench&mode=password#form"));
        verifyNoInteractions(login, audit);
    }

    @Test
    void verifiedPortalIdentityUsesExistingJwtResponseAndHttpOnlyCookie() throws Exception
    {
        doReturn("1001").when(nauthm).authenticate(any());
        when(login.ssoLogin("1001")).thenReturn("existing-jwt");
        mvc.perform(post("/sso/login").header("X-SFJZ-Request", "1")
                .cookie(new Cookie("LtpaToken", "portal-token"), new Cookie("AUTH_USER", "admin")))
            .andExpect(status().isOk()).andExpect(jsonPath("$.code").value(200))
            .andExpect(jsonPath("$.token").value("existing-jwt"))
            .andExpect(header().string("Cache-Control", "no-store"))
            .andExpect(cookie().value("AuthToken", "existing-jwt"))
            .andExpect(cookie().httpOnly("AuthToken", true)).andExpect(cookie().path("AuthToken", "/"))
            .andExpect(cookie().maxAge("AuthToken", 21600))
            .andExpect(header().string("Set-Cookie", org.hamcrest.Matchers.containsString("SameSite=Lax")));
        verify(login).ssoLogin("1001");
        verify(login, never()).ssoLogin("admin");
        verify(nauthm).authenticate(any());
        verifyNoInteractions(audit);
    }

    @Test
    void headerAndBodyAccountsCannotReplaceMissingCookie() throws Exception
    {
        mvc.perform(post("/sso/login").header("X-SFJZ-Request", "1").header("AUTH_USER", "admin")
                .header("LtpaToken", "forged-token").param("LtpaToken", "forged-token")
                .cookie(new Cookie("AUTH_USER", "admin"))
                .contentType("application/json").content("{\"username\":\"admin\",\"token\":\"forged-token\"}"))
            .andExpect(status().isForbidden()).andExpect(jsonPath("$.token").doesNotExist());
        verifyNoInteractions(login);
        verify(audit).ssoStageFailure(anyString());
    }

    @Test
    void duplicateAndBlankIdentityCookiesCannotLogIn() throws Exception
    {
        mvc.perform(post("/sso/login").header("X-SFJZ-Request", "1")
                .cookie(new Cookie("LtpaToken", "token-one"), new Cookie("Ltpatoken", "token-two")))
            .andExpect(status().isForbidden());
        mvc.perform(post("/sso/login").header("X-SFJZ-Request", "1").cookie(new Cookie("LtpaToken", " ")))
            .andExpect(status().isForbidden());
        verifyNoInteractions(login);
    }

    @Test
    void crossOriginIdentityRequestIsRejectedBeforeUserLookup() throws Exception
    {
        mvc.perform(post("/sso/login").header("Host", "cms.local").header("Origin", "http://evil.local")
                .cookie(new Cookie("LtpaToken", "portal-token")))
            .andExpect(status().isForbidden()).andExpect(header().doesNotExist("Set-Cookie"));
        verifyNoInteractions(login, nauthm);
    }

    @Test
    void disabledSsoDoesNotIssueCredentials() throws Exception
    {
        ReflectionTestUtils.setField(controller, "ssoEnabled", false);
        mvc.perform(post("/sso/login").cookie(new Cookie("LtpaToken", "portal-token")))
            .andExpect(status().isServiceUnavailable()).andExpect(header().doesNotExist("Set-Cookie"));
        verifyNoInteractions(login, nauthm);
    }

    @Test
    void upstreamFailureIsAuditedOnceWithoutLocalLoginAndClearsOnlyApplicationCookie() throws Exception
    {
        for (int code : new int[] {403, 502, 503, 504})
        {
            clearInvocations(audit);
            doThrow(new ServiceException("NAUTHM认证失败", code)).when(nauthm).authenticate(any());
            mvc.perform(post("/sso/login").header("X-SFJZ-Request", "1")
                    .cookie(new Cookie("LtpaToken", "portal-token"), new Cookie("AuthToken", "old-token")))
                .andExpect(status().is(code)).andExpect(jsonPath("$.code").value(code))
                .andExpect(jsonPath("$.token").doesNotExist())
                .andExpect(cookie().maxAge("AuthToken", 0)).andExpect(cookie().doesNotExist("LtpaToken"));
            verify(audit).ssoStageFailure("NAUTHM认证失败");
        }
        verifyNoInteractions(login);
    }

    @Test
    void localUserFailureDoesNotCreateSecondStageAudit()
    {
        doReturn("00001001").when(nauthm).authenticate(any());
        when(login.ssoLogin("00001001")).thenThrow(new ServiceException("工号00001001不存在"));
        var request = new org.springframework.mock.web.MockHttpServletRequest("POST", "/sso/login");
        request.addHeader("X-SFJZ-Request", "1");
        request.setCookies(new Cookie("LtpaToken", "portal-token"));
        var response = new org.springframework.mock.web.MockHttpServletResponse();
        assertThrows(ServiceException.class, () -> controller.ssoLogin(request, response));
        assertEquals(0, response.getCookie("AuthToken").getMaxAge());
        verifyNoInteractions(audit);
    }

    @Test
    void retiredBridgeAndTicketEndpointsAreNotMapped() throws Exception
    {
        mvc.perform(post("/sso/challenge")).andExpect(status().isNotFound());
        mvc.perform(get("/sso/start")).andExpect(status().isNotFound());
        mvc.perform(get("/sso/callback")).andExpect(status().isNotFound());
        mvc.perform(post("/sso/exchange").param("code", "old-code")).andExpect(status().isNotFound());
    }

    @Test
    void passwordLoginStillReturnsJwtAndNowAlsoSupportsCookie() throws Exception
    {
        when(login.login("user", "password", null, null)).thenReturn("password-jwt");
        mvc.perform(post("/login").secure(true).contentType("application/json")
                .content("{\"username\":\"user\",\"password\":\"password\"}"))
            .andExpect(jsonPath("$.token").value("password-jwt"))
            .andExpect(cookie().value("AuthToken", "password-jwt"))
            .andExpect(cookie().secure("AuthToken", true));
    }
}
