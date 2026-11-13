package com.liangyu.common.utils.http;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.PrintWriter;
import java.io.StringReader;
import java.net.ConnectException;
import java.net.HttpURLConnection;
import java.net.SocketTimeoutException;
import java.net.URL;
import java.net.URLConnection;
import java.nio.charset.StandardCharsets;
import java.nio.charset.Charset;
import javax.net.ssl.HttpsURLConnection;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import com.liangyu.common.constant.Constants;
import com.liangyu.common.utils.StringUtils;
import com.liangyu.common.utils.LogSanitizer;
import org.springframework.http.MediaType;

/**
 * 通用http发送方法
 * 
 * @author liangyu
 */
@org.springframework.stereotype.Component
public class HttpUtils
{
    private static volatile String allowedOrigins = "https://whois.pconline.com.cn";

    @org.springframework.beans.factory.annotation.Value("${http.allowed-origins:https://whois.pconline.com.cn}")
    public void configureAllowedOrigins(String value)
    {
        allowedOrigins = value;
    }

    public static String getAllowedOrigins()
    {
        return allowedOrigins;
    }

    private static final Logger log = LoggerFactory.getLogger(HttpUtils.class);
    private static final int CONNECT_TIMEOUT_MS = 5000;
    private static final int READ_TIMEOUT_MS = 10000;
    private static final int MAX_RESPONSE_BYTES = 1024 * 1024;

    /**
     * 向指定 URL 发送GET方法的请求
     *
     * @param url 发送请求的 URL
     * @return 所代表远程资源的响应结果
     */
    public static String sendGet(String url)
    {
        return sendGet(url, StringUtils.EMPTY);
    }

    /**
     * 向指定 URL 发送GET方法的请求
     *
     * @param url 发送请求的 URL
     * @param param 请求参数，请求参数应该是 name1=value1&name2=value2 的形式。
     * @return 所代表远程资源的响应结果
     */
    public static String sendGet(String url, String param)
    {
        return sendGet(url, param, Constants.UTF8);
    }

    /**
     * 向指定 URL 发送GET方法的请求
     *
     * @param url 发送请求的 URL
     * @param param 请求参数，请求参数应该是 name1=value1&name2=value2 的形式。
     * @param contentType 编码类型
     * @return 所代表远程资源的响应结果
     */
    public static String sendGet(String url, String param, String contentType)
    {
        String result = "";
        HttpURLConnection connection = null;
        try
        {
            String urlNameString = StringUtils.isNotBlank(param) ? url + "?" + param : url;
            log.info("sendGet - {}", LogSanitizer.endpoint(url));
            URL realUrl = HttpEndpointPolicy.requireAllowed(urlNameString, allowedOrigins).toURL();
            connection = (HttpURLConnection) realUrl.openConnection();
            configureTimeouts(connection);
            connection.setRequestProperty("accept", "*/*");
            connection.setRequestProperty("connection", "Keep-Alive");
            connection.setRequestProperty("user-agent", "Mozilla/5.0 (Windows NT 10.0; Win64; x64)");
            connection.connect();
            result = readResponse(connection, Charset.forName(contentType), false);
            log.debug("sendGet response length={}", result.length());
        }
        catch (ConnectException e)
        {
            logFailure("sendGet", url, e);
        }
        catch (SocketTimeoutException e)
        {
            logFailure("sendGet", url, e);
        }
        catch (IOException e)
        {
            logFailure("sendGet", url, e);
        }
        catch (Exception e)
        {
            logFailure("sendGet", url, e);
        }
        finally
        {
            if (connection != null) connection.disconnect();
        }
        return result;
    }

    /**
     * 向指定 URL 发送POST方法的请求
     *
     * @param url 发送请求的 URL
     * @param param 请求参数，请求参数应该是 name1=value1&name2=value2 的形式。
     * @return 所代表远程资源的响应结果
     */
    public static String sendPost(String url, String param)
    {
        return sendPost(url, param, MediaType.APPLICATION_FORM_URLENCODED_VALUE);
    }

