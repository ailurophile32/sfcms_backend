package com.liangyu.system.utils;

import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.util.HexFormat;
import javax.crypto.KeyGenerator;
import javax.crypto.Mac;
import javax.crypto.SecretKey;

/**
 * 供短期导入确认及单次同步比较使用的 HMAC；每个缓存或同步请求持有独立随机密钥。
 * 密钥与临时状态同生命周期，不能用于持久化指纹或跨实例验证，也不复用登录密钥。
 */
public final class ImportConfirmationMac
{
    private static final String ALGORITHM = "HmacSHA256";
    private final SecretKey key;

    public ImportConfirmationMac()
    {
        try
        {
            KeyGenerator generator = KeyGenerator.getInstance(ALGORITHM);
            generator.init(256);
            key = generator.generateKey();
        }
        catch (GeneralSecurityException e)
        {
            throw new IllegalStateException("导入确认鉴别算法不可用", e);
        }
    }

    /** 用用途标识及完整数据段生成鉴别值；每次调用独立创建 Mac，支持并发预检。 */
    public String sign(String purpose, byte[]... parts)
    {
        try
        {
            Mac mac = Mac.getInstance(ALGORITHM);
            mac.init(key);
            updatePart(mac, purpose.getBytes(StandardCharsets.UTF_8));
            for (byte[] part : parts) updatePart(mac, part);
            return HexFormat.of().formatHex(mac.doFinal());
        }
        catch (GeneralSecurityException e)
        {
            throw new IllegalStateException("导入确认鉴别失败", e);
        }
    }

    /** 比较服务端保存和重新计算的鉴别值；缺失值始终拒绝。 */
    public static boolean matches(String expected, String actual)
    {
        return expected != null && actual != null && expected.length() == 64 && actual.length() == 64
                && MessageDigest.isEqual(
                expected.getBytes(StandardCharsets.UTF_8), actual.getBytes(StandardCharsets.UTF_8));
    }

    private static void updatePart(Mac mac, byte[] part)
    {
        // 长度前缀避免不同文件参数分段拼接成相同的鉴别输入。
        mac.update(ByteBuffer.allocate(Integer.BYTES).putInt(part.length).array());
        mac.update(part);
    }
}
