package com.liangyu.system.service.impl;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.ArrayList;
import java.util.Calendar;
import java.util.Date;
import java.util.List;
import java.util.Map;
import jakarta.validation.Validation;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.transaction.annotation.Transactional;
import com.liangyu.common.core.domain.entity.SysUser;
import com.liangyu.common.exception.ServiceException;
import com.liangyu.system.domain.SfDictData;
import com.liangyu.system.domain.SfInternalWitnessPlan;
import com.liangyu.system.domain.SfNuclearQualityPlan;
import com.liangyu.system.domain.SfSupervisionAgreement;
import com.liangyu.system.domain.SfWitnessPointTemplate;
import com.liangyu.system.domain.SfWorkAreaStaff;
import com.liangyu.system.domain.SfWorkAreaStaffUser;
import com.liangyu.system.domain.SysWorkflowInstance;
import com.liangyu.system.domain.SysWorkflowConfigSnapshot;
import com.liangyu.system.domain.SysWorkflowTask;
import com.liangyu.system.domain.dto.SfInternalWitnessAgreementCreateRequest;
import com.liangyu.system.domain.dto.SfInternalWitnessPlanIssueRequest;
import com.liangyu.system.enums.SfAgreementMatchedPlanSourceType;
import com.liangyu.system.enums.SfInternalWitnessMatchStatus;
import com.liangyu.system.enums.SfInternalWitnessPointType;
import com.liangyu.system.enums.SfInternalWitnessPlanSourceType;
import com.liangyu.system.enums.SfInternalWitnessPlanStatus;
import com.liangyu.system.enums.WorkflowInstanceStatus;
import com.liangyu.system.mapper.SfInternalWitnessPlanMapper;
import com.liangyu.system.mapper.SfNuclearQualityPlanMapper;
import com.liangyu.system.mapper.SfRcaReportMapper;
import com.liangyu.system.mapper.SfSupervisionAgreementMapper;
import com.liangyu.system.mapper.SfWitnessNoticeMapper;
import com.liangyu.system.mapper.SfWitnessPointTemplateMapper;
import com.liangyu.system.mapper.SfWorkContactMapper;
import com.liangyu.system.mapper.SfWorkAreaStaffMapper;
import com.liangyu.system.mapper.SysUserMapper;
import com.liangyu.system.mapper.SysWorkflowTaskMapper;
import com.liangyu.system.service.ISfDictDataService;
import com.liangyu.system.service.ISysNotificationService;
import com.liangyu.system.service.ISysWorkflowInstanceService;

/**
 * 从监造协议加载厂内见证候选点的双计划来源回归测试。
 *
 * 功能职责：验证生产调度与部套件明细按业务字段归一化匹配、日期计算、来源追溯及创建前重校验。
 * 输入：一条有效监造协议、见证点模板、两类计划明细和三类字典。
 * 输出：逐计划明细候选、稳定来源键及失效候选错误。
 * 约束：不连接数据库，仅验证 Service 层的查询与匹配编排。
 */
@org.junit.jupiter.api.extension.ExtendWith(com.liangyu.system.utils.IntegrityTestSupport.class)
class SfInternalWitnessAgreementPointOptionsTest
{
    private static final int TEMPLATE_COUNT = 50;

    private SfInternalWitnessPlanServiceImpl service;

    private SfSupervisionAgreementMapper agreementMapper;

    private SfWitnessPointTemplateMapper templateMapper;

    private SfInternalWitnessPlanMapper internalWitnessPlanMapper;

    private ISfDictDataService dictDataService;

    private ISysNotificationService notificationService;

    private ISysWorkflowInstanceService workflowInstanceService;

    private SfWorkAreaStaffMapper workAreaStaffMapper;

    private SysWorkflowTaskMapper workflowTaskMapper;

    private SfWitnessNoticeMapper witnessNoticeMapper;

    private SfWorkContactMapper workContactMapper;

    private SfRcaReportMapper rcaReportMapper;

    private SysUserMapper userMapper;

    @BeforeEach
    void setUp()
    {
        agreementMapper = mock(SfSupervisionAgreementMapper.class);
        templateMapper = mock(SfWitnessPointTemplateMapper.class);
        internalWitnessPlanMapper = mock(SfInternalWitnessPlanMapper.class);
        dictDataService = mock(ISfDictDataService.class);
        notificationService = mock(ISysNotificationService.class);
        workflowInstanceService = mock(ISysWorkflowInstanceService.class);
        // 请求内上下文由真实服务管理；本业务测试的替身只透明执行原业务回调。
        when(workflowInstanceService.withWorkflowReadSnapshot(any(), any()))
                .thenAnswer(call -> ((java.util.function.Supplier<?>) call.getArgument(1)).get());
        when(workflowInstanceService.withInternalWitnessPlanWriteBatch(any(), any(), any()))
                .thenAnswer(call -> ((java.util.function.Supplier<?>) call.getArgument(2)).get());
        when(workflowInstanceService.withLockedWorkflowInstance(any(), any(), any(), any()))
                .thenAnswer(call -> ((java.util.function.Supplier<?>) call.getArgument(3)).get());
        workAreaStaffMapper = mock(SfWorkAreaStaffMapper.class);
        workflowTaskMapper = mock(SysWorkflowTaskMapper.class);
        when(workflowTaskMapper.countPendingWorkflowTasks(any(), any(), any(), any())).thenAnswer(call -> {
            Long id = call.getArgument(0); Integer round = call.getArgument(1);
            return (int) workflowInstanceService.selectWorkflowTaskHistory(id).stream()
                    .filter(task -> java.util.Objects.equals(task.getNodeRound(), round)
                        && java.util.Objects.equals(task.getRecordType(), call.getArgument(2))
                        && java.util.Objects.equals(task.getTaskStatus(), call.getArgument(3))).count();
        });
        witnessNoticeMapper = mock(SfWitnessNoticeMapper.class);
        workContactMapper = mock(SfWorkContactMapper.class);
        rcaReportMapper = mock(SfRcaReportMapper.class);
        // 合并读取沿用既有各项夹具，业务字段、权限和排序断言继续保留。
        when(internalWitnessPlanMapper.selectDetailReadContext(anyLong(), anyString(), anyString(), anyString()))
                .thenAnswer(call -> {
                    Long id = call.getArgument(0);
                    var context = new com.alibaba.fastjson2.JSONObject();
                    context.put("notices", witnessNoticeMapper.selectLinkedNoticesByInternalPlanId(id));
                    context.put("contacts", workContactMapper.selectLinkedWorkContactsByInternalPlanId(id));
                    context.put("rcas", rcaReportMapper.selectLinkedRcasByInternalPlanId(id));
                    context.put("workAreas", dictDataService.selectDictDataByDictType("work_area"));
                    context.put("planProcesses", dictDataService.selectDictDataByDictType("plan_process"));
                    context.put("witnessPoints", dictDataService.selectDictDataByDictType("witness_point"));
                    return context.toJSONString();
                });
        userMapper = mock(SysUserMapper.class);
        service = new SfInternalWitnessPlanServiceImpl();
        ReflectionTestUtils.setField(service, "supervisionAgreementMapper", agreementMapper);
        ReflectionTestUtils.setField(service, "witnessPointTemplateMapper", templateMapper);
        ReflectionTestUtils.setField(service, "internalWitnessPlanMapper", internalWitnessPlanMapper);
        ReflectionTestUtils.setField(service, "dictDataService", dictDataService);
        ReflectionTestUtils.setField(service, "sysUserMapper", userMapper);
        ReflectionTestUtils.setField(service, "notificationService", notificationService);
        ReflectionTestUtils.setField(service, "workflowInstanceService", workflowInstanceService);
        ReflectionTestUtils.setField(service, "workAreaStaffMapper", workAreaStaffMapper);
        ReflectionTestUtils.setField(service, "workflowTaskMapper", workflowTaskMapper);
        ReflectionTestUtils.setField(service, "witnessNoticeMapper", witnessNoticeMapper);
        ReflectionTestUtils.setField(service, "workContactMapper", workContactMapper);
        ReflectionTestUtils.setField(service, "rcaReportMapper", rcaReportMapper);

        when(agreementMapper.selectAgreementCandidateSourceById(1L)).thenReturn(agreement(" 30万水冷 "));
        when(templateMapper.selectActiveTemplateProductTypes()).thenReturn(List.of("30万水冷"));
        when(dictDataService.selectDictDataByDictType("plan_process")).thenReturn(List.of(dict("P01", "下线")));
        when(dictDataService.selectDictDataByDictType("witness_point")).thenReturn(List.of(dict("W01", "下线见证")));
        when(dictDataService.selectDictDataByDictType("work_area")).thenReturn(List.of(dict("1", "定子")));
        SysUser owner = new SysUser();
        owner.setUserId(7L);
        owner.setNickName("张三");
        when(userMapper.selectWorkflowAssignees(List.of(7L))).thenReturn(List.of(owner));
    }

