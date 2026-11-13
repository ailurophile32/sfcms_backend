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
@org.junit.jupiter.api.extension.ExtendWith(com.liangyu.system.utils.IntegrityTestSupport.class)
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
    void importKeepsNonDateTextAndAllowsBlankProcessAndDates() throws Exception
    {
        useDictionary(List.of(item("总装", "P001", "0")));
        try (XSSFWorkbook workbook = new XSSFWorkbook(); ByteArrayOutputStream out = new ByteArrayOutputStream())
        {
            Sheet sheet = workbook.createSheet("11月");
            writeImportSheet(sheet, "J-TEXT", "");
            sheet.getRow(1).getCell(2).setCellValue("");
            sheet.getRow(1).getCell(3).setCellValue("已完工");
            workbook.write(out);

            Map<String, Object> result = service.importDispatchPlan(new MockMultipartFile("file", "dispatch.xlsx",
                "application/octet-stream", out.toByteArray()), "2026-11", "测试", "tester");

            assertEquals(false, result.get("failed"));
            ArgumentCaptor<SfDispatchPlanDetail> detail = ArgumentCaptor.forClass(SfDispatchPlanDetail.class);
            verify(mapper).insertDispatchPlanDetail(detail.capture());
            assertEquals("", detail.getValue().getProcessName());
            assertNull(detail.getValue().getPlanStartDate());
            assertNull(detail.getValue().getPlanFinishDate());
            assertEquals("", detail.getValue().getPlanStartText());
            assertEquals("已完工", detail.getValue().getPlanFinishText());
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

    @Test
    void dispatchDuplicateFiveFieldsWithDifferentDatesFailsAtOriginalRow() throws Exception
    {
        useDictionary(List.of(item("总装", "P1", "0")));
        try (XSSFWorkbook workbook = new XSSFWorkbook(); MockedStatic<ExcelImportErrorFileUtils> errors = mockStatic(ExcelImportErrorFileUtils.class))
        {
            Sheet sheet = workbook.createSheet("11月"); writeImportSheet(sheet, "A", "总装");
            Row second = sheet.createRow(2);
            for (int i = 0; i < 6; i++) second.createCell(i).setCellValue(sheet.getRow(1).getCell(i).getStringCellValue());
            second.getCell(3).setCellValue("2026-12-01");
            ByteArrayOutputStream out = new ByteArrayOutputStream(); workbook.write(out);
            Map<String, Object> result = service.prepareConfirmedImport(new MockMultipartFile("file", "dispatch.xlsx", "application/octet-stream", out.toByteArray()), "日期任意", "测试");
            assertEquals(true, result.get("failed")); assertEquals(0, result.get("success"));
            var error = (com.liangyu.system.domain.vo.SfDispatchImportErrorVo) ((List<?>) result.get("errors")).get(0);
            assertEquals(3, error.getRowNumber()); assertTrue(error.getMessage().contains("重复"));
            verify(mapper, never()).insertDispatchPlan(any());
        }
    }

    @Test
    void missingMonthSheetFailsWithoutCreatingPlan() throws Exception
    {
        try (XSSFWorkbook workbook = new XSSFWorkbook())
        {
            writeImportSheet(workbook.createSheet("制造作业计划"), "A", "总装");
            ServiceException error = assertThrows(ServiceException.class, () -> service.locateManufacturingSheet(workbook));
            assertTrue(error.getMessage().contains("缺少月份工作表"));
            verify(mapper, never()).insertDispatchPlan(any());
        }
    }

    @Test
    void firstMonthSheetWinsEvenWhenMultipleMonthsExist() throws Exception
    {
        try (XSSFWorkbook workbook = new XSSFWorkbook())
        {
            workbook.createSheet("说明"); workbook.createSheet("10月"); workbook.createSheet("11月");
            assertEquals("10月", service.locateManufacturingSheet(workbook).getSheetName());
        }
    }

    @Test
    void confirmedPreviewNeverWritesAndMissingTypeReusesExistingAgreement()
    {
        try (MockedStatic<com.liangyu.common.utils.SecurityUtils> security = syncSecurity())
        {
            SyncHarness h = syncHarness("");
            when(h.mapper.selectAgreements(anyList())).thenReturn(List.of(syncAgreement("A", "T")));
            Map<String, Object> preview = h.service.preview("dispatch", syncFile(), "任意日期", "测试");
            assertEquals("sync_preview", preview.get("status"));
            assertTrue(((List<?>) preview.get("changes")).isEmpty());
            assertTrue(preview.get("warnings").toString().contains("缺少产品类型"));
            verify(h.dispatch, never()).saveConfirmedImport(anyList(), anyString(), anyString(), anyString(), anyString());
            verify(h.mapper, never()).insertDrafts(anyList(), anyString(), anyString());
        }
    }

    @Test
    void confirmedImportRequiresManualChoiceAndAllNoStillCreatesExactlyOneNewPlan()
    {
        try (MockedStatic<com.liangyu.common.utils.SecurityUtils> security = syncSecurity())
        {
            SyncHarness h = syncHarness("T");
            Map<String, Object> preview = h.service.preview("dispatch", syncFile(), "任意日期", "测试");
            String token = (String) preview.get("previewToken");
            assertThrows(ServiceException.class, () -> h.service.confirm("dispatch", syncFile(), "任意日期", "测试", token,
                Map.of("create", false, "modify", false, "delete", false), java.util.Set.of()));
            verify(h.dispatch, never()).saveConfirmedImport(anyList(), anyString(), anyString(), anyString(), anyString());
            Map<String, Object> saved = h.service.confirm("dispatch", syncFile(), "任意日期", "测试", token,
                Map.of("create", false, "modify", false, "delete", false), java.util.Set.of("create"));
            assertEquals(100L, saved.get("planId"));
            assertSame(saved, h.service.confirm("dispatch", syncFile(), "任意日期", "测试", token,
                Map.of("create", false, "modify", false, "delete", false), java.util.Set.of("create")));
            verify(h.dispatch, times(1)).saveConfirmedImport(anyList(), anyString(), anyString(), anyString(), anyString());
            verify(h.mapper, never()).insertDrafts(anyList(), anyString(), anyString());
            verify(h.agreements, never()).refreshDecomposeStatusByJobNos(any());
        }
    }

    @Test
    void staleBaselineAndTamperedParametersCannotCommit()
    {
        try (MockedStatic<com.liangyu.common.utils.SecurityUtils> security = syncSecurity())
        {
            SyncHarness h = syncHarness("T");
            String token = (String) h.service.preview("dispatch", syncFile(), "任意日期", "测试").get("previewToken");
            assertThrows(ServiceException.class, () -> h.service.confirm("dispatch", syncFile(), "换日期", "测试", token, Map.of(), java.util.Set.of()));
            when(h.mapper.selectLatestPlanIds()).thenReturn(Map.of("dispatchPlanId", 11L, "componentPlanId", 20L));
            assertThrows(ServiceException.class, () -> h.service.confirm("dispatch", syncFile(), "任意日期", "测试", token, Map.of(), java.util.Set.of()));
            verify(h.dispatch, never()).saveConfirmedImport(anyList(), anyString(), anyString(), anyString(), anyString());
        }
    }

    @Test
    void previewBindsFileNameContentTitleMenuAndUser() throws Exception
    {
        try (MockedStatic<com.liangyu.common.utils.SecurityUtils> security = syncSecurity())
        {
            SyncHarness h = syncHarness("T");
            MockMultipartFile original = syncFile();
            String token = (String) h.service.preview("dispatch", original, "任意日期", "测试").get("previewToken");
            MockMultipartFile renamed = new MockMultipartFile("file", "renamed.xlsx", original.getContentType(), original.getBytes());
            MockMultipartFile changed = new MockMultipartFile("file", original.getOriginalFilename(), original.getContentType(), new byte[] { 9 });
            assertThrows(ServiceException.class, () -> h.service.confirm("dispatch", renamed, "任意日期", "测试", token, Map.of(), java.util.Set.of()));
            assertThrows(ServiceException.class, () -> h.service.confirm("dispatch", changed, "任意日期", "测试", token, Map.of(), java.util.Set.of()));
            assertThrows(ServiceException.class, () -> h.service.confirm("dispatch", original, "任意日期", "其他标题", token, Map.of(), java.util.Set.of()));
            assertThrows(ServiceException.class, () -> h.service.confirm("component", original, "任意日期", "测试", token, Map.of(), java.util.Set.of()));
            security.when(com.liangyu.common.utils.SecurityUtils::getUserId).thenReturn(2L);
            assertThrows(ServiceException.class, () -> h.service.confirm("dispatch", original, "任意日期", "测试", token, Map.of(), java.util.Set.of()));
            verify(h.dispatch, never()).saveConfirmedImport(anyList(), anyString(), anyString(), anyString(), anyString());
            verify(h.mapper, never()).lockImports();
        }
    }

    @Test
    void missingProcessKeepsAgreementAndProtectsStartedWitness()
    {
        try (MockedStatic<com.liangyu.common.utils.SecurityUtils> security = syncSecurity())
        {
            SyncHarness h = syncHarness("T");
            when(h.mapper.selectAgreements(anyList())).thenReturn(List.of(syncAgreement("A", "T")));
            when(h.mapper.selectRows("dispatch", 10L)).thenReturn(List.of(syncRow("A", "P1", "T"), syncRow("A", "P2", "T")));
            Map<String, Object> witness = syncWitness("A", "P2", 1L);
            when(h.mapper.selectWitnessPlans(anyList())).thenReturn(List.of(witness));
            List<Map<String, Object>> changes = (List<Map<String, Object>>) h.service.preview("dispatch", syncFile(), "日期", "测试").get("changes");
            assertEquals(1, changes.size());
            assertEquals("witness", changes.get(0).get("targetType"));
            assertEquals("delete", changes.get(0).get("action"));
            assertEquals(false, changes.get(0).get("executable"));
            witness.put("workflow_instance_id", null);
            changes = (List<Map<String, Object>>) h.service.preview("dispatch", syncFile(), "日期", "测试").get("changes");
            assertEquals(true, changes.get(0).get("executable"));
        }
    }

    @Test
    void otherLatestPlanAndProtectedWitnessPreventAgreementDeletion()
    {
        try (MockedStatic<com.liangyu.common.utils.SecurityUtils> security = syncSecurity())
        {
            SyncHarness h = syncHarness("T");
            when(h.mapper.selectRows("dispatch", 10L)).thenReturn(List.of(syncRow("B", "P1", "T")));
            when(h.mapper.selectRows("component", 20L)).thenReturn(List.of(syncRow("B", "P1", "T")));
            // 无关的人工协议 C 不在前后计划工号内，即使查询结果含它也不成为候选。
            when(h.mapper.selectAgreements(anyList())).thenReturn(List.of(syncAgreement("A", "T"), syncAgreement("B", "T"), syncAgreement("C", "T")));
            List<Map<String, Object>> changes = (List<Map<String, Object>>) h.service.preview("dispatch", syncFile(), "日期", "测试").get("changes");
            assertTrue(changes.isEmpty());
            when(h.mapper.selectRows("component", 20L)).thenReturn(List.of());
            when(h.mapper.selectWitnessPlans(anyList())).thenReturn(List.of(syncWitness("B", "P1", 9L)));
            changes = (List<Map<String, Object>>) h.service.preview("dispatch", syncFile(), "日期", "测试").get("changes");
            Map<String, Object> agreement = changes.stream().filter(c -> "agreement".equals(c.get("targetType"))).findFirst().orElseThrow();
            assertEquals("B", agreement.get("jobNo"));
            assertEquals(false, agreement.get("executable"));
        }
    }

    @Test
    void conflictingProductTypeNeedsModifyAndUnknownTypeNeverOverwritesAgreement()
    {
        try (MockedStatic<com.liangyu.common.utils.SecurityUtils> security = syncSecurity())
        {
            SyncHarness h = syncHarness("X");
            when(h.mapper.selectAgreements(anyList())).thenReturn(List.of(syncAgreement("A", "T")));
            List<Map<String, Object>> changes = (List<Map<String, Object>>) h.service.preview("dispatch", syncFile(), "日期", "测试").get("changes");
            assertEquals("modify", changes.get(0).get("action"));
            assertEquals("T", changes.get(0).get("beforeValue"));
            assertEquals("X", changes.get(0).get("afterValue"));
            assertEquals(false, changes.get(0).get("executable"));
            when(h.mapper.selectTemplateProductTypes()).thenReturn(List.of("T", "X"));
            changes = (List<Map<String, Object>>) h.service.preview("dispatch", syncFile(), "日期", "测试").get("changes");
            assertEquals(true, changes.get(0).get("executable"));
        }
    }

    @Test
    void dateSyncRebindsDispatchSourceAndRollbackDoesNotCacheSuccess()
    {
        try (MockedStatic<com.liangyu.common.utils.SecurityUtils> security = syncSecurity())
        {
            SyncHarness h = syncHarness("T");
            var detail = (SfDispatchPlanDetail) ((List<?>) h.dispatch.prepareConfirmedImport(syncFile(), "日期", "测试").get("rows")).get(0);
            detail.setPlanFinishDate(new Date(172800000));
            Map<String, Object> newRow = syncRow("A", "P1", "T"); newRow.put("finishDate", new Date(172800000));
            when(h.mapper.selectRows("dispatch", 10L)).thenReturn(List.of(syncRow("A", "P1", "T")));
            when(h.mapper.selectRows("dispatch", 100L)).thenReturn(List.of(newRow));
            when(h.mapper.selectAgreements(anyList())).thenReturn(List.of(syncAgreement("A", "T")));
            Map<String, Object> witness = syncWitness("A", "P1", null); witness.put("match_offset", 2); witness.put("notice_work_days", 3);
            when(h.mapper.selectWitnessPlans(anyList())).thenReturn(List.of(witness));
            when(h.mapper.updateWitnesses(anyList(), anyString())).thenReturn(0);
            String token = (String) h.service.preview("dispatch", syncFile(), "日期", "测试").get("previewToken");
            Map<String, Boolean> choices = Map.of("create", false, "modify", true, "delete", false);
            assertThrows(ServiceException.class, () -> h.service.confirm("dispatch", syncFile(), "日期", "测试", token, choices, java.util.Set.of("modify")));
            verify((PlatformTransactionManager) ReflectionTestUtils.getField(h.service, "transactionManager")).rollback(any());
            when(h.mapper.updateWitnesses(anyList(), anyString())).thenReturn(1);
            h.service.confirm("dispatch", syncFile(), "日期", "测试", token, choices, java.util.Set.of("modify"));
            ArgumentCaptor<List<Map<String, Object>>> updates = ArgumentCaptor.forClass(List.class);
            verify(h.mapper, times(2)).updateWitnesses(updates.capture(), eq("tester"));
            Map<String, Object> update = updates.getValue().get(0);
            assertEquals(100L, update.get("sourcePlanId")); assertEquals("dispatch:200", update.get("sourceRowKey"));
            assertEquals(new Date(345600000), update.get("plannedWitnessDate"));
            assertEquals(new Date(86400000), update.get("noticeDate"));
            verify(h.dispatch, times(2)).saveConfirmedImport(anyList(), anyString(), anyString(), anyString(), anyString());
        }
    }

    @Test
    void componentDateSyncUsesStartDateAndKeepsAgreementSourceId()
    {
        try (MockedStatic<com.liangyu.common.utils.SecurityUtils> security = syncSecurity())
        {
            SyncHarness h = syncHarness("T");
            var detail = (com.liangyu.system.domain.SfComponentPlanDetail) ((List<?>) h.component.prepareConfirmedImport(syncFile(), "2030-01").get("rows")).get(0);
            detail.setStartDate(new Date(86400000)); detail.setFinishDate(new Date(172800000));
            Map<String, Object> newRow = syncRow("A", "P1", "T"); newRow.put("startDate", new Date(86400000)); newRow.put("finishDate", new Date(172800000));
            when(h.mapper.selectRows("component", 20L)).thenReturn(List.of(syncRow("A", "P1", "T")));
            when(h.mapper.selectRows("component", 100L)).thenReturn(List.of(newRow));
            when(h.mapper.selectAgreements(anyList())).thenReturn(List.of(syncAgreement("A", "T")));
            Map<String, Object> witness = syncWitness("A", "P1", null); witness.put("match_offset", 2); witness.put("source_type", 3);
            witness.put("source_plan_id", 65L); witness.put("source_row_key", "agreement:65:component:20:200:template:5"); witness.put("template_id", 5L);
            when(h.mapper.selectWitnessPlans(anyList())).thenReturn(List.of(witness));
            when(h.mapper.updateWitnesses(anyList(), anyString())).thenReturn(1);
            String token = (String) h.service.preview("component", syncFile(), "2030-01", null).get("previewToken");
            h.service.confirm("component", syncFile(), "2030-01", null, token, Map.of("create", false, "modify", true, "delete", false), java.util.Set.of("modify"));
            ArgumentCaptor<List<Map<String, Object>>> updates = ArgumentCaptor.forClass(List.class);
            verify(h.mapper).updateWitnesses(updates.capture(), eq("tester"));
            Map<String, Object> update = updates.getValue().get(0);
            assertEquals(65L, update.get("sourcePlanId"));
            assertEquals("agreement:65:component:100:200:template:5", update.get("sourceRowKey"));
            assertEquals(new Date(259200000), update.get("plannedWitnessDate"));
        }
    }

    @Test
    void componentRealWorkbookAllowsMissingProductTypeAndRejectsDuplicateFourFields() throws Exception
    {
        SfComponentPlanServiceImpl component = new SfComponentPlanServiceImpl();
        SfImportTemplateService template = mock(SfImportTemplateService.class);
        ReflectionTestUtils.setField(component, "importTemplateService", template);
        when(template.importDictionaryItems("component", "work_area")).thenReturn(List.of(item("工区", "W", "0")));
        when(template.importDictionaryItems("component", "plan_process")).thenReturn(List.of(item("工序", "P1", "0")));
        try (XSSFWorkbook workbook = new XSSFWorkbook(); MockedStatic<ExcelImportErrorFileUtils> errors = mockStatic(ExcelImportErrorFileUtils.class))
        {
            workbook.createSheet("说明");
            Sheet sheet = workbook.createSheet("部套件计划");
            String[] headers = {"工号", "名称", "工序", "生产工区", "开工日期", "完工日期", "参考图号"};
            String[] values = {"A", "部件", "工序", "工区", "2026-10-01", "2026-12-01", "图1"};
            Row head = sheet.createRow(0); Row first = sheet.createRow(1);
            for (int n = 0; n < headers.length; n++) { head.createCell(n).setCellValue(headers[n]); first.createCell(n).setCellValue(values[n]); }
            ByteArrayOutputStream out = new ByteArrayOutputStream(); workbook.write(out);
            Map<String, Object> valid = component.prepareConfirmedImport(new MockMultipartFile("file", "parts.xlsx", "application/octet-stream", out.toByteArray()), "2030-01");
            assertEquals(1, ((List<?>) valid.get("rows")).size());
            assertNull(valid.get("failed"));
            Row duplicate = sheet.createRow(2);
            for (int n = 0; n < values.length; n++) duplicate.createCell(n).setCellValue(n == 6 ? "图2" : values[n]);
            out.reset(); workbook.write(out);
            Map<String, Object> failed = component.prepareConfirmedImport(new MockMultipartFile("file", "parts.xlsx", "application/octet-stream", out.toByteArray()), "2030-01");
            assertEquals(true, failed.get("failed"));
            assertEquals(0, failed.get("success"));
            assertTrue(failed.get("errors").toString().contains("重复"));
        }
    }

    /** 显式启用时连接测试库验证真实 MyBatis 绑定与 PostgreSQL 类型，全程回滚业务记录。 */
    @Test
    @org.junit.jupiter.api.condition.EnabledIfSystemProperty(named = "sfj.planImportDatabaseCheck", matches = "true")
    void confirmedImportMapperExecutesOnPostgresAndRollsBack() throws Exception
    {
        java.nio.file.Path configFile = java.nio.file.Path.of("../liangyu-admin/src/main/resources/application-dev.yml");
        Map<String, Object> config = new org.yaml.snakeyaml.Yaml().load(java.nio.file.Files.readString(configFile));
        Map<String, Object> master = (Map<String, Object>) ((Map<?, ?>) ((Map<?, ?>) ((Map<?, ?>) config.get("spring")).get("datasource")).get("druid")).get("master");
        String url = org.springframework.util.SystemPropertyUtils.resolvePlaceholders((String) master.get("url"));
        url = url.replace("/sfjzcms?", "/sfjzcms_test?");
        assertTrue(url.contains("/sfjzcms_test?"), "此检查只能使用测试库");
        var datasource = new org.apache.ibatis.datasource.unpooled.UnpooledDataSource("org.postgresql.Driver", url,
            org.springframework.util.SystemPropertyUtils.resolvePlaceholders((String) master.get("username")),
            org.springframework.util.SystemPropertyUtils.resolvePlaceholders((String) master.get("password")));
        var configuration = new org.apache.ibatis.session.Configuration(new org.apache.ibatis.mapping.Environment("import-check",
            new org.apache.ibatis.transaction.jdbc.JdbcTransactionFactory(), datasource));
        for (String name : List.of("PlanDetailFilterSqlMapper", "SfPlanImportSyncMapper", "SfDispatchPlanMapper", "SfComponentPlanMapper", "SfSupervisionAgreementMapper"))
        {
            String resource = "mapper/system/" + name + ".xml";
            try (var stream = getClass().getClassLoader().getResourceAsStream(resource))
            { new org.apache.ibatis.builder.xml.XMLMapperBuilder(stream, configuration, resource, configuration.getSqlFragments()).parse(); }
        }
        var factory = new org.apache.ibatis.session.SqlSessionFactoryBuilder().build(configuration);
        try (var session = factory.openSession(false))
        {
            var connection = session.getConnection();
            var storage = session.getMapper(com.liangyu.system.mapper.SfPlanImportSyncMapper.class);
            storage.lockImports();
            String job = "CODEX-IMPORT-" + java.util.UUID.randomUUID();
            long dispatchId;
            try (var statement = connection.createStatement(); var rs = statement.executeQuery("insert into sf_dispatch_plan(plan_cycle,meeting_title,meeting_date,imported_flag,create_by,create_time) values ('test','test',current_date,1,'admin',localtimestamp) returning plan_id"))
            { rs.next(); dispatchId = rs.getLong(1); }
            long componentId;
            try (var statement = connection.createStatement(); var rs = statement.executeQuery("insert into sf_component_plan(plan_month,source_file_name,imported_flag,create_by,create_time) values ('2099-01','test.xlsx',1,'admin',localtimestamp) returning plan_id"))
            { rs.next(); componentId = rs.getLong(1); }
            try (var statement = connection.createStatement())
            { assertEquals(1, statement.executeUpdate("insert into sf_component_plan(plan_month,source_file_name,imported_flag,create_by,create_time) values ('2099-01','again.xlsx',1,'admin',localtimestamp)")); }
            SfDispatchPlanDetail detail = new SfDispatchPlanDetail();
            detail.setJobNo(job); detail.setProductType(""); detail.setProductionLine("部件"); detail.setProcessName("工序"); detail.setProcessValue("P1"); detail.setWorkArea("W");
            detail.setPlanStartDate(new Date(0)); detail.setPlanFinishDate(new Date(86400000));
            assertEquals(1, storage.insertDispatchRows(List.of(detail), dispatchId, "admin"));
            var first = new com.liangyu.system.domain.SfComponentPlanDetail();
            first.setJobNo(job); first.setProductType(""); first.setRefDrawingNo(""); first.setComponentName("部件"); first.setProcessName("工序"); first.setProcessValue("P1"); first.setWorkArea("W"); first.setStartDate(new Date(0)); first.setFinishDate(new Date(86400000));
            var second = new com.liangyu.system.domain.SfComponentPlanDetail();
            org.springframework.beans.BeanUtils.copyProperties(first, second); second.setWorkArea("W2");
            assertEquals(2, storage.insertComponentRows(List.of(first, second), componentId, "admin"));
            assertEquals(1, storage.insertDrafts(List.of(Map.of("jobNo", job, "productType", "T")), "admin", "test.xlsx"));
            List<Map<String, Object>> agreements = storage.selectAgreements(List.of(job));
            assertEquals(0, ((Number) agreements.get(0).get("maintenance_status")).intValue());
            Long agreementId = ((Number) agreements.get(0).get("agreement_id")).longValue();
            var maintained = session.getMapper(com.liangyu.system.mapper.SfSupervisionAgreementMapper.class)
                .selectSupervisionAgreementById(agreementId);
            maintained.setSourceFileName("");
            assertEquals(1, session.getMapper(com.liangyu.system.mapper.SfSupervisionAgreementMapper.class)
                .updateSupervisionAgreement(maintained));
            assertEquals("test.xlsx", storage.selectAgreements(List.of(job)).get(0).get("source_file_name"));
            assertEquals(1, ((Number) storage.selectAgreements(List.of(job)).get(0).get("maintenance_status")).intValue());
            assertEquals(1, storage.updateAgreementTypes(List.of(Map.of("agreementId", agreementId, "productType", "X")), "admin"));
            Long detailId = ((Number) storage.selectRows("dispatch", dispatchId).get(0).get("detailId")).longValue();
            assertEquals("", storage.selectRows("dispatch", dispatchId).get(0).get("productType"));
            assertEquals("X", session.getMapper(SfDispatchPlanMapper.class).selectDispatchPlanDetailById(detailId).getProductType());
            assertEquals("X", session.getMapper(com.liangyu.system.mapper.SfComponentPlanMapper.class)
                .selectComponentPlanDetailById(((Number) storage.selectRows("component", componentId).get(0).get("detailId")).longValue()).getProductType());
            SfDispatchPlanDetail filter = new SfDispatchPlanDetail(); filter.setPlanId(dispatchId); filter.setProductType("X");
            assertEquals(1, session.getMapper(SfDispatchPlanMapper.class).selectDispatchPlanDetailList(filter).size());
            filter.getParams().put("optionColumn", "productType"); filter.getParams().put("optionKeyword", "X");
            assertEquals("X", session.getMapper(SfDispatchPlanMapper.class).selectDispatchPlanDetailFilterOptions(filter).get(0).get("value"));
            var componentFilter = new com.liangyu.system.domain.SfComponentPlanDetail(); componentFilter.setPlanId(componentId); componentFilter.setProductType("X");
            componentFilter.getParams().put("optionColumn", "productType"); componentFilter.getParams().put("optionKeyword", "X");
            assertEquals("X", session.getMapper(com.liangyu.system.mapper.SfComponentPlanMapper.class).selectComponentPlanDetailFilterOptions(componentFilter).get(0).get("value"));
            long witnessId = -System.currentTimeMillis();
            try (var statement = connection.prepareStatement("insert into sf_internal_witness_plan(plan_id,job_no,source_type,source_plan_id,source_detail_id) values (?,?,1,?,?)"))
            { statement.setLong(1,witnessId); statement.setString(2,job); statement.setLong(3,dispatchId); statement.setLong(4,detailId); assertEquals(1,statement.executeUpdate()); }
            Map<String, Object> update = Map.of("planId", witnessId, "sourcePlanId", dispatchId, "sourceDetailId", detailId, "sourceRowKey", "dispatch:" + detailId,
                "productType", "X", "plannedWitnessDate", new Date(86400000), "noticeDate", new Date(0));
            assertEquals(1, storage.updateWitnesses(List.of(update), "admin"));
            try (var statement = connection.prepareStatement("insert into sf_witness_notice(notice_id,notice_no,internal_plan_id) values (?,?,?)"))
            { statement.setLong(1,witnessId); statement.setString(2,job); statement.setLong(3,witnessId); statement.executeUpdate(); }
            assertEquals(0, storage.updateWitnesses(List.of(update), "admin"));
            assertEquals(0, storage.deleteWitnesses(List.of(witnessId), "admin"));
            storage.selectLatestPlanIds(); storage.lockRows("dispatch", dispatchId); storage.lockAgreements(List.of(job)); storage.lockWitnessPlans(List.of(job));
            session.rollback();
        }
    }

    /** 在既有回归套件中验证新协调服务，事务和存储边界均可观察。 */
    private SyncHarness syncHarness(String productType)
    {
        SfPlanImportSyncService sync = new SfPlanImportSyncService();
        com.liangyu.system.mapper.SfPlanImportSyncMapper storage = mock(com.liangyu.system.mapper.SfPlanImportSyncMapper.class);
        SfDispatchPlanServiceImpl dispatch = mock(SfDispatchPlanServiceImpl.class);
        SfComponentPlanServiceImpl component = mock(SfComponentPlanServiceImpl.class);
        ISfSupervisionAgreementService agreements = mock(ISfSupervisionAgreementService.class);
        PlatformTransactionManager tx = mock(PlatformTransactionManager.class);
        SfImportTemplateService template = mock(SfImportTemplateService.class);
        when(tx.getTransaction(any())).thenReturn(new SimpleTransactionStatus());
        ReflectionTestUtils.setField(sync, "mapper", storage);
        ReflectionTestUtils.setField(sync, "dispatchService", dispatch);
        ReflectionTestUtils.setField(sync, "componentService", component);
        ReflectionTestUtils.setField(sync, "agreementService", agreements);
        ReflectionTestUtils.setField(sync, "notificationService", mock(com.liangyu.system.service.ISysNotificationService.class));
        ReflectionTestUtils.setField(sync, "transactionManager", tx);
        ReflectionTestUtils.setField(sync, "importTemplateService", template);
        when(template.importDictionaryItems(anyString(), anyString())).thenReturn(List.of(item("工区", "W", "0")));
        when(storage.selectLatestPlanIds()).thenReturn(Map.of("dispatchPlanId", 10L, "componentPlanId", 20L));
        when(storage.selectRows(anyString(), anyLong())).thenReturn(List.of());
        when(storage.selectRows("dispatch", 100L)).thenReturn(List.of(syncRow("A", "P1", productType)));
        when(storage.selectAgreements(anyList())).thenReturn(List.of());
        when(storage.selectWitnessPlans(anyList())).thenReturn(List.of());
        when(storage.selectTemplateProductTypes()).thenReturn(List.of("T"));
        SfDispatchPlanDetail detail = new SfDispatchPlanDetail();
        detail.setJobNo("A"); detail.setProductType(productType); detail.setProductionLine("部件");
        detail.setProcessName("工序"); detail.setProcessValue("P1"); detail.setWorkArea("W");
        detail.setPlanStartDate(new Date(0)); detail.setPlanFinishDate(new Date(86400000));
        detail.getParams().put("importRowNumber", 2);
        when(dispatch.prepareConfirmedImport(any(), anyString(), anyString())).thenReturn(Map.of("rows", List.of(detail)));
        when(dispatch.saveConfirmedImport(anyList(), anyString(), anyString(), anyString(), anyString())).thenAnswer(call -> new java.util.HashMap<>(Map.of("planId", 100L, "total", 1, "success", 1)));
        var part = new com.liangyu.system.domain.SfComponentPlanDetail();
        part.setJobNo("A"); part.setProductType(productType); part.setComponentName("部件"); part.setProcessName("工序");
        part.setProcessValue("P1"); part.setWorkArea("W"); part.setStartDate(new Date(0)); part.setFinishDate(new Date(86400000));
        part.getParams().put("importRowNumber", 2);
        when(component.prepareConfirmedImport(any(), anyString())).thenReturn(Map.of("rows", List.of(part)));
        when(component.saveConfirmedImport(anyList(), anyString(), anyString(), anyString())).thenAnswer(call -> new java.util.HashMap<>(Map.of("planId", 100L, "total", 1, "success", 1)));
        return new SyncHarness(sync, storage, dispatch, agreements, component);
    }

    private MockedStatic<com.liangyu.common.utils.SecurityUtils> syncSecurity()
    {
        MockedStatic<com.liangyu.common.utils.SecurityUtils> security = mockStatic(com.liangyu.common.utils.SecurityUtils.class);
        security.when(com.liangyu.common.utils.SecurityUtils::getUserId).thenReturn(1L);
        security.when(com.liangyu.common.utils.SecurityUtils::getUsername).thenReturn("tester");
        security.when(() -> com.liangyu.common.utils.SecurityUtils.hasPermi(anyString())).thenReturn(true);
        return security;
    }

    private MockMultipartFile syncFile() { return new MockMultipartFile("file", "plan.xlsx", "application/octet-stream", new byte[]{1}); }
    private Map<String, Object> syncRow(String job, String process, String type)
    {
        Map<String, Object> row = new java.util.HashMap<>();
        row.put("jobNo", job); row.put("productType", type); row.put("componentName", "部件"); row.put("processName", "工序");
        row.put("processValue", process); row.put("workArea", "W"); row.put("startDate", new Date(0)); row.put("finishDate", new Date(86400000));
        row.put("planId", 100L); row.put("detailId", 200L); return row;
    }
    private Map<String, Object> syncAgreement(String job, String type)
    {
        return Map.of("factory_job_no_capacity", job, "product_type", type, "agreement_id", (long) job.charAt(0));
    }
    private Map<String, Object> syncWitness(String job, String process, Long workflow)
    {
        Map<String, Object> row = new java.util.HashMap<>();
        row.put("job_no", job); row.put("product_type", "T"); row.put("component_name", "部件"); row.put("plan_process_name", "工序");
        row.put("plan_process_value", process); row.put("work_area_value", "W"); row.put("source_type", 1);
        row.put("plan_id", 300L); row.put("plan_status", 0); row.put("workflow_instance_id", workflow); return row;
    }
    private record SyncHarness(SfPlanImportSyncService service, com.liangyu.system.mapper.SfPlanImportSyncMapper mapper,
        SfDispatchPlanServiceImpl dispatch, ISfSupervisionAgreementService agreements, SfComponentPlanServiceImpl component) { }

    private void useDictionary(List<SfDictData> items)
    {
        when(dictionaries.selectDictDataByDictType("plan_process")).thenReturn(items);
        when(templates.importDictionaryItems("dispatch", "plan_process")).thenReturn(items);
        when(templates.importDictionaryItems("dispatch", "work_area")).thenReturn(List.of(item("测试工区", "AREA1", "0")));
        when(dictionaries.selectDictDataByDictType("work_area")).thenReturn(List.of(item("测试工区", "AREA1", "0")));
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
            writeImportSheet(workbook.createSheet("11月"), "B0300H30J006", process);
            workbook.write(out);
            return new MockMultipartFile("file", "dispatch.xlsx", "application/octet-stream", out.toByteArray());
        }
    }

    private void writeImportSheet(Sheet sheet, String jobNo, String process)
    {
        Row header = sheet.createRow(0);
        String[] names = {"工号", "工序", "计划开始日期", "计划完工日期", "条线", "执行工区"};
        String[] values = {jobNo, process, "2026-11-10", "2026-11-10", "转子", "测试工区"};
        Row row = sheet.createRow(1);
        for (int i = 0; i < names.length; i++)
        {
            header.createCell(i).setCellValue(names[i]);
            row.createCell(i).setCellValue(values[i]);
        }
    }
}
