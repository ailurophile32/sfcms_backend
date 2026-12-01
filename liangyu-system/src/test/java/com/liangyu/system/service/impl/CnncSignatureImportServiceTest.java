package com.liangyu.system.service.impl;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;
import com.alibaba.fastjson2.JSON;
import com.alibaba.fastjson2.JSONArray;
import com.alibaba.fastjson2.JSONObject;
import com.liangyu.common.core.domain.entity.SysUser;
import com.liangyu.common.exception.ServiceException;
import com.liangyu.common.utils.SecurityUtils;
import com.liangyu.system.domain.SfNuclearQualityPlan;
import com.liangyu.system.mapper.SysUserMapper;
import com.liangyu.system.service.ISysWorkflowInstanceService;
import com.liangyu.system.utils.CnncImportedSignatures;
import com.liangyu.system.utils.NuclearQualityPlanWorkflowSignatures;
import com.liangyu.system.utils.NuclearQualityPlanWorkflowSignaturesTest;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

/** 显式导入入口的权限、服务端ID重匹配，以及流程推进/反向动作的来源隔离回归。 */
class CnncSignatureImportServiceTest
{
    @Test void savesServerMatchedIdentityAndRetainsItAcrossOrdinaryBodySave()
    {
        var service = new SfNuclearQualityPlanServiceImpl();
        var users = mock(SysUserMapper.class); ReflectionTestUtils.setField(service, "signatureUserMapper", users);
        var user = new SysUser(); user.setUserId(42L); user.setNickName("张三"); user.setDelFlag("0");
        when(users.selectSignatureUsersByDisplayNames(List.of("张三"))).thenReturn(List.of(user));
        var plan = draft(); JSONObject patch = imported();
        patch.getJSONArray(CnncImportedSignatures.NODES.get(0)).getJSONObject(0).put("userId", 999);
        plan.setSignatureImport(patch);
        try (var security = mockStatic(SecurityUtils.class))
        {
            security.when(() -> SecurityUtils.hasPermi("planManagement:nuclearQualityPlan:import")).thenReturn(true);
            ReflectionTestUtils.invokeMethod(service, "applySignatureImport", plan, null);
        }
        assertNull(plan.getSignatureImport());
        var data = JSON.parseObject(plan.getFormJson()).getJSONObject("data");
        assertEquals(42L, data.getLong("draftedById")); assertEquals("张三", data.getString("draftedBy"));
        assertFalse(data.toJSONString().contains("999")); assertFalse(data.toJSONString().contains("dept"));
        var next = draft(); next.setFormJson("{\"data\":{\"draftedBy\":\"伪造\",\"workflowSignatures\":{}}}");
        ReflectionTestUtils.invokeMethod(service, "mergeStableFields", next, plan);
        assertEquals(42L, JSON.parseObject(next.getFormJson()).getJSONObject("data").getLong("draftedById"));
        verify(users, times(1)).selectSignatureUsersByDisplayNames(anyList());
    }

    @Test void deniesUnauthorizedImportAndHistoricalEditsWithoutResolvingUsers()
    {
        var service = new SfNuclearQualityPlanServiceImpl();
        var users = mock(SysUserMapper.class); ReflectionTestUtils.setField(service, "signatureUserMapper", users);
        var plan = draft(); plan.setSignatureImport(imported());
        try (var security = mockStatic(SecurityUtils.class))
        {
            assertThrows(ServiceException.class, () -> ReflectionTestUtils.invokeMethod(service, "applySignatureImport", plan, null));
            security.when(() -> SecurityUtils.hasPermi("planManagement:nuclearQualityPlan:import")).thenReturn(true);
            var old = draft(); old.setNextPlanId(30L);
            assertThrows(ServiceException.class, () -> ReflectionTestUtils.invokeMethod(service, "applySignatureImport", plan, old));
            plan.setTemplateType(0);
            assertThrows(ServiceException.class, () -> ReflectionTestUtils.invokeMethod(service, "applySignatureImport", plan, null));
        }
        verifyNoInteractions(users);
    }

    @Test void workflowOverwritesOnlyHandledNodesAndReversalDoesNotRestoreImportedPeople()
    {
        var service = new SfNuclearQualityPlanServiceImpl();
        var users = mock(SysUserMapper.class); var workflow = mock(ISysWorkflowInstanceService.class);
        ReflectionTestUtils.setField(service, "signatureUserMapper", users); ReflectionTestUtils.setField(service, "workflowInstanceService", workflow);
        var plan = draft(); var form = JSON.parseObject(plan.getFormJson());
        var resolved = CnncImportedSignatures.resolve(imported(), names -> List.of());
        CnncImportedSignatures.apply(form.getJSONObject("data"), resolved); plan.setFormJson(form.toJSONString());
        var instance = NuclearQualityPlanWorkflowSignaturesTest.instance(); instance.setInstanceId(90L); instance.setCurrentNodeIndex(1); instance.setInstanceStatus(0);
        plan.setWorkflowInstanceId(90L); when(workflow.selectWorkflowInstanceById(90L)).thenReturn(instance);
        when(workflow.selectWorkflowLogsByInstanceId(90L)).thenReturn(List.of());
        ReflectionTestUtils.invokeMethod(service, "refreshWorkflowSignatures", plan);
        assertEquals("张三", JSON.parseObject(plan.getFormJson()).getJSONObject("data").getString("draftedBy"));
        when(workflow.selectWorkflowLogsByInstanceId(90L)).thenReturn(List.of(NuclearQualityPlanWorkflowSignaturesTest.log(1, NuclearQualityPlanWorkflowSignatures.PREPARATION, 1, 1)));
        ReflectionTestUtils.invokeMethod(service, "refreshWorkflowSignatures", plan);
        var data = JSON.parseObject(plan.getFormJson()).getJSONObject("data");
        assertEquals("人员1", data.getString("draftedBy")); assertEquals("张三", data.getString("checkedBy"));
        instance.setCurrentNodeIndex(2);
        ReflectionTestUtils.invokeMethod(service, "refreshWorkflowSignatures", plan, true);
        data = JSON.parseObject(plan.getFormJson()).getJSONObject("data");
        assertEquals("人员1", data.getString("draftedBy")); assertEquals("", data.getString("checkedBy"));
        ReflectionTestUtils.invokeMethod(service, "refreshWorkflowSignatures", plan);
        assertEquals("", JSON.parseObject(plan.getFormJson()).getJSONObject("data").getString("checkedBy"));
    }

    private static SfNuclearQualityPlan draft()
    {
        var plan = new SfNuclearQualityPlan(); plan.setPlanScope(0); plan.setTemplateType(1); plan.setStage(1); plan.setStatus(0);
        plan.setFormJson("{\"data\":{},\"revisionRows\":[{\"rev\":\"B\"}]}"); return plan;
    }

    private static JSONObject imported()
    {
        JSONObject patch = new JSONObject();
        for (String node : CnncImportedSignatures.NODES)
        { var rows = new JSONArray(); rows.add(JSONObject.of("userName", "张三")); patch.put(node, rows); }
        return patch;
    }
}
