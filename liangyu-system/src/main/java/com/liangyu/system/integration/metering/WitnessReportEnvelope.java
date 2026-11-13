package com.liangyu.system.integration.metering;

import java.io.ByteArrayOutputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.SecureRandom;
import java.util.Arrays;
import java.util.Base64;
import java.util.HexFormat;
import javax.crypto.Cipher;
import javax.crypto.SecretKey;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;

/** 计量报告传输 v1；与计量端同版本实现及协议测试保持一致，不用于历史文件摘要。 */
public final class WitnessReportEnvelope
{
    public static final String VERSION = "aes-256-gcm-v1";
    public static final String VERSION_HEADER = "X-Witness-Crypto";
    public static final String NONCE_HEADER = "X-Witness-Nonce";
    public static final int OVERHEAD = 32;
    private static final byte[] MAGIC = { 'W', 'R', 'G', '1' };
    private static final SecureRandom RANDOM = new SecureRandom();

    private WitnessReportEnvelope() {}

    /** 部署独立提供32字节随机密钥的Base64编码，不复用登录令牌或接口认证值。 */
    public static SecretKey key(String encoded)
    {
        try
        {
            byte[] bytes = Base64.getDecoder().decode(encoded == null ? "" : encoded.trim());
            if (bytes.length != 32) throw new IllegalArgumentException();
            return new SecretKeySpec(bytes, "AES");
        }
        catch (IllegalArgumentException e)
        {
            throw new IllegalArgumentException("报告传输密钥必须为32字节随机值的Base64编码");
        }
    }

    /** 每个请求独立关联响应；与GCM内部随机IV用途不同，不能相互替代。 */
    public static String nonce()
    {
        byte[] bytes = new byte[16];
        RANDOM.nextBytes(bytes);
        return HexFormat.of().formatHex(bytes);
    }

    public static boolean validNonce(String nonce)
    {
        return nonce != null && nonce.matches("[a-f0-9]{32}");
    }

    /** 帧为版本标记、12字节随机IV、密文及128位认证标签；AAD绑定操作和完整参数。 */
    public static byte[] encrypt(SecretKey key, String operation, String nonce, byte[] plaintext,
            String... parameters) throws GeneralSecurityException
    {
        byte[] packet = new byte[Math.addExact(plaintext.length, OVERHEAD)];
        byte[] iv = new byte[12];
        RANDOM.nextBytes(iv);
        System.arraycopy(MAGIC, 0, packet, 0, MAGIC.length);
        System.arraycopy(iv, 0, packet, MAGIC.length, iv.length);
        Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
        cipher.init(Cipher.ENCRYPT_MODE, key, new GCMParameterSpec(128, iv));
        cipher.updateAAD(aad(operation, nonce, parameters));
        cipher.doFinal(plaintext, 0, plaintext.length, packet, 16);
        return packet;
    }

    /** 先限制长度，再校验认证标签；任何失败均不返回未经认证的部分明文。 */
    public static byte[] decrypt(SecretKey key, String operation, String nonce, byte[] packet,
            int maxPlaintextBytes, String... parameters) throws GeneralSecurityException
    {
        if (maxPlaintextBytes < 0 || packet == null || packet.length < OVERHEAD
                || (long) packet.length > (long) maxPlaintextBytes + OVERHEAD
                || !Arrays.equals(MAGIC, Arrays.copyOf(packet, MAGIC.length)))
            throw new GeneralSecurityException("报告加密帧无效或超过允许大小");
        Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
        cipher.init(Cipher.DECRYPT_MODE, key,
                new GCMParameterSpec(128, Arrays.copyOfRange(packet, 4, 16)));
        cipher.updateAAD(aad(operation, nonce, parameters));
        return cipher.doFinal(packet, 16, packet.length - 16);
    }

    private static byte[] aad(String operation, String nonce, String[] parameters)
    {
        if (!("latest".equals(operation) || "file".equals(operation)) || !validNonce(nonce))
            throw new IllegalArgumentException("报告加密请求上下文无效");
        try
        {
            var bytes = new ByteArrayOutputStream();
            var output = new DataOutputStream(bytes);
            field(output, VERSION);
            field(output, operation);
            field(output, nonce);
            output.writeInt(parameters.length);
            for (String parameter : parameters) field(output, parameter);
            return bytes.toByteArray();
        }
        catch (IOException e) { throw new IllegalStateException("报告加密上下文生成失败", e); }
    }

    private static void field(DataOutputStream output, String value) throws IOException
    {
        byte[] bytes = value.getBytes(StandardCharsets.UTF_8);
        output.writeInt(bytes.length);
        output.write(bytes);
    }
}
