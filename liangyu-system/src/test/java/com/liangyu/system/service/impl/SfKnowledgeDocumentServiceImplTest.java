package com.liangyu.system.service.impl;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.liangyu.common.exception.ServiceException;
import com.liangyu.system.domain.SfDictData;
import com.liangyu.system.domain.SfKnowledgeDocument;
import com.liangyu.system.domain.SfKnowledgeRevision;
import com.liangyu.system.domain.SfRcaReport;
import com.liangyu.system.domain.dto.SfKnowledgeActor;
import com.liangyu.system.domain.dto.SfKnowledgeDocumentSaveRequest;
import com.liangyu.system.domain.dto.SfKnowledgeRcaArchiveRequest;
import com.liangyu.system.enums.SfRcaStage;
import com.liangyu.system.enums.SfRcaStatus;
import com.liangyu.system.mapper.SfKnowledgeDocumentMapper;
import com.liangyu.system.mapper.SfKnowledgeRevisionMapper;
import com.liangyu.system.mapper.SfRcaReportMapper;
import com.liangyu.system.service.ISfDictDataService;
import com.liangyu.system.service.ISfKnowledgeAttachmentService;
import com.liangyu.system.service.ISysDeptService;
import com.liangyu.system.service.ISysFormCodeService;
import java.time.LocalDate;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * 知识文档一期核心规则测试。
 *
 * 功能职责：验证 RCA 知识库接缝、未来发布日期拦截和每次详情打开累计浏览次数。
 * 约束：使用模拟依赖，不连接数据库或文件系统。
 */
class SfKnowledgeDocumentServiceImplTest
{
    private SfKnowledgeDocumentServiceImpl service;
    private SfKnowledgeDocumentMapper documentMapper;
    private SfKnowledgeRevisionMapper revisionMapper;
    private ISfDictDataService dictDataService;
    private SfRcaReportMapper rcaReportMapper;
    private ISfKnowledgeAttachmentService attachmentService;
    private ISysFormCodeService formCodeService;

    @BeforeEach
    void setUp()
    {
        documentMapper = mock(SfKnowledgeDocumentMapper.class);
        revisionMapper = mock(SfKnowledgeRevisionMapper.class);
        dictDataService = mock(ISfDictDataService.class);
        rcaReportMapper = mock(SfRcaReportMapper.class);
        attachmentService = mock(ISfKnowledgeAttachmentService.class);
        formCodeService = mock(ISysFormCodeService.class);
        service = new SfKnowledgeDocumentServiceImpl(documentMapper,
                revisionMapper, attachmentService,
                dictDataService, mock(ISysDeptService.class), formCodeService,
                rcaReportMapper);
    }

    @Test
    void exposesEnabledRcaDocumentTypeAfterRcaModuleExists()
    {
        when(dictDataService.selectDictDataByDictType("knowledge_document_type"))
                .thenReturn(List.of(dict("RCA案例", "0")));
        when(dictDataService.selectDictDataByDictType("work_area"))
                .thenReturn(List.of(dict("临港工区", "6")));
        when(dictDataService.selectDictDataByDictType("witness_point"))
                .thenReturn(List.of(dict("H点", "18")));

        var meta = service.selectKnowledgeMeta();

        assertTrue((Boolean) meta.get("rcaAvailable"));
        assertEquals(List.of(dict("RCA案例", "0")), meta.get("documentTypes"));
        assertEquals(List.of(dict("临港工区", "6")), meta.get("workAreas"));
        assertEquals(List.of(dict("H点", "18")), meta.get("witnessPoints"));
    }

