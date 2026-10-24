package com.liangyu.system.service.impl;

import jakarta.mail.Address;
import jakarta.mail.Message;
import jakarta.mail.MessagingException;
import jakarta.mail.Session;
import jakarta.mail.URLName;
import java.io.OutputStream;
import org.eclipse.angus.mail.smtp.SMTPTransport;

/**
 * 记录“服务器是否已接受 DATA、正文开始传输”的 SMTP 传输。
 *
 * Angus 在连接中断时会把最后返回码重置为 -1，事后无法区分中断发生在正文之前还是之后，
 * 所以在 data()/bdat() 成功返回时自行打标记：之后再出 I/O 异常，邮件可能已被接受，按结果未知处理。
 * 由 SmtpMailClient 通过显式 Provider 创建，需保留 (Session, URLName) 公有构造器。
 */
public class TrackingSmtpTransport extends SMTPTransport
{
    private volatile boolean dataStarted;

    public TrackingSmtpTransport(Session session, URLName urlname)
    {
        super(session, urlname, isSsl(urlname) ? "smtps" : "smtp", isSsl(urlname));
    }

    /** 本次 sendMessage 中服务器是否已接受正文传输。 */
    public boolean isDataStarted()
    {
        return dataStarted;
    }

    @Override
    public synchronized void sendMessage(Message message, Address[] addresses) throws MessagingException
    {
        dataStarted = false;
        super.sendMessage(message, addresses);
    }

    @Override
    protected OutputStream data() throws MessagingException
    {
        OutputStream out = super.data();
        dataStarted = true;
        return out;
    }

    @Override
    protected OutputStream bdat() throws MessagingException
    {
        OutputStream out = super.bdat();
        dataStarted = true;
        return out;
    }

    private static boolean isSsl(URLName urlname)
    {
        return urlname != null && "smtps".equalsIgnoreCase(urlname.getProtocol());
    }
}
