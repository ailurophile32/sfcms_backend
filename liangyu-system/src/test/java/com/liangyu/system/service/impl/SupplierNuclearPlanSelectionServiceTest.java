package com.liangyu.system.service.impl;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

import com.alibaba.fastjson2.JSON;
import com.liangyu.common.exception.ServiceException;
import com.liangyu.system.domain.SfNuclearQualityPlan;
import com.liangyu.system.mapper.SfNuclearQualityPlanMapper;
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
    private final ISfSupplierWitnessPlanService plans = mock(ISfSupplierWitnessPlanService.class);
    private final SfNuclearQualityPlan source = new SfNuclearQualityPlan();

    @BeforeEach void setup()
    {
        ReflectionTestUtils.setField(service, "nuclearMapper", mapper);
        ReflectionTestUtils.setField(service, "plans", plans);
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
        assertEquals("部件", points.get(0).getString("componentName"));
    }

    @Test void cnncComponentNameComesFromBodyForCandidatesPreviewAndCreate()
    {
        source.setTemplateType(1);
        source.setSubject("计划摘要物料");
        source.setFormJson("""
                {"data":{"componentName":"氢气冷却器制造","materialName":"物料名称",
                          "partName":"零件名称","equipmentName":"设备名称"},
                 "qualityRows":[{"no":"6","procedure":"冷却器水压试验","pointB":"W"}]}
                """);
        var point = service.points(10L).get(0);
        assertEquals("氢气冷却器制造", point.getString("componentName"));
        var request = request(point.getString("sourceRowKey"));
        var preview = service.preview(request).get(0);
        assertEquals("氢气冷却器制造", preview.getComponentName());
        assertEquals("氢气冷却器制造", JSON.parseObject(preview.getSourceSnapshotJson()).getString("componentName"));
        preview.setComponentName("客户端物料名称");
        request.setItems(List.of(preview));
        when(plans.insert(any(), anyString(), anyLong(), anyBoolean())).thenReturn(1);
        assertEquals(1, service.create(request, "operator", 1L));
        var saved = org.mockito.ArgumentCaptor.forClass(com.liangyu.system.domain.SfSupplierWitnessPlan.class);
        verify(plans).insert(saved.capture(), eq("operator"), eq(1L), eq(false));
        assertEquals("氢气冷却器制造", saved.getValue().getComponentName());
        assertEquals("氢气冷却器制造", JSON.parseObject(saved.getValue().getSourceSnapshotJson()).getString("componentName"));
    }

    @Test void cnncMissingOrBlankComponentNeverFallsBackToMaterialOrSubject()
    {
        source.setTemplateType(1);
        source.setSubject("计划摘要物料");
        for (String data : List.of("", "\"data\":{\"materialName\":\"物料名称\",\"partName\":\"零件名称\",\"equipmentName\":\"设备名称\"},",
                "\"data\":{\"componentName\":null,\"materialName\":\"物料名称\"},",
                "\"data\":{\"componentName\":\"   \",\"materialName\":\"物料名称\"},"))
        {
            source.setFormJson("{" + data + "\"qualityRows\":[{\"procedure\":\"检查\",\"pointB\":\"W\"}]}");
            var point = service.points(10L).get(0);
            assertEquals("", point.getString("componentName"));
            var request = request(point.getString("sourceRowKey"));
            var preview = service.preview(request).get(0);
            assertTrue(preview.getComponentName() == null || preview.getComponentName().isBlank());
            preview.setComponentName("客户端补填物料名称");
            request.setItems(List.of(preview));
            var error = assertThrows(ServiceException.class, () -> service.create(request, "operator", 1L));
            assertTrue(error.getMessage().contains("缺少部件名称"));
        }
        verifyNoInteractions(plans);
    }

    @Test void previewAcceptsExternalJobAndFreezesSourceVersionWithoutCreatingDictionary()
    {
        var request = request(service.points(10L).get(0).getString("sourceRowKey"));
        var result = service.preview(request).get(0);
        assertEquals("外部工号-未录协议", result.getJobNo());
        assertNull(result.getPlanProcess()); assertEquals("检查", result.getWitnessPoint());
        assertNull(result.getPlanProcessLabel()); assertEquals("检查", result.getWitnessPointLabel());
        assertNull(result.getPlannedWitnessDate());
        assertNull(result.getProductType());
        assertFalse(JSON.parseObject(result.getSourceSnapshotJson()).containsKey("productType"));
        assertEquals("A", JSON.parseObject(result.getSourceSnapshotJson()).getString("revision"));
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


    @Test void onlyIdentityFromClientIsUsedAndSnapshotIsRebuilt()
    {
        var request = request(service.points(10L).get(0).getString("sourceRowKey"));
        var input = service.preview(request).get(0);
        input.setComponentName("伪造部件"); input.setWitnessPoint("伪造见证点"); input.setPlanProcess("伪造工序");
        input.setSupplierName("伪造供方"); input.setPlannedWitnessDate(new java.util.Date());
        input.setSerialNo("999"); input.setProductType("伪造产品");
        input.setSourceSnapshotJson("{}");
        request.setItems(List.of(input));
        service.create(request, "operator", 1L);
        var saved = org.mockito.ArgumentCaptor.forClass(com.liangyu.system.domain.SfSupplierWitnessPlan.class);
        verify(plans).insert(saved.capture(), eq("operator"), eq(1L), eq(false));
        var plan = saved.getValue();
        assertEquals("部件", plan.getComponentName()); assertEquals("检查", plan.getWitnessPoint());
        assertNull(plan.getPlanProcess()); assertNull(plan.getPlannedWitnessDate()); assertNull(plan.getSupplierName());
        assertNull(plan.getProductType());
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

    @Test void bothTemplatesUseOriginalPointWithoutProductOrDictionaryDependencies()
    {
        when(plans.insert(any(), anyString(), anyLong(), anyBoolean())).thenReturn(1);
        source.setProductType(null);
        for (int type : new int[] { 0, 1 })
        {
            source.setTemplateType(type);
            source.setFormJson(type == 0 ? "{\"processRows\":[{\"no\":\"1.10.2\",\"desc\":\"检查\",\"notificationPoint2\":\"W\"}]}"
                    : "{\"data\":{\"componentName\":\"部件\"},\"qualityRows\":[{\"procedure\":\"检查\",\"pointB\":\"W\"}]}");
            var request = request(service.points(10L).get(0).getString("sourceRowKey"));
            var plan = service.preview(request).get(0);
            assertNull(plan.getPlanProcess()); assertEquals("检查", plan.getWitnessPoint());
            assertFalse(JSON.parseObject(plan.getSourceSnapshotJson()).containsKey("templateId"));
            assertFalse(JSON.parseObject(plan.getSourceSnapshotJson()).containsKey("productType"));
            request.setItems(List.of(plan));
            assertEquals(1, service.create(request, "operator", 1L));
        }
    }



    private SupplierNuclearPlanSelectionService.Request request(String key)
    {
        var request = new SupplierNuclearPlanSelectionService.Request();
        request.setSourcePlanId(10L); request.setSourceRowKeys(List.of(key));
        request.setJobNos(List.of(" 外部工号-未录协议 "));
        return request;
    }

}
