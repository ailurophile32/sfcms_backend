package com.liangyu.system.service.impl;

import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.Mockito.mockingDetails;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.spy;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.liangyu.common.exception.ServiceException;
import com.liangyu.system.domain.SfRcaReport;
import com.liangyu.system.domain.SysWorkflowConfigSnapshot;
import com.liangyu.system.service.ISysWorkflowInstanceService;
import com.liangyu.system.mapper.SfRcaReportMapper;
import com.liangyu.system.service.ISysFormCodeService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.mockito.ArgumentCaptor;
import org.springframework.test.util.ReflectionTestUtils;

class SfRcaDraftRequiredFieldsTest
{
    @ParameterizedTest
    @CsvSource({
        "false, false, true, true, true",
        "false, false, false, false, false",
        "true, true, false, true, true",
        "true, false, true, true, false",
        "true, false, false, false, false"
    })
    void newlyCreatedDraftRetainsServerPermissionsBeforeSubmitConfirmation(
            boolean hasAssignees, boolean isAssignee, boolean draftPermission,
            boolean expectedEditable, boolean expectedOperate)
    {
        SfRcaReportServiceImpl service = new SfRcaReportServiceImpl();
        SfRcaReportMapper mapper = mock(SfRcaReportMapper.class);
        ISysFormCodeService formCode = mock(ISysFormCodeService.class);
        ISysWorkflowInstanceService workflow = mock(ISysWorkflowInstanceService.class);
        ReflectionTestUtils.setField(service, "reportMapper", mapper);
        ReflectionTestUtils.setField(service, "formCodeService", formCode);
        ReflectionTestUtils.setField(service, "workflowInstanceService", workflow);
        SysWorkflowConfigSnapshot snapshot = new SysWorkflowConfigSnapshot();
        snapshot.setConfigSnapshot("{\"nodes\":[]}");
        when(workflow.ensureEnabledWorkflowSnapshot(any(), any())).thenReturn(snapshot);
        when(workflow.hasFirstNodeAssignees(any())).thenReturn(hasAssignees);
        when(workflow.isFirstNodeAssignee(any(), anyLong())).thenReturn(isAssignee);
        when(formCode.nextCode(any(), any())).thenReturn("RCA-CANCEL-001");
        SfRcaReport draft = new SfRcaReport();
        draft.setProblemDescription("取消提交预览后应保留的问题描述");
        doAnswer(invocation -> {
            ((SfRcaReport) invocation.getArgument(0)).setReportId(1L);
            return 1;
        }).when(mapper).insertRcaReport(any());
        when(mapper.selectRcaReportById(1L)).thenReturn(draft);

        SfRcaReport created = service.insertRcaReport(draft, "tester", "测试人", 1L, draftPermission);

        assertNull(created.getWorkflowInstanceId());
        assertEquals(expectedEditable, created.getCanEditBasic());
        assertEquals(expectedOperate, created.getCanOperate());
        if (expectedOperate)
        {
            service.previewRcaSubmit(1L, 1L, draftPermission);
            service.previewRcaSubmit(1L, 1L, draftPermission);
            assertEquals(expectedEditable, created.getCanEditBasic());
            assertNull(created.getWorkflowInstanceId());
        }
        else
        {
            assertThrows(ServiceException.class, () -> service.previewRcaSubmit(1L, 1L, draftPermission));
        }
        SfRcaReport detail = service.selectRcaReportById(1L, 1L, draftPermission);
        assertEquals(expectedEditable, detail.getCanEditBasic());
        assertEquals("取消提交预览后应保留的问题描述", detail.getProblemDescription());
        assertFalse(mockingDetails(workflow).getInvocations().stream().anyMatch(invocation ->
                invocation.getMethod().getName().equals("startWorkflowInstance")
                        || invocation.getMethod().getName().equals("advanceWorkflowInstance")));
    }

    @Test
    void newDraftPersistsWithoutRequiredBusinessFields()
    {
        SfRcaReportServiceImpl service = spy(new SfRcaReportServiceImpl());
        SfRcaReportMapper mapper = mock(SfRcaReportMapper.class);
        ISysFormCodeService formCode = mock(ISysFormCodeService.class);
        ReflectionTestUtils.setField(service, "reportMapper", mapper);
        ReflectionTestUtils.setField(service, "formCodeService", formCode);
        when(formCode.nextCode(any(), any())).thenReturn("RCA-TEST-001");
        doAnswer(invocation -> {
            ((SfRcaReport) invocation.getArgument(0)).setReportId(1L);
            return 1;
        }).when(mapper).insertRcaReport(any());
        SfRcaReport draft = new SfRcaReport();
        doReturn(draft).when(service).selectRcaReportById(anyLong(), anyLong(), anyBoolean());

        service.insertRcaReport(draft, "tester", "测试人", 1L, true);

        ArgumentCaptor<SfRcaReport> saved = ArgumentCaptor.forClass(SfRcaReport.class);
        verify(mapper).insertRcaReport(saved.capture());
        assertNull(saved.getValue().getProjectName());
        assertNull(saved.getValue().getIssueCategory());
        assertNull(saved.getValue().getIssueLevel());
        assertNull(saved.getValue().getProblemDescription());
    }

    @Test
    void invalidProvidedCategoryIsStillRejected()
    {
        SfRcaReportServiceImpl service = new SfRcaReportServiceImpl();
        SfRcaReport draft = new SfRcaReport();
        draft.setIssueCategory(999);

        assertThrows(IllegalArgumentException.class,
                () -> service.insertRcaReport(draft, "tester", "测试人", 1L, true));
    }

    @Test
    void submitValidationStillRejectsMissingFields()
    {
        SfRcaReportServiceImpl service = new SfRcaReportServiceImpl();
        assertThrows(ServiceException.class,
                () -> ReflectionTestUtils.invokeMethod(service, "validateMainFields", new SfRcaReport()));
    }
}
