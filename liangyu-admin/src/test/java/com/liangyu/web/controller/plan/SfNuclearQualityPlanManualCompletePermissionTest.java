package com.liangyu.web.controller.plan;

import static org.junit.jupiter.api.Assertions.*;
import com.liangyu.system.domain.SfNuclearQualityPlan;
import org.junit.jupiter.api.Test;
import org.springframework.security.access.prepost.PreAuthorize;

class SfNuclearQualityPlanManualCompletePermissionTest
{
    @Test void precheckAndExecutionRequireIndependentPermission() throws Exception
    {
        for (String method : new String[]{"checkManualComplete","manualComplete"})
        {
            var endpoint=SfNuclearQualityPlanController.class.getMethod(method,Long.class,SfNuclearQualityPlan.class);
            assertEquals("@ss.hasPermi('planManagement:nuclearQualityPlan:manualComplete')",
                    endpoint.getAnnotation(PreAuthorize.class).value());
        }
    }
}
