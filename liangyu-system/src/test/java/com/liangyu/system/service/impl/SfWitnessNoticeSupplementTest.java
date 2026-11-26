package com.liangyu.system.service.impl;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

import com.alibaba.fastjson2.JSON;
import com.alibaba.fastjson2.JSONArray;
import com.alibaba.fastjson2.JSONObject;
import com.liangyu.common.exception.ServiceException;
import com.liangyu.system.domain.SfInternalWitnessPlan;
import com.liangyu.system.domain.SfWitnessNotice;
import com.liangyu.system.domain.SysWorkflowInstance;
import com.liangyu.system.mapper.SfInternalWitnessPlanMapper;
import com.liangyu.system.mapper.SfWitnessNoticeMapper;
import com.liangyu.system.service.ISysWorkflowInstanceService;
import com.liangyu.system.service.SfWitnessMaterialService;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Supplier;
import org.h2.jdbcx.JdbcDataSource;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.aop.framework.ProxyFactory;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.transaction.annotation.AnnotationTransactionAttributeSource;
import org.springframework.transaction.interceptor.TransactionInterceptor;

/** 使用真实本地事务验证补充写入、日志、批次失败均原子回滚；不连接业务数据库。 */
class SfWitnessNoticeSupplementTest
{
    private SfWitnessNoticeServiceImpl target;
    private SfWitnessNoticeServiceImpl api;
    private SfWitnessNoticeMapper mapper;
    private ISysWorkflowInstanceService workflow;
    private SfWitnessMaterialService materials;
    private JdbcTemplate jdbc;
    private final Map<Long, SysWorkflowInstance> instances = new LinkedHashMap<>();

    @BeforeEach
    void setUp()
    {
        JdbcDataSource dataSource = new JdbcDataSource();
        dataSource.setURL("jdbc:h2:mem:supplement_" + UUID.randomUUID() + ";DB_CLOSE_DELAY=-1");
        jdbc = new JdbcTemplate(dataSource);
        jdbc.execute("create table notices(id bigint primary key, payload varchar(100000))");
        jdbc.execute("create table audit(source varchar(1000))");
        target = spy(new SfWitnessNoticeServiceImpl());
        mapper = mock(SfWitnessNoticeMapper.class);
        workflow = mock(ISysWorkflowInstanceService.class);
        materials = mock(SfWitnessMaterialService.class);
        ReflectionTestUtils.setField(target, "witnessNoticeMapper", mapper);
        ReflectionTestUtils.setField(target, "workflowInstanceService", workflow);
        ReflectionTestUtils.setField(target, "materialService", materials);
        when(mapper.selectWitnessNoticeById(anyLong())).thenAnswer(call -> read(call.getArgument(0)));
        when(mapper.selectWitnessNoticeByIdForUpdate(anyLong())).thenAnswer(call -> read(call.getArgument(0)));
        when(mapper.updateWitnessNotice(any())).thenAnswer(call -> {
            SfWitnessNotice notice = call.getArgument(0);
            return jdbc.update("update notices set payload=? where id=?", JSON.toJSONString(notice), notice.getNoticeId());
        });
        when(workflow.selectWorkflowInstanceById(anyLong())).thenAnswer(call -> instances.get(call.<Long>getArgument(0)));
        when(workflow.isCurrentAssignee(eq(4), anyLong(), anyLong())).thenAnswer(call -> Long.valueOf(8).equals(call.getArgument(2)));
        when(workflow.withLockedWorkflowInstance(eq(4), anyLong(), anyLong(), any())).thenAnswer(call -> ((Supplier<?>) call.getArgument(3)).get());
        when(workflow.withWorkflowWriteBatch(anyList(), anyLong(), any())).thenAnswer(call -> {
            assertTrue(com.liangyu.system.utils.WitnessNoticeBatchContext.active());
            return ((Supplier<?>) call.getArgument(2)).get();
        });
        doAnswer(call -> { jdbc.update("insert into audit(source) values(?)", call.<String>getArgument(3)); return null; })
                .when(workflow).recordFormSave(anyLong(), anyLong(), anyString(), anyString(), anyList());
        doAnswer(call -> read(call.getArgument(0))).when(target).selectWitnessNoticeById(anyLong(), anyLong());
        ProxyFactory factory = new ProxyFactory(target);
        factory.setProxyTargetClass(true);
        factory.addAdvice(new TransactionInterceptor(new DataSourceTransactionManager(dataSource), new AnnotationTransactionAttributeSource()));
        api = (SfWitnessNoticeServiceImpl) factory.getProxy();
        insert(notice(1L));
    }

