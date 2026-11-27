package com.liangyu.system.service.impl;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

import com.liangyu.common.core.domain.entity.SysMenu;
import com.liangyu.common.exception.ServiceException;
import com.liangyu.system.domain.SfDictData;
import com.liangyu.system.domain.SfSupplierWitnessPlan;
import com.liangyu.system.domain.SfWitnessNotice;
import com.liangyu.system.domain.vo.CurrentViewExportScope;
import com.liangyu.system.domain.vo.ExportViewColumn;
import com.liangyu.system.domain.vo.ExportViewSnapshot;
import com.liangyu.system.domain.vo.SfWitnessNoticeCurrentViewExportRequest;
import com.liangyu.system.mapper.SfNuclearQualityPlanMapper;
import com.liangyu.system.mapper.SfSupplierWitnessPlanMapper;
import com.liangyu.system.mapper.SfWitnessNoticeMapper;
import com.liangyu.system.mapper.SysMenuMapper;
import com.liangyu.system.service.ISfDictDataService;
import com.liangyu.system.service.ISysFormCodeService;
import com.liangyu.system.service.ISysTableColumnPreferenceService;
import java.io.ByteArrayInputStream;
import java.util.Date;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.apache.poi.ss.usermodel.DataFormatter;
import org.apache.poi.ss.usermodel.WorkbookFactory;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

/** 供方通知不再填写工序，见证点仍须有效字典值；来源计划及未操作历史值不被改写。 */
class SupplierWitnessNoticeDraftTest
{
    private final SfWitnessNoticeServiceImpl service = spy(new SfWitnessNoticeServiceImpl());
    private final SfSupplierWitnessPlanServiceImpl sourceService = spy(new SfSupplierWitnessPlanServiceImpl());
    private final SfSupplierWitnessPlanMapper plans = mock(SfSupplierWitnessPlanMapper.class);
    private final SfWitnessNoticeMapper notices = mock(SfWitnessNoticeMapper.class);
    private final ISfDictDataService dictionaries = mock(ISfDictDataService.class);
    private final AtomicReference<SfWitnessNotice> saved = new AtomicReference<>();
    private SfSupplierWitnessPlan source;

    @BeforeEach void setup()
    {
        var request = new MockHttpServletRequest();
        request.setServletPath("/planManagement/supplierWitnessNotice/from-supplier-plan/1");
        RequestContextHolder.setRequestAttributes(new ServletRequestAttributes(request));
        var menu = new SysMenu(); menu.setMenuId(20L); menu.setMenuType("C");
        menu.setPerms("planManagement:supplierWitnessPlan:list");
        var menus = mock(SysMenuMapper.class);
        when(menus.selectMenuList(any())).thenReturn(List.of(menu));
        var point = point();
        var process = new SfDictData(); process.setDictValue("P1"); process.setDictLabel("标准工序");
        when(dictionaries.selectDictDataByType(20L, "witness_point")).thenReturn(List.of(point));
        when(dictionaries.selectDictDataByType(20L, "plan_process")).thenReturn(List.of(process));
        when(dictionaries.selectDictDataByDictType("witness_point")).thenReturn(List.of(point));
        when(dictionaries.selectDictDataByDictType("plan_process")).thenReturn(List.of(process));
        ReflectionTestUtils.setField(sourceService, "menuMapper", menus);
        ReflectionTestUtils.setField(sourceService, "dictDataService", dictionaries);
        ReflectionTestUtils.setField(sourceService, "supplierWitnessPlanMapper", plans);
        ReflectionTestUtils.setField(service, "supplierWitnessPlanService", sourceService);
        ReflectionTestUtils.setField(service, "dictDataService", dictionaries);
        ReflectionTestUtils.setField(service, "witnessNoticeMapper", notices);
        ReflectionTestUtils.setField(service, "nuclearQualityPlanMapper", mock(SfNuclearQualityPlanMapper.class));
        var codes = mock(ISysFormCodeService.class);
        when(codes.nextCode(any(), anyString())).thenReturn("GF-TEST-1");
        ReflectionTestUtils.setField(service, "formCodeService", codes);
        source = new SfSupplierWitnessPlan(); source.setPlanId(1L); source.setPlanStatus(2); source.setVersion(3);
        // 固定来源日期，避免系统日期超过夹具的见证结束日期后导致关联用例失败。
        source.setJobNo("JOB-1"); source.setComponentName("部件");
        source.setPlannedWitnessDate(java.sql.Date.valueOf("2026-11-25"));
        source.setWitnessPoint("检查"); source.setSourcePlanId(10L); source.setSourceRowKey("row:unmatched");
        source.setSourceSnapshotJson("{\"planId\":10,\"sourceRowKey\":\"row:unmatched\",\"procedure\":\"检查\","
                + "\"witnessPointOrigin\":\"quality-plan-text\",\"matchStatus\":\"unmatched\"}");
        when(plans.selectSupplierWitnessPlanByIdForUpdate(1L)).thenReturn(source);
        doNothing().when(sourceService).bindCreatedNotice(anyLong(), anyLong(), anyString(), anyString(), anyLong());
        when(notices.insertWitnessNotice(any())).thenAnswer(call -> {
            SfWitnessNotice notice = call.getArgument(0); notice.setNoticeId(20L); saved.set(notice); return 1;
        });
        doAnswer(call -> saved.get()).when(service).selectWitnessNoticeById(20L, 7L);
    }

