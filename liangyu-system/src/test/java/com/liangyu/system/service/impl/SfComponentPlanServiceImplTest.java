package com.liangyu.system.service.impl;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.io.ByteArrayOutputStream;
import java.io.ByteArrayInputStream;
import java.lang.reflect.Field;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Date;
import java.util.List;
import java.util.Map;
import org.apache.poi.hssf.usermodel.HSSFWorkbook;
import org.apache.poi.ss.usermodel.CellStyle;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.ss.usermodel.WorkbookFactory;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.ArgumentCaptor;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.mock.web.MockHttpServletResponse;
import com.liangyu.common.exception.ServiceException;
import com.liangyu.common.config.LiangYuConfig;
import com.liangyu.common.utils.DateUtils;
import com.liangyu.system.domain.SfComponentPlan;
import com.liangyu.system.domain.SfComponentPlanDetail;
import com.liangyu.system.domain.SfDictData;
import com.liangyu.system.domain.vo.SfComponentPlanExportRequest;
import com.liangyu.system.mapper.SfComponentPlanMapper;
import com.liangyu.system.service.ISfDictDataService;

/**
 * 部套件计划软删除恢复和工区字典值回归测试。
 *
 * 功能职责：验证导入恢复原计划/明细ID，并确保 label/value 输入统一保存字典 value。
 * 输入：内存 Excel、模拟 Mapper 和 work_area 字典。
 * 输出：恢复调用、保存字段和导入统计断言。
 * 约束：不连接数据库；错误文件仅写入 JUnit 临时目录并在测试结束后清理。
 */
class SfComponentPlanServiceImplTest
{
    private SfComponentPlanServiceImpl service;

    private SfComponentPlanMapper mapper;
    private org.springframework.transaction.PlatformTransactionManager transactionManager;

    @TempDir
    Path tempDirectory;

    private String originalProfile;

    @BeforeEach
    void setUp() throws Exception
    {
        originalProfile = LiangYuConfig.getProfile();
        new LiangYuConfig().setProfile(tempDirectory.toString());
        service = new SfComponentPlanServiceImpl();
        mapper = mock(SfComponentPlanMapper.class);
        ISfDictDataService dictService = mock(ISfDictDataService.class);
        setField("componentPlanMapper", mapper);
        setField("dictDataService", dictService);
        transactionManager = mock(org.springframework.transaction.PlatformTransactionManager.class);
        when(transactionManager.getTransaction(any())).thenAnswer(invocation -> new org.springframework.transaction.support.SimpleTransactionStatus());
        setField("transactionManager", transactionManager);
        SfImportTemplateService templates = new SfImportTemplateService();
        org.springframework.test.util.ReflectionTestUtils.setField(templates, "menuMapper", mock(com.liangyu.system.mapper.SysMenuMapper.class));
        org.springframework.test.util.ReflectionTestUtils.setField(templates, "dictDataService", dictService);
        setField("importTemplateService", templates);
        when(dictService.selectDictDataByDictType("work_area"))
            .thenReturn(List.of(dict("试装", "1"), dict("线圈", "2")));
        when(dictService.selectDictDataByDictType("plan_process"))
            .thenReturn(List.of(dict("下料", "cut")));
        when(mapper.insertComponentPlanDetail(any())).thenReturn(1);
        when(mapper.restoreComponentPlanDetail(any())).thenReturn(1);
    }

    @org.junit.jupiter.api.AfterEach
    void restoreProfile()
    {
        new LiangYuConfig().setProfile(originalProfile);
    }