    @Test
    void rejectsUnknownKnowledgeDictionaryValuesBeforeWritingDocument()
    {
        when(dictDataService.selectDictDataByDictType("knowledge_document_type"))
                .thenReturn(List.of(dict("技术文件", "1")));
        when(dictDataService.selectDictDataByDictType("work_area"))
                .thenReturn(List.of(dict("临港工区", "6")));
        when(dictDataService.selectDictDataByDictType("witness_point"))
                .thenReturn(List.of(dict("H点", "18")));
        SfKnowledgeDocumentSaveRequest request = validRequest("1", LocalDate.now());
        request.setWorkArea("不存在的工区");
        request.setWitnessPoint("18");

        ServiceException exception = assertThrows(ServiceException.class,
                () -> service.createKnowledgeDocument(request, actor()));

        assertEquals("工区不存在或已停用", exception.getMessage());
        verify(documentMapper, times(0)).insertKnowledgeDocument(any());
    }

    @Test
    void rejectsUnknownWitnessPointBeforeWritingDocument()
    {
        when(dictDataService.selectDictDataByDictType("knowledge_document_type"))
                .thenReturn(List.of(dict("技术文件", "1")));
        when(dictDataService.selectDictDataByDictType("work_area"))
                .thenReturn(List.of(dict("临港工区", "6")));
        when(dictDataService.selectDictDataByDictType("witness_point"))
                .thenReturn(List.of(dict("H点", "18")));
        SfKnowledgeDocumentSaveRequest request = validRequest("1", LocalDate.now());
        request.setWorkArea("6");
        request.setWitnessPoint("不存在的见证点");

        ServiceException exception = assertThrows(ServiceException.class,
                () -> service.createKnowledgeDocument(request, actor()));

        assertEquals("见证点不存在或已停用", exception.getMessage());
        verify(documentMapper, times(0)).insertKnowledgeDocument(any());
    }

    @Test
    void keepsUnchangedDictionaryValuesAfterItemsAreDisabled()
    {
        SfKnowledgeDocument current = new SfKnowledgeDocument();
        current.setDocumentId(7L);
        current.setDocumentNo("KB-2026-00007");
        current.setCurrentRevisionNo(1);
        current.setViewCount(0L);
        current.setWitnessPoint("18");
        current.setWorkArea("6");
        when(documentMapper.selectKnowledgeDocumentByIdForUpdate(7L)).thenReturn(current);
        when(documentMapper.selectKnowledgeDocumentById(7L)).thenReturn(current);
        when(documentMapper.updateKnowledgeDocument(any(), any())).thenReturn(1);
        when(documentMapper.selectDocumentTags(7L)).thenReturn(List.of());
        when(attachmentService.replaceCurrentAttachments(any(), any(), any())).thenReturn(List.of());
        when(attachmentService.selectCurrentAttachments(7L)).thenReturn(List.of());
        when(dictDataService.selectDictDataByDictType("knowledge_document_type"))
                .thenReturn(List.of(dict("技术文件", "1")));
        when(dictDataService.selectDictDataByDictType("work_area")).thenReturn(List.of());
        when(dictDataService.selectDictDataByDictType("witness_point")).thenReturn(List.of());
        SfKnowledgeRevision revision = new SfKnowledgeRevision();
        revision.setSnapshotJson("{}");
        when(revisionMapper.selectKnowledgeRevision(7L, 1)).thenReturn(revision);
        SfKnowledgeDocumentSaveRequest request = validRequest("1", LocalDate.now());
        request.setDocumentId(7L);
        request.setExpectedRevisionNo(1);
        request.setWitnessPoint("18");
        request.setWorkArea("6");

        service.updateKnowledgeDocument(request, actor());

        verify(documentMapper).updateKnowledgeDocument(any(), any());
    }

    @Test
    void keepsWhitelistedListSortBeforeMapperQuery()
    {
        SfKnowledgeDocument query = new SfKnowledgeDocument();
        query.setSortField("title");
        query.setSortOrder("ascend");
        when(documentMapper.selectKnowledgeDocumentList(query)).thenReturn(List.of());

        service.selectKnowledgeDocumentList(query);

        assertEquals("title", query.getSortField());
        assertEquals("ascend", query.getSortOrder());
        verify(documentMapper).selectKnowledgeDocumentList(query);
    }

