package com.liangyu.framework.web.service;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;
import com.liangyu.common.core.domain.entity.SysUser;
import com.liangyu.common.core.domain.model.LoginUser;
import com.liangyu.common.enums.AuthLoginMethod;
import com.liangyu.common.exception.ServiceException;
import com.liangyu.system.service.ISysUserService;
import java.util.Set;
import java.util.Map;
import jakarta.servlet.http.Cookie;
import com.liangyu.common.constant.Constants;
import com.liangyu.common.constant.CacheConstants;
import com.liangyu.common.core.redis.RedisCache;
import com.liangyu.framework.security.AuthCookieUtils;
import com.liangyu.framework.security.filter.JwtAuthenticationTokenFilter;
import com.liangyu.framework.security.handle.LogoutSuccessHandlerImpl;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.core.context.SecurityContextHolder;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.SignatureAlgorithm;

/** 保护原 SSO 用户状态、权限加载、Token 签发和单次审计行为。 */
class SysLoginServiceSsoTest
{
    private static final String JWT_SECRET = "test-only-jwt-secret-for-existing-token-service";

    @Test
    void headerCookieAndAliasUseSameJwtWithHeaderPriority()
    {
        var tokens = tokenService(mock(RedisCache.class));
        var request = new MockHttpServletRequest("GET", "/getInfo");
        request.setCookies(new Cookie("AuthToken", "cookie-jwt"));
        assertEquals("cookie-jwt", tokens.getToken(request));
        request.addHeader("AuthToken", "alias-jwt");
        assertEquals("alias-jwt", tokens.getToken(request));
        request.addHeader("Authorization", "Bearer header-jwt");
        assertEquals("header-jwt", tokens.getToken(request));
        assertFalse(tokens.usesCookie(request));
        assertNull(tokens.getLoginUser(request));
    }

    @Test
    void cookieJwtLoadsOriginalSessionAndPermissionSnapshot() throws Exception
    {
        var cache = mock(RedisCache.class);
        var tokens = tokenService(cache);
        var login = new LoginUser(7L, 1L, new SysUser(7L), Set.of("system:user:list"));
        when(cache.getCacheObject(CacheConstants.LOGIN_TOKEN_KEY + "session-7")).thenReturn(login);
        var request = new MockHttpServletRequest("GET", "/getInfo");
        request.setCookies(new Cookie("AuthToken", jwt("session-7")));
        assertSame(login, tokens.getLoginUser(request));
        assertEquals(Set.of("system:user:list"), tokens.getLoginUser(request).getPermissions());
        request.addHeader("Authorization", "Bearer invalid-header");
        assertNull(tokens.getLoginUser(request));
        var filter = new JwtAuthenticationTokenFilter();
        ReflectionTestUtils.setField(filter, "tokenService", tokens);
        var response = new MockHttpServletResponse();
        filter.doFilter(request, response, (req, res) -> fail("invalid Header fell back to Cookie"));
        assertTrue(response.getContentAsString().contains("401"));
        assertNull(response.getCookie("AuthToken"));
    }

    @Test
    void loginEndpointsIgnoreStaleJwtCookieAndNeverAuthenticateFromAuthUser()
    {
        var tokens = tokenService(mock(RedisCache.class));
        for (String path : new String[] {"/login", "/sso/login"}) {
            var request = new MockHttpServletRequest("POST", path);
            request.setCookies(new Cookie("AuthToken", "expired-jwt"), new Cookie("AUTH_USER", "admin"));
            assertNull(tokens.getToken(request));
        }
        var business = new MockHttpServletRequest("GET", "/getInfo");
        business.setCookies(new Cookie("AUTH_USER", "admin"));
        assertNull(tokens.getLoginUser(business));
    }

    @Test
    void invalidCookieProducesSame401AndClearsCookieWithoutReachingBusiness() throws Exception
    {
        var filter = new JwtAuthenticationTokenFilter();
        ReflectionTestUtils.setField(filter, "tokenService", tokenService(mock(RedisCache.class)));
        var request = new MockHttpServletRequest("GET", "/getInfo");
        request.setCookies(new Cookie("AuthToken", "invalid"));
        var response = new MockHttpServletResponse();
        filter.doFilter(request, response, (req, res) -> fail("invalid credentials reached business"));
        assertTrue(response.getContentAsString().contains("401"));
        assertEquals(0, response.getCookie("AuthToken").getMaxAge());
    }

