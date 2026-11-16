package com.liangyu.system.service.impl;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.lang.reflect.Field;
import java.nio.ByteBuffer;
import java.nio.channels.SeekableByteChannel;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.aop.framework.ProxyFactory;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.annotation.AnnotationTransactionAttributeSource;
import org.springframework.transaction.interceptor.TransactionInterceptor;
import org.springframework.transaction.support.AbstractPlatformTransactionManager;
import org.springframework.transaction.support.DefaultTransactionStatus;
import com.alibaba.fastjson2.JSON;
import com.alibaba.fastjson2.JSONArray;
import com.alibaba.fastjson2.JSONObject;
import com.liangyu.common.config.LiangYuConfig;
import com.liangyu.common.exception.ServiceException;
import com.liangyu.system.domain.SfDqtUploadRecord;
import com.liangyu.system.domain.SfWorkContact;
import com.liangyu.system.domain.vo.SfDqtUploadIgnoreRequest;
import com.liangyu.system.domain.vo.SfDqtUploadLinkRequest;
import com.liangyu.system.domain.vo.SfWorkContactCandidate;
import com.liangyu.system.mapper.SfDqtUploadRecordMapper;
import com.liangyu.system.mapper.SfWorkContactMapper;
import com.liangyu.system.service.ISfDqtUploadRecordService;
import com.liangyu.system.service.ISfWorkContactService;

/**
 * 电气通上传记录服务测试。
 *
 * 功能职责：验证手工登记待处理记录、主文档边界和待处理编辑权限。
 * 输入：来源文本、主文档元数据及当前 CMS 用户身份。
 * 输出：待处理记录或可修正的业务异常。
 * 约束：不连接数据库，测试仅通过公共 Service 接口观察行为。
 */
class SfDqtUploadRecordServiceImplTest
{
    private SfDqtUploadRecordServiceImpl service;

    private SfDqtUploadRecordMapper mapper;

    private SfWorkContactMapper workContactMapper;

    private ISfWorkContactService workContactService;

    @TempDir
    private Path tempDir;

    @BeforeEach
    void setUp() throws Exception
    {
        service = new SfDqtUploadRecordServiceImpl();
        mapper = org.mockito.Mockito.mock(SfDqtUploadRecordMapper.class);
        Field field = SfDqtUploadRecordServiceImpl.class.getDeclaredField("uploadRecordMapper");
        field.setAccessible(true);
        field.set(service, mapper);
        workContactMapper = org.mockito.Mockito.mock(SfWorkContactMapper.class);
        Field workContactMapperField = SfDqtUploadRecordServiceImpl.class.getDeclaredField("workContactMapper");
        workContactMapperField.setAccessible(true);
        workContactMapperField.set(service, workContactMapper);
        workContactService = org.mockito.Mockito.mock(ISfWorkContactService.class);
        Field workContactField = SfDqtUploadRecordServiceImpl.class.getDeclaredField("workContactService");
        workContactField.setAccessible(true);
        workContactField.set(service, workContactService);
        // 待办同步属于通知域的副作用，此处只验证上传记录业务，用 mock 隔离。
        Field notificationField = SfDqtUploadRecordServiceImpl.class.getDeclaredField("notificationService");
        notificationField.setAccessible(true);
        notificationField.set(service, org.mockito.Mockito.mock(com.liangyu.system.service.ISysNotificationService.class));
        new LiangYuConfig().setProfile(tempDir.toString());
        Path mainDocument = tempDir.resolve("upload/2026/07/25/a.pdf");
        Files.createDirectories(mainDocument.getParent());
        Files.write(mainDocument, new byte[] { 1, 2, 3, 4 });
    }

    @Test
    void registersManualUploadAsPendingWithUploaderSnapshot()
    {
        SfDqtUploadRecord record = validRecord();
        when(mapper.insertUploadRecord(any(SfDqtUploadRecord.class))).thenReturn(1);

        assertEquals(1, service.addPending(record, 7L, "tester", "张工"));
        assertEquals(0, record.getProcessStatus());
        assertEquals(7L, record.getUploaderUserId());
        assertEquals("张工", record.getUploaderName());
        verify(mapper).insertUploadRecord(record);
    }