    @Test
    void importReturnsErrorFileForInvalidProcess() throws Exception
    {
        Map<String, Object> result = service.importComponentPlan(excel("未知工序"), "2026-08", false, "tester");

        String errorFileName = (String) result.get("errorFileName");
        assertEquals(0, result.get("success"));
        assertEquals(1, result.get("errorCount"));
        assertEquals("row_marked", result.get("errorWorkbookMode"));
        assertTrue(errorFileName != null && !errorFileName.isBlank());
        Path errorFile = tempDirectory.resolve("download").resolve(errorFileName);
        assertTrue(Files.exists(errorFile));
        try (java.io.InputStream inputStream = Files.newInputStream(errorFile);
            Workbook errorWorkbook = WorkbookFactory.create(inputStream))
        {
            Sheet errorSheet = errorWorkbook.getSheet("部套件计划");
            assertTrue(errorSheet.getRow(1).getCell(7).getStringCellValue().contains("工序[未知工序]"));
        }
    }

    @Test
    void importRestoresDeletedPlanAndDetailWithOriginalIds() throws Exception
    {
        SfComponentPlan plan = new SfComponentPlan();
        plan.setPlanId(7L);
        plan.setPlanMonth("2026-08");
        plan.setDelFlag("2");
        when(mapper.selectComponentPlanByMonthForRestore("2026-08")).thenReturn(plan);

        SfComponentPlanDetail existed = new SfComponentPlanDetail();
        existed.setDetailId(11L);
        existed.setDelFlag("2");
        when(mapper.selectComponentPlanDetailByUniqueKeyForRestore(any())).thenReturn(existed);

        Map<String, Object> result = service.importComponentPlan(excel(), "2026-08", false, "tester");

        assertEquals(1, result.get("success"));
        verify(mapper).restoreComponentPlan(7L, "component.xlsx", "tester");
        ArgumentCaptor<SfComponentPlanDetail> captor = ArgumentCaptor.forClass(SfComponentPlanDetail.class);
        verify(mapper).restoreComponentPlanDetail(captor.capture());
        assertEquals(11L, captor.getValue().getDetailId());
        assertEquals("1", captor.getValue().getWorkArea());
        assertEquals("cut", captor.getValue().getProcessValue());
        verify(mapper, never()).insertComponentPlanDetail(any());
    }

    @Test
    void importAcceptsLocalizedBuiltinDateFormat() throws Exception
    {
        when(mapper.selectComponentPlanByMonthForRestore("2027-10")).thenReturn(plan(7L, "2027-10"));

        Map<String, Object> result = service.importComponentPlan(localizedDateExcel(), "2027-10", false, "tester");

        assertEquals(1, result.get("success"));
        ArgumentCaptor<SfComponentPlanDetail> captor = ArgumentCaptor.forClass(SfComponentPlanDetail.class);
        verify(mapper).insertComponentPlanDetail(captor.capture());
        assertEquals("2027-10-08", DateUtils.dateTime(captor.getValue().getStartDate()));
        assertEquals("2027-10-09", DateUtils.dateTime(captor.getValue().getFinishDate()));
    }

    @Test
    void importUsesReferenceDrawingAndStartDateForFileDuplicateDetection() throws Exception
    {
        when(mapper.selectComponentPlanByMonthForRestore("2026-08")).thenReturn(plan(7L, "2026-08"));

        Map<String, Object> result = service.importComponentPlan(uniqueKeyExcel(false), "2026-08", false, "tester");

        assertEquals(3, result.get("success"));
        assertEquals(0, result.get("errorCount"));
        verify(mapper, times(3)).insertComponentPlanDetail(any());
    }

    @Test
    void importRejectsExactDuplicateUsingNewUniqueKey() throws Exception
    {
        when(mapper.selectComponentPlanByMonthForRestore("2026-08")).thenReturn(plan(7L, "2026-08"));

        Map<String, Object> result = service.importComponentPlan(uniqueKeyExcel(true), "2026-08", false, "tester");

        assertEquals(0, result.get("success"));
        assertEquals(1, result.get("errorCount"));
        assertTrue(result.get("errors").toString().contains("参考图号[CT-001]"));
        assertTrue(result.get("errors").toString().contains("开工日期[2026-08-01]"));
        verify(mapper, never()).insertComponentPlanDetail(any());
    }

