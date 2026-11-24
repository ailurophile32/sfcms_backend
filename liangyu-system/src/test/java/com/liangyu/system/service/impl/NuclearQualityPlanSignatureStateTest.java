package com.liangyu.system.service.impl;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;
import com.alibaba.fastjson2.JSON;
import com.liangyu.system.domain.SfNuclearQualityPlan;
import com.liangyu.system.domain.SysWorkflowLog;
import com.liangyu.system.enums.WorkflowLogEventType;
import com.liangyu.system.service.ISysWorkflowInstanceService;
import com.liangyu.system.mapper.SysUserMapper;
import com.liangyu.system.utils.NuclearQualityPlanWorkflowSignatures;
import com.liangyu.system.utils.NuclearQualityPlanWorkflowSignaturesTest;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.test.util.ReflectionTestUtils;

class NuclearQualityPlanSignatureStateTest
{
    @ParameterizedTest @ValueSource(ints = {0, 1})
    void workflowUpdatesPersistAllPeopleAndReversalRemovesInvalidDownstreamFacts(int template)
    {
        var service = new SfNuclearQualityPlanServiceImpl();
        var workflow = mock(ISysWorkflowInstanceService.class);
        ReflectionTestUtils.setField(service, "workflowInstanceService", workflow);
        ReflectionTestUtils.setField(service, "signatureUserMapper", mock(SysUserMapper.class));
        SfNuclearQualityPlan plan = new SfNuclearQualityPlan(); plan.setTemplateType(template); plan.setFormJson("{}");
        var instance = NuclearQualityPlanWorkflowSignaturesTest.instance();
        instance.setInstanceId(90L); instance.setInstanceStatus(1); instance.setCurrentNodeIndex(4);
        when(workflow.selectWorkflowInstanceById(90L)).thenReturn(instance);
        List<SysWorkflowLog> logs = new ArrayList<>(List.of(
                NuclearQualityPlanWorkflowSignaturesTest.log(1, NuclearQualityPlanWorkflowSignatures.PREPARATION, 1, 1),
                NuclearQualityPlanWorkflowSignaturesTest.log(2, NuclearQualityPlanWorkflowSignatures.REVIEW, 2, 1),
                NuclearQualityPlanWorkflowSignaturesTest.log(3, NuclearQualityPlanWorkflowSignatures.APPROVAL, 3, 1),
                NuclearQualityPlanWorkflowSignaturesTest.log(4, NuclearQualityPlanWorkflowSignatures.COUNTERSIGN, 4, 1),
                NuclearQualityPlanWorkflowSignaturesTest.log(5, NuclearQualityPlanWorkflowSignatures.COUNTERSIGN, 4, 1)));
        when(workflow.selectWorkflowLogsByInstanceId(90L)).thenReturn(logs);
        ReflectionTestUtils.invokeMethod(service, "applyWorkflow", plan, instance);
        ReflectionTestUtils.invokeMethod(service, "refreshWorkflowSignatures", plan);
        var data = JSON.parseObject(plan.getFormJson()).getJSONObject("data");
        assertEquals("人员4、人员5", data.getString("reviewedBy")); assertEquals("2026-11-12", data.getString("approvedDate"));
        assertEquals(2, data.getJSONObject("workflowSignatures").getJSONArray("QUALITY_COUNTERSIGN").size());
        var reversal = NuclearQualityPlanWorkflowSignaturesTest.log(6, NuclearQualityPlanWorkflowSignatures.COUNTERSIGN, 4, 1);
        reversal.setEventType(WorkflowLogEventType.REJECT.getCode()); reversal.setToNodeCode(NuclearQualityPlanWorkflowSignatures.REVIEW);
        logs.add(reversal); instance.setInstanceStatus(0); instance.setCurrentNodeIndex(2);
        ReflectionTestUtils.invokeMethod(service, "applyWorkflow", plan, instance);
        ReflectionTestUtils.invokeMethod(service, "refreshWorkflowSignatures", plan);
        data = JSON.parseObject(plan.getFormJson()).getJSONObject("data");
        assertEquals("人员1", data.getString("draftedBy")); assertEquals("", data.getString("checkedBy"));
        assertEquals("", data.getString("coverDate"));
        assertTrue(data.getJSONObject("workflowSignatures").getJSONArray("QUALITY_COUNTERSIGN").isEmpty());
    }

    @ParameterizedTest @ValueSource(ints = {0, 1})
    void bodySaveCannotForgePeopleDatesOrCanonicalRecords(int template)
    {
        var service = new SfNuclearQualityPlanServiceImpl();
        var current = new SfNuclearQualityPlan(); current.setTemplateType(template); current.setStage(3);
        current.setFormJson("{\"data\":{\"approvedBy\":\"真实批准\",\"approvedDate\":\"2026-11-18\",\"workflowSignatures\":{\"PROCESS_INTERNAL_APPROVAL\":[{\"userId\":7,\"userName\":\"真实批准\",\"handledDate\":\"2026-11-18\"}]}}}");
        var incoming = new SfNuclearQualityPlan();
        incoming.setFormJson("{\"data\":{\"approvedBy\":\"伪造\",\"approvedDate\":\"1999-01-01\",\"workflowSignatures\":{}},\"review\":{\"checkedOpinion\":\"本次意见\"}}");
        ReflectionTestUtils.invokeMethod(service, "preserveWorkflowSignatures", incoming, current);
        var form = JSON.parseObject(incoming.getFormJson()); var data = form.getJSONObject("data");
        assertEquals("真实批准", data.getString("approvedBy")); assertEquals("2026-11-18", data.getString("approvedDate"));
        assertEquals(7L, data.getJSONObject("workflowSignatures").getJSONArray("PROCESS_INTERNAL_APPROVAL").getJSONObject(0).getLong("userId"));
        assertEquals("本次意见", form.getJSONObject("review").getString("checkedOpinion"));
    }
}