    @Test
    void requiresExactlyOneSupportedMainDocument()
    {
        SfDqtUploadRecord missing = validRecord();
        missing.setMainDocumentJson("");
        ServiceException missingError = assertThrows(ServiceException.class,
                () -> service.addPending(missing, 7L, "tester", "张工"));
        assertEquals("请上传联系单主文档", missingError.getMessage());

        SfDqtUploadRecord unsupported = validRecord();
        unsupported.setMainDocumentJson(
                "{\"name\":\"联系单.xlsx\",\"fileName\":\"/profile/upload/2026/07/25/a.xlsx\",\"size\":1024}");
        ServiceException typeError = assertThrows(ServiceException.class,
                () -> service.addPending(unsupported, 7L, "tester", "张工"));
        assertEquals("联系单主文档仅支持 Word、PDF 或图片", typeError.getMessage());
    }

    @Test
    void storesOnlyTrustedServerMainDocumentMetadata()
    {
        SfDqtUploadRecord record = validRecord();
        record.setMainDocumentJson(
                "{\"name\":\"联系单.pdf\",\"fileName\":\"/profile/upload/2026/07/25/a.pdf\",\"size\":1024,"
                        + "\"url\":\"javascript:alert(1)\",\"extra\":\"x\"}");
        when(mapper.insertUploadRecord(any(SfDqtUploadRecord.class))).thenReturn(1);

        service.addPending(record, 7L, "tester", "张工");

        JSONObject stored = JSON.parseObject(record.getMainDocumentJson());
        assertEquals("联系单.pdf", stored.getString("name"));
        assertEquals("/profile/upload/2026/07/25/a.pdf", stored.getString("fileName"));
        assertEquals(4L, stored.getLongValue("size"));
        assertFalse(stored.containsKey("url"));
        assertFalse(stored.containsKey("extra"));
    }

    @Test
    void rejectsMissingOrOutsideMainDocument()
    {
        SfDqtUploadRecord missing = validRecord();
        missing.setMainDocumentJson(
                "{\"name\":\"缺失.pdf\",\"fileName\":\"/profile/upload/missing.pdf\",\"size\":1}");
        ServiceException missingError = assertThrows(ServiceException.class,
                () -> service.addPending(missing, 7L, "tester", "张工"));
        assertEquals("联系单主文档服务器文件不存在或路径非法", missingError.getMessage());

        SfDqtUploadRecord outside = validRecord();
        outside.setMainDocumentJson(
                "{\"name\":\"越界.pdf\",\"fileName\":\"/profile/upload/../outside.pdf\",\"size\":1}");
        ServiceException outsideError = assertThrows(ServiceException.class,
                () -> service.addPending(outside, 7L, "tester", "张工"));
        assertEquals("联系单主文档信息不合法", outsideError.getMessage());
    }

    @Test
    void rejectsOversizedServerFileEvenWhenClientSizeIsForged() throws Exception
    {
        Path oversized = tempDir.resolve("upload/oversized.pdf");
        try (SeekableByteChannel channel = Files.newByteChannel(oversized,
                StandardOpenOption.CREATE, StandardOpenOption.WRITE))
        {
            channel.position(10 * 1024 * 1024L);
            channel.write(ByteBuffer.wrap(new byte[] { 0 }));
        }
        SfDqtUploadRecord record = validRecord();
        record.setMainDocumentJson(
                "{\"name\":\"超大.pdf\",\"fileName\":\"/profile/upload/oversized.pdf\",\"size\":1}");

        ServiceException error = assertThrows(ServiceException.class,
                () -> service.addPending(record, 7L, "tester", "张工"));

        assertEquals("联系单主文档大小不能超过10MB", error.getMessage());
    }

