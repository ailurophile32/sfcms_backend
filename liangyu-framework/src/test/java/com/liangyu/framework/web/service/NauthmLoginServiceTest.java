package com.liangyu.framework.web.service;

import static org.junit.jupiter.api.Assertions.*;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.ServerSocket;
import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.List;
import java.util.concurrent.Executors;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Consumer;
import com.sun.net.httpserver.Headers;
import com.sun.net.httpserver.HttpServer;
import jakarta.servlet.http.Cookie;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import com.alibaba.fastjson2.JSON;
import com.alibaba.fastjson2.JSONObject;
import com.liangyu.common.exception.ServiceException;
import com.liangyu.framework.config.properties.NauthmProperties;

/** 仅使用本机 HTTP stub，验证真实请求协议及失败关闭，不连接集团内网。 */
class NauthmLoginServiceTest
{
    private static final String SUCCESS = """
            {"isError":false,"account":{"code":"00A01001","isLocked":false,"isLeaved":false},"token":"upstream-new-token"}
            """;
    private HttpServer server;
    private ExecutorService executor;
    private NauthmProperties properties;
    private NauthmLoginService service;
    private final AtomicInteger calls = new AtomicInteger();
    private final AtomicReference<JSONObject> sentBody = new AtomicReference<>();
    private final AtomicReference<Headers> sentHeaders = new AtomicReference<>();
    private final AtomicReference<String> sentMethod = new AtomicReference<>();
    private final AtomicReference<String> sentQuery = new AtomicReference<>();
    private String responseBody = SUCCESS;
    private int responseStatus = 200;
    private int delayMs;
    private boolean chunked;