    /** 选点预校验与创建加锁路径都只接受已完成的最新版，历史引用不受影响。 */
    @Test
    void nuclearSourceRequiresCompletedLatestPlanInBothReadAndLockedPaths()
    {
        var nuclearMapper = mock(SfNuclearQualityPlanMapper.class);
        ReflectionTestUtils.setField(service, "nuclearQualityPlanMapper", nuclearMapper);
        var source = new SfNuclearQualityPlan();
        source.setPlanId(7L);
        when(nuclearMapper.selectNuclearQualityPlanById(7L)).thenReturn(source);
        when(nuclearMapper.selectNuclearQualityPlanByIdForUpdate(7L)).thenReturn(source);
        for (boolean lock : List.of(false, true))
        {
            for (int status : List.of(0, 1, 2, 3, 4, 5))
            {
                source.setStatus(status);
                if (status == 3)
                {
                    assertDoesNotThrow(() -> {
                        ReflectionTestUtils.invokeMethod(service, "requireAvailableNuclearSource", 7L, lock);
                    });
                }
                else
                {
                    assertThrows(ServiceException.class, () ->
                            ReflectionTestUtils.invokeMethod(service, "requireAvailableNuclearSource", 7L, lock));
                }
            }
            source.setStatus(3);
            source.setNextPlanId(8L);
            assertThrows(ServiceException.class, () ->
                    ReflectionTestUtils.invokeMethod(service, "requireAvailableNuclearSource", 7L, lock));
            source.setNextPlanId(null);
        }
    }

    @Test
    void loadsEachDictTypeOnceRegardlessOfCandidateCount()
    {
        List<SfWitnessPointTemplate> templates = new ArrayList<>();
        List<SfInternalWitnessPlan> sourceRows = new ArrayList<>();
        for (long i = 1; i <= TEMPLATE_COUNT; i++)
        {
            templates.add(template(i, "定子" + i, "P01", null, null, null, 3));
            sourceRows.add(source(SfAgreementMatchedPlanSourceType.DISPATCH_PLAN, 10L, 1000L + i,
                    "30万水冷", "定子" + i, "P01", "1", date(2026, Calendar.JANUARY, 10)));
        }
        when(templateMapper.selectTemplatesByProductType("30万水冷")).thenReturn(templates);
        when(internalWitnessPlanMapper.selectAgreementRelatedPlanRows("J-001")).thenReturn(sourceRows);

        List<SfInternalWitnessPlan> points = service.selectAgreementPointOptions(1L);

        assertEquals(TEMPLATE_COUNT, points.size());
        verify(dictDataService, times(1)).selectDictDataByDictType("plan_process");
        verify(dictDataService, times(1)).selectDictDataByDictType("witness_point");
        verify(dictDataService, times(1)).selectDictDataByDictType("work_area");
        verify(templateMapper, never()).countActiveTemplatesByProductType(anyString());
        verify(agreementMapper, never()).selectSupervisionAgreementById(anyLong());

        SfInternalWitnessPlan first = points.get(0);
        assertEquals("下线", first.getPlanProcessName());
        assertEquals("下线见证", first.getWitnessPointName());
        assertEquals("定子", first.getWorkAreaName());
        assertEquals("agreement:1:dispatch:10:1001:template:1", first.getSourceRowKey());
        assertEquals("生产调度计划", first.getMatchedPlanSourceLabel());
        assertEquals(1001L, first.getSourceDetailId());
        assertEquals(SfInternalWitnessPlanSourceType.SUPERVISION_AGREEMENT.getCode(), first.getSourceType());
        assertEquals(1L, first.getSourcePlanId());
        assertEquals(date(2026, Calendar.JANUARY, 10), first.getPlanFinishDate());
        assertEquals(date(2026, Calendar.JANUARY, 13), first.getPlannedWitnessDate());
    }

    @Test
    void agreementCandidateUsesOnlyTheFirstOwnerAsPlanSnapshot()
    {
        SfSupervisionAgreement sourceAgreement = agreement("30万水冷");
        sourceAgreement.setOwnerNames("7/8/9");
        when(agreementMapper.selectAgreementCandidateSourceById(1L)).thenReturn(sourceAgreement);
        when(templateMapper.selectTemplatesByProductType("30万水冷"))
                .thenReturn(List.of(template(1L, "定子", "P01", "工序", "见证点", "工区", 0)));
        when(internalWitnessPlanMapper.selectAgreementRelatedPlanRows("J-001")).thenReturn(List.of(
                source(SfAgreementMatchedPlanSourceType.DISPATCH_PLAN, 10L, 101L,
                        "30万水冷", "定子", "P01", "1", date(2026, Calendar.JANUARY, 10))));

        SfInternalWitnessPlan point = service.selectAgreementPointOptions(1L).get(0);

        assertEquals("7", point.getOwnerName());
        assertEquals(7L, point.getOwnerUserId());
        assertEquals("张三", point.getOwnerDisplayName());
    }

    @Test
    void nuclearAndJobNumberSourcesUseTheCurrentFirstAgreementOwner()
    {
        SfSupervisionAgreement targetAgreement = agreement("30万水冷");
        targetAgreement.setOwnerNames("8/7/9");
        SfInternalWitnessPlan nuclear = ReflectionTestUtils.invokeMethod(
                service, "copyNuclearCandidate", new SfInternalWitnessPlan(), targetAgreement);

        assertEquals("8", nuclear.getOwnerName());
        assertEquals(8L, nuclear.getOwnerUserId());

        SfInternalWitnessPlan preloaded = new SfInternalWitnessPlan();
        preloaded.setOwnerName("8/7/9");
        ReflectionTestUtils.invokeMethod(service, "fillAgreementOwnerName", preloaded,
                new java.util.LinkedHashMap<String, String>());
        assertEquals("8", preloaded.getOwnerName());
        assertEquals(8L, preloaded.getOwnerUserId());

        SfInternalWitnessPlan supplemented = new SfInternalWitnessPlan();
        supplemented.setJobNo("J-LOOKUP");
        when(internalWitnessPlanMapper.selectAgreementOwnerNameByJobNo("J-LOOKUP")).thenReturn("7/8/9");
        ReflectionTestUtils.invokeMethod(service, "fillAgreementOwnerName", supplemented,
                new java.util.LinkedHashMap<String, String>());
        assertEquals("7", supplemented.getOwnerName());
        assertEquals(7L, supplemented.getOwnerUserId());
    }

    @Test
    void singleAgreementOwnerRemainsThePlanOwner()
    {
        SfInternalWitnessPlan plan = new SfInternalWitnessPlan();

        ReflectionTestUtils.invokeMethod(service, "applyAgreementPrimaryOwner", plan, "7");

        assertEquals("7", plan.getOwnerName());
        assertEquals(7L, plan.getOwnerUserId());
    }