    private SfWitnessNotice notice(Long id)
    {
        SfWitnessNotice notice = new SfWitnessNotice();
        notice.setNoticeId(id);
        notice.setNoticeNo("TEST-" + id);
        notice.setWorkflowInstanceId(id + 100);
        notice.setVersion(3);
        notice.setStage(1);
        notice.setStatus(1);
        notice.setCustomerAttendJson("{\"remark\":\"原备注\",\"contactPhone\":\"123\",\"projectManagerOpinion\":\"旧意见\"}");
        notice.setAttachmentJson("[{\"uid\":\"main\",\"name\":\"原附件\",\"sectionKey\":\"cust_attend\"}]");
        SysWorkflowInstance instance = new SysWorkflowInstance();
        instance.setInstanceId(id + 100);
        instance.setFormKey(4);
        instance.setBusinessId(id);
        instance.setInstanceStatus(0);
        instance.setCurrentNodeIndex(1);
        instance.setCurrentNodeRound(2);
        instance.setCurrentNodeCode("CUSTOMER");
        instance.setConfigSnapshot("{\"witnessProjectManager\":{\"userId\":7,\"userName\":\"项目经理\"},\"nodes\":[{\"sectionKeys\":[\"notice_entry\"]},{\"nodeCode\":\"CUSTOMER\",\"sectionKeys\":[\"cust_attend\"]},{\"sectionKeys\":[\"int_attend\"]}]}");
        instances.put(instance.getInstanceId(), instance);
        return notice;
    }

    private void insert(SfWitnessNotice notice)
    {
        jdbc.update("merge into notices(id,payload) key(id) values(?,?)", notice.getNoticeId(), JSON.toJSONString(notice));
    }

    private SfWitnessNotice read(Long id)
    {
        return JSON.parseObject(jdbc.queryForObject("select payload from notices where id=?", String.class, id), SfWitnessNotice.class);
    }

    private JSONObject body(String opinion)
    {
        JSONObject body = new JSONObject();
        body.put("expectedVersion", 3);
        body.put("opinion", opinion);
        return body;
    }

    @Test
    void customerNodeSubmitValidationDoesNotRequireProjectManagerOpinionOrAttachment()
    {
        SfWitnessNotice notice = read(1L);
        notice.setCustomerAttendJson("{\"participate\":1,\"attendees\":[{\"name\":\"客户人员\",\"userId\":10}]}");
        notice.setCustomerAttendDate(new java.util.Date());
        notice.setAttachmentJson("[]");
        assertDoesNotThrow(() -> ReflectionTestUtils.invokeMethod(target, "validateCurrentStage", notice));
    }

    @Test
    void siteUploadRequiresCurrentExecutionNodeAndItsActualHandler()
    {
        var file = new MockMultipartFile("file", "image.jpg", "image/jpeg", new byte[]{1});
        assertThrows(ServiceException.class, () -> api.uploadSiteMaterial(1L, 8L, "handler", file));
        var instance = instances.get(101L);
        instance.setConfigSnapshot("{\"nodes\":[{\"nodeCode\":\"EXEC\",\"sectionKeys\":[\"exec_entry\"],\"assignees\":[8]}]}");
        instance.setCurrentNodeIndex(0);
        instance.setCurrentNodeCode("EXEC");
        assertThrows(ServiceException.class, () -> api.uploadSiteMaterial(1L, 9L, "outsider", file));
        verify(materials, never()).upload(anyLong(), anyLong(), anyString(), any());
        when(materials.upload(1L, 8L, "handler", file)).thenReturn(new JSONObject());
        assertNotNull(api.uploadSiteMaterial(1L, 8L, "handler", file));
        verify(materials).upload(1L, 8L, "handler", file);
        assertEquals(3, read(1L).getVersion());
        assertEquals(0, jdbc.queryForObject("select count(*) from audit", Integer.class));
    }

