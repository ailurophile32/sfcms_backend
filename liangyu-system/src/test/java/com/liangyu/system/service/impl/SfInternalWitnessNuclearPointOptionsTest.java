package com.liangyu.system.service.impl;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;
import com.liangyu.common.exception.ServiceException;
import com.liangyu.system.domain.SfInternalWitnessPlan;
import com.liangyu.system.domain.SfNuclearQualityPlan;
import com.liangyu.system.domain.SfSupervisionAgreement;
import com.liangyu.system.domain.SfWitnessPointTemplate;
import com.liangyu.system.domain.dto.SfInternalWitnessNuclearCreateRequest;
import com.liangyu.system.domain.dto.SfInternalWitnessPlanIssueRequest;
import com.liangyu.system.enums.SfInternalWitnessMatchStatus;
import com.liangyu.system.enums.SfInternalWitnessPlanStatus;
import com.liangyu.system.mapper.SfInternalWitnessPlanMapper;
import com.liangyu.system.mapper.SfNuclearQualityPlanMapper;
import com.liangyu.system.mapper.SfSupervisionAgreementMapper;
import com.liangyu.system.mapper.SfWitnessPointTemplateMapper;
import com.liangyu.system.service.ISfDictDataService;
import com.liangyu.system.service.ISysNotificationService;
import com.liangyu.system.service.ISysWorkflowInstanceService;

/**
 * 核电质量计划未匹配模板时仍提取H、W见证点并支持选点建计划的单元测试。
 */
class SfInternalWitnessNuclearPointOptionsTest
{
    private SfInternalWitnessPlanServiceImpl service;

    private SfInternalWitnessPlanMapper internalWitnessPlanMapper;

    private SfNuclearQualityPlanMapper nuclearQualityPlanMapper;

    private SfWitnessPointTemplateMapper templateMapper;

    private SfSupervisionAgreementMapper agreementMapper;

    private ISfDictDataService dictDataService;

    @BeforeEach
    void setUp()
    {
        internalWitnessPlanMapper = mock(SfInternalWitnessPlanMapper.class);
        nuclearQualityPlanMapper = mock(SfNuclearQualityPlanMapper.class);
        templateMapper = mock(SfWitnessPointTemplateMapper.class);
        agreementMapper = mock(SfSupervisionAgreementMapper.class);
        dictDataService = mock(ISfDictDataService.class);
        ISysNotificationService notificationService = mock(ISysNotificationService.class);
        ISysWorkflowInstanceService workflowInstanceService = mock(ISysWorkflowInstanceService.class);

        service = new SfInternalWitnessPlanServiceImpl();
        ReflectionTestUtils.setField(service, "internalWitnessPlanMapper", internalWitnessPlanMapper);
        ReflectionTestUtils.setField(service, "nuclearQualityPlanMapper", nuclearQualityPlanMapper);
        ReflectionTestUtils.setField(service, "witnessPointTemplateMapper", templateMapper);
        ReflectionTestUtils.setField(service, "supervisionAgreementMapper", agreementMapper);
        ReflectionTestUtils.setField(service, "dictDataService", dictDataService);
        ReflectionTestUtils.setField(service, "notificationService", notificationService);
        ReflectionTestUtils.setField(service, "workflowInstanceService", workflowInstanceService);
    }

    private void mockNuclearSource(Long planId, String productType)
    {
        SfNuclearQualityPlan source = new SfNuclearQualityPlan();
        source.setPlanId(planId);
        source.setProductType(productType);
        source.setStatus(com.liangyu.system.enums.NuclearQualityPlanStatus.COMPLETED.getCode());
        when(nuclearQualityPlanMapper.selectNuclearQualityPlanById(planId)).thenReturn(source);
        when(nuclearQualityPlanMapper.selectNuclearQualityPlanByIdForUpdate(planId)).thenReturn(source);

        SfInternalWitnessPlan snapshot = new SfInternalWitnessPlan();
        snapshot.setSourcePlanId(planId);
        snapshot.setProjectName("南阳项目二期");
        snapshot.setProductType(productType);
        when(internalWitnessPlanMapper.selectNuclearPlanSnapshot(planId)).thenReturn(snapshot);
    }

