package com.liangyu.common.filter;

import static org.junit.jupiter.api.Assertions.*;
import java.time.Duration;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockFilterChain;
import org.springframework.mock.web.MockFilterConfig;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

class XssPathSecurityTest
{
    @Test void boundedMatcherPreservesSupportedWildcards()
    {
        assertTrue(new SafePathPattern("/system/**").matches("/system/a/b"));
        assertTrue(new SafePathPattern("/system/**").matches("/system"));
        assertTrue(new SafePathPattern("/system/u?er*").matches("/system/users"));
        assertFalse(new SafePathPattern("/system/*").matches("/system/a/b"));
        assertFalse(new SafePathPattern("/system/*").matches("/other/a"));
        assertThrows(IllegalArgumentException.class, () -> new SafePathPattern("/{x:(a+)+}"));
        assertTimeoutPreemptively(Duration.ofSeconds(2), () -> assertFalse(
                new SafePathPattern("/" + "*a".repeat(100) + "b").matches("/" + "a".repeat(8000))));
    }

    @Test void filterRejectsOverlongPathsAndKeepsGetAndConfiguredExclusions() throws Exception
    {
        var filter = new XssFilter(); var config = new MockFilterConfig();
        config.addInitParameter("excludes", "/system/public/**"); filter.init(config);
        var request = new MockHttpServletRequest();request.setMethod("POST");request.setServletPath("/system/public/a");
        var chain = new MockFilterChain(); filter.doFilter(request,new MockHttpServletResponse(),chain);
        assertSame(request,chain.getRequest());
        request.setServletPath("/system/private"); chain = new MockFilterChain();
        filter.doFilter(request,new MockHttpServletResponse(),chain);
        assertInstanceOf(XssHttpServletRequestWrapper.class,chain.getRequest());
        request.setMethod("GET");chain = new MockFilterChain();filter.doFilter(request,new MockHttpServletResponse(),chain);
        assertSame(request,chain.getRequest());
        request.setServletPath("/" + "a".repeat(8192)); var response = new MockHttpServletResponse();chain=new MockFilterChain();
        filter.doFilter(request,response,chain);assertEquals(414,response.getStatus());assertNull(chain.getRequest());
    }
}
