package com.liangyu.web.controller.system;

import static org.mockito.Mockito.*;
import static org.mockito.ArgumentMatchers.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;
import jakarta.servlet.http.Cookie;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import com.liangyu.framework.web.service.AuthAuditRecorder;
import com.liangyu.framework.web.service.SysLoginService;

/** Cookie 工号登录复用原 JWT；保护输入边界、密码登录、Cookie 属性及单次审计。 */
class SysLoginControllerSsoTest
{
    private SysLoginController controller;
    private SysLoginService login;
    private AuthAuditRecorder audit;
    private MockMvc mvc;

    @BeforeEach
    void setup()
    {
        controller = new SysLoginController();
        login = mock(SysLoginService.class);
        audit = mock(AuthAuditRecorder.class);
        ReflectionTestUtils.setField(controller, "loginService", login);
        ReflectionTestUtils.setField(controller, "auditRecorder", audit);
        ReflectionTestUtils.setField(controller, "ssoEnabled", true);
        mvc = MockMvcBuilders.standaloneSetup(controller).build();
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
    void cookieIdentityUsesExistingJwtResponseAndHttpOnlyCookie() throws Exception
    {
        when(login.ssoLogin("1001")).thenReturn("existing-jwt");
        mvc.perform(post("/sso/login").header("X-SFJZ-Request", "1")
                .cookie(new Cookie("AUTH_USER", "1001")))
            .andExpect(status().isOk()).andExpect(jsonPath("$.code").value(200))
            .andExpect(jsonPath("$.token").value("existing-jwt"))
            .andExpect(header().string("Cache-Control", "no-store"))
            .andExpect(cookie().value("AuthToken", "existing-jwt"))
            .andExpect(cookie().httpOnly("AuthToken", true)).andExpect(cookie().path("AuthToken", "/"))
            .andExpect(cookie().maxAge("AuthToken", 21600))
            .andExpect(header().string("Set-Cookie", org.hamcrest.Matchers.containsString("SameSite=Lax")));
        verify(login).ssoLogin("1001");
        verifyNoInteractions(audit);
    }

    @Test
    void headerAndBodyAccountsCannotReplaceMissingCookie() throws Exception
    {
        mvc.perform(post("/sso/login").header("X-SFJZ-Request", "1").header("AUTH_USER", "admin")
                .contentType("application/json").content("{\"username\":\"admin\",\"AUTH_USER\":\"admin\"}"))
            .andExpect(status().isForbidden()).andExpect(jsonPath("$.token").doesNotExist());
        verifyNoInteractions(login);
        verify(audit).ssoStageFailure(anyString());
    }

    @Test
    void duplicateAndBlankIdentityCookiesCannotLogIn() throws Exception
    {
        mvc.perform(post("/sso/login").header("X-SFJZ-Request", "1")
                .cookie(new Cookie("AUTH_USER", "1001"), new Cookie("AUTH_USER", "admin")))
            .andExpect(status().isForbidden());
        mvc.perform(post("/sso/login").header("X-SFJZ-Request", "1").cookie(new Cookie("AUTH_USER", " ")))
            .andExpect(status().isForbidden());
        verifyNoInteractions(login);
    }

    @Test
    void crossOriginIdentityRequestIsRejectedBeforeUserLookup() throws Exception
    {
        mvc.perform(post("/sso/login").header("Host", "cms.local").header("Origin", "http://evil.local")
                .cookie(new Cookie("AUTH_USER", "1001")))
            .andExpect(status().isForbidden()).andExpect(header().doesNotExist("Set-Cookie"));
        verifyNoInteractions(login);
    }

    @Test
    void disabledSsoDoesNotIssueCredentials() throws Exception
    {
        ReflectionTestUtils.setField(controller, "ssoEnabled", false);
        mvc.perform(post("/sso/login").cookie(new Cookie("AUTH_USER", "1001")))
            .andExpect(status().isServiceUnavailable()).andExpect(header().doesNotExist("Set-Cookie"));
        verifyNoInteractions(login);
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
