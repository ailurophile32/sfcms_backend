package com.liangyu.common.filter;

import static org.junit.jupiter.api.Assertions.*;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.mock.web.MockFilterConfig;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

class RefererFilterSecurityTest
{
    @ParameterizedTest
    @ValueSource(strings = { "https://example.com/page?next=anything", "https://EXAMPLE.com:443/page", "http://localhost:8000/login" })
    void acceptsConfiguredOrigins(String referer) throws Exception
    {
        assertTrue(invoke(referer));
    }

    @ParameterizedTest
    @ValueSource(strings = { "https://example.com.evil.test/", "https://evil.test/example.com", "https://evil.test/?next=example.com",
            "https://example.com@evil.test/", "https://evil@example.com/", "https://example.com:444/", "http://localhost:9000/",
            "javascript:example.com", "//example.com/page", "https://example.com/\r\nX-Injected: true", "<script>example.com</script>", "" })
    void rejectsSubstringUserInfoAndWrongPortWithoutEcho(String referer) throws Exception
    {
        assertFalse(invoke(referer));
    }

    private boolean invoke(String referer) throws Exception
    {
        var filter = new RefererFilter();
        var config = new MockFilterConfig();
        config.addInitParameter("allowedDomains", "example.com, localhost:8000");
        filter.init(config);
        var request = new MockHttpServletRequest();
        request.addHeader("Referer", referer);
        var response = new MockHttpServletResponse();
        boolean[] proceeded = { false };
        filter.doFilter(request, response, (req, resp) -> proceeded[0] = true);
        if (!proceeded[0])
        {
            assertEquals(403, response.getStatus());
            assertTrue(response.getErrorMessage().equals("Access denied: Referer is not allowed")
                    || response.getErrorMessage().equals("Access denied: Referer header is required"));
        }
        return proceeded[0];
    }
}
