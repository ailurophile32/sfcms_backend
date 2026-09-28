package com.liangyu.system.service.impl;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.liangyu.common.exception.ServiceException;
import com.liangyu.system.domain.SfCnncQualityPlanChange;
import com.liangyu.system.domain.SfNuclearQualityPlan;
import com.liangyu.system.domain.SysWorkflowConfigSnapshot;
import com.liangyu.system.domain.SysWorkflowInstance;
import com.liangyu.system.enums.CnncQualityPlanChangeStatus;
import com.liangyu.system.enums.NuclearQualityPlanStatus;
import com.liangyu.system.enums.WorkflowInstanceStatus;
import com.liangyu.system.mapper.SfCnncQualityPlanChangeMapper;
import com.liangyu.system.mapper.SfNuclearQualityPlanMapper;
import com.liangyu.system.service.ISysWorkflowInstanceService;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.test.util.ReflectionTestUtils;

/**
 * 质量计划版本生命周期与删除规则测试。
 *
 * 功能职责：验证正常完成和管理员终止允许删除，其他流程状态或不一致数据被后端拦截。
 * 输入：不同业务状态的核电质量计划和中核质量计划变更单。
 * 输出：删除影响行数或明确的业务异常。
 * 约束：仅验证服务层状态边界，不连接数据库。
 */
class SfQualityPlanDeletionServiceTest
{
    @Test
    void rejectsHistoricalSourceForNewWitnessPlansAndChangeOrders()
    {
        var sourceMapper = mock(SfNuclearQualityPlanMapper.class);
        var historical = new SfNuclearQualityPlan();
        historical.setPlanId(1L); historical.setTemplateType(1); historical.setStatus(3);
        historical.setNextPlanId(2L); historical.setDelFlag("0");
        when(sourceMapper.selectNuclearQualityPlanByIdForUpdate(1L)).thenReturn(historical);
        when(sourceMapper.selectNuclearQualityPlanById(1L)).thenReturn(historical);
        var witness = new SfInternalWitnessPlanServiceImpl();
        ReflectionTestUtils.setField(witness, "nuclearQualityPlanMapper", sourceMapper);
        var newWitness = new com.liangyu.system.domain.SfInternalWitnessPlan();
        newWitness.setSourceType(0); newWitness.setSourcePlanId(1L);
        assertThrows(ServiceException.class, () -> witness.insertInternalWitnessPlan(newWitness, "admin"));
        assertThrows(ServiceException.class, () -> witness.selectNuclearPointOptions(1L));
        newWitness.setSourceType(2);
        assertThrows(ServiceException.class, () -> witness.insertInternalWitnessPlan(newWitness, "admin"));
        newWitness.setSourceType(null);
        assertThrows(ServiceException.class, () -> witness.insertInternalWitnessPlan(newWitness, "admin"));
        var changes = new SfCnncQualityPlanChangeServiceImpl();
        ReflectionTestUtils.setField(changes, "sourcePlanMapper", sourceMapper);
        var change = new SfCnncQualityPlanChange(); change.setSourcePlanId(1L);
        assertThrows(ServiceException.class, () -> changes.insertCnncQualityPlanChange(change, "admin", 1L));
    }

