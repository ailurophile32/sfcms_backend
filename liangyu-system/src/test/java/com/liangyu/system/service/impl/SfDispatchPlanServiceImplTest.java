package com.liangyu.system.service.impl;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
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
import org.apache.poi.ss.usermodel.Font;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.ss.usermodel.WorkbookFactory;
import org.apache.poi.xssf.usermodel.XSSFCellStyle;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.ArgumentCaptor;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.mock.web.MockMultipartFile;
import com.liangyu.common.config.LiangYuConfig;
import com.liangyu.common.exception.ServiceException;
import com.liangyu.common.utils.DateUtils;
import com.liangyu.common.utils.poi.ExcelUtil;
import com.liangyu.system.domain.SfDictData;
import com.liangyu.system.domain.SfDispatchImportLog;
import com.liangyu.system.domain.SfDispatchPlan;
import com.liangyu.system.domain.SfDispatchPlanDetail;
import com.liangyu.system.domain.vo.SfDispatchImportErrorVo;
import com.liangyu.system.domain.vo.SfDispatchPlanExportRequest;
import com.liangyu.system.mapper.SfDispatchImportLogMapper;
import com.liangyu.system.mapper.SfDispatchPlanMapper;
import com.liangyu.system.service.ISfDictDataService;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.json.JsonMapper;

/**
 * 生产调度计划元数据治理回归测试。
 *
 * 功能职责：验证工区字典映射、工作表契约、历史别名及导入状态反馈。
 * 输入：模拟生产调度明细、系统/业务字典和内存 Excel。
 * 输出：Mapper 保存参数、导入统计和错误明细断言。
 * 约束：不连接数据库；错误文件仅写入 JUnit 临时目录并由测试框架清理。
 */
class SfDispatchPlanServiceImplTest
{
    @TempDir
    private Path tempDirectory;

    private SfDispatchPlanServiceImpl service;

    private SfDispatchPlanMapper mapper;

    private SfDispatchImportLogMapper importLogMapper;

    @BeforeEach
    void setUp() throws Exception
    {
        new LiangYuConfig().setProfile(tempDirectory.toString());
        service = new SfDispatchPlanServiceImpl();
        mapper = mock(SfDispatchPlanMapper.class);
        importLogMapper = mock(SfDispatchImportLogMapper.class);
        ISfDictDataService dictService = mock(ISfDictDataService.class);
        setField("dispatchPlanMapper", mapper);
        setField("importLogMapper", importLogMapper);
        setField("dictDataService", dictService);
        org.springframework.transaction.PlatformTransactionManager manager = mock(org.springframework.transaction.PlatformTransactionManager.class);
        when(manager.getTransaction(any())).thenAnswer(invocation -> new org.springframework.transaction.support.SimpleTransactionStatus());
        setField("transactionManager", manager);
        SfImportTemplateService templates = new SfImportTemplateService();
        org.springframework.test.util.ReflectionTestUtils.setField(templates, "menuMapper", mock(com.liangyu.system.mapper.SysMenuMapper.class));
        org.springframework.test.util.ReflectionTestUtils.setField(templates, "dictDataService", dictService);
        setField("importTemplateService", templates);
        when(mapper.insertDispatchPlanDetail(any())).thenReturn(1);
        when(dictService.selectDictDataByDictType("work_area"))
            .thenReturn(List.of(dict("试装", "1"), dict("线圈", "2")));
        when(dictService.selectDictDataByDictType("plan_process"))
            .thenReturn(List.of(dict("装配", "10"), dict("包扎", "20"), dict("喷涂", "30"),
                dict("加工", "40"), dict("转子整套(含烘焙)", "53")));
        when(mapper.insertDispatchPlan(any(SfDispatchPlan.class))).thenAnswer(invocation -> {
            SfDispatchPlan plan = invocation.getArgument(0);
            plan.setPlanId(7L);
            return 1;
        });
        when(importLogMapper.insertDispatchImportLog(any(SfDispatchImportLog.class))).thenAnswer(invocation -> {
            SfDispatchImportLog log = invocation.getArgument(0);
            log.setLogId(88L);
            return 1;
        });
    }

    @Test
    void dispatchPlanDatesAcceptCommonYearFirstFormats() throws Exception
    {
        JsonMapper mapper = JsonMapper.builder().build();
        for (String value : List.of(
            "2025-11-09", "2025-11-9", "2025/11/9", "25/11/9",
            "2025.11.9", "2025年11月9日", "2025-11-09 00:00:00"))
        {
            SfDispatchPlan plan = mapper.readValue(
                "{\"meetingDate\":\"" + value + "\"}", SfDispatchPlan.class);
            SfDispatchPlanDetail detail = mapper.readValue(
                "{\"planStartDate\":\"" + value + "\",\"planFinishDate\":\"" + value + "\"}",
                SfDispatchPlanDetail.class);
            assertEquals("2025-11-09", DateUtils.dateTime(plan.getMeetingDate()), value);
            assertEquals("2025-11-09", DateUtils.dateTime(detail.getPlanStartDate()), value);
            assertEquals("2025-11-09", DateUtils.dateTime(detail.getPlanFinishDate()), value);
        }

        assertThrows(JacksonException.class, () -> mapper.readValue(
            "{\"planStartDate\":\"25/2/30\"}", SfDispatchPlanDetail.class));
        assertThrows(JacksonException.class, () -> mapper.readValue(
            "{\"planStartDate\":\"2025-11\"}", SfDispatchPlanDetail.class));
    }

    @Test
    void selectDispatchPlanByIdDoesNotLoadAllDetails()
    {
        SfDispatchPlan plan = new SfDispatchPlan();
        plan.setPlanId(7L);
        when(mapper.selectDispatchPlanById(7L)).thenReturn(plan);

        assertEquals(plan, service.selectDispatchPlanById(7L));

        verify(mapper, never()).selectDispatchPlanDetailList(any(SfDispatchPlanDetail.class));
    }

    @Test
    void copyPreservesPlanDates()
    {
        SfDispatchPlan sourcePlan = new SfDispatchPlan();
        sourcePlan.setPlanId(7L);
        SfDispatchPlanDetail sourceDetail = detail("1");
        sourceDetail.setDetailId(12L);
        sourceDetail.setPlanId(7L);
        when(mapper.selectDispatchPlanById(7L)).thenReturn(sourcePlan);
        when(mapper.selectDispatchPlanDetailList(any(SfDispatchPlanDetail.class))).thenReturn(List.of(sourceDetail));

        SfDispatchPlan copy = service.copyDispatchPlan(7L);

        assertEquals(1, copy.getDetails().size());
        assertEquals(DateUtils.dateTime(sourceDetail.getPlanStartDate()),
            DateUtils.dateTime(copy.getDetails().get(0).getPlanStartDate()));
        assertEquals(DateUtils.dateTime(sourceDetail.getPlanFinishDate()),
            DateUtils.dateTime(copy.getDetails().get(0).getPlanFinishDate()));
        assertNull(copy.getDetails().get(0).getDetailId());
    }

