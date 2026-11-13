package com.liangyu.common.utils.security;

import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.Map;
import javax.crypto.Mac;
import javax.crypto.SecretKey;
import javax.crypto.spec.SecretKeySpec;

/** 业务完整性专用密钥环；版本化标签可跨实例验证，计划键使用固定密钥版本。 */
public final class IntegrityKeyRing
{
    private static final String PREFIX = "h1.";
    private final String activeId;
    private final String planId;
    private final Map<String, SecretKey> keys;

    /** 配置格式为分号分隔的 key-id=Base64；每个密钥必须是独立的32字节随机值。 */
    public IntegrityKeyRing(String activeId, String planId, String encodedKeys)
    {
        try
        {
            if (!validId(activeId) || !validId(planId) || encodedKeys == null || encodedKeys.isBlank())
                throw new IllegalArgumentException();
            Map<String, SecretKey> parsed = new LinkedHashMap<>();
            for (String entry : encodedKeys.split(";", -1))
            {
                int separator = entry.indexOf('=');
                if (separator < 1) throw new IllegalArgumentException();
                String id = entry.substring(0, separator).trim();
                byte[] secret = Base64.getDecoder().decode(entry.substring(separator + 1).trim());
                if (!validId(id) || secret.length != 32
                        || parsed.putIfAbsent(id, new SecretKeySpec(secret, "HmacSHA256")) != null)
                    throw new IllegalArgumentException();
            }
            if (!parsed.containsKey(activeId) || !parsed.containsKey(planId)) throw new IllegalArgumentException();
            this.activeId = activeId;
            this.planId = planId;
            this.keys = Map.copyOf(parsed);
        }
        catch (IllegalArgumentException e)
        {
            throw new IllegalArgumentException("业务完整性密钥配置缺失或格式无效");
        }
    }

    public String sign(String purpose, String... values) { return signWith(activeId, purpose, values); }

    /** 计划唯一键不能跟随普通签名密钥轮换，避免数据库并发兜底键发生变化。 */
    public String planKey(String purpose, String... values) { return signWith(planId, purpose, values); }

    public boolean verify(String token, String purpose, String... values)
    {
        if (token == null || token.length() > 63 || !token.startsWith(PREFIX)) return false;
        String[] parts = token.split("\\.", -1);
        if (parts.length != 3 || !validId(parts[1]) || !keys.containsKey(parts[1])
                || !parts[2].matches("[A-Za-z0-9_-]{43}")) return false;
        return MessageDigest.isEqual(token.getBytes(StandardCharsets.US_ASCII),
                signWith(parts[1], purpose, values).getBytes(StandardCharsets.US_ASCII));
    }

    private String signWith(String id, String purpose, String[] values)
    {
        if (purpose == null || purpose.isBlank()) throw new IllegalArgumentException("完整性校验用途不能为空");
        try
        {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(keys.get(id));
            part(mac, PREFIX);
            part(mac, id);
            part(mac, purpose);
            mac.update(ByteBuffer.allocate(4).putInt(values.length).array());
            for (String value : values) part(mac, value);
            return PREFIX + id + "." + Base64.getUrlEncoder().withoutPadding().encodeToString(mac.doFinal());
        }
        catch (GeneralSecurityException e) { throw new IllegalStateException("业务完整性鉴别算法不可用", e); }
    }

    private static void part(Mac mac, String value)
    {
        if (value == null)
        {
            mac.update(ByteBuffer.allocate(4).putInt(-1).array());
            return;
        }
        byte[] bytes = value.getBytes(StandardCharsets.UTF_8);
        mac.update(ByteBuffer.allocate(4).putInt(bytes.length).array());
        mac.update(bytes);
    }

    private static boolean validId(String id) { return id != null && id.matches("[A-Za-z0-9_-]{1,16}"); }
}
