package com.liangyu.system.service.impl;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

import com.alibaba.fastjson2.JSONObject;
import com.liangyu.common.core.domain.entity.SysMenu;
import com.liangyu.common.exception.ServiceException;
import com.liangyu.common.utils.security.BusinessIntegrity;
import com.liangyu.system.domain.SfDictData;
import com.liangyu.system.domain.SfSupplierWitnessPlan;
import com.liangyu.system.mapper.SfSupervisionAgreementMapper;
import com.liangyu.system.mapper.SfSupplierWitnessPlanMapper;
import com.liangyu.system.mapper.SysMenuMapper;
import com.liangyu.system.service.ISfDictDataService;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;
import org.springframework.test.util.ReflectionTestUtils;

/** 来源原文按服务端快照保存并允许创建通知草稿，普通录入仍受字典约束。 */
class SupplierNuclearSourceTextTest
{
    private final SfSupplierWitnessPlanServiceImpl service = new SfSupplierWitnessPlanServiceImpl();
    private final SfSupplierWitnessPlanMapper plans = mock(SfSupplierWitnessPlanMapper.class);
    private MockedStatic<BusinessIntegrity> integrity;

    @BeforeEach void setup()
    {
        integrity = mockStatic(BusinessIntegrity.class);
        integrity.when(() -> BusinessIntegrity.planKey(anyString(), any(String[].class))).thenReturn("test-plan-key");
        var menu = new SysMenu(); menu.setMenuId(20L); menu.setMenuType("C");
        menu.setPerms("planManagement:supplierWitnessPlan:list");
        var menus = mock(SysMenuMapper.class);
        when(menus.selectMenuList(any())).thenReturn(List.of(menu));
        var dictionaries = mock(ISfDictDataService.class);
        when(dictionaries.selectDictDataByType(anyLong(), anyString())).thenReturn(List.of());
        ReflectionTestUtils.setField(service, "menuMapper", menus);
        ReflectionTestUtils.setField(service, "dictDataService", dictionaries);
        ReflectionTestUtils.setField(service, "supplierWitnessPlanMapper", plans);
        ReflectionTestUtils.setField(service, "supervisionAgreementMapper", mock(SfSupervisionAgreementMapper.class));
    }

    /** 选点服务真实生成的原文快照必须能通过供方保存校验，无需模板或字典映射。 */
    @Test void selectionPreviewCanBeSavedWithoutProductTypeOrProcessDictionary()
    {
        var selection = new com.liangyu.system.service.SupplierNuclearPlanSelectionService();
        var sources = mock(com.liangyu.system.mapper.SfNuclearQualityPlanMapper.class);
        ReflectionTestUtils.setField(selection, "nuclearMapper", sources);
        for (int type : new int[] {0, 1})
        {
            var source = new com.liangyu.system.domain.SfNuclearQualityPlan();
            source.setPlanId(10L); source.setPlanScope(1); source.setStatus(3); source.setTemplateType(type);
            source.setSubject("来源部件");
            source.setFormJson(type == 0 ? "{\"processRows\":[{\"desc\":\"检查（原文）\",\"notificationPoint2\":\"W\"}]}"
                    : "{\"data\":{\"componentName\":\"来源部件\",\"materialName\":\"来源物料\"},\"qualityRows\":[{\"procedure\":\"检查（原文）\",\"pointB\":\"W\"}]}");
            when(sources.selectNuclearQualityPlanById(10L)).thenReturn(source);
            var request = new com.liangyu.system.service.SupplierNuclearPlanSelectionService.Request();
            request.setSourcePlanId(10L); request.setSourceRowKeys(List.of(selection.points(10L).get(0).getString("sourceRowKey")));
            request.setJobNos(List.of("J1"));
            var plan = selection.preview(request).get(0);
            assertDoesNotThrow(() -> ReflectionTestUtils.invokeMethod(service, "prepareBaseFields", plan));
            assertEquals("来源部件", plan.getComponentName());
            assertEquals("检查(原文)", plan.getWitnessPoint());
            assertEquals("", plan.getPlanProcess());
            assertEquals("", plan.getProductType());
        }
    }

    @Test void metadataUsesSharedFactoryDictionaryTypes()
    {
        var meta = service.selectMeta();
        assertEquals(20L, meta.get("menuId"));
        assertEquals(java.util.Map.of("planProcess", "plan_process", "witnessPoint", "witness_point"),
                meta.get("dictTypes"));
    }

    @AfterEach void cleanup() { integrity.close(); }

    @Test void sourceTextCanBeSavedAndDisplayedAfterNormalization()
    {
        var plan = sourcePlan(); plan.setWitnessPoint("　检查（原文）　");
        var snapshot = JSONObject.parseObject(plan.getSourceSnapshotJson());
        snapshot.put("procedure", " 检查（原文） "); plan.setSourceSnapshotJson(snapshot.toJSONString());
        assertDoesNotThrow(() -> ReflectionTestUtils.invokeMethod(service, "prepareBaseFields", plan));
        ReflectionTestUtils.invokeMethod(service, "fillLabels", plan);
        assertEquals("检查(原文)", plan.getWitnessPoint());
        assertEquals("检查(原文)", plan.getWitnessPointLabel());
        assertEquals("", plan.getPlanProcess());
    }

