package com.liangyu.common.utils.file;

import static org.junit.jupiter.api.Assertions.*;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.mock.web.MockMultipartFile;
import com.liangyu.common.config.LiangYuConfig;
import com.liangyu.common.exception.ServiceException;

class SafeFilePathsTest
{
    @TempDir Path directory;
    private Path profile;
    private String oldProfile;

    @BeforeEach void setUp() throws Exception
    {
        profile = Files.createDirectory(directory.resolve("profile"));
        oldProfile = LiangYuConfig.getProfile();
        new LiangYuConfig().setProfile(profile.toString());
    }

    @AfterEach void tearDown() { new LiangYuConfig().setProfile(oldProfile); }

    @ParameterizedTest
    @ValueSource(strings = { "../outside.txt", "..\\outside.txt", "upload/../../outside.txt", "/outside.txt",
            "C:/outside.txt", "\\\\server\\share\\a.txt", "upload/a.txt:stream", "upload./a.txt", "upload /a.txt",
            "upload/CON.txt", "upload/NUL", "upload/COM1.txt", "upload//a.txt", "upload/a\r\n.txt" })
    void rejectsTraversalAndWindowsAliases(String name)
    {
        assertThrows(ServiceException.class, () -> SafeFilePaths.writableFile(profile, name));
    }

    @Test void unicodeUploadsAndAvatarCleanupStayCompatible() throws Exception
    {
        var file = new MockMultipartFile("file", "中文 报告（终版）.txt", "text/plain", "正常内容".getBytes(java.nio.charset.StandardCharsets.UTF_8));
        var uploaded = FileUploadUtils.uploadOriginalNameOnly(LiangYuConfig.getUploadPath(), file,
                MimeTypeUtils.DEFAULT_ALLOWED_EXTENSION, false);
        assertEquals("正常内容", Files.readString(SafeFilePaths.publicResource(uploaded.getFileName())));
        Path avatar = SafeFilePaths.writableFile(profile, "avatar/old.png");
        Files.writeString(avatar, "old");
        assertTrue(SafeFilePaths.deleteAvatar("/profile/avatar/old.png"));
        assertFalse(Files.exists(avatar));
        assertThrows(ServiceException.class, () -> SafeFilePaths.deleteAvatar(uploaded.getFileName()));
        assertTrue(Files.exists(SafeFilePaths.publicResource(uploaded.getFileName())));
        assertThrows(ServiceException.class, () -> FileUploadUtils.getAbsoluteFile(directory.toString(), "outside.txt"));
    }

    @Test void privateDirectoriesAreDeniedRegardlessOfCaseOrSeparator() throws Exception
    {
        for (String resource : List.of("/profile/electronicSignature/a.png", "/profile/ELECTRONICSIGNATURE/a.png",
                "/profile/download/a.txt", "/profile/Download/a.txt", "/profile/download\\a.txt",
                "/profile/export-templates/a.docx", "/profile/EXPORT-TEMPLATES/a.docx"))
            assertThrows(ServiceException.class, () -> SafeFilePaths.publicResource(resource));
    }

    @Test void directoryLinksCannotEscapeForReadWriteOrDelete() throws Exception
    {
        for (Path target : List.of(Files.createDirectory(directory.resolve("outside")),
                Files.createDirectory(profile.resolve("upload"))))
        {
            Path victim = Files.writeString(target.resolve("victim.txt"), "must remain");
            Path link = profile.resolve("avatar");
            createDirectoryLink(link, target);
            try
            {
                assertThrows(ServiceException.class, () -> SafeFilePaths.publicResource("/profile/avatar/victim.txt"));
                assertThrows(ServiceException.class, () -> FileUploadUtils.getAbsoluteFile(link.toString(), "new.txt"));
                assertThrows(ServiceException.class, () -> SafeFilePaths.deleteAvatar("/profile/avatar/victim.txt"));
                assertEquals("must remain", Files.readString(victim));
                assertFalse(Files.exists(target.resolve("new.txt")));
            }
            finally { Files.deleteIfExists(link); }
            Path downloadLink = profile.resolve("download");
            createDirectoryLink(downloadLink, target);
            try
            {
                assertThrows(ServiceException.class, () -> SafeFilePaths.writableFile(profile, "download/private.xlsx"));
                assertFalse(Files.exists(target.resolve("private.xlsx")));
            }
            finally { Files.deleteIfExists(downloadLink); }
        }
    }

    private static void createDirectoryLink(Path link, Path target) throws Exception
    {
        if (System.getProperty("os.name").startsWith("Windows"))
        {
            // junction 与 symbolic link 在 Windows 的 Java 文件属性中不同，必须覆盖真实 junction。
            Process process = new ProcessBuilder("cmd.exe", "/c", "mklink", "/J", link.toString(), target.toString())
                    .redirectErrorStream(true).start();
            String result = new String(process.getInputStream().readAllBytes());
            assertEquals(0, process.waitFor(), result);
        }
        else Files.createSymbolicLink(link, target);
    }
}
