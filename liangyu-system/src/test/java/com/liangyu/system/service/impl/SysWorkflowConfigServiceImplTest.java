package com.liangyu.system.service.impl;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.alibaba.fastjson2.JSON;
import com.alibaba.fastjson2.JSONArray;
import com.alibaba.fastjson2.JSONObject;
import com.liangyu.common.core.domain.entity.SysDept;
import com.liangyu.common.core.domain.entity.SysUser;
import com.liangyu.common.exception.ServiceException;
import com.liangyu.system.domain.SysWorkflowConfig;
import com.liangyu.system.enums.BusinessFormKey;
import com.liangyu.system.enums.WorkflowConfigStatus;
import com.liangyu.system.mapper.SysDeptMapper;
import com.liangyu.system.mapper.SysWorkflowBusinessScopeMapper;
import com.liangyu.system.mapper.SysWorkflowConfigMapper;
import com.liangyu.system.mapper.SysWorkflowConfigSnapshotMapper;
import com.liangyu.system.mapper.SysUserMapper;
import com.liangyu.system.service.ISysWorkflowInstanceService;
import java.util.LinkedHashSet;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * 流程配置服务测试。
 *
 * 功能职责：验证默认流程模板和工作联系单固定业务节点契约。
 * 输入：流程表单类型及待保存的流程配置 JSON。
 * 输出：标准数值节点类型、保存结果或可修正的配置异常。
 * 约束：不连接数据库，持久化和流程实例依赖均通过 Mockito 模拟。
 */
class SysWorkflowConfigServiceImplTest
{
    private SysWorkflowConfigMapper workflowConfigMapper;
    private SysUserMapper userMapper;
    private SysDeptMapper deptMapper;
    private SysWorkflowBusinessScopeMapper workflowBusinessScopeMapper;
    private SysWorkflowConfigServiceImpl service;

    @BeforeEach
    void setUp()
    {
        workflowConfigMapper = mock(SysWorkflowConfigMapper.class);
        userMapper = mock(SysUserMapper.class);
        deptMapper = mock(SysDeptMapper.class);
        workflowBusinessScopeMapper = mock(SysWorkflowBusinessScopeMapper.class);
        service = new SysWorkflowConfigServiceImpl(
                workflowConfigMapper,
                mock(ISysWorkflowInstanceService.class),
                userMapper,
                deptMapper,
                mock(SysWorkflowConfigSnapshotMapper.class),
                workflowBusinessScopeMapper);
        when(userMapper.selectWorkflowAssignees(any())).thenAnswer(invocation -> {
            @SuppressWarnings("unchecked")
            List<Long> userIds = invocation.getArgument(0, List.class);
            return new LinkedHashSet<>(userIds).stream().map(this::user).toList();
        });
        when(deptMapper.selectDeptById(1L)).thenReturn(dept(1L, "0"));
        when(deptMapper.selectDeptById(2L)).thenReturn(dept(2L, "0,1"));
        when(deptMapper.selectDeptById(3L)).thenReturn(dept(3L, "0"));
        when(workflowBusinessScopeMapper.countBusinessTableColumn(anyString(), eq("dept_id"))).thenReturn(1);
        when(workflowBusinessScopeMapper.countBusinessTableColumn(anyString(), eq("work_area"))).thenReturn(1);
    }

    @Test
    void buildsWorkContactDraftWithNumericNodeTypes()
    {
        SysWorkflowConfig draft = service.buildWorkflowConfigDraft(
                BusinessFormKey.WORK_CONTACT.legacyMenuId());
        JSONArray nodes = JSON.parseObject(draft.getConfigJson()).getJSONArray("nodes");

        assertEquals(5, nodes.size());
        assertEquals(0, nodes.getJSONObject(0).getIntValue("type"));
        assertEquals(1, nodes.getJSONObject(1).getIntValue("type"));
        assertEquals(0, nodes.getJSONObject(2).getIntValue("type"));
        assertEquals(1, nodes.getJSONObject(3).getIntValue("type"));
        assertEquals(3, nodes.getJSONObject(4).getIntValue("type"));
    }

