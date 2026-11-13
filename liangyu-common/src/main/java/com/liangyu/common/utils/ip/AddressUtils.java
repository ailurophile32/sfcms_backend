package com.liangyu.common.utils.ip;

import com.liangyu.common.utils.StringUtils;

/**
 * IP 归属地识别类；为避免内网环境外呼第三方服务引发 SSRF 及延迟，仅本地识别内网 IP。
 * 
 * @author liangyu
 */
public class AddressUtils
{
    // 未知地址
    public static final String UNKNOWN = "XX XX";

    public static String getRealAddressByIP(String ip)
    {
        if (StringUtils.isBlank(ip) || "unknown".equalsIgnoreCase(ip))
        {
            return UNKNOWN;
        }
        // 内网不查询
        if (IpUtils.internalIp(ip))
        {
            return "内网IP";
        }
        return UNKNOWN;
    }
}
