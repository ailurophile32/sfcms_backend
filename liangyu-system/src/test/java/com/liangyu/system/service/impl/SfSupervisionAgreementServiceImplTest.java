package com.liangyu.system.service.impl;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.lang.reflect.Field;
import java.net.URLEncoder;
import java.nio.ByteBuffer;
import java.nio.channels.SeekableByteChannel;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.ss.usermodel.WorkbookFactory;
import org.apache.poi.xssf.usermodel.XSSFCellStyle;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.ArgumentCaptor;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.web.multipart.MultipartFile;
import com.liangyu.common.config.LiangYuConfig;
import com.liangyu.common.core.domain.entity.SysRole;
import com.liangyu.common.core.domain.entity.SysUser;
import com.liangyu.common.core.domain.entity.SysMenu;
import com.liangyu.common.exception.ServiceException;
import com.liangyu.common.utils.DateUtils;
import com.liangyu.common.utils.poi.ExcelImportErrorFileUtils;
import com.liangyu.common.utils.poi.ExcelImportErrorFileUtils.ErrorDetail;
import com.liangyu.common.utils.poi.ExcelImportErrorFileUtils.ImportSummary;
import com.liangyu.common.utils.poi.ExcelUtil;
import com.liangyu.system.domain.SfDictData;
import com.liangyu.system.domain.SfSupervisionAgreement;
import com.liangyu.system.mapper.SfSupervisionAgreementMapper;
import com.liangyu.system.mapper.SysMenuMapper;
import com.liangyu.system.mapper.SysUserMapper;
import com.liangyu.system.service.ISfDictDataService;

/**
 * 监造协议台账有效记录唯一性回归测试。
 *
 * 功能职责：验证手工新增和 Excel 导入忽略软删除历史，并覆盖固定编码、业务字典和附件约束。
 * 输入：模拟台账 Mapper、无默认项要求的业务字典和业务数据。
 * 输出：新增/更新调用、附件和导入统计断言。
 * 约束：不连接数据库、不调用文件服务。
 */
class SfSupervisionAgreementServiceImplTest
{
    private static final long TEN_MB = 10 * 1024 * 1024L;

    private SfSupervisionAgreementServiceImpl service;

    private SfSupervisionAgreementMapper mapper;

    private ISfDictDataService dictService;

    private SysMenuMapper menuMapper;

    private SysUserMapper sysUserMapper;

    @TempDir
    private Path tempDir;

    @BeforeEach
    void setUp() throws Exception
    {
        service = new SfSupervisionAgreementServiceImpl();
        mapper = mock(SfSupervisionAgreementMapper.class);
        when(mapper.updateSupervisionAgreement(any())).thenReturn(1);
        dictService = mock(ISfDictDataService.class);
        menuMapper = mock(SysMenuMapper.class);
        sysUserMapper = mock(SysUserMapper.class);
        setField("agreementMapper", mapper);
        setField("dictDataService", dictService);
        setField("menuMapper", menuMapper);
        setField("sysUserMapper", sysUserMapper);
        new LiangYuConfig().setProfile(tempDir.toString());
        when(dictService.selectDictDataByDictType(eq("agreement_status")))
            .thenReturn(List.of(dict("监造协议已签订", "0"), dict("监造协议待签订", "1")));
        when(dictService.selectDictDataByDictType(eq("supervisor_party")))
            .thenReturn(List.of(dict("监理方A", "0")));
        SysMenu menu = new SysMenu();
        menu.setMenuId(100L);
        menu.setMenuType("C");
        menu.setPerms("basicSettings:supervisionAgreement:list");
        when(menuMapper.selectMenuList(any())).thenReturn(List.of(menu));
        when(sysUserMapper.selectUserList(any())).thenReturn(List.of());
    }