    @Test
    void dispatchCandidatePreviewsUseOnlyTheFirstAgreementOwner()
    {
        SfInternalWitnessPlan job = new SfInternalWitnessPlan();
        job.setOwnerName("7/8/9");
        SfInternalWitnessPlan point = new SfInternalWitnessPlan();
        point.setOwnerName("7/8/9");
        when(internalWitnessPlanMapper.selectDispatchJobOptions(anyString(), any(), any()))
                .thenReturn(List.of(job));
        when(internalWitnessPlanMapper.selectDispatchPointOptions("J-001")).thenReturn(List.of(point));

        SfInternalWitnessPlan jobOption = service.selectDispatchJobOptions("", 1, 20).get(0);
        SfInternalWitnessPlan pointOption = service.selectDispatchPointOptions("J-001").get(0);

        assertEquals("7", jobOption.getOwnerName());
        assertEquals(7L, jobOption.getOwnerUserId());
        assertEquals("张三", jobOption.getOwnerDisplayName());
        assertEquals("7", pointOption.getOwnerName());
        assertEquals(7L, pointOption.getOwnerUserId());
        assertEquals("张三", pointOption.getOwnerDisplayName());
    }

    @Test
    void keepsBothSourcesAndUsesSourceSpecificBaseDatesWithPositiveAndNegativeOffsets()
    {
        SfWitnessPointTemplate after = template(1L, "定子", "P01", "工序", "见证点", "工区", 3);
        SfWitnessPointTemplate before = template(2L, "定子", "P01", "工序", "另一见证点", "工区", -2);
        SfInternalWitnessPlan dispatchSource = source(SfAgreementMatchedPlanSourceType.DISPATCH_PLAN, 10L, 101L,
                "30万水冷", "定子", "P01", "1", date(2026, Calendar.JANUARY, 10));
        dispatchSource.setPlanStartDate(date(2026, Calendar.JANUARY, 2));
        SfInternalWitnessPlan componentSource = source(SfAgreementMatchedPlanSourceType.COMPONENT_PLAN, 20L, 201L,
                "30万水冷", "定子", "P01", "1", date(2026, Calendar.JANUARY, 8));
        componentSource.setPlanStartDate(date(2026, Calendar.JANUARY, 5));
        when(templateMapper.selectTemplatesByProductType("30万水冷")).thenReturn(List.of(after, before));
        when(internalWitnessPlanMapper.selectAgreementRelatedPlanRows("J-001")).thenReturn(List.of(
                dispatchSource,
                source(SfAgreementMatchedPlanSourceType.DISPATCH_PLAN, 10L, 102L,
                        "30万水冷", "定子", "P01", "1", date(2026, Calendar.JANUARY, 12)),
                componentSource));

        List<SfInternalWitnessPlan> points = service.selectAgreementPointOptions(1L);

        assertEquals(6, points.size());
        assertEquals(List.of("生产调度计划", "生产调度计划", "生产调度计划", "生产调度计划", "部套件计划", "部套件计划"),
                points.stream().map(SfInternalWitnessPlan::getMatchedPlanSourceLabel).toList());
        assertEquals("agreement:1:dispatch:10:101:template:1", points.get(0).getSourceRowKey());
        assertEquals("agreement:1:dispatch:10:102:template:1", points.get(2).getSourceRowKey());
        assertEquals("agreement:1:component:20:201:template:1", points.get(4).getSourceRowKey());
        assertEquals(date(2026, Calendar.JANUARY, 2), points.get(0).getPlanStartDate());
        assertEquals(date(2026, Calendar.JANUARY, 13), points.get(0).getPlannedWitnessDate());
        assertEquals(date(2026, Calendar.JANUARY, 8), points.get(1).getPlannedWitnessDate());
        assertEquals(date(2026, Calendar.JANUARY, 5), points.get(4).getPlanStartDate());
        assertEquals(date(2026, Calendar.JANUARY, 8), points.get(4).getPlanFinishDate());
        assertEquals(date(2026, Calendar.JANUARY, 8), points.get(4).getPlannedWitnessDate());
        assertEquals(date(2026, Calendar.JANUARY, 3), points.get(5).getPlannedWitnessDate());
    }

    @Test
    void matchesCustomerFieldsAcrossChineseEnglishPunctuationAndWhitespace()
    {
        when(agreementMapper.selectAgreementCandidateSourceById(1L))
                .thenReturn(agreement("30 万（水 冷）"));
        when(templateMapper.selectActiveTemplateProductTypes()).thenReturn(List.of("30万(水冷)"));
        SfWitnessPointTemplate normalizedTemplate = template(
                1L, "上 半部，组件", "工 序（01）", "工序", "见证点", "定子【A】", 0);
        normalizedTemplate.setProductType("30万(水冷)");
        normalizedTemplate.setWorkAreaValue("定 子【A】");
        when(templateMapper.selectTemplatesByProductType("30万(水冷)"))
                .thenReturn(List.of(normalizedTemplate));
        when(internalWitnessPlanMapper.selectAgreementRelatedPlanRows("J-001")).thenReturn(List.of(
                source(SfAgreementMatchedPlanSourceType.DISPATCH_PLAN, 10L, 101L,
                        "30万（水冷）", "上半部,组件", "工序(01)", "定子[A]",
                        date(2026, Calendar.JANUARY, 10))));

        List<SfInternalWitnessPlan> points = service.selectAgreementPointOptions(1L);

        assertEquals(1, points.size());
        assertEquals(101L, points.get(0).getSourceDetailId());
        verify(templateMapper).selectTemplatesByProductType("30万(水冷)");
    }

    @Test
    void normalizesWitnessPointComponentAndProcessWhenBuildingDuplicateKey()
    {
        SfInternalWitnessPlan chinese = new SfInternalWitnessPlan();
        chinese.setJobNo("J-001");
        chinese.setComponentName("上 半部，组件");
        chinese.setPlanProcessValue("工序（01）");
        chinese.setWitnessPointValue("见证 点【H】");
        SfInternalWitnessPlan english = new SfInternalWitnessPlan();
        english.setJobNo("J-001");
        english.setComponentName("上半部,组件");
        english.setPlanProcessValue("工序(01)");
        english.setWitnessPointValue("见证点[H]");

        String chineseKey = ReflectionTestUtils.invokeMethod(service, "buildActiveKey", chinese);
        String englishKey = ReflectionTestUtils.invokeMethod(service, "buildActiveKey", english);

        assertEquals(chineseKey, englishKey);
    }

    @Test
    @SuppressWarnings("unchecked")
    void keepsUnmatchedTemplatesAsBlankDateCandidatesAndAllowsCreatingThem()
    {
        SfWitnessPointTemplate matched = template(1L, "定子", "P01", "工序", "见证点", "工区", 3);
        SfWitnessPointTemplate unmatched = template(2L, "转子", "P02", "另一工序", "另一见证点", "工区", -2);
        when(templateMapper.selectTemplatesByProductType("30万水冷")).thenReturn(List.of(matched, unmatched));
        when(internalWitnessPlanMapper.selectAgreementRelatedPlanRows("J-001")).thenReturn(List.of(
                source(SfAgreementMatchedPlanSourceType.DISPATCH_PLAN, 10L, 101L,
                        "30万水冷", "定子", "P01", "1", date(2026, Calendar.JANUARY, 10))));

        List<SfInternalWitnessPlan> points = service.selectAgreementPointOptions(1L);

        assertEquals(2, points.size());
        SfInternalWitnessPlan candidate = points.get(1);
        assertEquals("agreement:1:unmatched:template:2", candidate.getSourceRowKey());
        assertEquals(SfInternalWitnessMatchStatus.UNMATCHED.getCode(), candidate.getMatchStatus());
        assertNull(candidate.getMatchedPlanSourceType());
        assertEquals("见证点模板", candidate.getMatchedPlanSourceLabel());
        assertNull(candidate.getSourceDetailId());
        assertNull(candidate.getPlanFinishDate());
        assertNull(candidate.getPlannedWitnessDate());

        SfInternalWitnessAgreementCreateRequest request = new SfInternalWitnessAgreementCreateRequest();
        request.setAgreementId(1L);
        request.setSourceRowKeys(List.of(candidate.getSourceRowKey()));
        List<SfInternalWitnessPlan> plans = ReflectionTestUtils.invokeMethod(
                service, "buildAgreementCreatePlans", request);

        assertEquals(1, plans.size());
        assertEquals(candidate.getSourceRowKey(), plans.get(0).getSourceRowKey());
        assertEquals(SfInternalWitnessMatchStatus.UNMATCHED.getCode(), plans.get(0).getMatchStatus());
        assertNull(plans.get(0).getPlannedWitnessDate());
    }

