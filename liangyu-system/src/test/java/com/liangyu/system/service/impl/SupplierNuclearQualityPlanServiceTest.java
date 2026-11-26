package com.liangyu.system.service.impl;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;
import com.alibaba.fastjson2.JSON;
import com.liangyu.common.exception.ServiceException;
import com.liangyu.system.domain.SfNuclearQualityPlan;
import com.liangyu.system.mapper.SfNuclearQualityPlanMapper;
import com.liangyu.system.service.ISysWorkflowInstanceService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

class SupplierNuclearQualityPlanServiceTest
{
    private final SfNuclearQualityPlanMapper mapper = mock(SfNuclearQualityPlanMapper.class);
    private final ISysWorkflowInstanceService workflows = mock(ISysWorkflowInstanceService.class);
    private final SfNuclearQualityPlanServiceImpl service = new SfNuclearQualityPlanServiceImpl();

    @BeforeEach void setup()
    {
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.setServletPath("/planManagement/supplierNuclearQualityPlan");
        RequestContextHolder.setRequestAttributes(new ServletRequestAttributes(request));
        ReflectionTestUtils.setField(service, "planMapper", mapper);
        ReflectionTestUtils.setField(service, "workflowInstanceService", workflows);
    }
    @AfterEach void cleanup() { RequestContextHolder.resetRequestAttributes(); }

    @Test void savesAsEffectiveWithoutWorkflowAndKeepsExternalSignatures()
    {
        SfNuclearQualityPlan plan = plan();
        plan.setPlanScope(0);
        doAnswer(call -> { plan.setPlanId(9L); return 1; }).when(mapper).insertNuclearQualityPlan(plan);
        when(mapper.selectNuclearQualityPlanById(9L)).thenReturn(plan);
        SfNuclearQualityPlan saved = service.insertNuclearQualityPlan(plan, "operator", 1L);
        assertEquals(1, saved.getPlanScope()); assertEquals(3, saved.getStatus()); assertEquals(6, saved.getStage());
        assertNull(saved.getWorkflowInstanceId()); assertTrue(saved.getCanUpgrade());
        assertEquals("供方编写人员", JSON.parseObject(saved.getFormJson()).getJSONObject("data").getString("draftedBy"));
        verifyNoInteractions(workflows);
    }

    @Test void existingEffectiveVersionCanBeEditedWithoutStartingWorkflow()
    {
        SfNuclearQualityPlan existing = plan(); existing.setPlanId(9L); existing.setPlanScope(1); existing.setStatus(3); existing.setStage(6);
        when(mapper.selectNuclearQualityPlanByIdForUpdate(9L)).thenReturn(existing);
        when(mapper.updateNuclearQualityPlan(any())).thenReturn(1);
        assertTrue(existing.getCanDirectEdit());
        assertEquals(1, service.updateNuclearQualityPlan(existing, "operator", 1L));
        verify(mapper).updateNuclearQualityPlan(existing);
        assertEquals(3, existing.getStatus()); assertEquals(6, existing.getStage());
        assertThrows(ServiceException.class, () -> service.submitNuclearQualityPlan(9L, existing, "operator", "操作人", 1L, true));
        verifyNoInteractions(workflows);
    }

    private SfNuclearQualityPlan effective()
    {
        SfNuclearQualityPlan result = plan(); result.setPlanId(9L); result.setPlanScope(1);
        result.setStatus(3); result.setStage(6); return result;
    }

    @Test void referencedSourceRejectsDefinitionChangesRegardlessOfClientFlags()
    {
        SfNuclearQualityPlan old = effective();
        when(mapper.selectNuclearQualityPlanByIdForUpdate(9L)).thenReturn(old);
        when(mapper.countSupplierPlanReferences(9L)).thenReturn(1);
        String original = old.getFormJson();
        for (String[] change : new String[][] {
                {original.replace("\"no\":\"1\"", "\"no\":\"外部-2\""), "工序序号"},
                {original.replace("检查", "替换工序"), "工序内容"},
                {original.replace("\"notificationPoint2\":\"W\"", "\"notificationPoint2\":\"H\""), "W/H"},
                {original.replace("\"processRows\":[", "\"processRows\":[{\"no\":\"新增\",\"desc\":\"新工序\"},"), "工序增删"}})
        {
            SfNuclearQualityPlan incoming = effective(); incoming.setFormJson(change[0]);
            incoming.setSourceDefinitionLocked(false); incoming.setSourceDefinitionLockedReason("");
            String message = assertThrows(ServiceException.class,
                    () -> service.updateNuclearQualityPlan(incoming, "operator", 1L)).getMessage();
            assertTrue(message.contains(change[1]), message); assertTrue(message.contains("请升版"));
        }
        SfNuclearQualityPlan incoming = effective(); incoming.setProductType("另一个产品"); incoming.setTemplateType(1);
        String message = assertThrows(ServiceException.class,
                () -> service.updateNuclearQualityPlan(incoming, "operator", 1L)).getMessage();
        assertFalse(message.contains("产品类型")); assertTrue(message.contains("模板类型"));
        verify(mapper, never()).updateNuclearQualityPlan(any()); verifyNoInteractions(workflows);
    }