    @BeforeEach
    void setup() throws IOException
    {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        executor = Executors.newCachedThreadPool();
        server.setExecutor(executor);
        server.createContext("/login", exchange -> {
            calls.incrementAndGet();
            sentMethod.set(exchange.getRequestMethod());
            sentQuery.set(exchange.getRequestURI().getRawQuery());
            sentHeaders.set(exchange.getRequestHeaders());
            sentBody.set(JSON.parseObject(new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8)));
            try
            {
                if (delayMs > 0) Thread.sleep(delayMs);
                exchange.getResponseHeaders().add("Location", "/must-not-follow");
                byte[] bytes = responseBody.getBytes(StandardCharsets.UTF_8);
                exchange.sendResponseHeaders(responseStatus, chunked ? 0 : bytes.length);
                exchange.getResponseBody().write(bytes);
            }
            catch (InterruptedException interrupted) { Thread.currentThread().interrupt(); }
            finally { exchange.close(); }
        });
        server.createContext("/must-not-follow", exchange -> {
            calls.incrementAndGet();
            exchange.sendResponseHeaders(500, -1);
            exchange.close();
        });
        server.start();
        properties = validProperties();
        service = new NauthmLoginService(properties);
    }

    @AfterEach
    void cleanup()
    {
        server.stop(0);
        executor.shutdownNow();
    }

    @Test
    void sendsDocumentedBasicHeaderAndOpaqueCookieAndPreservesAlphanumericCode()
    {
        String opaque = "AAE+abc/xyz==%2B";
        var request = request(new Cookie("Ltpatoken", opaque), new Cookie("AUTH_USER", "admin"));
        request.addHeader("X-Forwarded-For", "192.0.2.15, 192.0.2.1");
        properties.setLogHost("cms-backend");
        assertEquals("00A01001", service.authenticate(request));
        assertEquals("POST", sentMethod.get());
        String auth = sentHeaders.get().getFirst("Authorization");
        assertEquals("SGPSPC:SGPSPC2AUTH:fake-password", new String(
                Base64.getDecoder().decode(auth.substring("Basic ".length())), StandardCharsets.UTF_8));
        assertEquals("X-Sec-App-Auth-Key=fake-gateway-key", sentQuery.get());
        assertNull(sentHeaders.get().getFirst("X-Sec-App-Auth-Key"));
        assertTrue(sentHeaders.get().getFirst("Content-Type").startsWith("application/json"));
        JSONObject body = sentBody.get();
        assertEquals(opaque, body.get("token"));
        assertEquals(Boolean.FALSE, body.get("hasAuthInfo"));
        assertEquals(Boolean.FALSE, body.get("hasCompanyInfo"));
        assertEquals("192.0.2.15", body.getJSONObject("logInfo").get("ip"));
        assertEquals("cms-backend", body.getJSONObject("logInfo").get("host"));
        assertEquals(4, body.size());
        assertNull(sentHeaders.get().getFirst("Cookie"));
        assertEquals(1, calls.get());
    }

    @Test
    void configurableCredentialsAndEncodedGatewayKeyAreUsedWithoutChangingCode()
    {
        properties.setAppCode("OTHER_APP");
        properties.setUsername("OTHER_ACCOUNT");
        properties.setPassword("other-test-password");
        properties.setAppAuthKey("key+/=&?#%");
        assertEquals("00A01001", service.authenticate(request(new Cookie("LtpaToken", "token"))));
        assertEquals("X-Sec-App-Auth-Key=key%2B%2F%3D%26%3F%23%25", sentQuery.get());
        assertEquals("OTHER_APP:OTHER_ACCOUNT:other-test-password", new String(Base64.getDecoder().decode(
                sentHeaders.get().getFirst("Authorization").substring("Basic ".length())), StandardCharsets.UTF_8));
        assertEquals(1, calls.get());
    }

    @Test
    void usesLocalAddressWithoutDependingOnPublicDomain()
    {
        var request = request(new Cookie("LtpaToken", "token"));
        request.setLocalAddr("192.0.2.20");
        request.addHeader("Host", "untrusted.example");
        assertEquals("00A01001", service.authenticate(request));
        assertEquals("192.0.2.20", sentBody.get().getJSONObject("logInfo").get("host"));
    }

    @Test
    void rejectsMissingDuplicateBlankOversizedAndControlCharacterCookiesBeforeNetwork()
    {
        List<Cookie[]> cases = List.of(new Cookie[0], new Cookie[] {new Cookie("AUTH_USER", "admin")},
                new Cookie[] {new Cookie("LtpaToken", " ")},
                new Cookie[] {new Cookie("LtpaToken", "first"), new Cookie("LTPATOKEN", "second")},
                new Cookie[] {new Cookie("LtpaToken", "x".repeat(8193))},
                new Cookie[] {new Cookie("LtpaToken", "bad\nvalue")});
        for (Cookie[] cookies : cases)
        {
            var request = request(cookies);
            request.addHeader("LtpaToken", "header-token");
            request.setParameter("token", "query-token");
            request.setContent("{\"token\":\"body-token\"}".getBytes(StandardCharsets.UTF_8));
            assertEquals(403, assertThrows(ServiceException.class, () -> service.authenticate(request)).getCode());
        }
        assertEquals(0, calls.get());
    }

    @Test
    void requiresExplicitSuccessAndWellTypedIdentityAndAccountState()
    {
        for (String json : new String[] {"null", "[]", "<html>error</html>", "{}", "{\"account\":{\"code\":\"admin\"}}",
                SUCCESS.replace("\"isError\":false", "\"isError\":\"false\""),
                SUCCESS.replace("\"00A01001\"", "1001"), SUCCESS.replace("\"00A01001\"", "\" \""),
                SUCCESS.replace("\"00A01001\"", "\"" + "a".repeat(65) + "\""),
                SUCCESS.replace("\"isLocked\":false", "\"isLocked\":null"),
                SUCCESS.replace("\"isLeaved\":false", "\"isLeaved\":\"false\""),
                "{\"isError\":false,\"account\":{\"code\":\"admin\"}}", "{\"isError\":false}"})
        {
            responseBody = json;
            assertEquals(502, failure().getCode(), json);
        }
    }

    @Test
    void errorLockedAndLeavedAccountsAreRejectedWithoutEchoingUpstreamSecrets()
    {
        for (String json : new String[] {
                SUCCESS.replace("\"isError\":false", "\"isError\":true"),
                SUCCESS.replace("\"isLocked\":false", "\"isLocked\":true"),
                SUCCESS.replace("\"isLeaved\":false", "\"isLeaved\":true")})
        {
            responseBody = json.replace("\"token\":", "\"message\":\"fake-password portal-token\",\"token\":");
            var failure = failure();
            assertEquals(403, failure.getCode());
            assertFalse(failure.getMessage().contains("fake-password"));
            assertFalse(failure.getMessage().contains("portal-token"));
            assertNull(failure.getCause());
        }
    }

    @Test
    void rejectsRedirectsAndNonSuccessHttpStatusesWithoutRetry()
    {
        for (int status : new int[] {301, 302, 307, 401, 403, 500})
        {
            responseStatus = status;
            int before = calls.get();
            assertEquals(502, failure().getCode());
            assertEquals(before + 1, calls.get());
        }
    }

    @Test
    void rejectsOversizedFixedLengthAndChunkedResponses()
    {
        responseBody = "x".repeat(64 * 1024 + 1);
        assertEquals(502, failure().getCode());
        chunked = true;
        assertEquals(502, failure().getCode());
    }

    @Test
    void returnsBoundedTimeoutWithoutRetry()
    {
        properties.setReadTimeoutMs(50);
        delayMs = 500;
        assertEquals(504, failure().getCode());
        assertEquals(1, calls.get());
    }

    @Test
    void connectionFailureHasSanitizedMessage() throws IOException
    {
        int closedPort;
        try (var socket = new ServerSocket(0)) { closedPort = socket.getLocalPort(); }
        properties.setLoginUrl("http://127.0.0.1:" + closedPort + "/login");
        var failure = failure();
        assertEquals(502, failure.getCode());
        assertNull(failure.getCause());
        assertFalse(failure.getMessage().contains("127.0.0.1"));
    }

    @Test
    void invalidConfigurationFailsBeforeNetwork()
    {
        List<Consumer<NauthmProperties>> cases = List.of(p -> p.setPassword(""), p -> p.setAppCode(""),
                p -> p.setUsername(""), p -> p.setAppCode("bad:app"), p -> p.setAppAuthKey(""),
                p -> p.setAppAuthKey("bad\nkey"), p -> p.setLoginUrl("file:/tmp/login"),
                p -> p.setLoginUrl("http://user:password@localhost/login"),
                p -> p.setLoginUrl("http://localhost/login?token=secret"),
                p -> p.setConnectTimeoutMs(0), p -> p.setReadTimeoutMs(0));
        for (var change : cases)
        {
            properties = validProperties();
            change.accept(properties);
            service = new NauthmLoginService(properties);
            assertEquals(503, failure().getCode());
        }
        assertEquals(0, calls.get());
    }

    private ServiceException failure()
    {
        return assertThrows(ServiceException.class, () -> service.authenticate(request(new Cookie("LtpaToken", "portal-token"))));
    }

    private MockHttpServletRequest request(Cookie... cookies)
    {
        var request = new MockHttpServletRequest("POST", "/sso/login");
        request.setCookies(cookies);
        return request;
    }

    private NauthmProperties validProperties()
    {
        var p = new NauthmProperties();
        p.setLoginUrl("http://127.0.0.1:" + server.getAddress().getPort() + "/login");
        p.setAppCode("SGPSPC");
        p.setUsername("SGPSPC2AUTH");
        p.setPassword("fake-password");
        p.setAppAuthKey("fake-gateway-key");
        return p;
    }
}
