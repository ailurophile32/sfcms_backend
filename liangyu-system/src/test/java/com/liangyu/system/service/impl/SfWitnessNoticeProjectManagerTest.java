package com.liangyu.system.service.impl;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

import com.alibaba.fastjson2.JSON;
import com.alibaba.fastjson2.JSONObject;
import com.liangyu.common.core.domain.entity.SysUser;
import com.liangyu.common.exception.ServiceException;
import com.liangyu.system.domain.SfWitnessNotice;
import com.liangyu.system.domain.SysWorkflowInstance;
import com.liangyu.system.mapper.SysUserMapper;
import com.liangyu.system.service.ISysWorkflowInstanceService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.test.util.ReflectionTestUtils;

/** 节点1人员输入和运行指派的边界；不连接业务数据库。 */
class SfWitnessNoticeProjectManagerTest
{
    private SfWitnessNoticeServiceImpl service;
    private SysUserMapper users;

    @BeforeEach
    void setup()
    {
        service = new SfWitnessNoticeServiceImpl();
        users = mock(SysUserMapper.class);
        ReflectionTestUtils.setField(service, "userMapper", users);
        var user = new SysUser(); user.setUserId(7L); user.setNickName("真实经理");
        user.setUserName("manager"); user.setStatus("0"); user.setDelFlag("0"); user.setActiveFlag("Y");
        when(users.selectUserById(7L)).thenReturn(user);
    }

    private SfWitnessNotice notice(int stage, String form)
    {
        var notice = new SfWitnessNotice(); notice.setNoticeId(1L); notice.setStage(stage); notice.setFormJson(form);
        return notice;
    }

    @Test
    void optionalSelectionUsesStableIdAndServerNameWithoutRoleRestriction()
    {
        var notice = notice(0, "{}");
        var form = JSON.parseObject("{\"projectManagerUserId\":7,\"projectManagerUserName\":\"伪造姓名\"}");
        ReflectionTestUtils.invokeMethod(service, "normalizeProjectManager", notice, form);
        assertEquals(7L, form.getLong("projectManagerUserId"));
        assertEquals("真实经理", form.getString("projectManagerUserName"));
        var empty = JSON.parseObject("{\"projectManagerUserId\":null,\"projectManagerUserName\":\"残留姓名\"}");
        ReflectionTestUtils.invokeMethod(service, "normalizeProjectManager", notice, empty);
        assertNull(empty.getLong("projectManagerUserId")); assertEquals("", empty.getString("projectManagerUserName"));
    }

    @ParameterizedTest
    @ValueSource(strings = {"-1", "0", "7.5", "\"7\"", "{}", "[]", "9223372036854775808"})
    void rejectsInvalidUserIdShapes(String raw)
    {
        var form = JSON.parseObject("{\"projectManagerUserId\":" + raw + "}");
        assertThrows(ServiceException.class, () -> ReflectionTestUtils.invokeMethod(service, "normalizeProjectManager", notice(0, "{}"), form));
    }

    @Test
    void rejectsUnknownDeletedOrDisabledUsers()
    {
        var notice = notice(0, "{}");
        var form = JSON.parseObject("{\"projectManagerUserId\":9}");
        assertThrows(ServiceException.class, () -> ReflectionTestUtils.invokeMethod(service, "normalizeProjectManager", notice, form));
        var disabled = users.selectUserById(7L); disabled.setStatus("1"); form.put("projectManagerUserId", 7);
        assertThrows(ServiceException.class, () -> ReflectionTestUtils.invokeMethod(service, "normalizeProjectManager", notice, form));
        disabled.setStatus("0"); disabled.setDelFlag("7");
        assertThrows(ServiceException.class, () -> ReflectionTestUtils.invokeMethod(service, "normalizeProjectManager", notice, form));
        disabled.setDelFlag("0"); disabled.setActiveFlag("N");
        assertThrows(ServiceException.class, () -> ReflectionTestUtils.invokeMethod(service, "normalizeProjectManager", notice, form));
    }

    @Test
    void laterNodesCannotForgeOrClearManagerButOmittedFieldsPreserveSelection()
    {
        var stored = notice(1, "{\"projectManagerUserId\":7,\"projectManagerUserName\":\"真实经理\"}");
        for (String patch : new String[]{"{\"projectManagerUserId\":8}", "{\"projectManagerUserId\":null}", "{\"projectManagerUserName\":\"伪造\"}"})
            assertThrows(ServiceException.class, () -> ReflectionTestUtils.invokeMethod(service, "mergeStableFields", notice(1, patch), stored));
        var incoming = notice(1, "{}");
        ReflectionTestUtils.invokeMethod(service, "mergeStableFields", incoming, stored);
        assertEquals(7L, JSON.parseObject(incoming.getFormJson()).getLong("projectManagerUserId"));
        verifyNoInteractions(users);
    }

