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
    @Test void templateAddedAfterCreationUsesOriginalVersionAndStillRequiresEveryExpandedPredecessor()
    {
        var service = new SfInternalWitnessPlanServiceImpl(); var mapper = mock(SfInternalWitnessPlanMapper.class);
        var templates = mock(SfWitnessPointTemplateMapper.class);
        ReflectionTestUtils.setField(service,"internalWitnessPlanMapper",mapper);
        ReflectionTestUtils.setField(service,"witnessPointTemplateMapper",templates);
        var snapshot = new SfInternalWitnessPlan(); snapshot.setSourcePlanId(5L); snapshot.setProductType("产品"); snapshot.setComponentName("来源部件");
        when(mapper.selectNuclearPlanSnapshot(5L)).thenReturn(snapshot);
        when(mapper.selectNuclearPlanFormJson(5L)).thenReturn("""
                {"qualityRows":[{"id":"imported-2","no":"2","procedure":"后序","pointB":"W"},
                                {"id":"imported-1","no":"1","procedure":"前序","pointB":"W"}]}
                """);
        var first = new SfInternalWitnessPlan(); first.setPlanId(1L); first.setSourcePlanId(5L); first.setSourceType(0);
        first.setSerialNo("1"); first.setPlanStatus(2); first.setJobNo("JOB");
        first.setSourceRowKey("5:qualityRows:old-1:B:unmatched:W");
        var selected = new SfInternalWitnessPlan(); selected.setPlanId(2L); selected.setSourcePlanId(5L); selected.setSourceType(0);
        selected.setSerialNo("2"); selected.setPlanStatus(0); selected.setJobNo("JOB");
        selected.setSourceRowKey("5:qualityRows:old-2:B:unmatched:W");
        var later = new SfInternalWitnessPlan(); later.setPlanId(5L); later.setSourcePlanId(5L); later.setSerialNo("5");
        when(mapper.selectNuclearSequencePlans(5L,"JOB")).thenReturn(List.of(first,selected,later));
        var template = new com.liangyu.system.domain.SfWitnessPointTemplate(); template.setTemplateId(9L);
        template.setPlanProcessName("工序"); template.setWitnessPointName("前序"); template.setWorkAreaName("工区");
        when(templates.selectNuclearTemplatesByProductTypeAndProcess("产品","来源部件","前序")).thenReturn(List.of(template));
        assertEquals(java.util.Map.of(2L,"2"),ReflectionTestUtils.invokeMethod(service,"requireNuclearIssueOrder",List.of(selected)));
        assertEquals("5:qualityRows:old-1:B:unmatched:W",first.getSourceRowKey());
        var second = new com.liangyu.system.domain.SfWitnessPointTemplate(); second.setTemplateId(10L);
        second.setPlanProcessName("工序"); second.setWitnessPointName("前序"); second.setWorkAreaName("工区");
        when(templates.selectNuclearTemplatesByProductTypeAndProcess("产品","来源部件","前序")).thenReturn(List.of(template,second));
        assertTrue(assertThrows(ServiceException.class, () -> ReflectionTestUtils.invokeMethod(service,
                "requireNuclearIssueOrder",List.of(selected))).getMessage().contains("多个模板候选"));
        first.setTemplateId(9L);
        assertTrue(assertThrows(ServiceException.class, () -> ReflectionTestUtils.invokeMethod(service,
                "requireNuclearIssueOrder",List.of(selected))).getMessage().contains("尚未创建"));
        verify(mapper,never()).selectNuclearPlanFormJson(6L);
        verify(mapper,never()).updateInternalWitnessPlan(any());
    }

    @Test void batchFailureRollsBackEarlierWorkflowStatusAndBatchAndContinuousPrefixSucceeds()
    {
        var source = new org.springframework.jdbc.datasource.DriverManagerDataSource(
                "jdbc:h2:mem:serial-batch-" + java.util.UUID.randomUUID() + ";DB_CLOSE_DELAY=-1", "sa", "");
        var jdbc = new org.springframework.jdbc.core.JdbcTemplate(source);
        jdbc.execute("create table plans(id bigint primary key, no varchar(100), status int, batch varchar(100))");
        jdbc.execute("insert into plans values(1,'1',0,null),(2,'2',0,null)");
        jdbc.execute("create table flows(id bigint)");
        var service = new SfInternalWitnessPlanServiceImpl();
        var mapper = mock(SfInternalWitnessPlanMapper.class); var nuclear = mock(SfNuclearQualityPlanMapper.class);
        var workflow = mock(ISysWorkflowInstanceService.class);
        var notification = mock(com.liangyu.system.service.ISysNotificationService.class);
        ReflectionTestUtils.setField(service,"internalWitnessPlanMapper",mapper);
        ReflectionTestUtils.setField(service,"nuclearQualityPlanMapper",nuclear);
        ReflectionTestUtils.setField(service,"witnessPointTemplateMapper",mock(SfWitnessPointTemplateMapper.class));
        ReflectionTestUtils.setField(service,"workflowInstanceService",workflow);
        ReflectionTestUtils.setField(service,"notificationService",notification);
        when(mapper.selectInternalWitnessPlanById(anyLong())).thenAnswer(call -> load(jdbc,call.getArgument(0)));
        when(mapper.selectInternalWitnessPlanByIdForUpdate(anyLong())).thenAnswer(call -> load(jdbc,call.getArgument(0)));
        when(mapper.selectNuclearSequencePlans(5L,"JOB")).thenAnswer(call -> List.of(load(jdbc,1L),load(jdbc,2L)));
        var snapshot = new SfInternalWitnessPlan(); snapshot.setSourcePlanId(5L);
        when(mapper.selectNuclearPlanSnapshot(5L)).thenReturn(snapshot);
        when(mapper.selectNuclearPlanFormJson(5L)).thenReturn("{\"qualityRows\":[{\"id\":\"new-2\",\"no\":\"2\",\"pointB\":\"W\"},{\"id\":\"new-1\",\"no\":\"1\",\"pointB\":\"W\"}]}");
        when(workflow.withLockedWorkflowInstance(any(),any(),any(),any()))
                .thenAnswer(call -> ((java.util.function.Supplier<?>)call.getArgument(3)).get());
        when(mapper.assignBatch(anyLong(),anyString())).thenAnswer(call -> jdbc.update(
                "update plans set batch=? where id=?",call.getArgument(1,String.class),call.getArgument(0,Long.class)));
        when(mapper.updateWorkflowState(any())).thenAnswer(call -> {
            SfInternalWitnessPlan state = call.getArgument(0);
            return jdbc.update("update plans set status=? where id=?",state.getPlanStatus(),state.getPlanId());
        });
        when(workflow.startWorkflowInstance(eq(5),anyLong(),eq("JOB"),eq("tester"))).thenAnswer(call -> {
            long id = call.getArgument(1,Long.class) * 10;
            jdbc.update("insert into flows values(?)",id);
            return instance(id,0);
        });
        when(workflow.advanceWorkflowInstance(10L,0,"submit",1L,"tester",null,"tester")).thenReturn(instance(10L,1));
        when(workflow.advanceWorkflowInstance(20L,0,"submit",1L,"tester",null,"tester"))
                .thenThrow(new ServiceException("第二条办理失败"));
        var factory = new org.springframework.aop.framework.ProxyFactory(service);
        factory.addAdvice(new org.springframework.transaction.interceptor.TransactionInterceptor(
                new org.springframework.jdbc.datasource.DataSourceTransactionManager(source),
                new org.springframework.transaction.annotation.AnnotationTransactionAttributeSource()));
        var proxy = (com.liangyu.system.service.ISfInternalWitnessPlanService)factory.getProxy();
        assertTrue(assertThrows(ServiceException.class, () -> proxy.issueInternalWitnessPlanByIds(
                new Long[]{2L,1L},null,"tester",1L,true)).getMessage().contains("第二条办理失败"));
        verify(mapper,times(1)).updateWorkflowState(any()); // 已发生第一条真实写入，而非在预检阶段失败。
        assertEquals(0,jdbc.queryForObject("select count(*) from plans where status<>0 or batch is not null",Integer.class));
        assertEquals(0,jdbc.queryForObject("select count(*) from flows",Integer.class));
        verifyNoInteractions(notification);
        doReturn(instance(20L,1)).when(workflow).advanceWorkflowInstance(20L,0,"submit",1L,"tester",null,"tester");
        assertEquals(2,proxy.issueInternalWitnessPlanByIds(new Long[]{2L,1L},null,"tester",1L,true));
        assertEquals(2,jdbc.queryForObject("select count(*) from plans where status=3 and batch is not null",Integer.class));
        assertEquals(1,jdbc.queryForObject("select count(distinct batch) from plans",Integer.class));
        assertEquals(2,jdbc.queryForObject("select count(*) from flows",Integer.class));
        verify(notification).syncInternalWitnessPlans(List.of(1L,2L));
    }

    private SfInternalWitnessPlan load(org.springframework.jdbc.core.JdbcTemplate jdbc, Long id)
    {
        return jdbc.queryForObject("select * from plans where id=?", (row,index) -> {
            var plan = new SfInternalWitnessPlan(); plan.setPlanId(id); plan.setJobNo("JOB");
            plan.setSourcePlanId(5L); plan.setSourceType(0); plan.setSerialNo(row.getString("no"));
            plan.setPlanStatus(row.getInt("status")); plan.setBatchId(row.getString("batch"));
            plan.setSourceRowKey("5:qualityRows:old-"+id+":B:unmatched:W");
            return plan;
        },id);
    }

    private com.liangyu.system.domain.SysWorkflowInstance instance(long id, int status)
    {
        var instance = new com.liangyu.system.domain.SysWorkflowInstance(); instance.setInstanceId(id);
        instance.setCurrentNodeIndex(0); instance.setInstanceStatus(status);
        return instance;
    }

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
                prior.setSourcePlanId(5L);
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
