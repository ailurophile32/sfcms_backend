package com.liangyu.system.service.impl;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.liangyu.system.config.MailProperties;
import com.liangyu.system.enums.MailAttemptResult;
import com.liangyu.system.service.impl.SmtpMailClient.OutgoingMail;
import com.liangyu.system.service.impl.SmtpMailClient.SendOutcome;
import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.Properties;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.support.StaticListableBeanFactory;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.mail.javamail.JavaMailSenderImpl;

/**
 * SMTP 发信适配测试：用脚本化的本地假 SMTP 服务模拟接受、拒收、正文后断开、连不上和认证失败，
 * 校验每种情况的分类，以及同一批次复用连接、出错后重新连接。
 */
class SmtpMailClientTest
{
    private FakeSmtpServer server;

    @AfterEach
    void tearDown() throws IOException
    {
        if (server != null)
        {
            server.close();
        }
    }

    @Test
    void acceptedMailsReuseOneConnectionAndCarryHeaders() throws Exception
    {
        server = new FakeSmtpServer(Scenario.ACCEPT);
        SmtpMailClient client = client(server.port(), false);
        try (SmtpMailClient.Batch batch = client.openBatch())
        {
            SendOutcome first = batch.send(mail("<1.abc@sfjz.example.com>"));
            SendOutcome second = batch.send(mail("<2.def@sfjz.example.com>"));
            assertEquals(MailAttemptResult.ACCEPTED, first.result());
            assertEquals(250, first.smtpCode());
            assertTrue(first.response().startsWith("250 2.0.0 Ok: queued"));
            assertEquals(MailAttemptResult.ACCEPTED, second.result());
        }
        assertEquals(1, server.connections.get());
        String data = server.messages.get(0);
        assertTrue(data.contains("Message-ID: <1.abc@sfjz.example.com>"));
        assertTrue(data.contains("Subject: =?UTF-8?"), "中文标题按 UTF-8 编码");
        assertTrue(data.matches("(?s).*Content-Type: text/html;\\s*charset=UTF-8.*"));
        assertTrue(data.contains("noreply@sfjz.example.com"));
        assertTrue(server.commands.contains("RCPT TO:<zhangwei@example.com>"));
    }

    @Test
    void rejectionsAreClassifiedByReturnCode() throws Exception
    {
        server = new FakeSmtpServer(Scenario.RCPT_550);
        assertOutcome(MailAttemptResult.PERMANENT_FAILURE, 550);
        server.close();
        server = new FakeSmtpServer(Scenario.RCPT_451);
        assertOutcome(MailAttemptResult.TRANSIENT_FAILURE, 451);
        server.close();
        server = new FakeSmtpServer(Scenario.DATA_554);
        assertOutcome(MailAttemptResult.PERMANENT_FAILURE, 554);
    }

    @Test
    void droppedAfterBodyIsUnknownAndNextMailReconnects() throws Exception
    {
        server = new FakeSmtpServer(Scenario.DROP_AFTER_DATA);
        try (SmtpMailClient.Batch batch = client(server.port(), false).openBatch())
        {
            SendOutcome outcome = batch.send(mail("<1.a@x>"));
            assertEquals(MailAttemptResult.UNKNOWN, outcome.result());
            assertFalse(outcome.connectionFailure());
            batch.send(mail("<2.b@x>"));
        }
        assertEquals(2, server.connections.get(), "出错后下一封重新连接");
    }

    @Test
    void connectionAndAuthenticationFailuresStopTheBatch() throws Exception
    {
        int closedPort;
        try (ServerSocket probe = new ServerSocket(0, 1, InetAddress.getLoopbackAddress()))
        {
            closedPort = probe.getLocalPort();
        }
        try (SmtpMailClient.Batch batch = client(closedPort, false).openBatch())
        {
            SendOutcome outcome = batch.send(mail("<1.a@x>"));
            assertEquals(MailAttemptResult.TRANSIENT_FAILURE, outcome.result());
            assertTrue(outcome.connectionFailure());
            assertTrue(outcome.response().startsWith("连接 SMTP 失败"));
        }

        server = new FakeSmtpServer(Scenario.AUTH_FAIL);
        SmtpMailClient client = client(server.port(), true);
        try (SmtpMailClient.Batch batch = client.openBatch())
        {
            SendOutcome outcome = batch.send(mail("<1.a@x>"));
            assertEquals(MailAttemptResult.TRANSIENT_FAILURE, outcome.result());
            assertTrue(outcome.connectionFailure());
            assertEquals("SMTP 认证失败，请检查部署凭据", outcome.response());
        }
        assertEquals("SMTP 认证失败，请检查部署凭据", client.checkConnection());
    }

    @Test
    void configurationRequiresHostAndSender() throws Exception
    {
        server = new FakeSmtpServer(Scenario.ACCEPT);
        assertNull(client(server.port(), false).checkConnection());

        JavaMailSenderImpl noHost = new JavaMailSenderImpl();
        MailProperties properties = new MailProperties();
        properties.setFromAddress("noreply@sfjz.example.com");
        assertFalse(new SmtpMailClient(provider(noHost), properties).isConfigured());
        assertFalse(new SmtpMailClient(new StaticListableBeanFactory().getBeanProvider(JavaMailSender.class),
                properties).isConfigured());
        JavaMailSenderImpl noFrom = sender(server.port(), false);
        assertFalse(new SmtpMailClient(provider(noFrom), new MailProperties()).isConfigured());
    }

