package com.liangyu.system.service.impl;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.liangyu.common.exception.ServiceException;
import com.liangyu.system.domain.SfInternalWitnessPlan;
import com.liangyu.system.domain.SfQualityMonitorRelease;
import com.liangyu.system.domain.SfRcaReport;
import com.liangyu.system.domain.SfWitnessNotice;
import com.liangyu.system.domain.SysWorkflowInstance;
import com.liangyu.system.enums.QualityMonitorReleaseStatus;
import com.liangyu.system.enums.SfInternalWitnessPlanStatus;
import com.liangyu.system.enums.SfRcaStatus;
import com.liangyu.system.enums.WorkflowInstanceStatus;
import com.liangyu.system.mapper.SfInternalWitnessPlanMapper;
import com.liangyu.system.mapper.SfKnowledgeDocumentMapper;
import com.liangyu.system.mapper.SfQualityMonitorReleaseMapper;
import com.liangyu.system.mapper.SfRcaReportMapper;
import com.liangyu.system.mapper.SfWitnessNoticeMapper;
import com.liangyu.system.service.ISfSupervisionAgreementService;
import com.liangyu.system.service.ISysNotificationService;
import com.liangyu.system.service.ISysWorkflowInstanceService;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.test.util.ReflectionTestUtils;

@org.junit.jupiter.api.extension.ExtendWith(com.liangyu.system.utils.IntegrityTestSupport.class)
class SfFirstNodeWorkflowDeletionServiceTest
{
    @Test
    void deletesInitialQualityMonitorReleaseWithoutWorkflow()
    {
        SfQualityMonitorReleaseMapper mapper = mock(SfQualityMonitorReleaseMapper.class);
        SfQualityMonitorReleaseServiceImpl service = qualityMonitorReleaseService(mapper,
                mock(ISysWorkflowInstanceService.class));
        SfQualityMonitorRelease release = qualityMonitorRelease(1L, null);
        Long[] ids = { 1L };
        when(mapper.selectQualityMonitorReleaseByIdForUpdate(1L)).thenReturn(release);
        when(mapper.deleteQualityMonitorReleaseByIds(ids)).thenReturn(1);

        assertEquals(1, service.deleteQualityMonitorReleaseByIds(ids));
    }

    @Test
    void deletesFirstNodeQualityMonitorReleaseAndWorkflowInstance()
    {
        SfQualityMonitorReleaseMapper mapper = mock(SfQualityMonitorReleaseMapper.class);
        ISysWorkflowInstanceService workflow = mock(ISysWorkflowInstanceService.class);
        SfQualityMonitorReleaseServiceImpl service = qualityMonitorReleaseService(mapper, workflow);
        SfQualityMonitorRelease release = qualityMonitorRelease(1L, 10L);
        Long[] ids = { 1L };
        when(mapper.selectQualityMonitorReleaseByIdForUpdate(1L)).thenReturn(release);
        when(workflow.selectWorkflowInstanceById(10L)).thenReturn(runningInstance(10L, 0));
        when(mapper.deleteQualityMonitorReleaseByIds(ids)).thenReturn(1);

        assertEquals(1, service.deleteQualityMonitorReleaseByIds(ids));
        verifyDeletedWorkflow(workflow, 10L);
    }

    @Test
    void keepsCompletedQualityMonitorReleaseDeletable()
    {
        SfQualityMonitorReleaseMapper mapper = mock(SfQualityMonitorReleaseMapper.class);
        ISysWorkflowInstanceService workflow = mock(ISysWorkflowInstanceService.class);
        SfQualityMonitorReleaseServiceImpl service = qualityMonitorReleaseService(mapper, workflow);
        SfQualityMonitorRelease release = qualityMonitorRelease(1L, 10L);
        release.setStatus(QualityMonitorReleaseStatus.QUALITY_CLOSED.getCode());
        SysWorkflowInstance instance = runningInstance(10L, 2);
        instance.setInstanceStatus(WorkflowInstanceStatus.COMPLETED.getCode());
        Long[] ids = { 1L };
        when(mapper.selectQualityMonitorReleaseByIdForUpdate(1L)).thenReturn(release);
        when(workflow.selectWorkflowInstanceById(10L)).thenReturn(instance);
        when(mapper.deleteQualityMonitorReleaseByIds(ids)).thenReturn(1);

        assertEquals(1, service.deleteQualityMonitorReleaseByIds(ids));
        verify(workflow, never()).deleteWorkflowInstanceByIds(any(Long[].class));
    }

