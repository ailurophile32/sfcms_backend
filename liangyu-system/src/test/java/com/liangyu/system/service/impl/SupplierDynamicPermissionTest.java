package com.liangyu.system.service.impl;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;
import com.liangyu.system.mapper.*;
import com.liangyu.system.service.ISysMenuService;
import com.liangyu.system.service.ISysWorkflowInstanceService;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

class SupplierDynamicPermissionTest
{
    private final ISysWorkflowInstanceService workflows = mock(ISysWorkflowInstanceService.class);
    private final SysWorkflowTaskMapper tasks = mock(SysWorkflowTaskMapper.class);
    private final WorkflowDynamicPermissionServiceImpl service = new WorkflowDynamicPermissionServiceImpl(workflows,
            mock(ISysMenuService.class), mock(SysWorkflowConfigMapper.class), mock(SysWorkflowConfigSnapshotMapper.class),
            mock(SysWorkflowMessageMapper.class), tasks);

    @Test void factoryTaskAndConfiguredAssigneeDoNotGrantSupplierEntry()
    {
        when(tasks.existsPendingInternalNoticeTask(eq(9L), anyInt(), anyInt(), anyInt())).thenReturn(true);
        when(workflows.isWorkflowAssignee(4, 9L)).thenReturn(true);
        assertTrue(service.hasWorkflowViewPermission(4, 9L));
        assertTrue(service.hasWorkflowActionPermission(4, 9L));
        assertFalse(service.hasWorkflowViewPermission(8, 9L));
        assertFalse(service.hasWorkflowActionPermission(8, 9L));
    }

    @Test void actualLegacySupplierParticipantKeepsViewAndFrozenTaskHandling()
    {
        when(tasks.existsLegacySupplierParticipant(9L)).thenReturn(true);
        when(tasks.existsLegacySupplierStandardParticipant(9L)).thenReturn(true);
        when(tasks.existsPendingWorkflowAssignee(eq(4), eq(9L), anyInt(), anyInt())).thenReturn(true);
        assertTrue(service.hasWorkflowViewPermission(8, 9L));
        assertTrue(service.hasWorkflowActionPermission(8, 9L));
        when(workflows.isWorkflowManager(4, 9L)).thenReturn(true);
        assertTrue(service.hasWorkflowTerminatePermission(8, 9L));
        when(tasks.existsLegacySupplierStandardParticipant(9L)).thenReturn(false);
        assertFalse(service.hasWorkflowTerminatePermission(8, 9L));
    }

    @Test void legacySupplementOnlyUserRemainsRestrictedToTheirOwnFrozenDocuments()
    {
        var request = new MockHttpServletRequest(); request.setServletPath("/planManagement/supplierWitnessNotice");
        RequestContextHolder.setRequestAttributes(new ServletRequestAttributes(request));
        try
        {
            when(tasks.existsLegacySupplierParticipant(9L)).thenReturn(true);
            assertTrue(service.hasWorkflowViewPermission(8, 9L));
            assertFalse(service.hasWorkflowActionPermission(8, 9L));
            assertTrue(service.isWitnessSupplementOnlyViewer(9L));
        }
        finally { RequestContextHolder.resetRequestAttributes(); }
    }
}
