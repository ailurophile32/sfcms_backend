package com.liangyu.web.controller.system;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;
import com.liangyu.common.core.domain.entity.SysUser;
import com.liangyu.common.core.domain.model.LoginUser;
import com.liangyu.framework.web.service.*;
import com.liangyu.framework.security.handle.LogoutSuccessHandlerImpl;
import com.liangyu.system.service.*;
import com.liangyu.system.domain.SysAuthAudit;

/** 认证入口行为测试：审计故障不改变成功登录/退出，前置失败也能记录一次事件。 */
class AuthAuditAuthenticationTest
{
    @Test
    void clientHintsDistinguishWindows11AndDoNotGuessWithoutVersion()
    {
        var audit = mock(SysAuthAuditService.class);
        var recorder = new AuthAuditRecorder(audit,mock(ISysUserService.class));
        var request = new MockHttpServletRequest();
        request.addHeader("User-Agent","Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/152.0.0.0 Safari/537.36");
        request.addHeader("Sec-CH-UA-Platform","\"Windows\"");
        request.addHeader("Sec-CH-UA-Platform-Version","\"13.0.0\"");
        RequestContextHolder.setRequestAttributes(new ServletRequestAttributes(request));
        try {
            recorder.ssoStageFailure("测试");
            request.removeHeader("Sec-CH-UA-Platform-Version");
            recorder.ssoStageFailure("测试");
            request.addHeader("X-Client-Platform-Version","10.0.0");
            recorder.ssoStageFailure("测试");
            var events = org.mockito.ArgumentCaptor.forClass(SysAuthAudit.class);
            verify(audit,times(3)).append(events.capture());
            assertTrue(events.getAllValues().get(0).getClientInfo().endsWith("Windows 11"));
            assertTrue(events.getAllValues().get(1).getClientInfo().endsWith("Windows（版本未识别）"));
            assertTrue(events.getAllValues().get(2).getClientInfo().endsWith("Windows 10"));
        } finally { RequestContextHolder.resetRequestAttributes(); }
    }

    @Test
    void databaseFailureDoesNotBlockLoginOrLogout() throws Exception
    {
        SysAuthAuditService audit = mock(SysAuthAuditService.class);
        doThrow(new IllegalStateException("database down")).when(audit).append(any());
        ISysUserService users = mock(ISysUserService.class);
        AuthAuditRecorder recorder = new AuthAuditRecorder(audit, users);
        SysUser user = new SysUser();
        user.setUserId(9L); user.setUserName("testuser"); user.setNickName("测试用户");
        LoginUser principal = new LoginUser(9L, null, user, Set.of());
        TokenService tokens = mock(TokenService.class);
        when(tokens.createToken(any())).thenReturn("test-token");
        AuthenticationManager manager = mock(AuthenticationManager.class);
        when(manager.authenticate(any())).thenReturn(new UsernamePasswordAuthenticationToken(principal, null));
        SysLoginService login = new SysLoginService();
        ReflectionTestUtils.setField(login,"tokenService",tokens);
        ReflectionTestUtils.setField(login,"authenticationManager",manager);
        ReflectionTestUtils.setField(login,"userService",users);
        ReflectionTestUtils.setField(login,"auditRecorder",recorder);
        var request = new MockHttpServletRequest();
        RequestContextHolder.setRequestAttributes(new ServletRequestAttributes(request));
        try {
            assertEquals("test-token", login.login("testuser","validpass","",""));
            assertEquals(0, principal.getLoginMethod());
            when(tokens.getLoginUser(request)).thenReturn(principal);
            principal.setToken("internal-session");
            LogoutSuccessHandlerImpl logout = new LogoutSuccessHandlerImpl();
            ReflectionTestUtils.setField(logout,"tokenService",tokens);
            ReflectionTestUtils.setField(logout,"auditRecorder",recorder);
            try (var messages = mockStatic(com.liangyu.common.utils.MessageUtils.class)) {
                messages.when(() -> com.liangyu.common.utils.MessageUtils.message("user.logout.success")).thenReturn("退出成功");
                var response = new MockHttpServletResponse();
                logout.onLogoutSuccess(request,response,null);
                assertEquals(200, response.getStatus());
                assertTrue(response.getContentAsString().contains("200"));
            }
            verify(tokens).delLoginUser("internal-session");
            verify(audit, times(2)).append(any(SysAuthAudit.class));
        } finally { RequestContextHolder.resetRequestAttributes(); }
    }

