package com.liangyu.framework.web.service;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.InternalAuthenticationServiceException;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;
import com.liangyu.common.exception.ServiceException;
import com.liangyu.common.exception.base.BaseException;
import com.liangyu.framework.web.exception.GlobalExceptionHandler;

class SysLoginServiceExceptionTest
{
    @Test void authenticationInfrastructureErrorsDoNotReachTheClient()
    {
        var manager = mock(AuthenticationManager.class);
        var internal = new InternalAuthenticationServiceException("jdbc:postgresql://private/password=secret");
        when(manager.authenticate(any())).thenThrow(internal);
        var service = service(manager);
        RequestContextHolder.setRequestAttributes(new ServletRequestAttributes(new MockHttpServletRequest()));
        try
        {
            var failure = assertThrows(ServiceException.class, () -> service.login("tester", "password1", null, null));
            assertEquals("登录处理异常，请联系管理员", failure.getMessage());
            assertSame(internal, failure.getCause());
            assertEquals(failure.getMessage(), new GlobalExceptionHandler()
                    .handleServiceException(failure, new MockHttpServletRequest()).get("msg"));
        }
        finally { RequestContextHolder.resetRequestAttributes(); }
    }

    @Test void knownAccountAndMessageCodeErrorsKeepTheirBusinessMessages()
    {
        var manager = mock(AuthenticationManager.class);
        var disabled = new ServiceException("账号已停用");
        when(manager.authenticate(any())).thenThrow(new InternalAuthenticationServiceException("wrapped", disabled));
        var service = service(manager);
        RequestContextHolder.setRequestAttributes(new ServletRequestAttributes(new MockHttpServletRequest()));
        try
        {
            assertSame(disabled, assertThrows(ServiceException.class, () -> service.login("tester", "password1", null, null)));
            assertEquals("文件超过大小限制", new GlobalExceptionHandler()
                    .handleBaseException(new BaseException("文件超过大小限制")).get("msg"));
        }
        finally { RequestContextHolder.resetRequestAttributes(); }
    }

    private SysLoginService service(AuthenticationManager manager)
    {
        var service = new SysLoginService();
        ReflectionTestUtils.setField(service, "authenticationManager", manager);
        ReflectionTestUtils.setField(service, "auditRecorder", mock(AuthAuditRecorder.class));
        return service;
    }
}
