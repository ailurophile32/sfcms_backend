package com.liangyu.system.service.impl;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

import com.liangyu.common.exception.ServiceException;
import com.liangyu.system.domain.*;
import com.liangyu.system.domain.dto.SfInternalWitnessNuclearCreateRequest;
import com.liangyu.system.enums.NuclearQualityPlanStatus;
import com.liangyu.system.mapper.*;
import com.liangyu.system.service.*;
import java.sql.Date;
import java.time.LocalDate;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.transaction.annotation.Transactional;

/** 核电第二步候选、选择重建和版本批量补齐回归；不连接数据库、不启动 Spring。 */
@org.junit.jupiter.api.extension.ExtendWith(com.liangyu.system.utils.IntegrityTestSupport.class)
class SfInternalWitnessNuclearPreviewTest
{
    private SfInternalWitnessPlanServiceImpl service;
    private SfInternalWitnessPlanMapper mapper;
    private SfWitnessPointTemplateMapper templates;
    private SfSupervisionAgreementMapper agreements;
    private SfWitnessPointTemplate template;
    private SfInternalWitnessNuclearCreateRequest request;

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
        snapshot.setNuclearPlanRevision("A");
        when(mapper.selectNuclearPlanSnapshot(7L)).thenReturn(snapshot);
        when(mapper.selectNuclearPlanFormJson(7L)).thenReturn("""
                {"qualityRows":[{"id":"q","no":"1.10.2","procedure":"转子检查","pointB":"W","appRev":"文件版本2"}]}
                """);
        ReflectionTestUtils.setField(service, "internalWitnessPlanMapper", mapper);
        ReflectionTestUtils.setField(service, "nuclearQualityPlanMapper", nuclear);
        ReflectionTestUtils.setField(service, "witnessPointTemplateMapper", templates);
        ReflectionTestUtils.setField(service, "supervisionAgreementMapper", agreements);
        var dictionaries = mock(ISfDictDataService.class);
        when(dictionaries.selectDictDataByDictType(anyString())).thenAnswer(call -> {
            String type = call.getArgument(0);
            var data = new SfDictData(); data.setStatus("0");
            data.setDictValue(switch (type) { case "work_area" -> "A1"; case "plan_process" -> "P1"; default -> "W1"; });
            data.setDictLabel(switch (type) { case "work_area" -> "转子工区"; case "plan_process" -> "标准工序"; default -> "转子检查"; });
            return List.of(data);
        });
        ReflectionTestUtils.setField(service, "dictDataService", dictionaries);
        ReflectionTestUtils.setField(service, "documentArchiveService", mock(ISfDocumentArchiveService.class));
        ReflectionTestUtils.setField(service, "notificationService", mock(ISysNotificationService.class));
        ReflectionTestUtils.setField(service, "supervisionAgreementService", mock(ISfSupervisionAgreementService.class));
        var agreement = new SfSupervisionAgreement();
        agreement.setFactoryJobNoCapacity("J-001");
        agreement.setProjectName("项目");
        agreement.setProductType("核电转子");
        when(agreements.selectSupervisionAgreementsByJobNo("J-001")).thenReturn(List.of(agreement));
        template = new SfWitnessPointTemplate();
        template.setTemplateId(1L);
        template.setProductType("核电转子");
        template.setComponentName("转子");
        template.setPlanProcessValue("P1"); template.setPlanProcessName("标准工序");
        template.setWitnessPointValue("W1"); template.setWitnessPointName("转子检查");
        template.setWorkAreaValue("A1"); template.setWorkAreaName("转子工区");
        when(templates.selectNuclearTemplatesByProductTypeAndProcess("核电转子", "转子", "转子检查"))
                .thenReturn(List.of(template));
        when(mapper.insertInternalWitnessPlan(any())).thenAnswer(call -> {
            ((SfInternalWitnessPlan) call.getArgument(0)).setPlanId(100L);
            return 1;
        });
        when(mapper.insertInternalWitnessPlans(any())).thenAnswer(call -> {
            List<SfInternalWitnessPlan> rows = call.getArgument(0);
            for (int i = 0; i < rows.size(); i++) rows.get(i).setPlanId(100L + i);
            return rows;
        });
        request = new SfInternalWitnessNuclearCreateRequest();
        request.setSourcePlanId(7L);
        request.setSourceRowKeys(List.of("7:qualityRows:q:B:1:W"));
        request.setJobNos(List.of("J-001"));
    }

    @ParameterizedTest
    @ValueSource(ints = {0, 2, -2})
    void bothSourcesUseTheirOwnBaseDatesAndNaturalDayOffsets(int offset)
    {
        template.setMatchOffset(offset);
        sources(source(0, 10), source(1, 10));
        var rows = service.previewNuclearPlans(request);
        assertEquals(2, rows.size());
        assertEquals(List.of("生产调度计划", "部套件计划"), rows.stream().map(SfInternalWitnessPlan::getMatchedPlanSourceLabel).toList());
        assertEquals(Date.valueOf(LocalDate.of(2026, 11, 20).plusDays(offset)), rows.get(0).getPlannedWitnessDate());
        assertEquals(Date.valueOf(LocalDate.of(2026, 11, 10).plusDays(offset)), rows.get(1).getPlannedWitnessDate());
        assertEquals(Date.valueOf("2026-11-20"), rows.get(0).getMatchedPlanBaseDate());
        assertEquals(Date.valueOf("2026-11-10"), rows.get(1).getMatchedPlanBaseDate());
        assertEquals(offset, rows.get(0).getMatchOffset());
        assertNotEquals(rows.get(0).getCandidateKey(), rows.get(1).getCandidateKey());
        assertEquals("1.10.2", rows.get(0).getSerialNo());
        assertEquals("A", rows.get(0).getNuclearPlanRevision());
        assertEquals("文件版本2", rows.get(0).getVersion());
        assertEquals("W", rows.get(0).getSourcePointType());
        verify(mapper, times(1)).selectAgreementRelatedPlanRows("J-001");
        verify(mapper, never()).insertInternalWitnessPlans(any());
        verify(mapper, never()).insertInternalWitnessPlan(any());
    }

    @Test
    void everyMatchedDetailIsIndependentAndKeysRemainStable()
    {
        sources(source(0, 10), source(0, 11), source(1, 10));
        var first = service.previewNuclearPlans(request);
        var again = service.previewNuclearPlans(request);
        assertEquals(3, first.stream().map(SfInternalWitnessPlan::getCandidateKey).distinct().count());
        assertEquals(first.stream().map(SfInternalWitnessPlan::getCandidateKey).toList(),
                again.stream().map(SfInternalWitnessPlan::getCandidateKey).toList());
    }

    @Test
    void noPlanOrNoTemplateLeavesOneEmptyDateCandidate()
    {
        var row = service.previewNuclearPlans(request).get(0);
        assertNull(row.getMatchedPlanSourceLabel());
        assertNull(row.getPlannedWitnessDate());
        assertNull(row.getMatchedPlanBaseDate());
        assertEquals(0, row.getMatchOffset());
        when(templates.selectNuclearTemplatesByProductTypeAndProcess(anyString(), anyString(), anyString())).thenReturn(List.of());
        request.setSourceRowKeys(List.of("7:qualityRows:q:B:unmatched:W"));
        sources(source(0, 10), source(1, 10));
        var rows = service.previewNuclearPlans(request);
        assertEquals(1, rows.size());
        assertNull(rows.get(0).getMatchedPlanSourceLabel());
        assertNull(rows.get(0).getPlannedWitnessDate());
        assertNull(rows.get(0).getMatchedPlanBaseDate());
        assertNull(rows.get(0).getMatchOffset());
    }

    @Test
    void emptyBaseDateKeepsSourceAndBusinessTextMatchingIsShared()
    {
        var row = source(1, 10);
        row.setComponentName(" 转 子 ");
        row.setPlanStartDate(null);
        sources(row);
        var preview = service.previewNuclearPlans(request).get(0);
        assertEquals("部套件计划", preview.getMatchedPlanSourceLabel());
        assertNull(preview.getPlannedWitnessDate());
        assertNull(preview.getMatchedPlanBaseDate());
        row.setJobNo("J-002");
        assertNull(service.previewNuclearPlans(request).get(0).getMatchedPlanSourceLabel());
    }

    @ParameterizedTest @ValueSource(ints={0,1})
    void selectedSubsetPersistsRebuiltDateAndOriginalNuclearReference(int completionMode)
    {
        var nuclear=(SfNuclearQualityPlanMapper)ReflectionTestUtils.getField(service,"nuclearQualityPlanMapper");
        var approved=nuclear.selectNuclearQualityPlanById(7L);
        approved.setCompletionMode(completionMode);
        approved.setWorkflowInstanceId(null);
        var component = source(1, 10);
        sources(source(0, 10), component);
        var rows = service.previewNuclearPlans(request);
        request.setSelectedCandidateKeys(List.of(rows.get(1).getCandidateKey()));
        component.setPlanStartDate(Date.valueOf("2026-11-12"));
        assertEquals(1, service.createFromNuclearPlans(request, "tester", false));
        var saved = ArgumentCaptor.forClass(SfInternalWitnessPlan.class);
        verify(mapper).insertInternalWitnessPlan(saved.capture());
        assertEquals(Date.valueOf("2026-11-12"), saved.getValue().getPlannedWitnessDate());
        assertEquals(7L, saved.getValue().getSourcePlanId());
        assertEquals("7:qualityRows:q:B:1:W", saved.getValue().getSourceRowKey());
        assertEquals(0, saved.getValue().getPlanStatus());
        assertNull(saved.getValue().getWorkflowInstanceId());
    }

    @Test
    void emptyForgedAndDisappearedSelectionsRejectBeforeAnyWrite()
    {
        sources(source(0, 10));
        var valid = service.previewNuclearPlans(request).get(0).getCandidateKey();
        request.setSelectedCandidateKeys(List.of());
        assertThrows(ServiceException.class, () -> service.createFromNuclearPlans(request, "tester", false));
        request.setSelectedCandidateKeys(List.of(valid, "forged"));
        assertThrows(ServiceException.class, () -> service.createFromNuclearPlans(request, "tester", false));
        request.setSelectedCandidateKeys(List.of(valid));
        sources();
        assertThrows(ServiceException.class, () -> service.createFromNuclearPlans(request, "tester", false));
        verify(mapper, never()).insertInternalWitnessPlan(any());
        verify(mapper, never()).insertInternalWitnessPlans(any());
    }

    @Test
    void dualSourcesKeepExistingDuplicateConfirmationAndBatchSemantics()
    {
        sources(source(0, 10), source(1, 10));
        request.setSelectedCandidateKeys(service.previewNuclearPlans(request).stream().map(SfInternalWitnessPlan::getCandidateKey).toList());
        assertEquals(409, assertThrows(ServiceException.class,
                () -> service.createFromNuclearPlans(request, "tester", false)).getCode());
        verify(mapper, never()).insertInternalWitnessPlans(any());
        assertEquals(2, service.createFromNuclearPlans(request, "tester", true));
        verify(mapper).insertInternalWitnessPlans(argThat(rows -> rows.size() == 2
                && rows.get(0).getPlannedWitnessDate().equals(Date.valueOf("2026-11-20"))
                && rows.get(1).getPlannedWitnessDate().equals(Date.valueOf("2026-11-10"))));
    }

    @Test
    void legacyRequestStillCreatesOneUndatedRecordAndInvalidJobsFail()
    {
        sources(source(0, 10), source(1, 10));
        assertEquals(1, service.createFromNuclearPlans(request, "tester", false));
        verify(mapper, never()).selectAgreementRelatedPlanRows(anyString());
        verify(mapper).insertInternalWitnessPlan(argThat(row -> row.getPlannedWitnessDate() == null));
        request.setJobNos(List.of("missing"));
        assertThrows(ServiceException.class, () -> service.previewNuclearPlans(request));
        assertThrows(ServiceException.class, () -> service.previewNuclearPlans(null));
    }

    @Test
    void batchVersionLookupUsesOriginalIdsAndClearsNonNuclearValues()
    {
        var first = new SfInternalWitnessPlan(); first.setSourceType(0); first.setSourcePlanId(7L);
        var same = new SfInternalWitnessPlan(); same.setSourceType(0); same.setSourcePlanId(7L);
        var missing = new SfInternalWitnessPlan(); missing.setSourceType(0); missing.setSourcePlanId(8L);
        var manual = new SfInternalWitnessPlan(); manual.setSourceType(2); manual.setSourcePlanId(7L);
        manual.setNuclearPlanRevision("错误版本");
        var source = new SfInternalWitnessPlan(); source.setSourcePlanId(7L); source.setNuclearPlanRevision("A");
        when(mapper.selectNuclearPlanRevisions(List.of(7L, 8L))).thenReturn(List.of(source));
        ReflectionTestUtils.invokeMethod(service, "fillNuclearPlanRevisions", List.of(first, same, missing, manual));
        assertEquals("A", first.getNuclearPlanRevision());
        assertEquals("A", same.getNuclearPlanRevision());
        assertNull(missing.getNuclearPlanRevision()); assertNull(manual.getNuclearPlanRevision());
        verify(mapper, times(1)).selectNuclearPlanRevisions(List.of(7L, 8L));
    }

    @Test
    void multipleJobsHaveIndependentCandidateKeysAndOnlyOneSourceQueryPerJob()
    {
        var agreement = new SfSupervisionAgreement();
        agreement.setFactoryJobNoCapacity("J-002"); agreement.setProductType("核电转子");
        when(agreements.selectSupervisionAgreementsByJobNo("J-002")).thenReturn(List.of(agreement));
        sources(source(0, 10));
        var other = source(0, 10); other.setJobNo("J-002");
        when(mapper.selectAgreementRelatedPlanRows("J-002")).thenReturn(List.of(other));
        request.setJobNos(List.of("J-001", "J-002", "J-001"));
        var rows = service.previewNuclearPlans(request);
        assertEquals(List.of("J-001", "J-002"), rows.stream().map(SfInternalWitnessPlan::getJobNo).toList());
        assertNotEquals(rows.get(0).getCandidateKey(), rows.get(1).getCandidateKey());
        verify(mapper, times(1)).selectAgreementRelatedPlanRows("J-001");
        verify(mapper, times(1)).selectAgreementRelatedPlanRows("J-002");
    }

    @Test
    void selectedCreationRetainsRollbackForAnyException() throws Exception
    {
        var transaction = SfInternalWitnessPlanServiceImpl.class.getMethod("createFromNuclearPlans",
                SfInternalWitnessNuclearCreateRequest.class, String.class, boolean.class).getAnnotation(Transactional.class);
        assertNotNull(transaction);
        assertEquals(Exception.class, transaction.rollbackFor()[0]);
    }

    private void sources(SfInternalWitnessPlan... rows)
    {
        when(mapper.selectAgreementRelatedPlanRows("J-001")).thenReturn(List.of(rows));
    }

    private SfInternalWitnessPlan source(int type, long detailId)
    {
        var row = new SfInternalWitnessPlan();
        row.setSourcePlanId(20L); row.setSourceDetailId(detailId); row.setMatchedPlanSourceType(type);
        row.setJobNo("J-001"); row.setProductType("核电转子"); row.setWorkAreaValue("A1");
        row.setComponentName("转子"); row.setPlanProcessValue("P1");
        row.setPlanStartDate(Date.valueOf("2026-11-10")); row.setPlanFinishDate(Date.valueOf("2026-11-20"));
        return row;
    }
}
