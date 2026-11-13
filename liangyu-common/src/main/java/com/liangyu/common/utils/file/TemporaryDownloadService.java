package com.liangyu.common.utils.file;

import java.io.IOException;
import java.io.Serializable;
import java.nio.file.Path;
import java.nio.file.Files;
import java.time.Clock;
import java.time.Duration;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicLong;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;
import com.liangyu.common.constant.HttpStatus;
import com.liangyu.common.core.redis.RedisCache;
import com.liangyu.common.exception.ServiceException;
import com.liangyu.common.utils.SecurityUtils;
import com.liangyu.common.utils.spring.SpringUtils;

/** 临时导出和导入错误副本的用户归属；现有文件名接口只作为标识，不作为授权。 */
@Component
public class TemporaryDownloadService
{
    private static final String PREFIX = "temporary_download:";
    private static final int VALID_MINUTES = 60;
    private final RedisCache cache;
    private final Clock clock;
    private final AtomicLong nextCleanup = new AtomicLong();

    @Autowired
    public TemporaryDownloadService(RedisCache cache)
    {
        this(cache, Clock.systemUTC());
    }

    TemporaryDownloadService(RedisCache cache, Clock clock)
    {
        this.cache = cache;
        this.clock = clock;
    }

    /** 完整写入后登记；纯离线生成的文件不会获得任何 HTTP 下载权限。 */
    public static void registerGeneratedFile(String fileName) throws IOException
    {
        if (!SpringUtils.isInitialized()) return;
        try
        {
            SpringUtils.getBean(TemporaryDownloadService.class).register(fileName, SecurityUtils.getUserId());
        }
        catch (IOException | RuntimeException failure)
        {
            // 在线登记失败不能留下没有领取入口的临时文件。
            try
            {
                Files.deleteIfExists(SafeFilePaths.existingFile(SafeFilePaths.profileRoot(),
                        "download/" + SafeFilePaths.fileName(fileName)));
            }
            catch (IOException | RuntimeException cleanupFailure)
            {
                failure.addSuppressed(cleanupFailure);
            }
            throw failure;
        }
    }

    public void register(String fileName, Long userId) throws IOException
    {
        if (userId == null || userId <= 0) throw denied();
        String name = SafeFilePaths.fileName(fileName);
        SafeFilePaths.existingFile(SafeFilePaths.profileRoot(), "download/" + name);
        long now = clock.millis();
        cleanExpired(now);
        cache.setCacheObject(PREFIX + name,
                new Grant(userId, now + Duration.ofMinutes(VALID_MINUTES).toMillis()), VALID_MINUTES, TimeUnit.MINUTES);
    }

    /** 先查归属再读取文件，未知标识、到期或其他用户一律拒绝。 */
    public Path requireFile(String fileName, Long userId) throws IOException
    {
        String name = SafeFilePaths.fileName(fileName);
        Object value = cache.getCacheObject(PREFIX + name);
        if (!(value instanceof Grant grant)) throw denied();
        // MyCache 忽略 TTL，因此 expiresAt 是必需的授权条件，不能仅检查缓存是否存在。
        if (grant.expiresAt() <= clock.millis())
        {
            cache.deleteObject(PREFIX + name);
            throw denied();
        }
        if (!grant.userId().equals(userId)) throw denied();
        return SafeFilePaths.existingFile(SafeFilePaths.profileRoot(), "download/" + name);
    }

    public void revoke(String fileName)
    {
        cache.deleteObject(PREFIX + SafeFilePaths.fileName(fileName));
    }

    private void cleanExpired(long now)
    {
        long next = nextCleanup.get();
        if (now < next || !nextCleanup.compareAndSet(next, now + Duration.ofMinutes(1).toMillis())) return;
        for (String key : cache.keys(PREFIX + "*"))
        {
            Object value = cache.getCacheObject(key);
            if (value instanceof Grant grant && grant.expiresAt() <= now) cache.deleteObject(key);
        }
    }

    private static ServiceException denied()
    {
        return new ServiceException("下载文件已过期或无权访问，请重新导出", HttpStatus.FORBIDDEN);
    }

    private record Grant(Long userId, long expiresAt) implements Serializable { }
}
