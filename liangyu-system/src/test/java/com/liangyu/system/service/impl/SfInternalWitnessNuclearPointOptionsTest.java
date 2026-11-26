package com.liangyu.system.service.impl;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.alibaba.fastjson2.JSONArray;
import com.alibaba.fastjson2.JSONObject;
import com.liangyu.common.exception.ServiceException;
import com.liangyu.system.domain.SfInternalWitnessPlan;
import com.liangyu.system.domain.SfNuclearQualityPlan;
import com.liangyu.system.domain.SfSupervisionAgreement;
import com.liangyu.system.domain.SfWitnessPointTemplate;
import com.liangyu.system.domain.dto.SfInternalWitnessNuclearCreateRequest;
import com.liangyu.system.enums.NuclearQualityPlanStatus;
import com.liangyu.system.enums.SfInternalWitnessMatchStatus;
import com.liangyu.system.mapper.SfInternalWitnessPlanMapper;
import com.liangyu.system.mapper.SfNuclearQualityPlanMapper;
import com.liangyu.system.mapper.SfSupervisionAgreementMapper;
import com.liangyu.system.mapper.SfWitnessPointTemplateMapper;
import com.liangyu.system.service.ISfDictDataService;
import com.liangyu.system.service.ISfDocumentArchiveService;
import com.liangyu.system.service.ISfSupervisionAgreementService;
import com.liangyu.system.service.ISysNotificationService;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.springframework.test.util.ReflectionTestUtils;

/** 核电候选来源、业主备注及创建前重校验回归；仅使用 Mapper 替身，不连接数据库。 */
@org.junit.jupiter.api.extension.ExtendWith(com.liangyu.system.utils.IntegrityTestSupport.class)
class SfInternalWitnessNuclearPointOptionsTest
{
    private SfInternalWitnessPlanServiceImpl service;
    private SfInternalWitnessPlanMapper mapper;
    private SfWitnessPointTemplateMapper templates;
    private SfSupervisionAgreementMapper agreements;

    @BeforeEach
    void setUp()
    {
        service = new SfInternalWitnessPlanServiceImpl();
        mapper = mock(SfInternalWitnessPlanMapper.class);
        templates = mock(SfWitnessPointTemplateMapper.class);
        agreements = mock(SfSupervisionAgreementMapper.class);
        var nuclear = mock(SfNuclearQualityPlanMapper.class);
        var approved = new SfNuclearQualityPlan();
        approved.setPlanId(7L);
        approved.setStatus(NuclearQualityPlanStatus.COMPLETED.getCode());
        when(nuclear.selectNuclearQualityPlanById(7L)).thenReturn(approved);
        when(nuclear.selectNuclearQualityPlanByIdForUpdate(7L)).thenReturn(approved);
        var snapshot = new SfInternalWitnessPlan();
        snapshot.setSourcePlanId(7L);
        snapshot.setProductType("核电转子");
        snapshot.setComponentName("转子");
        when(mapper.selectNuclearPlanSnapshot(7L)).thenReturn(snapshot);
        ReflectionTestUtils.setField(service, "internalWitnessPlanMapper", mapper);
        ReflectionTestUtils.setField(service, "nuclearQualityPlanMapper", nuclear);
        ReflectionTestUtils.setField(service, "witnessPointTemplateMapper", templates);
        ReflectionTestUtils.setField(service, "supervisionAgreementMapper", agreements);
        ReflectionTestUtils.setField(service, "dictDataService", mock(ISfDictDataService.class));
        ReflectionTestUtils.setField(service, "documentArchiveService", mock(ISfDocumentArchiveService.class));
        ReflectionTestUtils.setField(service, "notificationService", mock(ISysNotificationService.class));
        ReflectionTestUtils.setField(service, "supervisionAgreementService", mock(ISfSupervisionAgreementService.class));
        var agreement = new SfSupervisionAgreement();
        agreement.setFactoryJobNoCapacity("J-001");
        agreement.setProductType("核电转子");
        when(agreements.selectSupervisionAgreementsByJobNo("J-001")).thenReturn(List.of(agreement));
        when(mapper.insertInternalWitnessPlan(any())).thenAnswer(call -> {
            ((SfInternalWitnessPlan) call.getArgument(0)).setPlanId(100L);
            return 1;
        });
    }

