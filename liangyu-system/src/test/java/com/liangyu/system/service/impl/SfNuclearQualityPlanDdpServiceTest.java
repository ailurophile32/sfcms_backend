package com.liangyu.system.service.impl;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;
import com.alibaba.fastjson2.JSON;
import com.liangyu.system.domain.SfNuclearQualityPlan;
import com.liangyu.system.domain.SysWorkflowInstance;
import com.liangyu.system.service.ISysWorkflowInstanceService;
import com.liangyu.system.mapper.SfNuclearQualityPlanMapper;
import com.liangyu.common.exception.ServiceException;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

class SfNuclearQualityPlanDdpServiceTest
{
    @Test
    void submittingNodeOneToNodeTwoRejectsMissingExplanationBeforeAnyWrite()
    {
        SfNuclearQualityPlanServiceImpl service = new SfNuclearQualityPlanServiceImpl();
        SfNuclearQualityPlanMapper mapper = mock(SfNuclearQualityPlanMapper.class);
        ReflectionTestUtils.setField(service, "planMapper", mapper);
        SfNuclearQualityPlan current = plan("{\"ddpExplanationRequired\":true}");
        current.setPlanId(12L);
        current.setStatus(0);
        SfNuclearQualityPlan incoming = plan("{\"ddpExplanationRequired\":false,\"ddpExplanation\":{}}");
        ServiceException error = assertThrows(ServiceException.class, () -> ReflectionTestUtils.invokeMethod(service,
                "saveIncoming", current, incoming, "alice", 11L, true, "提交"));
        assertEquals("请填写说明页的编制依据", error.getMessage());
        assertEquals(1, current.getStage());
        verifyNoInteractions(mapper);
        current.setTemplateType(0);
        incoming.setTemplateType(0);
        ServiceException cgnError = assertThrows(ServiceException.class, () -> ReflectionTestUtils.invokeMethod(service,
                "saveIncoming", current, incoming, "alice", 11L, true, "提交"));
        assertEquals("请至少填写一条检查点说明", cgnError.getMessage());
        verifyNoInteractions(mapper);
    }

    private SfNuclearQualityPlan plan(String form)
    {
        SfNuclearQualityPlan plan = new SfNuclearQualityPlan();
        plan.setPlanScope(0);
        plan.setTemplateType(1);
        plan.setStage(1);
        plan.setFormJson(form);
        return plan;
    }

    @Test
    void explanationAloneIsValidDraftContentAndPolicyAloneIsNot()
    {
        SfNuclearQualityPlanServiceImpl service = new SfNuclearQualityPlanServiceImpl();
        assertEquals(true, ReflectionTestUtils.invokeMethod(service, "hasDraftContent", plan("{\"ddpExplanation\":{\"basis\":\"合同\"}}")));
        assertEquals(false, ReflectionTestUtils.invokeMethod(service, "hasDraftContent", plan("{\"ddpExplanationRequired\":true,\"ddpExplanation\":{\"basis\":\" \"}}")));
    }

    @Test
    void saveMergesPreserveServerPolicyAndImportCannotEraseExplanation()
    {
        SfNuclearQualityPlanServiceImpl service = new SfNuclearQualityPlanServiceImpl();
        SfNuclearQualityPlan saved = plan("{\"ddpExplanationRequired\":true,\"ddpExplanation\":{\"basis\":\"合同\"}}");
        SfNuclearQualityPlan incoming = plan("{\"ddpExplanationRequired\":false,\"data\":{\"planTitle\":\"导入标题\"}}");
        ReflectionTestUtils.invokeMethod(service, "mergeStableFields", incoming, saved);
        assertTrue(JSON.parseObject(incoming.getFormJson()).getBooleanValue("ddpExplanationRequired"));
        assertEquals("合同", JSON.parseObject(incoming.getFormJson()).getJSONObject("ddpExplanation").getString("basis"));
        ReflectionTestUtils.invokeMethod(service, "normalize", incoming);
        assertEquals("合同", JSON.parseObject(incoming.getFormJson()).getJSONObject("ddpExplanation").getString("basis"));
    }

    @Test
    void readonlyApprovalCannotModifyExplanationButFillNodeCan()
    {
        SfNuclearQualityPlanServiceImpl service = new SfNuclearQualityPlanServiceImpl();
        ISysWorkflowInstanceService workflow = mock(ISysWorkflowInstanceService.class);
        ReflectionTestUtils.setField(service, "workflowInstanceService", workflow);
        SysWorkflowInstance instance = new SysWorkflowInstance();
        instance.setCurrentNodeIndex(0);
        instance.setCurrentNodeCode("CUSTOM_REVIEW");
        instance.setConfigSnapshot("{\"nodes\":[{\"type\":1}]}");
        when(workflow.selectWorkflowInstanceById(9L)).thenReturn(instance);
        SfNuclearQualityPlan saved = plan("{\"ddpExplanationRequired\":true,\"ddpExplanation\":{\"basis\":\"原依据\"}}");
        saved.setWorkflowInstanceId(9L);
        saved.setCurrentNodeCode("CUSTOM_REVIEW");
        SfNuclearQualityPlan incoming = plan("{\"ddpExplanation\":{\"basis\":\"伪造\"}}");
        ReflectionTestUtils.invokeMethod(service, "mergeStableFields", incoming, saved);
        assertEquals("原依据", JSON.parseObject(incoming.getFormJson()).getJSONObject("ddpExplanation").getString("basis"));
        instance.setConfigSnapshot("{\"nodes\":[{\"type\":0}]}");
        incoming.setFormJson("{\"ddpExplanation\":{\"basis\":\"允许编辑\"}}");
        ReflectionTestUtils.invokeMethod(service, "mergeStableFields", incoming, saved);
        assertEquals("允许编辑", JSON.parseObject(incoming.getFormJson()).getJSONObject("ddpExplanation").getString("basis"));
    }
    @Test
    void imageClearSurvivesJsonMergesAndReadonlyNodesCannotEraseIt()
    {
        var service = new SfNuclearQualityPlanServiceImpl();
        var saved = plan("{\"ddpProcessFlowImage\":{\"name\":\"图.png\",\"fileName\":\"/profile/upload/flow.png\"}}");
        var incoming = plan("{\"ddpProcessFlowImage\":null,\"data\":{\"planTitle\":\"导入标题\"}}");
        ReflectionTestUtils.invokeMethod(service, "mergeStableFields", incoming, saved);
        assertFalse(JSON.parseObject(incoming.getFormJson()).containsKey("ddpProcessFlowImage"));
        incoming = plan("{\"data\":{\"planTitle\":\"导入标题\"}}");
        ReflectionTestUtils.invokeMethod(service, "mergeStableFields", incoming, saved);
        assertEquals("/profile/upload/flow.png", JSON.parseObject(incoming.getFormJson()).getJSONObject("ddpProcessFlowImage").getString("fileName"));
        saved.setNextPlanId(99L); // 历史版本，即使请求显式删除也保留原图。
        incoming = plan("{\"ddpProcessFlowImage\":null}");
        ReflectionTestUtils.invokeMethod(service, "mergeStableFields", incoming, saved);
        assertNotNull(JSON.parseObject(incoming.getFormJson()).getJSONObject("ddpProcessFlowImage"));
    }

}
