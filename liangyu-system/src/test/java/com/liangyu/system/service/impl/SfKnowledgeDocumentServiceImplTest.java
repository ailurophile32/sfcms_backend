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
import com.liangyu.system.domain.SfRcaReport;
import com.liangyu.system.domain.dto.SfKnowledgeActor;
import com.liangyu.system.domain.dto.SfKnowledgeDocumentSaveRequest;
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
    private ISfDictDataService dictDataService;
    private SfRcaReportMapper rcaReportMapper;
    private ISfKnowledgeAttachmentService attachmentService;
    private ISysFormCodeService formCodeService;

    @BeforeEach
    void setUp()
    {
        documentMapper = mock(SfKnowledgeDocumentMapper.class);
        dictDataService = mock(ISfDictDataService.class);
        rcaReportMapper = mock(SfRcaReportMapper.class);
        attachmentService = mock(ISfKnowledgeAttachmentService.class);
        formCodeService = mock(ISysFormCodeService.class);
        service = new SfKnowledgeDocumentServiceImpl(documentMapper,
                mock(SfKnowledgeRevisionMapper.class), attachmentService,
                dictDataService, mock(ISysDeptService.class), formCodeService,
                rcaReportMapper);
    }

    @Test
    void exposesEnabledRcaDocumentTypeAfterRcaModuleExists()
    {
        when(dictDataService.selectDictDataByDictType("knowledge_document_type"))
                .thenReturn(List.of(dict("RCA案例", "0")));

        var meta = service.selectKnowledgeMeta();

        assertTrue((Boolean) meta.get("rcaAvailable"));
        assertEquals(List.of(dict("RCA案例", "0")), meta.get("documentTypes"));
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

    @Test
    void createsRcaKnowledgeDocumentFromClosedSourceSnapshot()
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

        SfKnowledgeDocument created = service.createKnowledgeDocument(request, actor());

        assertEquals(9L, created.getRcaReportId());
        assertEquals("RCA-2026-009", created.getRcaNo());
        assertEquals("NCR-009", created.getNcrNo());
        assertEquals("已关闭", created.getRcaStatus());
        assertEquals("发电机", created.getProductType());
        assertEquals("JOB-009", created.getJobNo());
        assertEquals("H点", created.getWitnessPoint());
        assertEquals("定子", created.getComponentName());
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
