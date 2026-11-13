package com.liangyu.common.utils;

import java.net.URI;

/** 外部输入进入日志前去除控制字符；HTTP 日志仅记录目标源，不记录凭据、查询或响应内容。 */
public final class LogSanitizer
{
    private LogSanitizer() { }

    public static String singleLine(String value)
    {
        if (value == null) return "";
        StringBuilder safe = new StringBuilder();
        value.codePoints().limit(256).forEach(c -> safe.appendCodePoint(
                Character.isISOControl(c) || c == 0x2028 || c == 0x2029 ? '_' : c));
        return safe.toString();
    }

    public static String endpoint(String url)
    {
        try
        {
            URI uri = URI.create(url);
            if (uri.getHost() == null || !("http".equalsIgnoreCase(uri.getScheme())
                    || "https".equalsIgnoreCase(uri.getScheme()))) return "<invalid URL>";
            return singleLine(new URI(uri.getScheme(), null, uri.getHost(), uri.getPort(), null, null, null).toASCIIString());
        }
        catch (Exception ignored)
        {
            return "<invalid URL>";
        }
    }
}
