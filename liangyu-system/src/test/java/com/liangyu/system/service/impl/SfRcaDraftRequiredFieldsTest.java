package com.liangyu.system.service.impl;

import static org.junit.jupiter.api.Assertions.assertNull;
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
import com.liangyu.system.mapper.SfRcaReportMapper;
import com.liangyu.system.service.ISysFormCodeService;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.test.util.ReflectionTestUtils;

class SfRcaDraftRequiredFieldsTest
{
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
        doReturn(draft).when(service).selectRcaReportById(anyLong(), anyLong());

        service.insertRcaReport(draft, "tester", "测试人", 1L);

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
                () -> service.insertRcaReport(draft, "tester", "测试人", 1L));
    }

    @Test
    void submitValidationStillRejectsMissingFields()
    {
        SfRcaReportServiceImpl service = new SfRcaReportServiceImpl();
        assertThrows(ServiceException.class,
                () -> ReflectionTestUtils.invokeMethod(service, "validateMainFields", new SfRcaReport()));
    }
}