    @Test
    void excludesEveryFiveFieldMismatchAndHistoricalBlankComponentProductType()
    {
        when(templateMapper.selectTemplatesByProductType("30万水冷"))
                .thenReturn(List.of(template(1L, "定子", "P01", "工序", "见证点", "工区", 0)));
        when(internalWitnessPlanMapper.selectAgreementRelatedPlanRows("J-001")).thenReturn(List.of(
                source(SfAgreementMatchedPlanSourceType.DISPATCH_PLAN, 10L, 100L,
                        "30万水冷", "定子", "P01", "1", date(2026, Calendar.JANUARY, 10)),
                source(SfAgreementMatchedPlanSourceType.DISPATCH_PLAN, 10L, 101L,
                        "30万水冷", "转子", "P01", "1", date(2026, Calendar.JANUARY, 10)),
                source(SfAgreementMatchedPlanSourceType.DISPATCH_PLAN, 10L, 102L,
                        "30万水冷", "定子", "P02", "1", date(2026, Calendar.JANUARY, 10)),
                source(SfAgreementMatchedPlanSourceType.DISPATCH_PLAN, 10L, 103L,
                        "30万水冷", "定子", "P01", "2", date(2026, Calendar.JANUARY, 10)),
                source(SfAgreementMatchedPlanSourceType.DISPATCH_PLAN, 10L, 104L,
                        "60万水氢冷", "定子", "P01", "1", date(2026, Calendar.JANUARY, 10)),
                source(SfAgreementMatchedPlanSourceType.COMPONENT_PLAN, 20L, 201L,
                        "", "定子", "P01", "1", date(2026, Calendar.JANUARY, 10))));

        List<SfInternalWitnessPlan> points = service.selectAgreementPointOptions(1L);

        assertEquals(1, points.size());
        assertEquals(100L, points.get(0).getSourceDetailId());
    }

    @Test
    void skipsDictLookupWhenTemplateAlreadyStoresNames()
    {
        when(templateMapper.selectTemplatesByProductType("30万水冷"))
                .thenReturn(List.of(template(1L, "定子", "P01", "模板工序名", "模板见证点名", "模板工区名", 3)));
        when(internalWitnessPlanMapper.selectAgreementRelatedPlanRows("J-001")).thenReturn(List.of(
                source(SfAgreementMatchedPlanSourceType.DISPATCH_PLAN, 10L, 101L,
                        "30万水冷", "定子", "P01", "1", date(2026, Calendar.JANUARY, 10))));

        SfInternalWitnessPlan point = service.selectAgreementPointOptions(1L).get(0);

        assertEquals("模板工序名", point.getPlanProcessName());
        assertEquals("模板见证点名", point.getWitnessPointName());
        assertEquals("模板工区名", point.getWorkAreaName());
        verify(dictDataService, never()).selectDictDataByDictType(anyString());
    }

    @Test
    void fallsBackToValueWhenDictHasNoMatch()
    {
        SfWitnessPointTemplate unknown = template(1L, "定子", "P99", null, null, null, 0);
        when(templateMapper.selectTemplatesByProductType("30万水冷")).thenReturn(List.of(unknown));
        when(internalWitnessPlanMapper.selectAgreementRelatedPlanRows("J-001")).thenReturn(List.of(
                source(SfAgreementMatchedPlanSourceType.DISPATCH_PLAN, 10L, 101L,
                        "30万水冷", "定子", "P99", "1", date(2026, Calendar.JANUARY, 10))));

        assertEquals("P99", service.selectAgreementPointOptions(1L).get(0).getPlanProcessName());
    }

    @Test
    void rejectsCandidateThatNoLongerMatchesAtCreateTime()
    {
        when(templateMapper.selectTemplatesByProductType("30万水冷"))
                .thenReturn(List.of(template(1L, "定子", "P01", "工序", "见证点", "工区", 0)));
        when(internalWitnessPlanMapper.selectAgreementRelatedPlanRows("J-001")).thenReturn(List.of());
        SfInternalWitnessAgreementCreateRequest request = new SfInternalWitnessAgreementCreateRequest();
        request.setAgreementId(1L);
        request.setSourceRowKeys(List.of("agreement:1:dispatch:10:101:template:1"));

        ServiceException error = assertThrows(ServiceException.class,
                () -> ReflectionTestUtils.invokeMethod(service, "buildAgreementCreatePlans", request));

        assertEquals("监造协议候选见证点已变化，请重新选择", error.getMessage());
    }

    @Test
    @SuppressWarnings("unchecked")
    void createRebuildsWitnessDateFromLatestPlanFinishDate()
    {
        when(templateMapper.selectTemplatesByProductType("30万水冷"))
                .thenReturn(List.of(template(1L, "定子", "P01", "工序", "见证点", "工区", 3)));
        when(internalWitnessPlanMapper.selectAgreementRelatedPlanRows("J-001")).thenReturn(List.of(
                source(SfAgreementMatchedPlanSourceType.DISPATCH_PLAN, 10L, 101L,
                        "30万水冷", "定子", "P01", "1", date(2026, Calendar.JANUARY, 15))));
        SfInternalWitnessAgreementCreateRequest request = new SfInternalWitnessAgreementCreateRequest();
        request.setAgreementId(1L);
        request.setSourceRowKeys(List.of("agreement:1:dispatch:10:101:template:1"));

        List<SfInternalWitnessPlan> plans = ReflectionTestUtils.invokeMethod(
                service, "buildAgreementCreatePlans", request);

        assertEquals(date(2026, Calendar.JANUARY, 15), plans.get(0).getPlanFinishDate());
        assertEquals(date(2026, Calendar.JANUARY, 18), plans.get(0).getPlannedWitnessDate());
    }

    @Test
    void rejectsBlankProductTypeAndMissingTemplatesWithOriginalMessages()
    {
        when(agreementMapper.selectAgreementCandidateSourceById(2L)).thenReturn(agreement(" "));
        ServiceException blank = assertThrows(ServiceException.class, () -> service.selectAgreementPointOptions(2L));
        assertEquals("监造协议未维护产品类型，请先补选", blank.getMessage());

        when(templateMapper.selectTemplatesByProductType("30万水冷")).thenReturn(List.of());
        ServiceException empty = assertThrows(ServiceException.class, () -> service.selectAgreementPointOptions(1L));
        assertEquals("监造协议产品类型[30万水冷]已无有效见证点模板", empty.getMessage());

        ServiceException missing = assertThrows(ServiceException.class, () -> service.selectAgreementPointOptions(3L));
        assertEquals("监造协议不存在或已删除", missing.getMessage());
        verify(templateMapper, never()).countActiveTemplatesByProductType(anyString());
    }