    @Test
    void importTemplateResponseUsesBusinessTemplateName()
    {
        MockHttpServletResponse response = new MockHttpServletResponse();

        new ExcelUtil<>(SfSupervisionAgreement.class).importTemplateExcel(response, "监造协议台账");

        assertTrue(response.getHeader("Content-Disposition").contains(encodedTemplateName("监造协议台账")));
        try (Workbook workbook = WorkbookFactory.create(new java.io.ByteArrayInputStream(response.getContentAsByteArray())))
        {
            org.apache.poi.ss.usermodel.Row header = workbook.getSheet("监造协议台账").getRow(0);
            assertCommentContains(header, 0, "必填");
            assertCommentContains(header, 1, "yyyy-MM-dd");
            assertCommentContains(header, 3, "模板下拉值");
            assertCommentContains(header, 5, "系统用户");
            assertCommentContains(header, 9, "不能小于0");
        }
        catch (Exception e)
        {
            throw new AssertionError(e);
        }
    }

    @Test
    void commonExcelImportTemplatesWriteHeaderComments()
    {
        MockHttpServletResponse userResponse = new MockHttpServletResponse();
        ExcelUtil<SysUser> userUtil = new ExcelUtil<>(SysUser.class);
        userUtil.showColumn("userName", "nickName", "sex", "roleName", "phonenumber", "email",
            "userType", "companyName", "deptName", "activeFlag");

        userUtil.importTemplateExcel(userResponse, "用户数据");

        try (Workbook workbook = WorkbookFactory.create(new java.io.ByteArrayInputStream(userResponse.getContentAsByteArray())))
        {
            org.apache.poi.ss.usermodel.Row header = workbook.getSheet("用户数据").getRow(0);
            assertCommentContains(header, 0, "必填");
            assertCommentContains(header, 2, "男、女、未知");
            assertCommentContains(header, 3, "角色管理");
            assertCommentContains(header, 8, "部门管理");
        }
        catch (Exception e)
        {
            throw new AssertionError(e);
        }

        MockHttpServletResponse roleResponse = new MockHttpServletResponse();
        ExcelUtil<SysRole> roleUtil = new ExcelUtil<>(SysRole.class);
        roleUtil.showColumn("roleName", "remark", "status");

        roleUtil.importTemplateExcel(roleResponse, "角色数据");

        try (Workbook workbook = WorkbookFactory.create(new java.io.ByteArrayInputStream(roleResponse.getContentAsByteArray())))
        {
            org.apache.poi.ss.usermodel.Row header = workbook.getSheet("角色数据").getRow(0);
            assertCommentContains(header, 0, "必填");
            assertNull(header.getCell(1).getCellComment());
            assertCommentContains(header, 2, "启用、停用");
        }
        catch (Exception e)
        {
            throw new AssertionError(e);
        }
    }

    @Test
    void metaExposesOnlyBusinessDictionaryTypes()
    {
        Map<String, Object> meta = service.selectSupervisionAgreementMeta();
        Map<?, ?> dictTypes = (Map<?, ?>) meta.get("dictTypes");

        assertEquals(2, dictTypes.size());
        assertEquals("agreement_status", dictTypes.get("agreementStatus"));
        assertEquals("supervisor_party", dictTypes.get("supervisorParty"));
        assertEquals(100L, meta.get("menuId"));
    }

    @Test
    void manualAddIgnoresDeletedHistoryAndInsertsNewRecord()
    {
        when(mapper.insertSupervisionAgreement(org.mockito.ArgumentMatchers.any())).thenReturn(1);

        SfSupervisionAgreement input = inputAgreement();
        input.setSupervisorParty("监理方A");
        input.setCreateBy("tester");
        assertEquals(1, service.insertSupervisionAgreement(input));

        verify(mapper).selectSupervisionAgreementByBusinessKey("GJ-001", "项目A");
        assertEquals("0", input.getSupervisorParty());
        verify(mapper).insertSupervisionAgreement(input);
    }

    @Test
    void importIgnoresDeletedHistoryAndCountsNewRecordAsInsert()
    {
        when(mapper.insertSupervisionAgreement(org.mockito.ArgumentMatchers.any())).thenReturn(1);

        Map<String, Object> result =
            service.importSupervisionAgreement(List.of(inputAgreement()), true, "tester");

        assertEquals(1, result.get("success"));
        assertEquals(1, result.get("inserted"));
        assertEquals(0, result.get("updated"));
        verify(mapper).selectSupervisionAgreementByBusinessKey("GJ-001", "项目A");
        verify(mapper).insertSupervisionAgreement(org.mockito.ArgumentMatchers.any());
        verify(mapper, never()).updateSupervisionAgreement(any());
    }

