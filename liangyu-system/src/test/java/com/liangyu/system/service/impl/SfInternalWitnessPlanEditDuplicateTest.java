package com.liangyu.system.service.impl;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

import com.liangyu.common.exception.ServiceException;
import com.liangyu.system.domain.SfInternalWitnessPlan;
import com.liangyu.system.enums.SfInternalWitnessPlanSourceType;
import com.liangyu.system.enums.SfInternalWitnessPlanStatus;
import com.liangyu.system.mapper.SfInternalWitnessPlanMapper;
import com.liangyu.system.service.ISfDictDataService;
import com.liangyu.system.service.ISfDocumentArchiveService;
import com.liangyu.system.service.ISfSupervisionAgreementService;
import com.liangyu.system.service.ISysNotificationService;
import com.liangyu.system.utils.IntegrityTestSupport;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.test.util.ReflectionTestUtils;

/** 已确认重复创建的计划仍可维护非判重字段，改动业务键时继续阻止新增冲突。 */
@ExtendWith(IntegrityTestSupport.class)
class SfInternalWitnessPlanEditDuplicateTest
{
    private SfInternalWitnessPlanServiceImpl service;
    private SfInternalWitnessPlanMapper mapper;

    @BeforeEach
    void setUp()
    {
        service = new SfInternalWitnessPlanServiceImpl();
        mapper = mock(SfInternalWitnessPlanMapper.class);
        ReflectionTestUtils.setField(service, "internalWitnessPlanMapper", mapper);
        ReflectionTestUtils.setField(service, "dictDataService", mock(ISfDictDataService.class));
        ReflectionTestUtils.setField(service, "documentArchiveService", mock(ISfDocumentArchiveService.class));
        ReflectionTestUtils.setField(service, "notificationService", mock(ISysNotificationService.class));
        ReflectionTestUtils.setField(service, "supervisionAgreementService", mock(ISfSupervisionAgreementService.class));
        when(mapper.updateInternalWitnessPlan(any())).thenReturn(1);
    }

    private SfInternalWitnessPlan plan(long id, String point)
    {
        SfInternalWitnessPlan plan = new SfInternalWitnessPlan();
        plan.setPlanId(id);
        plan.setSourceType(SfInternalWitnessPlanSourceType.SUPERVISION_AGREEMENT.getCode());
        plan.setPlanStatus(SfInternalWitnessPlanStatus.TO_ISSUE.getCode());
        plan.setJobNo("JOB-1");
        plan.setComponentName("定子");
        plan.setPlanProcessValue("P1");
        plan.setWitnessPointValue(point);
        plan.setWitnessPointType("W");
        plan.setActiveKey("confirmed-duplicate-" + id);
        return plan;
    }

    @Test
    void editingExistingDuplicateKeepsItsKeyAndSavesChangedFields()
    {
        SfInternalWitnessPlan current = plan(1L, "W1");
        SfInternalWitnessPlan request = plan(1L, "W1");
        request.setRemark("修改后的备注");
        request.setNoticeDays(3);
        request.setWitnessPointType("H");
        when(mapper.selectInternalWitnessPlanByIdForUpdate(1L)).thenReturn(current);
        when(mapper.selectActiveInternalWitnessPlansByJobNo("JOB-1"))
                .thenReturn(List.of(current, plan(2L, "W1")));

        assertEquals(1, service.updateInternalWitnessPlan(request, "tester"));
        verify(mapper).updateInternalWitnessPlan(request);
        assertEquals(current.getActiveKey(), request.getActiveKey());
        assertEquals("修改后的备注", request.getRemark());
        assertEquals(3, request.getNoticeDays());
        assertEquals("H", request.getWitnessPointType());
    }

    @Test
    void changingBusinessKeyToAnotherPlanStillRejectsWithoutWriting()
    {
        SfInternalWitnessPlan current = plan(1L, "W1");
        SfInternalWitnessPlan request = plan(1L, "W2");
        when(mapper.selectInternalWitnessPlanByIdForUpdate(1L)).thenReturn(current);
        when(mapper.selectActiveInternalWitnessPlansByJobNo("JOB-1"))
                .thenReturn(List.of(current, plan(2L, "W2")));

        ServiceException error = assertThrows(ServiceException.class,
                () -> service.updateInternalWitnessPlan(request, "tester"));
        assertEquals("厂内见证计划已存在，请勿重复创建", error.getMessage());
        verify(mapper, never()).updateInternalWitnessPlan(any());
    }

    @Test
    void changingBusinessKeyToUnusedPointRebuildsKey()
    {
        SfInternalWitnessPlan current = plan(1L, "W1");
        SfInternalWitnessPlan request = plan(1L, "W2");
        when(mapper.selectInternalWitnessPlanByIdForUpdate(1L)).thenReturn(current);
        when(mapper.selectActiveInternalWitnessPlansByJobNo("JOB-1")).thenReturn(List.of(current));

        assertEquals(1, service.updateInternalWitnessPlan(request, "tester"));
        assertNotEquals(current.getActiveKey(), request.getActiveKey());
        verify(mapper).updateInternalWitnessPlan(request);
    }
}