    @Test
    void insertsWorkContactConfigWithFourBusinessNodesAndEndNode()
    {
        SysWorkflowConfig config = validWorkContactConfig();
        when(workflowConfigMapper.insertWorkflowConfig(any(SysWorkflowConfig.class))).thenReturn(1);

        assertEquals(1, service.insertWorkflowConfig(config));

        verify(workflowConfigMapper).insertWorkflowConfig(config);
    }

    @Test
    void insertsLegacyWorkContactConfigWithoutEndNode()
    {
        SysWorkflowConfig config = validWorkContactConfig();
        JSONObject configJson = JSON.parseObject(config.getConfigJson());
        configJson.getJSONArray("nodes").remove(4);
        config.setConfigJson(configJson.toJSONString());
        when(workflowConfigMapper.insertWorkflowConfig(any(SysWorkflowConfig.class))).thenReturn(1);

        assertEquals(1, service.insertWorkflowConfig(config));

        verify(workflowConfigMapper).insertWorkflowConfig(config);
    }

    @Test
    void rejectsWorkContactConfigWithOnlyThreeBusinessNodes()
    {
        SysWorkflowConfig config = validWorkContactConfig();
        JSONObject configJson = JSON.parseObject(config.getConfigJson());
        configJson.getJSONArray("nodes").remove(3);
        config.setConfigJson(configJson.toJSONString());

        ServiceException error = assertThrows(ServiceException.class,
                () -> service.insertWorkflowConfig(config));

        assertEquals("工作联系单流程配置必须恰好包含四个业务节点", error.getMessage());
        verify(workflowConfigMapper, never()).insertWorkflowConfig(any(SysWorkflowConfig.class));
    }

    @Test
    void rejectsWorkContactConfigWithFiveBusinessNodes()
    {
        SysWorkflowConfig config = validWorkContactConfig();
        JSONObject configJson = JSON.parseObject(config.getConfigJson());
        configJson.getJSONArray("nodes").add(4, JSON.parseObject("""
                {"nodeCode":"EXTRA_NODE","name":"额外处理","type":0,"signMode":0,
                 "operatorStrategy":"all","sectionKeys":[],"actions":["submit"],"deadlineDays":0}
                """));
        config.setConfigJson(configJson.toJSONString());

        ServiceException error = assertThrows(ServiceException.class,
                () -> service.insertWorkflowConfig(config));

        assertEquals("工作联系单流程配置必须恰好包含四个业务节点", error.getMessage());
        verify(workflowConfigMapper, never()).insertWorkflowConfig(any(SysWorkflowConfig.class));
    }

    @Test
    void rejectsWorkContactConfigWithMultipleEndNodes()
    {
        SysWorkflowConfig config = validWorkContactConfig();
        JSONObject configJson = JSON.parseObject(config.getConfigJson());
        JSONArray nodes = configJson.getJSONArray("nodes");
        nodes.add(JSON.parseObject(nodes.getJSONObject(nodes.size() - 1).toJSONString()));
        config.setConfigJson(configJson.toJSONString());

        ServiceException error = assertThrows(ServiceException.class,
                () -> service.insertWorkflowConfig(config));

        assertEquals("工作联系单流程结束节点只能配置一个且必须位于最后", error.getMessage());
        verify(workflowConfigMapper, never()).insertWorkflowConfig(any(SysWorkflowConfig.class));
    }

    @Test
    void rejectsWorkContactConfigWithMisplacedSection()
    {
        SysWorkflowConfig config = validWorkContactConfig();
        JSONObject configJson = JSON.parseObject(config.getConfigJson());
        configJson.getJSONArray("nodes").getJSONObject(1)
                .put("sectionKeys", JSON.parseArray("[\"stage3_biz\"]"));
        config.setConfigJson(configJson.toJSONString());

        ServiceException error = assertThrows(ServiceException.class,
                () -> service.insertWorkflowConfig(config));

        assertEquals("工作联系单流程第2节点只能映射「stage2_pm」业务分块", error.getMessage());
        verify(workflowConfigMapper, never()).insertWorkflowConfig(any(SysWorkflowConfig.class));
    }

