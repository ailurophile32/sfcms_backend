package com.liangyu.system.utils;

import static org.junit.jupiter.api.Assertions.*;
import com.alibaba.fastjson2.JSON;
import com.liangyu.system.domain.SfNuclearQualityPlan;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class SupplierNuclearSourceProtectionTest
{
    @ParameterizedTest
    @ValueSource(ints = {0, 1})
    void comparesOnlySourceIdentityForBothTemplatesWithoutNumericSequenceRules(int template)
    {
        String group = template == 0 ? "processRows" : "qualityRows";
        String procedure = template == 0 ? "desc" : "procedure";
        String point = template == 0 ? "notificationPoint2" : "pointB";
        SfNuclearQualityPlan before = new SfNuclearQualityPlan(); before.setTemplateType(template); before.setProductType("产品");
        before.setFormJson("{\"" + group + "\":[{\"no\":\"外部-A.01\",\"" + procedure + "\":\"检查\",\"" + point + "\":\"WH\"}]}");
        SfNuclearQualityPlan after = new SfNuclearQualityPlan(); after.setTemplateType(template); after.setProductType("产品");
        var form = JSON.parseObject(before.getFormJson()); var row = form.getJSONArray(group).getJSONObject(0);
        row.put("id", "new-id"); row.put("annotation", "新说明"); row.put("docNo", "文件"); row.put("operator", "签字");
        row.put(point, "hwr"); after.setFormJson(form.toJSONString());
        assertTrue(SupplierNuclearSourceProtection.changedFields(before, after).isEmpty());
        row.put("no", "B"); row.put(procedure, "替换"); row.put(point, "H"); after.setFormJson(form.toJSONString());
        assertEquals(java.util.List.of("工序序号", "工序内容", "B/II 的 W/H 控制要求"),
                SupplierNuclearSourceProtection.changedFields(before, after));
        assertTrue(before.getFormJson().contains("外部-A.01"));
    }
}
