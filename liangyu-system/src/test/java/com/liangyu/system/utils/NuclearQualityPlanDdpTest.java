package com.liangyu.system.utils;

import static org.junit.jupiter.api.Assertions.*;
import com.alibaba.fastjson2.JSON;
import com.alibaba.fastjson2.JSONObject;
import com.liangyu.common.exception.ServiceException;
import com.liangyu.system.domain.SfNuclearQualityPlan;
import org.junit.jupiter.api.Test;

class NuclearQualityPlanDdpTest
{
    private SfNuclearQualityPlan plan(int template, int scope, String form)
    {
        SfNuclearQualityPlan plan = new SfNuclearQualityPlan();
        plan.setTemplateType(template);
        plan.setPlanScope(scope);
        plan.setFormJson(form);
        return plan;
    }

    @Test
    void historicalPolicyAndSupplierStayCompatibleWhileNewFactoryPlansRequireExplanation()
    {
        SfNuclearQualityPlan legacy = plan(1, 0, "{}");
        assertDoesNotThrow(() -> NuclearQualityPlanDdp.validateSubmission(legacy));
        NuclearQualityPlanDdp.initialize(legacy);
        assertEquals(true, JSON.parseObject(legacy.getFormJson()).getBoolean(NuclearQualityPlanDdp.REQUIRED));
        assertThrows(ServiceException.class, () -> NuclearQualityPlanDdp.validateSubmission(legacy));
        SfNuclearQualityPlan supplier = plan(0, 1, "{}");
        NuclearQualityPlanDdp.initialize(supplier);
        assertEquals("{}", supplier.getFormJson());
        assertDoesNotThrow(() -> NuclearQualityPlanDdp.validateSubmission(supplier));
    }

    @Test
    void onlyFirstTwoCnncFieldsAreRequiredAndSourceVersionRemainsUnchanged()
    {
        SfNuclearQualityPlan source = plan(1, 0, "{\"ddpExplanation\":{\"basis\":\"合同\",\"purpose\":\"质量保证\"}}");
        String original = source.getFormJson();
        SfNuclearQualityPlan successor = plan(1, 0, original);
        NuclearQualityPlanDdp.initialize(successor);
        assertDoesNotThrow(() -> NuclearQualityPlanDdp.validateSubmission(successor));
        assertEquals(original, source.getFormJson());
        assertEquals(JSON.parseObject(original).getJSONObject("ddpExplanation"), JSON.parseObject(successor.getFormJson()).getJSONObject("ddpExplanation"));
    }

    @Test
    void cgnChecksFourListsAndPartialRowsButAllowsEmptyPlaceholdersAndSupplement()
    {
        SfNuclearQualityPlan plan = plan(0, 0, """
            {"ddpExplanationRequired":true,"ddpExplanation":{
              "inspectionPoints":[{"name":"R","description":"文件见证"},{"name":"","description":""}],
              "executionNotes":[{"description":"执行"}],"references":[{"description":"规范"}],
              "processCards":[{"description":"工艺卡"}]}}
            """);
        assertDoesNotThrow(() -> NuclearQualityPlanDdp.validateSubmission(plan));
        JSONObject form = JSON.parseObject(plan.getFormJson());
        form.getJSONObject("ddpExplanation").getJSONArray("inspectionPoints").getJSONObject(1).put("name", "W");
        plan.setFormJson(form.toJSONString());
        assertTrue(assertThrows(ServiceException.class, () -> NuclearQualityPlanDdp.validateSubmission(plan)).getMessage().contains("第2条"));
        form.getJSONObject("ddpExplanation").remove("processCards");
        form.getJSONObject("ddpExplanation").getJSONArray("inspectionPoints").remove(1);
        plan.setFormJson(form.toJSONString());
        assertTrue(assertThrows(ServiceException.class, () -> NuclearQualityPlanDdp.validateSubmission(plan)).getMessage().contains("工艺卡"));
    }

    @Test
    void policyCannotBeDisabledAndUnauthorizedOrOmittedExplanationPreservesSavedContent()
    {
        SfNuclearQualityPlan saved = plan(1, 0, "{\"ddpExplanationRequired\":true,\"ddpExplanation\":{\"basis\":\"原依据\"}}");
        SfNuclearQualityPlan request = plan(1, 0, "{\"ddpExplanationRequired\":false,\"ddpExplanation\":{\"basis\":\"伪造\"}}");
        NuclearQualityPlanDdp.preserve(request, saved, false);
        JSONObject result = JSON.parseObject(request.getFormJson());
        assertTrue(result.getBooleanValue("ddpExplanationRequired"));
        assertEquals("原依据", result.getJSONObject("ddpExplanation").getString("basis"));
        request.setFormJson("{}");
        NuclearQualityPlanDdp.preserve(request, saved, true);
        assertEquals("原依据", JSON.parseObject(request.getFormJson()).getJSONObject("ddpExplanation").getString("basis"));
        SfNuclearQualityPlan legacy = plan(1, 0, "{}");
        NuclearQualityPlanDdp.preserve(request, legacy, true);
        assertFalse(JSON.parseObject(request.getFormJson()).containsKey("ddpExplanationRequired"));
    }

    @Test
    void malformedShapesAreRejectedAndSnapshotsIncludeExplanationButNotPolicy()
    {
        for (String form : new String[] {"{\"ddpExplanation\":[]}", "{\"ddpExplanation\":{\"basis\":42}}", "{\"ddpExplanation\":{\"processCards\":[\"text\"]}}"})
            assertThrows(ServiceException.class, () -> NuclearQualityPlanDdp.validateStructure(JSON.parseObject(form)));
        SfNuclearQualityPlan plan = plan(1, 0, "{\"ddpExplanationRequired\":true,\"ddpExplanation\":{\"basis\":\"依据\"}}");
        JSONObject snapshot = SfNuclearQualityPlanSnapshot.capture(plan);
        assertEquals("依据", snapshot.getJSONObject("ddpExplanation").getString("basis"));
        assertFalse(snapshot.containsKey("ddpExplanationRequired"));
    }
}