    @Test
    void cookieWriteRequiresSameOriginButOriginalHeaderClientRemainsSupported() throws Exception
    {
        var tokens = mock(TokenService.class);
        var login = new LoginUser(7L, 1L, new SysUser(7L), Set.of());
        when(tokens.getToken(any())).thenReturn("jwt");
        when(tokens.getLoginUser(any())).thenReturn(login);
        when(tokens.usesCookie(any())).thenReturn(true);
        var filter = new JwtAuthenticationTokenFilter();
        ReflectionTestUtils.setField(filter, "tokenService", tokens);
        var request = new MockHttpServletRequest("POST", "/business/save");
        request.addHeader("Host", "cms.local"); request.addHeader("Origin", "http://evil.local");
        var rejected = new MockHttpServletResponse();
        filter.doFilter(request, rejected, (req, res) -> fail("cross origin reached business"));
        assertTrue(rejected.getContentAsString().contains("403"));
        request.removeHeader("Origin"); request.addHeader("Origin", "http://cms.local");
        try {
            filter.doFilter(request, new MockHttpServletResponse(), (req, res) ->
                assertNotNull(SecurityContextHolder.getContext().getAuthentication()));
        } finally { SecurityContextHolder.clearContext(); }
        when(tokens.usesCookie(any())).thenReturn(false);
        request.removeHeader("Origin");
        try {
            filter.doFilter(request, new MockHttpServletResponse(), (req, res) ->
                assertNotNull(SecurityContextHolder.getContext().getAuthentication()));
        } finally { SecurityContextHolder.clearContext(); }
    }

    @Test
    void cookieLogoutRevokesSameSessionAndClearsOnlyApplicationCookie() throws Exception
    {
        var tokens = mock(TokenService.class);
        var login = new LoginUser(7L, 1L, new SysUser(7L), Set.of()); login.setToken("session-7");
        when(tokens.getLoginUser(any())).thenReturn(login); when(tokens.usesCookie(any())).thenReturn(true);
        var logout = new LogoutSuccessHandlerImpl();
        ReflectionTestUtils.setField(logout, "tokenService", tokens);
        ReflectionTestUtils.setField(logout, "auditRecorder", mock(AuthAuditRecorder.class));
        var request = new MockHttpServletRequest("DELETE", "/logout"); request.addHeader("X-SFJZ-Request", "1");
        var response = new MockHttpServletResponse();
        try (var messages = mockStatic(com.liangyu.common.utils.MessageUtils.class)) {
            messages.when(() -> com.liangyu.common.utils.MessageUtils.message("user.logout.success")).thenReturn("退出成功");
            logout.onLogoutSuccess(request, response, null);
        }
        verify(tokens).delLoginUser("session-7");
        assertEquals(0, response.getCookie("AuthToken").getMaxAge());
        assertNull(response.getCookie("AUTH_USER"));
    }

    @Test
    void sameSiteCrossOriginAndNullOriginAreNotTrusted()
    {
        var request = new MockHttpServletRequest("POST", "/save");
        request.addHeader("Host", "cms.local"); request.addHeader("Origin", "null");
        assertFalse(AuthCookieUtils.isSameOriginRequest(request));
        request.removeHeader("Origin"); request.addHeader("Origin", "http://cms.local");
        request.addHeader("Sec-Fetch-Site", "same-site");
        assertFalse(AuthCookieUtils.isSameOriginRequest(request));
    }

    @Test
    void crossOriginLogoutWithoutCookieCannotClearBrowserSession() throws Exception
    {
        var tokens = mock(TokenService.class);
        var logout = new LogoutSuccessHandlerImpl();
        ReflectionTestUtils.setField(logout, "tokenService", tokens);
        var request = new MockHttpServletRequest("POST", "/logout");
        request.addHeader("Host", "cms.local"); request.addHeader("Origin", "http://evil.local");
        var response = new MockHttpServletResponse();
        logout.onLogoutSuccess(request, response, null);
        assertTrue(response.getContentAsString().contains("403"));
        assertNull(response.getCookie("AuthToken"));
        verify(tokens, never()).getLoginUser(any());
    }