    @Test
    void onlyUploaderOrHandlerCanEditPendingRecord()
    {
        SfDqtUploadRecord existing = validRecord();
        existing.setUploadId(10L);
        existing.setUploaderUserId(7L);
        existing.setUploaderName("张工");
        existing.setProcessStatus(0);
        existing.setRevision(2);
        when(mapper.selectUploadRecordByIdForUpdate(10L)).thenReturn(existing);

        SfDqtUploadRecord input = validRecord();
        input.setUploadId(10L);
        input.setRevision(2);
        ServiceException error = assertThrows(ServiceException.class,
                () -> service.updatePending(input, 8L, "other", false));
        assertEquals("仅上传人或处理专员可以编辑待处理记录", error.getMessage());

        when(mapper.updateUploadRecord(any(SfDqtUploadRecord.class))).thenReturn(1);
        assertEquals(1, service.updatePending(input, 8L, "handler", true));
        verify(mapper).updateUploadRecord(input);
    }

    @Test
    void uploaderCanEditOwnPendingRecordWithoutHandlerRole()
    {
        SfDqtUploadRecord existing = validRecord();
        existing.setUploadId(10L);
        existing.setUploaderUserId(7L);
        existing.setUploaderName("张工");
        existing.setProcessStatus(0);
        existing.setRevision(2);
        when(mapper.selectUploadRecordByIdForUpdate(10L)).thenReturn(existing);
        when(mapper.updateUploadRecord(any(SfDqtUploadRecord.class))).thenReturn(1);

        SfDqtUploadRecord input = validRecord();
        input.setUploadId(10L);
        input.setRevision(2);

        assertEquals(1, service.updatePending(input, 7L, "tester", false));
        verify(mapper).updateUploadRecord(input);
    }

    @Test
    void queriesProjectOptionsByCurrentSupervisorIdAndName()
    {
        when(mapper.selectSupervisorProjectOptions(7L, "何渊宏", null, 0L, 50)).thenReturn(List.of());

        service.selectSupervisorProjectOptions(7L, " 何渊宏 ", false, null, " ", 1, 50);

        verify(mapper).selectSupervisorProjectOptions(7L, "何渊宏", null, 0L, 50);
    }

    @Test
    void handlerQueriesProjectOptionsByOriginalUploaderIdentity()
    {
        SfDqtUploadRecord existing = pendingSource(10L, 0);
        existing.setUploaderUserId(7L);
        existing.setUploaderName("何渊宏");
        when(mapper.selectUploadRecordById(10L)).thenReturn(existing);
        when(mapper.selectSupervisorProjectOptions(7L, "何渊宏", null, 0L, 50)).thenReturn(List.of());

        service.selectSupervisorProjectOptions(1L, "处理专员", true, 10L, null, 1, 50);

        verify(mapper).selectSupervisorProjectOptions(7L, "何渊宏", null, 0L, 50);
    }

    @Test
    void processedRecordIsReadOnly()
    {
        SfDqtUploadRecord existing = validRecord();
        existing.setUploadId(10L);
        existing.setUploaderUserId(7L);
        existing.setProcessStatus(1);
        existing.setRevision(0);
        when(mapper.selectUploadRecordByIdForUpdate(10L)).thenReturn(existing);

        SfDqtUploadRecord input = validRecord();
        input.setUploadId(10L);
        input.setRevision(0);
        ServiceException error = assertThrows(ServiceException.class,
                () -> service.updatePending(input, 7L, "tester", false));
        assertEquals("已处理的电气通上传记录不允许修改", error.getMessage());
    }

