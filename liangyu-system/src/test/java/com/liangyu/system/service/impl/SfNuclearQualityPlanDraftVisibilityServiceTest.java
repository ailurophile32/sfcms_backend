package com.liangyu.system.service.impl;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.lang.reflect.Proxy;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;
import com.liangyu.common.exception.ServiceException;
import com.liangyu.system.domain.SfNuclearQualityPlan;
import com.liangyu.system.domain.SysWorkflowInstance;
import com.liangyu.system.mapper.SfNuclearQualityPlanMapper;
import com.liangyu.system.service.ISysWorkflowInstanceService;

/**
 * 核电质量计划草稿可见性 Service 回归测试。
 *
 * 功能职责：验证服务端使用可信登录用户名覆盖请求参数，并阻止按 ID 读取他人草稿。
 * 输入：当前登录用户名及 Mapper 返回的草稿或非草稿。
 * 输出：列表查询参数和详情访问结果。
 * 约束：非草稿详情保持现有行为，管理员不享有他人草稿例外。
 */
class SfNuclearQualityPlanDraftVisibilityServiceTest
{
    private SfNuclearQualityPlanServiceImpl service;
    private SfNuclearQualityPlanMapper mapper;
    private AtomicReference<SfNuclearQualityPlan> capturedQuery;
    private Map<Long, SfNuclearQualityPlan> plans;

    @BeforeEach
    void setUp()
    {
        service = new SfNuclearQualityPlanServiceImpl();
        capturedQuery = new AtomicReference<>();
        plans = new java.util.HashMap<>();
        mapper = (SfNuclearQualityPlanMapper) Proxy.newProxyInstance(
                SfNuclearQualityPlanMapper.class.getClassLoader(),
                new Class<?>[] { SfNuclearQualityPlanMapper.class }, (proxy, method, arguments) -> {
                    if ("selectNuclearQualityPlanList".equals(method.getName()))
                    {
                        capturedQuery.set((SfNuclearQualityPlan) arguments[0]);
                        return List.of();
                    }
                    if ("selectNuclearQualityPlanById".equals(method.getName()))
                    {
                        return plans.get(arguments[0]);
                    }
                    if ("selectNuclearQualityPlanByIdForUpdate".equals(method.getName()))
                    {
                        return plans.get(arguments[0]);
                    }
                    if ("updateNuclearQualityPlan".equals(method.getName()))
                    {
                        SfNuclearQualityPlan plan = (SfNuclearQualityPlan) arguments[0];
                        plans.put(plan.getPlanId(), plan);
                        return 1;
                    }
                    if (method.getReturnType().equals(int.class)) return 0;
                    return null;
                });
        ReflectionTestUtils.setField(service, "planMapper", mapper);
        ISysWorkflowInstanceService workflow = (ISysWorkflowInstanceService) Proxy.newProxyInstance(
                ISysWorkflowInstanceService.class.getClassLoader(),
                new Class<?>[] { ISysWorkflowInstanceService.class }, (proxy, method, arguments) -> {
                    if ("withWorkflowReadSnapshot".equals(method.getName()))
                    {
                        return ((java.util.function.Supplier<?>) arguments[1]).get();
                    }
                    if ("withLockedWorkflowInstance".equals(method.getName()))
                    {
                        return ((java.util.function.Supplier<?>) arguments[3]).get();
                    }
                    if ("ensureEnabledWorkflowSnapshot".equals(method.getName()))
                    {
                        throw new ServiceException("未配置流程");
                    }
                    if ("withdrawWorkflowInstance".equals(method.getName()))
                    {
                        SysWorkflowInstance instance = new SysWorkflowInstance();
                        instance.setInstanceId((Long) arguments[0]);
                        instance.setCurrentNodeIndex(0);
                        instance.setInstanceStatus(0);
                        return instance;
                    }
                    if (method.getReturnType().equals(boolean.class)) return false;
                    return null;
                });
        ReflectionTestUtils.setField(service, "workflowInstanceService", workflow);
    }

    @Test
    void listOverridesUntrustedUsernameWithCurrentLogin()
    {
        SfNuclearQualityPlan query = new SfNuclearQualityPlan();
        query.getParams().put("currentUsername", "bob");

        service.selectNuclearQualityPlanList(query, "alice");

        assertEquals("alice", capturedQuery.get().getParams().get("currentUsername"));
    }

