package com.liangyu.system.utils;

import java.security.SecureRandom;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.locks.ReentrantLock;
import org.junit.jupiter.api.extension.AfterAllCallback;
import org.junit.jupiter.api.extension.BeforeAllCallback;
import org.junit.jupiter.api.extension.ExtensionContext;

/** 只在测试JVM配置随机密钥；测试结束恢复原属性，不读取或提交部署秘密。 */
public final class IntegrityTestSupport implements BeforeAllCallback, AfterAllCallback
{
    private static final ReentrantLock LOCK = new ReentrantLock();
    private final Map<String, String> previous = new LinkedHashMap<>();

    @Override public void beforeAll(ExtensionContext context)
    {
        LOCK.lock();
        byte[] key = new byte[32];
        new SecureRandom().nextBytes(key);
        put("security.integrity.active-key-id", "test");
        put("security.integrity.plan-key-id", "test");
        put("security.integrity.key-ring", "test=" + Base64.getEncoder().encodeToString(key));
    }

    private void put(String key, String value)
    {
        previous.put(key, System.getProperty(key));
        System.setProperty(key, value);
    }

    @Override public void afterAll(ExtensionContext context)
    {
        try
        {
            previous.forEach((key, value) -> { if (value == null) System.clearProperty(key); else System.setProperty(key, value); });
        }
        finally { LOCK.unlock(); }
    }
}
