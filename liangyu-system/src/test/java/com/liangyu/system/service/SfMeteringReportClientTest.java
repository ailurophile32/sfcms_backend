package com.liangyu.system.service;

import static org.junit.jupiter.api.Assertions.*;
import com.alibaba.fastjson2.JSON;
import com.liangyu.common.exception.ServiceException;
import com.liangyu.system.integration.metering.WitnessReportEnvelope;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.util.Base64;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import org.apache.commons.codec.digest.DigestUtils;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

/** 本机模拟服务验证完整取报告链路，不连接现场系统或使用真实凭据。 */
class SfMeteringReportClientTest
{
    private HttpServer server;
    private SfMeteringReportClient client;
    private String encodedKey;
    private String apiKey;
    private final byte[] pdf = "%PDF-1.7 test report".getBytes(StandardCharsets.UTF_8);
    private final Set<String> nonces = new HashSet<>();
    private String mode = "encrypted";
    private int fileRequests;

    @BeforeEach void setUp() throws Exception
    {
        byte[] random = new byte[32];
        new SecureRandom().nextBytes(random);
        encodedKey = Base64.getEncoder().encodeToString(random);
        new SecureRandom().nextBytes(random);
        apiKey = Base64.getEncoder().encodeToString(random);
        client = new SfMeteringReportClient();
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/api/integration/witness-reports/", this::respond);
        server.start();
        ReflectionTestUtils.setField(client, "baseUrl", "http://127.0.0.1:" + server.getAddress().getPort());
        ReflectionTestUtils.setField(client, "apiKey", apiKey);
        ReflectionTestUtils.setField(client, "encryptionKey", encodedKey);
    }

    @AfterEach void stop() { if (server != null) server.stop(0); }

    @Test void encryptedFlowPreservesMetadataPdfAndUsesTwoFreshNonces()
    {
        var result = client.fetch(" 量具甲 ");
        assertEquals("量具甲", result.metadata().getString("gaugeNo"));
        assertArrayEquals(pdf, result.content());
        assertEquals(2, nonces.size());
        assertEquals(1, fileRequests);
    }

    @Test void oldClientRemainsCompatibleWhenEncryptionIsNotConfigured()
    {
        mode = "legacy";
        ReflectionTestUtils.setField(client, "encryptionKey", "");
        assertArrayEquals(pdf, client.fetch("量具甲").content());
        assertTrue(nonces.isEmpty());
    }

    @Test void configuredClientRejectsPlainMetadataBeforeFileRequest()
    {
        mode = "legacy";
        assertThrows(ServiceException.class, () -> client.fetch("量具甲"));
        assertEquals(0, fileRequests);
    }

    @Test void metadataFromAnotherQueryIsRejectedBeforeFileRequest()
    {
        mode = "other-query";
        assertThrows(ServiceException.class, () -> client.fetch("量具甲"));
        assertEquals(0, fileRequests);
    }

    @Test void tamperedFileAndPlaintextFileAndMissingVersionAreRejected()
    {
        for (String scenario : new String[] { "tampered", "plain-file", "missing-version", "short-pdf", "invalid-header" })
        {
            mode = scenario;
            assertThrows(ServiceException.class, () -> client.fetch("量具甲"), scenario);
        }
    }

    @Test void remoteHttpAndInvalidKeyFailBeforeNetworkAccess()
    {
        ReflectionTestUtils.setField(client, "baseUrl", "http://example.invalid");
        assertTrue(assertThrows(ServiceException.class, () -> client.fetch("量具甲")).getMessage().contains("HTTPS"));
        ReflectionTestUtils.setField(client, "encryptionKey", "invalid");
        assertTrue(assertThrows(ServiceException.class, () -> client.fetch("量具甲")).getMessage().contains("配置无效"));
    }

    private void respond(HttpExchange exchange) throws java.io.IOException
    {
        try
        {
            if (!apiKey.equals(exchange.getRequestHeaders().getFirst("X-Witness-Api-Key")))
            {
                exchange.sendResponseHeaders(403, -1);
                return;
            }
            String nonce = exchange.getRequestHeaders().getFirst(WitnessReportEnvelope.NONCE_HEADER);
            if (nonce != null) nonces.add(nonce);
            byte[] filePlaintext = "short-pdf".equals(mode) ? "%PDF".getBytes(StandardCharsets.US_ASCII) : "invalid-header".equals(mode) ? "NOTPDF-1.7 test".getBytes(StandardCharsets.US_ASCII) : pdf;
            String digest = DigestUtils.sha256Hex(filePlaintext);
            byte[] body;
            if (exchange.getRequestURI().getPath().endsWith("/latest"))
            {
                Object metadata = Map.of("gaugeNo", "量具甲", "recordId", "1", "reportId", "2", "sha256", digest);
                if (!"legacy".equals(mode))
                {
                    byte[] packet = WitnessReportEnvelope.encrypt(WitnessReportEnvelope.key(encodedKey), "latest", nonce,
                            JSON.toJSONBytes(metadata), "other-query".equals(mode) ? "量具乙" : "量具甲");
                    metadata = Map.of("encryption", WitnessReportEnvelope.VERSION, "payload", Base64.getEncoder().encodeToString(packet));
                }
                body = JSON.toJSONBytes(Map.of("status", Map.of("code", 20000), "body", metadata));
            }
            else
            {
                fileRequests++;
                body = filePlaintext;
                if (!"legacy".equals(mode))
                {
                    if (!"plain-file".equals(mode)) body = WitnessReportEnvelope.encrypt(WitnessReportEnvelope.key(encodedKey),
                            "file", nonce, filePlaintext, "1", "2", digest);
                    if ("tampered".equals(mode)) body[body.length - 1] ^= 1;
                    if (!"missing-version".equals(mode)) exchange.getResponseHeaders().set(WitnessReportEnvelope.VERSION_HEADER, WitnessReportEnvelope.VERSION);
                }
            }
            exchange.sendResponseHeaders(200, body.length);
            exchange.getResponseBody().write(body);
        }
        catch (Exception e) { exchange.sendResponseHeaders(500, -1); }
        finally { exchange.close(); }
    }
}
