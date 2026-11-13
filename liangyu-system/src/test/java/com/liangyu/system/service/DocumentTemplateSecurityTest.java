package com.liangyu.system.service;

import static org.junit.jupiter.api.Assertions.*;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.apache.poi.xwpf.usermodel.XWPFDocument;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import com.liangyu.common.config.LiangYuConfig;
import com.liangyu.common.core.domain.entity.SysUser;
import com.liangyu.common.core.domain.model.LoginUser;
import com.liangyu.common.exception.ServiceException;
import com.liangyu.common.utils.file.FileUploadUtils;
import com.liangyu.system.service.DocumentTemplateBusinessAdapter.*;
import com.liangyu.system.support.DirectoryLinkSupport;

class DocumentTemplateSecurityTest
{
    @TempDir Path directory;
    private Path profile;
    private String oldProfile;
    private DocumentTemplateService service;

    @BeforeEach void setUp() throws Exception
    {
        oldProfile = LiangYuConfig.getProfile();
        profile = Files.createDirectory(directory.resolve("profile"));
        new LiangYuConfig().setProfile(profile.toString());
        login(Set.of("test:template:export"));
        service = new DocumentTemplateService(List.of(new DocumentTemplateBusinessAdapter()
        {
            public String businessCode() { return "test"; }
            public String directoryName() { return "work-contact"; }
            public String permission() { return "test:template:export"; }
            public String businessName() { return "测试单"; }
            public List<FieldDefinition> fields() { return List.of(new FieldDefinition("code", "编号", List.of(), FieldType.TEXT)); }
            public BusinessDocument load(String id, String username, Long userId)
            { return new BusinessDocument("T-1", Map.of("code", FieldValue.text("内容-123")), List.of()); }
        }));
    }

    @AfterEach void restore()
    {
        new LiangYuConfig().setProfile(oldProfile);
        SecurityContextHolder.clearContext();
    }

    @Test void authorizedUploadListExportAndCaseInsensitiveDeleteRemainUsable() throws Exception
    {
        assertTrue(service.upload("test", upload("业务模板.docx")).compatible());
        assertEquals(1, service.list("test").size());
        var result = service.export(new DocumentTemplateService.ExportRequest("test", "1", "业务模板.DOCX"));
        try (var document = new XWPFDocument(new ByteArrayInputStream(result.bytes())))
        {
            assertTrue(document.getParagraphs().stream().anyMatch(p -> p.getText().contains("内容-123")));
        }
        service.delete("test", "业务模板.DOCX");
        assertTrue(service.list("test").isEmpty());
    }

    @Test void missingPermissionCannotCreateTemplateDirectory() throws Exception
    {
        login(Set.of());
        assertThrows(ServiceException.class, () -> service.list("test"));
        assertThrows(ServiceException.class, () -> service.upload("test", upload("业务.docx")));
        assertFalse(Files.exists(profile.resolve("export-templates")));
    }

    @Test void understatedUploadSizeStopsReadingAndRemovesTemporaryFile() throws Exception
    {
        var content = new ByteArrayInputStream(new byte[Math.toIntExact(FileUploadUtils.DEFAULT_MAX_SIZE) + 8192]);
        var file = new MockMultipartFile("file", "超限模板.docx",
                "application/vnd.openxmlformats-officedocument.wordprocessingml.document", new byte[] { 1 })
        {
            @Override public InputStream getInputStream() { return content; }
        };

        assertEquals(1L, file.getSize());
        assertThrows(ServiceException.class, () -> service.upload("test", file));
        assertTrue(content.available() > 0, "实际流超限后必须停止读取，不能等到文档解析时才拒绝");
        try (var files = Files.list(profile.resolve("export-templates/work-contact")))
        {
            assertEquals(0L, files.count());
        }
    }

    @ParameterizedTest @ValueSource(booleans = { true, false })
    void linkedRootOrBusinessDirectoryBlocksAllOperations(boolean root) throws Exception
    {
        Path outside = Files.createDirectory(directory.resolve("outside"));
        Path externalDirectory = root ? Files.createDirectory(outside.resolve("work-contact")) : outside;
        Path victim = Files.write(externalDirectory.resolve("业务.docx"), docx());
        byte[] before = Files.readAllBytes(victim);
        Path link = profile.resolve(root ? "export-templates" : "export-templates/work-contact");
        try (var ignored = DirectoryLinkSupport.create(link, outside))
        {
            assertThrows(ServiceException.class, () -> service.list("test"));
            assertThrows(ServiceException.class, () -> service.upload("test", upload("新增.docx")));
            assertThrows(ServiceException.class, () -> service.delete("test", "业务.docx"));
            assertThrows(ServiceException.class, () -> service.export(new DocumentTemplateService.ExportRequest("test", "1", "业务.docx")));
            assertArrayEquals(before, Files.readAllBytes(victim));
            assertFalse(Files.exists(externalDirectory.resolve("新增.docx")));
        }
    }

    @ParameterizedTest @ValueSource(strings = { "../evil.docx", "NUL.docx", "evil.docx:stream.docx" })
    void unsafeTemplateNamesLeaveNoTemporaryFiles(String name) throws Exception
    {
        assertThrows(ServiceException.class, () -> service.upload("test", upload(name)));
        assertTrue(service.list("test").isEmpty());
        try (var files = Files.list(profile.resolve("export-templates/work-contact"))) { assertEquals(0, files.count()); }
    }

    private void login(Set<String> permissions)
    {
        SysUser user = new SysUser();
        user.setUserId(12L);
        user.setUserName("tester");
        var login = new LoginUser(12L, 1L, user, permissions);
        SecurityContextHolder.getContext().setAuthentication(new UsernamePasswordAuthenticationToken(login, null, List.of()));
    }

    private MockMultipartFile upload(String name) throws Exception
    {
        return new MockMultipartFile("file", name, "application/vnd.openxmlformats-officedocument.wordprocessingml.document", docx());
    }

    private byte[] docx() throws Exception
    {
        try (var document = new XWPFDocument(); var output = new ByteArrayOutputStream())
        {
            document.createParagraph().createRun().setText("编号：");
            document.write(output);
            return output.toByteArray();
        }
    }
}
