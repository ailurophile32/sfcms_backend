package com.liangyu.system.service.impl;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

import com.alibaba.fastjson2.JSON;
import com.liangyu.common.exception.ServiceException;
import com.liangyu.system.domain.SfDictData;
import com.liangyu.system.domain.SfNuclearQualityPlan;
import com.liangyu.system.domain.SfWitnessPointTemplate;
import com.liangyu.system.mapper.SfNuclearQualityPlanMapper;
import com.liangyu.system.mapper.SfWitnessPointTemplateMapper;
import com.liangyu.system.mapper.SysMenuMapper;
import com.liangyu.system.service.ISfDictDataService;
import com.liangyu.system.service.ISfSupplierWitnessPlanService;
import com.liangyu.system.service.SupplierNuclearPlanSelectionService;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

class SupplierNuclearPlanSelectionServiceTest
{
    private final SupplierNuclearPlanSelectionService service = new SupplierNuclearPlanSelectionService();
    private final SfNuclearQualityPlanMapper mapper = mock(SfNuclearQualityPlanMapper.class);
    private final SfWitnessPointTemplateMapper templates = mock(SfWitnessPointTemplateMapper.class);
    private final ISfDictDataService dictionaries = mock(ISfDictDataService.class);
    private final ISfSupplierWitnessPlanService plans = mock(ISfSupplierWitnessPlanService.class);
    private final SfNuclearQualityPlan source = new SfNuclearQualityPlan();

    @BeforeEach void setup()
    {
        SysMenuMapper menus = mock(SysMenuMapper.class);
        ReflectionTestUtils.setField(service, "nuclearMapper", mapper);
        ReflectionTestUtils.setField(service, "templates", templates);
        ReflectionTestUtils.setField(service, "dictionaries", dictionaries);
        ReflectionTestUtils.setField(service, "plans", plans);
        ReflectionTestUtils.setField(service, "menuMapper", menus);
        when(menus.selectMenuIdByPermission(anyString())).thenReturn(20L);
        when(dictionaries.selectDictDataByType(anyLong(), anyString())).thenReturn(List.of());
        source.setPlanId(10L); source.setPlanScope(1); source.setStatus(3); source.setTemplateType(0);
        source.setPlanNo("SUP-001"); source.setProductType("供方产品"); source.setSubject("部件");
        source.setFormJson("{\"data\":{\"coverRev\":\"A\"},\"processRows\":[{\"no\":\"1.10.2\",\"desc\":\"检查\",\"notificationPoint2\":\"W/H/R\"},{\"desc\":\"复核\",\"notificationPoint1\":\"W\",\"notificationPoint2\":\"R\"}]}");
        when(mapper.selectNuclearQualityPlanById(10L)).thenReturn(source);
        when(mapper.selectNuclearQualityPlanByIdForUpdate(10L)).thenReturn(source);
    }

    @Test void onlySecondPartyWitnessAndHoldPointsAreCandidates()
    {
        var points = service.points(10L);
        assertEquals(List.of("W", "H"), points.stream().map(p -> p.getString("sourcePointType")).toList());
        assertNull(points.get(0).getString("planProcess"));
        assertEquals("A", points.get(0).getString("nuclearPlanRevision"));
        assertEquals("检查", points.get(0).getString("witnessPoint"));
        verify(templates, times(1)).selectNuclearTemplatesByProductTypeAndProcess("供方产品", "检查");
    }

    @Test void previewAcceptsExternalJobAndFreezesSourceVersionWithoutCreatingDictionary()
    {
        SfWitnessPointTemplate template = new SfWitnessPointTemplate();
        template.setTemplateId(9L); template.setComponentName("供方部件");
        template.setPlanProcessName("检验工序"); template.setWitnessPointName("尺寸检验");
        when(templates.selectNuclearTemplatesByProductTypeAndProcess(anyString(), eq("检查"))).thenReturn(List.of(template));
        when(dictionaries.selectDictDataByType(20L, "plan_process")).thenReturn(List.of(dict("P1", "检验工序")));
        when(dictionaries.selectDictDataByType(20L, "witness_point")).thenReturn(List.of(dict("W1", "尺寸检验")));
        var request = request(service.points(10L).get(0).getString("sourceRowKey"));
        var result = service.preview(request).get(0);
        assertEquals("外部工号-未录协议", result.getJobNo());
        assertEquals("P1", result.getPlanProcess()); assertEquals("W1", result.getWitnessPoint());
        assertEquals("检验工序", result.getPlanProcessLabel()); assertEquals("尺寸检验", result.getWitnessPointLabel());
        assertNull(result.getPlannedWitnessDate());
        assertEquals("供方产品", result.getProductType());
        assertEquals("A", JSON.parseObject(result.getSourceSnapshotJson()).getString("revision"));
        verify(dictionaries, never()).createMissingImportItems(anyString(), anyList(), anyString());
        verifyNoInteractions(plans);
    }

