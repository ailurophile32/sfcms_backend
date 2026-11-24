package com.liangyu.system.service.impl;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;
import com.liangyu.common.exception.ServiceException;
import com.liangyu.system.domain.SfWitnessNotice;
import com.liangyu.system.mapper.SfWitnessNoticeMapper;
import com.liangyu.system.domain.vo.SfWitnessNoticeCandidatePlan;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

class SupplierWitnessNoticeScopeTest
{
    private final SfWitnessNoticeServiceImpl service = new SfWitnessNoticeServiceImpl();
    private final SfWitnessNoticeMapper mapper = mock(SfWitnessNoticeMapper.class);

    @AfterEach void cleanup() { RequestContextHolder.resetRequestAttributes(); }

    @ParameterizedTest @ValueSource(booleans = {false, true})
    void rejectsOppositeScopeDetailVersionAndWriteBeforeAnyWorkflowOrSourceUse(boolean supplier)
    {
        entry(supplier);
        var opposite = new SfWitnessNotice(); opposite.setNoticeId(12L);
        opposite.setCategoryType(supplier ? 0 : 1);
        when(mapper.selectWitnessNoticeById(12L)).thenReturn(opposite);
        when(mapper.selectWitnessNoticeByIdForUpdate(12L)).thenReturn(opposite);
        assertThrows(ServiceException.class, () -> service.selectWitnessNoticeById(12L, 9L));
        assertThrows(ServiceException.class, () -> service.selectVersions(12L));
        assertThrows(ServiceException.class, () -> service.copyWitnessNotice(12L, "operator", 9L));
        assertThrows(ServiceException.class, () -> service.withdrawWitnessNotice(12L, opposite, "operator", 9L));
        verify(mapper, never()).updateWitnessNotice(any());
        verify(mapper, never()).insertWitnessNotice(any());
    }

    @Test void supplierCannotReadOrCreateFactorySourceThroughSharedControllerAliases()
    {
        entry(true);
        assertThrows(ServiceException.class, () -> service.prepareBatchNotices(1L, "operator", 9L, false));
        assertThrows(ServiceException.class, () -> service.prepareFromInternalPlanWorkflowTask(1L, "operator", 9L));
        assertThrows(ServiceException.class, () -> service.previewInternalPlanWorkflowTaskSubmit(1L, 9L));
        assertThrows(ServiceException.class, () -> service.createFromInternalPlan(1L, "operator", 9L));
        var unsaved = new SfWitnessNotice(); unsaved.setInternalPlanId(1L);
        assertThrows(ServiceException.class, () -> service.prepareDocumentNotice(unsaved, "operator", 9L, true));
        verifyNoInteractions(mapper);
    }

    @ParameterizedTest @ValueSource(booleans = {false, true})
    void candidateSourceIsFixedEvenForNullOrForgedQuery(boolean supplier)
    {
        entry(supplier);
        service.selectCandidateWitnessPlanList(null);
        var query = new SfWitnessNoticeCandidatePlan(); query.getParams().put("supplierScope", !supplier);
        service.selectCandidateWitnessPlanList(query);
        var captured = org.mockito.ArgumentCaptor.forClass(SfWitnessNoticeCandidatePlan.class);
        verify(mapper, times(2)).selectCandidateWitnessPlanList(captured.capture());
        captured.getAllValues().forEach(q -> assertEquals(supplier, q.getParams().get("supplierScope")));
    }

    private void entry(boolean supplier)
    {
        ReflectionTestUtils.setField(service, "witnessNoticeMapper", mapper);
        var request = new MockHttpServletRequest();
        request.setServletPath("/planManagement/" + (supplier ? "supplierWitnessNotice" : "witnessNotice"));
        RequestContextHolder.setRequestAttributes(new ServletRequestAttributes(request));
    }
}