    @Test
    void dropsUnknownListSortAndKeepsExistingSortMode()
    {
        SfKnowledgeDocument query = new SfKnowledgeDocument();
        query.setSortField("title desc");
        query.setSortOrder("ascend");
        query.setSortMode("hot");
        when(documentMapper.selectKnowledgeDocumentList(query)).thenReturn(List.of());

        service.selectKnowledgeDocumentList(query);

        assertEquals(null, query.getSortField());
        assertEquals(null, query.getSortOrder());
        assertEquals("hot", query.getSortMode());
    }

    @Test
    void rejectsFuturePublishDateBeforeWritingDocument()
    {
        ServiceException exception = assertThrows(ServiceException.class,
                () -> service.createKnowledgeDocument(validRequest("1", LocalDate.now().plusDays(1)), actor()));

        assertEquals("发布日期不能晚于今天", exception.getMessage());
        verify(documentMapper, times(0)).insertKnowledgeDocument(any());
    }

    @Test
    void requiresClosedRcaSourceForRcaKnowledgeDocument()
    {
        when(dictDataService.selectDictDataByDictType("knowledge_document_type"))
                .thenReturn(List.of(dict("RCA案例", "0")));

        ServiceException exception = assertThrows(ServiceException.class,
                () -> service.createKnowledgeDocument(validRequest("0", LocalDate.now()), actor()));

        assertEquals("请选择关联的已关闭 RCA", exception.getMessage());
    }