    /**
     * 向指定 URL 发送POST方法的请求
     * 
     * @param url 发送请求的 URL
     * @param param 请求参数
     * @param contentType 内容类型
     * @return 所代表远程资源的响应结果
     */
    public static String sendPost(String url, String param, String contentType)
    {
        HttpURLConnection conn = null;
        String result = "";
        try
        {
            log.info("sendPost - {}", LogSanitizer.endpoint(url));
            URL realUrl = HttpEndpointPolicy.requireAllowed(url, allowedOrigins).toURL();
            conn = (HttpURLConnection) realUrl.openConnection();
            configureTimeouts(conn);
            conn.setRequestProperty("accept", "*/*");
            conn.setRequestProperty("connection", "Keep-Alive");
            conn.setRequestProperty("user-agent", "Mozilla/5.0 (Windows NT 10.0; Win64; x64)");
            conn.setRequestProperty("Accept-Charset", "utf-8");
            conn.setRequestProperty("Content-Type", contentType);
            conn.setDoOutput(true);
            conn.setDoInput(true);
            try (PrintWriter out = new PrintWriter(conn.getOutputStream(), false, StandardCharsets.UTF_8))
            {
                out.print(param);
                out.flush();
                if (out.checkError()) throw new IOException("HTTP request write failed");
            }
            result = readResponse(conn, StandardCharsets.UTF_8, false);
            log.debug("sendPost response length={}", result.length());
        }
        catch (ConnectException e)
        {
            logFailure("sendPost", url, e);
        }
        catch (SocketTimeoutException e)
        {
            logFailure("sendPost", url, e);
        }
        catch (IOException e)
        {
            logFailure("sendPost", url, e);
        }
        catch (Exception e)
        {
            logFailure("sendPost", url, e);
        }
        finally
        {
            if (conn != null) conn.disconnect();
        }
        return result;
    }

    public static String sendSSLPost(String url, String param)
    {
        return sendSSLPost(url, param, MediaType.APPLICATION_FORM_URLENCODED_VALUE);
    }

    public static String sendSSLPost(String url, String param, String contentType)
    {
        String result = "";
        String urlNameString = url + "?" + param;
        HttpsURLConnection conn = null;
        try
        {
            log.info("sendSSLPost - {}", LogSanitizer.endpoint(url));
            URL console = HttpEndpointPolicy.requireAllowed(urlNameString, allowedOrigins).toURL();
            conn = (HttpsURLConnection) console.openConnection();
            configureTimeouts(conn);
            conn.setRequestProperty("accept", "*/*");
            conn.setRequestProperty("connection", "Keep-Alive");
            conn.setRequestProperty("user-agent", "Mozilla/5.0 (Windows NT 10.0; Win64; x64)");
            conn.setRequestProperty("Accept-Charset", "utf-8");
            conn.setRequestProperty("Content-Type", contentType);
            conn.setDoOutput(true);
            conn.setDoInput(true);

            conn.connect();
            result = readResponse(conn, Charset.defaultCharset(), true);
            log.debug("sendSSLPost response length={}", result.length());
        }
        catch (ConnectException e)
        {
            logFailure("sendSSLPost", url, e);
        }
        catch (SocketTimeoutException e)
        {
            logFailure("sendSSLPost", url, e);
        }
        catch (IOException e)
        {
            logFailure("sendSSLPost", url, e);
        }
        catch (Exception e)
        {
            logFailure("sendSSLPost", url, e);
        }
        finally { if (conn != null) conn.disconnect(); }
        return result;
    }

    private static void logFailure(String operation, String url, Exception exception)
    {
        // 网络异常消息本身也可能包含完整 URL，因此不将异常文本或参数写入日志。
        log.error("HTTP {} failed, endpoint={}, errorType={}", operation,
                LogSanitizer.endpoint(url), exception.getClass().getSimpleName());
    }

    private static void configureTimeouts(URLConnection connection)
    {
        if (connection instanceof HttpURLConnection http) http.setInstanceFollowRedirects(false);
        connection.setConnectTimeout(CONNECT_TIMEOUT_MS);
        connection.setReadTimeout(READ_TIMEOUT_MS);
    }

    private static String readResponse(URLConnection connection, Charset charset, boolean legacySsl) throws IOException
    {
        if (connection instanceof HttpURLConnection http && http.getResponseCode() / 100 == 3)
            throw new IOException("HTTP redirect rejected");
        if (connection.getContentLengthLong() > MAX_RESPONSE_BYTES) throw new IOException("HTTP response too large");
        byte[] bytes;
        try (InputStream input = connection.getInputStream())
        {
            bytes = input.readNBytes(MAX_RESPONSE_BYTES + 1);
        }
        if (bytes.length > MAX_RESPONSE_BYTES) throw new IOException("HTTP response too large");
        StringBuilder result = new StringBuilder();
        try (BufferedReader reader = new BufferedReader(new StringReader(new String(bytes, charset))))
        {
            String line;
            while ((line = reader.readLine()) != null)
            {
                // 保留旧 SSL 方法的逐行转换语义，本批只收紧传输边界。
                if (!legacySsl) result.append(line);
                else if (!line.trim().isEmpty())
                    result.append(new String(line.getBytes(StandardCharsets.ISO_8859_1), StandardCharsets.UTF_8));
            }
        }
        return result.toString();
    }
}
