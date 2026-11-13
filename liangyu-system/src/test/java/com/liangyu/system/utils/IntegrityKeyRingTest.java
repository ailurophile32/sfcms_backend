package com.liangyu.system.utils;

import static org.junit.jupiter.api.Assertions.*;
import com.liangyu.common.utils.security.IntegrityKeyRing;
import java.security.SecureRandom;
import java.util.Base64;
import org.junit.jupiter.api.Test;

class IntegrityKeyRingTest
{
    @Test void tokenBindsPurposeFieldBoundariesAndNulls()
    {
        var ring = new IntegrityKeyRing("current", "current", "current=" + secret());
        String token = ring.sign("rca", "报告", null, "");
        assertTrue(ring.verify(token, "rca", "报告", null, ""));
        assertFalse(ring.verify(token, "excel", "报告", null, ""));
        assertFalse(ring.verify(token, "rca", "报告", "", null));
        assertNotEquals(ring.sign("rca", "ab", "c"), ring.sign("rca", "a", "bc"));
        assertTrue(token.length() <= 64);
    }

    @Test void tamperingUnknownKeysAndUnkeyedLegacyDigestsAreRejected()
    {
        var ring = new IntegrityKeyRing("current", "current", "current=" + secret());
        String token = ring.sign("rca", "报告");
        assertFalse(ring.verify(token.substring(0, token.length() - 2) + "xx", "rca", "报告"));
        assertFalse(ring.verify(token.replace("current", "unknown"), "rca", "报告"));
        assertFalse(ring.verify("0".repeat(64), "rca", "报告"));
        assertFalse(ring.verify(null, "rca", "报告"));
        assertFalse(ring.verify(token, "rca", "其他报告"));
    }

    @Test void rotationVerifiesOldSignaturesButPinsPlanKeys()
    {
        String keys = "first=" + secret() + ";next=" + secret();
        var first = new IntegrityKeyRing("first", "first", keys);
        var next = new IntegrityKeyRing("next", "first", keys);
        String token = first.sign("excel", "恢复指令");
        assertTrue(next.verify(token, "excel", "恢复指令"));
        assertNotEquals(first.sign("excel", "恢复指令"), next.sign("excel", "恢复指令"));
        assertEquals(first.planKey("plan", "业务键"), next.planKey("plan", "业务键"));
        assertEquals(first.planKey("plan", "业务键"), new IntegrityKeyRing("first", "first", keys).planKey("plan", "业务键"));
    }

    @Test void invalidConfigurationNeverUsesAConstantOrRandomFallback()
    {
        assertThrows(IllegalArgumentException.class, () -> new IntegrityKeyRing("", "", ""));
        assertThrows(IllegalArgumentException.class, () -> new IntegrityKeyRing("a", "a", "a=invalid"));
        assertThrows(IllegalArgumentException.class, () -> new IntegrityKeyRing("a", "b", "a=" + secret()));
        String value = secret();
        assertThrows(IllegalArgumentException.class, () -> new IntegrityKeyRing("a", "a", "a=" + value + ";a=" + value));
        assertThrows(IllegalArgumentException.class, () -> new IntegrityKeyRing("a", "a", "a=" + Base64.getEncoder().encodeToString(new byte[16])));
    }

    private static String secret()
    {
        byte[] bytes = new byte[32];
        new SecureRandom().nextBytes(bytes);
        return Base64.getEncoder().encodeToString(bytes);
    }
}