    @Test
    void singleControlPointExpandsOnlyCompleteMatchesAndKeepsOriginalSequenceAndComponent()
    {
        qualityRow("W", "", "原备注");
        SfWitnessPointTemplate first = template(1L), second = template(2L);
        second.setPlanProcessName("另一个关联工序");
        when(templates.selectNuclearTemplatesByProductTypeAndProcess("核电转子", "转子", "转子检查"))
                .thenReturn(List.of(first, second));
        var points = service.selectNuclearPointOptions(7L);
        assertEquals(2, points.size());
        assertEquals(List.of("1", "1"), points.stream().map(SfInternalWitnessPlan::getSerialNo).toList());
        assertEquals(List.of("转子", "转子"), points.stream().map(SfInternalWitnessPlan::getComponentName).toList());
        assertEquals(List.of("标准工序", "另一个关联工序"), points.stream().map(SfInternalWitnessPlan::getPlanProcessName).toList());
        assertEquals(2, points.stream().map(SfInternalWitnessPlan::getSourceRowKey).distinct().count());
    }

    @Test
    void unmatchedComponentSurvivesPreviewAndPersistenceWithoutCreatingDictionaryOrTemplate()
    {
        qualityRow("W", "", "原备注");
        mapper.selectNuclearPlanSnapshot(7L).setComponentName("新来源部件");
        var point = service.selectNuclearPointOptions(7L).get(0);
        assertEquals("新来源部件", point.getComponentName());
        assertEquals("", point.getPlanProcessName());
        assertEquals("", point.getPlanProcessValue());
        assertEquals("转子检查", point.getWitnessPointName());
        assertEquals(null, point.getTemplateId());
        var request = request(point.getSourceRowKey());
        var preview = service.previewNuclearPlans(request).get(0);
        assertEquals("新来源部件", preview.getComponentName());
        request.setSelectedCandidateKeys(List.of(preview.getCandidateKey()));
        assertEquals(1, service.createFromNuclearPlans(request, "tester", false));
        var saved = ArgumentCaptor.forClass(SfInternalWitnessPlan.class);
        verify(mapper).insertInternalWitnessPlan(saved.capture());
        assertEquals("新来源部件", saved.getValue().getComponentName());
        assertEquals("", saved.getValue().getPlanProcessName());
        assertEquals("1", saved.getValue().getSerialNo());
        verify(templates, never()).selectNuclearTemplatesByProductTypeAndProcess("核电转子", "转子", "转子检查");
    }

    @Test
    void missingComponentDoesNotRelaxTemplateMatchingOrDropSourcePoint()
    {
        qualityRow("H", "", "");
        mapper.selectNuclearPlanSnapshot(7L).setComponentName(null);
        var points = service.selectNuclearPointOptions(7L);
        assertEquals(1, points.size());
        assertEquals("", points.get(0).getComponentName());
        assertEquals("H", points.get(0).getWitnessPointType());
        assertEquals("", points.get(0).getPlanProcessName());
        verify(templates, never()).selectNuclearTemplatesByProductTypeAndProcess(anyString(), anyString(), anyString());
    }

