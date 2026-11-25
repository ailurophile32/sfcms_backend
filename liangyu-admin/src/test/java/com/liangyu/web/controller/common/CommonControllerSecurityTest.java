package com.liangyu.web.controller.common;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.net.URLDecoder;
import java.security.MessageDigest;
import java.util.HexFormat;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import com.liangyu.common.config.LiangYuConfig;
import com.liangyu.common.core.domain.entity.SysUser;
import com.liangyu.common.core.domain.model.LoginUser;
import com.liangyu.common.core.redis.MyCache;
import com.liangyu.common.core.redis.RedisCache;
import com.liangyu.common.utils.file.TemporaryDownloadService;
import com.liangyu.framework.web.exception.GlobalExceptionHandler;
import com.liangyu.framework.web.service.TokenService;
import com.liangyu.system.service.ISysUserService;
import com.liangyu.web.controller.system.SysProfileController;

class CommonControllerSecurityTest
{
    @TempDir Path profile;
    private String oldProfile;
    private TemporaryDownloadService downloads;
    private MockMvc mvc;

    @BeforeEach void setUp()
    {
        oldProfile = LiangYuConfig.getProfile();
        new LiangYuConfig().setProfile(profile.toString());
        var cache = new RedisCache();
        cache.myCache = new MyCache();
        downloads = new TemporaryDownloadService(cache);
        var controller = new CommonController();
        ReflectionTestUtils.setField(controller, "temporaryDownloads", downloads);
        mvc = MockMvcBuilders.standaloneSetup(controller).setControllerAdvice(new GlobalExceptionHandler()).build();
    }

    @AfterEach void tearDown()
    {
        SecurityContextHolder.clearContext();
        new LiangYuConfig().setProfile(oldProfile);
    }

    @Test void anotherUserCannotDownloadOrDeleteAndFailuresAreHttpErrors() throws Exception
    {
        Path file = write("download", "private.xlsx", "owner-only");
        downloads.register("private.xlsx", 101L);
        login(202L);
        mvc.perform(get("/common/download").param("fileName", "private.xlsx").param("delete", "true"))
                .andExpect(status().isForbidden()).andExpect(jsonPath("$.code").value(403));
        assertTrue(Files.exists(file));
        login(101L);
        mvc.perform(get("/common/download").param("fileName", "private.xlsx"))
                .andExpect(status().isOk()).andExpect(content().string("owner-only"));
        assertTrue(Files.exists(file));
        mvc.perform(get("/common/download").param("fileName", "private.xlsx").param("delete", "true"))
                .andExpect(status().isOk()).andExpect(content().string("owner-only"));
        assertFalse(Files.exists(file));
        mvc.perform(get("/common/download").param("fileName", "private.xlsx"))
                .andExpect(status().isForbidden());
    }

    @Test void manualRejectsAnonymousRequestsWithoutExposingThePdf() throws Exception
    {
        mvc.perform(get("/common/manual"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value(401))
                .andExpect(header().doesNotExist("Content-Disposition"));
    }

    @Test void manualDownloadsTheExactPackagedPdfAndIgnoresClientFilePaths() throws Exception
    {
        login(101L);
        var result = mvc.perform(get("/common/manual").param("fileName", "../../pom.xml").param("delete", "true"))
                .andExpect(status().isOk())
                .andExpect(content().contentType("application/pdf"))
                .andExpect(header().string("Cache-Control", "no-store"))
                .andExpect(header().string("Content-Length", "33999516"))
                .andReturn();
        var response = result.getResponse();
        assertEquals("78b5b1baf5ae717b769d29ce6bb434c3cc00aa45475a89ca8ec71cb680aee5a0",
                HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(response.getContentAsByteArray())));
        String disposition = URLDecoder.decode(response.getHeader("Content-Disposition"), StandardCharsets.UTF_8);
        assertTrue(disposition.startsWith("attachment;"));
        assertTrue(disposition.contains("上发监造管理平台用户手册v1.1.pdf"));
    }

    @Test void genericDownloadAndAnonymousTextPreviewCannotBypassPrivateDirectories() throws Exception
    {
        write("electronicSignature", "signature.png", "private-signature");
        write("download", "export.txt", "private-export");
        write("export-templates/work-contact", "private.docx", "private-template");
        write("export-templates", "private.txt", "private-template-text");
        write("upload", "中文.txt", "正常文本");
        login(101L);
        for (String resource : List.of("/profile/electronicSignature/signature.png", "/profile/download/export.txt",
                "/profile/Download/export.txt", "/profile/upload/../download/export.txt",
                "/profile/export-templates/work-contact/private.docx", "/profile/EXPORT-TEMPLATES/private.txt"))
        {
            mvc.perform(get("/common/download/resource").param("resource", resource)).andExpect(status().isForbidden());
        }
        SecurityContextHolder.clearContext();
        mvc.perform(get("/common/preview/text").param("resource", "/profile/download/export.txt"))
                .andExpect(status().isForbidden());
        mvc.perform(get("/common/preview/text").param("resource", "/profile/export-templates/private.txt"))
                .andExpect(status().isForbidden());
        mvc.perform(get("/common/preview/text").param("resource", "/profile/upload/中文.txt"))
                .andExpect(status().isOk()).andExpect(content().string("正常文本"));
    }

    @Test void contaminatedOldAvatarCannotDeleteAnAttachmentOrUndoTheNewAvatar() throws Exception
    {
        Path victim = write("upload", "victim.png", "keep");
        LoginUser login = login(101L);
        login.getUser().setAvatar("/profile/upload/victim.png");
        var users = mock(ISysUserService.class);
        var tokens = mock(TokenService.class);
        when(users.updateUserAvatar(eq(101L), anyString())).thenReturn(true);
        var controller = new SysProfileController();
        ReflectionTestUtils.setField(controller, "userService", users);
        ReflectionTestUtils.setField(controller, "tokenService", tokens);
        var result = controller.avatar(new MockMultipartFile("avatarfile", "new.png", "image/png", new byte[] { 1, 2, 3 }));
        assertEquals(200, result.get("code"));
        assertTrue(Files.exists(victim));
        assertTrue(login.getUser().getAvatar().startsWith("/profile/avatar/"));
        verify(tokens).setLoginUser(login);
    }

    private Path write(String directory, String name, String value) throws Exception
    {
        Files.createDirectories(profile.resolve(directory));
        return Files.writeString(profile.resolve(directory).resolve(name), value, StandardCharsets.UTF_8);
    }

    private LoginUser login(Long id)
    {
        var user = new SysUser();
        user.setUserId(id);
        var login = new LoginUser(id, 1L, user, Set.of());
        SecurityContextHolder.getContext().setAuthentication(new UsernamePasswordAuthenticationToken(login, null, List.of()));
        return login;
    }
}
