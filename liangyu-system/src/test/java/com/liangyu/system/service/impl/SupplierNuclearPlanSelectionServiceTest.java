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
        source.setFormJson("{\"data\":{\"coverRev\":\"A\"},\"processRows\":[{\"desc\":\"检查\",\"notificationPoint2\":\"W/H/R\"},{\"desc\":\"复核\",\"notificationPoint1\":\"W\",\"notificationPoint2\":\"R\"}]}");
        when(mapper.selectNuclearQualityPlanById(10L)).thenReturn(source);
        when(mapper.selectNuclearQualityPlanByIdForUpdate(10L)).thenReturn(source);
    }

    @Test void onlySecondPartyWitnessAndHoldPointsAreCandidates()
    {
        var points = service.points(10L);
        assertEquals(List.of("W", "H"), points.stream().map(p -> p.getString("sourcePointType")).toList());
        assertNull(points.get(0).getString("planProcess"));
        verify(templates, times(1)).selectNuclearTemplatesByProductTypeAndProcess("供方产品", "检查");
    }

    @Test void previewAcceptsExternalJobAndFreezesSourceVersionWithoutCreatingDictionary()
    {
        SfWitnessPointTemplate template = new SfWitnessPointTemplate();
        template.setTemplateId(9L); template.setComponentName("供方部件");
        template.setPlanProcessName("检验工序"); template.setWitnessPointName("尺寸检验");
        when(templates.selectNuclearTemplatesByProductTypeAndProcess(anyString(), eq("检查"))).thenReturn(List.of(template));
        when(dictionaries.selectDictDataByType(20L, "customer_witness_process")).thenReturn(List.of(dict("P1", "检验工序")));
        when(dictionaries.selectDictDataByType(20L, "customer_witness_point")).thenReturn(List.of(dict("W1", "尺寸检验")));
        var request = request(service.points(10L).get(0).getString("sourceRowKey"));
        var result = service.preview(request).get(0);
        assertEquals("外部工号-未录协议", result.getJobNo());
        assertEquals("P1", result.getPlanProcess()); assertEquals("W1", result.getWitnessPoint());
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
