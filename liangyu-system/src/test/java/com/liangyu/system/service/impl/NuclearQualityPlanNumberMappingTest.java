package com.liangyu.system.service.impl;

import static org.junit.jupiter.api.Assertions.*;

import com.alibaba.fastjson2.JSON;
import com.alibaba.fastjson2.JSONObject;
import com.liangyu.system.domain.SfNuclearQualityPlan;
import com.liangyu.system.utils.NuclearQualityPlanDocumentWord;
import com.liangyu.system.utils.NuclearQualityPlanDocumentWordTest;
import com.liangyu.system.utils.NuclearQualityPlanWorkflowSignatures;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

/** 新增封面内部编号独立存储，不改变原文件编号和质量计划编号的生命周期规则。 */
class NuclearQualityPlanNumberMappingTest
{
    private final SfNuclearQualityPlanServiceImpl service = new SfNuclearQualityPlanServiceImpl();

    @ParameterizedTest @ValueSource(booleans = {false, true})
    void importAndPreviewKeepExistingNumberSlotsAndAddCoverInternalNumber(boolean supplier) throws Exception
    {
        var request = new MockHttpServletRequest();
        request.setServletPath(supplier ? "/planManagement/supplierNuclearQualityPlan" : "/planManagement/nuclearQualityPlan");
        RequestContextHolder.setRequestAttributes(new ServletRequestAttributes(request));
        try
        {
            var form = NuclearQualityPlanDocumentWordTest.form(true);
            var data = form.getJSONObject("data");
            data.put("fileNo", "FILE-009"); data.put("qualityPlanNo", "PLAN-001");
            data.put("coverInternalNo", "COVER-002"); data.put("tableInternalNo", "DETAIL-003");
            var revisions = NuclearQualityPlanDocumentWordTest.revisions();
            byte[] source = NuclearQualityPlanDocumentWord.generate(NuclearQualityPlanDocumentWordTest.template(true),
                    true, form, true, revisions, revisions.getFirst().signatures().get(NuclearQualityPlanWorkflowSignatures.COUNTERSIGN));
            var file = new MockMultipartFile("file", "中核计划.docx", "application/octet-stream", source);
            var results = new java.util.ArrayList<JSONObject>();
            results.add(service.importCnncProcessRows(file));
            if (supplier) results.add(service.previewSupplierWord(file));
            for (JSONObject result : results)
            {
                var imported = result.getJSONObject("data");
                assertEquals("FILE-009", imported.getString("fileNo"));
                assertEquals("PLAN-001", imported.getString("qualityPlanNo"));
                assertEquals("COVER-002", imported.getString("coverInternalNo"));
                assertEquals("DETAIL-003", imported.getString("tableInternalNo"));
            }
            assertArrayEquals(source, file.getBytes());
        }
        finally { RequestContextHolder.resetRequestAttributes(); }
    }

    @ParameterizedTest @ValueSource(ints = {0, 1})
    void savingCopyAndUpgradeKeepNewFieldAndExistingNumberRules(int scope)
    {
        var plan = new SfNuclearQualityPlan();
        plan.setTemplateType(1); plan.setPlanScope(scope); plan.setPlanNo("PLAN-001");
        plan.setFormJson("{\"data\":{\"qualityPlanNo\":\"PLAN-001\",\"fileNo\":\"FILE-009\",\"coverInternalNo\":\"COVER-002\",\"tableInternalNo\":\"DETAIL-003\"}}");
        ReflectionTestUtils.invokeMethod(service, "normalize", plan);
        var saved = JSON.parseObject(plan.getFormJson()).getJSONObject("data");
        assertEquals("PLAN-001", plan.getPlanNo());
        assertEquals("FILE-009", saved.getString("fileNo"));
        assertNumbers(saved);
        String copied = ReflectionTestUtils.invokeMethod(service, "copyFormJson", plan, "PLAN-COPY", "复制计划");
        var copyData = JSON.parseObject(copied).getJSONObject("data");
        assertEquals("PLAN-COPY", copyData.getString("qualityPlanNo"));
        assertEquals("PLAN-COPY", copyData.getString("fileNo"));
        assertNumbers(copyData);
        String upgraded = ReflectionTestUtils.invokeMethod(service, "upgradeFormJson", plan, "B", "变更", "operator", true, true);
        var upgradeData = JSON.parseObject(upgraded).getJSONObject("data");
        assertEquals("PLAN-001", upgradeData.getString("qualityPlanNo"));
        assertEquals("FILE-009", upgradeData.getString("fileNo"));
        assertNumbers(upgradeData);
    }

    private void assertNumbers(JSONObject data)
    {
        assertEquals("COVER-002", data.getString("coverInternalNo"));
        assertEquals("DETAIL-003", data.getString("tableInternalNo"));
    }
}