    @Test
    void mapsCurrentAndLegacyWorkflowNodesToPublicPlanStatuses()
    {
        SysWorkflowInstance instance = new SysWorkflowInstance();
        instance.setInstanceStatus(WorkflowInstanceStatus.RUNNING.getCode());
        instance.setCurrentNodeIndex(1);
        instance.setConfigSnapshot("{\"nodes\":["
                + "{\"nodeCode\":\"SUBMIT\",\"sectionKeys\":[\"submit\"]},"
                + "{\"nodeCode\":\"NOTICE_READY\",\"sectionKeys\":[\"notice_ready\"],"
                + "\"actions\":[\"generateNotice\"]},"
                + "{\"nodeCode\":\"COMPLETED\",\"sectionKeys\":[]}]}");

        Integer newFlowStatus = ReflectionTestUtils.invokeMethod(service, "statusByWorkflow", instance);

        assertEquals(2, newFlowStatus);

        instance.setConfigSnapshot("{\"nodes\":["
                + "{\"nodeCode\":\"SUBMIT\",\"sectionKeys\":[\"submit\"]},"
                + "{\"nodeCode\":\"AREA_CONFIRM\",\"sectionKeys\":[\"area_confirm\"]},"
                + "{\"nodeCode\":\"NOTICE_READY\",\"sectionKeys\":[\"notice_ready\"]},"
                + "{\"nodeCode\":\"COMPLETED\",\"sectionKeys\":[]}]}");

        Integer legacyFlowStatus = ReflectionTestUtils.invokeMethod(service, "statusByWorkflow", instance);

        assertEquals(1, legacyFlowStatus);
        assertEquals("待发通知单", SfInternalWitnessPlanStatus.fromCode(legacyFlowStatus).getLabel());
        // 6 只兼容历史数据；7 手工关闭、8 见证不合格待重发均为正常可选状态。
        assertEquals(List.of(0, 2, 3, 4, 5, 7, 8), SfInternalWitnessPlanStatus.options().stream()
                .map(SfInternalWitnessPlanStatus.Option::value).toList());

        instance.setInstanceStatus(WorkflowInstanceStatus.COMPLETED.getCode());
        Integer completedStatus = ReflectionTestUtils.invokeMethod(service, "statusByWorkflow", instance);
        assertEquals(3, completedStatus);
    }

    @Test
    void listTreatsReadyPlanWithOngoingNoticeAsWaitingExecution()
    {
        SfInternalWitnessPlan plan = new SfInternalWitnessPlan();
        plan.setPlanId(10L);
        plan.setPlanStatus(SfInternalWitnessPlanStatus.NOTICE_READY.getCode());
        SfInternalWitnessPlan summary = new SfInternalWitnessPlan();
        summary.setPlanId(10L);
        summary.setPlanStatus(SfInternalWitnessPlanStatus.WAIT_EXECUTION.getCode());
        summary.setHasNoticeHistory(true);
        summary.setHasOngoingNotice(true);
        when(internalWitnessPlanMapper.selectInternalWitnessPlanList(any())).thenReturn(List.of(plan));
        when(witnessNoticeMapper.selectInternalPlanNoticeSummaries(List.of(10L))).thenReturn(List.of(summary));

        List<SfInternalWitnessPlan> result = service.selectInternalWitnessPlanList(new SfInternalWitnessPlan());

        assertEquals(SfInternalWitnessPlanStatus.WAIT_EXECUTION.getCode(), result.get(0).getPlanStatus());
        assertEquals(SfInternalWitnessPlanStatus.WAIT_EXECUTION.getLabel(), result.get(0).getPlanStatusLabel());
    }

    @Test
    void forcesEveryNewPlanToPendingIssueRegardlessOfClientState()
    {
        when(templateMapper.countActiveTemplatesByProductType("30万水冷")).thenReturn(1);
        SfInternalWitnessPlan plan = new SfInternalWitnessPlan();
        plan.setSourceType(SfInternalWitnessPlanSourceType.MANUAL.getCode());
        plan.setProductType("30万水冷");
        plan.setJobNo("J-NEW");
        plan.setPlanProcessValue("P01");
        plan.setWitnessPointValue("W01");
        plan.setWorkAreaValue("1");
        plan.setPlanStatus(5);
        plan.setWorkflowInstanceId(99L);

        ReflectionTestUtils.invokeMethod(service, "prepareForSave", plan, "tester", true);

        assertEquals(0, plan.getPlanStatus());
        assertNull(plan.getWorkflowInstanceId());
        assertEquals("W", plan.getWitnessPointType());
    }

    @Test
    void exposesServerOwnedWitnessPointTypeOptionsAndDefault()
    {
        SysWorkflowConfigSnapshot snapshot = new SysWorkflowConfigSnapshot();
        snapshot.setConfigSnapshot("{\"nodes\":[]}");
        when(workflowInstanceService.ensureEnabledWorkflowSnapshot(any(), any())).thenReturn(snapshot);

        Map<String, Object> meta = service.selectInternalWitnessPlanMeta();

        assertEquals(List.of(
                new SfInternalWitnessPointType.Option("W", "W"),
                new SfInternalWitnessPointType.Option("H", "H"),
                new SfInternalWitnessPointType.Option("R", "R")),
                meta.get("witnessPointTypeOptions"));
        assertEquals("W", meta.get("defaultWitnessPointType"));
    }

    @Test
    void keepsManualHAndRAndRejectsNewManualCompositeValue()
    {
        when(templateMapper.countActiveTemplatesByProductType("30万水冷")).thenReturn(1);
        SfInternalWitnessPlan selectedH = validPlan(SfInternalWitnessPlanSourceType.MANUAL, "H");
        SfInternalWitnessPlan selectedR = validPlan(SfInternalWitnessPlanSourceType.MANUAL, "R");
        SfInternalWitnessPlan invalid = validPlan(SfInternalWitnessPlanSourceType.MANUAL, "WR");

        ReflectionTestUtils.invokeMethod(service, "prepareForSave", selectedH, "tester", true);
        ReflectionTestUtils.invokeMethod(service, "prepareForSave", selectedR, "tester", true);
        ServiceException error = assertThrows(ServiceException.class,
                () -> ReflectionTestUtils.invokeMethod(service, "prepareForSave", invalid, "tester", true));

        assertEquals("H", selectedH.getWitnessPointType());
        assertEquals("R", selectedR.getWitnessPointType());
        assertEquals("见证类型只能选择W、H或R", error.getMessage());
    }

    @Test
    void preservesAgreementSourceTypeAndDefaultsBlankDispatchType()
    {
        SfInternalWitnessPlan agreement = validPlan(
                SfInternalWitnessPlanSourceType.SUPERVISION_AGREEMENT, "HWW");
        SfInternalWitnessPlan dispatch = validPlan(SfInternalWitnessPlanSourceType.DISPATCH_PLAN, null);

        ReflectionTestUtils.invokeMethod(service, "prepareForSave", agreement, "tester", true);
        ReflectionTestUtils.invokeMethod(service, "prepareForSave", dispatch, "tester", true);

        assertEquals("HWW", agreement.getWitnessPointType());
        assertEquals("W", dispatch.getWitnessPointType());
    }

    @Test
    void editingAllowsOriginalLegacyTypeOrWHROnly()
    {
        SfInternalWitnessPlan unchanged = validPlan(
                SfInternalWitnessPlanSourceType.SUPERVISION_AGREEMENT, "HWW");
        SfInternalWitnessPlan changed = validPlan(
                SfInternalWitnessPlanSourceType.SUPERVISION_AGREEMENT, "H");
        SfInternalWitnessPlan changedToR = validPlan(
                SfInternalWitnessPlanSourceType.SUPERVISION_AGREEMENT, "R");
        SfInternalWitnessPlan invalid = validPlan(
                SfInternalWitnessPlanSourceType.SUPERVISION_AGREEMENT, "WHR");

        ReflectionTestUtils.invokeMethod(service, "prepareForSave", unchanged, "tester", false, "HWW");
        ReflectionTestUtils.invokeMethod(service, "prepareForSave", changed, "tester", false, "HWW");
        ReflectionTestUtils.invokeMethod(service, "prepareForSave", changedToR, "tester", false, "HWW");
        ServiceException error = assertThrows(ServiceException.class,
                () -> ReflectionTestUtils.invokeMethod(service, "prepareForSave",
                        invalid, "tester", false, "HWW"));

        assertEquals("HWW", unchanged.getWitnessPointType());
        assertEquals("H", changed.getWitnessPointType());
        assertEquals("R", changedToR.getWitnessPointType());
        assertEquals("见证类型只能保留原历史值，或修改为W、H或R", error.getMessage());
    }