    @Test
    void extractsHandWPointsWhenNoTemplateMatched()
    {
        Long planId = 100L;
        mockNuclearSource(planId, "100万(临港)滑环轴");

        // 表单包含 qualityRows，第1行 pointB为 "H"，第2行 pointC为 "W/R"，第3行 pointB为 "R"
        String formJson = "{"
                + "\"qualityRows\":["
                + "  {\"no\":\"1\",\"procedure\":\"粗车外圆\",\"pointB\":\"H\",\"docNo\":\"DOC-001\",\"docRev\":\"A\"},"
                + "  {\"no\":\"2\",\"procedure\":\"探伤试验\",\"pointC\":\"W/R\",\"docNo\":\"DOC-002\",\"docRev\":\"B\"},"
                + "  {\"no\":\"3\",\"procedure\":\"包装入库\",\"pointB\":\"R\",\"docNo\":\"DOC-003\",\"docRev\":\"0\"}"
                + "]"
                + "}";
        when(internalWitnessPlanMapper.selectNuclearPlanFormJson(planId)).thenReturn(formJson);
        // 模板库均未匹配
        when(templateMapper.selectNuclearTemplatesByProductTypeAndProcess(anyString(), anyString()))
                .thenReturn(Collections.emptyList());

        List<SfInternalWitnessPlan> result = service.selectNuclearPointOptions(planId);

        // 第1行有 H（1条），第2行有 W（R被排除，1条），第3行只有 R（被排除，0条）。合计 2 条候选点。
        assertEquals(2, result.size());

        SfInternalWitnessPlan point1 = result.get(0);
        assertEquals("H", point1.getWitnessPointType());
        assertEquals("B", point1.getSourcePointName());
        assertEquals("粗车外圆", point1.getPlanProcessName());
        assertEquals("", point1.getWitnessPointValue());
        assertEquals(SfInternalWitnessMatchStatus.UNMATCHED.getCode(), point1.getMatchStatus());
        assertNull(point1.getTemplateId());
        assertEquals("DOC-001", point1.getBasisFileNo());
        assertEquals("A", point1.getVersion());

        SfInternalWitnessPlan point2 = result.get(1);
        assertEquals("W", point2.getWitnessPointType());
        assertEquals("C", point2.getSourcePointName());
        assertEquals("探伤试验", point2.getPlanProcessName());
        assertEquals("", point2.getWitnessPointValue());
        assertEquals(SfInternalWitnessMatchStatus.UNMATCHED.getCode(), point2.getMatchStatus());
    }

    @Test
    void matchesTemplatesWhenAvailableAndFallsBackForUnmatched()
    {
        Long planId = 101L;
        mockNuclearSource(planId, "常规转子");

        String formJson = "{"
                + "\"qualityRows\":["
                + "  {\"no\":\"1\",\"procedure\":\"已配模板工序\",\"pointB\":\"W\"},"
                + "  {\"no\":\"2\",\"procedure\":\"未配模板工序\",\"pointC\":\"H\"}"
                + "]"
                + "}";
        when(internalWitnessPlanMapper.selectNuclearPlanFormJson(planId)).thenReturn(formJson);

        SfWitnessPointTemplate template = new SfWitnessPointTemplate();
        template.setTemplateId(888L);
        template.setComponentName("转子主轴");
        template.setPlanProcessValue("P_01");
        template.setPlanProcessName("已配模板工序");
        template.setWitnessPointValue("WP_01");
        template.setWitnessPointName("超声探伤点");

        when(templateMapper.selectNuclearTemplatesByProductTypeAndProcess("常规转子", "已配模板工序"))
                .thenReturn(List.of(template));
        when(templateMapper.selectNuclearTemplatesByProductTypeAndProcess("常规转子", "未配模板工序"))
                .thenReturn(Collections.emptyList());

        List<SfInternalWitnessPlan> result = service.selectNuclearPointOptions(planId);
        assertEquals(2, result.size());

        SfInternalWitnessPlan matched = result.get(0);
        assertEquals(Long.valueOf(888L), matched.getTemplateId());
        assertEquals("转子主轴", matched.getComponentName());
        assertEquals(SfInternalWitnessMatchStatus.MATCHED.getCode(), matched.getMatchStatus());

        SfInternalWitnessPlan unmatched = result.get(1);
        assertNull(unmatched.getTemplateId());
        assertEquals("", unmatched.getComponentName());
        assertEquals("未配模板工序", unmatched.getPlanProcessName());
        assertEquals("H", unmatched.getWitnessPointType());
        assertEquals(SfInternalWitnessMatchStatus.UNMATCHED.getCode(), unmatched.getMatchStatus());
    }

    @Test
    void allowsCreatingUnmatchedNuclearPointsAndPreventsConflict()
    {
        Long planId = 102L;
        mockNuclearSource(planId, "100万(临港)滑环轴");

        String formJson = "{"
                + "\"qualityRows\":["
                + "  {\"no\":\"1\",\"procedure\":\"粗车外圆\",\"pointB\":\"H\"},"
                + "  {\"no\":\"2\",\"procedure\":\"探伤试验\",\"pointC\":\"W\"}"
                + "]"
                + "}";
        when(internalWitnessPlanMapper.selectNuclearPlanFormJson(planId)).thenReturn(formJson);
        when(templateMapper.selectNuclearTemplatesByProductTypeAndProcess(anyString(), anyString()))
                .thenReturn(Collections.emptyList());

        SfSupervisionAgreement agreement = new SfSupervisionAgreement();
        agreement.setAgreementId(50L);
        agreement.setFactoryJobNoCapacity("JOB-2026-001");
        agreement.setProjectName("南阳项目二期");
        agreement.setProductType("100万(临港)滑环轴");
        agreement.setOwnerNames("张工");

        when(agreementMapper.selectSupervisionAgreementsByJobNo("JOB-2026-001")).thenReturn(List.of(agreement));
        when(internalWitnessPlanMapper.selectActiveInternalWitnessPlansByJobNo("JOB-2026-001"))
                .thenReturn(new ArrayList<>());
        when(internalWitnessPlanMapper.insertInternalWitnessPlan(any())).thenReturn(1);

        SfInternalWitnessNuclearCreateRequest request = new SfInternalWitnessNuclearCreateRequest();
        request.setSourcePlanId(planId);
        request.setJobNos(List.of("JOB-2026-001"));
        request.setSourceRowKeys(List.of(
                "102:qualityRows:1:B:unmatched:H",
                "102:qualityRows:2:C:unmatched:W"
        ));

        int rows = service.createFromNuclearPlans(request, "admin", false);
        assertEquals(2, rows);
    }
}