    @Test
    void updateDetailAcceptsLabelAndStoresValue()
    {
        SfDispatchPlanDetail oldDetail = detail("1");
        oldDetail.setDetailId(12L);
        oldDetail.setPlanId(7L);
        when(mapper.selectDispatchPlanDetailById(12L)).thenReturn(oldDetail);

        SfDispatchPlanDetail changed = detail("试装");
        changed.setDetailId(12L);
        service.updateDispatchPlanDetail(changed, "tester");

        ArgumentCaptor<SfDispatchPlanDetail> captor = ArgumentCaptor.forClass(SfDispatchPlanDetail.class);
        verify(mapper).updateDispatchPlanDetail(captor.capture());
        assertEquals("1", captor.getValue().getWorkArea());
    }

    @Test
    void updateDetailKeepsValueInputCanonical()
    {
        SfDispatchPlanDetail oldDetail = detail("2");
        oldDetail.setDetailId(13L);
        oldDetail.setPlanId(7L);
        when(mapper.selectDispatchPlanDetailById(13L)).thenReturn(oldDetail);

        SfDispatchPlanDetail changed = detail("2");
        changed.setDetailId(13L);
        service.updateDispatchPlanDetail(changed, "tester");

        ArgumentCaptor<SfDispatchPlanDetail> captor = ArgumentCaptor.forClass(SfDispatchPlanDetail.class);
        verify(mapper).updateDispatchPlanDetail(captor.capture());
        assertEquals("2", captor.getValue().getWorkArea());
    }

    @Test
    void updateDetailRequiresPlanStartDate()
    {
        SfDispatchPlanDetail oldDetail = detail("1");
        oldDetail.setDetailId(15L);
        oldDetail.setPlanId(7L);
        when(mapper.selectDispatchPlanDetailById(15L)).thenReturn(oldDetail);

        SfDispatchPlanDetail changed = detail("1");
        changed.setDetailId(15L);
        changed.setPlanStartDate(null);

        ServiceException exception = assertThrows(ServiceException.class,
            () -> service.updateDispatchPlanDetail(changed, "tester"));
        assertEquals("计划开始日期不能为空", exception.getMessage());
        verify(mapper, never()).updateDispatchPlanDetail(any(SfDispatchPlanDetail.class));
    }

    @Test
    void updateDetailRejectsInternalWitnessReferencedDetail()
    {
        SfDispatchPlanDetail oldDetail = detail("1");
        oldDetail.setDetailId(12L);
        oldDetail.setPlanId(7L);
        when(mapper.selectDispatchPlanDetailById(12L)).thenReturn(oldDetail);
        when(mapper.countActiveInternalWitnessPlansBySourceDetailId(12L)).thenReturn(1);
        SfDispatchPlanDetail changed = detail("1");
        changed.setDetailId(12L);

        ServiceException error = assertThrows(ServiceException.class,
            () -> service.updateDispatchPlanDetail(changed, "tester"));

        assertEquals("制造作业计划明细已被厂内见证计划引用，不能修改或删除", error.getMessage());
        verify(mapper, never()).updateDispatchPlanDetail(any(SfDispatchPlanDetail.class));
    }

    @Test
    void deletePlanRejectsInternalWitnessReferencedPlan()
    {
        when(mapper.countActiveInternalWitnessPlansBySourcePlanId(7L)).thenReturn(1);

        ServiceException error = assertThrows(ServiceException.class,
            () -> service.deleteDispatchPlanByIds(new Long[] {7L}, "tester"));

        assertEquals("生产调度计划已被厂内见证计划引用，不能修改或删除", error.getMessage());
        verify(mapper, never()).softDeleteDispatchPlanByIds(any(Long[].class), any(String.class));
    }

    @Test
    void updatePlanRejectsInternalWitnessReferencedPlan()
    {
        SfDispatchPlan plan = exportPlan(7L, "2026-07");
        plan.setMeetingDate(new Date());
        when(mapper.selectDispatchPlanById(7L)).thenReturn(plan);
        when(mapper.countActiveInternalWitnessPlansBySourcePlanId(7L)).thenReturn(1);

        ServiceException error = assertThrows(ServiceException.class,
            () -> service.updateDispatchPlan(plan, "tester"));

        assertEquals("生产调度计划已被厂内见证计划引用，不能修改或删除", error.getMessage());
        verify(mapper, never()).updateDispatchPlan(any(SfDispatchPlan.class));
    }

    @Test
    void deleteDetailRejectsInternalWitnessReferencedDetail()
    {
        SfDispatchPlanDetail detail = detail("1");
        detail.setDetailId(12L);
        detail.setPlanId(7L);
        when(mapper.selectDispatchPlanDetailById(12L)).thenReturn(detail);
        when(mapper.countActiveInternalWitnessPlansBySourceDetailId(12L)).thenReturn(1);

        ServiceException error = assertThrows(ServiceException.class,
            () -> service.deleteDispatchPlanDetailByIds(new Long[] {12L}, "tester"));

        assertEquals("制造作业计划明细已被厂内见证计划引用，不能修改或删除", error.getMessage());
        verify(mapper, never()).softDeleteDispatchPlanDetailByIds(any(Long[].class), any(String.class));
    }

    @Test
    void metaDoesNotRequireAuxiliarySheets()
    {
        Map<String, Object> meta = service.selectDispatchPlanMeta();
        @SuppressWarnings("unchecked")
        Map<String, Object> excel = (Map<String, Object>) meta.get("excel");
        @SuppressWarnings("unchecked")
        List<Map<String, Object>> sheets = (List<Map<String, Object>>) excel.get("sheets");

        assertEquals(List.of("制造作业计划", "行动项跟踪", "外部服务", "设备修理", "人员能力"),
            sheets.stream().map(sheet -> String.valueOf(sheet.get("name"))).toList());
        assertTrue(sheets.stream()
            .noneMatch(sheet -> Boolean.TRUE.equals(sheet.get("required"))));
    }

