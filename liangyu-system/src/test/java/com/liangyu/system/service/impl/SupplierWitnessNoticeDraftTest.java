package com.liangyu.system.service.impl;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

import com.liangyu.common.core.domain.entity.SysMenu;
import com.liangyu.common.exception.ServiceException;
import com.liangyu.system.domain.SfDictData;
import com.liangyu.system.domain.SfSupplierWitnessPlan;
import com.liangyu.system.domain.SfWitnessNotice;
import com.liangyu.system.mapper.SfNuclearQualityPlanMapper;
import com.liangyu.system.mapper.SfSupplierWitnessPlanMapper;
import com.liangyu.system.mapper.SfWitnessNoticeMapper;
import com.liangyu.system.mapper.SysMenuMapper;
import com.liangyu.system.service.ISfDictDataService;
import com.liangyu.system.service.ISysFormCodeService;
import java.util.Date;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

/** 供方通知与厂内一致：草稿可待完善，正式提交必须选择有效字典值；来源计划不被改写。 */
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

    @Test void createsIncompleteDraftFromVerifiedSourceWithoutRewritingThePlan()
    {
        String snapshot = source.getSourceSnapshotJson();
        SfWitnessNotice draft = service.createFromSupplierPlan(1L, "tester", 7L);
        assertEquals("", draft.getWitnessPoint());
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

    @Test void linkingSourceUsesTheSameIncompleteDraftValues()
    {
        SfWitnessNotice draft = completeNotice(); draft.setNoticeId(20L); draft.setStatus(0);
        draft.setPlanProcess("OLD-P"); draft.setWitnessPoint("OLD-W"); saved.set(draft);
        when(notices.selectWitnessNoticeByIdForUpdate(20L)).thenReturn(draft);
        service.linkSupplierWitnessPlan(20L, 1L, "tester", 7L);
        assertEquals("", draft.getWitnessPoint());
        assertEquals("", draft.getPlanProcess());
        assertEquals(1L, draft.getSupplierPlanId());
        verify(notices).updateWitnessNotice(draft);
        assertEquals("检查", source.getWitnessPoint());
    }

    @Test void validSourceDictionaryCodesAreInheritedUnchanged()
    {
        source.setWitnessPoint("W1"); source.setPlanProcess("P1");
        SfWitnessNotice draft = service.createFromSupplierPlan(1L, "tester", 7L);
        assertEquals("W1", draft.getWitnessPoint());
        assertEquals("P1", draft.getPlanProcess());
    }

    @Test void openingAnExistingDraftDoesNotClearSelectionsMadeByTheUser()
    {
        SfWitnessNotice draft = service.createFromSupplierPlan(1L, "tester", 7L);
        draft.setWitnessPoint("W1"); draft.setPlanProcess("P1");
        when(notices.selectActiveWitnessNoticeBySupplierPlanId(1L)).thenReturn(draft);
        assertSame(draft, service.createFromSupplierPlan(1L, "tester", 7L));
        assertEquals("W1", draft.getWitnessPoint());
        assertEquals("P1", draft.getPlanProcess());
        verify(notices, times(1)).insertWitnessNotice(any());
    }

    @Test void missingDictionaryFieldsBlockSubmissionUntilBothAreSelected()
    {
        SfWitnessNotice draft = completeNotice();
        draft.setWitnessPoint(""); draft.setPlanProcess("");
        assertEquals("请填写见证点", validationFailure(draft));
        draft.setWitnessPoint("W1");
        assertEquals("请填写工序名称", validationFailure(draft));
        draft.setPlanProcess("P1");
        assertDoesNotThrow(() -> ReflectionTestUtils.invokeMethod(service, "validateCurrentStage", draft));
    }

    @Test void rawTextCannotBePostedAsASupplierDictionaryCode()
    {
        SfWitnessNotice draft = completeNotice(); draft.setWitnessPoint("检查");
        assertTrue(validationFailure(draft).contains("见证点"));
        draft.setWitnessPoint("W1"); draft.setPlanProcess("标准工序");
        assertTrue(validationFailure(draft).contains("工序"));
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
        assertEquals("请选择有效的工序名称", validationFailure(draft));
    }

    @Test void factorySubmissionKeepsItsExistingValidation()
    {
        SfWitnessNotice draft = completeNotice(); draft.setCategoryType(0);
        draft.setWitnessPoint("厂内原值"); draft.setPlanProcess("厂内原值");
        assertDoesNotThrow(() -> ReflectionTestUtils.invokeMethod(service, "validateCurrentStage", draft));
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
        notice.setWitnessDate(new Date()); notice.setNoticeDate(new Date()); notice.setWorkArea("AREA-1");
        notice.setFormJson("{\"witnessLocation\":\"见证地点\",\"witnessEndDate\":\"2026-11-25\"}");
        return notice;
    }
}