    @AfterEach void cleanup() { RequestContextHolder.resetRequestAttributes(); }

    @Test void createsDraftWithUniqueLabelCodeWithoutRewritingThePlan()
    {
        String snapshot = source.getSourceSnapshotJson();
        SfWitnessNotice draft = service.createFromSupplierPlan(1L, "tester", 7L);
        assertEquals("W1", draft.getWitnessPoint());
        assertEquals("", draft.getPlanProcess());
        assertEquals(1L, draft.getSupplierPlanId());
        assertEquals(3, draft.getSupplierPlanVersion());
        assertEquals(source.getPlannedWitnessDate(), draft.getWitnessDate());
        assertEquals(source.getPlannedWitnessDate(), draft.getPlannedWitnessDate());
        assertEquals("检查", source.getWitnessPoint());
        assertEquals(snapshot, source.getSourceSnapshotJson());
        verify(sourceService).bindCreatedNotice(1L, 20L, "GF-TEST-1", "tester", 7L);
        verify(plans, never()).updateSupplierWitnessPlan(any());
    }

    @Test void createsDraftWithoutInventingDatesWhenSourceDateIsMissing()
    {
        source.setPlannedWitnessDate(null);
        source.setNoticeDate(null);
        SfWitnessNotice draft = service.createFromSupplierPlan(1L, "tester", 7L);
        assertEquals(1L, draft.getSupplierPlanId());
        assertNull(draft.getPlannedWitnessDate());
        assertNull(draft.getWitnessDate());
        assertNull(draft.getNoticeDate());
        assertNull(source.getPlannedWitnessDate());
        verify(notices).insertWitnessNotice(draft);
        verify(sourceService).bindCreatedNotice(1L, 20L, "GF-TEST-1", "tester", 7L);
        verify(plans, never()).updateSupplierWitnessPlan(any());
    }

    @Test void missingDateDoesNotBypassPlanStatusValidation()
    {
        source.setPlannedWitnessDate(null);
        source.setPlanStatus(3);
        assertEquals("请选择待发通知单状态的供方见证计划", assertThrows(ServiceException.class,
                () -> service.createFromSupplierPlan(1L, "tester", 7L)).getMessage());
        verify(notices, never()).insertWitnessNotice(any());
    }

