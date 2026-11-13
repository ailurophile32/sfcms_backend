package com.liangyu.common.utils.http;

import static org.junit.jupiter.api.Assertions.*;
import java.net.InetSocketAddress;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.KeyStore;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import javax.net.ssl.HttpsURLConnection;
import javax.net.ssl.KeyManagerFactory;
import javax.net.ssl.SSLContext;
import javax.net.ssl.TrustManagerFactory;
import com.sun.net.httpserver.HttpServer;
import com.sun.net.httpserver.HttpsConfigurator;
import com.sun.net.httpserver.HttpsServer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class HttpUtilsTransportSecurityTest
{
    @TempDir Path directory;
    private HttpServer server;
    private ExecutorService executor;
    private String base;

    @BeforeEach void setUp() throws Exception
    {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        executor = Executors.newVirtualThreadPerTaskExecutor();
        server.setExecutor(executor);
        server.start();
        base = "http://127.0.0.1:" + server.getAddress().getPort();
        new HttpUtils().configureAllowedOrigins(base);
    }

    @AfterEach void close()
    {
        new HttpUtils().configureAllowedOrigins("https://whois.pconline.com.cn");
        server.stop(0);
        executor.shutdownNow();
    }

    @Test void getDecodingAndPostBodyKeepExistingContracts()
    {
        server.createContext("/gbk", exchange -> {
            byte[] bytes = "省\r\n市".getBytes(Charset.forName("GBK"));
            exchange.sendResponseHeaders(200, bytes.length);
            try (var output = exchange.getResponseBody()) { output.write(bytes); }
        });
        var method = new AtomicReference<String>();
        var body = new AtomicReference<String>();
        server.createContext("/post", exchange -> {
            method.set(exchange.getRequestMethod());
            body.set(new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8));
            byte[] bytes = "正常\n返回".getBytes(StandardCharsets.UTF_8);
            exchange.sendResponseHeaders(200, bytes.length);
            try (var output = exchange.getResponseBody()) { output.write(bytes); }
        });
        assertEquals("省市", HttpUtils.sendGet(base + "/gbk", "ip=1", "GBK"));
        assertEquals("正常返回", HttpUtils.sendPost(base + "/post", "name=测试", "text/plain"));
        assertEquals("POST", method.get());
        assertEquals("name=测试", body.get());
    }

    @ParameterizedTest @ValueSource(booleans = { true, false })
    void oversizedResponsesReturnNoPartialContent(boolean fixedLength)
    {
        byte[] bytes = new byte[1024 * 1024 + 1];
        java.util.Arrays.fill(bytes, (byte) 'x');
        server.createContext("/large", exchange -> {
            exchange.getRequestBody().readAllBytes();
            exchange.sendResponseHeaders(200, fixedLength ? bytes.length : 0);
            try (var output = exchange.getResponseBody()) { output.write(bytes); }
            catch (java.io.IOException ignored) { /* 客户端拒绝过大响应后关闭连接。 */ }
        });
        assertEquals("", HttpUtils.sendGet(base + "/large"));
        assertEquals("", HttpUtils.sendPost(base + "/large", "x=1"));
    }

    @Test @Timeout(20)
    void stalledResponseReturnsWithinConfiguredReadTimeout()
    {
        server.createContext("/slow", exchange -> {
            exchange.sendResponseHeaders(200, 0);
            try { Thread.sleep(15000); }
            catch (InterruptedException e) { Thread.currentThread().interrupt(); }
            exchange.close();
        });
        long started = System.nanoTime();
        assertEquals("", HttpUtils.sendGet(base + "/slow"));
        assertTrue((System.nanoTime() - started) / 1_000_000 < 14000);
    }

    @Test void httpHelpersDoNotReadLocalFileUrls() throws Exception
    {
        String url = Files.writeString(directory.resolve("private.txt"), "local-secret").toUri().toString();
        assertEquals("", HttpUtils.sendGet(url));
        assertEquals("", HttpUtils.sendPost(url, ""));
    }

    @Test void redirectsAndUnapprovedTargetsNeverReceiveRequests()
    {
        var hits = new AtomicInteger();
        server.createContext("/destination", exchange -> { hits.incrementAndGet(); exchange.close(); });
        server.createContext("/redirect", exchange -> {
            exchange.getResponseHeaders().set("Location", base + "/destination");
            exchange.sendResponseHeaders(302, -1); exchange.close();
        });
        assertEquals("", HttpUtils.sendGet(base + "/redirect"));
        assertEquals("", HttpUtils.sendPost(base + "/redirect", "x=1"));
        assertEquals("", HttpUtils.sendGet(base.replace("http://", "http://user:secret@") + "/destination"));
        assertEquals("", HttpUtils.sendGet(base + "/destination#fragment"));
        new HttpUtils().configureAllowedOrigins("https://whois.pconline.com.cn");
        assertEquals("", HttpUtils.sendGet(base + "/destination"));
        assertEquals(0, hits.get());
    }

    @Test @Timeout(40)
    void sslUsesDefaultTrustAndHostnameVerification() throws Exception
    {
        Path keyStoreFile = directory.resolve("server.p12");
        String executable = System.getProperty("os.name").startsWith("Windows") ? "keytool.exe" : "keytool";
        Path keytool = Path.of(System.getProperty("java.home"), "bin", executable);
        Process process = new ProcessBuilder(keytool.toString(), "-genkeypair", "-alias", "server", "-keyalg", "RSA",
                "-keysize", "2048", "-dname", "CN=localhost", "-ext", "SAN=dns:localhost", "-validity", "2",
                "-storetype", "PKCS12", "-keystore", keyStoreFile.toString(), "-storepass", "test-password",
                "-keypass", "test-password", "-noprompt").redirectErrorStream(true).start();
        if (!process.waitFor(20, TimeUnit.SECONDS))
        {
            process.destroyForcibly();
            fail("生成本机 TLS 测试证书超时");
        }
        assertEquals(0, process.exitValue(), new String(process.getInputStream().readAllBytes()));
        var keys = KeyStore.getInstance("PKCS12");
        try (var input = Files.newInputStream(keyStoreFile)) { keys.load(input, "test-password".toCharArray()); }
        var keyManagers = KeyManagerFactory.getInstance(KeyManagerFactory.getDefaultAlgorithm());
        keyManagers.init(keys, "test-password".toCharArray());
        var serverContext = SSLContext.getInstance("TLS");
        serverContext.init(keyManagers.getKeyManagers(), null, null);
        var https = HttpsServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        https.setExecutor(executor);
        https.setHttpsConfigurator(new HttpsConfigurator(serverContext));
        var hits = new AtomicInteger();
        var method = new AtomicReference<String>();
        https.createContext("/ok", exchange -> {
            hits.incrementAndGet();
            method.set(exchange.getRequestMethod());
            byte[] bytes = "trusted-response".getBytes(StandardCharsets.UTF_8);
            exchange.sendResponseHeaders(200, bytes.length);
            try (var output = exchange.getResponseBody()) { output.write(bytes); }
        });
        https.start();
        new HttpUtils().configureAllowedOrigins(base + ",https://localhost:" + https.getAddress().getPort()
                + ",https://127.0.0.1:" + https.getAddress().getPort());
        var originalFactory = HttpsURLConnection.getDefaultSSLSocketFactory();
        var originalVerifier = HttpsURLConnection.getDefaultHostnameVerifier();
        try
        {
            String url = "https://localhost:" + https.getAddress().getPort() + "/ok";
            assertEquals("", HttpUtils.sendSSLPost(url, "ticket=test"));
            assertEquals(0, hits.get());
            var trustManagers = TrustManagerFactory.getInstance(TrustManagerFactory.getDefaultAlgorithm());
            trustManagers.init(keys);
            var trustedContext = SSLContext.getInstance("TLS");
            trustedContext.init(null, trustManagers.getTrustManagers(), null);
            HttpsURLConnection.setDefaultSSLSocketFactory(trustedContext.getSocketFactory());
            assertEquals("trusted-response", HttpUtils.sendSSLPost(url, "ticket=test"));
            assertEquals("GET", method.get());
            assertEquals("", HttpUtils.sendSSLPost(url.replace("localhost", "127.0.0.1"), "ticket=test"));
            assertEquals(1, hits.get());
            assertSame(originalVerifier, HttpsURLConnection.getDefaultHostnameVerifier());
        }
        finally
        {
            HttpsURLConnection.setDefaultSSLSocketFactory(originalFactory);
            https.stop(0);
        }
    }

    @Test void endpointPolicyValidatesWithoutUriCreateAndPreservesIpv6AndPreEncodedQuery()
    {
        assertThrows(IllegalArgumentException.class,
                () -> HttpEndpointPolicy.requireAllowed("http://127.0.0.1:8080/a#frag", "http://127.0.0.1:8080"));
        assertThrows(IllegalArgumentException.class,
                () -> HttpEndpointPolicy.requireAllowed("http://user@127.0.0.1:8080/a", "http://127.0.0.1:8080"));
        assertThrows(IllegalArgumentException.class,
                () -> HttpEndpointPolicy.requireAllowed("http://127.0.0.1:8081/a", "http://127.0.0.1:8080"));
        assertThrows(IllegalArgumentException.class,
                () -> HttpEndpointPolicy.requireAllowed("http://127.0.0.1:8080/a\\b", "http://127.0.0.1:8080"));

        java.net.URI ipv6 = HttpEndpointPolicy.requireAllowed(
                "http://[::1]:8080/api/link?code=%2B1&k=中文", "http://[::1]:8080");
        assertEquals("[::1]", ipv6.getHost());
        assertEquals(8080, ipv6.getPort());
        assertEquals("/api/link", ipv6.getRawPath());
        assertEquals("code=%2B1&k=%E4%B8%AD%E6%96%87", ipv6.getRawQuery());

        HttpEndpointPolicy.AllowedEndpoint endpoint = HttpEndpointPolicy.requireAllowedEndpoint(
                "http://127.0.0.1:8080/fm2/api?fixed=1", "http://127.0.0.1:8080");
        java.net.URI combined = HttpEndpointPolicy.appendAllowedQuery(endpoint, "account=%E7%94%A8%E6%88%B7%2BA");
        assertEquals("http://127.0.0.1:8080/fm2/api?fixed=1&account=%E7%94%A8%E6%88%B7%2BA", combined.toString());
        assertThrows(IllegalArgumentException.class,
                () -> HttpEndpointPolicy.appendAllowedQuery(endpoint, "a=1#frag"));
    }
}
