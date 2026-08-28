package com.liangyu.system.service.impl;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.liangyu.common.exception.ServiceException;
import com.liangyu.system.domain.SfDictData;
import com.liangyu.system.domain.SfKnowledgeDocument;
import com.liangyu.system.domain.dto.SfKnowledgeActor;
import com.liangyu.system.domain.dto.SfKnowledgeDocumentSaveRequest;
import com.liangyu.system.mapper.SfKnowledgeDocumentMapper;
import com.liangyu.system.mapper.SfKnowledgeRevisionMapper;
import com.liangyu.system.service.ISfDictDataService;
import com.liangyu.system.service.ISfKnowledgeAttachmentService;
import com.liangyu.system.service.ISysDeptService;
import com.liangyu.system.service.ISysFormCodeService;
import java.time.LocalDate;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * 知识文档一期核心规则测试。
 *
 * 功能职责：验证 RCA 暂缓边界、未来发布日期拦截和每次详情打开累计浏览次数。
 * 约束：使用模拟依赖，不连接数据库或文件系统。
 */
class SfKnowledgeDocumentServiceImplTest
{
    private SfKnowledgeDocumentServiceImpl service;
    private SfKnowledgeDocumentMapper documentMapper;
    private ISfDictDataService dictDataService;

    @BeforeEach
    void setUp()
    {
        documentMapper = mock(SfKnowledgeDocumentMapper.class);
        dictDataService = mock(ISfDictDataService.class);
        service = new SfKnowledgeDocumentServiceImpl(documentMapper,
                mock(SfKnowledgeRevisionMapper.class), mock(ISfKnowledgeAttachmentService.class),
                dictDataService, mock(ISysDeptService.class), mock(ISysFormCodeService.class));
    }

    @Test
    void rejectsRcaDocumentUntilRcaModuleExists()
    {
        when(dictDataService.selectDictDataByDictType("knowledge_document_type"))
                .thenReturn(List.of(dict("RCA案例", "0")));

        ServiceException exception = assertThrows(ServiceException.class,
                () -> service.createKnowledgeDocument(validRequest("0", LocalDate.now()), actor()));

        assertEquals("RCA 菜单尚未实现，暂不能创建 RCA 案例", exception.getMessage());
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