    @Test
    void createsDraftFromPendingUploadAndRecordsRetainedSourceDocument()
    {
        SfDqtUploadRecord source = pendingSource(10L, 2);
        when(mapper.selectUploadRecordByIdForUpdate(10L)).thenReturn(source);
        when(mapper.insertContactSource(eq(10L), eq(88L), eq(1), eq("handler"), eq("RETAINED"),
                anyString(), anyString(), eq(1L))).thenReturn(1);
        when(workContactMapper.updateFeedbackAttachmentJson(anyLong(), anyString(), anyString())).thenReturn(1);
        when(mapper.markCreatedInternalDraft(10L, 2, 1, 0, "handler")).thenReturn(1);
        when(workContactService.addDraft(any(SfWorkContact.class), anyString(), any())).thenAnswer(invocation -> {
            SfWorkContact contact = invocation.getArgument(0);
            contact.setContactId(88L);
            contact.setContactNo("GZLX-20260725-0001");
            return 1;
        });
        SfWorkContact draft = validDraft();
        draft.setFeedbackAttachmentJson("[{\"name\":\"a.pdf\",\"fileName\":\"/profile/upload/2026/07/25/a.pdf\"}]");

        SfWorkContact created = service.createInternalDraft(10L, 2, draft, "handler", 1L);

        assertEquals(88L, created.getContactId());
        assertEquals("GZLX-20260725-0001", created.getContactNo());
        JSONArray attachments = JSON.parseArray(created.getFeedbackAttachmentJson());
        assertEquals(1, attachments.size());
        assertEquals("/profile/upload/2026/07/25/a.pdf",
                attachments.getJSONObject(0).getString("fileName"));
        verify(mapper).insertContactSource(eq(10L), eq(88L), eq(1), eq("handler"), eq("RETAINED"),
                anyString(), anyString(), eq(1L));
        verify(mapper).markCreatedInternalDraft(10L, 2, 1, 0, "handler");
    }

    @Test
    void rejectsProcessedOrStaleUploadBeforeCreatingDraft()
    {
        SfDqtUploadRecord processed = pendingSource(10L, 2);
        processed.setProcessStatus(1);
        when(mapper.selectUploadRecordByIdForUpdate(10L)).thenReturn(processed);

        ServiceException processedError = assertThrows(ServiceException.class,
                () -> service.createInternalDraft(10L, 2, validDraft(), "handler", 1L));
        assertEquals("电气通上传记录已处理，请刷新后重试", processedError.getMessage());
        verify(workContactService, never()).addDraft(any(), anyString(), any());

        SfDqtUploadRecord stale = pendingSource(11L, 3);
        when(mapper.selectUploadRecordByIdForUpdate(11L)).thenReturn(stale);
        ServiceException staleError = assertThrows(ServiceException.class,
                () -> service.createInternalDraft(11L, 2, validDraft(), "handler", 1L));
        assertEquals("电气通上传记录已被更新，请刷新后重试", staleError.getMessage());
    }

    @Test
    void uniqueSourceRelationRejectsDuplicateCreation()
    {
        when(mapper.selectUploadRecordByIdForUpdate(10L)).thenReturn(pendingSource(10L, 0));
        when(workContactMapper.updateFeedbackAttachmentJson(anyLong(), anyString(), anyString())).thenReturn(1);
        when(workContactService.addDraft(any(SfWorkContact.class), anyString(), any())).thenAnswer(invocation -> {
            SfWorkContact contact = invocation.getArgument(0);
            contact.setContactId(88L);
            return 1;
        });
        when(mapper.insertContactSource(anyLong(), anyLong(), anyInt(), anyString(), any(), any(), any(), any()))
                .thenThrow(new DuplicateKeyException("uk active_upload_id"));

        ServiceException error = assertThrows(ServiceException.class,
                () -> service.createInternalDraft(10L, 0, validDraft(), "handler", 1L));

        assertEquals("电气通上传记录已处理，请刷新后重试", error.getMessage());
        verify(mapper, never()).markCreatedInternalDraft(anyLong(), anyInt(), anyInt(), anyInt(), anyString());
    }