    @Test
    void returnedNodeOneCanReselectAndClearAndOnlySubmissionUpdatesRuntime()
    {
        var stored = notice(0, "{\"projectManagerUserId\":7,\"projectManagerUserName\":\"旧经理\"}");
        var cleared = notice(0, "{\"projectManagerUserId\":null,\"projectManagerUserName\":\"\"}");
        ReflectionTestUtils.invokeMethod(service, "mergeStableFields", cleared, stored);
        assertNull(JSON.parseObject(cleared.getFormJson()).getLong("projectManagerUserId"));
        var workflow = mock(ISysWorkflowInstanceService.class);
        ReflectionTestUtils.setField(service, "workflowInstanceService", workflow);
        var instance = new SysWorkflowInstance(); instance.setInstanceId(10L); instance.setCurrentNodeIndex(0);
        instance.setConfigSnapshot("{\"nodes\":[{\"sectionKeys\":[\"notice_entry\"]},{\"sectionKeys\":[\"cust_attend\"]}]}");
        ReflectionTestUtils.invokeMethod(service, "rememberProjectManager", cleared, instance, 8L, "handler");
        verify(workflow).rememberWitnessProjectManager(10L, null, "", 8L, "handler");
        instance.setCurrentNodeIndex(1);
        ReflectionTestUtils.invokeMethod(service, "rememberProjectManager", stored, instance, 8L, "handler");
        verifyNoMoreInteractions(workflow);
    }
    @Test
    void batchEntryAppliesCommonSelectionAndClearToEveryMember()
    {
        var workflow = mock(ISysWorkflowInstanceService.class);
        ReflectionTestUtils.setField(service, "workflowInstanceService", workflow);
        var instance = new SysWorkflowInstance(); instance.setInstanceId(10L); instance.setFormKey(4);
        instance.setCurrentNodeIndex(0); instance.setCurrentNodeRound(1); instance.setCurrentNodeCode("ENTRY");
        instance.setInstanceStatus(0);
        instance.setConfigSnapshot("{\"nodes\":[{\"nodeCode\":\"ENTRY\",\"type\":0,\"signMode\":0,\"sectionKeys\":[\"notice_entry\"],\"actions\":[\"submit\"]}]}");
        when(workflow.selectWorkflowInstanceById(10L)).thenReturn(instance);
        for (String value : new String[]{"7", "null"})
        {
            var common = notice(0, "{\"projectManagerUserId\":" + value + ",\"projectManagerUserName\":\"经理\"}");
            for (long id : new long[]{1, 2})
            {
                var stored = notice(0, "{\"projectManagerUserId\":9,\"projectManagerUserName\":\"旧经理\",\"witnessLocation\":\"车间\"}");
                stored.setNoticeId(id); stored.setWorkflowInstanceId(10L);
                var payload = (SfWitnessNotice) ReflectionTestUtils.invokeMethod(service, "batchPayload", stored, common, stored, stored, 8L);
                var selected = JSON.parseObject(payload.getFormJson());
                assertEquals(JSON.parseObject(common.getFormJson()).getLong("projectManagerUserId"), selected.getLong("projectManagerUserId"));
                assertEquals("车间", selected.getString("witnessLocation"));
            }
        }
    }

    @Test
    void creationFromInternalTaskEnablesManualInvitationAndDropsOldManager()
    {
        var mapper = mock(com.liangyu.system.mapper.SfWitnessNoticeMapper.class);
        service.setWitnessNoticeMapper(mapper);
        var codes = mock(com.liangyu.system.service.ISysFormCodeService.class);
        ReflectionTestUtils.setField(service, "formCodeService", codes);
        when(codes.nextCode(anyInt(), anyString())).thenReturn("JZTZ-TEST");
        var source = new com.liangyu.system.domain.SfInternalWitnessPlan(); source.setPlanId(20L);
        var incoming = notice(0, "{\"projectManagerUserId\":7,\"projectManagerUserName\":\"伪造姓名\",\"forgedFutureField\":true}");
        var created = (SfWitnessNotice) ReflectionTestUtils.invokeMethod(service, "insertWorkflowTaskEntry", source, incoming, "handler");
        var form = JSON.parseObject(created.getFormJson());
        assertNull(form.getLong("projectManagerUserId"));
        assertEquals("manual", form.getString("projectManagerInviteMode"));
        assertFalse(form.containsKey("forgedFutureField"));
        verify(mapper).insertWitnessNotice(created);
    }

    @Test
    void bodylessSubmitRevalidatesSavedSelectionInsteadOfTrustingDraft()
    {
        var invalid = notice(0, "{\"projectManagerUserId\":9}");
        assertThrows(ServiceException.class, () -> ReflectionTestUtils.invokeMethod(service, "saveIncoming", invalid, null, "handler", 8L, "提交"));
        var valid = notice(0, "{\"projectManagerUserId\":7,\"projectManagerUserName\":\"旧姓名\"}");
        assertSame(valid, ReflectionTestUtils.invokeMethod(service, "saveIncoming", valid, null, "handler", 8L, "提交"));
        assertEquals("真实经理", JSON.parseObject(valid.getFormJson()).getString("projectManagerUserName"));
    }


    @Test
    void newModeOnlyAllowsUninvitedSecondNodeSelectionAndCannotBeDowngraded()
    {
        var stored = notice(1, "{\"projectManagerInviteMode\":\"manual\",\"projectManagerUserId\":7}");
        var updated = notice(1, "{\"projectManagerUserId\":null}");
        ReflectionTestUtils.invokeMethod(service, "mergeStableFields", updated, stored);
        assertEquals("manual", JSON.parseObject(updated.getFormJson()).getString("projectManagerInviteMode"));
        assertNull(JSON.parseObject(updated.getFormJson()).getLong("projectManagerUserId"));
        stored.setStage(0);
        assertThrows(ServiceException.class, () -> ReflectionTestUtils.invokeMethod(service, "mergeStableFields", notice(0, "{\"projectManagerUserId\":9}"), stored));
        var legacy = notice(0, "{}");
        var forged = notice(0, "{\"projectManagerInviteMode\":\"manual\"}");
        ReflectionTestUtils.invokeMethod(service, "mergeStableFields", forged, legacy);
        assertFalse(JSON.parseObject(forged.getFormJson()).containsKey("projectManagerInviteMode"));
    }
}
