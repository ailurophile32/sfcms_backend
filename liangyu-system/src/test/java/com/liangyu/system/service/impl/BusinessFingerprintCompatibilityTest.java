package com.liangyu.system.service.impl;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;
import com.liangyu.system.domain.SfInternalWitnessPlan;
import com.liangyu.system.domain.SfSupplierWitnessPlan;
import com.liangyu.system.domain.SfRcaReport;
import com.liangyu.system.domain.SysWorkflowConfig;
import com.liangyu.system.enums.SfRcaStage;
import com.liangyu.system.mapper.SfInternalWitnessPlanMapper;
import com.liangyu.system.mapper.SfSupplierWitnessPlanMapper;
import com.liangyu.system.utils.IntegrityTestSupport;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.test.util.ReflectionTestUtils;

@ExtendWith(IntegrityTestSupport.class)
class BusinessFingerprintCompatibilityTest
{
    @Test void internalDuplicateDetectionRecomputesLegacyRowsInsteadOfMatchingStoredKeys()
    {
        var service = new SfInternalWitnessPlanServiceImpl();
        var mapper = mock(SfInternalWitnessPlanMapper.class);
        ReflectionTestUtils.setField(service, "internalWitnessPlanMapper", mapper);
        var old = internal(); old.setPlanId(1L); old.setActiveKey("0".repeat(64));
        var candidate = internal();
        when(mapper.selectActiveInternalWitnessPlansByJobNo("J-1")).thenReturn(List.of(old));
        assertEquals(Boolean.TRUE, ReflectionTestUtils.invokeMethod(service, "hasOtherDuplicatePlan", candidate, null));
        assertEquals(Boolean.FALSE, ReflectionTestUtils.invokeMethod(service, "hasOtherDuplicatePlan", candidate, 1L));
        String key = ReflectionTestUtils.invokeMethod(service, "buildActiveKey", candidate);
        assertTrue(key.startsWith("h1."));
        assertTrue(key.length() <= 64);
        assertEquals("0".repeat(64), old.getActiveKey());
        assertNotEquals(key, ReflectionTestUtils.invokeMethod(service, "buildSaltedActiveKey", candidate));
        String firstDuplicate = ReflectionTestUtils.invokeMethod(service, "buildSaltedActiveKey", candidate);
        String secondDuplicate = ReflectionTestUtils.invokeMethod(service, "buildSaltedActiveKey", candidate);
        assertNotEquals(firstDuplicate, secondDuplicate);
    }

    @Test void supplierDuplicateDetectionAndConfirmedDuplicateRemainCompatible()
    {
        var service = new SfSupplierWitnessPlanServiceImpl();
        var mapper = mock(SfSupplierWitnessPlanMapper.class);
        ReflectionTestUtils.setField(service, "supplierWitnessPlanMapper", mapper);
        var old = supplier(); old.setPlanId(1L); old.setActiveKey("0".repeat(64));
        var candidate = supplier();
        when(mapper.selectActiveSupplierWitnessPlansByJobNo("J-1")).thenReturn(List.of(old));
        assertEquals(Boolean.TRUE, ReflectionTestUtils.invokeMethod(service, "hasDuplicatePlan", candidate, null));
        assertEquals(Boolean.FALSE, ReflectionTestUtils.invokeMethod(service, "hasDuplicatePlan", candidate, 1L));
        String key = ReflectionTestUtils.invokeMethod(service, "activeKey", candidate);
        assertTrue(key.startsWith("h1."));
        assertTrue(key.length() <= 64);
        assertEquals("0".repeat(64), old.getActiveKey());
        assertNotEquals(key, ReflectionTestUtils.invokeMethod(service, "saltedActiveKey", candidate));
    }

    @Test void workflowCanonicalizationIgnoresLayoutAndStoredLegacyFingerprint()
    {
        var service = new SysWorkflowConfigServiceImpl(null, null, null, null);
        var original = workflow("{\"nodes\":[],\"areaQualityMap\":[]}");
        var oldSnapshot = workflow("{\"areaQualityMap\":[],\"nodes\":[],\"editorLayout\":\"different\"}");
        oldSnapshot.setVersion("旧版本");
        oldSnapshot.setConfigFingerprint("旧版本:" + "0".repeat(64));
        String token = service.workflowRuntimeFingerprint(original);
        assertTrue(token.startsWith("h1."));
        assertEquals(token, service.workflowRuntimeFingerprint(oldSnapshot));
        assertEquals("旧版本:" + "0".repeat(64), oldSnapshot.getConfigFingerprint());
        oldSnapshot.setManagerUserId(2L);
        assertNotEquals(token, service.workflowRuntimeFingerprint(oldSnapshot));
    }

    @Test void rcaRejectsLegacyAndStaleVersionsButAcceptsCurrentSignedSnapshot()
    {
        var service = new SfRcaReportServiceImpl();
        var report = new SfRcaReport();
        report.setReportId(1L);
        report.setStage(SfRcaStage.MEASURE_PLAN.getCode());
        report.setFormJson("{\"measurePlan\":{\"measures\":[]}}");
        String token = ReflectionTestUtils.invokeMethod(service, "nodeEditVersion", report);
        assertTrue(token.startsWith("h1."));
        assertEquals(Boolean.TRUE, ReflectionTestUtils.invokeMethod(service, "matchesNodeEditVersion", report, token));
        assertEquals(Boolean.FALSE, ReflectionTestUtils.invokeMethod(service, "matchesNodeEditVersion", report, "0".repeat(64)));
        report.setFormJson("{\"measurePlan\":{\"measures\":[{\"content\":\"新内容\"}]}}");
        assertEquals(Boolean.FALSE, ReflectionTestUtils.invokeMethod(service, "matchesNodeEditVersion", report, token));
    }

    private SfInternalWitnessPlan internal()
    {
        var plan = new SfInternalWitnessPlan();
        plan.setJobNo("J-1"); plan.setPlanProcessValue("工序"); plan.setComponentName("部件"); plan.setWitnessPointValue("W");
        return plan;
    }

    private SfSupplierWitnessPlan supplier()
    {
        var plan = new SfSupplierWitnessPlan();
        plan.setJobNo("J-1"); plan.setPlanProcess("工序"); plan.setComponentName("部件"); plan.setWitnessPoint("W");
        return plan;
    }

    private SysWorkflowConfig workflow(String json)
    {
        var config = new SysWorkflowConfig();
        config.setManagerUserId(1L); config.setConfigJson(json);
        return config;
    }
}