    @Test
    void configuredPersonSavesOnlyOpinionAndDoesNotAdvanceWorkflow()
    {
        api.saveProjectManagerSupplement(1L, body("可按计划见证"), "manager", 7L);
        assertEquals("可按计划见证", JSON.parseObject(read(1L).getCustomerAttendJson()).getString("projectManagerOpinion"));
        assertEquals("原备注", JSON.parseObject(read(1L).getCustomerAttendJson()).getString("remark"));
        assertEquals(4, read(1L).getVersion());
        assertEquals(1, read(1L).getStage());
        assertTrue(jdbc.queryForObject("select source from audit", String.class).contains("本人补充"));
        verify(workflow, never()).advanceWorkflowInstance(anyLong(), anyInt(), anyString(), anyLong(), anyString(), any(), anyString(), any());
    }

    @Test
    void actualHandlerMayClearOpinionAndIsOnlyMarkedAsDelegateInAudit()
    {
        api.saveProjectManagerSupplement(1L, body(""), "handler", 8L);
        assertEquals("", JSON.parseObject(read(1L).getCustomerAttendJson()).getString("projectManagerOpinion"));
        assertTrue(jdbc.queryForObject("select source from audit", String.class).contains("节点办理人代填"));
        assertFalse(read(1L).getCustomerAttendJson().contains("代填"));
    }

    @Test
    void outsiderAndOtherNodeAndHistoricalVersionsCannotWrite()
    {
        assertThrows(ServiceException.class, () -> api.saveProjectManagerSupplement(1L, body("越权"), "outsider", 9L));
        instances.get(101L).setCurrentNodeIndex(2);
        assertThrows(ServiceException.class, () -> api.saveProjectManagerSupplement(1L, body("越点"), "manager", 7L));
        instances.get(101L).setCurrentNodeIndex(1);
        SfWitnessNotice historical = read(1L); historical.setHistoricalVersion(true); insert(historical);
        assertThrows(ServiceException.class, () -> api.saveProjectManagerSupplement(1L, body("历史"), "manager", 7L));
        assertEquals(3, read(1L).getVersion());
        assertEquals(0, jdbc.queryForObject("select count(*) from audit", Integer.class));
    }

    @Test
    void versionConflictAndSpoofedBusinessFieldsWriteNothing()
    {
        JSONObject stale = body("过期意见"); stale.put("expectedVersion", 2);
        assertThrows(ServiceException.class, () -> api.saveProjectManagerSupplement(1L, stale, "manager", 7L));
        JSONObject forged = body("意见"); forged.put("customerAttendDate", "2030-01-01");
        assertThrows(ServiceException.class, () -> api.saveProjectManagerSupplement(1L, forged, "manager", 7L));
        assertEquals(3, read(1L).getVersion());
    }

    @Test
    void noChangeAndEmptyUnfilledOpinionDoNotCreateAudit()
    {
        api.saveProjectManagerSupplement(1L, body("旧意见"), "manager", 7L);
        SfWitnessNotice empty = read(1L); empty.setCustomerAttendJson("{}"); insert(empty);
        api.saveProjectManagerSupplement(1L, body(""), "manager", 7L);
        assertEquals(3, read(1L).getVersion());
        assertEquals(0, jdbc.queryForObject("select count(*) from audit", Integer.class));
    }

    @Test
    void ordinaryOldPayloadPreservesLatestOpinionAndSupplementAttachments()
    {
        SfWitnessNotice stored = read(1L);
        stored.setAttachmentJson("[{\"uid\":\"pm\",\"name\":\"新附件\",\"sectionKey\":\"cust_attend_pm\"}]");
        SfWitnessNotice incoming = read(1L); incoming.setCustomerAttendJson("{\"remark\":\"办理人新备注\",\"projectManagerOpinion\":\"旧页面意见\"}");
        ReflectionTestUtils.invokeMethod(target, "protectProjectManagerSupplement", incoming, stored, 8L);
        assertEquals("旧意见", JSON.parseObject(incoming.getCustomerAttendJson()).getString("projectManagerOpinion"));
        assertEquals("办理人新备注", JSON.parseObject(incoming.getCustomerAttendJson()).getString("remark"));
        assertTrue(incoming.getAttachmentJson().contains("新附件"));
        incoming.setProjectManagerSupplement(body("明确修改"));
        incoming.getProjectManagerSupplement().put("expectedVersion", 2);
        assertThrows(ServiceException.class, () -> ReflectionTestUtils.invokeMethod(target, "protectProjectManagerSupplement", incoming, stored, 8L));
    }