    @Test
    void replaceImportReportsDatabaseCollationDuplicateInsteadOfCountingFalseSuccess() throws Exception
    {
        SfComponentPlan plan = plan(7L, "2026-08");
        plan.setDelFlag("0");
        when(mapper.selectComponentPlanByMonthForRestore("2026-08")).thenReturn(plan);
        SfComponentPlanDetail deleted = new SfComponentPlanDetail();
        deleted.setDetailId(11L);
        deleted.setDelFlag("2");
        SfComponentPlanDetail active = new SfComponentPlanDetail();
        active.setDetailId(11L);
        active.setDelFlag("0");
        when(mapper.selectComponentPlanDetailByUniqueKeyForRestore(any())).thenReturn(deleted, active);

        Map<String, Object> result = service.importComponentPlan(
            collationEquivalentExcel(), "2026-08", true, "tester");

        assertEquals(0, result.get("success"));
        assertEquals(0, result.get("skipped"));
        verify(transactionManager).rollback(any());
        verify(transactionManager, never()).commit(any());
        assertEquals(1, result.get("errorCount"));
        assertTrue(result.get("errors").toString().contains("参考图号[CT-001]"));
        verify(mapper, times(1)).restoreComponentPlanDetail(any());
        verify(mapper, never()).insertComponentPlanDetail(any());
    }

    @Test
    void replaceImportDoesNotCountZeroRowRestoreAsSuccess() throws Exception
    {
        SfComponentPlan plan = plan(7L, "2026-08");
        plan.setDelFlag("0");
        when(mapper.selectComponentPlanByMonthForRestore("2026-08")).thenReturn(plan);
        SfComponentPlanDetail deleted = new SfComponentPlanDetail();
        deleted.setDetailId(11L);
        deleted.setDelFlag("2");
        when(mapper.selectComponentPlanDetailByUniqueKeyForRestore(any())).thenReturn(deleted);
        when(mapper.restoreComponentPlanDetail(any())).thenReturn(0);

        Map<String, Object> result = service.importComponentPlan(excel(), "2026-08", true, "tester");

        assertEquals(0, result.get("success"));
        assertEquals(0, result.get("skipped"));
        verify(transactionManager).rollback(any());
        assertEquals(1, result.get("errorCount"));
        assertTrue(result.get("errors").toString().contains("明细状态已变化，请重新导入"));
        verify(mapper, times(1)).restoreComponentPlanDetail(any());
        verify(mapper, never()).insertComponentPlanDetail(any());
    }

    @Test
    void updateDetailAcceptsLabelAndStoresValue()
    {
        SfComponentPlanDetail oldDetail = detail();
        oldDetail.setDetailId(12L);
        oldDetail.setPlanId(7L);
        when(mapper.selectComponentPlanDetailById(12L)).thenReturn(oldDetail);
        when(mapper.selectComponentPlanDetailByUniqueKeyForRestore(any())).thenReturn(null);

        SfComponentPlanDetail changed = detail();
        changed.setDetailId(12L);
        changed.setWorkArea("试装");
        service.updateComponentPlanDetail(changed, "tester");

        ArgumentCaptor<SfComponentPlanDetail> captor = ArgumentCaptor.forClass(SfComponentPlanDetail.class);
        verify(mapper).updateComponentPlanDetail(captor.capture());
        assertEquals("1", captor.getValue().getWorkArea());
        assertEquals("cut", captor.getValue().getProcessValue());
        assertEquals("下料", captor.getValue().getProcessName());
        assertEquals("00:00:00", DateUtils.parseDateToStr("HH:mm:ss", captor.getValue().getStartDate()));
    }

