package com.liangyu.common.utils.file;

import static org.junit.jupiter.api.Assertions.*;
import java.io.ByteArrayOutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Set;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.beans.factory.support.DefaultListableBeanFactory;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.test.util.ReflectionTestUtils;
import com.liangyu.common.annotation.Excel;
import com.liangyu.common.config.LiangYuConfig;
import com.liangyu.common.core.domain.entity.SysUser;
import com.liangyu.common.core.domain.model.LoginUser;
import com.liangyu.common.core.redis.MyCache;
import com.liangyu.common.core.redis.RedisCache;
import com.liangyu.common.exception.ServiceException;
import com.liangyu.common.utils.poi.ExcelImportErrorFileUtils;
import com.liangyu.common.utils.poi.ExcelSheet;
import com.liangyu.common.utils.poi.ExcelUtil;
import com.liangyu.common.utils.spring.SpringUtils;

@org.junit.jupiter.api.extension.ExtendWith(com.liangyu.system.utils.IntegrityTestSupport.class)
class TemporaryDownloadSecurityTest
{
    @TempDir Path profile;
    private String oldProfile;
    private Object oldBeanFactory;
    private RedisCache cache;
    private TemporaryDownloadService downloads;
    private final Clock clock = Clock.fixed(Instant.parse("2026-11-12T00:00:00Z"), ZoneOffset.UTC);

    @BeforeEach void setUp() throws Exception
    {
        oldProfile = LiangYuConfig.getProfile();
        new LiangYuConfig().setProfile(profile.toString());
        oldBeanFactory = ReflectionTestUtils.getField(SpringUtils.class, "beanFactory");
        cache = new RedisCache();
        cache.myCache = new MyCache();
        downloads = new TemporaryDownloadService(cache, clock);
        var beans = new DefaultListableBeanFactory();
        beans.registerSingleton("temporaryDownloads", downloads);
        new SpringUtils().postProcessBeanFactory(beans);
        var user = new LoginUser(101L, 1L, new SysUser(), Set.of());
        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken(user, null, List.of()));
    }

    @AfterEach void tearDown()
    {
        SecurityContextHolder.clearContext();
        ReflectionTestUtils.setField(SpringUtils.class, "beanFactory", oldBeanFactory);
        new LiangYuConfig().setProfile(oldProfile);
    }

    @Test void ownerExpiryAndRevocationDoNotTrustCacheTtl() throws Exception
    {
        Path file = SafeFilePaths.writableFile(profile, "download/报告.xlsx");
        Files.writeString(file, "private export");
        assertThrows(ServiceException.class, () -> downloads.requireFile("报告.xlsx", 101L));
        downloads.register("报告.xlsx", 101L);
        assertEquals(file.toRealPath(), downloads.requireFile("报告.xlsx", 101L));
        assertThrows(ServiceException.class, () -> downloads.requireFile("报告.xlsx", 202L));
        assertTrue(Files.exists(file));
        assertThrows(ServiceException.class, () -> downloads.requireFile("../报告.xlsx", 101L));
        var beforeExpiry = new TemporaryDownloadService(cache, Clock.offset(clock, Duration.ofMinutes(59)));
        assertEquals(file.toRealPath(), beforeExpiry.requireFile("报告.xlsx", 101L));
        var expired = new TemporaryDownloadService(cache, Clock.offset(clock, Duration.ofMinutes(60)));
        assertThrows(ServiceException.class, () -> expired.requireFile("报告.xlsx", 101L));
        downloads.register("报告.xlsx", 101L);
        downloads.revoke("报告.xlsx");
        assertThrows(ServiceException.class, () -> downloads.requireFile("报告.xlsx", 101L));
    }

    @Test void allDiskExportPathsRegisterOnlyForTheGeneratingUser() throws Exception
    {
        String single = (String) new ExcelUtil<>(ExportRow.class).exportExcel(List.of(new ExportRow()), "中文导出").get("msg");
        String multiple = (String) ExcelUtil.exportMultiSheet(List.of(
                new ExcelSheet<>("多表导出", List.of(new ExportRow()), ExportRow.class))).get("msg");
        byte[] bytes;
        try (var workbook = new XSSFWorkbook(); var output = new ByteArrayOutputStream())
        {
            workbook.createSheet("数据").createRow(0).createCell(0).setCellValue("名称");
            workbook.write(output);
            bytes = output.toByteArray();
        }
        String error = ExcelImportErrorFileUtils.markAndSaveDetails(bytes, "原始表格.xlsx",
                new ExcelImportErrorFileUtils.ImportSummary(1, 0, 1, 0, null),
                List.of(new ExcelImportErrorFileUtils.ErrorDetail("数据", 2, "名称", "名称不能为空")));
        for (String file : List.of(single, multiple, error))
        {
            assertTrue(Files.size(downloads.requireFile(file, 101L)) > 0);
            assertThrows(ServiceException.class, () -> downloads.requireFile(file, 202L));
            assertThrows(ServiceException.class, () -> SafeFilePaths.publicResource("/profile/download/" + file));
        }
    }

    @Test void streamingAndOfflineExportsDoNotCreateDownloadPermission() throws Exception
    {
        SecurityContextHolder.clearContext();
        var response = new MockHttpServletResponse();
        new ExcelUtil<>(ExportRow.class).exportExcel(response, List.of(new ExportRow()), "流式导出");
        assertTrue(response.getContentAsByteArray().length > 0);
        assertTrue(cache.keys("temporary_download:*").isEmpty());
        ReflectionTestUtils.setField(SpringUtils.class, "beanFactory", null);
        String filename = (String) new ExcelUtil<>(ExportRow.class).exportExcel(List.of(new ExportRow()), "离线导出").get("msg");
        assertTrue(Files.exists(profile.resolve("download").resolve(filename)));
        assertThrows(ServiceException.class, () -> downloads.requireFile(filename, 101L));
    }

    @Test void failedOnlineRegistrationRemovesGeneratedFile() throws Exception
    {
        Path file = SafeFilePaths.writableFile(profile, "download/unclaimed.xlsx");
        Files.writeString(file, "generated");
        SecurityContextHolder.clearContext();
        assertThrows(ServiceException.class, () -> TemporaryDownloadService.registerGeneratedFile("unclaimed.xlsx"));
        assertFalse(Files.exists(file));
        assertTrue(cache.keys("temporary_download:*").isEmpty());
    }

    public static class ExportRow
    {
        @Excel(name = "名称") private String name = "正常数据";
        public String getName() { return name; }
        public void setName(String name) { this.name = name; }
    }
}