    @Test
    void supplementAttachmentUsesReceiptAndCannotRemoveOriginalNodeFiles()
    {
        JSONObject file = JSON.parseObject("{\"uid\":\"pm\",\"name\":\"附件.pdf\",\"fileName\":\"trusted.pdf\",\"sectionKey\":\"cust_attend_pm\"}");
        when(materials.resolve(eq(1L), eq(7L), any(), any())).thenReturn(new JSONArray(List.of(file)));
        JSONObject add = new JSONObject(); add.put("expectedVersion", 3); add.put("attachment", file);
        api.addProjectManagerSupplementAttachment(1L, add, "manager", 7L);
        assertEquals(2, JSON.parseArray(read(1L).getAttachmentJson()).size());
        JSONObject remove = new JSONObject(); remove.put("expectedVersion", 4); remove.put("uid", "main");
        assertThrows(ServiceException.class, () -> api.removeProjectManagerSupplementAttachment(1L, remove, "manager", 7L));
        remove.put("uid", "pm"); api.removeProjectManagerSupplementAttachment(1L, remove, "manager", 7L);
        assertEquals("main", JSON.parseArray(read(1L).getAttachmentJson()).getJSONObject(0).getString("uid"));
        assertEquals(5, read(1L).getVersion());
    }

    @Test
    void uploadChecksPermissionBeforeAcceptingBytes()
    {
        MockMultipartFile file = new MockMultipartFile("file", "a.txt", "text/plain", new byte[] {1});
        assertThrows(ServiceException.class, () -> api.uploadProjectManagerSupplement(1L, 9L, "outsider", file));
        verifyNoInteractions(materials);
    }

    @Test
    void businessChangeRollsBackWhenAuditWriteFails()
    {
        doAnswer(call -> { jdbc.update("insert into audit(source) values('failed')"); throw new ServiceException("日志保存失败"); })
                .when(workflow).recordFormSave(anyLong(), anyLong(), anyString(), anyString(), anyList());
        assertThrows(ServiceException.class, () -> api.saveProjectManagerSupplement(1L, body("应回滚"), "manager", 7L));
        assertEquals(3, read(1L).getVersion());
        assertEquals("旧意见", JSON.parseObject(read(1L).getCustomerAttendJson()).getString("projectManagerOpinion"));
        assertEquals(0, jdbc.queryForObject("select count(*) from audit", Integer.class));
    }

    @Test
    void failedSecondBatchMemberRollsBackFirstMemberAndItsAudit()
    {
        SfWitnessNotice first = read(1L); first.setBatchId("batch"); first.setInternalPlanId(501L); insert(first);
        SfWitnessNotice second = notice(2L); second.setBatchId("batch"); second.setInternalPlanId(502L); insert(second);
        SfInternalWitnessPlanMapper sources = mock(SfInternalWitnessPlanMapper.class);
        ReflectionTestUtils.setField(target, "internalBatchMapper", sources);
        when(sources.selectSourceBatchPlansForUpdate(501L)).thenReturn(List.of(new SfInternalWitnessPlan(), new SfInternalWitnessPlan()));
        when(mapper.selectBatchNoticesForUpdate("batch")).thenAnswer(call -> List.of(read(1L), read(2L)));
        doThrow(new ServiceException("第二张保存失败")).when(mapper)
                .updateWitnessNotice(argThat(item -> item != null && Long.valueOf(2).equals(item.getNoticeId())));
        JSONObject body = body("整批意见"); body.put("batchItems", JSON.parseArray("[{\"noticeId\":1,\"version\":3},{\"noticeId\":2,\"version\":3}]"));
        assertThrows(ServiceException.class, () -> api.saveProjectManagerSupplement(1L, body, "manager", 7L));
        assertEquals(3, read(1L).getVersion()); assertEquals(3, read(2L).getVersion());
        assertEquals(0, jdbc.queryForObject("select count(*) from audit", Integer.class));
    }