    @Test
    void updateDetailRejectsUnknownProcess()
    {
        SfComponentPlanDetail oldDetail = detail();
        oldDetail.setDetailId(12L);
        oldDetail.setPlanId(7L);
        when(mapper.selectComponentPlanDetailById(12L)).thenReturn(oldDetail);

        SfComponentPlanDetail changed = detail();
        changed.setDetailId(12L);
        changed.setProcessName("未知工序");

        assertThrows(ServiceException.class, () -> service.updateComponentPlanDetail(changed, "tester"));
    }

    @Test
    void importRejectsInvalidPlanMonthFormat() throws Exception
    {
        assertThrows(
            ServiceException.class,
            () -> service.importComponentPlan(excel(), "2026/08", false, "tester"));

        verify(mapper, never()).insertComponentPlanDetail(any());
    }

    @Test
    void exportMergesCompatibleSingleAndMultiplePlanIdsIntoOneWorkbook() throws Exception
    {
        when(mapper.selectComponentPlanById(1L)).thenReturn(plan(1L, "2026-08"));
        when(mapper.selectComponentPlanById(2L)).thenReturn(plan(2L, "2026-09"));
        when(mapper.selectComponentPlanDetailList(any(SfComponentPlanDetail.class))).thenAnswer(invocation -> {
            SfComponentPlanDetail query = invocation.getArgument(0);
            return List.of(exportDetail(query.getPlanId(), "GJ-00" + query.getPlanId()));
        });
        SfComponentPlanExportRequest request = new SfComponentPlanExportRequest();
        request.setPlanId(1L);
        request.setPlanIds(new Long[] {2L, 1L});
        MockHttpServletResponse response = new MockHttpServletResponse();

        service.exportComponentPlan(response, request);

        verify(mapper).selectComponentPlanById(1L);
        verify(mapper).selectComponentPlanById(2L);
        assertTrue(response.getHeader("Content-Disposition").contains("attachment"));
        try (Workbook workbook = WorkbookFactory.create(new ByteArrayInputStream(response.getContentAsByteArray())))
        {
            Sheet sheet = workbook.getSheet("部套件计划明细");
            assertEquals("部套件计划ID", sheet.getRow(0).getCell(0).getStringCellValue());
            assertEquals("计划年月", sheet.getRow(0).getCell(1).getStringCellValue());
            assertEquals(3, sheet.getPhysicalNumberOfRows());
            assertEquals(1D, sheet.getRow(1).getCell(0).getNumericCellValue());
            assertEquals("2026-08", sheet.getRow(1).getCell(1).getStringCellValue());
            assertEquals(2D, sheet.getRow(2).getCell(0).getNumericCellValue());
            assertEquals("试装", sheet.getRow(2).getCell(8).getStringCellValue());
        }
    }

    @Test
    void importTemplateResponseUsesBusinessTemplateName()
    {
        MockHttpServletResponse response = new MockHttpServletResponse();

        service.writeImportTemplate(response);

        assertTrue(response.getHeader("Content-Disposition").contains(encodedTemplateName("部套件计划")));
        try (Workbook workbook = WorkbookFactory.create(new ByteArrayInputStream(response.getContentAsByteArray())))
        {
            Row header = workbook.getSheet("部套件计划").getRow(0);
            assertEquals("工号", header.getCell(0).getStringCellValue());
            assertEquals("参考图号", header.getCell(1).getStringCellValue());
            assertEquals("名称", header.getCell(2).getStringCellValue());
            assertEquals("工序简述", header.getCell(3).getStringCellValue());
            assertCommentContains(header, 0, "必填");
            assertCommentContains(header, 1, "必填");
            assertCommentContains(header, 3, "系统维护");
            assertCommentContains(header, 4, "yyyy-MM-dd");
            assertCommentContains(header, 6, "系统维护");
        }
        catch (Exception e)
        {
            throw new AssertionError(e);
        }
    }

