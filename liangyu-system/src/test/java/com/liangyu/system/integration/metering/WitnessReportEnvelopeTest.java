package com.liangyu.system.integration.metering;

import static org.junit.jupiter.api.Assertions.*;
import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.util.Arrays;
import java.util.Base64;
import javax.crypto.SecretKey;
import org.junit.jupiter.api.Test;

/** 验证报告传输认证边界；测试密钥仅在内存随机生成，不使用部署秘密。 */
class WitnessReportEnvelopeTest
{
    @Test void roundTripBindsUnicodeQueryAndUsesFreshIv() throws Exception
    {
        SecretKey key = key();
        String nonce = WitnessReportEnvelope.nonce();
        byte[] plain = "报告元数据".getBytes(StandardCharsets.UTF_8);
        byte[] packet = WitnessReportEnvelope.encrypt(key, "latest", nonce, plain, "量具甲");
        assertArrayEquals(plain, WitnessReportEnvelope.decrypt(key, "latest", nonce, packet, plain.length, "量具甲"));
        assertFalse(Arrays.equals(packet, WitnessReportEnvelope.encrypt(key, "latest", nonce, plain, "量具甲")));
        assertEquals(plain.length + WitnessReportEnvelope.OVERHEAD, packet.length);
    }

    @Test void modifiedHeaderIvCiphertextAndTagAreRejected() throws Exception
    {
        SecretKey key = key();
        String nonce = WitnessReportEnvelope.nonce();
        byte[] packet = WitnessReportEnvelope.encrypt(key, "file", nonce, new byte[40], "1", "2", "digest");
        for (int offset : new int[] { 0, 4, 16, packet.length - 1 })
        {
            byte[] changed = packet.clone();
            changed[offset] ^= 1;
            assertThrows(Exception.class, () -> WitnessReportEnvelope.decrypt(key, "file", nonce, changed, 40, "1", "2", "digest"));
        }
    }

    @Test void otherKeyRequestOperationOrReportCannotReuseResponse() throws Exception
    {
        SecretKey key = key();
        String nonce = WitnessReportEnvelope.nonce();
        byte[] packet = WitnessReportEnvelope.encrypt(key, "file", nonce, new byte[5], "1", "2", "digest");
        assertThrows(Exception.class, () -> WitnessReportEnvelope.decrypt(key(), "file", nonce, packet, 5, "1", "2", "digest"));
        assertThrows(Exception.class, () -> WitnessReportEnvelope.decrypt(key, "file", WitnessReportEnvelope.nonce(), packet, 5, "1", "2", "digest"));
        assertThrows(Exception.class, () -> WitnessReportEnvelope.decrypt(key, "latest", nonce, packet, 5, "1", "2", "digest"));
        assertThrows(Exception.class, () -> WitnessReportEnvelope.decrypt(key, "file", nonce, packet, 5, "1", "3", "digest"));
        assertThrows(Exception.class, () -> WitnessReportEnvelope.decrypt(key, "file", nonce, packet, 5, "12", "digest"));
    }

    @Test void truncatedOversizedOrPlaintextFramesAreRejected() throws Exception
    {
        SecretKey key = key();
        String nonce = WitnessReportEnvelope.nonce();
        byte[] packet = WitnessReportEnvelope.encrypt(key, "latest", nonce, new byte[8], "量具");
        assertThrows(Exception.class, () -> WitnessReportEnvelope.decrypt(key, "latest", nonce, packet, 7, "量具"));
        assertThrows(Exception.class, () -> WitnessReportEnvelope.decrypt(key, "latest", nonce, Arrays.copyOf(packet, 31), 8, "量具"));
        assertThrows(Exception.class, () -> WitnessReportEnvelope.decrypt(key, "latest", nonce, "%PDF-plain".getBytes(StandardCharsets.UTF_8), 20, "量具"));
    }

    @Test void absentInvalidOrWrongLengthKeysAndNoncesAreRejected()
    {
        assertThrows(IllegalArgumentException.class, () -> WitnessReportEnvelope.key(null));
        assertThrows(IllegalArgumentException.class, () -> WitnessReportEnvelope.key("invalid"));
        assertThrows(IllegalArgumentException.class, () -> WitnessReportEnvelope.key(Base64.getEncoder().encodeToString(new byte[16])));
        assertFalse(WitnessReportEnvelope.validNonce(null));
        assertFalse(WitnessReportEnvelope.validNonce(""));
        assertTrue(WitnessReportEnvelope.validNonce(WitnessReportEnvelope.nonce()));
    }

    private static SecretKey key()
    {
        byte[] bytes = new byte[32];
        new SecureRandom().nextBytes(bytes);
        return WitnessReportEnvelope.key(Base64.getEncoder().encodeToString(bytes));
    }
}