    @Test
    void configuredExtraNodesDoNotBecomeFinishedByLegacyStageNumber()
    {
        SfNuclearQualityPlan plan = new SfNuclearQualityPlan();
        plan.setWorkflowInstanceId(22L);
        plan.setStage(7);
        plan.setStatus(com.liangyu.system.enums.NuclearQualityPlanStatus.APPROVING.getCode());
        assertEquals(false, ReflectionTestUtils.invokeMethod(service, "isFinished", plan));
        SysWorkflowInstance running = new SysWorkflowInstance();
        running.setInstanceId(22L);
        running.setCurrentNodeIndex(6);
        running.setInstanceStatus(0);
        ReflectionTestUtils.invokeMethod(service, "applyWorkflow", plan, running);
        assertEquals(com.liangyu.system.enums.NuclearQualityPlanStatus.APPROVING.getCode(), plan.getStatus());
        running.setInstanceStatus(1);
        ReflectionTestUtils.invokeMethod(service, "applyWorkflow", plan, running);
        assertEquals(true, ReflectionTestUtils.invokeMethod(service, "isFinished", plan));
    }

    @Test
    void listUsesStableCurrentUserId()
    {
        SfNuclearQualityPlan query = new SfNuclearQualityPlan();

        service.selectNuclearQualityPlanList(query, 1L);

        assertEquals(1L, capturedQuery.get().getParams().get("currentUserId"));
    }

    @Test
    void detailRejectsAnotherUsersDraftButKeepsOwnerAndNonDraftVisible()
    {
        SfNuclearQualityPlan bobsDraft = plan(1L, 0, "bob");
        plans.put(1L, bobsDraft);
        ServiceException denied = assertThrows(ServiceException.class,
                () -> service.selectNuclearQualityPlanById(1L, 1L, "alice"));
        assertEquals("无权查看该核电质量计划草稿", denied.getMessage());

        SfNuclearQualityPlan alicesDraft = plan(2L, 0, "alice");
        plans.put(2L, alicesDraft);
        assertSame(alicesDraft, service.selectNuclearQualityPlanById(2L, 1L, "alice"));

        SfNuclearQualityPlan submitted = plan(3L, 1, "bob");
        plans.put(3L, submitted);
        assertSame(submitted, service.selectNuclearQualityPlanById(3L, 1L, "alice"));
    }

    @Test
    void childResourceGuardKeepsDraftOwnershipWithoutLoadingWorkflowDetails()
    {
        plans.put(1L, plan(1L, 0, "bob"));
        plans.put(2L, plan(2L, 0, "alice"));
        plans.put(3L, plan(3L, 1, "bob"));
        ServiceException denied = assertThrows(ServiceException.class,
                () -> service.checkNuclearQualityPlanReadAccess(1L, 1L, "alice"));
        assertEquals("无权查看该核电质量计划草稿", denied.getMessage());
        service.checkNuclearQualityPlanReadAccess(2L, 1L, "alice");
        service.checkNuclearQualityPlanReadAccess(3L, 1L, "alice");
        assertThrows(ServiceException.class,
                () -> service.checkNuclearQualityPlanReadAccess(999L, 1L, "alice"));
    }

    @Test
    void copyRejectsAnotherUsersDraft()
    {
        plans.put(1L, plan(1L, 0, "bob"));

        ServiceException denied = assertThrows(ServiceException.class,
                () -> service.copyNuclearQualityPlan(1L, "alice", 1L));

        assertEquals("无权查看该核电质量计划草稿", denied.getMessage());
    }

    @Test
    void submitPreviewRejectsAnotherUsersDraft()
    {
        plans.put(1L, plan(1L, 0, "bob"));

        ServiceException denied = assertThrows(ServiceException.class,
                () -> service.previewNuclearQualityPlanSubmit(1L, 1L, true, "alice"));

        assertEquals("无权查看该核电质量计划草稿", denied.getMessage());
    }

    @Test
    void workflowActionCanReturnResultAfterTransitionBackToDraft()
    {
        SfNuclearQualityPlan running = plan(1L, 1, "bob");
        running.setWorkflowInstanceId(9L);
        running.setStage(2);
        plans.put(1L, running);

        SfNuclearQualityPlan result = service.withdrawNuclearQualityPlan(1L, null, "alice", 1L);

        assertEquals(0, result.getStatus());
        assertEquals("bob", result.getCreateBy());
    }

    private SfNuclearQualityPlan plan(Long planId, Integer status, String createBy)
    {
        SfNuclearQualityPlan plan = new SfNuclearQualityPlan();
        plan.setPlanId(planId);
        plan.setTemplateType(0);
        plan.setStatus(status);
        plan.setStage(1);
        plan.setCreateBy(createBy);
        plan.setCreateUserId("alice".equals(createBy) ? 1L : 2L);
        return plan;
    }
}
