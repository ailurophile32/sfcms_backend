package com.liangyu.system.service.impl;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.liangyu.common.exception.ServiceException;
import com.liangyu.system.domain.SfInternalWitnessPlan;
import com.liangyu.system.domain.SfWitnessNotice;
import com.liangyu.system.domain.SysWorkflowInstance;
import com.liangyu.system.enums.SfInternalWitnessPlanStatus;
import com.liangyu.system.enums.SfWitnessNoticeStatus;
import com.liangyu.system.enums.WorkflowInstanceStatus;
import com.liangyu.system.mapper.SfDispatchPlanMapper;
import com.liangyu.system.mapper.SfInternalWitnessPlanMapper;
import com.liangyu.system.mapper.SfWitnessNoticeMapper;
import com.liangyu.system.service.ISysWorkflowInstanceService;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.test.util.ReflectionTestUtils;

/**
 * 见证业务终态删除规则测试。
 *
 * 功能职责：验证见证通知和厂内见证计划只允许业务完结或管理员终止记录软删除。
 * 输入：业务状态与流程实例状态组合。
 * 输出：删除行数或包含业务标识的明确异常。
 * 约束：批量中任一记录不可删除时不调用软删除，也不回退来源调度状态。
 */
class SfWitnessDeletionServiceTest
{
    @Test
    void deletesClosedAndAdministratorTerminatedWitnessNotices()
    {
        SfWitnessNoticeMapper mapper = mock(SfWitnessNoticeMapper.class);
        ISysWorkflowInstanceService workflowService = mock(ISysWorkflowInstanceService.class);
        SfWitnessNoticeServiceImpl service = new SfWitnessNoticeServiceImpl();
        ReflectionTestUtils.setField(service, "witnessNoticeMapper", mapper);
        ReflectionTestUtils.setField(service, "workflowInstanceService", workflowService);
        SfWitnessNotice closed = witnessNotice(1L, "JZTZ-001", SfWitnessNoticeStatus.CLOSED, 11L);
        SfWitnessNotice terminated = witnessNotice(2L, "JZTZ-002", SfWitnessNoticeStatus.TERMINATED, 12L);
        Long[] ids = { 1L, 2L };
        when(mapper.selectWitnessNoticeByIdForUpdate(1L)).thenReturn(closed);
        when(mapper.selectWitnessNoticeByIdForUpdate(2L)).thenReturn(terminated);
        when(workflowService.selectWorkflowInstanceById(11L))
                .thenReturn(workflowInstance(11L, WorkflowInstanceStatus.COMPLETED));
        when(workflowService.selectWorkflowInstanceById(12L))
                .thenReturn(workflowInstance(12L, WorkflowInstanceStatus.TERMINATED));
        when(mapper.deleteWitnessNoticeByIds(ids, "manager")).thenReturn(2);

        assertEquals(2, service.deleteWitnessNoticeByIds(ids, "manager"));
    }

    @Test
    void deletesFirstNodeDraftWitnessNoticeAndWorkflowInstance()
    {
        SfWitnessNoticeMapper mapper = mock(SfWitnessNoticeMapper.class);
        ISysWorkflowInstanceService workflowService = mock(ISysWorkflowInstanceService.class);
        SfWitnessNoticeServiceImpl service = new SfWitnessNoticeServiceImpl();
        ReflectionTestUtils.setField(service, "witnessNoticeMapper", mapper);
        ReflectionTestUtils.setField(service, "workflowInstanceService", workflowService);
        SfWitnessNotice draft = witnessNotice(1L, "JZTZ-001", SfWitnessNoticeStatus.DRAFT, 11L);
        SysWorkflowInstance instance = workflowInstance(11L, WorkflowInstanceStatus.RUNNING);
        instance.setCurrentNodeIndex(0);
        Long[] ids = { 1L };
        when(mapper.selectWitnessNoticeByIdForUpdate(1L)).thenReturn(draft);
        when(workflowService.selectWorkflowInstanceById(11L)).thenReturn(instance);
        when(mapper.deleteWitnessNoticeByIds(ids, "manager")).thenReturn(1);

        assertEquals(1, service.deleteWitnessNoticeByIds(ids, "manager"));

        ArgumentCaptor<Long[]> captor = ArgumentCaptor.forClass(Long[].class);
        verify(workflowService).deleteWorkflowInstanceByIds(captor.capture());
        assertArrayEquals(new Long[] { 11L }, captor.getValue());
    }

    @Test
    void rejectsWholeWitnessNoticeBatchWhenOneWasCancelled()
    {
        SfWitnessNoticeMapper mapper = mock(SfWitnessNoticeMapper.class);
        ISysWorkflowInstanceService workflowService = mock(ISysWorkflowInstanceService.class);
        SfWitnessNoticeServiceImpl service = new SfWitnessNoticeServiceImpl();
        ReflectionTestUtils.setField(service, "witnessNoticeMapper", mapper);
        ReflectionTestUtils.setField(service, "workflowInstanceService", workflowService);
        SfWitnessNotice closed = witnessNotice(1L, "JZTZ-001", SfWitnessNoticeStatus.CLOSED, 11L);
        SfWitnessNotice cancelled = witnessNotice(2L, "JZTZ-002", SfWitnessNoticeStatus.CLOSED, 12L);
        when(mapper.selectWitnessNoticeByIdForUpdate(1L)).thenReturn(closed);
        when(mapper.selectWitnessNoticeByIdForUpdate(2L)).thenReturn(cancelled);
        when(workflowService.selectWorkflowInstanceById(11L))
                .thenReturn(workflowInstance(11L, WorkflowInstanceStatus.COMPLETED));
        when(workflowService.selectWorkflowInstanceById(12L))
                .thenReturn(workflowInstance(12L, WorkflowInstanceStatus.CANCELLED));

        ServiceException error = assertThrows(ServiceException.class,
                () -> service.deleteWitnessNoticeByIds(new Long[] { 1L, 2L }, "manager"));

        assertEquals("见证通知【JZTZ-002】流程已撤回或被系统取消，不能删除", error.getMessage());
        verify(mapper, never()).deleteWitnessNoticeByIds(any(Long[].class), anyString());
    }