    @Test void referencedSourceMayEditNotesDocumentsSignaturesAndOtherPointColumns()
    {
        SfNuclearQualityPlan old = effective();
        old.setFormJson(old.getFormJson().replace("\"no\":\"1\"", "\"no\":\"供方-A.01\""));
        when(mapper.selectNuclearQualityPlanByIdForUpdate(9L)).thenReturn(old);
        when(mapper.countSupplierPlanReferences(9L)).thenReturn(1);
        when(mapper.updateNuclearQualityPlan(any())).thenReturn(1);
        SfNuclearQualityPlan incoming = effective();
        incoming.setFormJson(old.getFormJson().replace("供方编写人员", "修改签字").replace("\"desc\":\"检查\"",
                "\"id\":\"new-row\",\"desc\":\"检查\",\"appDocNo\":\"文件\",\"annotation\":\"说明\",\"notificationPoint3\":\"H\""));
        assertEquals(1, service.updateNuclearQualityPlan(incoming, "operator", 1L));
        assertEquals(3, incoming.getStatus());
        assertTrue(incoming.getFormJson().contains("供方-A.01"));
        verifyNoInteractions(workflows);
    }

    @Test void unreferencedSourceMayChangeDefinitionButMustKeepRegistrationComplete()
    {
        when(mapper.selectNuclearQualityPlanByIdForUpdate(9L)).thenReturn(effective());
        when(mapper.updateNuclearQualityPlan(any())).thenReturn(1);
        SfNuclearQualityPlan incoming = effective(); incoming.setFormJson(incoming.getFormJson().replace("检查", "新工序"));
        assertEquals(1, service.updateNuclearQualityPlan(incoming, "operator", 1L));
        var ordered = inOrder(mapper);
        ordered.verify(mapper).selectNuclearQualityPlanByIdForUpdate(9L);
        ordered.verify(mapper).countSupplierPlanReferences(9L);
        ordered.verify(mapper).updateNuclearQualityPlan(incoming);
        incoming = effective(); incoming.setProductType("");
        assertEquals(1, service.updateNuclearQualityPlan(incoming, "operator", 1L));
        verify(mapper, times(2)).updateNuclearQualityPlan(any());
    }

    @Test void historicalVersionsRemainReadOnlyAndDetailRecomputesReferenceReason()
    {
        SfNuclearQualityPlan old = effective(); old.setNextPlanId(10L);
        when(mapper.selectNuclearQualityPlanByIdForUpdate(9L)).thenReturn(old);
        assertFalse(old.getCanDirectEdit());
        assertThrows(ServiceException.class, () -> service.updateNuclearQualityPlan(effective(), "operator", 1L));
        verify(mapper, never()).updateNuclearQualityPlan(any());
        old.setNextPlanId(null);
        when(mapper.selectNuclearQualityPlanById(9L)).thenReturn(old);
        when(mapper.countSupplierPlanReferences(9L)).thenReturn(1, 0);
        SfNuclearQualityPlan detail = service.selectNuclearQualityPlanById(9L, 1L, "operator");
        assertTrue(detail.getCanDirectEdit()); assertTrue(detail.getSourceDefinitionLocked());
        assertTrue(detail.getSourceDefinitionLockedReason().contains("供方见证计划引用"));
        detail = service.selectNuclearQualityPlanById(9L, 1L, "operator");
        assertFalse(detail.getSourceDefinitionLocked()); assertNull(detail.getSourceDefinitionLockedReason());
        verifyNoInteractions(workflows);
    }

