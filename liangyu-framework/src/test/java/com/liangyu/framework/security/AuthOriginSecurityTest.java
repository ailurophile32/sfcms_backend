package com.liangyu.framework.security;

import static org.junit.jupiter.api.Assertions.*;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;

class AuthOriginSecurityTest
{
    @Test void normalizesDefaultPortsAndRejectsHostInjection()
    {
        var request = new MockHttpServletRequest();request.addHeader("Origin","https://cms.example");
        request.addHeader("Host","CMS.example:443"); assertTrue(AuthCookieUtils.isSameOriginRequest(request));
        for (String host : new String[]{"evil.example", "cms.example:80", "cms.example,evil.example", "cms.example/path", "user@cms.example"})
        { request.removeHeader("Host");request.addHeader("Host",host);assertFalse(AuthCookieUtils.isSameOriginRequest(request)); }
        request.removeHeader("Host");request.addHeader("Host","cms.example");
        request.addHeader("Sec-Fetch-Site","cross-site");assertFalse(AuthCookieUtils.isSameOriginRequest(request));
    }
}
