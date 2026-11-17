package com.liangyu.framework.web.service;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;
import com.liangyu.system.service.IWorkflowDynamicPermissionService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

class SupplierBusinessPermissionServiceTest
{
    private final SupplierBusinessPermissionService service = new SupplierBusinessPermissionService();
    private final IWorkflowDynamicPermissionService workflow = mock(IWorkflowDynamicPermissionService.class);

    @AfterEach void cleanup() { RequestContextHolder.resetRequestAttributes(); }

    @Test void factoryWorkflowAuthorityDoesNotAuthorizeSupplierEntry()
    {
        entry("supplierWitnessNotice");
        when(workflow.hasWorkflowViewPermission(4)).thenReturn(true);
        when(workflow.hasWorkflowActionPermission(4)).thenReturn(true);
        when(workflow.hasWorkflowTerminatePermission(4)).thenReturn(true);
        assertFalse(service.hasWorkflowViewPermission(4));
        assertFalse(service.hasWorkflowActionPermission(4));
        assertFalse(service.hasWorkflowTerminatePermission(4));
        when(workflow.hasWorkflowViewPermission(8)).thenReturn(true);
        assertTrue(service.hasWorkflowViewPermission(4));
        assertFalse(service.hasWorkflowViewPermission(0));
    }

    @Test void originalEntryPreservesOriginalWorkflowAndButtonNamespace()
    {
        entry("witnessNotice");
        when(workflow.hasWorkflowActionPermission(4)).thenReturn(true);
        assertTrue(service.hasWorkflowActionPermission(4));
        var permissions = mock(PermissionService.class);
        ReflectionTestUtils.setField(service, "permissions", permissions);
        when(permissions.hasPermi("planManagement:witnessNotice:edit")).thenReturn(true);
        assertTrue(service.hasPermi("planManagement:witnessNotice:edit"));
        entry("supplierWitnessNotice");
        assertFalse(service.hasPermi("planManagement:witnessNotice:edit"));
        verify(permissions).hasPermi("planManagement:supplierWitnessNotice:edit");
    }

    private void entry(String module)
    {
        ReflectionTestUtils.setField(service, "workflow", workflow);
        var request = new MockHttpServletRequest(); request.setServletPath("/planManagement/" + module);
        RequestContextHolder.setRequestAttributes(new ServletRequestAttributes(request));
    }
}