    @Test
    void importTemplateProducesExpectedSheetsAndHeaderComments() throws Exception
    {
        MockHttpServletResponse response = new MockHttpServletResponse();

        service.writeImportTemplate(response);

        assertTrue(response.getHeader("Content-Disposition").contains(encodedTemplateName("生产调度计划")));
        try (Workbook workbook = new XSSFWorkbook(new ByteArrayInputStream(response.getContentAsByteArray())))
        {
            assertEquals(2, workbook.getNumberOfSheets());
            assertEquals("制造作业计划", workbook.getSheetName(0));
            assertEquals("填写说明", workbook.getSheetName(1));
            assertNull(workbook.getSheet("行动项跟踪"));
            assertNull(workbook.getSheet("外部服务"));
            assertNull(workbook.getSheet("设备修理"));
            assertNull(workbook.getSheet("人员能力"));
            assertNull(workbook.getSheet("字典参考"));
            Row header = workbook.getSheet("制造作业计划").getRow(0);
            assertCommentContains(header, 0, "必填");
            assertCommentContains(header, 3, "系统维护");
            assertCommentContains(header, 4, "yyyy-MM-dd");
            assertCommentContains(header, 6, "系统维护");
            assertEquals(7, header.getLastCellNum());
        }
    }

    @Test
    void importAllowsWorkbookWhenOptionalAuxiliarySheetsAreMissing() throws Exception
    {
        Map<String, Object> result = service.importDispatchPlan(
            dispatchExcel(false),
            "2026-07",
            "七月调度会",
            "tester");

        assertEquals(Boolean.FALSE, result.get("failed"), String.valueOf(result));
        assertEquals("成功", result.get("statusLabel"));
        assertEquals(1, result.get("success"));
        verify(mapper).insertDispatchPlan(any(SfDispatchPlan.class));
    }

    @Test
    void importRecognizesMonthSheetAndMapsWorkArea() throws Exception
    {
        Map<String, Object> result = service.importDispatchPlan(
            monthNamedDispatchExcel(),
            "2026-11",
            "弹窗纪要标题",
            "tester");

        assertEquals(Boolean.FALSE, result.get("failed"), String.valueOf(result));
        assertEquals(2, result.get("success"));
        assertEquals("生产调度计划2025年11月调度会纪要1031.xlsx", result.get("fileName"));

        ArgumentCaptor<SfDispatchPlan> planCaptor = ArgumentCaptor.forClass(SfDispatchPlan.class);
        verify(mapper).insertDispatchPlan(planCaptor.capture());
        assertEquals("2026-11", planCaptor.getValue().getPlanCycle());
        assertEquals("弹窗纪要标题", planCaptor.getValue().getMeetingTitle());

        ArgumentCaptor<SfDispatchPlanDetail> detailCaptor = ArgumentCaptor.forClass(SfDispatchPlanDetail.class);
        verify(mapper, times(2)).insertDispatchPlanDetail(detailCaptor.capture());
        List<SfDispatchPlanDetail> details = detailCaptor.getAllValues();
        assertEquals(List.of("1", "2"), details.stream().map(SfDispatchPlanDetail::getWorkArea).toList());
        assertTrue(details.stream().allMatch(detail -> detail.getWitnessPlanStatus() == 0));
    }

    @Test
    void importAcceptsCommonDateFormats() throws Exception
    {
        Map<String, Object> result = service.importDispatchPlan(
            dateValidationExcel("dispatch-common-dates.xlsx", new Object[][] {
                {"PS-101", "装配", "25/11/9", "2025-11-10", "是"},
                {"PS-102", "包扎", "2025.11.11", "2025年11月12日", "是"}
            }),
            "2026-11",
            "常见日期格式调度会",
            "tester");

        assertEquals(Boolean.FALSE, result.get("failed"), String.valueOf(result));
        assertEquals(2, result.get("success"));
        ArgumentCaptor<SfDispatchPlanDetail> captor = ArgumentCaptor.forClass(SfDispatchPlanDetail.class);
        verify(mapper, times(2)).insertDispatchPlanDetail(captor.capture());
        List<SfDispatchPlanDetail> details = captor.getAllValues();
        assertEquals("2025-11-09", DateUtils.dateTime(details.get(0).getPlanStartDate()));
        assertEquals("2025-11-10", DateUtils.dateTime(details.get(0).getPlanFinishDate()));
        assertEquals("2025-11-11", DateUtils.dateTime(details.get(1).getPlanStartDate()));
        assertEquals("2025-11-12", DateUtils.dateTime(details.get(1).getPlanFinishDate()));
    }

    @Test
    void importAcceptsLocalizedBuiltinDateFormat() throws Exception
    {
        Map<String, Object> result = service.importDispatchPlan(
            legacyDispatchExcelWithLocalizedDateFormat(),
            "2027-10",
            "区域化日期格式调度会",
            "tester");

        assertEquals(Boolean.FALSE, result.get("failed"), String.valueOf(result));
        assertEquals(1, result.get("success"));
        ArgumentCaptor<SfDispatchPlanDetail> captor = ArgumentCaptor.forClass(SfDispatchPlanDetail.class);
        verify(mapper).insertDispatchPlanDetail(captor.capture());
        assertEquals("2027-10-08", DateUtils.dateTime(captor.getValue().getPlanStartDate()));
        assertEquals("2027-10-09", DateUtils.dateTime(captor.getValue().getPlanFinishDate()));
    }

    @Test
    void commonExcelUtilReadsLocalizedBuiltinDateFormatWithoutConvertingGeneralNumbers()
    {
        try (Workbook workbook = new HSSFWorkbook())
        {
            Sheet sheet = workbook.createSheet("日期格式");
            Row row = sheet.createRow(0);
            CellStyle dateStyle = workbook.createCellStyle();
            dateStyle.setDataFormat((short) 31);
            row.createCell(0).setCellValue(46668D);
            row.getCell(0).setCellStyle(dateStyle);
            row.createCell(1).setCellValue(46668D);

            ExcelUtil<Object> excelUtil = new ExcelUtil<>(Object.class);
            assertEquals("2027-10-08", DateUtils.dateTime((Date) excelUtil.getCellValue(row, 0)));
            assertEquals("46668", excelUtil.getCellValue(row, 1));
        }
        catch (Exception e)
        {
            throw new AssertionError(e);
        }
    }