    @Test
    void rejectsRcaSourceBeforeWorkflowCompletion()
    {
        when(dictDataService.selectDictDataByDictType("knowledge_document_type"))
                .thenReturn(List.of(dict("RCA案例", "0")));
        SfRcaReport processing = new SfRcaReport();
        processing.setReportId(9L);
        processing.setStatus(SfRcaStatus.PROCESSING.getCode());
        processing.setStage(SfRcaStage.CLOSE_VERIFY.getCode());
        when(rcaReportMapper.selectRcaReportById(9L)).thenReturn(processing);
        SfKnowledgeDocumentSaveRequest request = validRequest("0", LocalDate.now());
        request.setRcaReportId(9L);

        ServiceException exception = assertThrows(ServiceException.class,
                () -> service.createKnowledgeDocument(request, actor()));

        assertEquals("关联 RCA 不存在、未关闭或流程尚未完成", exception.getMessage());
        verify(documentMapper, times(0)).insertKnowledgeDocument(any());
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(strings = {"6", " 6 ", ""})
    void createsRcaKnowledgeDocumentFromClosedSourceSnapshot(String workArea)
    {
        when(dictDataService.selectDictDataByDictType("knowledge_document_type"))
                .thenReturn(List.of(dict("RCA案例", "0")));
        SfRcaReport closed = new SfRcaReport();
        closed.setReportId(9L);
        closed.setReportNo("RCA-2026-009");
        closed.setNcrNo("NCR-009");
        closed.setProductType("发电机");
        closed.setJobNo("JOB-009");
        closed.setWitnessPointName("H点");
        closed.setComponentName("定子");
        closed.setStatus(SfRcaStatus.CLOSED.getCode());
        closed.setStage(SfRcaStage.COMPLETED.getCode());
        when(rcaReportMapper.selectRcaReportById(9L)).thenReturn(closed);
        when(dictDataService.selectDictDataByDictType("work_area"))
                .thenReturn(List.of(dict("临港工区", "6")));
        when(formCodeService.nextCode(any(), any())).thenReturn("KB-2026-00009");
        when(attachmentService.replaceCurrentAttachments(any(), any(), any())).thenReturn(List.of());
        when(attachmentService.selectCurrentAttachments(99L)).thenReturn(List.of());
        AtomicReference<SfKnowledgeDocument> stored = new AtomicReference<>();
        when(documentMapper.insertKnowledgeDocument(any())).thenAnswer(invocation -> {
            SfKnowledgeDocument document = invocation.getArgument(0);
            document.setDocumentId(99L);
            stored.set(document);
            return 1;
        });
        when(documentMapper.selectKnowledgeDocumentById(99L)).thenAnswer(invocation -> stored.get());
        when(documentMapper.selectDocumentTags(99L)).thenReturn(List.of());
        SfKnowledgeDocumentSaveRequest request = validRequest("0", LocalDate.now());
        request.setRcaReportId(9L);
        request.setWorkArea(workArea);

        SfKnowledgeDocument created = service.createKnowledgeDocument(request, actor());

        assertEquals(9L, created.getRcaReportId());
        assertEquals("RCA-2026-009", created.getRcaNo());
        assertEquals("NCR-009", created.getNcrNo());
        assertEquals("已关闭", created.getRcaStatus());
        assertEquals("发电机", created.getProductType());
        assertEquals("JOB-009", created.getJobNo());
        assertEquals("H点", created.getWitnessPoint());
        assertEquals("定子", created.getComponentName());
        assertEquals(workArea == null || workArea.isBlank() ? null : "6", created.getWorkArea());
        verify(revisionMapper).insertKnowledgeRevision(org.mockito.ArgumentMatchers.argThat(revision ->
                java.util.Objects.equals(created.getWorkArea(),
                        com.alibaba.fastjson2.JSON.parseObject(revision.getSnapshotJson()).getString("workArea"))));
    }

    @Test
    void rejectsUnknownWorkAreaForNewRcaDocument()
    {
        when(dictDataService.selectDictDataByDictType("knowledge_document_type"))
                .thenReturn(List.of(dict("RCA案例", "0")));
        when(dictDataService.selectDictDataByDictType("work_area"))
                .thenReturn(List.of(dict("临港工区", "6")));
        SfRcaReport closed = new SfRcaReport();
        closed.setReportId(9L);
        closed.setStatus(SfRcaStatus.CLOSED.getCode());
        closed.setStage(SfRcaStage.COMPLETED.getCode());
        when(rcaReportMapper.selectRcaReportById(9L)).thenReturn(closed);
        SfKnowledgeDocumentSaveRequest request = validRequest("0", LocalDate.now());
        request.setRcaReportId(9L);
        request.setWorkArea("不存在的工区");

        ServiceException exception = assertThrows(ServiceException.class,
                () -> service.createKnowledgeDocument(request, actor()));

        assertEquals("工区不存在或已停用", exception.getMessage());
        verify(documentMapper, times(0)).insertKnowledgeDocument(any());
    }

    @Test
    void archivesExistingRcaDocumentWithoutCreatingDuplicate()
    {
        when(dictDataService.selectDictDataByDictType("knowledge_document_type"))
                .thenReturn(List.of(dict("RCA案例", "0")));
        SfRcaReport processing = new SfRcaReport();
        processing.setReportId(9L);
        processing.setReportNo("RCA-NEW-087");
        processing.setNcrNo("NCR-GEN-2024-0088");
        processing.setProductType("发电机");
        processing.setJobNo("PSJH-2026-001");
        processing.setWitnessPointName("H点 18");
        processing.setComponentName("定子绕组");
        processing.setProblemDescription("局放测试值高于工艺控制要求");
        processing.setStatus(SfRcaStatus.PROCESSING.getCode());
        processing.setStage(SfRcaStage.PROBLEM.getCode());
        when(rcaReportMapper.selectRcaReportByIdForUpdate(9L)).thenReturn(processing);
        SfKnowledgeDocument existing = new SfKnowledgeDocument();
        existing.setDocumentId(77L);
        existing.setDocumentNo("KB-2026-00077");
        existing.setCurrentRevisionNo(3);
        existing.setViewCount(5L);
        existing.setAuthorId(2L);
        existing.setAuthorName("原作者");
        existing.setRcaReportId(9L);
        when(documentMapper.selectKnowledgeDocumentByRcaReportIdForUpdate(9L)).thenReturn(existing);
        when(documentMapper.selectKnowledgeDocumentById(77L)).thenAnswer(invocation -> existing);
        when(documentMapper.selectDocumentTags(77L)).thenReturn(List.of("RCA-NEW-087", "发电机"));
        when(attachmentService.selectCurrentAttachments(77L)).thenReturn(List.of());
        when(attachmentService.replaceCurrentAttachments(77L, List.of(), actor())).thenReturn(List.of());
        when(documentMapper.updateKnowledgeDocument(any(), any())).thenAnswer(invocation -> {
            SfKnowledgeDocument updated = invocation.getArgument(0);
            existing.setTitle(updated.getTitle());
            existing.setSummary(updated.getSummary());
            existing.setContent(updated.getContent());
            existing.setRcaNo(updated.getRcaNo());
            existing.setNcrNo(updated.getNcrNo());
            existing.setProductType(updated.getProductType());
            existing.setJobNo(updated.getJobNo());
            existing.setWitnessPoint(updated.getWitnessPoint());
            existing.setComponentName(updated.getComponentName());
            existing.setCurrentRevisionNo(updated.getCurrentRevisionNo());
            return 1;
        });
        SfKnowledgeRevision previousRevision = new SfKnowledgeRevision();
        previousRevision.setSnapshotJson("{}");
        when(revisionMapper.selectKnowledgeRevision(77L, 3)).thenReturn(previousRevision);
        SfKnowledgeRcaArchiveRequest request = new SfKnowledgeRcaArchiveRequest();
        request.setRcaReportId(9L);
        request.setTitle("发电机 RCA（进行中）");
        request.setNcrNo("NCR-GEN-2024-0088");
        request.setSummary("归档摘要");
        request.setTags(List.of("RCA-NEW-087", "发电机"));

        SfKnowledgeDocument archived = service.archiveRcaDocument(request, actor());

        verify(documentMapper, times(0)).insertKnowledgeDocument(any());
        assertEquals(77L, archived.getDocumentId());
        assertEquals(4, archived.getCurrentRevisionNo());
        assertEquals("局放测试值高于工艺控制要求", archived.getContent());
        assertEquals("RCA-NEW-087", archived.getRcaNo());
        assertEquals("NCR-GEN-2024-0088", archived.getNcrNo());
    }

    @Test
    void countsEverySuccessfulDetailOpenWithoutDailyDeduplication()
    {
        SfKnowledgeDocument document = new SfKnowledgeDocument();
        document.setDocumentId(7L);
        document.setViewCount(3L);
        when(documentMapper.selectKnowledgeDocumentById(7L)).thenReturn(document);
        when(documentMapper.incrementViewCount(7L)).thenReturn(1);

        service.selectKnowledgeDocumentById(7L, true);
        service.selectKnowledgeDocumentById(7L, true);

        verify(documentMapper, times(2)).incrementViewCount(7L);
        assertEquals(5L, document.getViewCount());
    }

    private SfKnowledgeDocumentSaveRequest validRequest(String type, LocalDate publishDate)
    {
        SfKnowledgeDocumentSaveRequest request = new SfKnowledgeDocumentSaveRequest();
        request.setTitle("测试知识文档");
        request.setDocumentTypeValue(type);
        request.setBusinessVersion("V1.0");
        request.setPublishDate(publishDate);
        request.setSummary("摘要");
        request.setTags(List.of());
        request.setAttachmentIds(List.of());
        return request;
    }

    private SfKnowledgeActor actor()
    {
        return new SfKnowledgeActor(1L, "tester", "测试用户");
    }

    private SfDictData dict(String label, String value)
    {
        SfDictData data = new SfDictData();
        data.setDictLabel(label);
        data.setDictValue(value);
        return data;
    }
}
