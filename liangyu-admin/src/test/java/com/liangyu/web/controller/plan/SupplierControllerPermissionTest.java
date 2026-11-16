package com.liangyu.web.controller.plan;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;
import com.liangyu.framework.web.service.PermissionService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

class SupplierControllerPermissionTest
{
    @AfterEach void cleanup() { RequestContextHolder.resetRequestAttributes(); }

    @ParameterizedTest @ValueSource(booleans = {false, true})
    void draftButtonChecksUseTheEntrysOwnPermissions(boolean supplier)
    {
        var request = new MockHttpServletRequest();
        request.setServletPath("/planManagement/" + (supplier ? "supplierWitnessNotice" : "witnessNotice"));
        RequestContextHolder.setRequestAttributes(new ServletRequestAttributes(request));
        var permissions = mock(PermissionService.class);
        var controller = new SfWitnessNoticeController();
        ReflectionTestUtils.setField(controller, "permissionService", permissions);
        String prefix = supplier ? "planManagement:supplierWitnessNotice:" : "planManagement:witnessNotice:";
        when(permissions.hasAnyPermi(prefix + "add," + prefix + "copy," + prefix + "edit")).thenReturn(true);
        Boolean permitted = ReflectionTestUtils.invokeMethod(controller, "hasDraftMenuPermission");
        assertEquals(Boolean.TRUE, permitted);
    }
}