    private void enableManual(Long id, boolean invited)
    {
        var notice = read(id);
        notice.setFormJson("{\"projectManagerInviteMode\":\"manual\",\"projectManagerUserId\":7,\"projectManagerUserName\":\"经理\"}");
        insert(notice);
        var instance = instances.get(id + 100);
        var snapshot = JSON.parseObject(instance.getConfigSnapshot());
        var manager = snapshot.getJSONObject("witnessProjectManager");
        manager.put("mode", "manual"); manager.put("invited", invited);
        manager.put("invitationVersion", 2); manager.put("nodeRound", 2);
        instance.setConfigSnapshot(snapshot.toJSONString());
    }

    private JSONObject manualBody(String opinion)
    {
        var result = body(opinion);
        result.put("nodeRound", 2); result.put("invitationVersion", 2);
        result.put("attachments", new com.alibaba.fastjson2.JSONArray());
        return result;
    }

    @Test
    void drawerSubmitRequiresContentAndCompletesOwnedTaskOnlyAfterSaving()
    {
        enableManual(1L, true);
        when(materials.resolve(anyLong(), anyLong(), any(), any())).thenAnswer(call -> call.getArgument(2));
        assertThrows(ServiceException.class, () -> api.operateProjectManagerInvitation(1L, manualBody(" "), "submit", "manager", 7L));
        assertEquals(3, read(1L).getVersion());
        verify(workflow, never()).updateWitnessProjectManagerInvitation(anyLong(), any(), any(), anyString(), any(), any(), anyLong(), anyString());
        api.operateProjectManagerInvitation(1L, manualBody("经理回复"), "submit", "manager", 7L);
        assertEquals(4, read(1L).getVersion());
        assertEquals("经理回复", JSON.parseObject(read(1L).getCustomerAttendJson()).getString("projectManagerOpinion"));
        assertEquals("原备注", JSON.parseObject(read(1L).getCustomerAttendJson()).getString("remark"));
        verify(workflow).updateWitnessProjectManagerInvitation(101L, 2, 2, "submit", 7L, "经理", 7L, "manager");
        verify(workflow, never()).advanceWorkflowInstance(anyLong(), anyInt(), anyString(), anyLong(), anyString(), anyString(), anyString());
    }

    @Test
    void attachmentOnlySubmitAcceptsVerifiedReceiptsAndPreservesOtherPartitions()
    {
        enableManual(1L, true);
        when(materials.resolve(anyLong(), anyLong(), any(), any())).thenAnswer(call -> call.getArgument(2));
        var request = manualBody("");
        request.put("attachments", JSON.parseArray("[{\"uid\":\"pm\",\"name\":\"依据.pdf\",\"fileName\":\"trusted\",\"sectionKey\":\"cust_attend_pm\"}]"));
        api.operateProjectManagerInvitation(1L, request, "submit", "manager", 7L);
        assertEquals(2, JSON.parseArray(read(1L).getAttachmentJson()).size());
        verify(materials).resolve(eq(1L), eq(7L), any(), any());
    }

    @Test
    void withdrawalClearsOnlyManagerContentAndKeepsSelectedIdentity()
    {
        enableManual(1L, true);
        api.operateProjectManagerInvitation(1L, manualBody(""), "withdraw", "handler", 8L);
        var saved = read(1L);
        assertEquals(7L, JSON.parseObject(saved.getFormJson()).getLong("projectManagerUserId"));
        assertNull(JSON.parseObject(saved.getCustomerAttendJson()).get("projectManagerOpinion"));
        assertEquals("原备注", JSON.parseObject(saved.getCustomerAttendJson()).getString("remark"));
        assertEquals(1, JSON.parseArray(saved.getAttachmentJson()).size());
        verify(workflow).updateWitnessProjectManagerInvitation(101L, 2, 2, "withdraw", 7L, "经理", 8L, "handler");
    }

    @Test
    void oldEndpointsRejectStaleInvitationsButHandlerDraftDoesNotCompleteFillTask()
    {
        enableManual(1L, true);
        var old = body("旧抽屉");
        assertThrows(ServiceException.class, () -> api.saveProjectManagerSupplement(1L, old, "manager", 7L));
        old.put("nodeRound", 2); old.put("invitationVersion", 1);
        assertThrows(ServiceException.class, () -> api.saveProjectManagerSupplement(1L, old, "manager", 7L));
        old.put("invitationVersion", 2);
        api.saveProjectManagerSupplement(1L, old, "handler", 8L);
        verify(workflow, never()).updateWitnessProjectManagerInvitation(anyLong(), any(), any(), anyString(), any(), any(), anyLong(), anyString());
    }

