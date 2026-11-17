package com.liangyu.system.service.impl;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

import com.alibaba.fastjson2.JSON;
import com.alibaba.fastjson2.JSONArray;
import com.alibaba.fastjson2.JSONObject;
import com.liangyu.common.core.domain.entity.SysUser;
import com.liangyu.common.exception.ServiceException;
import com.liangyu.system.domain.SysWorkflowConfig;
import com.liangyu.system.domain.SysWorkflowConfigSnapshot;
import com.liangyu.system.mapper.*;
import com.liangyu.system.service.ISysMenuService;
import com.liangyu.system.service.ISysWorkflowInstanceService;
import com.liangyu.system.utils.WitnessNoticeSupplementSupport;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

class SysWorkflowSupplementConfigTest
{
    @Test void supplierPresetAssigneeCannotBeEmptyWhileFactoryStillUsesAgreementOwner()
    {
        var service = new SysWorkflowConfigServiceImpl(null, null, null, null);
        JSONObject node = JSON.parseObject("{\"name\":\"客户出席\",\"type\":0,\"sectionKeys\":[\"cust_attend\"],\"operatorStrategy\":1,\"signMode\":0,\"actions\":[\"submit\"],\"witnessAlternateUserIds\":[]}");
        assertDoesNotThrow(() -> ReflectionTestUtils.invokeMethod(service, "validateNode", node, 2, false, 4));
        var error = assertThrows(ServiceException.class, () -> ReflectionTestUtils.invokeMethod(service, "validateNode", node, 2, false, 8));
        assertTrue(error.getMessage().contains("供方客户出席"));
    }

    @Test
    void validatesRealUsersAndCanonicalizesIdsButAllowsEmptyList()
    {
        SysUserMapper users = mock(SysUserMapper.class);
        SysUser user = new SysUser(); user.setUserId(7L);
        when(users.selectWorkflowAssignees(List.of(7L))).thenReturn(List.of(user));
        var service = new SysWorkflowConfigServiceImpl(mock(SysWorkflowConfigMapper.class), mock(ISysWorkflowInstanceService.class), users, mock(SysWorkflowConfigSnapshotMapper.class));
        JSONObject node = JSON.parseObject("{\"sectionKeys\":[\"cust_attend\"],\"supplementUserIds\":[\"7\"]}");
        ReflectionTestUtils.invokeMethod(service, "validateSupplementUsers", node, 4);
        assertEquals(Long.valueOf(7), node.getJSONArray("supplementUserIds").getLong(0));
        assertInstanceOf(Long.class, node.getJSONArray("supplementUserIds").get(0));
        node.put("supplementUserIds", new JSONArray());
        ReflectionTestUtils.invokeMethod(service, "validateSupplementUsers", node, 4);
        node.put("supplementUserIds", JSONArray.of(99));
        assertThrows(ServiceException.class, () -> ReflectionTestUtils.invokeMethod(service, "validateSupplementUsers", node, 4));
        node.put("supplementUserIds", JSONArray.of(7, 7));
        assertThrows(ServiceException.class, () -> ReflectionTestUtils.invokeMethod(service, "validateSupplementUsers", node, 4));
        node.put("supplementUserIds", JSONArray.of(7));
        assertThrows(ServiceException.class, () -> ReflectionTestUtils.invokeMethod(service, "validateSupplementUsers", node, 3));
        String normalized = ReflectionTestUtils.invokeMethod(service, "normalizeConfigJson",
                "{\"nodes\":[{\"name\":\"客户出席\",\"type\":0,\"sectionKeys\":[\"cust_attend\"],\"supplementUserIds\":[\"7\"]}]}",
                com.liangyu.system.enums.BusinessFormKey.WITNESS_NOTICE);
        assertInstanceOf(Number.class, JSON.parseObject(normalized).getJSONArray("nodes").getJSONObject(0).getJSONArray("supplementUserIds").get(0));
    }

    @Test
    void supplementUserIdsAreIncludedInFingerprintAndSurviveFreezingWithoutBecomingAssignees()
    {
        var config = new SysWorkflowConfigServiceImpl(null, null, null, null);
        JSONArray nodes = JSON.parseArray("[{\"nodeCode\":\"CUSTOMER\",\"type\":0,\"sectionKeys\":[\"cust_attend\"],\"witnessAlternateUserIds\":[],\"supplementUserIds\":[7]}]");
        JSONArray normalized = ReflectionTestUtils.invokeMethod(config, "canonicalRuntimeNodes", nodes);
        assertNotNull(normalized);
        assertEquals(JSONArray.of(7), normalized.getJSONObject(0).getJSONArray("supplementUserIds"));
        var workflow = new SysWorkflowInstanceServiceImpl(mock(SysWorkflowConfigMapper.class), mock(SysWorkflowInstanceMapper.class),
                mock(SysWorkflowConfigSnapshotMapper.class), mock(SysUserMapper.class), mock(SysDeptMapper.class),
                mock(SysWorkflowTaskMapper.class), mock(SysWorkflowLogMapper.class), mock(SysNotificationMapper.class), mock(SysWorkflowMessageMapper.class));
        JSONObject source = new JSONObject(); source.put("nodes", nodes);
        String frozen = ReflectionTestUtils.invokeMethod(workflow, "freezeAssigneeSnapshot", source.toJSONString());
        JSONObject frozenNode = JSON.parseObject(frozen).getJSONArray("nodes").getJSONObject(0);
        assertEquals(JSONArray.of(7), frozenNode.getJSONArray("supplementUserIds"));
        assertTrue(frozenNode.getJSONArray("assignees").isEmpty());
        assertTrue(WitnessNoticeSupplementSupport.containsUser(JSON.parseObject(frozen).getJSONArray("nodes"), 7L));
    }

    @Test
    void configuredSupplementUsersReceiveOnlyViewPermissionsAndHistoricalSnapshotKeepsAccess()
    {
        ISysWorkflowInstanceService workflow = mock(ISysWorkflowInstanceService.class);
        ISysMenuService menus = mock(ISysMenuService.class);
        SysWorkflowConfigMapper configs = mock(SysWorkflowConfigMapper.class);
        SysWorkflowTaskMapper tasks = mock(SysWorkflowTaskMapper.class);
        var service = new WorkflowDynamicPermissionServiceImpl(workflow, menus, configs, mock(SysWorkflowConfigSnapshotMapper.class), mock(SysWorkflowMessageMapper.class), tasks);
        SysWorkflowConfig config = new SysWorkflowConfig(); config.setFormKey(4);
        config.setConfigJson("{\"nodes\":[{\"sectionKeys\":[\"cust_attend\"],\"supplementUserIds\":[7]}]}");
        when(configs.selectEnabledWorkflowConfigs()).thenReturn(List.of(config));
        var snapshot = ReflectionTestUtils.invokeMethod(service, "buildDynamicPermissionSnapshot", 7L);
        assertEquals(Set.of(4), ReflectionTestUtils.getField(snapshot, "viewFormKeys"));
        assertEquals(Set.of(), ReflectionTestUtils.getField(snapshot, "actionFormKeys"));
        when(tasks.existsWorkflowSupplementParticipant(4, 7L)).thenReturn(true);
        assertTrue(service.hasWorkflowViewPermission(4, 7L));
        assertFalse(service.hasWorkflowActionPermission(4, 7L));
        assertTrue(service.isWitnessSupplementOnlyViewer(7L));
    }
}