    @Test
    void relationFailureRollsBackDraftCreationTransaction() throws Exception
    {
        when(mapper.selectUploadRecordByIdForUpdate(10L)).thenReturn(pendingSource(10L, 0));
        when(workContactMapper.updateFeedbackAttachmentJson(anyLong(), anyString(), anyString())).thenReturn(1);
        when(mapper.insertContactSource(eq(10L), eq(88L), eq(1), eq("handler"), anyString(), anyString(), anyString(), eq(1L))).thenReturn(0);
        when(workContactService.addDraft(any(SfWorkContact.class), anyString(), any())).thenAnswer(invocation -> {
            SfWorkContact contact = invocation.getArgument(0);
            contact.setContactId(88L);
            return 1;
        });
        RecordingTransactionManager transactionManager = new RecordingTransactionManager();
        TransactionInterceptor interceptor = new TransactionInterceptor();
        interceptor.setTransactionManager(transactionManager);
        interceptor.setTransactionAttributeSource(new AnnotationTransactionAttributeSource());
        ProxyFactory proxyFactory = new ProxyFactory(service);
        proxyFactory.addAdvice(interceptor);
        ISfDqtUploadRecordService proxy = (ISfDqtUploadRecordService) proxyFactory.getProxy();

        assertThrows(ServiceException.class,
                () -> proxy.createInternalDraft(10L, 0, validDraft(), "handler", 1L));

        assertTrue(transactionManager.rolledBack);
        assertFalse(transactionManager.committed);
    }

    @Test
    void listsOnlyManuallyFilteredExistingContactCandidates()
    {
        SfWorkContactCandidate candidate = new SfWorkContactCandidate();
        candidate.setContactId(88L);
        candidate.setContactNo("GZLX-20260725-0001");
        candidate.setSubject("关于【J-001】的工作联系单");
        candidate.setWorkflowStatus("已关闭");
        when(workContactMapper.selectContactCandidates(eq(1), eq("J-001"), anyInt(), anyInt(), anyInt(), anyInt(),
                anyString(), anyString(), anyString(), anyString()))
                .thenReturn(List.of(candidate));

        List<SfWorkContactCandidate> candidates = service.selectContactCandidates(1, " J-001 ");

        assertEquals(1, candidates.size());
        assertEquals("已关闭", candidates.get(0).getWorkflowStatus());
        verify(workContactMapper).selectContactCandidates(eq(1), eq("J-001"), anyInt(), anyInt(), anyInt(),
                anyInt(), anyString(), anyString(), anyString(), anyString());
    }

    @Test
    void rejectsSupplierScopeForCandidateQueryAndExistingContactLink()
    {
        ServiceException candidateError = assertThrows(ServiceException.class,
                () -> service.selectContactCandidates(0, "J-001"));
        assertEquals("当前仅支持厂内联系单范围", candidateError.getMessage());

        SfDqtUploadLinkRequest request = validLinkRequest();
        request.setContactScope(0);
        ServiceException linkError = assertThrows(ServiceException.class,
                () -> service.linkExistingContact(10L, 2, request, "handler"));
        assertEquals("当前仅支持厂内联系单范围", linkError.getMessage());
        verify(mapper, never()).selectUploadRecordByIdForUpdate(anyLong());
        verify(workContactMapper, never()).selectWorkContactByIdForUpdate(anyLong());
    }

    @Test
    void linksPendingUploadToSelectedExistingContactWithoutCreatingDraft()
    {
        when(mapper.selectUploadRecordByIdForUpdate(10L)).thenReturn(pendingSource(10L, 2));
        SfWorkContact contact = validDraft();
        contact.setContactId(88L);
        when(workContactMapper.selectWorkContactByIdForUpdate(88L)).thenReturn(contact);
        when(mapper.insertContactSource(10L, 88L, 2, "handler", null, null, null, null)).thenReturn(1);
        when(mapper.markLinkedExistingContact(10L, 2, 2, 0, "handler")).thenReturn(1);

        service.linkExistingContact(10L, 2, validLinkRequest(), "handler");

        verify(mapper).insertContactSource(10L, 88L, 2, "handler", null, null, null, null);
        verify(mapper).markLinkedExistingContact(10L, 2, 2, 0, "handler");
        verify(workContactService, never()).addDraft(any(), anyString());
    }