    @Test void linkingSourceUsesTheSameUniqueLabelCode()
    {
        SfWitnessNotice draft = completeNotice(); draft.setNoticeId(20L); draft.setStatus(0);
        draft.setPlanProcess("OLD-P"); draft.setWitnessPoint("OLD-W"); saved.set(draft);
        when(notices.selectWitnessNoticeByIdForUpdate(20L)).thenReturn(draft);
        service.linkSupplierWitnessPlan(20L, 1L, "tester", 7L);
        assertEquals("W1", draft.getWitnessPoint());
        assertEquals("", draft.getPlanProcess());
        assertEquals(1L, draft.getSupplierPlanId());
        verify(notices).updateWitnessNotice(draft);
        assertEquals("检查", source.getWitnessPoint());
    }

    @Test void validWitnessPointIsInheritedWithoutSupplierProcess()
    {
        source.setWitnessPoint("W1"); source.setPlanProcess("P1");
        SfWitnessNotice draft = service.createFromSupplierPlan(1L, "tester", 7L);
        assertEquals("W1", draft.getWitnessPoint());
        assertEquals("", draft.getPlanProcess());
        assertEquals("P1", source.getPlanProcess());
    }

    @Test void unmatchedOrAmbiguousSourceTextStaysEmpty()
    {
        var other = point(); other.setDictLabel("其他见证点");
        when(dictionaries.selectDictDataByDictType("witness_point")).thenReturn(List.of(other));
        assertEquals("", service.createFromSupplierPlan(1L, "tester", 7L).getWitnessPoint());
        var duplicate = point(); duplicate.setDictValue("W2");
        when(dictionaries.selectDictDataByDictType("witness_point")).thenReturn(List.of(point(), duplicate));
        assertEquals("", service.createFromSupplierPlan(1L, "tester", 7L).getWitnessPoint());
        when(dictionaries.selectDictDataByDictType("witness_point")).thenReturn(List.of());
        assertEquals("", service.createFromSupplierPlan(1L, "tester", 7L).getWitnessPoint());
        verify(plans, never()).updateSupplierWitnessPlan(any());
    }

    @Test void validCodeTakesPriorityOverAnotherOptionsLabel()
    {
        source.setWitnessPoint("W1");
        var other = point(); other.setDictValue("W2"); other.setDictLabel("W1");
        when(dictionaries.selectDictDataByDictType("witness_point")).thenReturn(List.of(point(), other));
        assertEquals("W1", service.createFromSupplierPlan(1L, "tester", 7L).getWitnessPoint());
    }

    @Test void labelMatchIsExactAndInheritedCodePassesSubmissionValidation()
    {
        var similar = point(); similar.setDictLabel("检查（补充）");
        when(dictionaries.selectDictDataByDictType("witness_point")).thenReturn(List.of(similar));
        assertEquals("", service.createFromSupplierPlan(1L, "tester", 7L).getWitnessPoint());
        when(dictionaries.selectDictDataByDictType("witness_point")).thenReturn(List.of(point()));
        SfWitnessNotice draft = completeNotice();
        draft.setWitnessPoint(service.createFromSupplierPlan(1L, "tester", 7L).getWitnessPoint());
        assertDoesNotThrow(() -> ReflectionTestUtils.invokeMethod(service, "validateCurrentStage", draft));
    }

    @org.junit.jupiter.params.ParameterizedTest
    @org.junit.jupiter.params.provider.ValueSource(strings = {"", "USER-POINT"})
    void openingAnExistingDraftPreservesUserSelectionOrExplicitClearing(String selection)
    {
        SfWitnessNotice draft = service.createFromSupplierPlan(1L, "tester", 7L);
        draft.setWitnessPoint(selection); draft.setPlanProcess("P1");
        when(notices.selectActiveWitnessNoticeBySupplierPlanId(1L)).thenReturn(draft);
        assertSame(draft, service.createFromSupplierPlan(1L, "tester", 7L));
        assertEquals(selection, draft.getWitnessPoint());
        assertEquals("P1", draft.getPlanProcess());
        verify(notices, times(1)).insertWitnessNotice(any());
        verify(notices, never()).updateWitnessNotice(any());
    }