    @Test
    void importStoresPlanProcessDictionaryValue() throws Exception
    {
        Map<String, Object> result = service.importDispatchPlan(
            dateValidationExcel("dispatch-plan-process.xlsx", new Object[][] {
                {"B0300H30J048", "转子整套(含烘焙)", "2025-12-31", "2026-01-07", "是"}
            }),
            "2026-04",
            "生产调度计划",
            "tester");

        assertEquals(Boolean.FALSE, result.get("failed"), String.valueOf(result));
        ArgumentCaptor<SfDispatchPlanDetail> captor = ArgumentCaptor.forClass(SfDispatchPlanDetail.class);
        verify(mapper).insertDispatchPlanDetail(captor.capture());
        assertEquals("53", captor.getValue().getProcessValue());
    }

    @Test
    void importRejectsNonDateFinishValuesAtomically() throws Exception
    {
        Map<String, Object> result = service.importDispatchPlan(
            dateValidationExcel("dispatch-invalid-finish-dates.xlsx", new Object[][] {
                {"PS-201", "装配", "2026-11-01", "已完工", "是"},
                {"PS-202", "包扎", "2026-11-02", "待定", "是"},
                {"PS-203", "喷涂", "2026-11-03", "外购", "是"},
                {"PS-204", "加工", "2026-11-04", 45678, "是"}
            }),
            "2026-12",
            "非日期完工值调度会",
            "tester");

        assertEquals(Boolean.TRUE, result.get("failed"), String.valueOf(result));
        assertEquals(0, result.get("success"));
        assertEquals(4, importErrors(result).size());
        assertTrue(importErrors(result).stream()
            .allMatch(error -> error.getMessage().contains("计划完工日期格式不正确")));
        verify(mapper, never()).insertDispatchPlan(any(SfDispatchPlan.class));
        verify(mapper, never()).insertDispatchPlanDetail(any(SfDispatchPlanDetail.class));
    }

    @Test
    void importRejectsInvalidLocalizedDateSerialWithoutReservedErrorValue() throws Exception
    {
        Map<String, Object> result = service.importDispatchPlan(
            legacyDispatchExcelWithInvalidLocalizedDateSerial(),
            "2027-10",
            "无效区域化日期格式调度会",
            "tester");

        assertEquals(Boolean.TRUE, result.get("failed"), String.valueOf(result));
        assertEquals(0, result.get("success"));
        assertTrue(importErrors(result).stream().allMatch(error -> !error.getOriginalValue().contains("reserved-")));
        verify(mapper, never()).insertDispatchPlan(any(SfDispatchPlan.class));
        verify(mapper, never()).insertDispatchPlanDetail(any(SfDispatchPlanDetail.class));
    }

    @Test
    void importRejectsEntireWorkbookAndMarksEveryInvalidField() throws Exception
    {
        Map<String, Object> result = service.importDispatchPlan(
            dispatchExcelWithInvalidRows(),
            "2026-12",
            "十二月调度会",
            "tester");

        assertEquals(Boolean.TRUE, result.get("failed"), String.valueOf(result));
        assertEquals(2, result.get("total"));
        assertEquals(0, result.get("success"));
        assertEquals(2, result.get("failedCount"));
        assertEquals(0, result.get("skipped"));
        verify(mapper, never()).insertDispatchPlan(any(SfDispatchPlan.class));
        verify(mapper, never()).insertDispatchPlanDetail(any(SfDispatchPlanDetail.class));

        List<SfDispatchImportErrorVo> errors = importErrors(result);
        assertEquals(2, errors.size(), String.valueOf(result));
        assertEquals(List.of("planStartDate", "workArea"),
            errors.stream().map(SfDispatchImportErrorVo::getColumnKey).toList());
        assertEquals(List.of("制造作业计划", "制造作业计划"),
            errors.stream().map(SfDispatchImportErrorVo::getSheetName).toList());
        assertEquals(List.of(3, 3), errors.stream().map(SfDispatchImportErrorVo::getRowNumber).toList());
        assertEquals(List.of(3, 6), errors.stream().map(SfDispatchImportErrorVo::getColumnIndex).toList());
        assertEquals("计划开始日期", errors.get(0).getColumnName());
        assertEquals("错误日期", errors.get(0).getOriginalValue());

        String errorFileName = String.valueOf(result.get("errorFileName"));
        assertTrue(errorFileName.endsWith("_dispatch-errors_错误标注.xlsx"), errorFileName);
        assertEquals(errorFileName, Path.of(errorFileName).getFileName().toString());
        Path errorFile = tempDirectory.resolve("download").resolve(errorFileName);
        assertTrue(Files.exists(errorFile), errorFile.toString());
        try (Workbook workbook = WorkbookFactory.create(errorFile.toFile()))
        {
            Sheet sheet = workbook.getSheet("制造作业计划");
            Row validRow = sheet.getRow(1);
            Row errorRow = sheet.getRow(2);
            assertXlsxRgb(errorRow.getCell(0).getCellStyle(), "FFFFF566");
            assertXlsxRgb(errorRow.getCell(2).getCellStyle(), "FFFFF566");
            assertXlsxRgb(errorRow.getCell(5).getCellStyle(), "FFFFF566");
            assertTrue(workbook.getFontAt(errorRow.getCell(2).getCellStyle().getFontIndexAsInt()).getBold());
            assertTrue(!workbook.getFontAt(errorRow.getCell(1).getCellStyle().getFontIndexAsInt()).getBold());
            assertEquals("错误日期", errorRow.getCell(2).getStringCellValue());
            assertEquals("错误说明", sheet.getRow(0).getCell(6).getStringCellValue());
            assertTrue(errorRow.getCell(6).getStringCellValue()
                .contains("计划开始日期：值“错误日期”，计划开始日期格式不正确，请按 YYYY-MM-DD 填写"));
            assertTrue(errorRow.getCell(6).getCellStyle().getWrapText());
            assertNotEquals(((XSSFCellStyle) errorRow.getCell(0).getCellStyle()).getFillForegroundXSSFColor(),
                ((XSSFCellStyle) validRow.getCell(0).getCellStyle()).getFillForegroundXSSFColor());
            assertEquals("导入错误标注", workbook.getSheetName(workbook.getNumberOfSheets() - 1));
            assertNull(workbook.getSheet("导入结果说明"));
        }
    }

    @Test
    void importWithoutManufacturingSheetKeepsNoImportableDataRule() throws Exception
    {
        Map<String, Object> result = service.importDispatchPlan(
            dispatchExcel(false, false, "行动项跟踪"),
            "2026-10",
            "十月调度会",
            "tester");

        assertEquals(Boolean.TRUE, result.get("failed"));
        assertEquals("dispatch.xlsx", result.get("fileName"));
        assertEquals("制造作业计划无可导入数据", result.get("remark"));
        assertTrue(importErrors(result).isEmpty(), String.valueOf(result));
        ArgumentCaptor<SfDispatchImportLog> captor = ArgumentCaptor.forClass(SfDispatchImportLog.class);
        verify(importLogMapper).insertDispatchImportLog(captor.capture());
        assertEquals("制造作业计划无可导入数据", captor.getValue().getRemark());
        verify(mapper, never()).insertDispatchPlan(any(SfDispatchPlan.class));
    }