    @Test
    void importWithoutOverwriteRejectsExistingCompositeKeyAndWritesNothing()
    {
        SfSupervisionAgreement existed = inputAgreement();
        existed.setAgreementId(9L);
        existed.setDelFlag("0");
        when(mapper.selectSupervisionAgreementByBusinessKey("GJ-001", "项目A"))
            .thenReturn(existed);

        Map<String, Object> result =
            service.importSupervisionAgreement(List.of(inputAgreement()), false, "tester");

        assertEquals(1, result.get("failed"));
        assertEquals(0, result.get("success"));
        verify(mapper, never()).insertSupervisionAgreement(any());
        verify(mapper, never()).updateSupervisionAgreement(any());
    }

    @Test
    void importErrorWorkbookContainsDetailSheet() throws Exception
    {
        byte[] workbookBytes;
        try (XSSFWorkbook workbook = new XSSFWorkbook())
        {
            org.apache.poi.ss.usermodel.Sheet sheet = workbook.createSheet("监造协议台账");
            sheet.createRow(0).createCell(1).setCellValue("项目名称");
            sheet.createRow(1).createCell(1).setCellValue("项目A");
            workbook.createSheet("导入错误明细");
            try (java.io.ByteArrayOutputStream output = new java.io.ByteArrayOutputStream())
            {
                workbook.write(output);
                workbookBytes = output.toByteArray();
            }
        }

        String fileName = ExcelImportErrorFileUtils.markAndSave(workbookBytes, "监造协议台账.xlsx", List.of(),
            new ImportSummary(1, 0, 1, 0, null),
            List.of(new ErrorDetail("监造协议台账", 2, "项目名称", 2,
                "厂内工号及容量和项目名称已存在")));

        try (Workbook workbook = WorkbookFactory.create(tempDir.resolve("download").resolve(fileName).toFile()))
        {
            assertEquals(-1, workbook.getSheetIndex("导入错误明细"));
            assertTrue(workbook.getSheetIndex("导入错误标注") >= 0);
            assertEquals("厂内工号及容量和项目名称已存在",
                workbook.getSheet("导入错误标注").getRow(1).getCell(3).getStringCellValue());
            XSSFCellStyle style = (XSSFCellStyle) workbook.getSheet("监造协议台账").getRow(1)
                .getCell(1).getCellStyle();
            assertArrayEquals(new byte[] {(byte) 0xFF, (byte) 0xF5, (byte) 0x66},
                style.getFillForegroundXSSFColor().getRGB());
        }
    }

    @Test
    void importWithOverwriteUpdatesExistingActiveRecord()
    {
        SfSupervisionAgreement existed = inputAgreement();
        existed.setAgreementId(9L);
        existed.setDelFlag("0");
        when(mapper.selectSupervisionAgreementByBusinessKey("GJ-001", "项目A"))
            .thenReturn(existed);
        SfSupervisionAgreement input = inputAgreement();

        Map<String, Object> result =
            service.importSupervisionAgreement(List.of(input), true, "tester");

        assertEquals(1, result.get("success"));
        assertEquals(0, result.get("inserted"));
        assertEquals(1, result.get("updated"));
        assertEquals(9L, input.getAgreementId());
        verify(mapper, never()).insertSupervisionAgreement(any());
        verify(mapper).updateSupervisionAgreement(input);
    }

    @Test
    void importRejectsCompositeKeysThatOnlyDifferByCase()
    {
        SfSupervisionAgreement first = inputAgreement();
        first.setFactoryJobNoCapacity("GJ-CASE");
        first.setProjectName("Project-A");
        SfSupervisionAgreement second = inputAgreement();
        second.setFactoryJobNoCapacity("gj-case");
        second.setProjectName("project-a");

        Map<String, Object> result =
            service.importSupervisionAgreement(List.of(first, second), true, "tester");

        assertEquals(2, result.get("failed"));
        assertEquals(0, result.get("success"));
        verify(mapper, never()).insertSupervisionAgreement(any());
    }

