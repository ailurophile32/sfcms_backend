package com.liangyu.system.service.impl;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;
import com.liangyu.common.exception.ServiceException;
import com.liangyu.system.domain.SfInternalWitnessPlan;
import com.liangyu.system.domain.SfNuclearQualityPlan;
import com.liangyu.system.mapper.SfInternalWitnessPlanMapper;
import com.liangyu.system.mapper.SfNuclearQualityPlanMapper;
import com.liangyu.system.mapper.SfWitnessPointTemplateMapper;
import com.liangyu.system.service.ISysWorkflowInstanceService;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

/** 真实下达入口必须先锁来源和检查缺失前序，再创建批次或推进流程。 */
class SfInternalWitnessSequenceIssueTest
{
    @Test void skippedSourcePointFailsBeforeAnyBatchOrWorkflowWrite()
    {
        var service=new SfInternalWitnessPlanServiceImpl();
        var mapper=mock(SfInternalWitnessPlanMapper.class);var nuclear=mock(SfNuclearQualityPlanMapper.class);
        var workflow=mock(ISysWorkflowInstanceService.class);
        ReflectionTestUtils.setField(service,"internalWitnessPlanMapper",mapper);
        ReflectionTestUtils.setField(service,"nuclearQualityPlanMapper",nuclear);
        ReflectionTestUtils.setField(service,"witnessPointTemplateMapper",mock(SfWitnessPointTemplateMapper.class));
        ReflectionTestUtils.setField(service,"workflowInstanceService",workflow);
        var plan=new SfInternalWitnessPlan();plan.setPlanId(2L);plan.setSourceType(0);plan.setSourcePlanId(5L);
        plan.setSourceRowKey("5:qualityRows:2:B:unmatched:W");plan.setPlanStatus(0);plan.setJobNo("JOB");
        when(mapper.selectInternalWitnessPlanById(2L)).thenReturn(plan);
        when(mapper.selectInternalWitnessPlanByIdForUpdate(2L)).thenReturn(plan);
        var snapshot=new SfInternalWitnessPlan();snapshot.setSourcePlanId(5L);snapshot.setProductType("product");
        when(mapper.selectNuclearPlanSnapshot(5L)).thenReturn(snapshot);
        when(nuclear.selectNuclearQualityPlanByIdForUpdate(5L)).thenReturn(new SfNuclearQualityPlan());
        when(mapper.selectNuclearPlanFormJson(5L)).thenReturn("{\"qualityRows\":[{\"no\":\"1\",\"pointB\":\"W\"},{\"no\":\"2\",\"pointB\":\"W\"}]}");
        when(mapper.selectNuclearSequencePlans(5L,"JOB")).thenReturn(List.of(plan));
        assertTrue(assertThrows(ServiceException.class,()->service.issueInternalWitnessPlanByIds(new Long[]{2L},null,"tester",1L,true)).getMessage().contains("尚未创建"));
        var order=inOrder(nuclear,mapper);order.verify(nuclear).selectNuclearQualityPlanByIdForUpdate(5L);
        order.verify(mapper).selectInternalWitnessPlanByIdForUpdate(2L);
        verify(mapper,never()).assignBatch(anyLong(),anyString());verifyNoInteractions(workflow);
        assertNull(plan.getSerialNo());
    }

    @Test void sourceLockWaitsForCommitAndRechecksCurrentPredecessorState() throws Exception
    {
        String url="jdbc:h2:mem:sequence-lock-"+java.util.UUID.randomUUID()+";MODE=PostgreSQL;DB_CLOSE_DELAY=-1;LOCK_TIMEOUT=5000";
        try (var first=java.sql.DriverManager.getConnection(url);var second=java.sql.DriverManager.getConnection(url))
        {
            first.createStatement().execute("create table source_plan(id bigint primary key)");
            first.createStatement().execute("insert into source_plan values(5)");
            first.createStatement().execute("create table predecessor(status int)");
            first.createStatement().execute("insert into predecessor values(0)");
            first.setAutoCommit(false);second.setAutoCommit(false);
            first.createStatement().executeQuery("select id from source_plan where id=5 for update").close();
            first.createStatement().executeUpdate("update predecessor set status=2");
            var service=new SfInternalWitnessPlanServiceImpl();
            var mapper=mock(SfInternalWitnessPlanMapper.class);var nuclear=mock(SfNuclearQualityPlanMapper.class);
            ReflectionTestUtils.setField(service,"internalWitnessPlanMapper",mapper);
            ReflectionTestUtils.setField(service,"nuclearQualityPlanMapper",nuclear);
            ReflectionTestUtils.setField(service,"witnessPointTemplateMapper",mock(SfWitnessPointTemplateMapper.class));
            var selected=new SfInternalWitnessPlan();selected.setPlanId(2L);selected.setSourceType(0);selected.setSourcePlanId(5L);
            selected.setSourceRowKey("5:qualityRows:2:B:unmatched:W");selected.setPlanStatus(0);selected.setJobNo("JOB");
            when(mapper.selectInternalWitnessPlanById(2L)).thenReturn(selected);
            var snapshot=new SfInternalWitnessPlan();snapshot.setSourcePlanId(5L);
            when(mapper.selectNuclearPlanSnapshot(5L)).thenReturn(snapshot);
            when(mapper.selectNuclearPlanFormJson(5L)).thenReturn("{\"qualityRows\":[{\"no\":\"1\",\"pointB\":\"W\"},{\"no\":\"2\",\"pointB\":\"W\"}]}");
            var attempted=new java.util.concurrent.CountDownLatch(1);
            when(nuclear.selectNuclearQualityPlanByIdForUpdate(5L)).thenAnswer(call -> {
                attempted.countDown();
                try(var statement=second.createStatement();var result=statement.executeQuery("select id from source_plan where id=5 for update"))
                { assertTrue(result.next()); }
                return new SfNuclearQualityPlan();
            });
            when(mapper.selectNuclearSequencePlans(5L,"JOB")).thenAnswer(call -> {
                var prior=new SfInternalWitnessPlan();prior.setPlanId(1L);prior.setSourceRowKey("5:qualityRows:1:B:unmatched:W");
                try(var statement=second.createStatement();var result=statement.executeQuery("select status from predecessor"))
                { result.next();prior.setPlanStatus(result.getInt(1)); }
                return List.of(prior,selected);
            });
            var executor=java.util.concurrent.Executors.newSingleThreadExecutor();
            try
            {
                var future=executor.submit(() -> {
                    ReflectionTestUtils.invokeMethod(service,"lockNuclearSources",List.of(2L));
                    return ReflectionTestUtils.invokeMethod(service,"requireNuclearIssueOrder",List.of(selected));
                });
                assertTrue(attempted.await(3,java.util.concurrent.TimeUnit.SECONDS));
                assertThrows(java.util.concurrent.TimeoutException.class,()->future.get(100,java.util.concurrent.TimeUnit.MILLISECONDS));
                first.commit();
                assertNotNull(future.get(5,java.util.concurrent.TimeUnit.SECONDS));
                assertNull(selected.getSerialNo());
            }
            finally { first.rollback();second.rollback();executor.shutdownNow(); }
        }
    }
}
