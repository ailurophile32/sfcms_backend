package com.liangyu.system.utils;

import static org.junit.jupiter.api.Assertions.*;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

class SupplierBusinessScopeTest
{
    @AfterEach void cleanup() { RequestContextHolder.resetRequestAttributes(); }
    @Test void onlyExactSupplierBusinessEntrypointsChangeScope()
    {
        for (String path : new String[]{"/planManagement/supplierNuclearQualityPlan", "/api/planManagement/supplierWitnessNotice/12/submit"})
        {
            setPath(path); assertEquals(1, SupplierBusinessScope.scope());
            assertEquals("planManagement:supplierWitnessNotice:query", SupplierBusinessScope.permission("planManagement:witnessNotice:query"));
        }
        for (String path : new String[]{"/planManagement/witnessNotice", "/planManagement/supplierWitnessPlan", "/planManagement/supplierWitnessNoticeFake"})
        {
            setPath(path); assertEquals(0, SupplierBusinessScope.scope());
        }
    }
    private void setPath(String path)
    {
        MockHttpServletRequest request = new MockHttpServletRequest(); request.setServletPath(path);
        RequestContextHolder.setRequestAttributes(new ServletRequestAttributes(request));
    }
}