    @Test
    void importAllowsHeaderOnlyAuxiliarySheets() throws Exception
    {
        Map<String, Object> result = service.importDispatchPlan(
            dispatchExcel(true),
            "2026-07",
            "七月调度会",
            "tester");

        assertEquals(Boolean.FALSE, result.get("failed"), String.valueOf(result));
        assertEquals("成功", result.get("statusLabel"));
        assertEquals(1, result.get("success"));
        verify(mapper).insertDispatchPlan(any(SfDispatchPlan.class));
        verify(mapper).insertDispatchPlanDetail(any(SfDispatchPlanDetail.class));
    }

    @Test
    void importAcceptsLegacyActionItemSheetAlias() throws Exception
    {
        Map<String, Object> result = service.importDispatchPlan(
            dispatchExcel(true, "行动项"),
            "2026-08",
            "八月调度会",
            "tester");

        assertEquals(Boolean.FALSE, result.get("failed"), String.valueOf(result));
        assertEquals(1, result.get("success"));
    }

    @Test
    void importAllowsWorkbookWithoutActionItemSheet() throws Exception
    {
        ByteArrayOutputStream output = new ByteArrayOutputStream();
        try (Workbook workbook = new XSSFWorkbook())
        {
            Sheet manufacturing = workbook.createSheet("制造作业计划");
            Row header = manufacturing.createRow(0);
            String[] headers = {"工号", "工序", "计划开始日期", "计划完工日期", "是否监造"};
            for (int i = 0; i < headers.length; i++)
            {
                header.createCell(i).setCellValue(headers[i]);
            }
            Row row = manufacturing.createRow(1);
            row.createCell(0).setCellValue("PS-001");
            row.createCell(1).setCellValue("装配");
            row.createCell(2).setCellValue("2026-07-01");
            row.createCell(3).setCellValue("2026-07-05");
            row.createCell(4).setCellValue("是");
            workbook.write(output);
        }
        MockMultipartFile file = new MockMultipartFile(
            "file",
            "dispatch.xlsx",
            "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet",
            output.toByteArray());

        Map<String, Object> result = service.importDispatchPlan(file, "2026-09", "九月调度会", "tester");
        assertEquals(Boolean.FALSE, result.get("failed"), String.valueOf(result));
        assertEquals(1, result.get("success"));
    }

    @Test
    void atomicFailureCountsAllRowsAsFailedAndDoesNotSkip() throws Exception
    {
        Map<String, Object> result = service.importDispatchPlan(
            largeDispatchExcel(120, List.of(3, 57, 119)),
            "2027-01",
            "一月调度会",
            "tester");

        assertEquals(Boolean.TRUE, result.get("failed"));
        assertEquals(120, result.get("total"));
        assertEquals(0, result.get("success"));
        assertEquals(120, result.get("failedCount"));
        assertEquals(0, result.get("skipped"));
        assertEquals(3, importErrors(result).size());
        Path errorFile = tempDirectory.resolve("download").resolve(String.valueOf(result.get("errorFileName")));
        try (Workbook workbook = WorkbookFactory.create(errorFile.toFile()))
        {
            assertTrue(workbook.getNumCellStyles() < 30,
                "同源样式应按标注类型复用，实际样式数：" + workbook.getNumCellStyles());
        }
        verify(mapper, never()).insertDispatchPlan(any(SfDispatchPlan.class));
    }

    @Test
    void fatalTemplateErrorOnlyAppendsFinalResultSheet() throws Exception
    {
        ByteArrayOutputStream output = new ByteArrayOutputStream();
        try (Workbook workbook = new XSSFWorkbook())
        {
            Sheet manufacturing = workbook.createSheet("制造作业计划");
            Row header = manufacturing.createRow(0);
            String[] headers = {"工号", "未识别列1", "未识别列2", "未识别列3", "未识别列4"};
            for (int i = 0; i < headers.length; i++)
            {
                header.createCell(i).setCellValue(headers[i]);
            }
            Row row = manufacturing.createRow(1);
            row.createCell(0).setCellValue("PS-001");
            workbook.write(output);
        }
        MockMultipartFile file = new MockMultipartFile(
            "file",
            "dispatch.xlsx",
            "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet",
            output.toByteArray());

        Map<String, Object> result = service.importDispatchPlan(
            file,
            "2027-02",
            "二月调度会",
            "tester");

        assertEquals(Boolean.TRUE, result.get("failed"));
        assertEquals(0, result.get("failedCount"));
        Path errorFile = tempDirectory.resolve("download").resolve(String.valueOf(result.get("errorFileName")));
        try (Workbook workbook = WorkbookFactory.create(errorFile.toFile()))
        {
            Sheet manufacturing = workbook.getSheet("制造作业计划");
            assertEquals(5, manufacturing.getRow(0).getLastCellNum());
            assertEquals("PS-001", manufacturing.getRow(1).getCell(0).getStringCellValue());
            assertEquals("导入错误标注", workbook.getSheetName(workbook.getNumberOfSheets() - 1));
            assertNull(workbook.getSheet("导入结果说明"));
        }
    }

    @Test
    void generatedErrorWorkbookCanBeImportedAgainWithoutDuplicateCompatibilityColumns() throws Exception
    {
        Map<String, Object> first = service.importDispatchPlan(
            dispatchExcelWithInvalidRows(), "2027-03", "三月调度会", "tester");
        Path firstFile = tempDirectory.resolve("download").resolve(String.valueOf(first.get("errorFileName")));
        MockMultipartFile retryFile = new MockMultipartFile("file", "retry.xlsx",
            "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet", Files.readAllBytes(firstFile));

        Map<String, Object> retry = service.importDispatchPlan(retryFile, "2027-04", "四月调度会", "tester");

        assertEquals(2, retry.get("total"));
        assertEquals(2, retry.get("failedCount"));
        Path retryPath = tempDirectory.resolve("download").resolve(String.valueOf(retry.get("errorFileName")));
        try (Workbook workbook = WorkbookFactory.create(retryPath.toFile()))
        {
            Sheet sheet = workbook.getSheet("制造作业计划");
            assertEquals("错误说明", sheet.getRow(0).getCell(6).getStringCellValue());
            assertEquals(7, sheet.getRow(0).getLastCellNum());
            assertEquals(0, java.util.stream.IntStream.range(0, workbook.getNumberOfSheets())
                .filter(index -> "导入结果说明".equals(workbook.getSheetName(index))).count());
            assertEquals(1, java.util.stream.IntStream.range(0, workbook.getNumberOfSheets())
                .filter(index -> "导入错误标注".equals(workbook.getSheetName(index))).count());
        }
    }