    @Test void missingWitnessPointBlocksSubmissionButProcessIsNotRequired()
    {
        SfWitnessNotice draft = completeNotice();
        draft.setWitnessPoint(""); draft.setPlanProcess("");
        assertEquals("请填写见证点", validationFailure(draft));
        draft.setWitnessPoint("W1");
        assertDoesNotThrow(() -> ReflectionTestUtils.invokeMethod(service, "validateCurrentStage", draft));
    }

    @Test void rawTextCannotBePostedAsASupplierDictionaryCode()
    {
        SfWitnessNotice draft = completeNotice(); draft.setWitnessPoint("检查");
        assertTrue(validationFailure(draft).contains("见证点"));
        draft.setWitnessPoint("W1"); draft.setPlanProcess("标准工序");
        ReflectionTestUtils.invokeMethod(service, "normalize", draft);
        assertEquals("", draft.getPlanProcess());
        assertDoesNotThrow(() -> ReflectionTestUtils.invokeMethod(service, "validateCurrentStage", draft));
    }

    @Test void dictionaryDisabledAfterDraftCreationBlocksSubmission()
    {
        source.setWitnessPoint("W1"); source.setPlanProcess("P1");
        SfWitnessNotice draft = service.createFromSupplierPlan(1L, "tester", 7L);
        draft.setWorkArea("AREA-1"); draft.setNoticeDate(new Date());
        draft.setFormJson(completeNotice().getFormJson());
        assertDoesNotThrow(() -> ReflectionTestUtils.invokeMethod(service, "validateCurrentStage", draft));
        when(dictionaries.selectDictDataByDictType("witness_point")).thenReturn(List.of());
        assertEquals("请选择有效的见证点", validationFailure(draft));
        when(dictionaries.selectDictDataByDictType("witness_point")).thenReturn(List.of(point()));
        when(dictionaries.selectDictDataByDictType("plan_process")).thenReturn(List.of());
        assertDoesNotThrow(() -> ReflectionTestUtils.invokeMethod(service, "validateCurrentStage", draft));
    }

    @Test void factorySubmissionKeepsItsExistingValidation()
    {
        SfWitnessNotice draft = completeNotice(); draft.setCategoryType(0);
        draft.setWitnessPoint("厂内原值"); draft.setPlanProcess("厂内原值");
        assertDoesNotThrow(() -> ReflectionTestUtils.invokeMethod(service, "validateCurrentStage", draft));
        ReflectionTestUtils.invokeMethod(service, "normalize", draft);
        assertEquals("厂内原值", draft.getPlanProcess());
        draft.setPlanProcess("");
        assertEquals("请填写工序名称", validationFailure(draft));
    }

    @org.junit.jupiter.params.ParameterizedTest
    @org.junit.jupiter.params.provider.ValueSource(ints = {0, 1, 2, 3})
    void savingAnySupplierStageClearsLegacyOrForgedProcess(int stage)
    {
        SfWitnessNotice draft = completeNotice(); draft.setNoticeId(20L); draft.setStage(stage);
        draft.setInternalAttendJson("{\"qualityDefaultsApplied\":true}");
        ReflectionTestUtils.invokeMethod(service, "normalize", draft);
        assertEquals("", draft.getPlanProcess());
        draft.setPlanProcess("旧客户端伪造工序");
        when(notices.updateWitnessNotice(draft)).thenReturn(1);
        assertEquals(1, (Integer) ReflectionTestUtils.invokeMethod(service, "persistWitnessNotice", draft));
        assertEquals("", draft.getPlanProcess());
        verify(notices).updateWitnessNotice(draft);
    }

    @Test void linkedLegacySupplierDoesNotRequireProcessOrChangeClassification()
    {
        SfWitnessNotice draft = completeNotice(); draft.setCategoryType(0); draft.setSupplierPlanId(1L);
        ReflectionTestUtils.invokeMethod(service, "normalize", draft);
        assertEquals("", draft.getPlanProcess());
        assertEquals(0, draft.getCategoryType());
        assertDoesNotThrow(() -> ReflectionTestUtils.invokeMethod(service, "validateCurrentStage", draft));
    }