    @Test void sourceRowOrderIsProtectedAndUpgradeDraftDoesNotInheritReferenceLock()
    {
        SfNuclearQualityPlan old = effective();
        old.setFormJson("{\"processRows\":[{\"no\":\"A\",\"desc\":\"检查\",\"notificationPoint2\":\"W\"},{\"no\":\"B\",\"desc\":\"装配\",\"notificationPoint2\":\"H\"}]}");
        when(mapper.selectNuclearQualityPlanByIdForUpdate(9L)).thenReturn(old);
        when(mapper.countSupplierPlanReferences(9L)).thenReturn(1);
        SfNuclearQualityPlan incoming = effective();
        var form = JSON.parseObject(old.getFormJson()); var rows = form.getJSONArray("processRows");
        java.util.Collections.reverse(rows); incoming.setFormJson(form.toJSONString());
        assertTrue(assertThrows(ServiceException.class, () -> service.updateNuclearQualityPlan(incoming, "operator", 1L))
                .getMessage().contains("工序顺序"));
        when(mapper.selectNuclearQualityPlanById(9L)).thenReturn(old);
        old.setSourceDefinitionLocked(true);
        SfNuclearQualityPlan draft = service.prepareNuclearQualityPlanUpgrade(9L, "operator", 1L);
        assertNull(draft.getPlanId()); assertNotEquals(Boolean.TRUE, draft.getSourceDefinitionLocked());
    }

    @Test void supplierEntrypointCannotReadFactoryPlanById()
    {
        SfNuclearQualityPlan existing = plan(); existing.setPlanId(9L); existing.setPlanScope(0);
        when(mapper.selectNuclearQualityPlanById(9L)).thenReturn(existing);
        assertThrows(ServiceException.class, () -> service.selectNuclearQualityPlanById(9L, 1L, "operator"));
        verifyNoInteractions(workflows);
    }

    @Test void factoryEntrypointCannotReadCopyOrUpgradeSupplierPlan()
    {
        var request = new MockHttpServletRequest(); request.setServletPath("/planManagement/nuclearQualityPlan");
        RequestContextHolder.setRequestAttributes(new ServletRequestAttributes(request));
        SfNuclearQualityPlan existing = plan(); existing.setPlanId(9L); existing.setPlanScope(1);
        when(mapper.selectNuclearQualityPlanById(9L)).thenReturn(existing);
        assertThrows(ServiceException.class, () -> service.selectNuclearQualityPlanById(9L, 1L, "operator"));
        assertThrows(ServiceException.class, () -> service.selectVersionHistory(9L, 1L));
        assertThrows(ServiceException.class, () -> service.copyNuclearQualityPlan(9L, "operator", 1L));
        assertThrows(ServiceException.class, () -> service.prepareNuclearQualityPlanUpgrade(9L, "operator", 1L));
        verifyNoInteractions(workflows);
        verify(mapper, never()).insertNuclearQualityPlan(any());
    }

    @Test void bothTemplatesRegisterWithoutProductTypeAndIgnoreObsoleteInput()
    {
        for (int type : new int[] { 0, 1 })
        {
            SfNuclearQualityPlan plan = plan(); plan.setTemplateType(type);
            plan.setProductType("旧客户端字段".repeat(30));
            if (type == 1) plan.setFormJson("{\"data\":{\"rev\":\"A\"},\"qualityRows\":[{\"no\":\"1\",\"procedure\":\"检查\",\"pointB\":\"W\"}]}");
            doAnswer(call -> { plan.setPlanId(20L + type); return 1; }).when(mapper).insertNuclearQualityPlan(plan);
            when(mapper.selectNuclearQualityPlanById(20L + type)).thenReturn(plan);
            assertEquals(3, service.insertNuclearQualityPlan(plan, "operator", 1L).getStatus());
            assertEquals("", plan.getProductType());
        }
        verifyNoInteractions(workflows);
    }

    @Test void copyAndUpgradeDraftDoNotCarryHistoricalProductType()
    {
        var old = effective(); old.setProductType("历史产品");
        when(mapper.selectNuclearQualityPlanById(9L)).thenReturn(old);
        assertEquals("", service.copyNuclearQualityPlan(9L, "operator", 1L).getProductType());
        assertEquals("", service.prepareNuclearQualityPlanUpgrade(9L, "operator", 1L).getProductType());
        assertEquals("历史产品", old.getProductType());
        verify(mapper, never()).insertNuclearQualityPlan(any());
        verifyNoInteractions(workflows);
    }

    private SfNuclearQualityPlan plan()
    {
        SfNuclearQualityPlan plan = new SfNuclearQualityPlan();
        plan.setTemplateType(0); plan.setProjectName("供方项目");
        plan.setPlanNo("SUP-001"); plan.setPlanTitle("供方质量计划"); plan.setRevision("A");
        plan.setFormJson("{\"data\":{\"coverRev\":\"A\",\"draftedBy\":\"供方编写人员\"},\"processRows\":[{\"no\":\"1\",\"desc\":\"检查\",\"notificationPoint2\":\"W\"}]}");
        return plan;
    }
}