    @Test
    void xlsErrorWorkbookUsesExactPaletteRgbAndKeepsFormula() throws Exception
    {
        Map<String, Object> result = service.importDispatchPlan(
            legacyDispatchExcelWithFormulaError(), "2027-05", "五月调度会", "tester");
        Path errorFile = tempDirectory.resolve("download").resolve(String.valueOf(result.get("errorFileName")));

        try (HSSFWorkbook workbook = new HSSFWorkbook(Files.newInputStream(errorFile)))
        {
            Row errorRow = workbook.getSheet("制造作业计划").getRow(1);
            short[] yellow = workbook.getCustomPalette()
                .getColor(errorRow.getCell(0).getCellStyle().getFillForegroundColor()).getTriplet();
            short[] errorCellYellow = workbook.getCustomPalette()
                .getColor(errorRow.getCell(2).getCellStyle().getFillForegroundColor()).getTriplet();
            assertEquals(List.of((short) 255, (short) 245, (short) 102), List.of(yellow[0], yellow[1], yellow[2]));
            assertEquals(List.of((short) 255, (short) 245, (short) 102),
                List.of(errorCellYellow[0], errorCellYellow[1], errorCellYellow[2]));
            assertEquals("1/0", errorRow.getCell(2).getCellFormula());
            Font font = workbook.getFontAt(errorRow.getCell(2).getCellStyle().getFontIndexAsInt());
            assertTrue(font.getBold());
        }
    }

    @Test
    void exportMergesPlanIdPlanIdsAndIdsIntoOneWorkbook() throws Exception
    {
        when(mapper.selectDispatchPlanById(1L)).thenReturn(exportPlan(1L, "2027-01"));
        when(mapper.selectDispatchPlanById(2L)).thenReturn(exportPlan(2L, "2027-02"));
        when(mapper.selectDispatchPlanById(3L)).thenReturn(exportPlan(3L, "2027-03"));
        when(mapper.selectDispatchPlanDetailList(any(SfDispatchPlanDetail.class))).thenAnswer(invocation -> {
            SfDispatchPlanDetail query = invocation.getArgument(0);
            return List.of(exportDetail(query.getPlanId(), "PS-00" + query.getPlanId()));
        });
        SfDispatchPlanExportRequest request = new SfDispatchPlanExportRequest();
        request.setPlanId(1L);
        request.setPlanIds(new Long[] {2L, 1L});
        request.setIds(new Long[] {3L, 2L});
        MockHttpServletResponse response = new MockHttpServletResponse();

        service.exportDispatchPlan(response, request);

        verify(mapper).selectDispatchPlanById(1L);
        verify(mapper).selectDispatchPlanById(2L);
        verify(mapper).selectDispatchPlanById(3L);
        assertTrue(response.getHeader("Content-Disposition").contains("attachment"));
        try (Workbook workbook = WorkbookFactory.create(new ByteArrayInputStream(response.getContentAsByteArray())))
        {
            assertEquals(1, workbook.getNumberOfSheets());
            assertEquals("生产调度计划明细", workbook.getSheetName(0));
            Sheet sheet = workbook.getSheetAt(0);
            Row header = sheet.getRow(0);
            assertEquals("生产调度计划ID", header.getCell(0).getStringCellValue());
            assertEquals("调度周期", header.getCell(1).getStringCellValue());
            assertEquals("纪要标题", header.getCell(2).getStringCellValue());
            assertEquals(4, sheet.getPhysicalNumberOfRows());
            assertEquals(1D, sheet.getRow(1).getCell(0).getNumericCellValue());
            assertEquals(2D, sheet.getRow(2).getCell(0).getNumericCellValue());
            assertEquals(3D, sheet.getRow(3).getCell(0).getNumericCellValue());
        }
    }

    @Test
    void exportAllUsesCurrentPlanFiltersAndSortWithoutPaging() throws Exception
    {
        SfDispatchPlan earlier = exportPlan(8L, "2027-01");
        SfDispatchPlan later = exportPlan(9L, "2027-02");
        when(mapper.selectDispatchPlanList(any(SfDispatchPlan.class))).thenReturn(List.of(earlier, later));
        when(mapper.selectDispatchPlanDetailList(any(SfDispatchPlanDetail.class))).thenAnswer(invocation -> {
            SfDispatchPlanDetail query = invocation.getArgument(0);
            return List.of(exportDetail(query.getPlanId(), "PS-00" + query.getPlanId()));
        });
        SfDispatchPlanExportRequest request = new SfDispatchPlanExportRequest();
        request.setAll(true);
        request.setPlanCycle("2027");
        request.setMeetingTitle("调度会");
        request.setSourceFileName("source");
        request.setFilter("关键字");
        request.setOrderByColumn("planCycle");
        request.setIsAsc("descending");
        MockHttpServletResponse response = new MockHttpServletResponse();

        service.exportDispatchPlan(response, request);

        ArgumentCaptor<SfDispatchPlan> queryCaptor = ArgumentCaptor.forClass(SfDispatchPlan.class);
        verify(mapper).selectDispatchPlanList(queryCaptor.capture());
        assertEquals("2027", queryCaptor.getValue().getPlanCycle());
        assertEquals("调度会", queryCaptor.getValue().getMeetingTitle());
        assertEquals("source", queryCaptor.getValue().getSourceFileName());
        assertEquals("关键字", queryCaptor.getValue().getFilter());
        try (Workbook workbook = WorkbookFactory.create(new ByteArrayInputStream(response.getContentAsByteArray())))
        {
            Sheet sheet = workbook.getSheet("生产调度计划明细");
            assertEquals(9D, sheet.getRow(1).getCell(0).getNumericCellValue());
            assertEquals(8D, sheet.getRow(2).getCell(0).getNumericCellValue());
        }
    }

    @SuppressWarnings("unchecked")
    private List<SfDispatchImportErrorVo> importErrors(Map<String, Object> result)
    {
        return (List<SfDispatchImportErrorVo>) result.get("errors");
    }

    private MockMultipartFile dispatchExcel(boolean includeAllSheets) throws Exception
    {
        return dispatchExcel(includeAllSheets, "行动项跟踪");
    }