    @Test
    void deletesCompletedAndAdministratorTerminatedInternalWitnessPlansWithoutSourceRollback()
    {
        SfInternalWitnessPlanMapper mapper = mock(SfInternalWitnessPlanMapper.class);
        SfDispatchPlanMapper dispatchMapper = mock(SfDispatchPlanMapper.class);
        ISysWorkflowInstanceService workflowService = mock(ISysWorkflowInstanceService.class);
        SfInternalWitnessPlanServiceImpl service = new SfInternalWitnessPlanServiceImpl();
        ReflectionTestUtils.setField(service, "internalWitnessPlanMapper", mapper);
        ReflectionTestUtils.setField(service, "dispatchPlanMapper", dispatchMapper);
        ReflectionTestUtils.setField(service, "workflowInstanceService", workflowService);
        SfInternalWitnessPlan completed = internalPlan(1L, "A001", SfInternalWitnessPlanStatus.COMPLETED, 21L);
        SfInternalWitnessPlan terminated = internalPlan(2L, "A002", SfInternalWitnessPlanStatus.WAIT_EXECUTION, 22L);
        Long[] ids = { 1L, 2L };
        when(mapper.selectInternalWitnessPlanByIdForUpdate(1L)).thenReturn(completed);
        when(mapper.selectInternalWitnessPlanByIdForUpdate(2L)).thenReturn(terminated);
        when(workflowService.selectWorkflowInstanceById(21L))
                .thenReturn(workflowInstance(21L, WorkflowInstanceStatus.COMPLETED));
        when(workflowService.selectWorkflowInstanceById(22L))
                .thenReturn(workflowInstance(22L, WorkflowInstanceStatus.TERMINATED));
        when(mapper.softDeleteInternalWitnessPlanByIds(ids, "manager")).thenReturn(2);

        assertEquals(2, service.deleteInternalWitnessPlanByIds(ids, "manager"));
        verify(dispatchMapper, never()).updateWitnessPlanStatusByDetailIds(
                any(Long[].class), any(Integer.class), anyString());
    }

    @Test
    void rejectsWholeInternalPlanBatchWhenBusinessIsStillWaitingForExecution()
    {
        SfInternalWitnessPlanMapper mapper = mock(SfInternalWitnessPlanMapper.class);
        ISysWorkflowInstanceService workflowService = mock(ISysWorkflowInstanceService.class);
        SfInternalWitnessPlanServiceImpl service = new SfInternalWitnessPlanServiceImpl();
        ReflectionTestUtils.setField(service, "internalWitnessPlanMapper", mapper);
        ReflectionTestUtils.setField(service, "workflowInstanceService", workflowService);
        SfInternalWitnessPlan completed = internalPlan(1L, "A001", SfInternalWitnessPlanStatus.COMPLETED, 21L);
        SfInternalWitnessPlan waiting = internalPlan(2L, "A002", SfInternalWitnessPlanStatus.WAIT_EXECUTION, 22L);
        when(mapper.selectInternalWitnessPlanByIdForUpdate(1L)).thenReturn(completed);
        when(mapper.selectInternalWitnessPlanByIdForUpdate(2L)).thenReturn(waiting);
        when(workflowService.selectWorkflowInstanceById(21L))
                .thenReturn(workflowInstance(21L, WorkflowInstanceStatus.COMPLETED));
        when(workflowService.selectWorkflowInstanceById(22L))
                .thenReturn(workflowInstance(22L, WorkflowInstanceStatus.COMPLETED));

        ServiceException error = assertThrows(ServiceException.class,
                () -> service.deleteInternalWitnessPlanByIds(new Long[] { 1L, 2L }, "manager"));

        assertEquals("厂内见证计划【工号=A002，ID=2】流程虽已完成，但业务仍处于“待执行”，不能删除", error.getMessage());
        verify(mapper, never()).softDeleteInternalWitnessPlanByIds(any(Long[].class), anyString());
    }

    private static SfWitnessNotice witnessNotice(Long id, String number, SfWitnessNoticeStatus status,
            Long workflowInstanceId)
    {
        SfWitnessNotice notice = new SfWitnessNotice();
        notice.setNoticeId(id);
        notice.setNoticeNo(number);
        notice.setStatus(status.getCode());
        notice.setWorkflowInstanceId(workflowInstanceId);
        return notice;
    }

    private static SfInternalWitnessPlan internalPlan(Long id, String jobNo,
            SfInternalWitnessPlanStatus status, Long workflowInstanceId)
    {
        SfInternalWitnessPlan plan = new SfInternalWitnessPlan();
        plan.setPlanId(id);
        plan.setJobNo(jobNo);
        plan.setPlanStatus(status.getCode());
        plan.setWorkflowInstanceId(workflowInstanceId);
        return plan;
    }

    private static SysWorkflowInstance workflowInstance(Long id, WorkflowInstanceStatus status)
    {
        SysWorkflowInstance instance = new SysWorkflowInstance();
        instance.setInstanceId(id);
        instance.setInstanceStatus(status.getCode());
        return instance;
    }
}