    @Test void rejectsFactoryOldVersionAndForgedPreviewRows()
    {
        source.setPlanScope(0);
        assertThrows(ServiceException.class, () -> service.points(10L));
        source.setPlanScope(1); source.setNextPlanId(11L);
        assertThrows(ServiceException.class, () -> service.points(10L));
        source.setNextPlanId(null);
        assertThrows(ServiceException.class, () -> service.preview(request("forged-row")));
        var request = request(service.points(10L).get(0).getString("sourceRowKey"));
        var forged = service.preview(request).get(0); forged.setJobNo("unselected-job");
        request.setItems(List.of(forged));
        assertThrows(ServiceException.class, () -> service.create(request, "operator", 1L));
        verifyNoInteractions(plans);
    }

    @Test void createOnlyInsertsSelectedPreviewRowsAndStillRequiresJobs()
    {
        var request = request(service.points(10L).get(0).getString("sourceRowKey"));
        request.setJobNos(List.of("J1", "J2"));
        var selected = service.preview(request).get(1);
        selected.setComponentName("已补齐"); selected.setWitnessPoint("W1");
        request.setItems(List.of(selected));
        when(plans.insert(any(), anyString(), anyLong(), anyBoolean())).thenReturn(1);
        assertEquals(1, service.create(request, "operator", 1L));
        var saved = org.mockito.ArgumentCaptor.forClass(com.liangyu.system.domain.SfSupplierWitnessPlan.class);
        verify(plans).insert(saved.capture(), eq("operator"), eq(1L), eq(false));
        // 与来源质量计划保存共用行锁，创建必须先锁来源再写见证引用。
        var ordered = inOrder(mapper, plans);
        ordered.verify(mapper).selectNuclearQualityPlanByIdForUpdate(10L);
        ordered.verify(plans).insert(any(), eq("operator"), eq(1L), eq(false));
        assertEquals("1.10.2", saved.getValue().getSerialNo());
        assertEquals("J2", saved.getValue().getJobNo());
        assertEquals("部件", saved.getValue().getComponentName());
        assertEquals("检查", saved.getValue().getWitnessPoint());
        request.setJobNos(List.of());
        assertThrows(ServiceException.class, () -> service.preview(request));
    }

    @Test void blankProductTypeQueriesTemplatesWithoutProductConditionAndExpandsAllMatches()
    {
        var first = new SfWitnessPointTemplate(); first.setTemplateId(1L); first.setComponentName("部件一");
        var second = new SfWitnessPointTemplate(); second.setTemplateId(2L); second.setComponentName("部件二");
        when(templates.selectNuclearTemplatesByProductTypeAndProcess(isNull(), eq("检查"))).thenReturn(List.of(first, second));
        for (String product : new String[] { null, "", "   " })
        {
            source.setProductType(product);
            var points = service.points(10L);
            assertEquals(4, points.size());
            assertEquals(4, points.stream().map(point -> point.getString("sourceRowKey")).distinct().count());
            assertEquals("A", points.get(0).getString("nuclearPlanRevision"));
        }
        verify(templates, times(3)).selectNuclearTemplatesByProductTypeAndProcess(isNull(), eq("检查"));
    }