    @Test
    void onlyBAndIIProduceCandidatesWithStableSourceKeys()
    {
        form("""
                {"processRows":[{"id":"p","desc":"广核工序","notificationPoint1":"H","notificationPoint2":"W/H/R"}],
                 "qualityRows":[{"id":"q","procedure":"中核工序","pointA":"W","pointB":"H/W/R","pointC":"H"}]}
                """);

        List<SfInternalWitnessPlan> points = service.selectNuclearPointOptions(7L);

        assertEquals(List.of("II", "II", "B", "B"), points.stream().map(SfInternalWitnessPlan::getSourcePointName).toList());
        assertEquals(List.of("W", "H", "H", "W"), points.stream().map(SfInternalWitnessPlan::getWitnessPointType).toList());
        assertEquals(List.of("7:processRows:p:II:unmatched:W", "7:processRows:p:II:unmatched:H",
                        "7:qualityRows:q:B:unmatched:H", "7:qualityRows:q:B:unmatched:W"),
                points.stream().map(SfInternalWitnessPlan::getSourceRowKey).toList());
        assertEquals("", points.get(0).getRemark());
        assertEquals("", points.get(1).getRemark());
        assertEquals("业主见证点", points.get(2).getRemark());
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void matchedAndUnmatchedCandidatesShareOwnerRemarkForAllExpandedPoints(boolean matched)
    {
        qualityRow("W/H", "W", "原备注");
        if (matched)
        {
            when(templates.selectNuclearTemplatesByProductTypeAndProcess("核电转子", "转子", "转子检查"))
                    .thenReturn(List.of(template(1L), template(2L)));
        }

        List<SfInternalWitnessPlan> points = service.selectNuclearPointOptions(7L);

        assertEquals(matched ? 4 : 2, points.size());
        for (SfInternalWitnessPlan point : points)
        {
            assertEquals("原备注；业主见证点", point.getRemark());
            assertEquals("转子检查", point.getWitnessPointName());
            assertEquals(matched ? SfInternalWitnessMatchStatus.MATCHED.getCode() : SfInternalWitnessMatchStatus.UNMATCHED.getCode(), point.getMatchStatus());
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "R", " ", "-", "/", "—"})
    void cWithoutWHDoesNotMarkB(String c)
    {
        qualityRow("W", c, "原备注");
        assertEquals("原备注", service.selectNuclearPointOptions(7L).get(0).getRemark());
    }

    @ParameterizedTest
    @ValueSource(strings = {"W", "H", "W/H", "w"})
    void cWithWHMarksBWhenOriginalRemarkIsEmpty(String c)
    {
        qualityRow("W", c, "");
        assertEquals("业主见证点", service.selectNuclearPointOptions(7L).get(0).getRemark());
    }

    @Test
    void remarksAreRowLocalAndExistingMarkerIsNotDuplicated()
    {
        form("""
                {"qualityRows":[
                  {"id":"q1","procedure":"转子检查","pointB":"W","remark":"历史备注"},
                  {"id":"q2","procedure":"转子检查","pointC":"H"},
                  {"id":"q3","procedure":"转子检查","pointB":"H","pointC":"W","annotation":"原备注；业主见证点"}]}
                """);
        assertEquals(List.of("历史备注", "原备注；业主见证点"), service.selectNuclearPointOptions(7L).stream()
                .map(SfInternalWitnessPlan::getRemark).toList());
    }

    @Test
    void onlyExcludedSourcesOrRProduceNoPointsAndNoSelectablePlanLabel()
    {
        String excluded = """
                {"processRows":[{"notificationPoint1":"W","notificationPoint2":"R"}],
                 "qualityRows":[{"pointA":"H","pointB":"R","pointC":"W"}]}
                """;
        form(excluded);
        assertTrue(service.selectNuclearPointOptions(7L).isEmpty());
        var excludedOption = option(excluded);
        var bOption = option("{\"qualityRows\":[{\"pointB\":\"H\"}]}");
        var iiOption = option("{\"processRows\":[{\"notificationPoint2\":\"W\"}]}");
        when(mapper.selectNuclearPlanOptions(anyString(), anyInt(), anyInt(), anyLong(), org.mockito.ArgumentMatchers.isNull()))
                .thenReturn(List.of(excludedOption, bOption, iiOption));

        service.selectNuclearPlanOptions("", 1, 20);

        assertEquals("无见证点", excludedOption.getMatchStatusLabel());
        assertEquals(SfInternalWitnessMatchStatus.UNMATCHED.getCode(), excludedOption.getMatchStatus());
        assertEquals(SfInternalWitnessMatchStatus.MATCHED.getCode(), bOption.getMatchStatus());
        assertEquals(SfInternalWitnessMatchStatus.MATCHED.getCode(), iiOption.getMatchStatus());
        verify(templates, never()).selectNuclearTemplatesByProductTypeAndProcess(anyString(), anyString(), anyString());
    }

    @ParameterizedTest
    @ValueSource(strings = {"7:qualityRows:q:A:unmatched:W", "7:qualityRows:q:C:unmatched:W", "7:processRows:p:I:unmatched:W"})
    void oldExcludedCandidateCannotBeSubmitted(String oldKey)
    {
        form("""
                {"processRows":[{"id":"p","desc":"广核工序","notificationPoint1":"W","notificationPoint2":"H"}],
                 "qualityRows":[{"id":"q","procedure":"中核工序","pointA":"W","pointB":"W","pointC":"W"}]}
                """);
        ServiceException error = assertThrows(ServiceException.class,
                () -> service.createFromNuclearPlans(request(oldKey), "tester", false));
        assertEquals("核电质量计划候选点已变化，请返回上一步重新选择", error.getMessage());
        verify(mapper, never()).insertInternalWitnessPlan(any());
        verify(mapper, never()).insertInternalWitnessPlans(any());
    }

    @Test
    void creationRebuildsRemarkFromLatestSourceAndPassesItToPersistence()
    {
        qualityRow("W", "", "原备注");
        SfInternalWitnessPlan preview = service.selectNuclearPointOptions(7L).get(0);
        qualityRow("W", "H", "原备注");

        assertEquals(1, service.createFromNuclearPlans(request(preview.getSourceRowKey()), "tester", false));

        ArgumentCaptor<SfInternalWitnessPlan> saved = ArgumentCaptor.forClass(SfInternalWitnessPlan.class);
        verify(mapper).insertInternalWitnessPlan(saved.capture());
        assertEquals("原备注", preview.getRemark());
        assertEquals("原备注；业主见证点", saved.getValue().getRemark());
        assertEquals(preview.getSourceRowKey(), saved.getValue().getSourceRowKey());
        assertEquals("B", saved.getValue().getSourcePointName());
    }

    @ParameterizedTest
    @ValueSource(ints = {494, 495})
    void mergedRemarkLengthIsCheckedBeforeAnyWriteWithoutTruncation(int originalLength)
    {
        qualityRow("W", "H", "备".repeat(originalLength));
        SfInternalWitnessPlan preview = service.selectNuclearPointOptions(7L).get(0);
        assertEquals(originalLength + 6, preview.getRemark().length());
        if (originalLength == 494)
        {
            assertEquals(1, service.createFromNuclearPlans(request(preview.getSourceRowKey()), "tester", false));
            ArgumentCaptor<SfInternalWitnessPlan> saved = ArgumentCaptor.forClass(SfInternalWitnessPlan.class);
            verify(mapper).insertInternalWitnessPlan(saved.capture());
            assertEquals(preview.getRemark(), saved.getValue().getRemark());
        }
        else
        {
            ServiceException error = assertThrows(ServiceException.class,
                    () -> service.createFromNuclearPlans(request(preview.getSourceRowKey()), "tester", false));
            assertEquals("备注长度不能超过500个字符", error.getMessage());
            verify(mapper, never()).insertInternalWitnessPlan(any());
            verify(mapper, never()).insertInternalWitnessPlans(any());
        }
    }

    private void form(String json)
    {
        // 完整来源计划含唯一业务工序序号，行ID仍由各用例控制。
        JSONObject form = com.alibaba.fastjson2.JSON.parseObject(json);
        int no = 0;
        for (String group : List.of("processRows", "qualityRows"))
        {
            JSONArray rows = form.getJSONArray(group);
            for (int i = 0; rows != null && i < rows.size(); i++) rows.getJSONObject(i).put("no", String.valueOf(++no));
        }
        when(mapper.selectNuclearPlanFormJson(7L)).thenReturn(form.toJSONString());
    }

    private void qualityRow(String b, String c, String remark)
    {
        JSONObject row = new JSONObject();
        row.put("id", "q"); row.put("procedure", "转子检查");
        row.put("pointA", "W"); row.put("pointB", b); row.put("pointC", c); row.put("annotation", remark);
        JSONObject root = new JSONObject();
        root.put("qualityRows", JSONArray.of(row));
        form(root.toJSONString());
    }

    private SfInternalWitnessNuclearCreateRequest request(String key)
    {
        var request = new SfInternalWitnessNuclearCreateRequest();
        request.setSourcePlanId(7L);
        request.setSourceRowKeys(List.of(key));
        request.setJobNos(List.of("J-001"));
        return request;
    }

    private SfInternalWitnessPlan option(String json)
    {
        var option = new SfInternalWitnessPlan();
        option.setSourceFormJson(json);
        return option;
    }

    private SfWitnessPointTemplate template(Long id)
    {
        var template = new SfWitnessPointTemplate();
        template.setTemplateId(id);
        template.setComponentName("转子");
        template.setPlanProcessValue("P1"); template.setPlanProcessName("标准工序");
        template.setWitnessPointValue("W1"); template.setWitnessPointName("转子检查");
        template.setWorkAreaValue("A1"); template.setWorkAreaName("转子工区");
        return template;
    }
}