    @Test
    void upgradesBothTemplatesWithoutChangingSourceContent()
    {
        for (int template : new int[] { 0, 1 })
        {
            SfNuclearQualityPlanMapper mapper = mock(SfNuclearQualityPlanMapper.class);
            ISysWorkflowInstanceService workflow = mock(ISysWorkflowInstanceService.class);
            when(workflow.ensureEnabledWorkflowSnapshot(any(), any())).thenThrow(new ServiceException("未配置流程"));
            SfNuclearQualityPlanServiceImpl service = new SfNuclearQualityPlanServiceImpl();
            ReflectionTestUtils.setField(service, "planMapper", mapper);
            ReflectionTestUtils.setField(service, "workflowInstanceService", workflow);
            SfNuclearQualityPlan source = new SfNuclearQualityPlan();
            source.setPlanId(1L); source.setTemplateType(template); source.setStatus(3);
            source.setPlanTitle("质量计划"); source.setPlanNo("QP-001"); source.setRevision("A");
            source.setProjectName("项目"); source.setWorkflowInstanceId(10L);
            source.setFormJson("{\"data\":{\"fileNo\":\"FILE-001\",\"internalFileNo\":\"FILE-002\",\"qualityPlanNo\":\"QP-001\",\"draftedBy\":\"旧签名\",\"draftedById\":7,\"coverDate\":\"2026-01-01\"},\"review\":{\"checkedBy\":\"审核人\",\"checkedAt\":\"2026-01-01\"},\"modRows\":[{\"rev\":\"A\"}],\"revisionRows\":[{\"rev\":\"A\"}],\"processRows\":[{\"desc\":\"工序\"}]}");
            source.setAttachmentJson("[{\"url\":\"/old.pdf\"}]");
            String original = source.getFormJson();
            when(mapper.selectNuclearQualityPlanByIdForUpdate(1L)).thenReturn(source);
            when(mapper.insertNuclearQualityPlan(any())).thenAnswer(call -> {
                SfNuclearQualityPlan next = call.getArgument(0); next.setPlanId(2L);
                when(mapper.selectNuclearQualityPlanById(2L)).thenReturn(next); return 1;
            });
            when(mapper.linkNextVersion(any())).thenReturn(1);
            var request = new com.liangyu.system.domain.vo.SfNuclearQualityPlanUpgradeRequest();
            request.setRevision(" B "); request.setChangeReason(" 设计变更 ");
            var next = service.upgradeNuclearQualityPlan(1L, request, "operator", "操作人", 7L);
            assertEquals(1L, next.getVersionRootId()); assertEquals(1L, next.getPreviousPlanId());
            assertEquals(2L, source.getNextPlanId()); assertEquals("B", next.getRevision());
            assertEquals("QP-001", next.getPlanNo()); assertEquals("质量计划", next.getPlanTitle());
            assertEquals(0, next.getStatus()); assertEquals(1, next.getStage());
            org.junit.jupiter.api.Assertions.assertNull(next.getWorkflowInstanceId());
            assertEquals(original, source.getFormJson()); assertEquals(source.getAttachmentJson(), next.getAttachmentJson());
            var form = com.alibaba.fastjson2.JSON.parseObject(next.getFormJson());
            assertEquals("FILE-001", form.getJSONObject("data").getString("fileNo"));
            assertEquals("FILE-002", form.getJSONObject("data").getString("internalFileNo"));
            assertEquals(0, form.getJSONObject("review").size());
            var rows = form.getJSONArray(template == 0 ? "modRows" : "revisionRows");
            assertEquals(2, rows.size()); assertEquals("A", rows.getJSONObject(0).getString("rev"));
            assertEquals("B", rows.getJSONObject(1).getString("rev"));
            assertEquals("操作人", rows.getJSONObject(1).getString("person"));
            assertEquals("设计变更", rows.getJSONObject(1).getString("reason"));
            assertEquals("", rows.getJSONObject(1).getString("content"));
            assertEquals("B", form.getJSONObject("data").getString(template == 0 ? "qualityPlanRev" : "rev"));
            if (template == 0) {
                assertEquals("升版原因：设计变更；更改人：操作人", rows.getJSONObject(1).getString("scope"));
                org.junit.jupiter.api.Assertions.assertNull(form.getJSONObject("data").get("draftedBy"));
                org.junit.jupiter.api.Assertions.assertNull(form.getJSONObject("data").get("coverDate"));
            }
            assertThrows(ServiceException.class, () -> service.upgradeNuclearQualityPlan(1L, request, "operator", "操作人", 7L));
        }
    }

    @Test
    void rejectsPendingHistoricalBlankAndDuplicateUpgradesBeforeInsert()
    {
        SfNuclearQualityPlanMapper mapper = mock(SfNuclearQualityPlanMapper.class);
        SfNuclearQualityPlanServiceImpl service = new SfNuclearQualityPlanServiceImpl();
        ReflectionTestUtils.setField(service, "planMapper", mapper);
        SfNuclearQualityPlan source = new SfNuclearQualityPlan(); source.setPlanId(1L); source.setRevision("A");
        when(mapper.selectNuclearQualityPlanByIdForUpdate(1L)).thenReturn(source);
        var request = new com.liangyu.system.domain.vo.SfNuclearQualityPlanUpgradeRequest();
        request.setRevision("B"); request.setChangeReason("原因");
        for (int status : new int[] { 0, 1, 2, 4, 5 }) {
            source.setStatus(status);
            assertThrows(ServiceException.class, () -> service.upgradeNuclearQualityPlan(1L, request, "u", "用户", 1L));
        }
        source.setStatus(3); source.setNextPlanId(2L);
        assertThrows(ServiceException.class, () -> service.upgradeNuclearQualityPlan(1L, request, "u", "用户", 1L));
        source.setNextPlanId(null); request.setRevision(" ");
        assertThrows(ServiceException.class, () -> service.upgradeNuclearQualityPlan(1L, request, "u", "用户", 1L));
        request.setRevision("A");
        assertThrows(ServiceException.class, () -> service.upgradeNuclearQualityPlan(1L, request, "u", "用户", 1L));
        request.setRevision("B"); when(mapper.countVersionRevision(any())).thenReturn(1);
        assertThrows(ServiceException.class, () -> service.upgradeNuclearQualityPlan(1L, request, "u", "用户", 1L));
        verify(mapper, never()).insertNuclearQualityPlan(any());
    }