    @Test void onlyIdentityFromClientIsUsedAndSnapshotIsRebuilt()
    {
        var request = request(service.points(10L).get(0).getString("sourceRowKey"));
        var input = service.preview(request).get(0);
        input.setComponentName("伪造部件"); input.setWitnessPoint("伪造见证点"); input.setPlanProcess("伪造工序");
        input.setSupplierName("伪造供方"); input.setPlannedWitnessDate(new java.util.Date());
        input.setSerialNo("999");
        input.setSourceSnapshotJson("{}");
        request.setItems(List.of(input));
        service.create(request, "operator", 1L);
        var saved = org.mockito.ArgumentCaptor.forClass(com.liangyu.system.domain.SfSupplierWitnessPlan.class);
        verify(plans).insert(saved.capture(), eq("operator"), eq(1L), eq(false));
        var plan = saved.getValue();
        assertEquals("部件", plan.getComponentName()); assertEquals("检查", plan.getWitnessPoint());
        assertNull(plan.getPlanProcess()); assertNull(plan.getPlannedWitnessDate()); assertNull(plan.getSupplierName());
        assertEquals("quality-plan-text", JSON.parseObject(plan.getSourceSnapshotJson()).getString("witnessPointOrigin"));
        assertEquals("A", JSON.parseObject(plan.getSourceSnapshotJson()).getString("revision"));
    }

    @Test void missingSourceFieldsOrRepeatedSelectionCannotCreate()
    {
        var request = request(service.points(10L).get(0).getString("sourceRowKey"));
        var item = service.preview(request).get(0);
        request.setItems(List.of(item, item));
        assertThrows(ServiceException.class, () -> service.create(request, "operator", 1L));
        clearInvocations(plans);
        source.setSubject(""); request.setItems(List.of(item));
        assertThrows(ServiceException.class, () -> service.create(request, "operator", 1L));
        verifyNoInteractions(plans);
    }

    @Test void rawPreviewLabelMatchesNormalizedSavedTextWhileSnapshotKeepsOriginal()
    {
        source.setFormJson("{\"data\":{\"coverRev\":\"B\"},\"processRows\":[{\"desc\":\"检查 （原文）\",\"notificationPoint2\":\"W\"}]}");
        var request = request(service.points(10L).get(0).getString("sourceRowKey"));
        var plan = service.preview(request).get(0);
        assertEquals("检查(原文)", plan.getWitnessPoint());
        assertEquals(plan.getWitnessPoint(), plan.getWitnessPointLabel());
        assertEquals("检查 （原文）", JSON.parseObject(plan.getSourceSnapshotJson()).getString("procedure"));
        assertEquals("B", service.points(10L).get(0).getString("nuclearPlanRevision"));
    }

    @Test void unmatchedAlwaysKeepsOriginalPointEvenWhenDictionaryHasSameName()
    {
        when(dictionaries.selectDictDataByType(20L, "plan_process")).thenReturn(List.of(dict("P16", "检查")));
        when(dictionaries.selectDictDataByType(20L, "witness_point")).thenReturn(List.of(dict("W16", "检查")));
        when(plans.insert(any(), anyString(), anyLong(), anyBoolean())).thenReturn(1);
        for (int type : new int[] { 0, 1 })
        {
            source.setTemplateType(type);
            source.setFormJson(type == 0 ? "{\"processRows\":[{\"no\":\"1.10.2\",\"desc\":\"检查\",\"notificationPoint2\":\"W\"}]}"
                    : "{\"qualityRows\":[{\"procedure\":\"检查\",\"pointB\":\"W\"}]}");
            var request = request(service.points(10L).get(0).getString("sourceRowKey"));
            var plan = service.preview(request).get(0);
            assertNull(plan.getPlanProcess()); assertEquals("检查", plan.getWitnessPoint());
            assertEquals("unmatched", JSON.parseObject(plan.getSourceSnapshotJson()).getString("matchStatus"));
            request.setItems(List.of(plan));
            assertEquals(1, service.create(request, "operator", 1L));
        }
    }

