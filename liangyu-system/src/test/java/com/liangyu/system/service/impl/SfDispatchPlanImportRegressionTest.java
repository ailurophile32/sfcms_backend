package com.liangyu.system.service.impl;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

import java.io.ByteArrayOutputStream;
import java.util.Date;
import java.util.List;
import java.util.Map;
import java.util.stream.IntStream;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.mockito.MockedStatic;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.SimpleTransactionStatus;
import com.liangyu.common.exception.ServiceException;
import com.liangyu.common.utils.poi.ExcelImportErrorFileUtils;
import com.liangyu.system.domain.SfDictData;
import com.liangyu.system.domain.SfDispatchImportLog;
import com.liangyu.system.domain.SfDispatchPlan;
import com.liangyu.system.domain.SfDispatchPlanDetail;
import com.liangyu.system.mapper.SfDispatchImportLogMapper;
import com.liangyu.system.mapper.SfDispatchPlanMapper;
import com.liangyu.system.service.ISfDictDataService;
import com.liangyu.system.service.ISfSupervisionAgreementService;

/** 调度导入回归：通过公开入口验证字典匹配、错误提示与日志长度，不连接业务数据库。 */
class SfDispatchPlanImportRegressionTest
{
    private SfDispatchPlanServiceImpl service;
    private SfDispatchPlanMapper mapper;
    private SfDispatchImportLogMapper logMapper;
    private ISfDictDataService dictionaries;
    private SfImportTemplateService templates;

    @BeforeEach
    void setUp()
    {
        service = spy(new SfDispatchPlanServiceImpl());
        mapper = mock(SfDispatchPlanMapper.class);
        logMapper = mock(SfDispatchImportLogMapper.class);
        dictionaries = mock(ISfDictDataService.class);
        templates = mock(SfImportTemplateService.class);
        PlatformTransactionManager transactions = mock(PlatformTransactionManager.class);
        when(transactions.getTransaction(any())).thenReturn(new SimpleTransactionStatus());
        ReflectionTestUtils.setField(service, "dispatchPlanMapper", mapper);
        ReflectionTestUtils.setField(service, "importLogMapper", logMapper);
        ReflectionTestUtils.setField(service, "dictDataService", dictionaries);
        ReflectionTestUtils.setField(service, "importTemplateService", templates);
        ReflectionTestUtils.setField(service, "transactionManager", transactions);
        ReflectionTestUtils.setField(service, "supervisionAgreementService", mock(ISfSupervisionAgreementService.class));
        when(mapper.insertDispatchPlan(any())).thenReturn(1);
        when(mapper.insertDispatchPlanDetail(any())).thenReturn(1);
    }

    @ParameterizedTest
    @ValueSource(strings = {"转子敲阻尼槽锲 配木块", "定子敲槽锲 接头下嵌线台", "转 子（总装）、检查"})
    void importAndSaveUseSameNormalizedLabel(String label) throws Exception
    {
        useDictionary(List.of(item(label, "P001", "0")));
        Map<String, Object> result = service.importDispatchPlan(workbook(label), "2026-11", "测试", "tester");

        assertEquals(false, result.get("failed"));
        assertEquals(1, result.get("success"));
        ArgumentCaptor<SfDispatchPlanDetail> detail = ArgumentCaptor.forClass(SfDispatchPlanDetail.class);
        verify(mapper).insertDispatchPlanDetail(detail.capture());
        assertEquals("P001", detail.getValue().getProcessValue());
        ArgumentCaptor<SfDispatchImportLog> log = ArgumentCaptor.forClass(SfDispatchImportLog.class);
        verify(logMapper).insertDispatchImportLog(log.capture());
        assertNull(log.getValue().getRemark());
    }

    @Test
    void importSelectsVisibleMonthSheetInsteadOfHiddenAuxiliarySheet() throws Exception
    {
        useDictionary(List.of(item("总装", "P001", "0")));
        try (XSSFWorkbook workbook = new XSSFWorkbook(); ByteArrayOutputStream out = new ByteArrayOutputStream())
        {
            writeImportSheet(workbook.createSheet("DT纪要填写"), "HIDDEN-JOB", "总装");
            workbook.setSheetHidden(0, true);
            writeImportSheet(workbook.createSheet("11月 "), "VISIBLE-JOB", "总装");
            workbook.write(out);

            MockMultipartFile file = new MockMultipartFile("file", "dispatch.xlsx", "application/octet-stream",
                out.toByteArray());
            Map<String, Object> result = service.importDispatchPlan(file, "2026-11", "测试", "tester");

            assertEquals(false, result.get("failed"));
            assertEquals(1, result.get("total"));
            ArgumentCaptor<SfDispatchPlanDetail> detail = ArgumentCaptor.forClass(SfDispatchPlanDetail.class);
            verify(mapper).insertDispatchPlanDetail(detail.capture());
            assertEquals("VISIBLE-JOB", detail.getValue().getJobNo());
        }
    }