    @Test
    void failedSecondManualBatchMemberRollsBackAllSupplementContent()
    {
        SfWitnessNotice first = read(1L); first.setBatchId("manual"); first.setInternalPlanId(501L); insert(first);
        SfWitnessNotice second = notice(2L); second.setBatchId("manual"); second.setInternalPlanId(502L); insert(second);
        enableManual(1L, true); enableManual(2L, true);
        SfInternalWitnessPlanMapper sources = mock(SfInternalWitnessPlanMapper.class);
        ReflectionTestUtils.setField(target, "internalBatchMapper", sources);
        when(sources.selectSourceBatchPlansForUpdate(501L)).thenReturn(List.of(new SfInternalWitnessPlan(), new SfInternalWitnessPlan()));
        when(mapper.selectBatchNoticesForUpdate("manual")).thenAnswer(call -> List.of(read(1L), read(2L)));
        when(materials.resolve(anyLong(), anyLong(), any(), any())).thenAnswer(call -> call.getArgument(2));
        doThrow(new ServiceException("第二张保存失败")).when(mapper).updateWitnessNotice(argThat(item -> item != null && Long.valueOf(2).equals(item.getNoticeId())));
        var request = manualBody("整批意见");
        request.put("batchItems", JSON.parseArray("[{\"noticeId\":1,\"version\":3,\"nodeRound\":2,\"invitationVersion\":2},{\"noticeId\":2,\"version\":3,\"nodeRound\":2,\"invitationVersion\":2}]"));
        assertThrows(ServiceException.class, () -> api.operateProjectManagerInvitation(1L, request, "submit", "manager", 7L));
        assertEquals(3, read(1L).getVersion()); assertEquals(3, read(2L).getVersion());
        assertEquals("旧意见", JSON.parseObject(read(1L).getCustomerAttendJson()).getString("projectManagerOpinion"));
        assertEquals(0, jdbc.queryForObject("select count(*) from audit", Integer.class));
    }

    @Test
    void responseIsReadAfterWorkflowWriteContextFlushes()
    {
        enableManual(1L, true);
        var writing = new java.util.concurrent.atomic.AtomicBoolean(false);
        when(workflow.withLockedWorkflowInstance(eq(4), anyLong(), anyLong(), any())).thenAnswer(call -> {
            writing.set(true);
            try { return ((Supplier<?>) call.getArgument(3)).get(); }
            finally { writing.set(false); }
        });
        doAnswer(call -> {
            assertFalse(writing.get(), "响应必须在工作流写上下文刷新后读取");
            return read(call.getArgument(0));
        }).when(target).selectWitnessNoticeById(anyLong(), anyLong());
        api.operateProjectManagerInvitation(1L, manualBody(""), "withdraw", "handler", 8L);
    }

    @Test
    void duplicateAttachmentNamesUseTrustedReceiptsRatherThanClientLabels()
    {
        enableManual(1L, true);
        var request = manualBody("");
        request.put("attachments", JSON.parseArray("[{\"uid\":\"a\",\"name\":\"伪装A\",\"sectionKey\":\"cust_attend_pm\"},{\"uid\":\"b\",\"name\":\"伪装B\",\"sectionKey\":\"cust_attend_pm\"}]"));
        when(materials.resolve(anyLong(), anyLong(), any(), any())).thenReturn(JSON.parseArray("[{\"uid\":\"a\",\"name\":\"同名.pdf\",\"sectionKey\":\"cust_attend_pm\"},{\"uid\":\"b\",\"name\":\"同名.pdf\",\"sectionKey\":\"cust_attend_pm\"}]"));
        assertThrows(ServiceException.class, () -> api.operateProjectManagerInvitation(1L, request, "submit", "manager", 7L));
        assertEquals(3, read(1L).getVersion());
        verify(workflow, never()).updateWitnessProjectManagerInvitation(anyLong(), any(), any(), anyString(), any(), any(), anyLong(), anyString());
    }
}
