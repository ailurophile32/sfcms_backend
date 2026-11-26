package com.liangyu.system.service.impl;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;
import com.liangyu.common.exception.ServiceException;
import com.liangyu.system.domain.SfNuclearQualityPlan;
import com.liangyu.system.mapper.SfNuclearQualityPlanMapper;
import com.liangyu.system.mapper.SfWitnessPointTemplateMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

/** 手动完成复用节点1校验，不借用流程办理权限，不允许伪造完成事实。 */
class SfNuclearQualityPlanManualCompleteTest
{
    SfNuclearQualityPlanServiceImpl service;
    SfNuclearQualityPlanMapper mapper;
    SfNuclearQualityPlan current;

    @BeforeEach void setup()
    {
        service = spy(new SfNuclearQualityPlanServiceImpl());
        mapper = mock(SfNuclearQualityPlanMapper.class);
        ReflectionTestUtils.setField(service, "planMapper", mapper);
        var templates = mock(SfWitnessPointTemplateMapper.class);
        when(templates.countActiveTemplatesByProductType(anyString())).thenReturn(1);
        ReflectionTestUtils.setField(service, "witnessPointTemplateMapper", templates);
        current = new SfNuclearQualityPlan();
        current.setPlanId(10L); current.setPlanScope(0); current.setStage(1); current.setStatus(0);
        current.setCreateUserId(11L); current.setCreateBy("alice"); current.setTemplateType(0);
        current.setProjectName("项目"); current.setPlanNo("QP-1"); current.setPlanTitle("质量计划");
        current.setProductType("汽轮机"); current.setRevision("A"); current.setCompletionMode(0);
        current.setFormJson("{\"data\":{\"engineeringFileCode\":\"ENG-1\",\"coverRev\":\"A\",\"rev\":\"A\"},\"processRows\":[{\"no\":\"1\",\"desc\":\"检查\"}]}");
        when(mapper.selectNuclearQualityPlanById(10L)).thenAnswer(call -> current);
        when(mapper.selectNuclearQualityPlanByIdForUpdate(10L)).thenAnswer(call -> current);
    }
    @AfterEach void clearRequest() { RequestContextHolder.resetRequestAttributes(); }

    @ParameterizedTest @ValueSource(ints={0,1})
    void precheckUsesStageOneRulesAndDoesNotWrite(int template)
    {
        current.setTemplateType(template);
        if (template==1) current.setFormJson("{\"data\":{\"engineeringFileCode\":\"ENG-1\",\"coverRev\":\"A\",\"rev\":\"A\"},\"qualityRows\":[{\"no\":\"1\",\"procedure\":\"检查\"}]}");
        service.checkManualComplete(10L,null,"alice",11L);
        verify(mapper,never()).updateNuclearQualityPlan(any());
        verify(mapper,never()).manualCompleteNuclearQualityPlan(any());
        current.setPlanTitle("");
        assertEquals("请填写计划名称", assertThrows(ServiceException.class,
            () -> service.checkManualComplete(10L,null,"alice",11L)).getMessage());
    }

    @Test void rejectsMissingDdpAndShowsSpecificRowError()
    {
        current.setFormJson("{\"ddpExplanationRequired\":true,\"processRows\":[{\"no\":\"1\",\"desc\":\"检查\"}]}");
        assertTrue(assertThrows(ServiceException.class, () -> service.manualComplete(10L,null,"alice","Alice",11L)).getMessage().contains("检查点说明"));
        current.setFormJson("{\"data\":{\"engineeringFileCode\":\"ENG-1\",\"coverRev\":\"A\",\"rev\":\"A\"},\"processRows\":[{\"desc\":\"检查\"}]}");
        assertTrue(assertThrows(ServiceException.class, () -> service.checkManualComplete(10L,null,"alice",11L)).getMessage().contains("第1行 序号"));
        verify(mapper,never()).manualCompleteNuclearQualityPlan(any());
    }

    @Test void rejectsOtherUsersAndPreviouslySubmittedOrHistoricalDrafts()
    {
        assertThrows(ServiceException.class, () -> service.manualComplete(10L,null,"bob","Bob",12L));
        current.setWorkflowInstanceId(99L);
        assertThrows(ServiceException.class, () -> service.manualComplete(10L,null,"alice","Alice",11L));
        current.setWorkflowInstanceId(null); current.setNextPlanId(20L);
        assertThrows(ServiceException.class, () -> service.manualComplete(10L,null,"alice","Alice",11L));
        current.setNextPlanId(null); current.setStatus(3);
        assertThrows(ServiceException.class, () -> service.manualComplete(10L,null,"alice","Alice",11L));
        verify(mapper,never()).manualCompleteNuclearQualityPlan(any());
    }

