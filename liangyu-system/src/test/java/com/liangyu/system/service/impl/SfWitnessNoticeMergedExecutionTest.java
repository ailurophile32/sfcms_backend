package com.liangyu.system.service.impl;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;
import com.alibaba.fastjson2.JSON;
import com.alibaba.fastjson2.JSONArray;
import com.alibaba.fastjson2.JSONObject;
import com.liangyu.common.exception.ServiceException;
import com.liangyu.system.domain.SfWitnessNotice;
import com.liangyu.system.domain.SfWorkAreaStaffUser;
import com.liangyu.system.enums.BusinessFormKey;
import com.liangyu.system.enums.SfWitnessNoticeStage;
import com.liangyu.system.mapper.SfWorkAreaStaffMapper;
import com.liangyu.system.utils.WitnessNoticeWorkflowContract;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.test.util.ReflectionTestUtils;

/** 合并节点校验、持久化默认值和新版流程契约回归，不连接业务数据库。 */
class SfWitnessNoticeMergedExecutionTest
{
    private JSONObject template(int formKey)
    {
        return ReflectionTestUtils.invokeMethod(new SysWorkflowConfigServiceImpl(null, null, null, null),
                "defaultConfigJson", BusinessFormKey.fromCode(formKey));
    }

    @ParameterizedTest @ValueSource(ints = {4, 8})
    void templatesContainSingleMergedNodeAndAllCapabilities(int formKey)
    {
        var config = template(formKey);
        var nodes = config.getJSONArray("nodes");
        assertDoesNotThrow(() -> WitnessNoticeWorkflowContract.requireNodes(nodes));
        assertEquals(4, config.getJSONArray("sections").size());
        var node = nodes.getJSONObject(2);
        assertEquals("内部出席安排及见证执行", node.getString("name"));
        assertEquals(5, node.getIntValue("deadlineDays"));
        assertTrue(node.getJSONArray("actions").containsAll(List.of("submit", "withdraw", "transfer", "communicate", "cc", "upload")));
        assertEquals(List.of(0, 25, 50, 75, 100), java.util.Arrays.stream(SfWitnessNoticeStage.values()).map(SfWitnessNoticeStage::getProgress).toList());
    }

    @Test void refusesSeparateNodesAndIncorrectOrderingWithoutConversion()
    {
        var nodes = template(4).getJSONArray("nodes");
        nodes.add(2, JSON.parseObject("{\"type\":0,\"sectionKeys\":[\"int_attend\"]}"));
        assertThrows(ServiceException.class, () -> WitnessNoticeWorkflowContract.requireNodes(nodes));
        nodes.remove(2);
        nodes.getJSONObject(2).put("sectionKeys", JSONArray.of("int_attend", "exec_entry"));
        assertThrows(ServiceException.class, () -> WitnessNoticeWorkflowContract.requireNodes(nodes));
    }

    private SfWitnessNotice complete()
    {
        var notice = new SfWitnessNotice();
        notice.setStage(SfWitnessNoticeStage.EXECUTION.getCode());
        notice.setInternalAttendJson("{\"participate\":1,\"attendees\":[{\"userId\":9,\"name\":\"甲\"}],\"confirmedDate\":\"2026-11-26\"}");
        notice.setExecutionJson("{\"detail\":\"见证完成\",\"personnel\":[{\"userId\":9,\"name\":\"甲\"}],\"executionDate\":\"2026-11-26\"}");
        notice.setWitnessResult(1);
        return notice;
    }

    @Test void checksBothPartsAndWaiverDoesNotSkipExecution()
    {
        var service = new SfWitnessNoticeServiceImpl();
        var notice = complete();
        assertDoesNotThrow(() -> ReflectionTestUtils.invokeMethod(service, "validateCurrentStage", notice));
        notice.setInternalAttendJson("{\"participate\":0,\"waiverReason\":\"放弃\"}");
        assertDoesNotThrow(() -> ReflectionTestUtils.invokeMethod(service, "validateCurrentStage", notice));
        notice.setExecutionJson("{}");
        var error = assertThrows(ServiceException.class, () -> ReflectionTestUtils.invokeMethod(service, "validateCurrentStage", notice));
        assertTrue(error.getMessage().contains("见证详细情况"));
        notice.setInternalAttendJson("{\"participate\":1}");
        error = assertThrows(ServiceException.class, () -> ReflectionTestUtils.invokeMethod(service, "validateCurrentStage", notice));
        assertTrue(error.getMessage().contains("内部出席人员"));
    }

    @Test void firstEntrySelectsAllQualityUsersAndNeverReplacesManualSelection()
    {
        var mapper = mock(SfWorkAreaStaffMapper.class);
        var user = new SfWorkAreaStaffUser(); user.setUserId(9L); user.setNickName("质控甲");
        var other = new SfWorkAreaStaffUser(); other.setUserId(10L); other.setUserName("quality-b");
        when(mapper.selectActiveQualityUsersByWorkArea("AREA")).thenReturn(List.of(user, other));
        var service = new SfWitnessNoticeServiceImpl();
        ReflectionTestUtils.setField(service, "workAreaStaffMapper", mapper);
        var notice = new SfWitnessNotice(); notice.setStage(1); notice.setWorkArea("AREA");
        ReflectionTestUtils.invokeMethod(service, "initializeInternalQualityDefaults", notice);
        verifyNoInteractions(mapper);
        notice.setStage(2);
        ReflectionTestUtils.invokeMethod(service, "initializeInternalQualityDefaults", notice);
        var data = JSON.parseObject(notice.getInternalAttendJson());
        assertTrue(data.getBooleanValue("qualityDefaultsApplied"));
        assertEquals(List.of(9L, 10L), data.getJSONArray("attendees").stream()
                .map(value -> ((JSONObject) value).getLong("userId")).toList());
        data.put("attendees", new JSONArray()); notice.setInternalAttendJson(data.toJSONString());
        notice.setStage(1); ReflectionTestUtils.invokeMethod(service, "initializeInternalQualityDefaults", notice);
        notice.setStage(2); ReflectionTestUtils.invokeMethod(service, "initializeInternalQualityDefaults", notice);
        assertTrue(JSON.parseObject(notice.getInternalAttendJson()).getJSONArray("attendees").isEmpty());
        verify(mapper, times(1)).selectActiveQualityUsersByWorkArea("AREA");
    }

