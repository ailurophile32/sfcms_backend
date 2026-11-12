package com.liangyu.web.controller.system;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Set;
import jakarta.validation.Validator;
import org.apache.poi.ss.usermodel.WorkbookFactory;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.util.ReflectionTestUtils;
import com.liangyu.common.annotation.Excel;
import com.liangyu.common.config.LiangYuConfig;
import com.liangyu.common.core.domain.AjaxResult;
import com.liangyu.common.core.domain.entity.SysRole;
import com.liangyu.common.exception.ExcelImportException;
import com.liangyu.common.exception.ServiceException;
import com.liangyu.common.utils.ExceptionMessages;
import com.liangyu.common.utils.poi.ExcelUtil;
import com.liangyu.common.utils.spring.SpringUtils;
import com.liangyu.system.mapper.SysRoleMapper;
import com.liangyu.system.service.impl.SysRoleServiceImpl;
import com.liangyu.system.service.ISysRoleService;

class ImportErrorSecurityTest
{
    private static final String INTERNAL = "SQL SELECT secret FROM private_table; jdbc:postgresql://internal C:/private/data";

    @Test void excelParserKeepsCauseButDoesNotExposeTechnicalText() throws Exception
    {
        InputStream broken = new InputStream() { @Override public int read() throws IOException { throw new IOException(INTERNAL); } };
        ExcelImportException failure = assertThrows(ExcelImportException.class,
                () -> new ExcelUtil<>(ImportRow.class).importExcel(broken));
        assertEquals(ExceptionMessages.IMPORT_ERROR, failure.getMessage());
        assertNotNull(failure.getCause());
        byte[] bytes = workbook("错误列");
        ExcelImportException validation = assertThrows(ExcelImportException.class,
                () -> new ExcelUtil<>(ImportRow.class).validateImportHeaders(new ByteArrayInputStream(bytes), "名称"));
        assertTrue(validation.getMessage().contains("缺少必填表头：名称"));
    }

    @Test void malformedWorkbooksHaveSafeResponsesAndSafeGenerationFailures(@TempDir Path profile) throws Exception
    {
        String oldProfile = LiangYuConfig.getProfile();
        Object oldBeans = ReflectionTestUtils.getField(SpringUtils.class, "beanFactory");
        new LiangYuConfig().setProfile(profile.toString());
        ReflectionTestUtils.setField(SpringUtils.class, "beanFactory", null);
        try
        {
            var file = new MockMultipartFile("file", "broken.xlsx", "application/octet-stream", INTERNAL.getBytes());
            for (AjaxResult result : List.of(new SysUserController().importData(file, false), new SysRoleController().importData(file, false)))
            {
                assertEquals(ExceptionMessages.IMPORT_ERROR, result.get("msg"));
                assertFalse(result.toString().contains("private_table"));
                var data = (java.util.Map<?, ?>) result.get("data");
                assertNull(data.get("errorFileName"));
                assertTrue(data.get("message").toString().contains("错误文件生成失败，请联系管理员"));
            }
        }
        finally
        {
            new LiangYuConfig().setProfile(oldProfile);
            ReflectionTestUtils.setField(SpringUtils.class, "beanFactory", oldBeans);
        }
    }

    @Test void technicalFailureIsSanitizedInsideARealErrorWorkbook(@TempDir Path profile) throws Exception
    {
        String oldProfile = LiangYuConfig.getProfile();
        Object oldBeans = ReflectionTestUtils.getField(SpringUtils.class, "beanFactory");
        new LiangYuConfig().setProfile(profile.toString());
        ReflectionTestUtils.setField(SpringUtils.class, "beanFactory", null);
        try
        {
            var roles = mock(ISysRoleService.class);
            when(roles.selectRoleByRoleKey(anyString())).thenThrow(new IllegalStateException(INTERNAL));
            var controller = new SysRoleController();
            ReflectionTestUtils.setField(controller, "roleService", roles);
            var file = new MockMultipartFile("file", "角色.xlsx", "application/octet-stream", workbook("角色名称"));
            AjaxResult result = controller.importData(file, false);
            verify(roles).selectRoleByRoleKey("测试角色");
            assertEquals(ExceptionMessages.IMPORT_ERROR, result.get("msg"));
            var data = (java.util.Map<?, ?>) result.get("data");
            assertNotNull(data.get("errorFileName"));
            try (var saved = WorkbookFactory.create(Files.newInputStream(
                    profile.resolve("download").resolve(data.get("errorFileName").toString()))))
            {
                StringBuilder cells = new StringBuilder();
                for (var sheet : saved) for (var row : sheet) for (var cell : row) cells.append(cell).append('|');
                assertTrue(cells.toString().contains(ExceptionMessages.IMPORT_ERROR));
                assertTrue(cells.toString().contains("测试角色"));
                assertFalse(cells.toString().contains("private_table"));
                assertFalse(cells.toString().contains("jdbc:postgresql"));
            }
        }
        finally
        {
            new LiangYuConfig().setProfile(oldProfile);
            ReflectionTestUtils.setField(SpringUtils.class, "beanFactory", oldBeans);
        }
    }

    @Test void roleImportDoesNotRelabelDatabaseFailureAsSafeBusinessText()
    {
        var mapper = mock(SysRoleMapper.class);
        when(mapper.checkRoleKeyUnique(anyString())).thenThrow(new IllegalStateException(INTERNAL));
        var validator = mock(Validator.class);
        when(validator.validate(any())).thenReturn(Set.of());
        var service = new SysRoleServiceImpl();
        ReflectionTestUtils.setField(service, "roleMapper", mapper);
        ReflectionTestUtils.setField(service, "validator", validator);
        var role = new SysRole();
        role.setRoleName("测试角色");
        var failure = assertThrows(ServiceException.class, () -> service.importRole(List.of(role), false, "tester"));
        assertTrue(failure.getMessage().contains(ExceptionMessages.IMPORT_ERROR));
        assertFalse(failure.getMessage().contains("private_table"));
    }

    private byte[] workbook(String header) throws Exception
    {
        try (var workbook = new XSSFWorkbook(); var output = new ByteArrayOutputStream())
        {
            var sheet = workbook.createSheet("数据");
            sheet.createRow(0).createCell(0).setCellValue(header);
            sheet.createRow(1).createCell(0).setCellValue("测试角色");
            workbook.write(output);
            return output.toByteArray();
        }
    }

    public static class ImportRow
    {
        @Excel(name = "名称") private String name;
        public String getName() { return name; }
        public void setName(String name) { this.name = name; }
    }
}
