package com.liangyu.system.service.impl;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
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
import com.liangyu.system.domain.SfKnowledgeAttachment;
import com.liangyu.system.domain.SfKnowledgeDocument;
import com.liangyu.system.domain.SfKnowledgeRevision;
import com.liangyu.system.domain.dto.SfKnowledgeActor;
import com.liangyu.system.mapper.SfKnowledgeAttachmentMapper;
import com.liangyu.system.mapper.SfKnowledgeDocumentMapper;
import com.liangyu.system.mapper.SfKnowledgeRevisionMapper;
import com.liangyu.system.support.DirectoryLinkSupport;

class SfKnowledgeAttachmentPathSecurityTest
{
    @TempDir Path directory;
    private String oldProfile;
    private SfKnowledgeAttachmentMapper attachments;
    private SfKnowledgeDocumentMapper documents;
    private SfKnowledgeRevisionMapper revisions;
    private SfKnowledgeAttachmentServiceImpl service;
    private final SfKnowledgeActor actor = new SfKnowledgeActor(12L, "tester", "测试用户");

    @BeforeEach void setUp()
    {
        oldProfile = LiangYuConfig.getProfile();
        new LiangYuConfig().setProfile(directory.resolve("profile").toString());
        attachments = mock(SfKnowledgeAttachmentMapper.class);
        documents = mock(SfKnowledgeDocumentMapper.class);
        revisions = mock(SfKnowledgeRevisionMapper.class);
        service = new SfKnowledgeAttachmentServiceImpl(attachments, documents, revisions);
        when(attachments.retireTemporaryAttachment(anyLong(), eq(12L), anyString())).thenReturn(1);
        when(documents.selectKnowledgeDocumentById(10L)).thenReturn(new SfKnowledgeDocument());
    }

    @AfterEach void restore() { new LiangYuConfig().setProfile(oldProfile); }

    @Test void currentAndHistoricalReferencesRemainReadable() throws Exception
    {
        byte[] content = pdf();
        service.uploadTemporary(new MockMultipartFile("file", "历史.pdf", "application/pdf", content), null, actor);
        var captured = org.mockito.ArgumentCaptor.forClass(SfKnowledgeAttachment.class);
        verify(attachments).insertKnowledgeAttachment(captured.capture());
        SfKnowledgeAttachment attachment = captured.getValue();
        attachment.setAttachmentId(1L);
        attachment.setDocumentId(10L);
        when(attachments.selectKnowledgeAttachmentById(1L)).thenReturn(attachment);
        when(attachments.selectCurrentAttachments(10L)).thenReturn(List.of(attachment));
        assertArrayEquals(content, service.loadContent(10L, 1L, null, true, actor).bytes());
        when(attachments.selectCurrentAttachments(10L)).thenReturn(List.of());
        SfKnowledgeRevision revision = new SfKnowledgeRevision();
        revision.setSnapshotJson("{\"attachments\":[{\"attachmentId\":1}]}");
        when(revisions.selectKnowledgeRevision(10L, 2)).thenReturn(revision);
        assertArrayEquals(content, service.loadContent(10L, 1L, 2, false, actor).bytes());
        assertThrows(ServiceException.class, () -> service.loadContent(10L, 1L, null, true, actor));
    }

    @ParameterizedTest @ValueSource(booleans = { true, false })
    void linkedRootOrDateDirectoryBlocksUpload(boolean root) throws Exception
    {
        Path outside = Files.createDirectory(directory.resolve("outside"));
        Path privateRoot = directory.resolve("knowledgeBasePrivate");
        LocalDate now = LocalDate.now();
        Path link = root ? privateRoot : privateRoot.resolve(now.getYear() + "/" + String.format("%02d", now.getMonthValue()));
        try (var ignored = DirectoryLinkSupport.create(link, outside))
        {
            assertThrows(ServiceException.class, () -> service.uploadTemporary(
                    new MockMultipartFile("file", "manual.pdf", "application/pdf", pdf()), null, actor));
            verify(attachments, never()).insertKnowledgeAttachment(any());
            try (var files = Files.list(outside)) { assertEquals(0, files.count()); }
        }
    }