    @Test
    void rejectsQualityMonitorReleaseAtMiddleNodeWithoutPartialDelete()
    {
        SfQualityMonitorReleaseMapper mapper = mock(SfQualityMonitorReleaseMapper.class);
        ISysWorkflowInstanceService workflow = mock(ISysWorkflowInstanceService.class);
        SfQualityMonitorReleaseServiceImpl service = qualityMonitorReleaseService(mapper, workflow);
        SfQualityMonitorRelease first = qualityMonitorRelease(1L, 10L);
        SfQualityMonitorRelease middle = qualityMonitorRelease(2L, 20L);
        when(mapper.selectQualityMonitorReleaseByIdForUpdate(1L)).thenReturn(first);
        when(mapper.selectQualityMonitorReleaseByIdForUpdate(2L)).thenReturn(middle);
        when(workflow.selectWorkflowInstanceById(10L)).thenReturn(runningInstance(10L, 0));
        when(workflow.selectWorkflowInstanceById(20L)).thenReturn(runningInstance(20L, 1));

        assertThrows(ServiceException.class, () -> service.deleteQualityMonitorReleaseByIds(new Long[] { 1L, 2L }));
        verify(workflow, never()).deleteWorkflowInstanceByIds(any(Long[].class));
        verify(mapper, never()).deleteQualityMonitorReleaseByIds(any(Long[].class));
    }

    @Test
    void deletesFirstNodeRcaReportAndWorkflowInstance()
    {
        SfRcaReportMapper mapper = mock(SfRcaReportMapper.class);
        ISysWorkflowInstanceService workflow = mock(ISysWorkflowInstanceService.class);
        SfRcaReportServiceImpl service = new SfRcaReportServiceImpl();
        ReflectionTestUtils.setField(service, "reportMapper", mapper);
        ReflectionTestUtils.setField(service, "knowledgeDocumentMapper", mock(SfKnowledgeDocumentMapper.class));
        ReflectionTestUtils.setField(service, "workflowInstanceService", workflow);
        SfRcaReport report = new SfRcaReport();
        report.setReportId(1L);
        report.setStatus(SfRcaStatus.DRAFT.getCode());
        report.setWorkflowInstanceId(10L);
        Long[] ids = { 1L };
        when(mapper.selectRcaReportByIdForUpdate(1L)).thenReturn(report);
        when(workflow.selectWorkflowInstanceById(10L)).thenReturn(runningInstance(10L, 0));
        when(mapper.deleteRcaReportByIds(ids)).thenReturn(1);

        assertEquals(1, service.deleteRcaReportByIds(ids, "admin", "管理员", 1L));
        verifyDeletedWorkflow(workflow, 10L);
    }

    @Test
    void rejectsRcaReportAtMiddleNode()
    {
        SfRcaReportMapper mapper = mock(SfRcaReportMapper.class);
        ISysWorkflowInstanceService workflow = mock(ISysWorkflowInstanceService.class);
        SfRcaReportServiceImpl service = new SfRcaReportServiceImpl();
        ReflectionTestUtils.setField(service, "reportMapper", mapper);
        ReflectionTestUtils.setField(service, "knowledgeDocumentMapper", mock(SfKnowledgeDocumentMapper.class));
        ReflectionTestUtils.setField(service, "workflowInstanceService", workflow);
        SfRcaReport report = new SfRcaReport();
        report.setReportId(1L);
        report.setStatus(SfRcaStatus.DRAFT.getCode());
        report.setWorkflowInstanceId(10L);
        when(mapper.selectRcaReportByIdForUpdate(1L)).thenReturn(report);
        when(workflow.selectWorkflowInstanceById(10L)).thenReturn(runningInstance(10L, 1));

        assertThrows(ServiceException.class,
                () -> service.deleteRcaReportByIds(new Long[] { 1L }, "admin", "管理员", 1L));
        verify(workflow, never()).deleteWorkflowInstanceByIds(any(Long[].class));
        verify(mapper, never()).deleteRcaReportByIds(any(Long[].class));
    }

    @Test
    void deletesFirstNodeInternalWitnessPlanAndWorkflowInstance()
    {
        SfInternalWitnessPlanMapper mapper = mock(SfInternalWitnessPlanMapper.class);
        SfWitnessNoticeMapper noticeMapper = mock(SfWitnessNoticeMapper.class);
        ISysWorkflowInstanceService workflow = mock(ISysWorkflowInstanceService.class);
        ISysNotificationService notification = mock(ISysNotificationService.class);
        SfInternalWitnessPlanServiceImpl service = internalWitnessPlanService(mapper, noticeMapper, workflow, notification);
        SfInternalWitnessPlan plan = internalWitnessPlan(1L, 10L);
        Long[] ids = { 1L };
        when(mapper.selectInternalWitnessPlanByIdForUpdate(1L)).thenReturn(plan);
        when(workflow.selectWorkflowInstanceById(10L)).thenReturn(runningInstance(10L, 0));
        when(mapper.softDeleteInternalWitnessPlanByIds(ids, "admin")).thenReturn(1);

        assertEquals(1, service.deleteInternalWitnessPlanByIds(ids, "admin"));
        verifyDeletedWorkflow(workflow, 10L);
        verify(notification).syncInternalWitnessPlan(1L);
    }