    private MockMultipartFile dispatchExcel(boolean includeAllSheets, String actionItemSheetName) throws Exception
    {
        return dispatchExcel(true, includeAllSheets, actionItemSheetName);
    }

    private MockMultipartFile dispatchExcel(boolean includeManufacturing, boolean includeOptionalAuxiliarySheets,
        String actionItemSheetName) throws Exception
    {
        ByteArrayOutputStream output = new ByteArrayOutputStream();
        try (Workbook workbook = new XSSFWorkbook())
        {
            if (includeManufacturing)
            {
                Sheet manufacturing = workbook.createSheet("制造作业计划");
                Row header = manufacturing.createRow(0);
                String[] headers = {"工号", "工序", "计划开始日期", "计划完工日期", "是否监造"};
                for (int i = 0; i < headers.length; i++)
                {
                    header.createCell(i).setCellValue(headers[i]);
                }
                Row row = manufacturing.createRow(1);
                row.createCell(0).setCellValue("PS-001");
                row.createCell(1).setCellValue("装配");
                row.createCell(2).setCellValue("2026-07-01");
                row.createCell(3).setCellValue("2026-07-05");
                row.createCell(4).setCellValue("是");
            }

            createHeaderOnlySheet(workbook, actionItemSheetName);
            if (includeOptionalAuxiliarySheets)
            {
                createHeaderOnlySheet(workbook, "外部服务");
                createHeaderOnlySheet(workbook, "设备修理");
                createHeaderOnlySheet(workbook, "人员能力");
            }
            workbook.write(output);
        }
        return new MockMultipartFile(
            "file",
            "dispatch.xlsx",
            "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet",
            output.toByteArray());
    }

    private MockMultipartFile monthNamedDispatchExcel() throws Exception
    {
        ByteArrayOutputStream output = new ByteArrayOutputStream();
        try (Workbook workbook = new XSSFWorkbook())
        {
            Sheet manufacturing = workbook.createSheet("11月");
            manufacturing.createRow(0).createCell(0).setCellValue("上发厂2025年11月调度会制造作业计划检查");
            manufacturing.createRow(1).createCell(0).setCellValue("作业计划");
            Row header = manufacturing.createRow(2);
            String[] headers = {"工号", "入库期", "产品\n类型", "条线", "工序", "计划开始", "完工日期", "标准周期",
                "见证计划状态", "监造协议", "执行工区"};
            for (int i = 0; i < headers.length; i++)
            {
                header.createCell(i).setCellValue(headers[i]);
            }
            String[][] rows = {
                {"PS-001", "26/04", "30万全氢冷", "定子", "装配", "2026-11-01", "2026-11-05", "5", "", "", "试装"},
                {"PS-002", "26/04", "30万全氢冷", "定线", "包扎", "2026-11-06", "2026-11-08", "3", "", "已签订", "线圈"}
            };
            for (int rowIndex = 0; rowIndex < rows.length; rowIndex++)
            {
                Row row = manufacturing.createRow(rowIndex + 3);
                for (int columnIndex = 0; columnIndex < rows[rowIndex].length; columnIndex++)
                {
                    row.createCell(columnIndex).setCellValue(rows[rowIndex][columnIndex]);
                }
            }
            createHeaderOnlySheet(workbook, "行动项跟踪");
            workbook.write(output);
        }
        return new MockMultipartFile(
            "file",
            "生产调度计划2025年11月调度会纪要1031.xlsx",
            "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet",
            output.toByteArray());
    }

    private MockMultipartFile dispatchExcelWithInvalidRows() throws Exception
    {
        ByteArrayOutputStream output = new ByteArrayOutputStream();
        try (Workbook workbook = new XSSFWorkbook())
        {
            Sheet manufacturing = workbook.createSheet("制造作业计划");
            Row header = manufacturing.createRow(0);
            String[] headers = {"工号", "工序", "计划开始日期", "计划完工日期", "是否监造", "执行工区"};
            for (int i = 0; i < headers.length; i++)
            {
                header.createCell(i).setCellValue(headers[i]);
            }
            String[][] rows = {
                {"PS-001", "装配", "2026-12-01", "2026-12-05", "是", "试装"},
                {"PS-002", "包扎", "错误日期", "2026-12-08", "是", "未知工区"}
            };
            for (int rowIndex = 0; rowIndex < rows.length; rowIndex++)
            {
                Row row = manufacturing.createRow(rowIndex + 1);
                for (int columnIndex = 0; columnIndex < rows[rowIndex].length; columnIndex++)
                {
                    row.createCell(columnIndex).setCellValue(rows[rowIndex][columnIndex]);
                }
            }
            createHeaderOnlySheet(workbook, "行动项跟踪");
            workbook.write(output);
        }
        return new MockMultipartFile(
            "file",
            "dispatch-errors.xlsx",
            "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet",
            output.toByteArray());
    }

    private MockMultipartFile dateValidationExcel(String fileName, Object[][] rows) throws Exception
    {
        ByteArrayOutputStream output = new ByteArrayOutputStream();
        try (Workbook workbook = new XSSFWorkbook())
        {
            Sheet manufacturing = workbook.createSheet("制造作业计划");
            Row header = manufacturing.createRow(0);
            String[] headers = {"工号", "工序", "计划开始日期", "计划完工日期", "是否监造"};
            for (int i = 0; i < headers.length; i++)
            {
                header.createCell(i).setCellValue(headers[i]);
            }
            for (int rowIndex = 0; rowIndex < rows.length; rowIndex++)
            {
                Row row = manufacturing.createRow(rowIndex + 1);
                for (int columnIndex = 0; columnIndex < rows[rowIndex].length; columnIndex++)
                {
                    Object value = rows[rowIndex][columnIndex];
                    if (value instanceof Number number)
                    {
                        row.createCell(columnIndex).setCellValue(number.doubleValue());
                    }
                    else
                    {
                        row.createCell(columnIndex).setCellValue(String.valueOf(value));
                    }
                }
            }
            createHeaderOnlySheet(workbook, "行动项跟踪");
            workbook.write(output);
        }
        return new MockMultipartFile(
            "file",
            fileName,
            "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet",
            output.toByteArray());
    }

