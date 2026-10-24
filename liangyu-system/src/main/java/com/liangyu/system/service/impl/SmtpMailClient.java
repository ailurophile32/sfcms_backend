package com.liangyu.system.service.impl;

import com.liangyu.system.config.MailProperties;
import com.liangyu.system.enums.MailAttemptResult;
import com.liangyu.system.utils.MailFailureClassifier;
import jakarta.mail.AuthenticationFailedException;
import jakarta.mail.MessagingException;
import jakarta.mail.Provider;
import jakarta.mail.Session;
import jakarta.mail.internet.InternetAddress;
import jakarta.mail.internet.MimeMessage;
import java.io.UnsupportedEncodingException;
import java.nio.charset.StandardCharsets;
import java.util.Properties;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.mail.javamail.JavaMailSenderImpl;
import org.springframework.mail.javamail.MimeMessageHelper;
import org.springframework.stereotype.Component;

/**
 * SMTP 发信适配，移植自 SFLH EmailService 的 MimeMessageHelper HTML 发信方式。
 *
 * 不直接调用 JavaMailSenderImpl.send：它把各阶段的失败混在一起，无法区分“邮件肯定没发出”和“可能已发出”。
 * 这里沿用 spring.mail.* 配置的主机、凭据和会话属性，用 TrackingSmtpTransport 自己控制连接和发送，
 * 出错时把服务器返回码和“正文是否已开始传输”交给 MailFailureClassifier 判断。
 * 一批邮件复用同一个连接；任何一次发送出错后都断开，下一封重新连接。
 */
@Component
public class SmtpMailClient
{
    private final ObjectProvider<JavaMailSender> senderProvider;

    private final MailProperties properties;

    public SmtpMailClient(ObjectProvider<JavaMailSender> senderProvider, MailProperties properties)
    {
        this.senderProvider = senderProvider;
        this.properties = properties;
    }

    /** 待发送的一封邮件；messageId 由调用方按任务生成，便于到邮件服务器日志中追查。 */
    public record OutgoingMail(String toAddress, String toName, String subject, String bodyHtml, String messageId)
    {
    }

    /**
     * 一次发送的结果。connectionFailure 表示连不上或认证失败，邮件肯定没发出，
     * 调用方据此把本批其余邮件放回队列，避免 SMTP 故障时白白消耗重试次数。
     */
    public record SendOutcome(MailAttemptResult result, Integer smtpCode, String response, boolean connectionFailure)
    {
    }

    /** 运行状态页展示的 SMTP 配置摘要；只说明凭据是否已配置，不返回账号和密码。 */
    public record SmtpSummary(String host, Integer port, String protocol, boolean credentialsConfigured,
            String fromAddress, String fromName)
    {
    }

    /** spring.mail.host 和发件地址都已配置时才可以发送。 */
    public boolean isConfigured()
    {
        JavaMailSenderImpl sender = sender();
        return sender != null && hasText(sender.getHost()) && hasText(fromAddress(sender));
    }

    public SmtpSummary summary()
    {
        JavaMailSenderImpl sender = sender();
        if (sender == null)
        {
            return new SmtpSummary(null, null, null, false, properties.getFromAddress(), properties.getFromName());
        }
        return new SmtpSummary(sender.getHost(), sender.getPort(), sender.getProtocol(),
                hasText(sender.getUsername()) && hasText(sender.getPassword()), fromAddress(sender),
                properties.getFromName());
    }

    /** 打开一个发信批次；调用前应先确认 isConfigured()。 */
    public Batch openBatch()
    {
        JavaMailSenderImpl sender = sender();
        if (sender == null)
        {
            throw new IllegalStateException("未配置 SMTP（spring.mail.host）");
        }
        return new Batch(sender);
    }

    /** 只连接并认证，不发送邮件，供运行状态页检测连接；成功返回 null，失败返回原因。 */
    public String checkConnection()
    {
        if (!isConfigured())
        {
            return "未配置 SMTP 服务器或发件地址";
        }
        try (Batch batch = openBatch())
        {
            batch.ensureConnected();
            return null;
        }
        catch (AuthenticationFailedException e)
        {
            return "SMTP 认证失败，请检查部署凭据";
        }
        catch (MessagingException e)
        {
            return "连接 SMTP 失败：" + MailFailureClassifier.summary(e);
        }
    }

    private JavaMailSenderImpl sender()
    {
        JavaMailSender sender = senderProvider.getIfAvailable();
        return sender instanceof JavaMailSenderImpl impl ? impl : null;
    }