    @Test
    void copyAlwaysResetsWitnessPointTypeToW()
    {
        SfInternalWitnessPlan source = new SfInternalWitnessPlan();
        source.setPlanId(88L);
        source.setWitnessPointType("WHR");
        when(internalWitnessPlanMapper.selectInternalWitnessPlanById(88L)).thenReturn(source);

        SfInternalWitnessPlan copy = service.copyInternalWitnessPlan(88L);

        assertEquals("W", copy.getWitnessPointType());
    }

    @Test
    void issueAdvancesNewThreeNodeFlowDirectlyToNoticeReady()
    {
        String snapshot = "{\"nodes\":["
                + "{\"nodeCode\":\"SUBMIT\",\"name\":\"提交\",\"type\":0,\"signMode\":0,\"sectionKeys\":[\"plan_basic\"]},"
                + "{\"nodeCode\":\"NOTICE_READY\",\"name\":\"待发通知单\",\"type\":1,\"signMode\":0,"
                + "\"sectionKeys\":[\"notice_ready\"],\"actions\":[\"generateNotice\"]},"
                + "{\"nodeCode\":\"COMPLETED\",\"name\":\"完成\",\"type\":3,\"sectionKeys\":[]}]}";
        SfInternalWitnessPlan plan = new SfInternalWitnessPlan();
        plan.setPlanId(10L);
        plan.setJobNo("J-ISSUE");
        plan.setPlanStatus(0);
        when(internalWitnessPlanMapper.selectInternalWitnessPlanByIdForUpdate(10L)).thenReturn(plan);
        when(internalWitnessPlanMapper.selectInternalWitnessPlanById(10L)).thenReturn(plan);
        when(internalWitnessPlanMapper.updateWorkflowState(org.mockito.ArgumentMatchers.any())).thenReturn(1);

        SysWorkflowInstance initial = workflowInstance(100L, 0, "SUBMIT", "提交", snapshot);
        SysWorkflowInstance noticeReady = workflowInstance(100L, 1, "NOTICE_READY", "待发通知单", snapshot);
        when(workflowInstanceService.startWorkflowInstance(5, 10L, "J-ISSUE", "issuer")).thenReturn(initial);
        when(workflowInstanceService.advanceWorkflowInstance(
                100L, 0, "submit", 7L, "issuer", "下达说明", "issuer")).thenReturn(noticeReady);
        when(workflowInstanceService.selectWorkflowInstanceById(100L)).thenReturn(noticeReady);
        SysWorkflowTask task = new SysWorkflowTask();
        task.setNodeRound(1);
        task.setRecordType(0);
        task.setTaskStatus(0);
        task.setAssigneeUserId(8L);
        when(workflowInstanceService.selectWorkflowTaskHistory(100L)).thenReturn(List.of(task));

        SfInternalWitnessPlanIssueRequest request = new SfInternalWitnessPlanIssueRequest();
        request.setWorkflowOpinion("下达说明");
        SfInternalWitnessPlan result = service.issueInternalWitnessPlan(10L, request, "issuer", 7L, true);

        assertEquals(2, result.getPlanStatus());
        assertEquals(100L, result.getWorkflowInstanceId());
        assertEquals("NOTICE_READY", result.getCurrentNodeCode());
        verify(notificationService).syncInternalWitnessPlan(10L);
        verify(workflowTaskMapper, never()).insertWorkflowTasks(any());
    }

    @Test
    void issueDetailDefaultsToAllEnabledWorkAreaStaff()
    {
        SfInternalWitnessPlan plan = new SfInternalWitnessPlan();
        plan.setPlanId(12L);
        plan.setPlanStatus(0);
        plan.setWorkAreaValue("A");
        when(internalWitnessPlanMapper.selectInternalWitnessPlanById(12L)).thenReturn(plan);
        SysWorkflowConfigSnapshot enabled = new SysWorkflowConfigSnapshot();
        enabled.setConfigSnapshot(
                "{\"nodes\":[{\"nodeCode\":\"SUBMIT\",\"name\":\"提交\",\"type\":0,\"signMode\":0}]}");
        when(workflowInstanceService.ensureEnabledWorkflowSnapshot(5, null)).thenReturn(enabled);
        SfWorkAreaStaff config = new SfWorkAreaStaff();
        config.setConfigId(32L);
        config.setStatus("0");
        SfWorkAreaStaffUser first = new SfWorkAreaStaffUser();
        first.setUserId(8L);
        first.setNickName("质量员甲");
        SfWorkAreaStaffUser second = new SfWorkAreaStaffUser();
        second.setUserId(9L);
        second.setNickName("质量员乙");
        when(workAreaStaffMapper.selectWorkAreaStaffByWorkArea("A")).thenReturn(config);
        when(workAreaStaffMapper.selectWorkAreaStaffUsersByConfigId(32L)).thenReturn(List.of(first, second));

        SfInternalWitnessPlan detail = service.selectInternalWitnessPlanById(12L, 7L);

        assertEquals(List.of(8L, 9L), detail.getDefaultIssueAssigneeUserIds());
        assertEquals(2, detail.getIssueAssigneeOptions().size());
    }

    @Test
    void detailReturnsRcasResolvedFromWorkContactRelation()
    {
        SfInternalWitnessPlan plan = new SfInternalWitnessPlan();
        plan.setPlanId(13L);
        plan.setPlanStatus(SfInternalWitnessPlanStatus.NOTICE_READY.getCode());
        List<Map<String, Object>> linkedRcas = List.of(
                Map.of("reportId", 102L, "reportNo", "RCA-102"),
                Map.of("reportId", 101L, "reportNo", "RCA-101"));
        SysWorkflowConfigSnapshot enabled = new SysWorkflowConfigSnapshot();
        enabled.setConfigSnapshot(
                "{\"nodes\":[{\"nodeCode\":\"SUBMIT\",\"name\":\"提交\",\"type\":0,\"signMode\":0}]}");
        when(internalWitnessPlanMapper.selectInternalWitnessPlanById(13L)).thenReturn(plan);
        when(rcaReportMapper.selectLinkedRcasByInternalPlanId(13L)).thenReturn(linkedRcas);
        when(workflowInstanceService.ensureEnabledWorkflowSnapshot(5, null)).thenReturn(enabled);

        SfInternalWitnessPlan detail = service.selectInternalWitnessPlanById(13L, 7L);

        assertEquals(linkedRcas, detail.getLinkedRcas());
        verify(rcaReportMapper).selectLinkedRcasByInternalPlanId(13L);
    }

    @Test
    void serialNoRejectsValuesLongerThanDatabaseCapacity()
    {
        SfInternalWitnessPlan plan = new SfInternalWitnessPlan();
        plan.setSerialNo("A".repeat(101));

        try (var factory = Validation.buildDefaultValidatorFactory())
        {
            assertTrue(factory.getValidator().validate(plan).stream()
                    .anyMatch(violation -> "序号长度不能超过100个字符".equals(violation.getMessage())));
        }
    }

    @Test
    void issueAssigneeOptionsKeepSelectedUsersWhileFilteringByKeyword()
    {
        SfWorkAreaStaff config = new SfWorkAreaStaff();
        config.setConfigId(33L);
        config.setStatus("0");
        SfWorkAreaStaffUser matched = new SfWorkAreaStaffUser();
        matched.setUserId(8L);
        matched.setNickName("张三");
        SfWorkAreaStaffUser selected = new SfWorkAreaStaffUser();
        selected.setUserId(9L);
        selected.setNickName("李四");
        when(workAreaStaffMapper.selectWorkAreaStaffByWorkArea("A")).thenReturn(config);
        when(workAreaStaffMapper.selectWorkAreaStaffUsersByConfigId(33L)).thenReturn(List.of(matched, selected));

        List<java.util.Map<String, Object>> options = service.selectIssueAssigneeOptions(
                "A", "张", "9", 1, 20);

        assertEquals(2, options.size());
        assertEquals(9L, options.get(0).get("value"));
        assertEquals(8L, options.get(1).get("value"));
    }