    @Test void matchedInvalidDictionariesReportSourceTemplateAndFieldWithoutInserting()
    {
        var template = matchedTemplate();
        when(templates.selectNuclearTemplatesByProductTypeAndProcess(anyString(), eq("检查"))).thenReturn(List.of(template));
        for (var valid : List.of(new boolean[] { false, false }, new boolean[] { true, false }, new boolean[] { false, true }))
        {
            when(dictionaries.selectDictDataByType(20L, "plan_process"))
                    .thenReturn(valid[0] ? List.of(dict("P1", "检验工序")) : List.of(dict("", "检验工序")));
            when(dictionaries.selectDictDataByType(20L, "witness_point"))
                    .thenReturn(valid[1] ? List.of(dict("W1", "检查")) : List.of());
            var point = service.points(10L).get(0);
            assertFalse(point.containsKey("witnessPointOrigin"));
            var request = request(point.getString("sourceRowKey"));
            ServiceException failure = assertThrows(ServiceException.class, () -> service.preview(request));
            assertTrue(failure.getMessage().contains("检查")); assertTrue(failure.getMessage().contains("ID：9"));
            assertEquals(!valid[0], failure.getMessage().contains("作业计划工序字典"));
            assertEquals(!valid[1], failure.getMessage().contains("见证点字典"));
            assertThrows(ServiceException.class, () -> service.create(request, "operator", 1L));
        }
        verifyNoInteractions(plans);
    }

    @Test void matchedValidDictionaryValuesCreateButInvalidationAfterPreviewRejectsWholeRequest()
    {
        when(templates.selectNuclearTemplatesByProductTypeAndProcess(anyString(), eq("检查"))).thenReturn(List.of(matchedTemplate()));
        when(dictionaries.selectDictDataByType(20L, "plan_process")).thenReturn(List.of(dict("P1", "检验工序")));
        when(dictionaries.selectDictDataByType(20L, "witness_point")).thenReturn(List.of(dict("W1", "检查")));
        var request = request(service.points(10L).get(0).getString("sourceRowKey"));
        var plan = service.preview(request).get(0);
        assertEquals("P1", plan.getPlanProcess()); assertEquals("W1", plan.getWitnessPoint());
        assertFalse(JSON.parseObject(plan.getSourceSnapshotJson()).containsKey("witnessPointOrigin"));
        request.setItems(List.of(plan));
        service.create(request, "operator", 1L);
        verify(plans).insert(argThat(value -> "P1".equals(value.getPlanProcess()) && "W1".equals(value.getWitnessPoint())), eq("operator"), eq(1L), eq(false));
        clearInvocations(plans);
        when(dictionaries.selectDictDataByType(20L, "witness_point")).thenReturn(List.of());
        ServiceException failure = assertThrows(ServiceException.class, () -> service.create(request, "operator", 1L));
        assertTrue(failure.getMessage().contains("见证点字典"));
        verifyNoInteractions(plans);
    }

    @Test void invalidDictionaryOnUnselectedTemplateDoesNotBlockUnmatchedSelection()
    {
        source.setFormJson("{\"processRows\":[{\"desc\":\"来源原文\",\"notificationPoint2\":\"W\"},{\"no\":\"1.10.2\",\"desc\":\"检查\",\"notificationPoint2\":\"W\"}]}");
        when(templates.selectNuclearTemplatesByProductTypeAndProcess(anyString(), eq("检查"))).thenReturn(List.of(matchedTemplate()));
        var points = service.points(10L);
        assertEquals(2, points.size());
        var request = request(points.stream().filter(point -> "来源原文".equals(point.getString("procedure"))).findFirst().orElseThrow().getString("sourceRowKey"));
        var preview = service.preview(request);
        assertEquals(1, preview.size());
        assertNull(preview.get(0).getPlanProcess()); assertEquals("来源原文", preview.get(0).getWitnessPoint());
        request.setItems(preview);
        service.create(request, "operator", 1L);
        verify(plans).insert(argThat(plan -> "来源原文".equals(plan.getWitnessPoint())), eq("operator"), eq(1L), eq(false));
    }

    private SfWitnessPointTemplate matchedTemplate()
    {
        var template = new SfWitnessPointTemplate(); template.setTemplateId(9L);
        template.setComponentName("模板部件"); template.setPlanProcessName("检验工序"); template.setWitnessPointName("检查");
        return template;
    }

    private SupplierNuclearPlanSelectionService.Request request(String key)
    {
        var request = new SupplierNuclearPlanSelectionService.Request();
        request.setSourcePlanId(10L); request.setSourceRowKeys(List.of(key));
        request.setJobNos(List.of(" 外部工号-未录协议 "));
        return request;
    }

    private SfDictData dict(String value, String label)
    {
        SfDictData dict = new SfDictData(); dict.setDictValue(value); dict.setDictLabel(label); return dict;
    }
}