    @Test
    void exportAllUsesCurrentFiltersAndSortWithoutPaging() throws Exception
    {
        SfComponentPlan earlier = plan(8L, "2026-08");
        SfComponentPlan later = plan(9L, "2026-09");
        when(mapper.selectComponentPlanList(any(SfComponentPlan.class))).thenReturn(List.of(later, earlier));
        when(mapper.selectComponentPlanDetailList(any(SfComponentPlanDetail.class))).thenAnswer(invocation -> {
            SfComponentPlanDetail query = invocation.getArgument(0);
            return List.of(exportDetail(query.getPlanId(), "GJ-00" + query.getPlanId()));
        });
        SfComponentPlanExportRequest request = new SfComponentPlanExportRequest();
        request.setAll(true);
        request.setPlanMonth("2026-08");
        request.setSourceFileName("计划来源.xlsx");
        request.setRemark("重点计划");
        request.setFilter("部套件");
        request.setOrderByColumn("planMonth");
        request.setIsAsc("ascending");
        MockHttpServletResponse response = new MockHttpServletResponse();

        service.exportComponentPlan(response, request);

        ArgumentCaptor<SfComponentPlan> queryCaptor = ArgumentCaptor.forClass(SfComponentPlan.class);
        verify(mapper).selectComponentPlanList(queryCaptor.capture());
        assertEquals("2026-08", queryCaptor.getValue().getPlanMonth());
        assertEquals("计划来源.xlsx", queryCaptor.getValue().getSourceFileName());
        assertEquals("重点计划", queryCaptor.getValue().getRemark());
        assertEquals("部套件", queryCaptor.getValue().getFilter());
        try (Workbook workbook = WorkbookFactory.create(new ByteArrayInputStream(response.getContentAsByteArray())))
        {
            Sheet sheet = workbook.getSheet("部套件计划明细");
            assertEquals(8D, sheet.getRow(1).getCell(0).getNumericCellValue());
            assertEquals(9D, sheet.getRow(2).getCell(0).getNumericCellValue());
        }
    }

    @Test
    void exportSelectedFailsAtomicallyWhenAnyPlanIdIsMissing()
    {
        when(mapper.selectComponentPlanById(7L)).thenReturn(plan(7L, "2026-08"));
        SfComponentPlanExportRequest request = new SfComponentPlanExportRequest();
        request.setPlanIds(new Long[] {7L, 9L});
        MockHttpServletResponse response = new MockHttpServletResponse();

        ServiceException error = assertThrows(ServiceException.class,
            () -> service.exportComponentPlan(response, request));

        assertTrue(error.getMessage().contains("9"));
        assertEquals(0, response.getContentAsByteArray().length);
        verify(mapper, never()).selectComponentPlanDetailList(any(SfComponentPlanDetail.class));
    }

    @Test
    void exportSelectedRejectsDuplicatePlanIds()
    {
        SfComponentPlanExportRequest request = new SfComponentPlanExportRequest();
        request.setPlanIds(new Long[] {7L, 7L});

        ServiceException error = assertThrows(ServiceException.class,
            () -> service.exportComponentPlan(new MockHttpServletResponse(), request));

        assertTrue(error.getMessage().contains("重复"));
        verify(mapper, never()).selectComponentPlanById(any());
    }

    @Test
    void exportRejectsEmptySelection()
    {
        assertThrows(ServiceException.class,
            () -> service.exportComponentPlan(new MockHttpServletResponse(), new SfComponentPlanExportRequest()));
    }

    private SfComponentPlanDetail detail()
    {
        SfComponentPlanDetail detail = new SfComponentPlanDetail();
        detail.setJobNo("GJ-001");
        detail.setRefDrawingNo("CT-001");
        detail.setComponentName("部套A");
        detail.setProcessName("下料");
        detail.setStartDate(new Date());
        detail.setFinishDate(new Date());
        detail.setWorkArea("1");
        return detail;
    }

    private SfComponentPlan plan(Long planId, String planMonth)
    {
        SfComponentPlan plan = new SfComponentPlan();
        plan.setPlanId(planId);
        plan.setPlanMonth(planMonth);
        return plan;
    }