    @Test
    void manualAddUsesFixedDefaultsAndKeepsAgreementStatusNull()
    {
        when(mapper.insertSupervisionAgreement(org.mockito.ArgumentMatchers.any())).thenReturn(1);

        SfSupervisionAgreement input = new SfSupervisionAgreement();
        input.setFactoryJobNoCapacity("GJ-002");
        input.setProjectName("项目B");
        input.setCreateBy("tester");
        assertEquals(1, service.insertSupervisionAgreement(input));

        ArgumentCaptor<SfSupervisionAgreement> captor = ArgumentCaptor.forClass(SfSupervisionAgreement.class);
        verify(mapper).insertSupervisionAgreement(captor.capture());
        assertNull(captor.getValue().getAgreementStatus());
        assertEquals("0", captor.getValue().getDecomposeStatus());
        assertEquals(0, captor.getValue().getHasAbWitness());
    }

    @Test
    void manualAddAcceptsNumericAgreementStatus()
    {
        when(mapper.insertSupervisionAgreement(org.mockito.ArgumentMatchers.any())).thenReturn(1);
        SfSupervisionAgreement input = inputAgreement();
        input.setAgreementStatus(1);

        assertEquals(1, service.insertSupervisionAgreement(input));
        assertEquals(1, input.getAgreementStatus());
    }

    @Test
    void manualAddRejectsStringAgreementStatusDictionaryValue()
    {
        when(dictService.selectDictDataByDictType(eq("agreement_status")))
            .thenReturn(List.of(dict("监造协议待签订", "监造协议待签订")));
        SfSupervisionAgreement input = inputAgreement();
        input.setAgreementStatus(1);

        ServiceException error = assertThrows(ServiceException.class,
            () -> service.insertSupervisionAgreement(input));

        assertEquals("签订情况字典项[监造协议待签订]存储值必须为数字编码", error.getMessage());
    }

    @Test
    void agreementRiskMatchesNumericDictionaryValue()
    {
        SfSupervisionAgreement stored = inputAgreement();
        stored.setAgreementId(9L);
        stored.setAgreementStatus(1);
        stored.setSupervisorParty("监理方A");
        when(mapper.selectSupervisionAgreementByBusinessKeys(any())).thenReturn(List.of(stored));
        when(dictService.selectDictDataByDictType(eq("sf_agreement_risk_status")))
            .thenReturn(List.of(dict("监造协议待签订", "1")));

        List<Map<String, Object>> risks = service.selectAgreementRisks(List.of(inputAgreement()));

        assertEquals(1, risks.size());
        assertTrue((Boolean) risks.get(0).get("risk"));
        assertEquals("协议未完成签订", risks.get(0).get("riskReason"));
    }

    @Test
    void manualAddRejectsInvalidDecomposeStatus()
    {
        SfSupervisionAgreement input = inputAgreement();
        input.setDecomposeStatus("3");

        ServiceException error = assertThrows(ServiceException.class,
            () -> service.insertSupervisionAgreement(input));

        assertEquals("见证计划分解情况只能为0、1或2", error.getMessage());
    }

    @Test
    void manualAddRejectsInvalidHasAbWitness()
    {
        SfSupervisionAgreement input = inputAgreement();
        input.setHasAbWitness(2);

        ServiceException error = assertThrows(ServiceException.class,
            () -> service.insertSupervisionAgreement(input));

        assertEquals("含A、B类见证点只能为0或1", error.getMessage());
    }

    @Test
    void manualAddRejectsForgedAttachmentExtension()
    {
        SfSupervisionAgreement input = inputAgreement();
        input.setAttachmentJson("""
            [{"name":"协议.pdf","originalFilename":"协议.pdf","fileName":"/profile/upload/协议.exe"}]
            """);

        ServiceException error = assertThrows(ServiceException.class,
            () -> service.insertSupervisionAgreement(input));

        assertEquals("附件[协议.pdf]显示类型与服务器文件类型不一致", error.getMessage());
    }