    @Test
    void rejectsMissingBlankAndOversizedUpgradeReasonBeforeInsert()
    {
        SfNuclearQualityPlanMapper mapper = mock(SfNuclearQualityPlanMapper.class);
        SfNuclearQualityPlanServiceImpl service = new SfNuclearQualityPlanServiceImpl();
        ReflectionTestUtils.setField(service, "planMapper", mapper);
        SfNuclearQualityPlan source = new SfNuclearQualityPlan();
        source.setPlanId(1L); source.setRevision("A"); source.setStatus(3);
        when(mapper.selectNuclearQualityPlanByIdForUpdate(1L)).thenReturn(source);
        var request = new com.liangyu.system.domain.vo.SfNuclearQualityPlanUpgradeRequest();
        request.setRevision("B");
        for (String reason : new String[] { null, "", "   ", "原".repeat(2001) })
        {
            request.setChangeReason(reason);
            ServiceException error = assertThrows(ServiceException.class,
                () -> service.upgradeNuclearQualityPlan(1L, request, "u", "用户", 1L));
            assertEquals(reason != null && reason.length() > 2000
                ? "升版原因不能超过2000个字符" : "请填写升版原因", error.getMessage());
        }
        verify(mapper, never()).insertNuclearQualityPlan(any());
        verify(mapper, never()).linkNextVersion(any());
    }

    @Test
    void rejectsDeletionOfVersionedDraft()
    {
        SfNuclearQualityPlanMapper mapper = mock(SfNuclearQualityPlanMapper.class);
        SfNuclearQualityPlanServiceImpl service = new SfNuclearQualityPlanServiceImpl();
        ReflectionTestUtils.setField(service, "planMapper", mapper);
        SfNuclearQualityPlan plan = new SfNuclearQualityPlan();
        plan.setPlanId(2L);
        plan.setVersionRootId(1L);
        plan.setStatus(NuclearQualityPlanStatus.DRAFT.getCode());
        when(mapper.selectNuclearQualityPlanByIdForUpdate(2L)).thenReturn(plan);

        assertEquals("已形成版本关联的质量计划不能删除", assertThrows(ServiceException.class,
                () -> service.deleteNuclearQualityPlanByIds(new Long[] { 2L })).getMessage());
        verify(mapper, never()).deleteNuclearQualityPlanByIds(any(Long[].class));
    }

    @Test
    void deletesCompletedNuclearQualityPlan()
    {
        SfNuclearQualityPlanMapper mapper = mock(SfNuclearQualityPlanMapper.class);
        ISysWorkflowInstanceService workflowService = mock(ISysWorkflowInstanceService.class);
        SfNuclearQualityPlanServiceImpl service = new SfNuclearQualityPlanServiceImpl();
        ReflectionTestUtils.setField(service, "planMapper", mapper);
        ReflectionTestUtils.setField(service, "workflowInstanceService", workflowService);
        SfNuclearQualityPlan plan = new SfNuclearQualityPlan();
        plan.setPlanId(1L);
        plan.setPlanNo("HDQP-001");
        plan.setWorkflowInstanceId(10L);
        plan.setStatus(NuclearQualityPlanStatus.COMPLETED.getCode());
        SysWorkflowInstance instance = workflowInstance(10L, WorkflowInstanceStatus.COMPLETED);
        Long[] ids = { 1L };
        when(mapper.selectNuclearQualityPlanByIdForUpdate(1L)).thenReturn(plan);
        when(workflowService.selectWorkflowInstanceById(10L)).thenReturn(instance);
        when(mapper.deleteNuclearQualityPlanByIds(ids)).thenReturn(1);

        assertEquals(1, service.deleteNuclearQualityPlanByIds(ids));
    }

