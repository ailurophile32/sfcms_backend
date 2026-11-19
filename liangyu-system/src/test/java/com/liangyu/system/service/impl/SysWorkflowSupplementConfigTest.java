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
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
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
    void removedSupplementConfigurationIsDiscardedAndNotPartOfRuntimeFingerprint()
    {
        var service = new SysWorkflowConfigServiceImpl(null, null, null, null);
        for (var form : List.of(com.liangyu.system.enums.BusinessFormKey.WITNESS_NOTICE,
                com.liangyu.system.enums.BusinessFormKey.SUPPLIER_WITNESS_NOTICE))
        {
            String normalized = ReflectionTestUtils.invokeMethod(service, "normalizeConfigJson",
                    "{\"nodes\":[{\"name\":\"客户出席\",\"type\":0,\"sectionKeys\":[\"cust_attend\"],\"supplementUserIds\":[7]}]}", form);
            assertFalse(JSON.parseObject(normalized).getJSONArray("nodes").getJSONObject(0).containsKey("supplementUserIds"));
        }
        JSONArray nodes = JSON.parseArray("[{\"nodeCode\":\"CUSTOMER\",\"type\":0,\"sectionKeys\":[\"cust_attend\"],\"supplementUserIds\":[7]}]");
        JSONArray canonical = ReflectionTestUtils.invokeMethod(service, "canonicalRuntimeNodes", nodes);
        assertFalse(canonical.getJSONObject(0).containsKey("supplementUserIds"));
        var instance = new com.liangyu.system.domain.SysWorkflowInstance();
        instance.setConfigSnapshot("{\"nodes\":" + nodes + "}");
        assertFalse(WitnessNoticeSupplementSupport.containsUser(instance, 7L));
        instance.setConfigSnapshot("{\"witnessProjectManager\":{\"userId\":8},\"nodes\":" + nodes + "}");
        assertFalse(WitnessNoticeSupplementSupport.containsUser(instance, 7L));
        assertTrue(WitnessNoticeSupplementSupport.containsUser(instance, 8L));
    }

    @ParameterizedTest
    @ValueSource(ints = {4, 8})
    void selectedProjectManagerReceivesOnlyInstanceViewPermissionsAndOldConfigGrantsNothing(int formKey)
    {
        ISysWorkflowInstanceService workflow = mock(ISysWorkflowInstanceService.class);
        ISysMenuService menus = mock(ISysMenuService.class);
        SysWorkflowConfigMapper configs = mock(SysWorkflowConfigMapper.class);
        SysWorkflowTaskMapper tasks = mock(SysWorkflowTaskMapper.class);
        var service = new WorkflowDynamicPermissionServiceImpl(workflow, menus, configs, mock(SysWorkflowConfigSnapshotMapper.class), mock(SysWorkflowMessageMapper.class), tasks);
        SysWorkflowConfig config = new SysWorkflowConfig(); config.setFormKey(formKey);
        config.setConfigJson("{\"nodes\":[{\"sectionKeys\":[\"cust_attend\"],\"supplementUserIds\":[7]}]}");
        when(configs.selectEnabledWorkflowConfigs()).thenReturn(List.of(config));
        var snapshot = ReflectionTestUtils.invokeMethod(service, "buildDynamicPermissionSnapshot", 7L);
        assertEquals(Set.of(), ReflectionTestUtils.getField(snapshot, "viewFormKeys"));
        assertEquals(Set.of(), ReflectionTestUtils.getField(snapshot, "actionFormKeys"));
        when(tasks.existsWorkflowSupplementParticipant(formKey, 7L)).thenReturn(true);
        snapshot = ReflectionTestUtils.invokeMethod(service, "buildDynamicPermissionSnapshot", 7L);
        assertEquals(Set.of(formKey), ReflectionTestUtils.getField(snapshot, "viewFormKeys"));
        assertTrue(service.hasWorkflowViewPermission(formKey, 7L));
        assertFalse(service.hasWorkflowActionPermission(formKey, 7L));
        assertTrue(service.isWitnessSupplementOnlyViewer(7L));
    }
}
