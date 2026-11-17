package com.liangyu.common.utils.file;

import static org.junit.jupiter.api.Assertions.*;
import com.liangyu.common.config.LiangYuConfig;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.mock.web.MockMultipartFile;

class FileUploadAtomicSecurityTest
{
    @TempDir Path root;
    private String originalProfile;
    private String upload;

    @BeforeEach void setup() throws Exception
    {
        originalProfile = LiangYuConfig.getProfile();
        new LiangYuConfig().setProfile(root.toString());
        upload = root.resolve("upload").toString();
    }

    @AfterEach void restore() { new LiangYuConfig().setProfile(originalProfile); }

    @Test void concurrentOriginalNamesNeverOverwriteExistingContent() throws Exception
    {
        var names = new HashSet<String>();
        try (var executor = Executors.newVirtualThreadPerTaskExecutor())
        {
            var futures = new ArrayList<Future<String>>();
            for (int i = 0; i < 12; i++)
            {
                byte[] value = ("value-" + i).getBytes();
                futures.add(executor.submit(() -> FileUploadUtils.uploadOriginalNameWithPreview(upload,
                        new MockMultipartFile("file", "中文附件.txt", "text/plain", value), new String[]{"txt"}, false).getFileName()));
            }
            for (var future : futures) assertTrue(names.add(future.get()));
        }
        assertEquals(12, names.size());
        var contents = new HashSet<String>();
        try (var files = Files.list(Path.of(upload)))
        { for (Path file : files.toList()) contents.add(Files.readString(file)); }
        assertEquals(12, contents.size());
    }

    @Test void sameNameOnlyKeepsOriginalAndSizeLimitUsesActualStream() throws Exception
    {
        var original = new MockMultipartFile("file", "same.txt", "text/plain", "original".getBytes());
        FileUploadUtils.uploadOriginalNameOnly(upload, original, new String[]{"txt"}, false);
        assertThrows(IOException.class, () -> FileUploadUtils.uploadOriginalNameOnly(upload, original, new String[]{"txt"}, false));
        assertEquals("original", Files.readString(Path.of(upload, "same.txt")));
        byte[] tooLarge = new byte[(int) FileUploadUtils.DEFAULT_MAX_SIZE + 1];
        var lying = new MockMultipartFile("file", "large.txt", "text/plain", tooLarge)
        { @Override public long getSize() { return 1; } };
        assertThrows(IOException.class, () -> FileUploadUtils.uploadOriginalNameOnly(upload, lying, new String[]{"txt"}, false));
        assertFalse(Files.exists(Path.of(upload, "large.txt")));
    }

    @Test void previewsPreserveOriginalAndFailedPreviewLeavesNoOrphan() throws Exception
    {
        byte[] original;
        try (var pdf = new PDDocument(); var bytes = new ByteArrayOutputStream())
        { pdf.addPage(new PDPage()); pdf.save(bytes); original = bytes.toByteArray(); }
        var result = FileUploadUtils.uploadOriginalNameWithPreview(upload,
                new MockMultipartFile("file", "原件.pdf", "application/pdf", original), new String[]{"pdf"}, false);
        assertArrayEquals(original, Files.readAllBytes(Path.of(upload, "原件.pdf")));
        assertTrue(result.getPreviewFileName().contains("/_preview/"));
        try (var preview = PDDocument.load(Path.of(upload, "_preview", "原件.pdf").toFile()))
        { assertEquals("原件.pdf", preview.getDocumentInformation().getTitle()); }
        assertThrows(IOException.class, () -> FileUploadUtils.uploadOriginalNameWithPreview(upload,
                new MockMultipartFile("file", "损坏.pdf", "application/pdf", new byte[]{1,2,3}), new String[]{"pdf"}, false));
        assertFalse(Files.exists(Path.of(upload, "损坏.pdf")));
    }

    @Test void streamLimitAcceptsExactSizeAndRejectsExtraBytes() throws Exception
    {
        try (var input = LimitedStreams.limit(new ByteArrayInputStream(new byte[]{1,2}), 2))
        { assertArrayEquals(new byte[]{1,2}, input.readAllBytes()); }
        try (var input = LimitedStreams.limit(new ByteArrayInputStream(new byte[]{1,2,3}), 2))
        { assertThrows(IOException.class, input::readAllBytes); }
    }

    @Test void uuidNamesKeepSameNameFilesDistinctAndPdfOriginalUnchanged() throws Exception
    {
        var first = FileUploadUtils.uploadUuidNameWithPreview(upload,
                new MockMultipartFile("file", "image.jpg", "image/jpeg", new byte[]{1}), new String[]{"jpg"});
        var second = FileUploadUtils.uploadUuidNameWithPreview(upload,
                new MockMultipartFile("file", "image.jpg", "image/jpeg", new byte[]{2}), new String[]{"jpg"});
        assertNotEquals(first.getFileName(), second.getFileName());
        assertTrue(first.getFileName().matches(".*/[0-9a-f]{32}\\.jpg"));
        assertArrayEquals(new byte[]{1}, Files.readAllBytes(resource(first.getFileName())));
        assertArrayEquals(new byte[]{2}, Files.readAllBytes(resource(second.getFileName())));
        byte[] original;
        try (var pdf = new PDDocument(); var bytes = new ByteArrayOutputStream())
        { pdf.addPage(new PDPage()); pdf.save(bytes); original = bytes.toByteArray(); }
        var result = FileUploadUtils.uploadUuidNameWithPreview(upload,
                new MockMultipartFile("file", "检测记录.pdf", "application/pdf", original), new String[]{"pdf"});
        assertArrayEquals(original, Files.readAllBytes(resource(result.getFileName())));
        try (var preview = PDDocument.load(resource(result.getPreviewFileName()).toFile()))
        { assertEquals("检测记录.pdf", preview.getDocumentInformation().getTitle()); }
        long count;
        try (var files = Files.walk(Path.of(upload))) { count = files.filter(Files::isRegularFile).count(); }
        assertThrows(IOException.class, () -> FileUploadUtils.uploadUuidNameWithPreview(upload,
                new MockMultipartFile("file", "损坏.pdf", "application/pdf", new byte[]{1}), new String[]{"pdf"}));
        try (var files = Files.walk(Path.of(upload))) { assertEquals(count, files.filter(Files::isRegularFile).count()); }
    }

    private Path resource(String name)
    {
        return root.resolve(name.substring("/profile/".length()));
    }

    @Test void streamLimitSkipRespectsEofAndRejectsOversizedStream() throws Exception
    {
        try (var input = LimitedStreams.limit(new ByteArrayInputStream(new byte[]{1,2,3,4}), 4))
        {
            assertEquals(0, input.skip(0));
            assertEquals(0, input.skip(-3));
            assertEquals(2, input.skip(2));
            assertArrayEquals(new byte[]{3,4}, input.readAllBytes());
        }
        try (var input = LimitedStreams.limit(new ByteArrayInputStream(new byte[]{1,2}), 4))
        { assertEquals(2, input.skip(10)); }
        try (var input = LimitedStreams.limit(new ByteArrayInputStream(new byte[]{1,2,3,4}), 2))
        { assertThrows(IOException.class, () -> input.skip(3)); }
    }
}