    @Test
    void deletesFirstNodeDraftNuclearQualityPlanAndWorkflowInstance()
    {
        SfNuclearQualityPlanMapper mapper = mock(SfNuclearQualityPlanMapper.class);
        ISysWorkflowInstanceService workflowService = mock(ISysWorkflowInstanceService.class);
        SfNuclearQualityPlanServiceImpl service = new SfNuclearQualityPlanServiceImpl();
        ReflectionTestUtils.setField(service, "planMapper", mapper);
        ReflectionTestUtils.setField(service, "workflowInstanceService", workflowService);
        SfNuclearQualityPlan plan = new SfNuclearQualityPlan();
        plan.setPlanId(1L);
        plan.setPlanNo("HDQP-001");
        plan.setWorkflowInstanceId(10L);
        plan.setStatus(NuclearQualityPlanStatus.DRAFT.getCode());
        SysWorkflowInstance instance = workflowInstance(10L, WorkflowInstanceStatus.RUNNING);
        instance.setCurrentNodeIndex(0);
        Long[] ids = { 1L };
        when(mapper.selectNuclearQualityPlanByIdForUpdate(1L)).thenReturn(plan);
        when(workflowService.selectWorkflowInstanceById(10L)).thenReturn(instance);
        when(mapper.deleteNuclearQualityPlanByIds(ids)).thenReturn(1);

        assertEquals(1, service.deleteNuclearQualityPlanByIds(ids));

        ArgumentCaptor<Long[]> captor = ArgumentCaptor.forClass(Long[].class);
        verify(workflowService).deleteWorkflowInstanceByIds(captor.capture());
        assertArrayEquals(new Long[] { 10L }, captor.getValue());
    }

    @Test
    void deletesAdministratorTerminatedNuclearQualityPlan()
    {
        SfNuclearQualityPlanMapper mapper = mock(SfNuclearQualityPlanMapper.class);
        ISysWorkflowInstanceService workflowService = mock(ISysWorkflowInstanceService.class);
        SfNuclearQualityPlanServiceImpl service = new SfNuclearQualityPlanServiceImpl();
        ReflectionTestUtils.setField(service, "planMapper", mapper);
        ReflectionTestUtils.setField(service, "workflowInstanceService", workflowService);
        SfNuclearQualityPlan plan = new SfNuclearQualityPlan();
        plan.setPlanId(1L);
        plan.setPlanNo("HDQP-001");
        plan.setWorkflowInstanceId(10L);
        plan.setStatus(NuclearQualityPlanStatus.TERMINATED.getCode());
        Long[] ids = { 1L };
        when(mapper.selectNuclearQualityPlanByIdForUpdate(1L)).thenReturn(plan);
        when(workflowService.selectWorkflowInstanceById(10L))
                .thenReturn(workflowInstance(10L, WorkflowInstanceStatus.TERMINATED));
        when(mapper.deleteNuclearQualityPlanByIds(ids)).thenReturn(1);

        assertEquals(1, service.deleteNuclearQualityPlanByIds(ids));
    }

    @Test
    void rejectsClosedNuclearQualityPlanWithSpecificReason()
    {
        SfNuclearQualityPlanMapper mapper = mock(SfNuclearQualityPlanMapper.class);
        SfNuclearQualityPlanServiceImpl service = new SfNuclearQualityPlanServiceImpl();
        ReflectionTestUtils.setField(service, "planMapper", mapper);
        SfNuclearQualityPlan plan = new SfNuclearQualityPlan();
        plan.setPlanId(1L);
        plan.setPlanNo("HDQP-001");
        plan.setStatus(NuclearQualityPlanStatus.CLOSED.getCode());
        when(mapper.selectNuclearQualityPlanByIdForUpdate(1L)).thenReturn(plan);

        ServiceException error = assertThrows(ServiceException.class,
                () -> service.deleteNuclearQualityPlanByIds(new Long[] { 1L }));

        assertEquals("核电质量计划【HDQP-001】业务状态为“已关闭”，当前流程没有可验证的完结映射，不能删除",
                error.getMessage());
        verify(mapper, never()).deleteNuclearQualityPlanByIds(any(Long[].class));
    }