    @Test
    void ssoAndOldSessionRetainTheirActualMethod() throws Exception
    {
        var audit = mock(SysAuthAuditService.class);
        var users = mock(ISysUserService.class);
        var user = new SysUser();
        user.setUserId(8L); user.setUserName("sso-user"); user.setNickName("单点用户");
        user.setStatus("0"); user.setDelFlag("0");
        when(users.selectUserByUserName("sso-user")).thenReturn(user);
        var principal = new LoginUser(8L,null,user,Set.of());
        var tokens = mock(TokenService.class);
        when(tokens.createToken(principal)).thenReturn("sso-token");
        var details = mock(UserDetailsServiceImpl.class);
        when(details.createLoginUser(user)).thenReturn(principal);
        var login = new SysLoginService();
        var recorder = new AuthAuditRecorder(audit,users);
        ReflectionTestUtils.setField(login,"tokenService",tokens);
        ReflectionTestUtils.setField(login,"userService",users);
        ReflectionTestUtils.setField(login,"userDetailsService",details);
        ReflectionTestUtils.setField(login,"auditRecorder",recorder);
        RequestContextHolder.setRequestAttributes(new ServletRequestAttributes(new MockHttpServletRequest()));
        try {
            assertEquals("sso-token",login.ssoLogin("sso-user"));
            assertEquals(1,principal.getLoginMethod());
            principal.setLoginMethod(null);
            recorder.logout(principal,true);
            var events = org.mockito.ArgumentCaptor.forClass(SysAuthAudit.class);
            verify(audit,times(2)).append(events.capture());
            assertEquals(1,events.getAllValues().get(0).getLoginMethod());
            assertNull(events.getAllValues().get(1).getLoginMethod());
            assertEquals(1,events.getAllValues().get(1).getEventType());
        } finally { RequestContextHolder.resetRequestAttributes(); }
    }

    @Test
    void exchangeCacheFailureIsRecordedAndOriginalFailureIsPreserved()
    {
        var controller = new SysLoginController();
        var cache = mock(com.liangyu.common.core.redis.RedisCache.class);
        var recorder = mock(AuthAuditRecorder.class);
        ReflectionTestUtils.setField(controller,"redisCache",cache);
        ReflectionTestUtils.setField(controller,"auditRecorder",recorder);
        when(cache.getCacheObject("sso_login_code:test-code")).thenThrow(new IllegalStateException("redis down"));
        assertThrows(IllegalStateException.class, () -> controller.ssoExchange("test-code"));
        verify(recorder).ssoStageFailure("单点登录凭证交换处理失败");
        verify(cache,never()).deleteObject(anyString());
    }

    @Test
    void callbackFailureHasOnlyItsOwningRecorder()
    {
        var controller = new SysLoginController();
        var tickets = mock(SsoTicketService.class);
        var login = mock(SysLoginService.class);
        var recorder = mock(AuthAuditRecorder.class);
        ReflectionTestUtils.setField(controller,"ssoTicketService",tickets);
        ReflectionTestUtils.setField(controller,"loginService",login);
        ReflectionTestUtils.setField(controller,"auditRecorder",recorder);
        ReflectionTestUtils.setField(controller,"frontendLoginPath","/user/login");
        when(tickets.parseUserName("bad")).thenThrow(new IllegalArgumentException("invalid"));
        assertDoesNotThrow(() -> controller.ssoCallback("bad",null,new MockHttpServletResponse()));
        verify(recorder).ssoStageFailure("单点登录票据校验失败");
        reset(recorder);
        when(tickets.parseUserName("valid")).thenReturn("testuser");
        when(login.ssoLogin("testuser")).thenThrow(new IllegalStateException("already recorded by service"));
        assertDoesNotThrow(() -> controller.ssoCallback("valid",null,new MockHttpServletResponse()));
        verifyNoInteractions(recorder);
    }

    @Test
    void precheckFailureIsRecordedWithoutPassword()
    {
        var audit = mock(SysAuthAuditService.class);
        var users = mock(ISysUserService.class);
        var login = new SysLoginService();
        ReflectionTestUtils.setField(login,"auditRecorder",new AuthAuditRecorder(audit,users));
        assertThrows(RuntimeException.class, () -> login.login("testuser", "", "", ""));
        var captor = org.mockito.ArgumentCaptor.forClass(SysAuthAudit.class);
        verify(audit).append(captor.capture());
        assertEquals(1,captor.getValue().getStatus());
        assertEquals("testuser",captor.getValue().getUserName());
        assertNotNull(captor.getValue().getFailureReason());
    }
}