    @Test void supplierEndpointCannotUseFactoryManualCompletion()
    {
        var request = new MockHttpServletRequest(); request.setRequestURI("/planManagement/supplierNuclearQualityPlan/10/manualComplete");
        RequestContextHolder.setRequestAttributes(new ServletRequestAttributes(request));
        assertThrows(ServiceException.class, () -> service.manualComplete(10L,null,"alice","Alice",11L));
        verify(mapper,never()).manualCompleteNuclearQualityPlan(any());
    }

    @Test void successRecordsTrustedIdentityAndRepeatIsBlocked()
    {
        when(mapper.manualCompleteNuclearQualityPlan(any())).thenAnswer(call -> {
            SfNuclearQualityPlan saved=call.getArgument(0);
            assertEquals(11L,saved.getManualCompletedBy()); assertEquals("Alice",saved.getManualCompletedName());
            saved.setCompletionMode(1); saved.setStatus(3); saved.setStage(6); current=saved; return 1;
        });
        doAnswer(call -> current).when(service).selectNuclearQualityPlanById(10L,11L,"alice");
        var result=service.manualComplete(10L,null,"alice","Alice",11L);
        assertEquals("手动完成",result.getDisplayStatusLabel()); assertTrue(result.getCanUpgrade());
        assertNull(result.getWorkflowEntryLabel()); assertFalse(result.getCanManualComplete());
        assertThrows(ServiceException.class, () -> service.manualComplete(10L,null,"alice","Alice",11L));
        verify(mapper,times(1)).manualCompleteNuclearQualityPlan(any());
        verify(mapper,never()).updateNuclearQualityPlan(any());
    }

    @Test void completedVersionIsReadOnlyAndCopiesAndUpgradeDraftsClearManualFacts()
    {
        current.setCompletionMode(1); current.setStatus(3); current.setStage(6);
        current.setManualCompletedBy(11L); current.setManualCompletedName("Alice"); current.setManualCompletedAt(new java.util.Date());
        var edit=new SfNuclearQualityPlan(); edit.setPlanId(10L);
        assertThrows(ServiceException.class,()->service.updateNuclearQualityPlan(edit,"alice",11L));
        var copy=service.copyNuclearQualityPlan(10L,"alice",11L);
        assertFalse(copy.isManuallyCompleted()); assertNull(copy.getManualCompletedBy()); assertNull(copy.getManualCompletedAt());
        SfNuclearQualityPlan upgrade=ReflectionTestUtils.invokeMethod(service,"buildUpgradeDraft",current);
        assertNotNull(upgrade); assertEquals(0,upgrade.getStatus()); assertFalse(upgrade.isManuallyCompleted());
        assertNull(upgrade.getManualCompletedBy()); assertNull(upgrade.getManualCompletedAt());
        ReflectionTestUtils.invokeMethod(service,"requireDeletableNuclearQualityPlan",current,new java.util.ArrayList<Long>());
        when(mapper.hasInternalWitnessReferences(10L)).thenReturn(true);
        assertThrows(ServiceException.class,()->ReflectionTestUtils.invokeMethod(service,"requireDeletableNuclearQualityPlan",current,new java.util.ArrayList<Long>()));
    }

    @Test void forgedCompletionAndWorkflowIdentityAreOverwritten()
    {
        var incoming=new SfNuclearQualityPlan(); incoming.setCompletionMode(1); incoming.setManualCompletedBy(999L);
        incoming.setManualCompletedName("伪造"); incoming.setManualCompletedAt(new java.util.Date());
        incoming.setWorkflowInstanceId(999L); incoming.setStatus(3); incoming.setStage(1);
        ReflectionTestUtils.invokeMethod(service,"mergeStableFields",incoming,current);
        assertEquals(0,incoming.getCompletionMode()); assertNull(incoming.getManualCompletedBy());
        assertNull(incoming.getManualCompletedName()); assertNull(incoming.getManualCompletedAt());
        assertNull(incoming.getWorkflowInstanceId()); assertEquals(0,incoming.getStatus());
    }
}