    @Test
    void activeWitnessNoticeBlocksFirstNodeInternalWitnessPlanDelete()
    {
        SfInternalWitnessPlanMapper mapper = mock(SfInternalWitnessPlanMapper.class);
        SfWitnessNoticeMapper noticeMapper = mock(SfWitnessNoticeMapper.class);
        ISysWorkflowInstanceService workflow = mock(ISysWorkflowInstanceService.class);
        SfInternalWitnessPlanServiceImpl service = internalWitnessPlanService(mapper, noticeMapper, workflow,
                mock(ISysNotificationService.class));
        when(mapper.selectInternalWitnessPlanByIdForUpdate(1L)).thenReturn(internalWitnessPlan(1L, 10L));
        when(noticeMapper.selectActiveWitnessNoticeByInternalPlanId(1L)).thenReturn(new SfWitnessNotice());

        ServiceException error = assertThrows(ServiceException.class,
                () -> service.deleteInternalWitnessPlanByIds(new Long[] { 1L }, "admin"));

        assertEquals("厂内见证计划已关联有效见证通知单，不能删除", error.getMessage());
        verify(workflow, never()).deleteWorkflowInstanceByIds(any(Long[].class));
        verify(mapper, never()).softDeleteInternalWitnessPlanByIds(any(Long[].class), any(String.class));
    }

    @Test
    void rejectsInternalWitnessPlanAtMiddleNode()
    {
        SfInternalWitnessPlanMapper mapper = mock(SfInternalWitnessPlanMapper.class);
        ISysWorkflowInstanceService workflow = mock(ISysWorkflowInstanceService.class);
        SfInternalWitnessPlanServiceImpl service = internalWitnessPlanService(mapper,
                mock(SfWitnessNoticeMapper.class), workflow, mock(ISysNotificationService.class));
        when(mapper.selectInternalWitnessPlanByIdForUpdate(1L)).thenReturn(internalWitnessPlan(1L, 10L));
        when(workflow.selectWorkflowInstanceById(10L)).thenReturn(runningInstance(10L, 1));

        assertThrows(ServiceException.class,
                () -> service.deleteInternalWitnessPlanByIds(new Long[] { 1L }, "admin"));
        verify(workflow, never()).deleteWorkflowInstanceByIds(any(Long[].class));
        verify(mapper, never()).softDeleteInternalWitnessPlanByIds(any(Long[].class), any(String.class));
    }

    private static SfQualityMonitorReleaseServiceImpl qualityMonitorReleaseService(
            SfQualityMonitorReleaseMapper mapper, ISysWorkflowInstanceService workflow)
    {
        SfQualityMonitorReleaseServiceImpl service = new SfQualityMonitorReleaseServiceImpl();
        ReflectionTestUtils.setField(service, "releaseMapper", mapper);
        ReflectionTestUtils.setField(service, "workflowInstanceService", workflow);
        return service;
    }

    private static SfInternalWitnessPlanServiceImpl internalWitnessPlanService(SfInternalWitnessPlanMapper mapper,
            SfWitnessNoticeMapper noticeMapper, ISysWorkflowInstanceService workflow,
            ISysNotificationService notification)
    {
        SfInternalWitnessPlanServiceImpl service = new SfInternalWitnessPlanServiceImpl();
        ReflectionTestUtils.setField(service, "internalWitnessPlanMapper", mapper);
        ReflectionTestUtils.setField(service, "witnessNoticeMapper", noticeMapper);
        ReflectionTestUtils.setField(service, "workflowInstanceService", workflow);
        ReflectionTestUtils.setField(service, "notificationService", notification);
        ReflectionTestUtils.setField(service, "supervisionAgreementService", mock(ISfSupervisionAgreementService.class));
        return service;
    }

    private static SfQualityMonitorRelease qualityMonitorRelease(Long id, Long workflowInstanceId)
    {
        SfQualityMonitorRelease release = new SfQualityMonitorRelease();
        release.setReleaseId(id);
        release.setStatus(QualityMonitorReleaseStatus.DRAFT.getCode());
        release.setWorkflowInstanceId(workflowInstanceId);
        return release;
    }

    private static SfInternalWitnessPlan internalWitnessPlan(Long id, Long workflowInstanceId)
    {
        SfInternalWitnessPlan plan = new SfInternalWitnessPlan();
        plan.setPlanId(id);
        plan.setJobNo("JOB-" + id);
        plan.setPlanStatus(SfInternalWitnessPlanStatus.TO_ISSUE.getCode());
        plan.setWorkflowInstanceId(workflowInstanceId);
        return plan;
    }

    private static SysWorkflowInstance runningInstance(Long id, Integer currentNodeIndex)
    {
        SysWorkflowInstance instance = new SysWorkflowInstance();
        instance.setInstanceId(id);
        instance.setInstanceStatus(WorkflowInstanceStatus.RUNNING.getCode());
        instance.setCurrentNodeIndex(currentNodeIndex);
        return instance;
    }

    private static void verifyDeletedWorkflow(ISysWorkflowInstanceService workflow, Long expectedId)
    {
        ArgumentCaptor<Long[]> captor = ArgumentCaptor.forClass(Long[].class);
        verify(workflow).deleteWorkflowInstanceByIds(captor.capture());
        assertEquals(1, captor.getValue().length);
        assertEquals(expectedId, captor.getValue()[0]);
    }
}