    @org.junit.jupiter.params.ParameterizedTest
    @org.junit.jupiter.params.provider.ValueSource(ints = {0, 1, 2, 3})
    void savingAnyFactoryStageKeepsProcess(int stage)
    {
        SfWitnessNotice draft = completeNotice(); draft.setCategoryType(0); draft.setStage(stage);
        draft.setInternalAttendJson("{\"qualityDefaultsApplied\":true}");
        ReflectionTestUtils.invokeMethod(service, "normalize", draft);
        ReflectionTestUtils.invokeMethod(service, "persistWitnessNotice", draft);
        assertEquals("P1", draft.getPlanProcess());
        verify(notices).updateWitnessNotice(draft);
    }

    @org.junit.jupiter.params.ParameterizedTest
    @org.junit.jupiter.params.provider.ValueSource(booleans = {true, false})
    void currentViewExcelKeepsSavedProcessWithoutReadingSource(boolean supplier) throws Exception
    {
        var httpRequest = new MockHttpServletRequest();
        httpRequest.setServletPath(supplier ? "/planManagement/supplierWitnessNotice/export" : "/planManagement/witnessNotice/export");
        RequestContextHolder.setRequestAttributes(new ServletRequestAttributes(httpRequest));
        SfWitnessNotice notice = completeNotice(); notice.setNoticeId(20L); notice.setCategoryType(supplier ? 1 : 0);
        if (supplier) notice.setSupplierPlanId(1L); else notice.setInternalPlanId(10L);
        ReflectionTestUtils.invokeMethod(service, "normalize", notice);
        doReturn(List.of(notice)).when(service).selectWitnessNoticeList(any());
        ReflectionTestUtils.setField(service, "currentViewExportColumnTitleResolver",
                new CurrentViewExportColumnTitleResolver(mock(ISysTableColumnPreferenceService.class)));
        var column = new ExportViewColumn(); column.setColumnKey("planProcess");
        var view = new ExportViewSnapshot(); view.setColumns(List.of(column));
        view.setTableName(supplier ? "plan-supplier-witness-notice" : "plan-witness-notice");
        var request = new SfWitnessNoticeCurrentViewExportRequest(); request.setScope(CurrentViewExportScope.ALL); request.setView(view);
        var response = new MockHttpServletResponse();
        service.exportCurrentView(response, request);
        try (var workbook = WorkbookFactory.create(new ByteArrayInputStream(response.getContentAsByteArray())))
        {
            var sheet = workbook.getSheetAt(0);
            assertEquals("工序名称", sheet.getRow(0).getCell(0).getStringCellValue());
            assertEquals(supplier ? "" : "P1", new DataFormatter().formatCellValue(sheet.getRow(1).getCell(0)));
        }
        verify(notices, never()).selectSupplierWitnessPlanById(anyLong());
        verify(notices, never()).selectInternalWitnessPlanById(anyLong());
    }

    private String validationFailure(SfWitnessNotice notice)
    {
        return assertThrows(ServiceException.class,
                () -> ReflectionTestUtils.invokeMethod(service, "validateCurrentStage", notice)).getMessage();
    }

    private SfDictData point()
    {
        var point = new SfDictData(); point.setDictValue("W1"); point.setDictLabel("检查"); return point;
    }

    private SfWitnessNotice completeNotice()
    {
        var notice = new SfWitnessNotice(); notice.setCategoryType(1); notice.setProductType(1); notice.setStage(0);
        notice.setJobNo("JOB-1"); notice.setComponentName("部件");
        notice.setWitnessPoint("W1"); notice.setPlanProcess("P1");
        notice.setWitnessDate(java.sql.Date.valueOf("2026-11-25"));
        notice.setNoticeDate(java.sql.Date.valueOf("2026-11-25")); notice.setWorkArea("AREA-1");
        notice.setFormJson("{\"witnessLocation\":\"见证地点\",\"witnessEndDate\":\"2026-11-25\"}");
        return notice;
    }
}
