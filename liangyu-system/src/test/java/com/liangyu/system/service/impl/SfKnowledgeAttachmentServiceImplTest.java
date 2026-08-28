package com.liangyu.system.service.impl;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;

import com.liangyu.common.config.LiangYuConfig;
import com.liangyu.common.exception.ServiceException;
import com.liangyu.system.domain.SfKnowledgeAttachment;
import com.liangyu.system.domain.dto.SfKnowledgeActor;
import com.liangyu.system.mapper.SfKnowledgeAttachmentMapper;
import com.liangyu.system.mapper.SfKnowledgeDocumentMapper;
import com.liangyu.system.mapper.SfKnowledgeRevisionMapper;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.mock.web.MockMultipartFile;

/**
 * 知识库私有附件安全边界测试。
 *
 * 功能职责：验证文件写入公开 profile 之外、物理大小可信化及可执行文件伪装拦截。
 * 约束：只使用 JUnit 临时目录，测试结束后由框架清理。
 */
class SfKnowledgeAttachmentServiceImplTest
{
    @TempDir
    Path tempDirectory;

    private String originalProfile;
    private String originalPrivatePath;
    private SfKnowledgeAttachmentServiceImpl service;

    @BeforeEach
    void setUp()
    {
        originalProfile = LiangYuConfig.getProfile();
        originalPrivatePath = LiangYuConfig.getKnowledgeBasePrivatePath();
        LiangYuConfig config = new LiangYuConfig();
        config.setProfile(tempDirectory.resolve("public-profile").toString());
        config.setKnowledgeBasePrivatePath(tempDirectory.resolve("private-kb").toString());
        SfKnowledgeAttachmentMapper attachmentMapper = mock(SfKnowledgeAttachmentMapper.class);
        doAnswer(invocation -> {
            SfKnowledgeAttachment attachment = invocation.getArgument(0);
            attachment.setAttachmentId(1L);
            return 1;
        }).when(attachmentMapper).insertKnowledgeAttachment(any());
        service = new SfKnowledgeAttachmentServiceImpl(attachmentMapper,
                mock(SfKnowledgeDocumentMapper.class), mock(SfKnowledgeRevisionMapper.class));
    }

    @AfterEach
    void restoreConfig()
    {
        LiangYuConfig config = new LiangYuConfig();
        config.setProfile(originalProfile);
        config.setKnowledgeBasePrivatePath(originalPrivatePath);
    }

    @Test
    void storesValidatedPdfOutsidePublicProfileUsingPhysicalSize() throws Exception
    {
        byte[] content = "%PDF-1.4\n1 0 obj\n<<>>\nendobj".getBytes(StandardCharsets.US_ASCII);
        MockMultipartFile file = new MockMultipartFile("file", "manual.pdf", "application/pdf", content);

        SfKnowledgeAttachment attachment = service.uploadTemporary(file, "说明", actor());
        Path stored = tempDirectory.resolve("private-kb").resolve(attachment.getPhysicalPath());

        assertTrue(Files.exists(stored));
        assertFalse(stored.startsWith(tempDirectory.resolve("public-profile")));
        assertEquals(Files.size(stored), attachment.getFileSize());
        assertEquals("application/pdf", attachment.getMimeType());
    }

    @Test
    void rejectsExecutableContentDisguisedAsPdf()
    {
        byte[] executable = new byte[] {0x4D, 0x5A, 0x00, 0x00, 0x00};
        MockMultipartFile file = new MockMultipartFile("file", "manual.pdf", "application/pdf", executable);

        assertThrows(ServiceException.class, () -> service.uploadTemporary(file, null, actor()));
    }

    private SfKnowledgeActor actor()
    {
        return new SfKnowledgeActor(1L, "tester", "测试用户");
    }
}