    @Test
    void issueCreatesOneReadOnlyNoticeForDeduplicatedConfiguredUsers()
    {
        String snapshot = "{\"nodes\":["
                + "{\"nodeCode\":\"SUBMIT\",\"name\":\"提交\",\"type\":0,\"signMode\":0},"
                + "{\"nodeCode\":\"NOTICE_READY\",\"name\":\"待发通知单\",\"type\":1,\"signMode\":0},"
                + "{\"nodeCode\":\"COMPLETED\",\"name\":\"完成\",\"type\":3}]}";
        SfInternalWitnessPlan plan = new SfInternalWitnessPlan();
        plan.setPlanId(20L);
        plan.setJobNo("J-NOTICE");
        plan.setWorkAreaValue("A");
        plan.setPlanStatus(0);
        when(internalWitnessPlanMapper.selectInternalWitnessPlanByIdForUpdate(20L)).thenReturn(plan);
        when(internalWitnessPlanMapper.selectInternalWitnessPlanById(20L)).thenReturn(plan);
        when(internalWitnessPlanMapper.updateWorkflowState(any())).thenReturn(1);

        SfWorkAreaStaff config = new SfWorkAreaStaff();
        config.setConfigId(30L);
        config.setStatus("0");
        SfWorkAreaStaffUser qualityUser = new SfWorkAreaStaffUser();
        qualityUser.setUserId(8L);
        qualityUser.setNickName("质量员甲");
        when(workAreaStaffMapper.selectWorkAreaStaffByWorkArea("A")).thenReturn(config);
        when(workAreaStaffMapper.selectWorkAreaStaffUsersByConfigId(30L)).thenReturn(List.of(qualityUser));

        SysWorkflowInstance initial = workflowInstance(200L, 0, "SUBMIT", "提交", snapshot);
        SysWorkflowInstance noticeReady = workflowInstance(200L, 1, "NOTICE_READY", "待发通知单", snapshot);
        when(workflowInstanceService.startWorkflowInstance(5, 20L, "J-NOTICE", "issuer")).thenReturn(initial);
        when(workflowInstanceService.advanceWorkflowInstance(
                200L, 0, "submit", 7L, "issuer", null, "issuer")).thenReturn(noticeReady);
        when(workflowInstanceService.selectWorkflowInstanceById(200L)).thenReturn(noticeReady);
        SysWorkflowTask handler = new SysWorkflowTask();
        handler.setNodeRound(1);
        handler.setRecordType(0);
        handler.setTaskStatus(0);
        handler.setAssigneeUserId(99L);
        when(workflowInstanceService.selectWorkflowTaskHistory(200L)).thenReturn(List.of(handler));

        SfInternalWitnessPlanIssueRequest request = new SfInternalWitnessPlanIssueRequest();
        request.setNoticeUserIds(List.of(8L, 8L));
        service.issueInternalWitnessPlan(20L, request, "issuer", 7L, true);

        @SuppressWarnings("unchecked")
        ArgumentCaptor<List<SysWorkflowTask>> tasks = ArgumentCaptor.forClass(List.class);
        verify(workflowTaskMapper).insertWorkflowTasks(tasks.capture());
        assertEquals(1, tasks.getValue().size());
        assertEquals(2, tasks.getValue().get(0).getRecordType());
        assertEquals("issueNotice", tasks.getValue().get(0).getActionCode());
        assertEquals("NOTICE_READY", tasks.getValue().get(0).getNodeCode());
        assertEquals(8L, tasks.getValue().get(0).getAssigneeUserId());
    }

    @Test
    void issueRejectsUserOutsideLockedPlanWorkAreaBeforeStartingWorkflow()
    {
        SfInternalWitnessPlan plan = new SfInternalWitnessPlan();
        plan.setPlanId(21L);
        plan.setJobNo("J-INVALID");
        plan.setWorkAreaValue("A");
        plan.setPlanStatus(0);
        when(internalWitnessPlanMapper.selectInternalWitnessPlanById(21L)).thenReturn(plan);
        when(internalWitnessPlanMapper.selectInternalWitnessPlanByIdForUpdate(21L)).thenReturn(plan);
        SfWorkAreaStaff config = new SfWorkAreaStaff();
        config.setConfigId(31L);
        config.setStatus("0");
        SfWorkAreaStaffUser allowed = new SfWorkAreaStaffUser();
        allowed.setUserId(8L);
        when(workAreaStaffMapper.selectWorkAreaStaffByWorkArea("A")).thenReturn(config);
        when(workAreaStaffMapper.selectWorkAreaStaffUsersByConfigId(31L)).thenReturn(List.of(allowed));

        SfInternalWitnessPlanIssueRequest request = new SfInternalWitnessPlanIssueRequest();
        request.setNoticeUserIds(List.of(9L));

        ServiceException error = assertThrows(ServiceException.class,
                () -> service.issueInternalWitnessPlan(21L, request, "issuer", 7L, true));
        assertEquals("通知人员必须来自该工区设置中的人员", error.getMessage());
        verify(workflowInstanceService, never()).selectWorkflowInstanceByBusiness(5, 21L);
        verify(workflowTaskMapper, never()).insertWorkflowTasks(any());
    }

    @Test
    void batchIssueAllowsDifferentManagementFieldsAndOnlyWritesWorkflowState()
    {
        List<SfInternalWitnessPlan> plans = batchIssuePlans();
        plans.get(1).setOwnerUserId(88L);
        plans.get(1).setLinkedWorkOrderNo("WORK-SECOND");
        plans.get(1).setAttachmentJson("[{\"fileName\":\"second.pdf\"}]");
        plans.get(1).setRemark("第二条备注");

        assertEquals(2, service.issueInternalWitnessPlanByIds(new Long[] {30L, 31L}, null, "issuer", 7L, true));

        verify(notificationService).syncInternalWitnessPlans(List.of(30L, 31L));
        ArgumentCaptor<SfInternalWitnessPlan> writes = ArgumentCaptor.forClass(SfInternalWitnessPlan.class);
        verify(internalWitnessPlanMapper, times(2)).updateWorkflowState(writes.capture());
        for (SfInternalWitnessPlan write : writes.getAllValues())
        {
            assertEquals(SfInternalWitnessPlanStatus.NOTICE_READY.getCode(), write.getPlanStatus());
            assertNull(write.getAttachmentJson());
            assertNull(write.getLinkedWorkOrderNo());
            assertNull(write.getRemark());
        }
        assertEquals("WORK-SECOND", plans.get(1).getLinkedWorkOrderNo());
        assertEquals("第二条备注", plans.get(1).getRemark());
    }

    @Test
    void batchIssueRejectsCoreDifferenceBeforeAssigningBatch()
    {
        batchIssuePlans().get(1).setJobNo("OTHER");
        ServiceException error = assertThrows(ServiceException.class,
                () -> service.issueInternalWitnessPlanByIds(new Long[] {30L, 31L}, null, "issuer", 7L, true));
        assertTrue(error.getMessage().contains("项目工号"));
        verify(internalWitnessPlanMapper, never()).assignBatch(anyLong(), anyString());
        verify(internalWitnessPlanMapper, never()).updateWorkflowState(any());
    }

    @Test
    void batchIssueStillRejectsChangedStatus()
    {
        batchIssuePlans().get(1).setPlanStatus(SfInternalWitnessPlanStatus.NOTICE_READY.getCode());
        assertThrows(ServiceException.class,
                () -> service.issueInternalWitnessPlanByIds(new Long[] {30L, 31L}, null, "issuer", 7L, true));
        verify(internalWitnessPlanMapper, never()).assignBatch(anyLong(), anyString());
    }

    @Test
    void batchIssueStillRejectsAddingNewPlanToExistingBatch()
    {
        batchIssuePlans().get(1).setBatchId("existing-batch");
        assertThrows(ServiceException.class,
                () -> service.issueInternalWitnessPlanByIds(new Long[] {30L, 31L}, null, "issuer", 7L, true));
        verify(internalWitnessPlanMapper, never()).assignBatch(anyLong(), anyString());
    }