    @Test
    void rejectsWorkContactConfigWithEndNodeBeforeBusinessNodes()
    {
        SysWorkflowConfig config = validWorkContactConfig();
        JSONObject configJson = JSON.parseObject(config.getConfigJson());
        JSONArray nodes = configJson.getJSONArray("nodes");
        JSONObject endNode = nodes.getJSONObject(nodes.size() - 1);
        nodes.remove(nodes.size() - 1);
        nodes.add(2, endNode);
        config.setConfigJson(configJson.toJSONString());

        ServiceException error = assertThrows(ServiceException.class,
                () -> service.insertWorkflowConfig(config));

        assertEquals("工作联系单流程结束节点只能配置一个且必须位于最后", error.getMessage());
        verify(workflowConfigMapper, never()).insertWorkflowConfig(any(SysWorkflowConfig.class));
    }

    @Test
    void allowsDuplicateDepartmentFilterForSpecifiedAssignee()
    {
        SysWorkflowConfig config = validWorkContactConfig();
        useRuleStrategy(config, 1, "department", """
                [
                  {"scopeId":1,"scope":"测试部门","roleId":1,"role":"核电","staffIds":[1],"staff":["核电T1"]},
                  {"scopeId":1,"scope":"测试部门","roleId":1,"role":"核电","staffIds":[2],"staff":["核电T2"]}
                ]
                """);
        when(workflowConfigMapper.insertWorkflowConfig(any(SysWorkflowConfig.class))).thenReturn(1);

        assertEquals(1, service.insertWorkflowConfig(config));

        verify(workflowConfigMapper).insertWorkflowConfig(config);
    }

    @Test
    void rejectsDuplicateDepartmentForDepartmentAssignee()
    {
        SysWorkflowConfig config = validWorkContactConfig();
        useRuleStrategy(config, 1, "departmentAssignee", """
                [
                  {"scopeId":1,"scope":"测试部门","staffIds":[1],"staff":["核电T1"]},
                  {"scopeId":1,"scope":"测试部门","staffIds":[2],"staff":["核电T2"]}
                ]
                """);

        ServiceException error = assertThrows(ServiceException.class,
                () -> service.insertWorkflowConfig(config));

        assertEquals("第2个节点部门不能重复配置", error.getMessage());
        verify(workflowConfigMapper, never()).insertWorkflowConfig(any(SysWorkflowConfig.class));
    }

    @Test
    void rejectsParentAndChildDepartmentForDepartmentAssignee()
    {
        SysWorkflowConfig config = validWorkContactConfig();
        useRuleStrategy(config, 1, "departmentAssignee", """
                [
                  {"scopeId":1,"scope":"测试部门","staffIds":[1],"staff":["核电T1"]},
                  {"scopeId":2,"scope":"测试子部门","staffIds":[2],"staff":["核电T2"]}
                ]
                """);

        ServiceException error = assertThrows(ServiceException.class,
                () -> service.insertWorkflowConfig(config));

        assertEquals("第2个节点已选部门不能存在上下级关系", error.getMessage());
        verify(workflowConfigMapper, never()).insertWorkflowConfig(any(SysWorkflowConfig.class));
    }

    @Test
    void rejectsDuplicateWorkAreaForWorkAreaAssignee()
    {
        SysWorkflowConfig config = validWorkContactConfig();
        useRuleStrategy(config, 1, "workAreaAssignee", """
                [
                  {"scope":"一工区","staffIds":[1],"staff":["核电T1"]},
                  {"scope":"一工区","staffIds":[2],"staff":["核电T2"]}
                ]
                """);

        ServiceException error = assertThrows(ServiceException.class,
                () -> service.insertWorkflowConfig(config));

        assertEquals("第2个节点工区不能重复配置", error.getMessage());
        verify(workflowConfigMapper, never()).insertWorkflowConfig(any(SysWorkflowConfig.class));
    }

    @Test
    void rejectsDuplicateFinalAssignee()
    {
        SysWorkflowConfig config = validWorkContactConfig();
        useDirectRoleAssignee(config, 1, "[1,1]", "[\"核电T1\",\"核电T1\"]");

        ServiceException error = assertThrows(ServiceException.class,
                () -> service.insertWorkflowConfig(config));

        assertEquals("第2个节点办理人不能重复：1", error.getMessage());
        verify(workflowConfigMapper, never()).insertWorkflowConfig(any(SysWorkflowConfig.class));
    }

