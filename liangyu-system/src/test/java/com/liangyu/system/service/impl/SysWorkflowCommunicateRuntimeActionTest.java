package com.liangyu.system.service.impl;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.alibaba.fastjson2.JSONArray;
import com.alibaba.fastjson2.JSONObject;
import com.liangyu.system.domain.SysWorkflowInstance;
import com.liangyu.system.domain.SysWorkflowTask;
import com.liangyu.system.enums.WorkflowInstanceStatus;
import com.liangyu.system.enums.WorkflowTaskStatus;
import com.liangyu.system.mapper.SysNotificationMapper;
import com.liangyu.system.mapper.SysUserMapper;
import com.liangyu.system.mapper.SysWorkflowBusinessScopeMapper;
import com.liangyu.system.mapper.SysWorkflowConfigMapper;
import com.liangyu.system.mapper.SysWorkflowConfigSnapshotMapper;
import com.liangyu.system.mapper.SysWorkflowInstanceMapper;
import com.liangyu.system.mapper.SysWorkflowLogMapper;
import com.liangyu.system.mapper.SysWorkflowMessageMapper;
import com.liangyu.system.mapper.SysWorkflowTaskMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class SysWorkflowCommunicateRuntimeActionTest
{
    private SysWorkflowInstanceMapper instanceMapper;
    private SysWorkflowTaskMapper taskMapper;
    private SysWorkflowMessageMapper messageMapper;
    private SysWorkflowInstanceServiceImpl service;

    @BeforeEach
    void setUp()
    {
        instanceMapper = mock(SysWorkflowInstanceMapper.class);
        taskMapper = mock(SysWorkflowTaskMapper.class);
        messageMapper = mock(SysWorkflowMessageMapper.class);

        service = new SysWorkflowInstanceServiceImpl(
                mock(SysWorkflowConfigMapper.class),
                instanceMapper,
                mock(SysWorkflowConfigSnapshotMapper.class),
                mock(SysUserMapper.class),
                taskMapper,
                mock(SysWorkflowLogMapper.class),
                mock(SysNotificationMapper.class),
                messageMapper,
                mock(SysWorkflowBusinessScopeMapper.class)
        );
    }

    private SysWorkflowInstance createRcaRunningInstance(Long instanceId)
    {
        SysWorkflowInstance instance = new SysWorkflowInstance();
        instance.setInstanceId(instanceId);
        instance.setFormKey(3); // RCA
        instance.setInstanceStatus(WorkflowInstanceStatus.RUNNING.getCode());
        instance.setCurrentNodeRound(1);
        instance.setCurrentNodeIndex(1);
        instance.setCurrentNodeCode("ANALYSIS");
        instance.setCurrentNodeName("组织原因分析");

        String snapshotJson = "{\"nodes\":["
                + "{\"nodeCode\":\"PROBLEM\",\"name\":\"问题登记\",\"actions\":[\"submit\",\"communicate\"]},"
                + "{\"nodeCode\":\"ANALYSIS\",\"name\":\"组织原因分析\",\"actions\":[\"submit\",\"reject\",\"communicate\"],\"assignees\":[{\"userId\":100,\"userName\":\"主办理人\"}]},"
                + "{\"nodeCode\":\"CAUSE_REVIEW\",\"name\":\"原因审核\",\"actions\":[\"submit\",\"communicate\"]}"
                + "]}";
        instance.setConfigSnapshot(snapshotJson);
        return instance;
    }

    private JSONObject findAction(JSONObject runtimeResult, String actionCode)
    {
        JSONArray actions = runtimeResult.getJSONArray("actions");
        if (actions == null) return null;
        for (int i = 0; i < actions.size(); i++)
        {
            JSONObject action = actions.getJSONObject(i);
            if (actionCode.equals(action.getString("code")))
            {
                return action;
            }
        }
        return null;
    }

    @Test
    void rcaAssistFillTaskHolderHasCommunicateActionEnabledWhileSubmitRemainsDisabled()
    {
        Long instanceId = 1001L;
        Long assistUserId = 200L;
        SysWorkflowInstance instance = createRcaRunningInstance(instanceId);
        when(instanceMapper.selectWorkflowInstanceById(instanceId)).thenReturn(instance);

        // 协填任务：不在当前节点 assignees 中，且标记为追加办理人
        SysWorkflowTask assistTask = new SysWorkflowTask();
        assistTask.setTaskId(501L);
        assistTask.setInstanceId(instanceId);
        assistTask.setNodeCode("ANALYSIS");
        assistTask.setNodeRound(1);
        assistTask.setAssigneeUserId(assistUserId);
        assistTask.setRemark("当前节点追加办理人");
        assistTask.setTaskStatus(WorkflowTaskStatus.PENDING.getCode());

        when(taskMapper.selectPendingWorkflowTask(eq(instanceId), eq(1), eq(assistUserId), eq(0), eq(0), eq(1)))
                .thenReturn(assistTask);

        JSONObject result = service.selectWorkflowRuntimeActions(3, null, instanceId, "detail", assistUserId);
        assertNotNull(result);

        JSONObject communicateAction = findAction(result, "communicate");
        assertNotNull(communicateAction, "应包含沟通动作");
        assertTrue(communicateAction.getBoolean("visible"), "沟通动作应可见");
        assertTrue(communicateAction.getBoolean("enabled"), "协填人员沟通动作应为启用状态");

        JSONObject submitAction = findAction(result, "submit");
        assertNotNull(submitAction);
        assertFalse(submitAction.getBoolean("enabled"), "协填人员主提交动作应保持禁用");
        assertEquals("当前用户不是该节点办理人", submitAction.getString("disabledReason"));
    }

    @Test
    void messageRecipientHasCommunicateActionEnabledWithoutPendingTask()
    {
        Long instanceId = 1002L;
        Long recipientUserId = 300L;
        SysWorkflowInstance instance = createRcaRunningInstance(instanceId);
        when(instanceMapper.selectWorkflowInstanceById(instanceId)).thenReturn(instance);

        // 无待办任务
        when(taskMapper.selectPendingWorkflowTask(eq(instanceId), anyInt(), eq(recipientUserId), anyInt(), anyInt(), anyInt()))
                .thenReturn(null);
        // 但存在沟通消息接收记录
        when(messageMapper.existsWorkflowMessageRecipientByInstanceId(instanceId, recipientUserId)).thenReturn(true);

        JSONObject result = service.selectWorkflowRuntimeActions(3, null, instanceId, "detail", recipientUserId);
        assertNotNull(result);

        JSONObject communicateAction = findAction(result, "communicate");
        assertNotNull(communicateAction);
        assertTrue(communicateAction.getBoolean("visible"));
        assertTrue(communicateAction.getBoolean("enabled"), "沟通消息接收人应允许沟通");
    }

    @Test
    void unrelatedUserHasCommunicateActionDisabledWithReason()
    {
        Long instanceId = 1003L;
        Long unrelatedUserId = 999L;
        SysWorkflowInstance instance = createRcaRunningInstance(instanceId);
        when(instanceMapper.selectWorkflowInstanceById(instanceId)).thenReturn(instance);

        when(taskMapper.selectPendingWorkflowTask(eq(instanceId), anyInt(), eq(unrelatedUserId), anyInt(), anyInt(), anyInt()))
                .thenReturn(null);
        when(messageMapper.existsWorkflowMessageRecipientByInstanceId(instanceId, unrelatedUserId)).thenReturn(false);

        JSONObject result = service.selectWorkflowRuntimeActions(3, null, instanceId, "detail", unrelatedUserId);
        assertNotNull(result);

        JSONObject communicateAction = findAction(result, "communicate");
        assertNotNull(communicateAction);
        assertTrue(communicateAction.getBoolean("visible"));
        assertFalse(communicateAction.getBoolean("enabled"), "无待办且非接收人沟通动作应禁用");
        assertEquals("当前用户不是该节点办理人", communicateAction.getString("disabledReason"));
    }
}