    private MockMultipartFile largeDispatchExcel(int rowCount, List<Integer> invalidRowIndexes) throws Exception
    {
        ByteArrayOutputStream output = new ByteArrayOutputStream();
        try (Workbook workbook = new XSSFWorkbook())
        {
            Sheet sheet = workbook.createSheet("制造作业计划");
            Row header = sheet.createRow(0);
            String[] headers = {"工号", "工序", "计划开始日期", "计划完工日期", "是否监造", "执行工区"};
            for (int i = 0; i < headers.length; i++)
            {
                header.createCell(i).setCellValue(headers[i]);
            }
            for (int i = 0; i < rowCount; i++)
            {
                Row row = sheet.createRow(i + 1);
                row.createCell(0).setCellValue("PS-" + i);
                row.createCell(1).setCellValue("装配");
                row.createCell(2).setCellValue("2027-01-01");
                row.createCell(3).setCellValue("2027-01-02");
                row.createCell(4).setCellValue("是");
                row.createCell(5).setCellValue(invalidRowIndexes.contains(i) ? "未知工区" : "试装");
            }
            createHeaderOnlySheet(workbook, "行动项跟踪");
            workbook.write(output);
        }
        return new MockMultipartFile("file", "large.xlsx",
            "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet", output.toByteArray());
    }

    private MockMultipartFile legacyDispatchExcelWithFormulaError() throws Exception
    {
        ByteArrayOutputStream output = new ByteArrayOutputStream();
        try (Workbook workbook = new HSSFWorkbook())
        {
            Sheet sheet = workbook.createSheet("制造作业计划");
            Row header = sheet.createRow(0);
            String[] headers = {"工号", "工序", "计划开始日期", "计划完工日期", "是否监造"};
            for (int i = 0; i < headers.length; i++)
            {
                header.createCell(i).setCellValue(headers[i]);
            }
            Row row = sheet.createRow(1);
            row.createCell(0).setCellValue("PS-XLS");
            row.createCell(1).setCellValue("装配");
            row.createCell(2).setCellFormula("1/0");
            row.createCell(3).setCellValue("2027-05-02");
            row.createCell(4).setCellValue("是");
            createHeaderOnlySheet(workbook, "行动项跟踪");
            workbook.write(output);
        }
        return new MockMultipartFile("file", "legacy.xls", "application/vnd.ms-excel", output.toByteArray());
    }

    private MockMultipartFile legacyDispatchExcelWithLocalizedDateFormat() throws Exception
    {
        ByteArrayOutputStream output = new ByteArrayOutputStream();
        try (Workbook workbook = new HSSFWorkbook())
        {
            Sheet sheet = workbook.createSheet("制造作业计划");
            Row header = sheet.createRow(0);
            String[] headers = {"工号", "工序", "计划开始日期", "计划完工日期", "是否监造"};
            for (int i = 0; i < headers.length; i++)
            {
                header.createCell(i).setCellValue(headers[i]);
            }
            CellStyle dateStyle = workbook.createCellStyle();
            dateStyle.setDataFormat((short) 31);
            Row row = sheet.createRow(1);
            row.createCell(0).setCellValue("PS-LOCALIZED-DATE");
            row.createCell(1).setCellValue("装配");
            row.createCell(2).setCellValue(46668D);
            row.getCell(2).setCellStyle(dateStyle);
            row.createCell(3).setCellValue(46669D);
            row.getCell(3).setCellStyle(dateStyle);
            row.createCell(4).setCellValue("是");
            createHeaderOnlySheet(workbook, "行动项跟踪");
            workbook.write(output);
        }
        return new MockMultipartFile("file", "dispatch-localized-date.xls",
            "application/vnd.ms-excel", output.toByteArray());
    }

    private MockMultipartFile legacyDispatchExcelWithInvalidLocalizedDateSerial() throws Exception
    {
        ByteArrayOutputStream output = new ByteArrayOutputStream();
        try (Workbook workbook = new HSSFWorkbook())
        {
            Sheet sheet = workbook.createSheet("制造作业计划");
            Row header = sheet.createRow(0);
            String[] headers = {"工号", "工序", "计划开始日期", "计划完工日期", "是否监造"};
            for (int i = 0; i < headers.length; i++)
            {
                header.createCell(i).setCellValue(headers[i]);
            }
            CellStyle dateStyle = workbook.createCellStyle();
            dateStyle.setDataFormat((short) 31);
            Row row = sheet.createRow(1);
            row.createCell(0).setCellValue("PS-INVALID-LOCALIZED-DATE");
            row.createCell(1).setCellValue("装配");
            row.createCell(2).setCellValue(-1D);
            row.getCell(2).setCellStyle(dateStyle);
            row.createCell(3).setCellValue(46669D);
            row.getCell(3).setCellStyle(dateStyle);
            row.createCell(4).setCellValue("是");
            createHeaderOnlySheet(workbook, "行动项跟踪");
            workbook.write(output);
        }
        return new MockMultipartFile("file", "dispatch-invalid-localized-date.xls",
            "application/vnd.ms-excel", output.toByteArray());
    }

    private SfDispatchPlan exportPlan(Long planId, String planCycle)
    {
        SfDispatchPlan plan = new SfDispatchPlan();
        plan.setPlanId(planId);
        plan.setPlanCycle(planCycle);
        plan.setMeetingTitle("调度会");
        plan.setSourceFileName("source.xlsx");
        plan.setCreateTime(new Date(planId * 1000));
        return plan;
    }

    private SfDispatchPlanDetail exportDetail(Long planId, String jobNo)
    {
        SfDispatchPlanDetail detail = new SfDispatchPlanDetail();
        detail.setPlanId(planId);
        detail.setDetailId(planId * 10);
        detail.setJobNo(jobNo);
        detail.setProcessName("装配");
        detail.setPlanStartDate(new Date(planId * 1000));
        detail.setPlanFinishDate(new Date(planId * 1000 + 500));
        detail.setWitnessPlanStatus(0);
        detail.setWorkArea("1");
        return detail;
    }

    private void createHeaderOnlySheet(Workbook workbook, String sheetName)
    {
        workbook.createSheet(sheetName).createRow(0).createCell(0).setCellValue("标题");
    }

    private SfDispatchPlanDetail detail(String workArea)
    {
        SfDispatchPlanDetail detail = new SfDispatchPlanDetail();
        detail.setJobNo("PS-001");
        detail.setProcessName("装配");
        detail.setPlanStartDate(new Date());
        detail.setPlanFinishDate(new Date());
        detail.setWorkArea(workArea);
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

    private void assertXlsxRgb(CellStyle style, String expectedArgb)
    {
        XSSFCellStyle xssfStyle = (XSSFCellStyle) style;
        assertEquals(expectedArgb, xssfStyle.getFillForegroundXSSFColor().getARGBHex());
    }

    private void setField(String name, Object value) throws Exception
    {
        Field field = SfDispatchPlanServiceImpl.class.getDeclaredField(name);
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