    /**
     * 构造可通过通用校验的工作联系单流程配置。
     * 输入：无。
     * 输出：四个业务节点和一个末尾结束节点的停用配置。
     * 约束：所有业务节点使用所有人办理，避免依赖真实用户和组织数据。
     */
    private SysWorkflowConfig validWorkContactConfig()
    {
        SysWorkflowConfig config = new SysWorkflowConfig();
        config.setFlowCode("WORK_CONTACT_FLOW");
        config.setFlowName("工作联系单流程");
        config.setFormKey(BusinessFormKey.WORK_CONTACT.code());
        config.setVersion("V1");
        config.setStatus(WorkflowConfigStatus.DISABLED.getCode());
        config.setConfigJson("""
                {
                  "sections":[
                    {"key":"stage1_info","name":"信息录入","required":true},
                    {"key":"stage2_pm","name":"项目经理协调","required":true},
                    {"key":"stage3_biz","name":"业务部门处理","required":true},
                    {"key":"stage4_audit","name":"审核","required":true}
                  ],
                  "nodes":[
                    {"nodeCode":"INFO_ENTRY","name":"信息录入","type":0,"signMode":0,
                     "operatorStrategy":"all","sectionKeys":["stage1_info"],"actions":["submit"],"deadlineDays":0},
                    {"nodeCode":"PROJECT_MANAGER","name":"项目经理协调","type":1,"signMode":0,
                     "operatorStrategy":"all","sectionKeys":["stage2_pm"],"actions":["submit","reject"],"deadlineDays":0},
                    {"nodeCode":"BUSINESS_PROCESS","name":"业务部门处理","type":0,"signMode":0,
                     "operatorStrategy":"all","sectionKeys":["stage3_biz"],"actions":["submit"],"deadlineDays":0},
                    {"nodeCode":"AUDIT","name":"审核","type":1,"signMode":0,
                     "operatorStrategy":"all","sectionKeys":["stage4_audit"],"actions":["submit","reject"],"deadlineDays":0},
                    {"nodeCode":"COMPLETED","name":"完成","type":3,"role":"系统",
                     "sectionKeys":[],"actions":[],"deadlineDays":0}
                  ],
                  "areaQualityMap":[]
                }
                """);
        return config;
    }

    private void useRuleStrategy(SysWorkflowConfig config, int nodeIndex, String strategy, String rulesJson)
    {
        JSONObject configJson = JSON.parseObject(config.getConfigJson());
        JSONObject node = configJson.getJSONArray("nodes").getJSONObject(nodeIndex);
        node.put("operatorStrategy", strategy);
        JSONObject operatorConfig = new JSONObject();
        operatorConfig.put("role", "");
        operatorConfig.put("operatorUsers", new JSONArray());
        operatorConfig.put("operatorUserIds", new JSONArray());
        operatorConfig.put("operatorRules", JSON.parseArray(rulesJson));
        JSONObject operatorConfigs = new JSONObject();
        operatorConfigs.put(strategy, operatorConfig);
        node.put("operatorConfigs", operatorConfigs);
        config.setConfigJson(configJson.toJSONString());
    }

    private void useDirectRoleAssignee(SysWorkflowConfig config, int nodeIndex, String userIdsJson, String namesJson)
    {
        JSONObject configJson = JSON.parseObject(config.getConfigJson());
        JSONObject node = configJson.getJSONArray("nodes").getJSONObject(nodeIndex);
        node.put("operatorStrategy", "role");
        JSONObject operatorConfig = new JSONObject();
        operatorConfig.put("role", "核电");
        operatorConfig.put("roleId", 1);
        operatorConfig.put("operatorUsers", JSON.parseArray(namesJson));
        operatorConfig.put("operatorUserIds", JSON.parseArray(userIdsJson));
        operatorConfig.put("operatorRules", new JSONArray());
        JSONObject operatorConfigs = new JSONObject();
        operatorConfigs.put("role", operatorConfig);
        node.put("operatorConfigs", operatorConfigs);
        config.setConfigJson(configJson.toJSONString());
    }

    private SysUser user(Long userId)
    {
        SysUser user = new SysUser(userId);
        user.setNickName("核电T" + userId);
        return user;
    }

    private SysDept dept(Long deptId, String ancestors)
    {
        SysDept dept = new SysDept();
        dept.setDeptId(deptId);
        dept.setAncestors(ancestors);
        dept.setDeptName("部门" + deptId);
        return dept;
    }
}