    @Test
    void rejectsLinkWhenSelectedContactDoesNotMatchManualScopeAndJobNo()
    {
        when(mapper.selectUploadRecordByIdForUpdate(10L)).thenReturn(pendingSource(10L, 2));
        SfWorkContact contact = validDraft();
        contact.setContactId(88L);
        contact.setJobNo("J-OTHER");
        when(workContactMapper.selectWorkContactByIdForUpdate(88L)).thenReturn(contact);

        ServiceException error = assertThrows(ServiceException.class,
                () -> service.linkExistingContact(10L, 2, validLinkRequest(), "handler"));

        assertEquals("所选工作联系单不属于当前联系单范围和项目工号", error.getMessage());
        verify(mapper, never()).insertContactSource(anyLong(), anyLong(), anyInt(), anyString(), any(), any(), any(), any());
        verify(mapper, never()).markLinkedExistingContact(anyLong(), anyInt(), anyInt(), anyInt(), anyString());
    }

    @Test
    void ignoresPendingUploadWithRequiredReasonAndVersion()
    {
        when(mapper.selectUploadRecordByIdForUpdate(10L)).thenReturn(pendingSource(10L, 2));
        when(mapper.markIgnored(10L, 2, "重复资料，无需处理", 3, 0, "handler")).thenReturn(1);
        SfDqtUploadIgnoreRequest request = new SfDqtUploadIgnoreRequest();
        request.setIgnoreReason(" 重复资料，无需处理 ");

        service.ignoreUploadRecord(10L, 2, request, "handler");

        verify(mapper).markIgnored(10L, 2, "重复资料，无需处理", 3, 0, "handler");
    }

    @Test
    void rejectsRepeatedLinkBeforeTouchingExistingContact()
    {
        SfDqtUploadRecord processed = pendingSource(10L, 2);
        processed.setProcessStatus(2);
        when(mapper.selectUploadRecordByIdForUpdate(10L)).thenReturn(processed);

        ServiceException error = assertThrows(ServiceException.class,
                () -> service.linkExistingContact(10L, 2, validLinkRequest(), "handler"));

        assertEquals("电气通上传记录已处理，请刷新后重试", error.getMessage());
        verify(workContactMapper, never()).selectWorkContactByIdForUpdate(anyLong());
    }

    private SfDqtUploadRecord pendingSource(Long uploadId, int revision)
    {
        SfDqtUploadRecord source = validRecord();
        source.setUploadId(uploadId);
        source.setProcessStatus(0);
        source.setRevision(revision);
        return source;
    }

    private SfDqtUploadLinkRequest validLinkRequest()
    {
        SfDqtUploadLinkRequest request = new SfDqtUploadLinkRequest();
        request.setContactScope(1);
        request.setJobNo("J-001");
        request.setContactId(88L);
        return request;
    }

    private SfWorkContact validDraft()
    {
        SfWorkContact draft = new SfWorkContact();
        draft.setContactScope(1);
        draft.setJobNo("J-001");
        draft.setProjectName("正式项目");
        draft.setSubject("关于【J-001】的工作联系单");
        draft.setProblemCategory(0);
        draft.setSupervisionOpinion("来源问题说明");
        draft.setFeedbackAttachmentJson("[{\"name\":\"联系单.pdf\",\"fileName\":\"/profile/upload/2026/07/25/a.pdf\"}]");
        return draft;
    }

    private SfDqtUploadRecord validRecord()
    {
        SfDqtUploadRecord record = new SfDqtUploadRecord();
        record.setExternalSupervisorName("施立梅");
        record.setSourceProjectName("阳江核电厂");
        record.setProblemDescription("现场发现质量问题，需要联系厂内协调。");
        record.setRemark("期望三日内回复");
        record.setMainDocumentJson(
                "{\"name\":\"联系单.pdf\",\"fileName\":\"/profile/upload/2026/07/25/a.pdf\",\"size\":1024}");
        return record;
    }

    /** 记录 Spring 事务代理实际选择提交还是回滚。 */
    private static class RecordingTransactionManager extends AbstractPlatformTransactionManager
    {
        private boolean committed;

        private boolean rolledBack;

        @Override
        protected Object doGetTransaction()
        {
            return new Object();
        }

        @Override
        protected void doBegin(Object transaction, TransactionDefinition definition)
        {
        }

        @Override
        protected void doCommit(DefaultTransactionStatus status)
        {
            committed = true;
        }

        @Override
        protected void doRollback(DefaultTransactionStatus status)
        {
            rolledBack = true;
        }
    }
}
