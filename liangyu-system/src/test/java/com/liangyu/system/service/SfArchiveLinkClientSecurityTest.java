package com.liangyu.system.service;

import static org.junit.jupiter.api.Assertions.*;
import java.net.InetSocketAddress;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import java.util.stream.Collectors;
import com.sun.net.httpserver.HttpServer;
import com.liangyu.common.exception.ServiceException;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.test.util.ReflectionTestUtils;

class SfArchiveLinkClientSecurityTest
{
    private HttpServer server;
    private ExecutorService executor;
    private SfArchiveLinkClient client;
    private String base;

    @BeforeEach void setUp() throws Exception
    {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        executor = Executors.newVirtualThreadPerTaskExecutor();
        server.setExecutor(executor);
        server.start();
        base = "http://127.0.0.1:" + server.getAddress().getPort();
        client = new SfArchiveLinkClient();
        ReflectionTestUtils.setField(client, "allowedOrigins", base);
        ReflectionTestUtils.setField(client, "generateLinkUrl", base + "/generate?source=1");
        ReflectionTestUtils.setField(client, "connectTimeout", 5000);
        ReflectionTestUtils.setField(client, "readTimeout", 10000);
    }

    @AfterEach void close()
    {
        server.stop(0);
        executor.shutdownNow();
    }

    @Test void encodesParametersAndPreservesReturnedLinkWithoutAddingAnOriginAllowlist()
    {
        String link = "https://viewer.example.test:8443/view?ticket=test#page=1";
        var query = new AtomicReference<String>();
        server.createContext("/generate", exchange -> {
            query.set(exchange.getRequestURI().getRawQuery());
            byte[] bytes = ("{\"code\":200,\"data\":\"" + link + "\"}").getBytes(StandardCharsets.UTF_8);
            exchange.sendResponseHeaders(200, bytes.length);
            try (var output = exchange.getResponseBody()) { output.write(bytes); }
        });
        assertEquals(link, client.generateLink("用户+A", "图号+1 & 2/3"));
        Map<String, String> parameters = Arrays.stream(query.get().split("&"))
                .map(item -> item.split("=", 2)).collect(Collectors.toMap(pair -> pair[0],
                        pair -> URLDecoder.decode(pair[1], StandardCharsets.UTF_8)));
        assertEquals(Map.of("source", "1", "account", "用户+A", "msCode", "图号+1 & 2/3"), parameters);
    }

    @ParameterizedTest @ValueSource(ints = { 301, 302, 303, 307, 308 })
    void redirectsNeverTriggerTheDestinationRequest(int status)
    {
        var hits = new AtomicInteger();
        server.createContext("/destination", exchange -> {
            hits.incrementAndGet();
            exchange.sendResponseHeaders(200, -1);
            exchange.close();
        });
        server.createContext("/generate", exchange -> {
            exchange.getResponseHeaders().set("Location", base + "/destination");
            exchange.sendResponseHeaders(status, -1);
            exchange.close();
        });
        ServiceException error = assertThrows(ServiceException.class, () -> client.generateLink("tester", "A"));
        assertTrue(error.getMessage().contains("HTTP " + status));
        assertEquals(0, hits.get());
    }

    @ParameterizedTest
    @ValueSource(strings = { "file:///C:/local.txt", "ftp://example.test/file", "http://user:secret@example.test/api",
            "http://example.test:0/api", "http://example.test:65536/api", "http://example.test:bad/api",
            "http://example.test/api#fragment", "//example.test/api", "invalid URL" })
    void invalidConfigurationFailsBeforeAnyRequest(String url)
    {
        ReflectionTestUtils.setField(client, "generateLinkUrl", url);
        ServiceException error = assertThrows(ServiceException.class, () -> client.generateLink("tester", "A"));
        assertEquals("档案系统接口地址配置无效，请联系管理员", error.getMessage());
    }

    @ParameterizedTest @ValueSource(booleans = { true, false })
    void oversizedFixedLengthAndChunkedResponsesAreRejected(boolean fixedLength)
    {
        byte[] bytes = new byte[1024 * 1024 + 1];
        server.createContext("/generate", exchange -> {
            exchange.sendResponseHeaders(200, fixedLength ? bytes.length : 0);
            try (var output = exchange.getResponseBody()) { output.write(bytes); }
            catch (java.io.IOException ignored) { /* 客户端拒绝过大响应后会主动断开。 */ }
        });
        ServiceException error = assertThrows(ServiceException.class, () -> client.generateLink("tester", "A"));
        assertEquals("档案系统响应超过允许大小", error.getMessage());
    }

    @Test void zeroTimeoutConfigurationStillHasAFiniteReadTimeout()
    {
        ReflectionTestUtils.setField(client, "connectTimeout", 0);
        ReflectionTestUtils.setField(client, "readTimeout", 0);
        server.createContext("/generate", exchange -> {
            try { Thread.sleep(2500); }
            catch (InterruptedException e) { Thread.currentThread().interrupt(); }
            exchange.close();
        });
        long started = System.nanoTime();
        ServiceException error = assertThrows(ServiceException.class, () -> client.generateLink("tester", "A"));
        assertEquals("档案系统响应超时，请稍后重试", error.getMessage());
        assertTrue((System.nanoTime() - started) / 1_000_000 < 2400);
    }

    @Test void unapprovedOriginIsRejectedBeforeNetworkAccess()
    {
        var hits = new AtomicInteger();
        server.createContext("/generate", exchange -> { hits.incrementAndGet(); exchange.close(); });
        ReflectionTestUtils.setField(client, "allowedOrigins", "http://127.0.0.1:1");
        assertThrows(ServiceException.class, () -> client.generateLink("tester", "A"));
        assertEquals(0, hits.get());
    }

    @Test void businessErrorMessagesRemainUsable()
    {
        server.createContext("/generate", exchange -> {
            byte[] bytes = "{\"code\":404,\"msg\":\"未找到对应档案\"}".getBytes(StandardCharsets.UTF_8);
            exchange.sendResponseHeaders(200, bytes.length);
            try (var output = exchange.getResponseBody()) { output.write(bytes); }
        });
        assertEquals("未找到对应档案", assertThrows(ServiceException.class,
                () -> client.generateLink("tester", "A")).getMessage());
    }

    @Test void unsafeOrOversizedMsCodeIsRejectedBeforeNetworkAccess()
    {
        var hits = new AtomicInteger();
        server.createContext("/generate", exchange -> { hits.incrementAndGet(); exchange.close(); });
        for (String invalid : new String[] { "A\r\nB", "A\nB", "A#frag", "A\\path", "X".repeat(257) })
        {
            ServiceException error = assertThrows(ServiceException.class, () -> client.generateLink("tester", invalid));
            assertEquals("文件编号格式无效", error.getMessage());
        }
        assertEquals(0, hits.get());
    }
}
