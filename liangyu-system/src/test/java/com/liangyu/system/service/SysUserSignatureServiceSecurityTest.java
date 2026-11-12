package com.liangyu.system.service;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import javax.imageio.ImageIO;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.util.ReflectionTestUtils;
import com.liangyu.common.config.LiangYuConfig;
import com.liangyu.common.core.domain.entity.SysUser;
import com.liangyu.common.exception.ServiceException;
import com.liangyu.system.mapper.SysUserMapper;
import com.liangyu.system.support.DirectoryLinkSupport;

class SysUserSignatureServiceSecurityTest
{
    @TempDir Path directory;
    private Path profile;
    private String oldProfile;
    private SysUserMapper mapper;
    private SysUser user;
    private SysUserSignatureService service;

    @BeforeEach void setUp() throws Exception
    {
        oldProfile = LiangYuConfig.getProfile();
        profile = Files.createDirectory(directory.resolve("profile"));
        new LiangYuConfig().setProfile(profile.toString());
        mapper = mock(SysUserMapper.class);
        user = new SysUser();
        user.setUserId(12L);
        user.setDelFlag("0");
        when(mapper.selectUserById(12L)).thenReturn(user);
        when(mapper.updateUserSignature(eq(12L), anyString())).thenReturn(1);
        service = new SysUserSignatureService();
        ReflectionTestUtils.setField(service, "userMapper", mapper);
    }

    @AfterEach void restore() { new LiangYuConfig().setProfile(oldProfile); }

    @Test void readsLegacySignatureAndReplacesItAfterSuccessfulSave() throws Exception
    {
        Path legacy = Files.write(Files.createDirectory(directory.resolve("signatures")).resolve("old.png"), png());
        user.setSignatureFileName("old.png");
        assertEquals(legacy, service.findCurrentUserSignature(12L));
        service.updateCurrentUserSignature(12L, upload());
        var name = ArgumentCaptor.forClass(String.class);
        verify(mapper).updateUserSignature(eq(12L), name.capture());
        Path saved = profile.resolve("electronicSignature").resolve(name.getValue());
        assertArrayEquals(png(), Files.readAllBytes(saved));
        assertFalse(Files.exists(legacy));
        user.setSignatureFileName(name.getValue());
        assertEquals(saved, service.findCurrentUserSignature(12L));
    }

    @Test void rejectedDatabaseUpdateCleansNewFilesAndKeepsOldSignature() throws Exception
    {
        Path signatureRoot = Files.createDirectory(profile.resolve("electronicSignature"));
        Path old = Files.write(signatureRoot.resolve("old.png"), png());
        user.setSignatureFileName("old.png");
        when(mapper.updateUserSignature(eq(12L), anyString())).thenReturn(0);
        assertThrows(ServiceException.class, () -> service.updateCurrentUserSignature(12L, upload()));
        assertTrue(Files.exists(old));
        try (var files = Files.list(signatureRoot)) { assertEquals(1, files.count()); }
    }

    @Test void linkedCurrentDirectoryCannotBeReadOrWritten() throws Exception
    {
        Path outside = Files.createDirectory(directory.resolve("outside"));
        Path victim = Files.write(outside.resolve("old.png"), png());
        user.setSignatureFileName("old.png");
        try (var ignored = DirectoryLinkSupport.create(profile.resolve("electronicSignature"), outside))
        {
            assertNull(service.findCurrentUserSignature(12L));
            assertThrows(ServiceException.class, () -> service.updateCurrentUserSignature(12L, upload()));
            verify(mapper, never()).updateUserSignature(anyLong(), anyString());
            assertArrayEquals(png(), Files.readAllBytes(victim));
            try (var files = Files.list(outside)) { assertEquals(1, files.count()); }
        }
    }

    @Test void linkedLegacyDirectoryIsNotReadOrDeletedDuringNewSave() throws Exception
    {
        Path outside = Files.createDirectory(directory.resolve("outside"));
        Path victim = Files.write(outside.resolve("old.png"), png());
        user.setSignatureFileName("old.png");
        try (var ignored = DirectoryLinkSupport.create(directory.resolve("signatures"), outside))
        {
            assertNull(service.resolveStoredSignature("old.png"));
            assertDoesNotThrow(() -> service.updateCurrentUserSignature(12L, upload()));
            assertArrayEquals(png(), Files.readAllBytes(victim));
            verify(mapper).updateUserSignature(eq(12L), anyString());
        }
    }

    @ParameterizedTest
    @ValueSource(strings = { "../old.png", "..\\old.png", "C:/old.png", "old.png:other.png", "NUL.png", "bad\r\n.png" })
    void invalidStoredNamesBehaveAsMissingSignatures(String name)
    {
        assertNull(service.resolveStoredSignature(name));
    }

    private MockMultipartFile upload() throws Exception
    {
        return new MockMultipartFile("signature", "签名.png", "image/png", png());
    }

    private byte[] png() throws Exception
    {
        var output = new ByteArrayOutputStream();
        ImageIO.write(new BufferedImage(2, 2, BufferedImage.TYPE_INT_ARGB), "png", output);
        return output.toByteArray();
    }
}