    @Test void normalInputAndChangedOrMismatchedSnapshotCannotBypassDictionary()
    {
        var plain = sourcePlan(); plain.setSourcePlanId(null); plain.setSourceSnapshotJson(null);
        assertRejected(plain);
        var changed = sourcePlan(); changed.setWitnessPoint("任意原文"); assertRejected(changed);
        var otherRow = sourcePlan(); otherRow.setSourceRowKey("other-row"); assertRejected(otherRow);
        var otherPlan = sourcePlan(); otherPlan.setSourcePlanId(99L); assertRejected(otherPlan);
        var malformed = sourcePlan(); malformed.setSourceSnapshotJson("invalid-json"); assertRejected(malformed);
        var noMarker = sourcePlan(); noMarker.setSourceSnapshotJson("{}"); assertRejected(noMarker);
        var matched = sourcePlan();
        var snapshot = JSONObject.parseObject(matched.getSourceSnapshotJson()); snapshot.put("templateId", 9L);
        matched.setSourceSnapshotJson(snapshot.toJSONString()); assertRejected(matched);
        var matchedStatus = sourcePlan();
        snapshot = JSONObject.parseObject(matchedStatus.getSourceSnapshotJson()); snapshot.put("matchStatus", "matched");
        matchedStatus.setSourceSnapshotJson(snapshot.toJSONString()); assertRejected(matchedStatus);
    }

    @Test void verifiedSourceTextCanCreateNoticeDraftWithoutChangingThePlan()
    {
        var plan = sourcePlan(); plan.setPlanId(1L); plan.setPlanStatus(2); plan.setPlannedWitnessDate(new java.util.Date());
        when(plans.selectSupplierWitnessPlanByIdForUpdate(1L)).thenReturn(plan);
        assertSame(plan, service.requireNoticeReadyForCreate(1L));
        assertEquals("检查", plan.getWitnessPoint());
        verify(plans, never()).updateSupplierWitnessPlan(any());
    }

    @Test void sourceTextStillRequiresReadyStateAndPlannedDate()
    {
        var plan = sourcePlan(); plan.setPlanId(1L); plan.setPlanStatus(2);
        when(plans.selectSupplierWitnessPlanByIdForUpdate(1L)).thenReturn(plan);
        assertEquals("计划见证日期不能为空", assertThrows(ServiceException.class,
                () -> service.requireNoticeReadyForCreate(1L)).getMessage());
        plan.setPlannedWitnessDate(new java.util.Date()); plan.setPlanStatus(3);
        assertThrows(ServiceException.class, () -> service.requireNoticeReadyForCreate(1L));
    }

    @Test void verifiedSourceTextDoesNotAllowAnInvalidProcessOnDraftCreation()
    {
        var plan = sourcePlan(); plan.setPlanId(1L); plan.setPlanStatus(2);
        plan.setPlannedWitnessDate(new java.util.Date()); plan.setPlanProcess("任意工序");
        when(plans.selectSupplierWitnessPlanByIdForUpdate(1L)).thenReturn(plan);
        assertTrue(assertThrows(ServiceException.class,
                () -> service.requireNoticeReadyForCreate(1L)).getMessage().contains("工序"));
    }

    @Test void validDictionarySelectionCanReplaceSourceText()
    {
        var dictionaries = mock(ISfDictDataService.class);
        var point = new SfDictData(); point.setDictValue("W1"); point.setDictLabel("检查");
        when(dictionaries.selectDictDataByType(20L, "witness_point")).thenReturn(List.of(point));
        when(dictionaries.selectDictDataByType(20L, "plan_process")).thenReturn(List.of());
        ReflectionTestUtils.setField(service, "dictDataService", dictionaries);
        var plan = sourcePlan(); plan.setWitnessPoint("W1");
        assertDoesNotThrow(() -> ReflectionTestUtils.invokeMethod(service, "prepareBaseFields", plan));
        ReflectionTestUtils.invokeMethod(service, "fillLabels", plan);
        assertEquals("检查", plan.getWitnessPointLabel());
    }

    private void assertRejected(SfSupplierWitnessPlan plan)
    {
        assertThrows(ServiceException.class, () -> ReflectionTestUtils.invokeMethod(service, "prepareBaseFields", plan));
        plan.setPlanId(1L); plan.setPlanStatus(2); plan.setPlannedWitnessDate(new java.util.Date());
        when(plans.selectSupplierWitnessPlanByIdForUpdate(1L)).thenReturn(plan);
        assertThrows(ServiceException.class, () -> service.requireNoticeReadyForCreate(1L));
    }

    private SfSupplierWitnessPlan sourcePlan()
    {
        var plan = new SfSupplierWitnessPlan(); plan.setJobNo("外部工号"); plan.setComponentName("来源部件");
        plan.setWitnessPoint("检查"); plan.setSourcePlanId(10L); plan.setSourceRowKey("qualityRows:0:B:W:unmatched");
        var snapshot = new JSONObject(); snapshot.put("planId", 10L); snapshot.put("sourceRowKey", plan.getSourceRowKey());
        snapshot.put("procedure", "检查"); snapshot.put("witnessPointOrigin", "quality-plan-text");
        snapshot.put("matchStatus", "unmatched");
        plan.setSourceSnapshotJson(snapshot.toJSONString());
        return plan;
    }
}