    @Test
    void attachmentUploadAcceptsTenMbAndRejectsLargerFile()
    {
        MultipartFile boundaryFile = mock(MultipartFile.class);
        when(boundaryFile.isEmpty()).thenReturn(false);
        when(boundaryFile.getOriginalFilename()).thenReturn("协议.pdf");
        when(boundaryFile.getSize()).thenReturn(TEN_MB);
        assertDoesNotThrow(() -> service.validateAttachmentFile(boundaryFile));

        MultipartFile oversizedFile = mock(MultipartFile.class);
        when(oversizedFile.isEmpty()).thenReturn(false);
        when(oversizedFile.getOriginalFilename()).thenReturn("协议.pdf");
        when(oversizedFile.getSize()).thenReturn(TEN_MB + 1);
        ServiceException error = assertThrows(ServiceException.class,
            () -> service.validateAttachmentFile(oversizedFile));
        assertEquals("单个附件不能超过10MB", error.getMessage());
    }

    @Test
    void manualAddRejectsMoreThanTwentyAttachments()
    {
        SfSupervisionAgreement input = inputAgreement();
        input.setAttachmentJson(IntStream.range(0, 21)
            .mapToObj(index -> "{\"name\":\"协议" + index + ".pdf\"}")
            .collect(Collectors.joining(",", "[", "]")));

        ServiceException error = assertThrows(ServiceException.class,
            () -> service.insertSupervisionAgreement(input));

        assertEquals("每条台账最多上传20个附件", error.getMessage());
    }

    @Test
    void manualAddUsesRealFileSizeForTotalLimit() throws Exception
    {
        Path uploadDir = Files.createDirectories(tempDir.resolve("upload"));
        Path attachment = uploadDir.resolve("ten-megabytes.pdf");
        try (SeekableByteChannel channel = Files.newByteChannel(attachment,
            StandardOpenOption.CREATE, StandardOpenOption.WRITE))
        {
            channel.position(TEN_MB - 1);
            channel.write(ByteBuffer.wrap(new byte[] { 0 }));
        }
        String attachmentJson =
            "{\"name\":\"协议.pdf\",\"originalFilename\":\"协议.pdf\","
                + "\"fileName\":\"/profile/upload/ten-megabytes.pdf\",\"size\":1}";
        SfSupervisionAgreement input = inputAgreement();
        input.setAttachmentJson(IntStream.range(0, 11)
            .mapToObj(index -> attachmentJson)
            .collect(Collectors.joining(",", "[", "]")));

        ServiceException error = assertThrows(ServiceException.class,
            () -> service.insertSupervisionAgreement(input));

        assertEquals("协议附件总大小不能超过100MB", error.getMessage());
    }

    @Test
    void manualAddRejectsAttachmentOutsideUploadRoot()
    {
        SfSupervisionAgreement input = inputAgreement();
        input.setAttachmentJson("""
            [{"name":"协议.pdf","originalFilename":"协议.pdf",
              "fileName":"/profile/download/协议.pdf","size":1}]
            """);

        ServiceException error = assertThrows(ServiceException.class,
            () -> service.insertSupervisionAgreement(input));

        assertEquals("协议附件服务器文件不存在或路径非法", error.getMessage());
    }

    private SfSupervisionAgreement inputAgreement()
    {
        SfSupervisionAgreement agreement = new SfSupervisionAgreement();
        agreement.setFactoryJobNoCapacity("GJ-001");
        agreement.setProjectName("项目A");
        agreement.setDecomposeStatus("0");
        agreement.setHasAbWitness(0);
        agreement.setRemindStatus("0");
        return agreement;
    }

    private SfDictData dict(String label, String value)
    {
        SfDictData dict = new SfDictData();
        dict.setDictLabel(label);
        dict.setDictValue(value);
        dict.setIsDefault(0);
        dict.setStatus("0");
        return dict;
    }

    private void setField(String name, Object value) throws Exception
    {
        Field field = SfSupervisionAgreementServiceImpl.class.getDeclaredField(name);
        field.setAccessible(true);
        field.set(service, value);
    }

    private String encodedTemplateName(String businessName)
    {
        return URLEncoder.encode(businessName + "_导入模板_" + DateUtils.dateTime() + ".xlsx", StandardCharsets.UTF_8)
            .replace("+", "%20");
    }

    private void assertCommentContains(org.apache.poi.ss.usermodel.Row header, int columnIndex, String expected)
    {
        assertTrue(header.getCell(columnIndex).getCellComment().getString().getString().contains(expected));
    }
}