    @Test
    void saveStillAcceptsStoredCode()
    {
        useDictionary(List.of(item("总装", "P001", "0")));
        assertEquals(1, service.insertDispatchPlan(plan("p001"), "tester"));
        ArgumentCaptor<SfDispatchPlanDetail> detail = ArgumentCaptor.forClass(SfDispatchPlanDetail.class);
        verify(mapper).insertDispatchPlanDetail(detail.capture());
        assertEquals("P001", detail.getValue().getProcessValue());
    }

    @Test
    void missingProcessDoesNotListHundredsOfOptions()
    {
        useDictionary(IntStream.range(0, 555).mapToObj(i -> item("候选工序" + i, "P" + i, "0")).toList());
        ServiceException error = assertThrows(ServiceException.class,
            () -> service.insertDispatchPlan(plan("不存在的工序"), "tester"));
        assertTrue(error.getMessage().contains("不存在的工序"));
        assertFalse(error.getMessage().contains("候选工序"));
        assertTrue(error.getMessage().length() < 100);
        verify(mapper, never()).insertDispatchPlanDetail(any());
    }

    @Test
    void disabledAndAmbiguousLabelsRemainRejected()
    {
        useDictionary(List.of(item("转 子", "P001", "1")));
        assertThrows(ServiceException.class, () -> service.insertDispatchPlan(plan("转子"), "tester"));
        useDictionary(List.of(item("转 子", "P001", "0"), item("转子", "P002", "0")));
        ServiceException error = assertThrows(ServiceException.class,
            () -> service.insertDispatchPlan(plan("转子"), "tester"));
        assertTrue(error.getMessage().contains("多个启用字典项"));
        verify(mapper, never()).insertDispatchPlanDetail(any());
    }

    @ParameterizedTest
    @ValueSource(ints = {499, 500, 501, 6000})
    void failedImportLimitsPersistedRemarkAndPreservesResponse(int length) throws Exception
    {
        useDictionary(List.of(item("总装", "P001", "0")));
        String prefix = "本批业务数据已回滚；";
        String reason = "错".repeat(length - prefix.length());
        doThrow(new ServiceException(reason)).when(service).insertDispatchPlan(any(), anyString());
        try (MockedStatic<ExcelImportErrorFileUtils> ignored = mockStatic(ExcelImportErrorFileUtils.class))
        {
            Map<String, Object> result = service.importDispatchPlan(workbook("总装"), "2026-11", "测试", "tester");
            ArgumentCaptor<SfDispatchImportLog> log = ArgumentCaptor.forClass(SfDispatchImportLog.class);
            verify(logMapper).insertDispatchImportLog(log.capture());
            assertEquals(Math.min(500, length), log.getValue().getRemark().length());
            assertEquals(prefix + reason, result.get("remark"));
            assertEquals(prefix + reason, result.get("message"));
            assertEquals(true, result.get("failed"));
            verify(logMapper).batchInsertDispatchImportLogError(anyList());
        }
    }

    private void useDictionary(List<SfDictData> items)
    {
        when(dictionaries.selectDictDataByDictType("plan_process")).thenReturn(items);
        when(templates.importDictionaryItems("dispatch", "plan_process")).thenReturn(items);
    }

    private SfDictData item(String label, String value, String status)
    {
        SfDictData item = new SfDictData();
        item.setDictLabel(label);
        item.setDictValue(value);
        item.setStatus(status);
        item.setDelFlag("0");
        return item;
    }

    private SfDispatchPlan plan(String process)
    {
        SfDispatchPlan plan = new SfDispatchPlan();
        plan.setPlanCycle("2026-11");
        plan.setMeetingTitle("测试");
        SfDispatchPlanDetail detail = new SfDispatchPlanDetail();
        detail.setJobNo("B0300H30J006");
        detail.setProcessName(process);
        detail.setPlanStartDate(new Date(0));
        detail.setPlanFinishDate(new Date(0));
        plan.setDetails(List.of(detail));
        return plan;
    }

    private MockMultipartFile workbook(String process) throws Exception
    {
        try (XSSFWorkbook workbook = new XSSFWorkbook(); ByteArrayOutputStream out = new ByteArrayOutputStream())
        {
            writeImportSheet(workbook.createSheet("制造作业计划"), "B0300H30J006", process);
            workbook.write(out);
            return new MockMultipartFile("file", "dispatch.xlsx", "application/octet-stream", out.toByteArray());
        }
    }

    private void writeImportSheet(Sheet sheet, String jobNo, String process)
    {
        Row header = sheet.createRow(0);
        String[] names = {"工号", "工序", "计划开始日期", "计划完工日期"};
        String[] values = {jobNo, process, "2026-11-10", "2026-11-10"};
        Row row = sheet.createRow(1);
        for (int i = 0; i < names.length; i++)
        {
            header.createCell(i).setCellValue(names[i]);
            row.createCell(i).setCellValue(values[i]);
        }
    }
}