    @Test
    void deletesApprovedCnncQualityPlanChange()
    {
        SfCnncQualityPlanChangeMapper mapper = mock(SfCnncQualityPlanChangeMapper.class);
        ISysWorkflowInstanceService workflowService = mock(ISysWorkflowInstanceService.class);
        SfCnncQualityPlanChangeServiceImpl service = new SfCnncQualityPlanChangeServiceImpl();
        ReflectionTestUtils.setField(service, "changeMapper", mapper);
        ReflectionTestUtils.setField(service, "workflowInstanceService", workflowService);
        SfCnncQualityPlanChange change = new SfCnncQualityPlanChange();
        change.setChangeId(2L);
        change.setChangeNo("BG-002");
        change.setWorkflowInstanceId(20L);
        change.setStatus(CnncQualityPlanChangeStatus.APPROVED.getCode());
        Long[] ids = { 2L };
        when(mapper.selectCnncQualityPlanChangeByIdForUpdate(2L)).thenReturn(change);
        when(workflowService.selectWorkflowInstanceById(20L))
                .thenReturn(workflowInstance(20L, WorkflowInstanceStatus.COMPLETED));
        when(mapper.deleteCnncQualityPlanChangeByIds(ids)).thenReturn(1);

        assertEquals(1, service.deleteCnncQualityPlanChangeByIds(ids));
    }

    @Test
    void deletesFirstNodeDraftCnncQualityPlanChangeAndWorkflowInstance()
    {
        SfCnncQualityPlanChangeMapper mapper = mock(SfCnncQualityPlanChangeMapper.class);
        ISysWorkflowInstanceService workflowService = mock(ISysWorkflowInstanceService.class);
        SfCnncQualityPlanChangeServiceImpl service = new SfCnncQualityPlanChangeServiceImpl();
        ReflectionTestUtils.setField(service, "changeMapper", mapper);
        ReflectionTestUtils.setField(service, "workflowInstanceService", workflowService);
        SfCnncQualityPlanChange change = new SfCnncQualityPlanChange();
        change.setChangeId(2L);
        change.setChangeNo("BG-002");
        change.setWorkflowInstanceId(20L);
        change.setStatus(CnncQualityPlanChangeStatus.DRAFT.getCode());
        SysWorkflowInstance instance = workflowInstance(20L, WorkflowInstanceStatus.RUNNING);
        instance.setCurrentNodeIndex(0);
        Long[] ids = { 2L };
        when(mapper.selectCnncQualityPlanChangeByIdForUpdate(2L)).thenReturn(change);
        when(workflowService.selectWorkflowInstanceById(20L)).thenReturn(instance);
        when(mapper.deleteCnncQualityPlanChangeByIds(ids)).thenReturn(1);

        assertEquals(1, service.deleteCnncQualityPlanChangeByIds(ids));

        ArgumentCaptor<Long[]> captor = ArgumentCaptor.forClass(Long[].class);
        verify(workflowService).deleteWorkflowInstanceByIds(captor.capture());
        assertArrayEquals(new Long[] { 20L }, captor.getValue());
    }

    @Test
    void rejectsClosedCnncQualityPlanChange()
    {
        SfCnncQualityPlanChangeMapper mapper = mock(SfCnncQualityPlanChangeMapper.class);
        SfCnncQualityPlanChangeServiceImpl service = new SfCnncQualityPlanChangeServiceImpl();
        ReflectionTestUtils.setField(service, "changeMapper", mapper);
        SfCnncQualityPlanChange change = new SfCnncQualityPlanChange();
        change.setChangeId(2L);
        change.setChangeNo("BG-002");
        change.setStatus(CnncQualityPlanChangeStatus.CLOSED.getCode());
        when(mapper.selectCnncQualityPlanChangeByIdForUpdate(2L)).thenReturn(change);

        ServiceException error = assertThrows(ServiceException.class,
                () -> service.deleteCnncQualityPlanChangeByIds(new Long[] { 2L }));

        assertEquals("中核质量计划变更单【BG-002】业务状态为“已关闭”，当前流程没有可验证的完结映射，不能删除",
                error.getMessage());
        verify(mapper, never()).deleteCnncQualityPlanChangeByIds(any(Long[].class));
    }