    private void assertOutcome(MailAttemptResult expected, int code) throws Exception
    {
        try (SmtpMailClient.Batch batch = client(server.port(), false).openBatch())
        {
            SendOutcome outcome = batch.send(mail("<1.a@x>"));
            assertEquals(expected, outcome.result(), server.scenario.name());
            assertEquals(code, outcome.smtpCode(), server.scenario.name());
            assertFalse(outcome.connectionFailure());
        }
    }

    private static OutgoingMail mail(String messageId)
    {
        return new OutgoingMail("zhangwei@example.com", "张伟", "[待办] 工作联系单 GZLXD-1 待您办理", "<p>您好</p>", messageId);
    }

    private static SmtpMailClient client(int port, boolean auth)
    {
        MailProperties properties = new MailProperties();
        properties.setFromAddress("noreply@sfjz.example.com");
        return new SmtpMailClient(provider(sender(port, auth)), properties);
    }

    private static JavaMailSenderImpl sender(int port, boolean auth)
    {
        JavaMailSenderImpl sender = new JavaMailSenderImpl();
        sender.setHost("127.0.0.1");
        sender.setPort(port);
        sender.setProtocol("smtp");
        Properties properties = new Properties();
        properties.put("mail.smtp.connectiontimeout", "2000");
        properties.put("mail.smtp.timeout", "2000");
        properties.put("mail.smtp.writetimeout", "2000");
        if (auth)
        {
            sender.setUsername("cms");
            sender.setPassword("wrong");
            properties.put("mail.smtp.auth", "true");
        }
        sender.setJavaMailProperties(properties);
        return sender;
    }

    private static org.springframework.beans.factory.ObjectProvider<JavaMailSender> provider(JavaMailSender sender)
    {
        return new StaticListableBeanFactory(Map.of("mailSender", sender)).getBeanProvider(JavaMailSender.class);
    }

    enum Scenario
    {
        ACCEPT, RCPT_550, RCPT_451, DATA_554, DROP_AFTER_DATA, AUTH_FAIL
    }

    /** 按场景逐条应答的最小 SMTP 服务，只服务本测试。 */
    static final class FakeSmtpServer implements AutoCloseable
    {
        final Scenario scenario;
        final AtomicInteger connections = new AtomicInteger();
        final List<String> commands = new CopyOnWriteArrayList<>();
        final List<String> messages = new CopyOnWriteArrayList<>();
        private final ServerSocket socket;
        private final Thread thread;

        FakeSmtpServer(Scenario scenario) throws IOException
        {
            this.scenario = scenario;
            this.socket = new ServerSocket(0, 10, InetAddress.getLoopbackAddress());
            this.thread = new Thread(this::serve, "fake-smtp");
            thread.setDaemon(true);
            thread.start();
        }

        int port()
        {
            return socket.getLocalPort();
        }

        private void serve()
        {
            while (!socket.isClosed())
            {
                try (Socket client = socket.accept())
                {
                    connections.incrementAndGet();
                    handle(client);
                }
                catch (IOException ignored)
                {
                    // 客户端断开或服务关闭，继续等待下一个连接或退出。
                }
            }
        }

        private void handle(Socket client) throws IOException
        {
            BufferedReader in = new BufferedReader(new InputStreamReader(client.getInputStream(), StandardCharsets.UTF_8));
            OutputStream out = client.getOutputStream();
            reply(out, "220 fake ESMTP");
            String line;
            while ((line = in.readLine()) != null)
            {
                commands.add(line);
                String command = line.toUpperCase();
                if (command.startsWith("EHLO"))
                {
                    reply(out, "250-fake\r\n250-AUTH LOGIN PLAIN\r\n250 OK");
                }
                else if (command.startsWith("AUTH"))
                {
                    reply(out, "535 5.7.8 Authentication failed");
                }
                else if (command.startsWith("MAIL FROM"))
                {
                    reply(out, "250 2.1.0 Ok");
                }
                else if (command.startsWith("RCPT TO"))
                {
                    reply(out, switch (scenario)
                    {
                        case RCPT_550 -> "550 5.1.1 Mailbox not found";
                        case RCPT_451 -> "451 4.3.0 Try again later";
                        default -> "250 2.1.5 Ok";
                    });
                }
                else if (command.equals("DATA"))
                {
                    reply(out, "354 End data with <CR><LF>.<CR><LF>");
                    StringBuilder data = new StringBuilder();
                    while ((line = in.readLine()) != null && !line.equals("."))
                    {
                        data.append(line).append('\n');
                    }
                    messages.add(data.toString());
                    if (scenario == Scenario.DROP_AFTER_DATA)
                    {
                        return;
                    }
                    reply(out, scenario == Scenario.DATA_554 ? "554 5.7.1 Message rejected" : "250 2.0.0 Ok: queued as ABC");
                }
                else if (command.equals("QUIT"))
                {
                    reply(out, "221 Bye");
                    return;
                }
                else
                {
                    reply(out, "250 OK");
                }
            }
        }

        private static void reply(OutputStream out, String text) throws IOException
        {
            out.write((text + "\r\n").getBytes(StandardCharsets.UTF_8));
            out.flush();
        }

        @Override
        public void close() throws IOException
        {
            socket.close();
        }
    }
}