    @Test void missingAreaOrNoValidQualityUsersInitializesAnEmptySnapshotOnce()
    {
        var mapper = mock(SfWorkAreaStaffMapper.class);
        when(mapper.selectActiveQualityUsersByWorkArea("NONE")).thenReturn(List.of());
        var service = new SfWitnessNoticeServiceImpl();
        ReflectionTestUtils.setField(service, "workAreaStaffMapper", mapper);
        for (String area : new String[] {null, "", "NONE"})
        {
            var notice = new SfWitnessNotice(); notice.setStage(2); notice.setWorkArea(area);
            ReflectionTestUtils.invokeMethod(service, "initializeInternalQualityDefaults", notice);
            assertEquals("[]", JSON.parseObject(notice.getInternalAttendJson()).getJSONArray("attendees").toJSONString());
            ReflectionTestUtils.invokeMethod(service, "initializeInternalQualityDefaults", notice);
        }
        verify(mapper, times(1)).selectActiveQualityUsersByWorkArea("NONE");
    }

    @Test void saveCannotForgeOrResetDefaultMarker()
    {
        var service = new SfWitnessNoticeServiceImpl();
        var old = complete();
        var incoming = complete(); incoming.setInternalAttendJson("{\"qualityDefaultsApplied\":true}");
        ReflectionTestUtils.invokeMethod(service, "mergeStableFields", incoming, old);
        assertFalse(JSON.parseObject(incoming.getInternalAttendJson()).containsKey("qualityDefaultsApplied"));
        old.setInternalAttendJson("{\"qualityDefaultsApplied\":true,\"attendees\":[]}");
        incoming.setInternalAttendJson("{\"qualityDefaultsApplied\":false,\"attendees\":[]}");
        ReflectionTestUtils.invokeMethod(service, "mergeStableFields", incoming, old);
        assertTrue(JSON.parseObject(incoming.getInternalAttendJson()).getBooleanValue("qualityDefaultsApplied"));
    }
    @Test void mergedBatchPayloadKeepsBothAttendanceAndExecutionFieldsAndAttachmentGroups()
    {
        var workflow = mock(com.liangyu.system.service.ISysWorkflowInstanceService.class);
        var instance = new com.liangyu.system.domain.SysWorkflowInstance();
        var config = template(4); var nodes = config.getJSONArray("nodes");
        for (int i = 0; i < nodes.size(); i++)
        {
            nodes.getJSONObject(i).put("nodeCode", "NODE_" + i);
            if (i < 4) nodes.getJSONObject(i).put("signMode", 0);
        }
        instance.setInstanceId(100L); instance.setFormKey(4); instance.setCurrentNodeIndex(2);
        instance.setCurrentNodeCode("NODE_2"); instance.setCurrentNodeRound(1);
        instance.setInstanceStatus(com.liangyu.system.enums.WorkflowInstanceStatus.RUNNING.getCode());
        instance.setConfigSnapshot(config.toJSONString());
        when(workflow.selectWorkflowInstanceById(100L)).thenReturn(instance);
        var service = new SfWitnessNoticeServiceImpl();
        ReflectionTestUtils.setField(service, "workflowInstanceService", workflow);
        var stored = complete(); stored.setNoticeId(1L); stored.setWorkflowInstanceId(100L);
        stored.setAttachmentJson("[{\"uid\":\"notice\",\"sectionKey\":\"notice_entry\"}]");
        var common = complete();
        common.setInternalAttendJson("{\"participate\":0,\"waiverReason\":\"合并后放弃\",\"qualityDefaultsApplied\":true}");
        common.setAttachmentJson("[{\"uid\":\"internal\",\"sectionKey\":\"int_attend\"},{\"uid\":\"exec\",\"sectionKey\":\"exec_entry\"}]");
        var row = complete(); row.setExecutionJson("{\"detail\":\"本成员情况\"}"); row.setWitnessResult(3);
        SfWitnessNotice result = ReflectionTestUtils.invokeMethod(service, "batchPayload", stored, common, row, stored, 9L);
        assertEquals(common.getInternalAttendJson(), result.getInternalAttendJson());
        var execution = JSON.parseObject(result.getExecutionJson());
        assertEquals("本成员情况", execution.getString("detail"));
        assertEquals(1, execution.getJSONArray("personnel").size());
        assertEquals(3, result.getWitnessResult());
        assertEquals(List.of("notice_entry", "int_attend", "exec_entry"), JSON.parseArray(result.getAttachmentJson()).stream()
                .map(file -> ((JSONObject) file).getString("sectionKey")).toList());
    }

}