    @Test
    void rejectsWholeCnncBatchWhenOneWorkflowWasCancelled()
    {
        SfCnncQualityPlanChangeMapper mapper = mock(SfCnncQualityPlanChangeMapper.class);
        ISysWorkflowInstanceService workflowService = mock(ISysWorkflowInstanceService.class);
        SfCnncQualityPlanChangeServiceImpl service = new SfCnncQualityPlanChangeServiceImpl();
        ReflectionTestUtils.setField(service, "changeMapper", mapper);
        ReflectionTestUtils.setField(service, "workflowInstanceService", workflowService);
        SfCnncQualityPlanChange completed = new SfCnncQualityPlanChange();
        completed.setChangeId(2L);
        completed.setChangeNo("BG-002");
        completed.setWorkflowInstanceId(20L);
        completed.setStatus(CnncQualityPlanChangeStatus.APPROVED.getCode());
        SfCnncQualityPlanChange cancelled = new SfCnncQualityPlanChange();
        cancelled.setChangeId(3L);
        cancelled.setChangeNo("BG-003");
        cancelled.setWorkflowInstanceId(30L);
        cancelled.setStatus(CnncQualityPlanChangeStatus.APPROVED.getCode());
        when(mapper.selectCnncQualityPlanChangeByIdForUpdate(2L)).thenReturn(completed);
        when(mapper.selectCnncQualityPlanChangeByIdForUpdate(3L)).thenReturn(cancelled);
        when(workflowService.selectWorkflowInstanceById(20L))
                .thenReturn(workflowInstance(20L, WorkflowInstanceStatus.COMPLETED));
        when(workflowService.selectWorkflowInstanceById(30L))
                .thenReturn(workflowInstance(30L, WorkflowInstanceStatus.CANCELLED));

        ServiceException error = assertThrows(ServiceException.class,
                () -> service.deleteCnncQualityPlanChangeByIds(new Long[] { 2L, 3L }));

        assertEquals("中核质量计划变更单【BG-003】流程已撤回或被系统取消，不能删除", error.getMessage());
        verify(mapper, never()).deleteCnncQualityPlanChangeByIds(any(Long[].class));
    }

    @Test
    void insertsCnncQualityPlanChangeDraftWithUpdateAuditAndReloadsRecord()
    {
        SfCnncQualityPlanChangeMapper mapper = mock(SfCnncQualityPlanChangeMapper.class);
        ISysWorkflowInstanceService workflowService = mock(ISysWorkflowInstanceService.class);
        SfCnncQualityPlanChangeServiceImpl service = new SfCnncQualityPlanChangeServiceImpl();
        ReflectionTestUtils.setField(service, "changeMapper", mapper);
        ReflectionTestUtils.setField(service, "workflowInstanceService", workflowService);
        SfCnncQualityPlanChange draft = new SfCnncQualityPlanChange();
        draft.setQualityPlanName("中核演示计划");
        draft.setQualityPlanNo("HDQP-001");
        draft.setVersion("1");
        SfCnncQualityPlanChange reloaded = new SfCnncQualityPlanChange();
        reloaded.setChangeId(2L);
        reloaded.setChangeNo("HDQP-001-BG-0001");
        SysWorkflowConfigSnapshot snapshot = new SysWorkflowConfigSnapshot();
        snapshot.setConfigSnapshot("{}");
        when(workflowService.ensureEnabledWorkflowSnapshot(any(Integer.class), any())).thenReturn(snapshot);
        when(mapper.insertCnncQualityPlanChange(any(SfCnncQualityPlanChange.class))).thenAnswer(invocation -> {
            SfCnncQualityPlanChange saved = invocation.getArgument(0);
            saved.setChangeId(2L);
            return 1;
        });
        when(mapper.selectCnncQualityPlanChangeById(2L)).thenReturn(reloaded);

        SfCnncQualityPlanChange result = service.insertCnncQualityPlanChange(draft, "admin", 88L);

        ArgumentCaptor<SfCnncQualityPlanChange> captor = ArgumentCaptor.forClass(SfCnncQualityPlanChange.class);
        verify(mapper).insertCnncQualityPlanChange(captor.capture());
        assertEquals("admin", captor.getValue().getCreateBy());
        assertEquals("admin", captor.getValue().getUpdateBy());
        assertEquals(2L, result.getChangeId());
        assertEquals("HDQP-001-BG-0001", result.getChangeNo());
    }

    private static SysWorkflowInstance workflowInstance(Long instanceId, WorkflowInstanceStatus status)
    {
        SysWorkflowInstance instance = new SysWorkflowInstance();
        instance.setInstanceId(instanceId);
        instance.setInstanceStatus(status.getCode());
        return instance;
    }
}