    private SfComponentPlanDetail exportDetail(Long planId, String jobNo)
    {
        SfComponentPlanDetail detail = detail();
        detail.setPlanId(planId);
        detail.setJobNo(jobNo);
        return detail;
    }

    private SfDictData dict(String label, String value)
    {
        SfDictData dict = new SfDictData();
        dict.setDictLabel(label);
        dict.setDictValue(value);
        dict.setStatus("0");
        return dict;
    }

    private MockMultipartFile excel() throws Exception
    {
        return excel("下料");
    }

    private MockMultipartFile excel(String processName) throws Exception
    {
        ByteArrayOutputStream output = new ByteArrayOutputStream();
        try (Workbook workbook = new XSSFWorkbook())
        {
            Sheet sheet = workbook.createSheet("部套件计划");
            Row header = sheet.createRow(0);
            String[] headers = {"工号", "参考图号", "名称", "工序简述", "开工日期", "完工日期", "工区"};
            for (int i = 0; i < headers.length; i++)
            {
                header.createCell(i).setCellValue(headers[i]);
            }
            Row row = sheet.createRow(1);
            row.createCell(0).setCellValue("GJ-001");
            row.createCell(1).setCellValue("CT-001");
            row.createCell(2).setCellValue("部套A");
            row.createCell(3).setCellValue(processName);
            org.apache.poi.ss.usermodel.CellStyle dateStyle = workbook.createCellStyle();
            dateStyle.setDataFormat(workbook.getCreationHelper().createDataFormat().getFormat("yyyy-MM-dd"));
            row.createCell(4).setCellValue(java.sql.Date.valueOf("2026-08-01"));
            row.getCell(4).setCellStyle(dateStyle);
            row.createCell(5).setCellValue(java.sql.Date.valueOf("2026-08-05"));
            row.getCell(5).setCellStyle(dateStyle);
            row.createCell(6).setCellValue("试装");
            workbook.write(output);
        }
        return new MockMultipartFile("file", "component.xlsx",
            "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet", output.toByteArray());
    }

    /**
     * 构造仅工号大小写不同的两行，用于模拟数据库不区分大小写的唯一键冲突。
     *
     * @return 内存 Excel 文件
     */
    private MockMultipartFile collationEquivalentExcel() throws Exception
    {
        ByteArrayOutputStream output = new ByteArrayOutputStream();
        try (Workbook workbook = new XSSFWorkbook())
        {
            Sheet sheet = workbook.createSheet("部套件计划");
            Row header = sheet.createRow(0);
            String[] headers = {"工号", "参考图号", "名称", "工序简述", "开工日期", "完工日期", "工区"};
            for (int i = 0; i < headers.length; i++)
            {
                header.createCell(i).setCellValue(headers[i]);
            }
            CellStyle dateStyle = workbook.createCellStyle();
            dateStyle.setDataFormat(workbook.getCreationHelper().createDataFormat().getFormat("yyyy-MM-dd"));
            appendUniqueKeyRow(sheet, 1, "GJ-001", "CT-001", "2026-08-01", dateStyle);
            appendUniqueKeyRow(sheet, 2, "gj-001", "CT-001", "2026-08-01", dateStyle);
            workbook.write(output);
        }
        return new MockMultipartFile("file", "component-collation.xlsx",
            "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet", output.toByteArray());
    }

