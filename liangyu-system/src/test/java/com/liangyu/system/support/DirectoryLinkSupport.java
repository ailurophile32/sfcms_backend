package com.liangyu.system.support;

import static org.junit.jupiter.api.Assertions.assertEquals;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.concurrent.TimeUnit;

/** Windows 实测 junction，其他平台实测 symbolic link；关闭时仅删除链接节点。 */
public final class DirectoryLinkSupport implements AutoCloseable
{
    private final Path link;

    private DirectoryLinkSupport(Path link) { this.link = link; }

    public static DirectoryLinkSupport create(Path link, Path target) throws Exception
    {
        Files.createDirectories(link.getParent());
        if (System.getProperty("os.name").startsWith("Windows"))
        {
            Process process = new ProcessBuilder("cmd.exe", "/c", "mklink", "/J", link.toString(), target.toString())
                    .redirectErrorStream(true).start();
            if (!process.waitFor(10, TimeUnit.SECONDS))
            {
                process.destroyForcibly();
                throw new AssertionError("创建测试 junction 超时");
            }
            assertEquals(0, process.exitValue(), new String(process.getInputStream().readAllBytes()));
        }
        else Files.createSymbolicLink(link, target);
        return new DirectoryLinkSupport(link);
    }

    @Override public void close() throws Exception { Files.deleteIfExists(link); }
}
