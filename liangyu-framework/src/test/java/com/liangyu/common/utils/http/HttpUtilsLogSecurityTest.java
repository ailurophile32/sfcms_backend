package com.liangyu.common.utils.http;

import static org.junit.jupiter.api.Assertions.*;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import org.junit.jupiter.api.Test;
import org.slf4j.LoggerFactory;
import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import com.sun.net.httpserver.HttpServer;
import com.liangyu.common.utils.LogSanitizer;

class HttpUtilsLogSecurityTest
{
    @Test void realRequestsDoNotLogQueryBodyResponseOrInjectedLines() throws Exception
    {
        var logger = (Logger) LoggerFactory.getLogger(HttpUtils.class);
        var appender = new ListAppender<ILoggingEvent>();
        appender.start();
        logger.addAppender(appender);
        var server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/secret-path", exchange -> {
            exchange.getRequestBody().readAllBytes();
            byte[] bytes = "response-secret\r\nforged line".getBytes(StandardCharsets.UTF_8);
            exchange.sendResponseHeaders(200, bytes.length);
            try (var output = exchange.getResponseBody()) { output.write(bytes); }
        });
        server.start();
        try
        {
            String origin = "http://127.0.0.1:" + server.getAddress().getPort();
            new HttpUtils().configureAllowedOrigins(origin);
            String url = origin + "/secret-path";
            assertEquals("", HttpUtils.sendGet(url.replace("http://", "http://user:credential-secret@")));
            assertTrue(HttpUtils.sendGet(url, "token=query-secret").contains("response-secret"));
            assertTrue(HttpUtils.sendPost(url, "password=body-secret").contains("response-secret"));
            HttpUtils.sendSSLPost("invalid URL\r\nforged line", "token=ssl-secret");
            String logs = appender.list.stream().map(ILoggingEvent::getFormattedMessage)
                    .collect(java.util.stream.Collectors.joining("|"));
            for (String secret : java.util.List.of("credential-secret", "query-secret", "body-secret", "response-secret",
                    "ssl-secret", "secret-path", "forged line", "\r", "\n")) assertFalse(logs.contains(secret), logs);
            assertTrue(appender.list.stream().allMatch(event -> event.getThrowableProxy() == null));
            assertEquals("value__next", LogSanitizer.singleLine("value\r\nnext"));
        }
        finally
        {
            new HttpUtils().configureAllowedOrigins("https://whois.pconline.com.cn");
            server.stop(0);
            logger.detachAppender(appender);
            appender.stop();
        }
    }
}
