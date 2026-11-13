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
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

/** 各个计划写入入口必须携带保存前后快照，未成功写入不得注册联动。 */
@org.junit.jupiter.api.extension.ExtendWith(com.liangyu.system.utils.IntegrityTestSupport.class)
class SfInternalWitnessPlanArchiveSyncEntryTest
{
    private SfInternalWitnessPlanServiceImpl service;
    private SfInternalWitnessPlanMapper plans;
    private ISfDocumentArchiveService archive;

    @BeforeEach
    void setUp()
    {
        service = new SfInternalWitnessPlanServiceImpl();
        plans = mock(SfInternalWitnessPlanMapper.class);
        archive = mock(ISfDocumentArchiveService.class);
        ReflectionTestUtils.setField(service, "internalWitnessPlanMapper", plans);
        ReflectionTestUtils.setField(service, "documentArchiveService", archive);
        ReflectionTestUtils.setField(service, "dictDataService", mock(ISfDictDataService.class));
        ReflectionTestUtils.setField(service, "notificationService", mock(ISysNotificationService.class));
        ReflectionTestUtils.setField(service, "supervisionAgreementService", mock(ISfSupervisionAgreementService.class));
    }

    private SfInternalWitnessPlan plan(long id)
    {
        SfInternalWitnessPlan plan = new SfInternalWitnessPlan();
        plan.setPlanId(id);
        plan.setSourceType(SfInternalWitnessPlanSourceType.DISPATCH_PLAN.getCode());
        plan.setPlanStatus(SfInternalWitnessPlanStatus.TO_ISSUE.getCode());
        plan.setJobNo("JOB-1");
        plan.setWitnessPointValue("P-" + id);
        plan.setWitnessPointType("H");
        plan.setAttachmentJson("before-" + id);
        return plan;
    }

    @Test
    void singleCreationUsesActualGeneratedIdAndCreator()
    {
        SfInternalWitnessPlan plan = plan(1L);
        when(plans.insertInternalWitnessPlan(plan)).thenAnswer(call -> {
            plan.setPlanId(10L);
            return 1;
        });
        assertEquals(1, service.insertInternalWitnessPlan(plan, "tester", false));
        verify(archive).afterInternalPlanSaved(10L, null, "before-1", true, "tester");
    }

    @Test
    void batchCreationRegistersEveryGeneratedPlan()
    {
        List<SfInternalWitnessPlan> batch = List.of(plan(1L), plan(2L));
        when(plans.insertInternalWitnessPlans(batch)).thenAnswer(call -> {
            batch.get(0).setPlanId(10L);
            batch.get(1).setPlanId(11L);
            return batch;
        });
        Integer rows = ReflectionTestUtils.invokeMethod(service, "insertPlanBatch", batch, "tester", false);
        assertEquals(2, rows);
        verify(archive).afterInternalPlanSaved(10L, null, "before-1", true, "tester");
        verify(archive).afterInternalPlanSaved(11L, null, "before-2", true, "tester");
    }

    @Test
    void ordinaryEditKeepsBeforeAndAfterAttachmentSnapshots()
    {
        SfInternalWitnessPlan current = plan(1L);
        SfInternalWitnessPlan request = plan(1L);
        request.setAttachmentJson("after");
        when(plans.selectInternalWitnessPlanByIdForUpdate(1L)).thenReturn(current);
        when(plans.updateInternalWitnessPlan(request)).thenReturn(1);
        assertEquals(1, service.updateInternalWitnessPlan(request, "tester"));
        verify(archive).afterInternalPlanSaved(1L, "before-1", "after", false, "tester");
    }

    @Test
    void independentAttachmentEntryKeepsSnapshotsAndClosedPlanStillBlocksWrites()
    {
        SfInternalWitnessPlan current = plan(1L);
        when(plans.selectInternalWitnessPlanByIdForUpdate(1L)).thenReturn(current);
        when(plans.updateAttachmentJson(1L, "after", "tester")).thenReturn(1);
        assertEquals(1, service.updateAttachmentJson(1L, "after", "tester"));
        verify(archive).afterInternalPlanSaved(1L, "before-1", "after", false, "tester");
        clearInvocations(archive);
        current.setPlanStatus(SfInternalWitnessPlanStatus.MANUALLY_CLOSED.getCode());
        assertThrows(ServiceException.class, () -> service.updateAttachmentJson(1L, "after", "tester"));
        verifyNoInteractions(archive);
    }

    @Test
    void zeroUpdatedRowsDoesNotRegisterSync()
    {
        when(plans.selectInternalWitnessPlanByIdForUpdate(1L)).thenReturn(plan(1L));
        assertEquals(0, service.updateAttachmentJson(1L, "after", "tester"));
        verifyNoInteractions(archive);
    }
}
