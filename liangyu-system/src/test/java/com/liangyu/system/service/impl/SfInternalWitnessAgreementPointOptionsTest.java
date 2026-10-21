package com.liangyu.system.service.impl;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.ArrayList;
import java.util.Calendar;
import java.util.Date;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;
import com.liangyu.common.core.domain.entity.SysUser;
import com.liangyu.common.exception.ServiceException;
import com.liangyu.system.domain.SfDictData;
import com.liangyu.system.domain.SfInternalWitnessPlan;
import com.liangyu.system.domain.SfSupervisionAgreement;
import com.liangyu.system.domain.SfWitnessPointTemplate;
import com.liangyu.system.domain.dto.SfInternalWitnessAgreementCreateRequest;
import com.liangyu.system.enums.SfAgreementMatchedPlanSourceType;
import com.liangyu.system.enums.SfInternalWitnessMatchStatus;
import com.liangyu.system.enums.SfInternalWitnessPlanSourceType;
import com.liangyu.system.mapper.SfInternalWitnessPlanMapper;
import com.liangyu.system.mapper.SfSupervisionAgreementMapper;
import com.liangyu.system.mapper.SfWitnessPointTemplateMapper;
import com.liangyu.system.mapper.SysUserMapper;
import com.liangyu.system.service.ISfDictDataService;

/**
 * 从监造协议加载厂内见证候选点的双计划来源回归测试。
 *
 * 功能职责：验证生产调度与部套件明细按业务字段归一化匹配、日期计算、来源追溯及创建前重校验。
 * 输入：一条有效监造协议、见证点模板、两类计划明细和三类字典。
 * 输出：逐计划明细候选、稳定来源键及失效候选错误。
 * 约束：不连接数据库，仅验证 Service 层的查询与匹配编排。
 */
class SfInternalWitnessAgreementPointOptionsTest
{
    private static final int TEMPLATE_COUNT = 50;

    private SfInternalWitnessPlanServiceImpl service;

    private SfSupervisionAgreementMapper agreementMapper;

    private SfWitnessPointTemplateMapper templateMapper;

    private SfInternalWitnessPlanMapper internalWitnessPlanMapper;

    private ISfDictDataService dictDataService;

    @BeforeEach
    void setUp()
    {
        agreementMapper = mock(SfSupervisionAgreementMapper.class);
        templateMapper = mock(SfWitnessPointTemplateMapper.class);
        internalWitnessPlanMapper = mock(SfInternalWitnessPlanMapper.class);
        dictDataService = mock(ISfDictDataService.class);
        SysUserMapper userMapper = mock(SysUserMapper.class);
        service = new SfInternalWitnessPlanServiceImpl();
        ReflectionTestUtils.setField(service, "supervisionAgreementMapper", agreementMapper);
        ReflectionTestUtils.setField(service, "witnessPointTemplateMapper", templateMapper);
        ReflectionTestUtils.setField(service, "internalWitnessPlanMapper", internalWitnessPlanMapper);
        ReflectionTestUtils.setField(service, "dictDataService", dictDataService);
        ReflectionTestUtils.setField(service, "sysUserMapper", userMapper);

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
    void keepsBothSourcesAndMultipleDetailsPerTemplateWithPositiveAndNegativeOffsets()
    {
        SfWitnessPointTemplate after = template(1L, "定子", "P01", "工序", "见证点", "工区", 3);
        SfWitnessPointTemplate before = template(2L, "定子", "P01", "工序", "另一见证点", "工区", -2);
        when(templateMapper.selectTemplatesByProductType("30万水冷")).thenReturn(List.of(after, before));
        when(internalWitnessPlanMapper.selectAgreementRelatedPlanRows("J-001")).thenReturn(List.of(
                source(SfAgreementMatchedPlanSourceType.DISPATCH_PLAN, 10L, 101L,
                        "30万水冷", "定子", "P01", "1", date(2026, Calendar.JANUARY, 10)),
                source(SfAgreementMatchedPlanSourceType.DISPATCH_PLAN, 10L, 102L,
                        "30万水冷", "定子", "P01", "1", date(2026, Calendar.JANUARY, 12)),
                source(SfAgreementMatchedPlanSourceType.COMPONENT_PLAN, 20L, 201L,
                        "30万水冷", "定子", "P01", "1", date(2026, Calendar.JANUARY, 8))));

        List<SfInternalWitnessPlan> points = service.selectAgreementPointOptions(1L);

        assertEquals(6, points.size());
        assertEquals(List.of("生产调度计划", "生产调度计划", "生产调度计划", "生产调度计划", "部套件计划", "部套件计划"),
                points.stream().map(SfInternalWitnessPlan::getMatchedPlanSourceLabel).toList());
        assertEquals("agreement:1:dispatch:10:101:template:1", points.get(0).getSourceRowKey());
        assertEquals("agreement:1:dispatch:10:102:template:1", points.get(2).getSourceRowKey());
        assertEquals("agreement:1:component:20:201:template:1", points.get(4).getSourceRowKey());
        assertEquals(date(2026, Calendar.JANUARY, 13), points.get(0).getPlannedWitnessDate());
        assertEquals(date(2026, Calendar.JANUARY, 8), points.get(1).getPlannedWitnessDate());
        assertEquals(date(2026, Calendar.JANUARY, 11), points.get(4).getPlannedWitnessDate());
        assertEquals(date(2026, Calendar.JANUARY, 6), points.get(5).getPlannedWitnessDate());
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