    @Test
    void batchIssueStillRequiresCompleteExistingBatch()
    {
        List<SfInternalWitnessPlan> plans = batchIssuePlans();
        plans.forEach(plan -> plan.setBatchId("existing-batch"));
        SfInternalWitnessPlan third = new SfInternalWitnessPlan();
        third.setPlanId(32L);
        when(internalWitnessPlanMapper.selectBatchPlans("existing-batch"))
                .thenReturn(List.of(plans.get(0), plans.get(1), third));
        assertThrows(ServiceException.class,
                () -> service.issueInternalWitnessPlanByIds(new Long[] {30L, 31L}, null, "issuer", 7L, true));
        verify(internalWitnessPlanMapper, never()).updateWorkflowState(any());
    }

    @Test
    void batchIssueStillChecksPermissionBeforeStartingWorkflow()
    {
        batchIssuePlans();
        assertThrows(ServiceException.class,
                () -> service.issueInternalWitnessPlanByIds(new Long[] {30L, 31L}, null, "issuer", 7L, false));
        verify(workflowInstanceService, never()).startWorkflowInstance(org.mockito.ArgumentMatchers.eq(5), anyLong(), anyString(), anyString());
        verify(internalWitnessPlanMapper, never()).updateWorkflowState(any());
    }

    @Test
    void batchIssueStopsAndDoesNotNotifyWhenMemberFails()
    {
        batchIssuePlans();
        when(workflowInstanceService.advanceWorkflowInstance(310L, 0, "submit", 7L, "issuer", null, "issuer"))
                .thenThrow(new ServiceException("当前用户不是该节点办理人"));
        ServiceException error = assertThrows(ServiceException.class,
                () -> service.issueInternalWitnessPlanByIds(new Long[] {30L, 31L}, null, "issuer", 7L, true));
        assertTrue(error.getMessage().contains("厂内计划【31】"));
        verify(notificationService, never()).syncInternalWitnessPlans(any());
    }

    private List<SfInternalWitnessPlan> batchIssuePlans()
    {
        String snapshot = "{\"nodes\":[{\"nodeCode\":\"SUBMIT\",\"sectionKeys\":[\"plan_basic\"]},"
                + "{\"nodeCode\":\"NOTICE_READY\",\"sectionKeys\":[\"notice_ready\"]}]}";
        List<SfInternalWitnessPlan> plans = new ArrayList<>();
        when(internalWitnessPlanMapper.assignBatch(anyLong(), anyString())).thenReturn(1);
        when(internalWitnessPlanMapper.updateWorkflowState(any())).thenReturn(1);
        for (long id : new long[] {30L, 31L})
        {
            SfInternalWitnessPlan plan = new SfInternalWitnessPlan();
            plan.setPlanId(id);
            plan.setJobNo("J-BATCH");
            plan.setPlanStatus(SfInternalWitnessPlanStatus.TO_ISSUE.getCode());
            plans.add(plan);
            when(internalWitnessPlanMapper.selectInternalWitnessPlanById(id)).thenReturn(plan);
            when(internalWitnessPlanMapper.selectInternalWitnessPlanByIdForUpdate(id)).thenReturn(plan);
            SysWorkflowInstance initial = workflowInstance(id * 10, 0, "SUBMIT", "提交", snapshot);
            SysWorkflowInstance ready = workflowInstance(id * 10, 1, "NOTICE_READY", "待发通知单", snapshot);
            when(workflowInstanceService.startWorkflowInstance(5, id, "J-BATCH", "issuer")).thenReturn(initial);
            when(workflowInstanceService.advanceWorkflowInstance(id * 10, 0, "submit", 7L, "issuer", null, "issuer"))
                    .thenReturn(ready);
            SysWorkflowTask task = new SysWorkflowTask();
            task.setNodeRound(1);
            task.setRecordType(0);
            task.setTaskStatus(0);
            task.setAssigneeUserId(8L);
            when(workflowInstanceService.selectWorkflowTaskHistory(id * 10)).thenReturn(List.of(task));
        }
        return plans;
    }

    @Test
    void batchIssueDeclaresRollbackForAnyFailure() throws Exception
    {
        Transactional transaction = SfInternalWitnessPlanServiceImpl.class.getMethod(
                "issueInternalWitnessPlanByIds", Long[].class, SfInternalWitnessPlanIssueRequest.class,
                String.class, Long.class, boolean.class).getAnnotation(Transactional.class);

        assertNotNull(transaction);
        assertEquals(Exception.class, transaction.rollbackFor()[0]);
    }

    private static SysWorkflowInstance workflowInstance(Long instanceId, int nodeIndex, String nodeCode,
            String nodeName, String snapshot)
    {
        SysWorkflowInstance instance = new SysWorkflowInstance();
        instance.setInstanceId(instanceId);
        instance.setInstanceStatus(WorkflowInstanceStatus.RUNNING.getCode());
        instance.setCurrentNodeIndex(nodeIndex);
        instance.setCurrentNodeCode(nodeCode);
        instance.setCurrentNodeName(nodeName);
        instance.setCurrentNodeRound(1);
        instance.setConfigSnapshot(snapshot);
        return instance;
    }

    private static SfSupervisionAgreement agreement(String productType)
    {
        SfSupervisionAgreement agreement = new SfSupervisionAgreement();
        agreement.setAgreementId(1L);
        agreement.setFactoryJobNoCapacity("J-001");
        agreement.setProjectName("项目A");
        agreement.setProductType(productType);
        agreement.setAgreementStatus(0);
        agreement.setOwnerNames("7");
        return agreement;
    }

    private static SfWitnessPointTemplate template(Long id, String componentName, String processValue,
            String processName, String pointName, String areaName, Integer offset)
    {
        SfWitnessPointTemplate template = new SfWitnessPointTemplate();
        template.setTemplateId(id);
        template.setProductType("30万水冷");
        template.setComponentName(componentName);
        template.setPlanProcessValue(processValue);
        template.setPlanProcessName(processName);
        template.setWitnessPointValue("W01");
        template.setWitnessPointName(pointName);
        template.setWorkAreaValue("1");
        template.setWorkAreaName(areaName);
        template.setMatchOffset(offset);
        return template;
    }

    private static SfInternalWitnessPlan source(SfAgreementMatchedPlanSourceType sourceType,
            Long planId, Long detailId, String productType, String componentName,
            String processValue, String workArea, Date finishDate)
    {
        SfInternalWitnessPlan source = new SfInternalWitnessPlan();
        source.setMatchedPlanSourceType(sourceType.getCode());
        source.setSourcePlanId(planId);
        source.setSourceDetailId(detailId);
        source.setJobNo("J-001");
        source.setProductType(productType);
        source.setComponentName(componentName);
        source.setPlanProcessValue(processValue);
        source.setWorkAreaValue(workArea);
        source.setPlanFinishDate(finishDate);
        return source;
    }

    private static SfInternalWitnessPlan validPlan(SfInternalWitnessPlanSourceType sourceType,
            String witnessPointType)
    {
        SfInternalWitnessPlan plan = new SfInternalWitnessPlan();
        plan.setSourceType(sourceType.getCode());
        plan.setProductType("30万水冷");
        plan.setJobNo("J-TYPE");
        plan.setPlanProcessValue("P01");
        plan.setWitnessPointValue("W01");
        plan.setWorkAreaValue("1");
        plan.setWitnessPointType(witnessPointType);
        return plan;
    }

    private static SfDictData dict(String value, String label)
    {
        SfDictData data = new SfDictData();
        data.setDictValue(value);
        data.setDictLabel(label);
        data.setStatus("0");
        return data;
    }

    private static Date date(int year, int month, int day)
    {
        Calendar calendar = Calendar.getInstance();
        calendar.clear();
        calendar.set(year, month, day);
        return calendar.getTime();
    }
}