    @Test
    void failedServerRevocationStillClearsCookieAndAuditsOnlyFailure() throws Exception
    {
        var tokens = mock(TokenService.class);
        var audit = mock(AuthAuditRecorder.class);
        var login = new LoginUser(7L, 1L, new SysUser(7L), Set.of()); login.setToken("session-7");
        when(tokens.getLoginUser(any())).thenReturn(login);
        doThrow(new IllegalStateException("cache unavailable")).when(tokens).delLoginUser("session-7");
        var logout = new LogoutSuccessHandlerImpl();
        ReflectionTestUtils.setField(logout, "tokenService", tokens);
        ReflectionTestUtils.setField(logout, "auditRecorder", audit);
        var request = new MockHttpServletRequest("DELETE", "/logout"); request.addHeader("X-SFJZ-Request", "1");
        var response = new MockHttpServletResponse();
        assertThrows(IllegalStateException.class, () -> logout.onLogoutSuccess(request, response, null));
        assertEquals(0, response.getCookie("AuthToken").getMaxAge());
        verify(audit).logout(login, false);
        verify(audit, never()).logout(login, true);
    }

    private TokenService tokenService(RedisCache cache)
    {
        var service = new TokenService();
        ReflectionTestUtils.setField(service, "header", "Authorization");
        ReflectionTestUtils.setField(service, "secret", JWT_SECRET);
        ReflectionTestUtils.setField(service, "redisCache", cache);
        return service;
    }

    private String jwt(String session)
    {
        return Jwts.builder().setClaims(Map.of(Constants.LOGIN_USER_KEY, session))
                .signWith(SignatureAlgorithm.HS512, JWT_SECRET).compact();
    }

    @Test
    void rejectsMissingDeletedAndDisabledUsersBeforeTokenCreation()
    {
        for (String state : new String[] {"missing","deleted","disabled"}) {
            var users = mock(ISysUserService.class);
            var tokens = mock(TokenService.class);
            var service = service(users,tokens,mock(UserDetailsServiceImpl.class));
            if (!state.equals("missing")) {
                var user = new SysUser();
                user.setDelFlag(state.equals("deleted") ? "7" : "0");
                user.setStatus(state.equals("disabled") ? "1" : "0");
                when(users.selectUserByUserName("1001")).thenReturn(user);
            }
            assertThrows(ServiceException.class,() -> service.ssoLogin("1001"));
            verifyNoInteractions(tokens);
        }
    }

    @Test
    void reusesPermissionSnapshotAndOriginalTokenService()
    {
        var users = mock(ISysUserService.class);
        var tokens = mock(TokenService.class);
        var details = mock(UserDetailsServiceImpl.class);
        var service = service(users,tokens,details);
        var user = new SysUser();
        user.setUserId(7L); user.setUserName("1001"); user.setDelFlag("0"); user.setStatus("0");
        var login = new LoginUser(7L,1L,user,Set.of("system:user:list"));
        when(users.selectUserByUserName("1001")).thenReturn(user);
        when(details.createLoginUser(user)).thenReturn(login);
        when(tokens.createToken(login)).thenReturn("original-jwt");
        RequestContextHolder.setRequestAttributes(new ServletRequestAttributes(new MockHttpServletRequest()));
        try {
            assertEquals("original-jwt",service.ssoLogin("1001"));
            assertEquals(AuthLoginMethod.SSO.getCode(),login.getLoginMethod());
            assertEquals(Set.of("system:user:list"),login.getPermissions());
            verify(tokens).createToken(login);
        } finally { RequestContextHolder.resetRequestAttributes(); }
    }

    private SysLoginService service(ISysUserService users,TokenService tokens,UserDetailsServiceImpl details)
    {
        var service = new SysLoginService();
        ReflectionTestUtils.setField(service,"userService",users);
        ReflectionTestUtils.setField(service,"tokenService",tokens);
        ReflectionTestUtils.setField(service,"userDetailsService",details);
        ReflectionTestUtils.setField(service,"auditRecorder",mock(AuthAuditRecorder.class));
        return service;
    }
}