    /**
     * 构造新判重口径测试文件。
     *
     * @param exactDuplicate true 时第二行与第一行完全重复；false 时分别改变参考图号和开工日期
     * @return 内存 Excel 文件
     */
    private MockMultipartFile uniqueKeyExcel(boolean exactDuplicate) throws Exception
    {
        ByteArrayOutputStream output = new ByteArrayOutputStream();
        try (Workbook workbook = new XSSFWorkbook())
        {
            Sheet sheet = workbook.createSheet("部套件计划");
            Row header = sheet.createRow(0);
            String[] headers = {"工号", "参考图号", "名称", "工序简述", "开工日期", "完工日期", "工区"};
            for (int i = 0; i < headers.length; i++)
            {
                header.createCell(i).setCellValue(headers[i]);
            }
            CellStyle dateStyle = workbook.createCellStyle();
            dateStyle.setDataFormat(workbook.getCreationHelper().createDataFormat().getFormat("yyyy-MM-dd"));
            appendUniqueKeyRow(sheet, 1, "GJ-001", "CT-001", "2026-08-01", dateStyle);
            appendUniqueKeyRow(sheet, 2, "GJ-001", exactDuplicate ? "CT-001" : "CT-002", "2026-08-01", dateStyle);
            if (!exactDuplicate)
            {
                appendUniqueKeyRow(sheet, 3, "GJ-001", "CT-001", "2026-08-02", dateStyle);
            }
            workbook.write(output);
        }
        return new MockMultipartFile("file", "component-unique-key.xlsx",
            "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet", output.toByteArray());
    }

    private void appendUniqueKeyRow(Sheet sheet, int rowIndex, String jobNo, String refDrawingNo,
        String startDate, CellStyle dateStyle)
    {
        Row row = sheet.createRow(rowIndex);
        row.createCell(0).setCellValue(jobNo);
        row.createCell(1).setCellValue(refDrawingNo);
        row.createCell(2).setCellValue("部套A");
        row.createCell(3).setCellValue("下料");
        row.createCell(4).setCellValue(java.sql.Date.valueOf(startDate));
        row.getCell(4).setCellStyle(dateStyle);
        row.createCell(5).setCellValue(java.sql.Date.valueOf("2026-08-05"));
        row.getCell(5).setCellStyle(dateStyle);
        row.createCell(6).setCellValue("试装");
    }

    private MockMultipartFile localizedDateExcel() throws Exception
    {
        ByteArrayOutputStream output = new ByteArrayOutputStream();
        try (Workbook workbook = new HSSFWorkbook())
        {
            Sheet sheet = workbook.createSheet("部套件计划");
            Row header = sheet.createRow(0);
            String[] headers = {"工号", "参考图号", "名称", "工序简述", "开工日期", "完工日期", "工区"};
            for (int i = 0; i < headers.length; i++)
            {
                header.createCell(i).setCellValue(headers[i]);
            }
            CellStyle dateStyle = workbook.createCellStyle();
            dateStyle.setDataFormat((short) 31);
            Row row = sheet.createRow(1);
            row.createCell(0).setCellValue("GJ-LOCALIZED-DATE");
            row.createCell(1).setCellValue("CT-LOCALIZED-DATE");
            row.createCell(2).setCellValue("部套A");
            row.createCell(3).setCellValue("下料");
            row.createCell(4).setCellValue(46668D);
            row.getCell(4).setCellStyle(dateStyle);
            row.createCell(5).setCellValue(46669D);
            row.getCell(5).setCellStyle(dateStyle);
            row.createCell(6).setCellValue("试装");
            workbook.write(output);
        }
        return new MockMultipartFile("file", "component-localized-date.xls", "application/vnd.ms-excel",
            output.toByteArray());
    }

    private void setField(String name, Object value) throws Exception
    {
        Field field = SfComponentPlanServiceImpl.class.getDeclaredField(name);
        field.setAccessible(true);
        field.set(service, value);
    }

    private String encodedTemplateName(String businessName)
    {
        return URLEncoder.encode(businessName + "_导入模板_" + DateUtils.dateTime() + ".xlsx", StandardCharsets.UTF_8)
            .replace("+", "%20");
    }

    private void assertCommentContains(Row header, int columnIndex, String expected)
    {
        assertTrue(header.getCell(columnIndex).getCellComment().getString().getString().contains(expected));
    }
}
