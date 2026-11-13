package com.liangyu.system.utils;

import static org.junit.jupiter.api.Assertions.*;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.Executors;
import org.junit.jupiter.api.Test;

class ImportConfirmationMacTest
{
    @Test void sameCacheCanRecomputeTheSameConfirmation()
    {
        var mac = new ImportConfirmationMac();
        String expected = mac.sign("file", bytes("原文件"));
        assertEquals(64, expected.length());
        assertTrue(ImportConfirmationMac.matches(expected, mac.sign("file", bytes("原文件"))));
        assertFalse(ImportConfirmationMac.matches(expected, mac.sign("file", bytes("更换文件"))));
    }

    @Test void separateCachesCannotShareAuthenticationValues()
    {
        String first = new ImportConfirmationMac().sign("file", bytes("相同文件"));
        String second = new ImportConfirmationMac().sign("file", bytes("相同文件"));
        assertFalse(ImportConfirmationMac.matches(first, second));
    }

    @Test void purposeAndPartBoundariesCannotBeConfused()
    {
        var mac = new ImportConfirmationMac();
        String expected = mac.sign("file", bytes("ab"), bytes("c"));
        assertNotEquals(expected, mac.sign("state", bytes("ab"), bytes("c")));
        assertNotEquals(expected, mac.sign("file", bytes("a"), bytes("bc")));
        assertNotEquals(expected, mac.sign("file", bytes("abc")));
    }

    @Test void missingOrAlteredAuthenticationValuesAreRejected()
    {
        var mac = new ImportConfirmationMac();
        String value = mac.sign("file", bytes("内容"));
        String changed = (value.charAt(0) == '0' ? "1" : "0") + value.substring(1);
        assertFalse(ImportConfirmationMac.matches(value, changed));
        assertFalse(ImportConfirmationMac.matches(value, value.substring(1)));
        assertFalse(ImportConfirmationMac.matches(null, value));
        assertFalse(ImportConfirmationMac.matches(value, null));
        assertFalse(ImportConfirmationMac.matches("", ""));
    }

    @Test void concurrentPrechecksDoNotShareMutableMacState() throws Exception
    {
        var mac = new ImportConfirmationMac();
        String expected = mac.sign("file", bytes("参数"), bytes("文件"));
        List<Callable<String>> calls = new ArrayList<>();
        for (int i = 0; i < 32; i++) calls.add(() -> mac.sign("file", bytes("参数"), bytes("文件")));
        try (var executor = Executors.newFixedThreadPool(4))
        {
            for (var result : executor.invokeAll(calls)) assertEquals(expected, result.get());
        }
    }

    private static byte[] bytes(String value) { return value.getBytes(StandardCharsets.UTF_8); }
}