    private String fromAddress(JavaMailSenderImpl sender)
    {
        return hasText(properties.getFromAddress()) ? properties.getFromAddress().trim() : sender.getUsername();
    }

    private static boolean hasText(String text)
    {
        return text != null && !text.isBlank();
    }

    /** 一批邮件共用的 SMTP 连接，用完必须关闭。 */
    public final class Batch implements AutoCloseable
    {
        private final JavaMailSenderImpl sender;

        private final Session session;

        private TrackingSmtpTransport transport;

        private Batch(JavaMailSenderImpl sender)
        {
            this.sender = sender;
            // 复制 spring.mail.properties 自建会话，不改动 Spring 管理的 JavaMailSenderImpl。
            Properties mailProperties = new Properties();
            mailProperties.putAll(sender.getJavaMailProperties());
            this.session = Session.getInstance(mailProperties);
        }

        public SendOutcome send(OutgoingMail mail)
        {
            MimeMessage message;
            try
            {
                message = buildMessage(mail);
            }
            catch (MessagingException | UnsupportedEncodingException e)
            {
                return new SendOutcome(MailAttemptResult.PERMANENT_FAILURE, null,
                        "邮件内容无法生成：" + MailFailureClassifier.summary(e), false);
            }
            try
            {
                ensureConnected();
            }
            catch (AuthenticationFailedException e)
            {
                int code = lastReturnCode();
                close();
                return new SendOutcome(MailAttemptResult.TRANSIENT_FAILURE, code > 0 ? code : null,
                        "SMTP 认证失败，请检查部署凭据", true);
            }
            catch (MessagingException e)
            {
                close();
                return new SendOutcome(MailAttemptResult.TRANSIENT_FAILURE, null,
                        "连接 SMTP 失败：" + MailFailureClassifier.summary(e), true);
            }
            try
            {
                transport.sendMessage(message, message.getAllRecipients());
                return new SendOutcome(MailAttemptResult.ACCEPTED, lastReturnCode(), lastResponse(), false);
            }
            catch (MessagingException e)
            {
                MailFailureClassifier.Failure failure = MailFailureClassifier.classify(e, transport.isDataStarted());
                close();
                return new SendOutcome(failure.result(), failure.smtpCode(), MailFailureClassifier.summary(e), false);
            }
        }

        private void ensureConnected() throws MessagingException
        {
            if (transport != null && transport.isConnected())
            {
                return;
            }
            String protocol = "smtps".equalsIgnoreCase(sender.getProtocol()) ? "smtps" : "smtp";
            // 显式 Provider 才能让会话实例化自定义传输类；仅设置 mail.smtp.class 只会匹配已注册的提供者。
            transport = (TrackingSmtpTransport) session.getTransport(new Provider(Provider.Type.TRANSPORT, protocol,
                    TrackingSmtpTransport.class.getName(), "liangyu", "1"));
            String username = hasText(sender.getUsername()) ? sender.getUsername() : null;
            transport.connect(sender.getHost(), sender.getPort(), username, username == null ? null : sender.getPassword());
        }

        private MimeMessage buildMessage(OutgoingMail mail) throws MessagingException, UnsupportedEncodingException
        {
            // 固定 Message-ID：默认实现会在保存时随机生成，这里用任务标识，方便与邮件服务器日志对照。
            MimeMessage message = new MimeMessage(session)
            {
                @Override
                protected void updateMessageID() throws MessagingException
                {
                    setHeader("Message-ID", mail.messageId());
                }
            };
            MimeMessageHelper helper = new MimeMessageHelper(message, false, StandardCharsets.UTF_8.name());
            helper.setFrom(new InternetAddress(fromAddress(sender), properties.getFromName(), StandardCharsets.UTF_8.name()));
            helper.setTo(new InternetAddress(mail.toAddress(), mail.toName(), StandardCharsets.UTF_8.name()));
            helper.setSubject(mail.subject());
            helper.setText(mail.bodyHtml(), true);
            message.saveChanges();
            return message;
        }

        private int lastReturnCode()
        {
            return transport == null ? -1 : transport.getLastReturnCode();
        }

        private String lastResponse()
        {
            String response = transport == null ? null : transport.getLastServerResponse();
            return MailFailureClassifier.truncate(response == null ? "" : response.trim(), 500);
        }

        @Override
        public void close()
        {
            if (transport == null)
            {
                return;
            }
            try
            {
                transport.close();
            }
            catch (MessagingException ignored)
            {
                // 关闭失败不影响已经记录的发送结果；连接会随对象回收。
            }
            transport = null;
        }
    }
}
