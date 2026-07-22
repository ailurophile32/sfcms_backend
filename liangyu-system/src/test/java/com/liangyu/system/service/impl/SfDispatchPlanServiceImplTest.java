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
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Date;
import java.util.List;
import java.util.Map;
import org.apache.poi.ss.usermodel.IndexedColors;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.ss.usermodel.WorkbookFactory;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.ArgumentCaptor;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.mock.web.MockMultipartFile;
import com.liangyu.common.config.LiangYuConfig;
import com.liangyu.common.core.domain.entity.SysDictData;
import com.liangyu.common.exception.ServiceException;
import com.liangyu.common.utils.DateUtils;
import com.liangyu.system.domain.SfDictData;
import com.liangyu.system.domain.SfDispatchImportLog;
import com.liangyu.system.domain.SfDispatchPlan;
import com.liangyu.system.domain.SfDispatchPlanDetail;
import com.liangyu.system.mapper.SfDispatchImportLogMapper;
import com.liangyu.system.mapper.SfDispatchPlanMapper;
import com.liangyu.system.service.ISfDictDataService;
import com.liangyu.system.service.ISysDictTypeService;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.json.JsonMapper;

/**
 * 生产调度计划元数据治理回归测试。
 *
 * 功能职责：验证工区和是否监造字典映射、工作表契约、历史别名及导入状态反馈。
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
        ISysDictTypeService sysDictTypeService = mock(ISysDictTypeService.class);
        setField("dispatchPlanMapper", mapper);
        setField("importLogMapper", importLogMapper);
        setField("dictDataService", dictService);
        setField("sysDictTypeService", sysDictTypeService);
        when(dictService.selectDictDataByDictType("work_area"))
            .thenReturn(List.of(dict("试装", "1"), dict("线圈", "2")));
        when(sysDictTypeService.selectDictDataByType("sys_yes_no"))
            .thenReturn(List.of(systemDict("是", "Y", "Y"), systemDict("否", "N", "N")));
        when(mapper.insertDispatchPlan(any(SfDispatchPlan.class))).thenAnswer(invocation -> {
            SfDispatchPlan plan = invocation.getArgument(0);
            plan.setPlanId(7L);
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
    void metaMarksOnlyActionItemSheetAsRequired()
    {
        Map<String, Object> meta = service.selectDispatchPlanMeta();
        @SuppressWarnings("unchecked")
        Map<String, Object> excel = (Map<String, Object>) meta.get("excel");
        @SuppressWarnings("unchecked")
        List<Map<String, Object>> sheets = (List<Map<String, Object>>) excel.get("sheets");

        assertEquals(List.of("制造作业计划", "行动项跟踪", "外部服务", "设备修理", "人员能力"),
            sheets.stream().map(sheet -> String.valueOf(sheet.get("name"))).toList());
        assertEquals(List.of("行动项跟踪"), sheets.stream()
            .filter(sheet -> Boolean.TRUE.equals(sheet.get("required")))
            .map(sheet -> String.valueOf(sheet.get("name")))
            .toList());
    }

    @Test
    void importTemplateKeepsAllFiveSheets() throws Exception
    {
        MockHttpServletResponse response = new MockHttpServletResponse();

        service.writeImportTemplate(response);

        try (Workbook workbook = new XSSFWorkbook(new ByteArrayInputStream(response.getContentAsByteArray())))
        {
            assertEquals(5, workbook.getNumberOfSheets());
            assertTrue(List.of("制造作业计划", "行动项跟踪", "外部服务", "设备修理", "人员能力").stream()
                .allMatch(sheetName -> workbook.getSheet(sheetName) != null));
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
    void importRecognizesMonthSheetAndMapsAgreementAndWorkArea() throws Exception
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
        assertEquals(List.of("N", "Y"), details.stream().map(SfDispatchPlanDetail::getIsSupervised).toList());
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
            .allMatch(error -> error.getReason().contains("计划完工日期格式不正确")));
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
        assertEquals(2, result.get("skipped"));
        verify(mapper, never()).insertDispatchPlan(any(SfDispatchPlan.class));
        verify(mapper, never()).insertDispatchPlanDetail(any(SfDispatchPlanDetail.class));

        List<com.liangyu.system.domain.SfDispatchImportLogError> errors = importErrors(result);
        assertEquals(1, errors.size(), String.valueOf(result));
        assertTrue(errors.get(0).getReason().contains("计划开始日期格式不正确"));
        assertTrue(errors.get(0).getReason().contains("执行工区[未知工区]在数据字典中不存在或已停用"));

        String errorFileName = String.valueOf(result.get("errorFileName"));
        assertTrue(errorFileName.endsWith("_dispatch-errors_错误标注.xlsx"), errorFileName);
        Path errorFile = tempDirectory.resolve("download").resolve(errorFileName);
        assertTrue(Files.exists(errorFile), errorFile.toString());
        try (Workbook workbook = WorkbookFactory.create(errorFile.toFile()))
        {
            Sheet sheet = workbook.getSheet("制造作业计划");
            Row validRow = sheet.getRow(1);
            Row errorRow = sheet.getRow(2);
            assertEquals(IndexedColors.LIGHT_YELLOW.getIndex(),
                errorRow.getRowStyle().getFillForegroundColor());
            for (int columnIndex = 0; columnIndex <= 5; columnIndex++)
            {
                assertEquals(IndexedColors.LIGHT_YELLOW.getIndex(),
                    errorRow.getCell(columnIndex).getCellStyle().getFillForegroundColor());
            }
            assertEquals(IndexedColors.RED.getIndex(), workbook.getFontAt(
                errorRow.getCell(2).getCellStyle().getFontIndexAsInt()).getColor());
            assertEquals(IndexedColors.RED.getIndex(), workbook.getFontAt(
                errorRow.getCell(5).getCellStyle().getFontIndexAsInt()).getColor());
            assertNotEquals(IndexedColors.RED.getIndex(), workbook.getFontAt(
                errorRow.getCell(1).getCellStyle().getFontIndexAsInt()).getColor());
            assertNotEquals(IndexedColors.LIGHT_YELLOW.getIndex(),
                validRow.getCell(0).getCellStyle().getFillForegroundColor());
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
    void importRejectsSheetNamesThatOnlyContainRequiredName() throws Exception
    {
        Map<String, Object> result = service.importDispatchPlan(
            dispatchExcel(true, "行动项跟踪备份"),
            "2026-09",
            "九月调度会",
            "tester");

        assertEquals(Boolean.TRUE, result.get("failed"));
        assertTrue(importErrors(result).stream()
            .anyMatch(error -> String.valueOf(error.getReason()).contains("行动项跟踪")));
    }

    @SuppressWarnings("unchecked")
    private List<com.liangyu.system.domain.SfDispatchImportLogError> importErrors(
        Map<String, Object> result)
    {
        return (List<com.liangyu.system.domain.SfDispatchImportLogError>) result.get("errors");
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
        detail.setIsSupervised("Y");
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

    private SysDictData systemDict(String label, String value, String isDefault)
    {
        SysDictData dict = new SysDictData();
        dict.setDictLabel(label);
        dict.setDictValue(value);
        dict.setIsDefault(isDefault);
        dict.setStatus("0");
        return dict;
    }

    private void setField(String name, Object value) throws Exception
    {
        Field field = SfDispatchPlanServiceImpl.class.getDeclaredField(name);
        field.setAccessible(true);
        field.set(service, value);
    }
}
