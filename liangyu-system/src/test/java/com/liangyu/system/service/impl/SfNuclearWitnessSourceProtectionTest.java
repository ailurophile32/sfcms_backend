package com.liangyu.system.service.impl;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;
import com.liangyu.common.exception.ServiceException;
import com.liangyu.system.domain.SfNuclearQualityPlan;
import com.liangyu.system.mapper.SfNuclearQualityPlanMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

/** 原版本按工序序号保护引用；验证普通保存和流程暂存/提交共享的真实服务边界。 */
class SfNuclearWitnessSourceProtectionTest
{
    private SfNuclearQualityPlanServiceImpl service;
    private SfNuclearQualityPlanMapper mapper;
    private SfNuclearQualityPlan old;
    private static final String ORIGINAL = """
            {"qualityRows":[{"id":"old-1","no":"1","procedure":"装配","pointB":"W"},
                            {"id":"old-2","no":"2","procedure":"检查","pointB":"H"}]}
            """;

    @BeforeEach void setUp()
    {
        service = new SfNuclearQualityPlanServiceImpl(); mapper = mock(SfNuclearQualityPlanMapper.class);
        ReflectionTestUtils.setField(service,"planMapper",mapper);
        old = plan(ORIGINAL);
        when(mapper.selectNuclearQualityPlanByIdForUpdate(5L)).thenReturn(old);
        when(mapper.selectNuclearQualityPlanById(5L)).thenReturn(old);
        when(mapper.hasInternalWitnessReferences(5L)).thenReturn(true);
        when(mapper.updateNuclearQualityPlan(any())).thenReturn(1);
    }

    private SfNuclearQualityPlan plan(String form)
    {
        var plan = new SfNuclearQualityPlan(); plan.setPlanId(5L); plan.setPlanScope(0); plan.setTemplateType(1);
        plan.setStatus(0); plan.setStage(1); plan.setProductType(""); plan.setDelFlag("0"); plan.setFormJson(form);
        return plan;
    }

    @Test void reimportMayChangeRowIdsOrderAndNotesWithoutBreakingReferencedOperations()
    {
        var incoming = plan("""
                {"qualityRows":[{"id":"new-2","no":"2","procedure":"检查","pointB":"H","annotation":"新说明"},
                                {"id":"new-1","no":"1","procedure":"装配","pointB":"W"}]}
                """);
        assertEquals(1,service.updateNuclearQualityPlan(incoming,"tester",1L));
        verify(mapper).updateNuclearQualityPlan(incoming);
        verify(mapper,never()).hasInternalWitnessReferences(anyLong());
        assertEquals(ORIGINAL,old.getFormJson());
    }

    @Test void referencedSourceRejectsRenumberDeletionControlChangeAndOperationReplacementBeforeWrite()
    {
        for (String changed : new String[]{ORIGINAL.replace("\"no\":\"1\"","\"no\":\"3\""),
                "{\"qualityRows\":[]}", ORIGINAL.replace("\"pointB\":\"W\"","\"pointB\":\"H\""),
                ORIGINAL.replace("装配","另一工序")})
        {
            var incoming = plan(changed);
            assertTrue(assertThrows(ServiceException.class, () -> service.updateNuclearQualityPlan(incoming,"tester",1L))
                    .getMessage().contains("请升版"));
        }
        verify(mapper,never()).updateNuclearQualityPlan(any());
    }

    @Test void workflowIncomingCannotBypassTheSameSourceProtection()
    {
        var incoming = plan(ORIGINAL.replace("\"no\":\"1\"","\"no\":\"3\""));
        assertTrue(assertThrows(ServiceException.class, () -> ReflectionTestUtils.invokeMethod(service,
                "saveIncoming",old,incoming,"tester",1L,false,"暂存")).getMessage().contains("请升版"));
        verify(mapper,never()).updateNuclearQualityPlan(any());
    }

    @Test void referencedSourceCannotBeDeletedAndNewUnnumberedRowsCannotBypassProtection()
    {
        assertTrue(assertThrows(ServiceException.class, () -> service.deleteNuclearQualityPlanByIds(new Long[]{5L}))
                .getMessage().contains("已被厂内见证计划引用"));
        verify(mapper,never()).deleteNuclearQualityPlanByIds(any());
        String added = ORIGINAL.replace("\"qualityRows\":[", "\"qualityRows\":[{\"procedure\":\"未编号新工序\"},");
        assertTrue(assertThrows(ServiceException.class, () -> service.updateNuclearQualityPlan(plan(added),"tester",1L))
                .getMessage().contains("请升版"));
    }

    @Test void unreferencedVersionCanChangeAndDuplicateOrIllegalNumbersNeverWrite()
    {
        when(mapper.hasInternalWitnessReferences(5L)).thenReturn(false);
        assertEquals(1,service.updateNuclearQualityPlan(plan(ORIGINAL.replace("\"no\":\"1\"","\"no\":\"3\"")),"tester",1L));
        clearInvocations(mapper);
        for (String no : new String[]{"2","1..2"})
            assertThrows(ServiceException.class, () -> service.updateNuclearQualityPlan(
                    plan(ORIGINAL.replace("\"no\":\"1\"","\"no\":\""+no+"\"")),"tester",1L));
        verify(mapper,never()).updateNuclearQualityPlan(any());
    }

    @Test void factorySourceValidationDoesNotChangeSupplierRegistrationRules()
    {
        var request = new org.springframework.mock.web.MockHttpServletRequest();
        request.setServletPath("/planManagement/supplierNuclearQualityPlan");
        org.springframework.web.context.request.RequestContextHolder.setRequestAttributes(
                new org.springframework.web.context.request.ServletRequestAttributes(request));
        try
        {
            assertDoesNotThrow(() -> ReflectionTestUtils.invokeMethod(service,"normalize",
                    plan("{\"qualityRows\":[{\"no\":\"外部编号\",\"procedure\":\"工序\"}]}")));
        }
        finally { org.springframework.web.context.request.RequestContextHolder.resetRequestAttributes(); }
    }
}
