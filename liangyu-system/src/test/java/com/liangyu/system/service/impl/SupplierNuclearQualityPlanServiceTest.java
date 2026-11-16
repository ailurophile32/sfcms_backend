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

    @Test void existingEffectiveVersionCannotBeEditedAndCannotStartWorkflow()
    {
        SfNuclearQualityPlan existing = plan(); existing.setPlanId(9L); existing.setPlanScope(1); existing.setStatus(3); existing.setStage(6);
        when(mapper.selectNuclearQualityPlanByIdForUpdate(9L)).thenReturn(existing);
        assertThrows(ServiceException.class, () -> service.updateNuclearQualityPlan(existing, "operator", 1L));
        verify(mapper, never()).updateNuclearQualityPlan(any());
        assertThrows(ServiceException.class, () -> service.submitNuclearQualityPlan(9L, existing, "operator", "操作人", 1L, true));
        verifyNoInteractions(workflows);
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

    private SfNuclearQualityPlan plan()
    {
        SfNuclearQualityPlan plan = new SfNuclearQualityPlan();
        plan.setTemplateType(0); plan.setProductType("供方独立产品"); plan.setProjectName("供方项目");
        plan.setPlanNo("SUP-001"); plan.setPlanTitle("供方质量计划"); plan.setRevision("A");
        plan.setFormJson("{\"data\":{\"coverRev\":\"A\",\"draftedBy\":\"供方编写人员\"},\"processRows\":[{\"no\":\"1\",\"desc\":\"检查\",\"notificationPoint2\":\"W\"}]}");
        return plan;
    }
}