    @ParameterizedTest @ValueSource(booleans = { true, false })
    void linkedRootOrChildCannotBeReadOrDeleted(boolean root) throws Exception
    {
        Path outside = Files.createDirectory(directory.resolve("outside"));
        Path privateRoot = directory.resolve("knowledgeBasePrivate");
        String physicalPath = root ? "secret.pdf" : "2026/secret.pdf";
        Path victim = Files.write(outside.resolve("secret.pdf"), pdf());
        SfKnowledgeAttachment attachment = attachment(1L, physicalPath);
        when(attachments.selectKnowledgeAttachmentById(1L)).thenReturn(attachment);
        when(attachments.selectCurrentAttachments(10L)).thenReturn(List.of(attachment));
        try (var ignored = DirectoryLinkSupport.create(root ? privateRoot : privateRoot.resolve("2026"), outside))
        {
            assertThrows(ServiceException.class, () -> service.loadContent(10L, 1L, null, true, actor));
            service.cancelTemporary(1L, actor);
            verify(attachments, never()).deleteTemporaryAttachment(1L);
            assertArrayEquals(pdf(), Files.readAllBytes(victim));
        }
    }

    @Test void cleanupKeepsUnsafeRecordAndContinuesWithSafeAndMissingFiles() throws Exception
    {
        Path victim = Files.write(Files.createDirectory(directory.resolve("outside")).resolve("victim.pdf"), pdf());
        Path safe = Files.write(Files.createDirectory(directory.resolve("knowledgeBasePrivate")).resolve("safe.pdf"), pdf());
        SfKnowledgeAttachment bad = attachment(1L, "../outside/victim.pdf");
        SfKnowledgeAttachment good = attachment(2L, "safe.pdf");
        SfKnowledgeAttachment missing = attachment(3L, "missing/date/file.pdf");
        when(attachments.selectExpiredTemporaryAttachments(24)).thenReturn(List.of(bad, good, missing));
        assertEquals(2, service.cleanupExpiredTemporaryAttachments());
        verify(attachments, never()).deleteTemporaryAttachment(1L);
        verify(attachments).deleteTemporaryAttachment(2L);
        verify(attachments).deleteTemporaryAttachment(3L);
        assertTrue(Files.exists(victim));
        assertFalse(Files.exists(safe));
        assertFalse(Files.exists(directory.resolve("knowledgeBasePrivate/missing")));
    }

    @Test void cancellationPreservesOwnershipAndCleansOwnedFile() throws Exception
    {
        Path file = Files.write(Files.createDirectory(directory.resolve("knowledgeBasePrivate")).resolve("owned.pdf"), pdf());
        SfKnowledgeAttachment attachment = attachment(1L, "owned.pdf");
        when(attachments.selectKnowledgeAttachmentById(1L)).thenReturn(attachment);
        assertThrows(ServiceException.class, () -> service.cancelTemporary(1L, new SfKnowledgeActor(99L, "other", "其他人")));
        assertTrue(Files.exists(file));
        service.cancelTemporary(1L, actor);
        assertFalse(Files.exists(file));
        verify(attachments).deleteTemporaryAttachment(1L);
    }

    private SfKnowledgeAttachment attachment(Long id, String path)
    {
        var value = new SfKnowledgeAttachment();
        value.setAttachmentId(id);
        value.setDocumentId(10L);
        value.setBindStatus(0);
        value.setDelFlag("0");
        value.setUploadedById(12L);
        value.setPhysicalPath(path);
        value.setExtension("pdf");
        value.setMimeType("application/pdf");
        value.setOriginalName("资料.pdf");
        return value;
    }

    private byte[] pdf() { return "%PDF-1.4\n1 0 obj\n<<>>\nendobj".getBytes(StandardCharsets.US_ASCII); }
}
