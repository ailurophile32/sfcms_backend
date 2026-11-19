package com.liangyu.system.service.impl;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.times;

import com.alibaba.fastjson2.JSONArray;
import com.alibaba.fastjson2.JSONObject;
import com.liangyu.common.core.domain.entity.SysMenu;
import com.liangyu.common.core.domain.entity.SysUser;
import com.liangyu.common.core.domain.entity.SysDept;
import com.liangyu.common.exception.ServiceException;
import com.liangyu.system.domain.SysWorkflowMessage;
import com.liangyu.system.domain.SysWorkflowMessageRecipient;
import com.liangyu.system.domain.SysWorkflowInstance;
import com.liangyu.system.domain.SysWorkflowTask;
import com.liangyu.system.domain.SysWorkflowConfig;
import com.liangyu.system.domain.SysWorkflowConfigSnapshot;
import com.liangyu.system.enums.WorkflowInstanceStatus;
import com.liangyu.system.enums.BusinessFormKey;
import com.liangyu.system.enums.WorkflowTaskRecordType;
import com.liangyu.system.enums.WorkflowTaskStatus;
import com.liangyu.system.mapper.SysDeptMapper;
import com.liangyu.system.mapper.SysNotificationMapper;
import com.liangyu.system.mapper.SysUserMapper;
import com.liangyu.system.mapper.SysWorkflowConfigMapper;
import com.liangyu.system.mapper.SysWorkflowConfigSnapshotMapper;
import com.liangyu.system.mapper.SysWorkflowInstanceMapper;
import com.liangyu.system.mapper.SysWorkflowLogMapper;
import com.liangyu.system.mapper.SysWorkflowMessageMapper;
import com.liangyu.system.mapper.SysWorkflowTaskMapper;
import com.liangyu.system.service.ISysMenuService;
import com.liangyu.system.service.IWorkflowDynamicPermissionService;
import com.liangyu.system.service.ISysWorkflowInstanceService;
import com.liangyu.system.utils.WorkflowNodeActions;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.junit.jupiter.params.provider.CsvSource;
import org.apache.ibatis.builder.xml.XMLMapperBuilder;
import org.apache.ibatis.session.Configuration;
import org.springframework.beans.factory.support.StaticListableBeanFactory;
import org.springframework.test.util.ReflectionTestUtils;

/** 沟通与驳回按冻结动作授权；覆盖协填隔离、接收人预检和流转前原子阻断。 */
@org.junit.jupiter.api.extension.ExtendWith(com.liangyu.system.utils.IntegrityTestSupport.class)
class SysWorkflowCommunicateRuntimeActionTest
{
    @Test
    void witnessOwnerAndAlternatesAllHaveTasksButOnlyOwnerIsNotified()
    {
        var noticeMapper = mock(com.liangyu.system.mapper.SfWitnessNoticeMapper.class);
        var agreementMapper = mock(com.liangyu.system.mapper.SfSupervisionAgreementMapper.class);
        ReflectionTestUtils.setField(service, "witnessBatchMapper", noticeMapper);
        ReflectionTestUtils.setField(service, "witnessAgreementMapper", agreementMapper);
        var notice = new com.liangyu.system.domain.SfWitnessNotice();
        notice.setJobNo("JOB-A");
        var agreement = new com.liangyu.system.domain.SfSupervisionAgreement();
        agreement.setAgreementId(50L);
        agreement.setOwnerNames("100/999");
        when(noticeMapper.selectWitnessNoticeById(88L)).thenReturn(notice);
        when(agreementMapper.selectCurrentSupervisionAgreementByJobNo("JOB-A")).thenReturn(agreement);
        List<SysUser> people = List.of(activeUser(100L), activeUser(200L));
        when(userMapper.selectWorkflowAssignees(any())).thenReturn(people);
        JSONObject node = JSONObject.parseObject("{\"type\":0,\"nodeCode\":\"CUSTOMER\",\"name\":\"客户出席\",\"witnessAlternateUserIds\":[200,100],\"sectionKeys\":[\"cust_attend\"]}");
        JSONObject root = new JSONObject();
        root.put("nodes", JSONArray.of(node));
        ReflectionTestUtils.invokeMethod(service, "initializeWitnessNoticeOwners", 4, 88L, root);
        assertEquals(List.of(100L, 200L), node.getJSONArray("ownerDefaultUserIds").toJavaList(Long.class));
        assertEquals(0, node.getIntValue("signMode"));
        SysWorkflowInstance instance = createRcaRunningInstance(1000L);
        instance.setFormKey(4);
        instance.setConfigSnapshot(root.toJSONString());
        ReflectionTestUtils.invokeMethod(service, "createNodeTasks", instance, node, false);
        @SuppressWarnings("unchecked")
        org.mockito.ArgumentCaptor<List<SysWorkflowTask>> captured = org.mockito.ArgumentCaptor.forClass(List.class);
        verify(taskMapper).insertWorkflowTasks(captured.capture());
        assertEquals(List.of(100L, 200L), captured.getValue().stream().map(SysWorkflowTask::getAssigneeUserId).toList());
        assertEquals(List.of(1, 0), captured.getValue().stream().map(SysWorkflowTask::getNoticeEnabled).toList());
    }

    @Test
    void unqualifiedWitnessEndsAtExecutionWithoutCreatingCloseTasks()
    {
        SysWorkflowInstance instance = rejectInstance(4);
        JSONObject root = JSONObject.parseObject(instance.getConfigSnapshot());
        root.getJSONArray("nodes").getJSONObject(1).put("sectionKeys", JSONArray.of("exec_entry"));
        instance.setConfigSnapshot(root.toJSONString());
        SysWorkflowTask task = new SysWorkflowTask();
        task.setTaskId(55L);
        task.setAssigneeUserId(100L);
        task.setInstanceId(instance.getInstanceId());
        task.setNodeIndex(1);
        task.setNodeRound(1);
        task.setTaskStatus(WorkflowTaskStatus.PENDING.getCode());
        when(taskMapper.selectPendingWorkflowTask(eq(instance.getInstanceId()), anyInt(), eq(100L), anyInt(), anyInt(), anyInt()))
                .thenReturn(task);
        service.finishUnqualifiedWitnessNotice(instance.getInstanceId(), 100L, "handler");
        assertEquals(WorkflowInstanceStatus.TERMINATED.getCode(), instance.getInstanceStatus());
        assertEquals(1, instance.getCurrentNodeIndex());
        assertEquals(WorkflowTaskStatus.DONE.getCode(), task.getTaskStatus());
        verify(taskMapper, never()).insertWorkflowTasks(any());
        verify(logMapper).insertWorkflowLog(any());
    }

    /** 历史节点仍识别动作别名，但这些权限不能替代首节点发起所需的新增权限。 */
    @Test
    void allAssigneesUseBusinessMenuActionAliasesWithoutGrantingLaterNodes()
    {
        SysUser actor = activeUser(100L);
        for (Object[] rule : List.of(new Object[] {5, 158L, "plan_basic", "issue"},
                new Object[] {1, 221L, "stage1_info", "start"},
                new Object[] {5, 158L, "area_confirm", "confirm"}))
        {
            int formKey = (int) rule[0];
            JSONObject json = firstNodeConfig(0);
            JSONObject first = json.getJSONArray("nodes").getJSONObject(0);
            first.put("sectionKeys", JSONArray.of(rule[2]));
            configurePublishedFirstNode(formKey, json);
            List<String> keys = List.of("submit", (String) rule[3]);
            when(userMapper.selectWorkflowActionAssignees((Long) rule[1], keys)).thenReturn(List.of(actor));
            when(userMapper.hasWorkflowStartAddPermission((Long) rule[1], 100L)).thenReturn(false);
            assertFalse(service.isFirstNodeAssignee(formKey, 100L));
            when(userMapper.hasWorkflowStartAddPermission((Long) rule[1], 100L)).thenReturn(true);
            assertTrue(service.isFirstNodeAssignee(formKey, 100L));
            assertFalse(service.isFirstNodeAssignee(formKey, 200L));
            assertTrue(service.prepareUnstartedWorkflow(formKey, 100L, false).getBooleanValue("canSubmit"));
            JSONArray resolved = ReflectionTestUtils.invokeMethod(service, "resolveAllAssigneeArray", BusinessFormKey.fromCode(formKey), first);
            assertEquals(100L, resolved.getJSONObject(0).getLong("userId"));
            first.put("sectionKeys", JSONArray.of(formKey == 5 ? "notice_ready" : "stage2_pm"));
            assertFalse((Boolean) ReflectionTestUtils.invokeMethod(service, "isConfiguredNodeAssignee", formKey, first, 100L));
        }
    }

    /** 七类业务共用首节点判权；数值/旧文字策略、有权/无权及空候选必须与预览、列表保持一致。 */
    @ParameterizedTest
    @ValueSource(ints = {0, 1, 2, 3, 4, 5, 6})
    void allFirstNodeUsesMenuAddPermissionAcrossBusinessForms(int formKey)
    {
        BusinessFormKey form = BusinessFormKey.fromCode(formKey);
        for (Object strategy : List.of(0, "all"))
        {
            JSONObject config = firstNodeConfig(strategy);
            configurePublishedFirstNode(formKey, config);
            SysUser actor = activeUser(100L);
            SysUser actionOnlyUser = activeUser(200L);
            when(userMapper.hasWorkflowStartAddPermission(form.legacyMenuId(), 100L)).thenReturn(true);
            // 只有流程动作权限的用户不能发起；具有新增权限的用户无需出现在动作名单。
            when(userMapper.selectWorkflowActionAssignees(form.legacyMenuId(), List.of("submit")))
                    .thenReturn(List.of(actionOnlyUser));
            assertTrue(service.hasFirstNodeAssignees(formKey));
            assertTrue(service.isFirstNodeAssignee(formKey, 100L));
            assertTrue(service.isCurrentAssignee(formKey, null, 100L));
            assertTrue(service.isWorkflowAssignee(formKey, 100L));
            assertFalse(service.isFirstNodeAssignee(formKey, 200L));
            assertFalse(service.isFirstNodeAssignee(formKey, null));
            assertTrue(service.prepareUnstartedWorkflow(formKey, 100L, false).getBooleanValue("canSubmit"));
            assertFalse(service.prepareUnstartedWorkflow(formKey, 200L, true).getBooleanValue("canSubmit"));
            assertThrows(ServiceException.class, () -> service.previewStartSubmit(formKey, 200L, true));
            assertThrows(ServiceException.class, () -> service.previewSubmit(formKey, 88L, 200L));
            if (form != BusinessFormKey.RCA)
            {
                assertTrue(findAction(service.selectWorkflowRuntimeActions(formKey, 88L, null, "listMore", 100L), "submit")
                        .getBooleanValue("enabled"));
                assertFalse(findAction(service.selectWorkflowRuntimeActions(formKey, 88L, null, "detail", 200L), "submit")
                        .getBooleanValue("enabled"));
            }
            var allowed = new com.liangyu.system.domain.SfInternalWitnessPlan();
            var denied = new com.liangyu.system.domain.SfInternalWitnessPlan();
            service.fillWorkflowListPermissions(formKey, List.of(allowed), 100L,
                    item -> null, item -> false, com.liangyu.system.domain.SfInternalWitnessPlan::setCanOperate);
            service.fillWorkflowListPermissions(formKey, List.of(denied), 200L,
                    item -> null, item -> false, com.liangyu.system.domain.SfInternalWitnessPlan::setCanOperate);
            assertTrue(allowed.getCanOperate());
            assertFalse(denied.getCanOperate());
            // 新增/编辑兜底为 true 时，空候选也必须拒绝；下次查询立即反映撤权。
            when(userMapper.hasWorkflowStartAddPermission(form.legacyMenuId(), 100L)).thenReturn(false);
            assertTrue(service.hasFirstNodeAssignees(formKey));
            assertFalse(service.isFirstNodeAssignee(formKey, 100L));
            assertFalse(service.prepareUnstartedWorkflow(formKey, 100L, true).getBooleanValue("canSubmit"));
        }
    }

    /** 所有人实时核验新增授权；指定人员和历史无办理人草稿继续沿用原规则。 */
    @Test
    void issueAuthorizationKeepsExplicitAndLegacyFallbackSeparateFromAll()
    {
        var issue = new SfInternalWitnessPlanServiceImpl();
        ReflectionTestUtils.setField(issue, "workflowInstanceService", service);
        configurePublishedFirstNode(5, firstNodeConfig(0));
        SysUser actor = activeUser(100L);
        when(userMapper.hasWorkflowStartAddPermission(158L, 100L)).thenReturn(true);
        ReflectionTestUtils.invokeMethod(issue, "requireCanIssue", null, 100L, false);
        assertThrows(ServiceException.class, () -> ReflectionTestUtils.invokeMethod(issue, "requireCanIssue", null, 200L, true));

        JSONObject explicit = firstNodeConfig(1);
        explicit.getJSONArray("nodes").getJSONObject(0).put("assignees", JSONArray.parseArray("[{\"userId\":200}]"));
        configurePublishedFirstNode(5, explicit);
        ReflectionTestUtils.invokeMethod(issue, "requireCanIssue", null, 200L, false);
        assertThrows(ServiceException.class, () -> ReflectionTestUtils.invokeMethod(issue, "requireCanIssue", null, 100L, true));
        configurePublishedFirstNode(5, firstNodeConfig(1));
        ReflectionTestUtils.invokeMethod(issue, "requireCanIssue", null, 200L, true);
        assertThrows(ServiceException.class, () -> ReflectionTestUtils.invokeMethod(issue, "requireCanIssue", null, 200L, false));
    }

    /** 已有有效待办按实例事实办理，不因角色撤权而改写冻结任务；无待办首次提交仍须检查所有人资格。 */
    @Test
    void runningAllNodeKeepsPendingTaskAuthorityAndRejectsTasklessBypass()
    {
        SysWorkflowInstance instance = createRcaRunningInstance(1100L);
        instance.setCurrentNodeIndex(0);
        instance.setCurrentNodeCode("ENTRY");
        instance.setConfigSnapshot(firstNodeConfig(0).toJSONString());
        when(instanceMapper.selectWorkflowInstanceById(1100L)).thenReturn(instance);
        when(instanceMapper.selectWorkflowInstanceByIdForUpdate(1100L)).thenReturn(instance);
        when(userMapper.selectWorkflowActionAssignees(156L, List.of("submit"))).thenReturn(List.of());
        assertFalse(findAction(service.selectWorkflowRuntimeActions(3, 88L, 1100L, "detail", 200L), "submit").getBooleanValue("enabled"));
        assertThrows(ServiceException.class, () -> service.advanceWorkflowInstance(1100L, 0, "submit", 200L, "user200", null, "user200"));
        verifyNoInteractions(logMapper);
        SysWorkflowTask task = new SysWorkflowTask();
        task.setAssigneeUserId(200L);
        task.setNodeIndex(0);
        task.setNodeCode("ENTRY");
        when(taskMapper.selectPendingWorkflowTask(1100L, 1, 200L, 0, WorkflowTaskStatus.PENDING.getCode(), 1)).thenReturn(task);
        when(taskMapper.selectPendingWorkflowTasks(1100L, 1, 0, WorkflowTaskStatus.PENDING.getCode())).thenReturn(List.of(task));
        assertTrue(service.isCurrentAssignee(3, 1100L, 200L));
        assertTrue(findAction(service.selectWorkflowRuntimeActions(3, 88L, 1100L, "detail", 200L), "submit").getBooleanValue("enabled"));
    }

    /** 七类业务首次提交仅需新增权限，预创建实例也能完成预览及实际流转。 */
    @ParameterizedTest
    @ValueSource(ints = {0, 1, 2, 3, 4, 5, 6})
    void authorizedAllFirstNodeCanPreviewAndAdvanceWithoutPendingTask(int formKey)
    {
        SysWorkflowInstance instance = createRcaRunningInstance(1101L);
        instance.setCurrentNodeIndex(0);
        instance.setFormKey(formKey);
        instance.setCurrentNodeCode("ENTRY");
        instance.setConfigSnapshot(firstNodeConfig(0).toJSONString());
        when(instanceMapper.selectWorkflowInstanceById(1101L)).thenReturn(instance);
        when(instanceMapper.selectWorkflowInstanceByIdForUpdate(1101L)).thenReturn(instance);
        when(instanceMapper.selectWorkflowInstanceByBusiness(formKey, 88L)).thenReturn(instance);
        SysUser actor = activeUser(100L);
        when(userMapper.hasWorkflowStartAddPermission(BusinessFormKey.fromCode(formKey).legacyMenuId(), 100L)).thenReturn(true);
        assertTrue(service.isCurrentAssignee(formKey, 1101L, 100L));
        when(instanceMapper.selectWorkflowInstancesByIds(List.of(1101L))).thenReturn(List.of(instance));
        var row = new com.liangyu.system.domain.SfInternalWitnessPlan();
        service.fillWorkflowListPermissions(formKey, List.of(row), 100L,
                item -> 1101L, item -> false, com.liangyu.system.domain.SfInternalWitnessPlan::setCanOperate);
        assertTrue(row.getCanOperate());
        assertNotNull(service.previewSubmit(formKey, 88L, 100L));
        verifyNoInteractions(logMapper);
        SysWorkflowInstance completed = service.advanceWorkflowInstance(1101L, 0, "submit", 100L, "user100", null, "user100");
        assertEquals(WorkflowInstanceStatus.COMPLETED.getCode(), completed.getInstanceStatus());
        verify(logMapper, times(2)).insertWorkflowLog(any());
    }

    @Test
    void addPermissionCannotTakeOverOthersTasksOrRestartReturnedFirstNode()
    {
        SysWorkflowInstance instance = createRcaRunningInstance(1102L);
        instance.setCurrentNodeIndex(0);
        instance.setCurrentNodeCode("ENTRY");
        instance.setConfigSnapshot(firstNodeConfig(0).toJSONString());
        when(instanceMapper.selectWorkflowInstanceById(1102L)).thenReturn(instance);
        when(instanceMapper.selectWorkflowInstanceByIdForUpdate(1102L)).thenReturn(instance);
        when(instanceMapper.selectWorkflowInstanceByBusiness(3, 88L)).thenReturn(instance);
        when(instanceMapper.selectWorkflowInstancesByIds(List.of(1102L))).thenReturn(List.of(instance));
        when(userMapper.hasWorkflowStartAddPermission(156L, 100L)).thenReturn(true);
        SysWorkflowTask otherTask = new SysWorkflowTask();
        otherTask.setAssigneeUserId(200L);
        when(taskMapper.selectPendingWorkflowTasks(1102L, 1, 0, WorkflowTaskStatus.PENDING.getCode()))
                .thenReturn(List.of(otherTask));
        var row = new com.liangyu.system.domain.SfInternalWitnessPlan();
        service.fillWorkflowListPermissions(3, List.of(row), 100L,
                item -> 1102L, item -> false, com.liangyu.system.domain.SfInternalWitnessPlan::setCanOperate);
        assertFalse(row.getCanOperate());
        assertFalse(service.isCurrentAssignee(3, 1102L, 100L));
        assertThrows(ServiceException.class, () -> service.advanceWorkflowInstance(1102L, 0, "submit", 100L, "user100", null, "user100"));

        // 退回后的轮次即使没有待办，也不能被新增权限视为首次发起。
        instance.setCurrentNodeRound(2);
        assertFalse(service.isCurrentAssignee(3, 1102L, 100L));
        assertFalse(findAction(service.selectWorkflowRuntimeActions(3, 88L, 1102L, "detail", 100L), "submit").getBooleanValue("enabled"));
        assertThrows(ServiceException.class, () -> service.previewSubmit(3, 88L, 100L));
        assertThrows(ServiceException.class, () -> service.advanceWorkflowInstance(1102L, 0, "submit", 100L, "user100", null, "user100"));
        verifyNoInteractions(logMapper);
    }

    /** 文档生成仅合并合法编辑者的草稿内容，不提交或推进流程；不能用首节点资格替代草稿编辑权限。 */
    @Test
    void witnessDocumentDraftUsesEditPermissionIndependentlyOfSubmit()
    {
        var notices = mock(com.liangyu.system.mapper.SfWitnessNoticeMapper.class);
        var configs = mock(com.liangyu.system.service.ISysWorkflowConfigService.class);
        var business = new SfWitnessNoticeServiceImpl();
        ReflectionTestUtils.setField(business, "witnessNoticeMapper", notices);
        ReflectionTestUtils.setField(business, "workflowInstanceService", service);
        ReflectionTestUtils.setField(business, "workflowConfigService", configs);
        SysWorkflowConfig config = new SysWorkflowConfig();
        config.setConfigJson(firstNodeConfig(0).toJSONString());
        when(configs.selectWorkflowConfigList(any())).thenReturn(List.of(config));
        var saved = new com.liangyu.system.domain.SfWitnessNotice();
        saved.setNoticeId(1L);
        saved.setStatus(0);
        saved.setJobNo("SAVED");
        when(notices.selectWitnessNoticeById(1L)).thenReturn(saved);
        var screen = new com.liangyu.system.domain.SfWitnessNotice();
        screen.setNoticeId(1L);
        screen.setJobNo("SCREEN");
        assertEquals("SAVED", business.prepareDocumentNotice(screen, "user100", 100L, false).getJobNo());
        assertEquals("SCREEN", business.prepareDocumentNotice(screen, "user200", 200L, true).getJobNo());
        assertEquals("SAVED", saved.getJobNo());
        verifyNoInteractions(logMapper, userMapper);
    }

    /** 只替换发布快照依赖，不启动服务或写入数据库。 */
    private void configurePublishedFirstNode(int formKey, JSONObject json)
    {
        if (!org.mockito.Mockito.mockingDetails(service).isSpy()) service = org.mockito.Mockito.spy(service);
        SysWorkflowConfig config = new SysWorkflowConfig();
        config.setConfigId(100L);
        config.setFormKey(formKey);
        config.setStatus("0");
        config.setConfigJson(json.toJSONString());
        SysWorkflowConfigSnapshot published = new SysWorkflowConfigSnapshot();
        published.setConfigId(100L);
        published.setConfigSnapshot(json.toJSONString());
        var configs = (SysWorkflowConfigMapper) ReflectionTestUtils.getField(service, "workflowConfigMapper");
        var snapshots = (SysWorkflowConfigSnapshotMapper) ReflectionTestUtils.getField(service, "workflowConfigSnapshotMapper");
        when(configs.selectEnabledWorkflowConfigByFormKey(formKey, null)).thenReturn(config);
        when(snapshots.selectLatestWorkflowConfigSnapshotByFormKey(formKey)).thenReturn(published);
        org.mockito.Mockito.doReturn(published).when(service).ensureEnabledWorkflowSnapshot(eq(formKey), any());
    }

    /** 使用真实数值节点/动作契约构造首节点和结束节点，避免借其它流程默认节点授予权限。 */
    private JSONObject firstNodeConfig(Object strategy)
    {
        JSONObject config = JSONObject.parseObject("{\"nodes\":[{\"type\":0,\"nodeCode\":\"ENTRY\",\"name\":\"提交\",\"signMode\":0,\"actions\":[\"submit\"],\"assignees\":[]},{\"type\":3,\"nodeCode\":\"END\",\"name\":\"完成\"}]}");
        config.getJSONArray("nodes").getJSONObject(0).put("operatorStrategy", strategy);
        return config;
    }

    /** 兼容旧策略只读取原配置，人员ID、顺序和历史JSON不能因编号规则变化而被改写。 */
    @Test
    void legacyOperatorStrategyKeepsOriginalHandlerConfiguration()
    {
        JSONObject node = JSONObject.parseObject("{\"operatorStrategy\":\"role\",\"operatorConfigs\":{\"role\":{\"operatorUserIds\":[21,10]}}}");
        String before = node.toJSONString();
        var strategy = com.liangyu.system.enums.WorkflowOperatorStrategy.fromValue(node.get("operatorStrategy"));
        assertEquals(List.of(21L, 10L), strategy.configuration(node.getJSONObject("operatorConfigs"), node.get("operatorStrategy")).getJSONArray("operatorUserIds").toJavaList(Long.class));
        assertEquals(before, node.toJSONString());
        node.getJSONObject("operatorConfigs").put("1", JSONObject.parseObject("{\"operatorUserIds\":[99]}"));
        JSONObject selected = ReflectionTestUtils.invokeMethod(service, "activeOperatorConfig", node);
        assertEquals(List.of(21L, 10L), selected.getJSONArray("operatorUserIds").toJavaList(Long.class));
    }

    /** 与部署配置一致关闭自动驼峰映射，身份锁定和沟通统计必须仍有完整的显式结果映射。 */
    @Test
    void communicationReadModelsMapColumnsWithoutAutomaticCamelCase() throws Exception
    {
        Configuration configuration = new Configuration();
        assertFalse(configuration.isMapUnderscoreToCamelCase());
        String resource = "mapper/system/SysWorkflowMessageMapper.xml";
        try (var input = getClass().getClassLoader().getResourceAsStream(resource))
        {
            assertNotNull(input);
            new XMLMapperBuilder(input, configuration, resource, configuration.getSqlFragments()).parse();
        }
        var recipient = configuration.getMappedStatement("com.liangyu.system.mapper.SysWorkflowMessageMapper.selectRecipientForUpdate")
                .getResultMaps().getFirst();
        assertTrue(recipient.getMappedProperties().containsAll(Set.of("recipientId", "instanceId", "recipientUserId", "handleStatus", "replyMessageId")));
        var summary = configuration.getMappedStatement("com.liangyu.system.mapper.SysWorkflowMessageMapper.selectCommunicationSummary")
                .getResultMaps().getFirst();
        assertTrue(summary.getMappedProperties().containsAll(Set.of("todoTotal", "unreadTodoTotal", "doneTotal", "doneThisMonth", "todoNewDeltaYesterday")));
    }

    private SysWorkflowInstanceMapper instanceMapper;
    private SysWorkflowTaskMapper taskMapper;
    private SysWorkflowMessageMapper messageMapper;
    private SysWorkflowLogMapper logMapper;
    private SysUserMapper userMapper;
    private ISysMenuService menuService;
    private IWorkflowDynamicPermissionService dynamicPermissions;
    private SysWorkflowInstanceServiceImpl service;

    /** 真实通用推进逻辑：个人附件不改变会签等待、或签取消和重复办理保护。 */
    @ParameterizedTest
    @ValueSource(ints = {0, 1})
    void businessTaskAttachmentsRespectFrozenSignMode(int signMode)
    {
        SysWorkflowInstance instance = createRcaRunningInstance(1004L);
        instance.setFormKey(BusinessFormKey.WORK_CONTACT.code());
        instance.setCurrentNodeIndex(2);
        instance.setCurrentNodeCode("BUSINESS");
        instance.setConfigSnapshot("{\"nodes\":[{\"type\":0},{\"type\":1},"
                + "{\"type\":1,\"nodeCode\":\"BUSINESS\",\"name\":\"业务部门处理\",\"signMode\":"
                + signMode + ",\"actions\":[\"submit\"]}]}");
        when(instanceMapper.selectWorkflowInstanceByIdForUpdate(1004L)).thenReturn(instance);
        List<SysWorkflowTask> tasks = List.of(businessTask(10L, 400L), businessTask(11L, 500L));
        when(taskMapper.selectPendingWorkflowTask(eq(1004L), anyInt(), anyLong(), anyInt(), anyInt(), anyInt()))
            .thenAnswer(call -> tasks.stream().filter(task -> task.getAssigneeUserId().equals(call.getArgument(2))
                    && task.getTaskStatus() == 0).findFirst().orElse(null));
        when(taskMapper.selectPendingWorkflowTasks(eq(1004L), anyInt(), anyInt(), anyInt()))
            .thenAnswer(call -> tasks.stream().filter(task -> task.getTaskStatus() == 0).toList());
        service.advanceWorkflowInstanceWithAttachments(1004L, 2, "submit", 400L, "user400", "第一人意见",
                "user400", null, "[{\"fileName\":\"/first.pdf\"}]");
        assertEquals(1, tasks.get(0).getTaskStatus());
        assertEquals("第一人意见", tasks.get(0).getOpinion());
        assertEquals("[{\"fileName\":\"/first.pdf\"}]", tasks.get(0).getAttachmentJson());
        assertNull(tasks.get(1).getAttachmentJson());
        if (signMode == 1)
        {
            assertEquals(WorkflowInstanceStatus.RUNNING.getCode(), instance.getInstanceStatus());
            assertEquals(2, instance.getCurrentNodeIndex());
            assertEquals(0, tasks.get(1).getTaskStatus());
            assertThrows(ServiceException.class, () -> service.advanceWorkflowInstanceWithAttachments(
                    1004L, 2, "submit", 400L, "user400", "重复", "user400", null, "[]"));
            service.advanceWorkflowInstanceWithAttachments(1004L, 2, "submit", 500L, "user500", "第二人意见",
                    "user500", null, "[]");
            assertEquals("[]", tasks.get(1).getAttachmentJson());
        }
        else
        {
            verify(taskMapper).cancelPendingWorkflowTasks(eq(1004L), anyInt(), eq(10L), anyInt(), anyInt(), any(), any(), anyInt());
        }
        assertEquals(WorkflowInstanceStatus.COMPLETED.getCode(), instance.getInstanceStatus());
    }

    private SysWorkflowTask businessTask(long taskId, long userId)
    {
        SysWorkflowTask task = new SysWorkflowTask();
        task.setTaskId(taskId);
        task.setInstanceId(1004L);
        task.setNodeIndex(2);
        task.setNodeRound(1);
        task.setRecordType(0);
        task.setTaskStatus(0);
        task.setAssigneeUserId(userId);
        task.setAssigneeUserName("人员" + userId);
        return task;
    }

    @BeforeEach
    void setUp()
    {
        instanceMapper = mock(SysWorkflowInstanceMapper.class);
        taskMapper = mock(SysWorkflowTaskMapper.class);
        messageMapper = mock(SysWorkflowMessageMapper.class);
        logMapper = mock(SysWorkflowLogMapper.class);
        userMapper = mock(SysUserMapper.class);
        menuService = mock(ISysMenuService.class);
        dynamicPermissions = mock(IWorkflowDynamicPermissionService.class);

        service = new SysWorkflowInstanceServiceImpl(
                mock(SysWorkflowConfigMapper.class),
                instanceMapper,
                mock(SysWorkflowConfigSnapshotMapper.class),
                userMapper,
                mock(SysDeptMapper.class),
                taskMapper,
                logMapper,
                mock(SysNotificationMapper.class),
                messageMapper
        );
        ReflectionTestUtils.setField(service, "menuService", menuService);
        StaticListableBeanFactory beans = new StaticListableBeanFactory();
        beans.addBean("dynamicPermissions", dynamicPermissions);
        ReflectionTestUtils.setField(service, "dynamicPermissionService",
                beans.getBeanProvider(IWorkflowDynamicPermissionService.class));
        SysMenu menu = new SysMenu();
        menu.setMenuId(156L);
        menu.setStatus("0");
        menu.setMenuType("C");
        menu.setPerms("test:rca:list");
        SysMenu query = new SysMenu();
        query.setStatus("0");
        query.setMenuType("F");
        query.setPerms("test:rca:query");
        when(menuService.selectMenuById(156L)).thenReturn(menu);
        when(menuService.selectMenuChildrenByParentId(156L)).thenReturn(List.of(query));
    }

    private SysUser activeUser(Long userId)
    {
        SysUser user = new SysUser(userId);
        user.setUserName("user" + userId);
        user.setNickName("人员" + userId);
        user.setDelFlag("0");
        user.setStatus("0");
        user.setActiveFlag("Y");
        when(userMapper.selectUserById(userId)).thenReturn(user);
        return user;
    }

    private void grantRoleView(Long userId)
    {
        activeUser(userId);
        when(menuService.selectMenuPermsByUserId(userId)).thenReturn(Set.of("test:rca:query"));
    }

    private SysWorkflowInstance createRcaRunningInstance(Long instanceId)
    {
        SysWorkflowInstance instance = new SysWorkflowInstance();
        instance.setInstanceId(instanceId);
        instance.setBusinessId(88L);
        instance.setFormKey(3); // RCA
        instance.setInstanceStatus(WorkflowInstanceStatus.RUNNING.getCode());
        instance.setCurrentNodeRound(1);
        instance.setCurrentNodeIndex(1);
        instance.setCurrentNodeCode("ANALYSIS");
        instance.setCurrentNodeName("组织原因分析");

        String snapshotJson = "{\"nodes\":["
                + "{\"nodeCode\":\"PROBLEM\",\"name\":\"问题登记\",\"actions\":[\"submit\",\"communicate\"]},"
                + "{\"nodeCode\":\"ANALYSIS\",\"name\":\"组织原因分析\",\"actions\":[\"submit\",\"reject\",\"communicate\"],\"assignees\":[{\"userId\":100,\"userName\":\"主办理人\"}]},"
                + "{\"nodeCode\":\"DUTY_MEASURE\",\"name\":\"责任判定与纠正措施\",\"actions\":[\"submit\",\"communicate\"]}"
                + "]}";
        instance.setConfigSnapshot(snapshotJson.replace("{\"nodeCode\":", "{\"type\":0,\"operatorStrategy\":1,\"nodeCode\":"));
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

    /** 任意业务表单和自定义编码共用同一冻结快照，避免测试依赖业务节点白名单。 */
    private SysWorkflowInstance rejectInstance(int formKey)
    {
        SysWorkflowInstance instance = createRcaRunningInstance(2000L + formKey);
        instance.setFormKey(formKey);
        instance.setCurrentNodeCode("CUSTOM_REVIEW");
        JSONObject config = JSONObject.parseObject(instance.getConfigSnapshot());
        JSONArray nodes = config.getJSONArray("nodes");
        for (int i = 0; i < nodes.size(); i++) nodes.getJSONObject(i).put("signMode", 0);
        nodes.getJSONObject(0).put("assignees", JSONArray.parseArray("[{\"userId\":100,\"userName\":\"handler\"}]"));
        nodes.getJSONObject(1).put("nodeCode", "CUSTOM_REVIEW");
        nodes.getJSONObject(1).put("allowReject", false);
        instance.setConfigSnapshot(config.toJSONString());
        when(instanceMapper.selectWorkflowInstanceById(instance.getInstanceId())).thenReturn(instance);
        when(instanceMapper.selectWorkflowInstanceByIdForUpdate(instance.getInstanceId())).thenReturn(instance);
        return instance;
    }

    @Test
    void allBusinessFormsRejectCustomNodesUsingActionsAndCreatePreviousNodeTasks()
    {
        activeUser(100L);
        for (int formKey = 0; formKey <= 6; formKey++)
        {
            SysWorkflowInstance instance = rejectInstance(formKey);
            SysWorkflowTask task = new SysWorkflowTask();
            task.setTaskId(5000L + formKey);
            task.setInstanceId(instance.getInstanceId());
            task.setFormKey(formKey);
            task.setNodeIndex(1);
            task.setNodeRound(1);
            task.setNodeCode("CUSTOM_REVIEW");
            task.setRecordType(0);
            task.setAssigneeUserId(100L);
            task.setTaskStatus(0);
            when(taskMapper.selectPendingWorkflowTask(eq(instance.getInstanceId()), anyInt(), eq(100L), anyInt(), anyInt(), anyInt()))
                    .thenReturn(task);
            JSONObject action = findAction(service.selectWorkflowRuntimeActions(formKey, 88L,
                    instance.getInstanceId(), "detail", 100L), "reject");
            assertNotNull(action);
            assertTrue(action.getBooleanValue("enabled"));
            service.rollbackWorkflowInstance(instance.getInstanceId(), 1, 0, "reject", 100L, "handler", "退回修改", "handler");
            assertEquals(0, instance.getCurrentNodeIndex());
            assertEquals(2, instance.getCurrentNodeRound());
            assertEquals(WorkflowTaskStatus.REJECTED.getCode(), task.getTaskStatus());
            assertEquals("PROBLEM", task.getToNodeCode());
        }
        verify(taskMapper, times(7)).insertWorkflowTasks(any());
        verify(logMapper, times(7)).insertWorkflowLog(any());
    }

    @Test
    void cancelledRejectFirstNodeAndEndNodeStayHiddenAndCannotWrite()
    {
        for (int formKey = 0; formKey <= 6; formKey++)
        {
            for (int scenario = 0; scenario < 3; scenario++)
            {
                SysWorkflowInstance instance = rejectInstance(formKey);
                JSONObject config = JSONObject.parseObject(instance.getConfigSnapshot());
                JSONArray nodes = config.getJSONArray("nodes");
                int index = scenario == 1 ? 0 : 1;
                JSONObject node = nodes.getJSONObject(index);
                node.put("allowReject", true);
                node.put("actions", scenario == 0 ? JSONArray.of("submit") : JSONArray.of("submit", "reject"));
                if (scenario == 2) node.put("type", 3);
                instance.setCurrentNodeIndex(index);
                instance.setConfigSnapshot(config.toJSONString());
                assertNull(findAction(service.selectWorkflowRuntimeActions(formKey, 88L,
                        instance.getInstanceId(), "detail", 100L), "reject"));
                assertThrows(ServiceException.class, () -> service.rollbackWorkflowInstance(instance.getInstanceId(),
                        index, index - 1, "reject", 100L, "handler", "退回修改", "handler"));
            }
        }
        verify(taskMapper, never()).updateWorkflowTask(any());
        verify(taskMapper, never()).insertWorkflowTasks(any());
        verify(instanceMapper, never()).updateWorkflowInstance(any());
        verifyNoInteractions(logMapper);
    }

    @Test
    void rejectKeepsAssigneeConcurrencyAndRunningStateChecks()
    {
        SysWorkflowInstance instance = rejectInstance(0);
        assertThrows(ServiceException.class, () -> service.rollbackWorkflowInstance(instance.getInstanceId(),
                1, 0, "reject", 999L, "outsider", "退回修改", "outsider"));
        assertThrows(ServiceException.class, () -> service.rollbackWorkflowInstance(instance.getInstanceId(),
                0, -1, "reject", 100L, "handler", "退回修改", "handler"));
        instance.setInstanceStatus(1);
        assertThrows(ServiceException.class, () -> service.rollbackWorkflowInstance(instance.getInstanceId(),
                1, 0, "reject", 100L, "handler", "退回修改", "handler"));
        verify(taskMapper, never()).updateWorkflowTask(any());
        verifyNoInteractions(logMapper);
    }

    @Test
    void incompleteSnapshotNeverGrantsReject()
    {
        assertFalse(WorkflowNodeActions.canReject(null, 1));
        assertFalse(WorkflowNodeActions.canReject(JSONArray.of(new JSONObject(), new JSONObject()), 1));
        assertFalse(WorkflowNodeActions.canReject(JSONArray.of(new JSONObject(), null), 1));
    }

    @Test
    void rcaAssistFillTaskHolderHasCommunicateActionEnabledWhileSubmitRemainsDisabled()
    {
        Long instanceId = 1001L;
        Long assistUserId = 200L;
        activeUser(assistUserId);
        when(dynamicPermissions.selectDynamicPermissions(assistUserId)).thenReturn(Set.of("test:rca:query"));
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
        assertFalse(findAction(result, "reject").getBooleanValue("enabled"), "协填不能获得驳回权限");
    }

    @Test
    void messageRecipientHasCommunicateActionEnabledWithoutPendingTask()
    {
        Long instanceId = 1002L;
        Long recipientUserId = 300L;
        activeUser(recipientUserId);
        when(dynamicPermissions.selectDynamicPermissions(recipientUserId)).thenReturn(Set.of("test:rca:query"));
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
        activeUser(unrelatedUserId);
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
        assertFalse(communicateAction.getBoolean("enabled"), "没有查看权限时沟通应禁用");
        assertEquals("当前用户没有该流程所在菜单的查看权限", communicateAction.getString("disabledReason"));
    }

    @Test
    void ordinaryMenuViewerCanCommunicateWhileOtherConfiguredActionsRemainDisabled()
    {
        grantRoleView(400L);
        SysWorkflowInstance instance = createRcaRunningInstance(1004L);
        instance.setConfigSnapshot(instance.getConfigSnapshot().replace("\"reject\",\"communicate\"",
                "\"reject\",\"rollback\",\"transfer\",\"generateNotice\",\"communicate\""));
        when(instanceMapper.selectWorkflowInstanceById(1004L)).thenReturn(instance);
        for (String scene : List.of("detail", "listMore"))
        {
            JSONObject result = service.selectWorkflowRuntimeActions(3, null, 1004L, scene, 400L);
            assertTrue(findAction(result, "communicate").getBooleanValue("enabled"));
            for (String action : List.of("submit", "reject", "rollback", "transfer", "generateNotice"))
                assertFalse(findAction(result, action).getBooleanValue("enabled"), action + "不得随沟通放权");
        }
    }

    @Test
    void oldMessageRecipientCannotBypassUncheckedNodeOrFinishedInstance()
    {
        grantRoleView(400L);
        SysWorkflowInstance instance = createRcaRunningInstance(1004L);
        when(instanceMapper.selectWorkflowInstanceById(1004L)).thenReturn(instance);
        when(messageMapper.existsWorkflowMessageRecipientByInstanceId(1004L, 400L)).thenReturn(true);
        instance.setConfigSnapshot(instance.getConfigSnapshot().replace(",\"communicate\"", ""));
        assertNull(findAction(service.selectWorkflowRuntimeActions(3, null, 1004L, "detail", 400L), "communicate"));
        instance.setConfigSnapshot(createRcaRunningInstance(1004L).getConfigSnapshot());
        for (WorkflowInstanceStatus status : List.of(WorkflowInstanceStatus.COMPLETED,
                WorkflowInstanceStatus.TERMINATED, WorkflowInstanceStatus.CANCELLED))
        {
            instance.setInstanceStatus(status.getCode());
            assertFalse(findAction(service.selectWorkflowRuntimeActions(3, null, 1004L, "detail", 400L),
                    "communicate").getBooleanValue("enabled"));
        }
    }

    @Test
    void precheckAcceptsRoleAndExistingDynamicViewButRejectsListOnlyInactiveAndMissingUsers()
    {
        grantRoleView(400L);
        activeUser(500L);
        when(dynamicPermissions.selectDynamicPermissions(500L)).thenReturn(Set.of("test:rca:query"));
        activeUser(600L);
        when(menuService.selectMenuPermsByUserId(600L)).thenReturn(Set.of("test:rca:list", "test:rca:edit"));
        grantRoleView(700L);
        userMapper.selectUserById(700L).setStatus("1");
        when(instanceMapper.selectWorkflowInstanceById(1004L)).thenReturn(createRcaRunningInstance(1004L));
        JSONObject result = service.validateWorkflowCommunicationRecipients(1004L,
                List.of(400L, 500L, 600L, 700L, 800L, 600L), 400L);
        assertEquals(List.of(600L, 700L, 800L), result.getList("invalidUserIds", Long.class));
        assertTrue(result.getString("message").contains("人员600"));
        assertTrue(result.getString("message").contains("意见整改单"));
        verifyNoInteractions(messageMapper, logMapper);
    }

    @Test
    void sendingByNonHandlerWritesMessageButDoesNotChangeWorkflowTasksOrInstance()
    {
        grantRoleView(400L);
        activeUser(500L);
        when(dynamicPermissions.selectDynamicPermissions(500L)).thenReturn(Set.of("test:rca:query"));
        when(instanceMapper.selectWorkflowInstanceByIdForUpdate(1004L)).thenReturn(createRcaRunningInstance(1004L));
        doAnswer(invocation -> {
            ((SysWorkflowMessage) invocation.getArgument(0)).setMessageId(900L);
            return 1;
        }).when(messageMapper).insertWorkflowMessage(any());
        SysWorkflowMessage message = service.communicateWorkflowInstance(1004L, 1, null,
                List.of(500L), "沟通正文", "[]", 400L, "user400", "user400");
        assertEquals(400L, message.getSenderUserId());
        assertEquals(900L, message.getRootMessageId());
        verify(messageMapper).insertWorkflowMessageRecipients(any());
        verify(taskMapper, never()).updateWorkflowTask(any());
        verify(instanceMapper, never()).updateWorkflowInstance(any());
    }

    @Test
    void revokedOrMixedInvalidRecipientsBlockAllWritesEvenAfterSuccessfulPrecheck()
    {
        grantRoleView(400L);
        grantRoleView(500L);
        activeUser(600L);
        SysWorkflowInstance instance = createRcaRunningInstance(1004L);
        when(instanceMapper.selectWorkflowInstanceById(1004L)).thenReturn(instance);
        when(instanceMapper.selectWorkflowInstanceByIdForUpdate(1004L)).thenReturn(instance);
        assertTrue(service.validateWorkflowCommunicationRecipients(1004L, List.of(500L), 400L)
                .getJSONArray("invalidUserIds").isEmpty());
        assertThrows(ServiceException.class, () -> service.communicateWorkflowInstance(1004L, 1, null,
                List.of(500L, 600L), "正文", "[]", 400L, "user400", "user400"));
        when(menuService.selectMenuPermsByUserId(500L)).thenReturn(Set.of());
        assertThrows(ServiceException.class, () -> service.communicateWorkflowInstance(1004L, 1, null,
                List.of(500L), "正文", "[]", 400L, "user400", "user400"));
        verifyNoInteractions(messageMapper, logMapper);
    }

    @Test
    void directSendCannotBypassNodeStatusConfigurationOrSenderViewPermission()
    {
        grantRoleView(400L);
        grantRoleView(500L);
        SysWorkflowInstance instance = createRcaRunningInstance(1004L);
        when(instanceMapper.selectWorkflowInstanceByIdForUpdate(1004L)).thenReturn(instance);
        assertThrows(ServiceException.class, () -> service.communicateWorkflowInstance(1004L, 0, null,
                List.of(500L), "正文", "[]", 400L, "user400", "user400"));
        instance.setInstanceStatus(WorkflowInstanceStatus.COMPLETED.getCode());
        assertThrows(ServiceException.class, () -> service.communicateWorkflowInstance(1004L, 1, null,
                List.of(500L), "正文", "[]", 400L, "user400", "user400"));
        instance.setInstanceStatus(WorkflowInstanceStatus.RUNNING.getCode());
        instance.setConfigSnapshot(instance.getConfigSnapshot().replace(",\"communicate\"", ""));
        assertThrows(ServiceException.class, () -> service.communicateWorkflowInstance(1004L, 1, null,
                List.of(500L), "正文", "[]", 400L, "user400", "user400"));
        instance.setConfigSnapshot(createRcaRunningInstance(1004L).getConfigSnapshot());
        when(menuService.selectMenuPermsByUserId(400L)).thenReturn(Set.of());
        assertThrows(ServiceException.class, () -> service.communicateWorkflowInstance(1004L, 1, null,
                List.of(500L), "正文", "[]", 400L, "user400", "user400"));
        verifyNoInteractions(messageMapper, logMapper);
    }

    @Test
    void historyIsAvailableToOrdinaryViewersAndRejectsUsersWithoutMenuView()
    {
        grantRoleView(400L);
        activeUser(600L);
        when(instanceMapper.selectWorkflowInstanceById(1004L)).thenReturn(createRcaRunningInstance(1004L));
        service.selectWorkflowMessagesByInstanceId(1004L, 400L);
        verify(messageMapper).selectWorkflowMessagesByInstanceId(1004L, 400L);
        assertThrows(ServiceException.class, () -> service.selectWorkflowMessagesByInstanceId(1004L, 600L));
        verify(messageMapper, never()).selectWorkflowMessagesByInstanceId(1004L, 600L);
    }

    @Test
    void actualDynamicSnapshotPrecheckNeverCallsWorkflowPublishOrAssigneeQueries()
    {
        grantRoleView(400L);
        activeUser(500L);
        ISysWorkflowInstanceService workflowQueries = mock(ISysWorkflowInstanceService.class);
        SysWorkflowConfigMapper configs = mock(SysWorkflowConfigMapper.class);
        SysWorkflowConfigSnapshotMapper snapshots = mock(SysWorkflowConfigSnapshotMapper.class);
        when(taskMapper.selectWorkflowParticipantFormKeys(500L, 0, 2)).thenReturn(List.of(3));
        IWorkflowDynamicPermissionService readOnlyDynamic = new WorkflowDynamicPermissionServiceImpl(
                workflowQueries, menuService, configs, snapshots, messageMapper, taskMapper);
        StaticListableBeanFactory beans = new StaticListableBeanFactory();
        beans.addBean("dynamicPermissions", readOnlyDynamic);
        ReflectionTestUtils.setField(service, "dynamicPermissionService",
                beans.getBeanProvider(IWorkflowDynamicPermissionService.class));
        when(instanceMapper.selectWorkflowInstanceById(1004L)).thenReturn(createRcaRunningInstance(1004L));
        assertTrue(service.validateWorkflowCommunicationRecipients(1004L, List.of(500L), 400L)
                .getJSONArray("invalidUserIds").isEmpty());
        verifyNoInteractions(workflowQueries, logMapper);
        verify(messageMapper, never()).insertWorkflowMessage(any());
    }

    /** 原消息按接收人独立办理；继续回复保留第一次完成事实。 */
    @Test
    void replyCompletesOnlyOwnPendingReceiptAndKeepsDoneReceiptImmutable()
    {
        SysWorkflowMessageRecipient receipt = prepareReply(0);
        when(messageMapper.completeRecipientReply(77L, 400L, 901L)).thenReturn(1);
        SysWorkflowMessage sent = service.communicateWorkflowInstance(1004L, 1, 800L,
                List.of(500L, 600L), "回复", "[]", 400L, "user400", "user400");
        assertEquals(800L, sent.getReplyToMessageId());
        assertEquals(800L, sent.getRootMessageId());
        verify(messageMapper).completeRecipientReply(77L, 400L, 901L);
        verify(messageMapper).insertWorkflowMessageRecipients(org.mockito.ArgumentMatchers.argThat(rows ->
                rows.size() == 2 && rows.stream().allMatch(row -> row.getMessageId().equals(901L))));
        receipt.setHandleStatus(1);
        service.communicateWorkflowInstance(1004L, 1, 800L, List.of(500L), "继续回复", "[]", 400L, "user400", "user400");
        verify(messageMapper, times(1)).completeRecipientReply(anyLong(), anyLong(), anyLong());
        verify(taskMapper, never()).updateWorkflowTask(any());
        verify(instanceMapper, never()).updateWorkflowInstance(any());
    }

    /** 伪造原消息、跨实例、非接收人和缺少原发送人必须在任何写入之前失败。 */
    @Test
    void invalidReplyTargetsCannotCreateMessagesOrCompleteTodos()
    {
        SysWorkflowMessageRecipient receipt = prepareReply(0);
        assertThrows(ServiceException.class, () -> service.communicateWorkflowInstance(1004L, 1, 800L,
                List.of(600L), "回复", "[]", 400L, "user400", "user400"));
        receipt.setHandleStatus(2);
        assertThrows(ServiceException.class, () -> service.communicateWorkflowInstance(1004L, 1, 800L,
                List.of(500L), "回复", "[]", 400L, "user400", "user400"));
        when(messageMapper.selectRecipientForUpdate(800L, 400L)).thenReturn(null);
        assertThrows(ServiceException.class, () -> service.communicateWorkflowInstance(1004L, 1, 800L,
                List.of(500L), "回复", "[]", 400L, "user400", "user400"));
        SysWorkflowMessage foreign = new SysWorkflowMessage();
        foreign.setMessageId(800L);
        foreign.setInstanceId(2000L);
        when(messageMapper.selectWorkflowMessageById(800L)).thenReturn(foreign);
        assertThrows(ServiceException.class, () -> service.communicateWorkflowInstance(1004L, 1, 800L,
                List.of(500L), "回复", "[]", 400L, "user400", "user400"));
        when(messageMapper.selectWorkflowMessageById(800L)).thenReturn(null);
        assertThrows(ServiceException.class, () -> service.communicateWorkflowInstance(1004L, 1, 800L,
                List.of(500L), "回复", "[]", 400L, "user400", "user400"));
        verify(messageMapper, never()).insertWorkflowMessage(any());
        verify(messageMapper, never()).insertWorkflowMessageRecipients(any());
        verify(messageMapper, never()).completeRecipientReply(anyLong(), anyLong(), anyLong());
        verifyNoInteractions(logMapper);
    }

    /** 读消息和新发沟通均不得隐式完成收到的待办。 */
    @Test
    void readingAndNewConversationNeverCompleteReceipt()
    {
        prepareReply(0);
        when(messageMapper.markWorkflowMessageRecipientRead(77L, 400L)).thenReturn(1);
        service.markWorkflowMessageNoticeRead(77L, 400L);
        service.markAllWorkflowTasksRead(400L);
        verify(taskMapper).markAllWorkflowTasksRead(400L, 0, 1,
                WorkflowTaskRecordType.CC_NOTICE.getCode(), BusinessFormKey.RCA.code());
        service.communicateWorkflowInstance(1004L, 1, null, List.of(500L), "新沟通", "[]", 400L, "user400", "user400");
        verify(messageMapper, never()).completeRecipientReply(anyLong(), anyLong(), anyLong());
        verify(messageMapper, never()).markAllWorkflowMessageRecipientsRead(anyLong());
        SysNotificationMapper notifications = (SysNotificationMapper) ReflectionTestUtils.getField(service, "notificationMapper");
        verify(notifications).touchUserState(400L, 0);
    }

    /** 本人接收状态与运行态共同决定快捷回复资格；不是流程办理授权。 */
    @Test
    void replyQualificationTracksRecipientAndTerminalStatus()
    {
        grantRoleView(400L);
        SysWorkflowInstance instance = createRcaRunningInstance(1004L);
        when(instanceMapper.selectWorkflowInstanceById(1004L)).thenReturn(instance);
        SysWorkflowMessage received = new SysWorkflowMessage();
        received.setCurrentUserRecipientId(77L);
        received.setCurrentUserHandleStatus(0);
        SysWorkflowMessage other = new SysWorkflowMessage();
        when(messageMapper.selectWorkflowMessagesByInstanceId(1004L, 400L)).thenReturn(List.of(received, other));
        service.selectWorkflowMessagesByInstanceId(1004L, 400L);
        assertTrue(received.getCanReply());
        assertFalse(other.getCanReply());
        instance.setInstanceStatus(WorkflowInstanceStatus.COMPLETED.getCode());
        service.selectWorkflowMessagesByInstanceId(1004L, 400L);
        assertFalse(received.getCanReply());
        assertEquals("流程已结束，无需回复", received.getReplyDisabledReason());
    }

    /** 七类业务使用同一回复入口；自定义节点不要求流程办理人身份。 */
    @ParameterizedTest
    @ValueSource(ints = {0, 1, 2, 3, 4, 5, 6})
    void eachBusinessCompletesCommunicationWithoutGrantingWorkflowHandling(int formKey)
    {
        prepareReply(0);
        SysWorkflowInstance instance = createRcaRunningInstance(1004L);
        instance.setFormKey(formKey);
        when(instanceMapper.selectWorkflowInstanceByIdForUpdate(1004L)).thenReturn(instance);
        SysMenu menu = new SysMenu();
        menu.setMenuId(BusinessFormKey.fromCode(formKey).legacyMenuId());
        menu.setStatus("0");
        menu.setPerms("test:rca:query");
        when(menuService.selectMenuById(menu.getMenuId())).thenReturn(menu);
        when(messageMapper.completeRecipientReply(77L, 400L, 901L)).thenReturn(1);
        service.communicateWorkflowInstance(1004L, 1, 800L, List.of(500L), "回复", "[]", 400L, "user400", "user400");
        verify(messageMapper).completeRecipientReply(77L, 400L, 901L);
        verify(taskMapper, never()).updateWorkflowTask(any());
        verify(instanceMapper, never()).updateWorkflowInstance(any());
    }

    /** 正常办结及管理员终止在七类业务中都归档剩余沟通，通知计数随事务刷新。 */
    @ParameterizedTest
    @ValueSource(ints = {0, 1, 2, 3, 4, 5, 6})
    void eachBusinessArchivesUnansweredMessagesAtTerminalTransitions(int formKey)
    {
        SysWorkflowInstance instance = createRcaRunningInstance(1004L);
        instance.setFormKey(formKey);
        instance.setConfigSnapshot("{\"nodes\":[{\"type\":0,\"nodeCode\":\"CUSTOM_START\",\"name\":\"填报\"},{\"type\":1,\"nodeCode\":\"CUSTOM_LAST\",\"name\":\"办理\",\"signMode\":0,\"actions\":[\"submit\",\"communicate\"]}]}");
        when(instanceMapper.selectWorkflowInstanceByIdForUpdate(1004L)).thenReturn(instance);
        SysWorkflowTask pending = new SysWorkflowTask();
        pending.setTaskId(10L);
        pending.setInstanceId(1004L);
        pending.setNodeIndex(1);
        pending.setNodeRound(1);
        pending.setRecordType(0);
        pending.setAssigneeUserId(400L);
        when(taskMapper.selectPendingWorkflowTask(eq(1004L), anyInt(), eq(400L), anyInt(), anyInt(), anyInt())).thenReturn(pending);
        service.advanceWorkflowInstance(1004L, 1, "submit", 400L, "user400", "通过", "user400");
        assertEquals(WorkflowInstanceStatus.COMPLETED.getCode(), instance.getInstanceStatus());
        verify(messageMapper).archivePendingRecipients(1004L);
        instance.setInstanceStatus(WorkflowInstanceStatus.RUNNING.getCode());
        SysWorkflowConfigMapper configs = mock(SysWorkflowConfigMapper.class);
        SysWorkflowConfig config = new SysWorkflowConfig();
        config.setManagerUserId(400L);
        when(configs.selectEnabledWorkflowConfigByFormKey(formKey, null)).thenReturn(config);
        ReflectionTestUtils.setField(service, "workflowConfigMapper", configs);
        service.terminateWorkflowInstance(1004L, 400L, "user400", "终止", "user400");
        assertEquals(WorkflowInstanceStatus.TERMINATED.getCode(), instance.getInstanceStatus());
        verify(messageMapper, times(2)).archivePendingRecipients(1004L);
        verify(messageMapper, never()).completeRecipientReply(anyLong(), anyLong(), anyLong());
        verify(messageMapper, never()).insertWorkflowMessage(any());
    }

    @Test
    void secondNodeDepartmentStrategyUsesInitiatorDepartment()
    {
        SysUser initiator = activeUser(10L);
        initiator.setDeptId(12L);
        when(userMapper.selectUserByUserName("starter")).thenReturn(initiator);
        SysDept department = new SysDept();
        department.setDeptId(12L);
        department.setStatus("0");
        department.setDelFlag("0");
        SysDeptMapper departments = (SysDeptMapper) ReflectionTestUtils.getField(service, "deptMapper");
        when(departments.selectDeptById(12L)).thenReturn(department);
        SysUser manager = activeUser(20L);
        when(userMapper.selectWorkflowAssignees(List.of(20L))).thenReturn(List.of(manager));
        JSONArray nodes = JSONArray.parseArray("""
                [{"type":0,"operatorStrategy":1},
                 {"type":1,"name":"项目经理协调","operatorStrategy":6,
                  "operatorConfigs":{"6":{"operatorRules":[{"scopeId":12,"staffIds":[20]}]}}}]
                """);

        ReflectionTestUtils.invokeMethod(service, "resolveInitiatorAssignees", nodes, "starter");

        assertEquals(20L, nodes.getJSONObject(1).getJSONArray("assignees").getJSONObject(0).getLong("userId"));
    }

    /** 从启用快照真实启动再完成首节点，覆盖首次发起的无首节点待办路径。 */
    @Test
    void workContactStartAndAdvanceUseManualSecondNode()
    {
        String snapshot = manualWorkContactEntry(1).getConfigSnapshot();
        SysWorkflowConfig config = new SysWorkflowConfig();
        config.setConfigId(7L);
        config.setStatus("0");
        config.setConfigJson(snapshot);
        SysWorkflowConfigSnapshot published = new SysWorkflowConfigSnapshot();
        published.setConfigId(7L);
        published.setFormKey(1);
        published.setConfigSnapshot(snapshot);
        var configs = (SysWorkflowConfigMapper) ReflectionTestUtils.getField(service, "workflowConfigMapper");
        var snapshots = (SysWorkflowConfigSnapshotMapper) ReflectionTestUtils.getField(service, "workflowConfigSnapshotMapper");
        when(configs.selectEnabledWorkflowConfigByFormKey(1, null)).thenReturn(config);
        when(snapshots.selectLatestWorkflowConfigSnapshotByFormKey(1)).thenReturn(published);
        when(instanceMapper.selectWorkflowInstanceByBusiness(1, 88L)).thenReturn(null);
        doAnswer(call -> {
            ((SysWorkflowInstance) call.getArgument(0)).setInstanceId(1103L);
            return 1;
        }).when(instanceMapper).insertWorkflowInstance(any());

        SysWorkflowInstance instance = service.startWorkflowInstance(1, 88L, "GZLX-001", "user100");
        assertEquals(0, instance.getCurrentNodeIndex());
        verify(taskMapper, never()).insertWorkflowTasks(any());
        when(instanceMapper.selectWorkflowInstanceByIdForUpdate(1103L)).thenReturn(instance);
        SysUser selected = activeUser(200L);
        when(userMapper.selectWorkflowAssignees(List.of(200L))).thenReturn(List.of(selected));
        service.advanceWorkflowInstance(1103L, 0, "submit", 100L, "user100", null, "user100", List.of(200L));

        assertEquals(1, instance.getCurrentNodeIndex());
        @SuppressWarnings("unchecked")
        org.mockito.ArgumentCaptor<List<SysWorkflowTask>> tasks = org.mockito.ArgumentCaptor.forClass(List.class);
        verify(taskMapper).insertWorkflowTasks(tasks.capture());
        assertEquals(List.of(200L), tasks.getValue().stream().map(SysWorkflowTask::getAssigneeUserId).toList());
    }

    /** 七类业务首发和真实待办重提均只使用本次指定人员，避免共享推进实现发生回归。 */
    @ParameterizedTest
    @CsvSource({"0,1", "0,2", "1,1", "1,2", "2,1", "2,2", "3,1", "3,2",
            "4,1", "4,2", "5,1", "5,2", "6,1", "6,2"})
    void allBusinessManualTargetsCreateOnlySelectedUsers(int formKey, int round)
    {
        SysWorkflowInstance instance = manualWorkContactEntry(round);
        instance.setFormKey(formKey);
        when(instanceMapper.selectWorkflowInstanceByBusiness(formKey, 88L)).thenReturn(instance);
        SysUser selected = activeUser(200L);
        when(userMapper.selectWorkflowAssignees(List.of(200L))).thenReturn(List.of(selected));
        JSONObject preview = service.previewSubmit(formKey, 88L, 100L);
        assertTrue(preview.getBooleanValue("requireManualAssignee"));
        assertTrue(preview.getJSONArray("assignees").isEmpty());
        verifyNoInteractions(logMapper);

        service.advanceWorkflowInstance(instance.getInstanceId(), 0, "submit", 100L,
                "user100", null, "user100", List.of(200L, 200L));

        assertEquals(1, instance.getCurrentNodeIndex());
        assertEquals(7, JSONObject.parseObject(instance.getConfigSnapshot()).getJSONArray("nodes")
                .getJSONObject(1).getIntValue("operatorStrategy"));
        if (round == 1) verify(taskMapper, never()).updateWorkflowTask(any());
        else verify(taskMapper, org.mockito.Mockito.atLeastOnce()).updateWorkflowTask(org.mockito.ArgumentMatchers.argThat(task ->
                Long.valueOf(55L).equals(task.getTaskId()) && Integer.valueOf(1).equals(task.getTaskStatus())));
        @SuppressWarnings("unchecked")
        org.mockito.ArgumentCaptor<List<SysWorkflowTask>> tasks = org.mockito.ArgumentCaptor.forClass(List.class);
        verify(taskMapper).insertWorkflowTasks(tasks.capture());
        assertEquals(List.of(200L), tasks.getValue().stream()
                .map(SysWorkflowTask::getAssigneeUserId).toList());
    }

    @ParameterizedTest
    @ValueSource(ints = {1, 3, 6, 8})
    void existingWorkContactKeepsFrozenSecondNodeAssignees(int frozenStrategy)
    {
        SysWorkflowInstance instance = manualWorkContactEntry(2);
        JSONObject frozen = JSONObject.parseObject(instance.getConfigSnapshot());
        JSONObject target = frozen.getJSONArray("nodes").getJSONObject(1);
        target.put("operatorStrategy", frozenStrategy);
        target.put("assigneesOverridden", true);
        instance.setConfigSnapshot(frozen.toJSONString());
        String before = instance.getConfigSnapshot();
        activeUser(999L);

        JSONObject preview = service.previewSubmit(1, 88L, 100L);
        assertEquals(999L, preview.getJSONArray("assignees").getJSONObject(0).getLong("userId"));
        service.advanceWorkflowInstance(instance.getInstanceId(), 0, "submit", 100L,
                "user100", null, "user100");

        assertEquals(JSONObject.parseObject(before).getJSONArray("nodes"),
                JSONObject.parseObject(instance.getConfigSnapshot()).getJSONArray("nodes"));
        @SuppressWarnings("unchecked")
        org.mockito.ArgumentCaptor<List<SysWorkflowTask>> tasks = org.mockito.ArgumentCaptor.forClass(List.class);
        verify(taskMapper).insertWorkflowTasks(tasks.capture());
        assertEquals(List.of(999L), tasks.getValue().stream().map(SysWorkflowTask::getAssigneeUserId).toList());
        verifyNoInteractions((SysWorkflowConfigMapper) ReflectionTestUtils.getField(service, "workflowConfigMapper"),
                (SysWorkflowConfigSnapshotMapper) ReflectionTestUtils.getField(service, "workflowConfigSnapshotMapper"));
    }

    @ParameterizedTest
    @ValueSource(ints = {1, 2})
    void missingOrUnavailableManualSelectionWritesNoTasksOrLogs(int round)
    {
        SysWorkflowInstance instance = manualWorkContactEntry(round);
        assertThrows(ServiceException.class, () -> service.advanceWorkflowInstance(instance.getInstanceId(), 0,
                "submit", 100L, "user100", null, "user100", List.of()));
        assertThrows(ServiceException.class, () -> service.advanceWorkflowInstance(instance.getInstanceId(), 0,
                "submit", 100L, "user100", null, "user100", List.of(999L)));
        verify(taskMapper, never()).updateWorkflowTask(any());
        verify(taskMapper, never()).insertWorkflowTasks(any());
        verify(instanceMapper, never()).updateWorkflowInstance(any());
        verifyNoInteractions(logMapper);
    }

    /** 模拟首轮或退回后的真实首节点待办，第二节点旧人员不得混入指定结果。 */
    private SysWorkflowInstance manualWorkContactEntry(int round)
    {
        SysWorkflowInstance instance = createRcaRunningInstance(1103L);
        instance.setFormKey(1);
        instance.setCurrentNodeIndex(0);
        instance.setCurrentNodeCode("ENTRY");
        instance.setCurrentNodeRound(round);
        instance.setConfigSnapshot("""
                {"nodes":[
                  {"type":0,"nodeCode":"ENTRY","name":"信息录入","operatorStrategy":1,
                   "signMode":0,"actions":["submit"],"assignees":[{"userId":100,"userName":"user100"}]},
                  {"type":1,"nodeCode":"PM","name":"项目经理协调","operatorStrategy":7,
                   "signMode":0,"actions":["submit"],"assignees":[{"userId":999,"userName":"旧人员"}]},
                  {"type":3,"nodeCode":"END","name":"完成"}]}
                """);
        SysWorkflowTask task = new SysWorkflowTask();
        task.setTaskId(55L);
        task.setInstanceId(1103L);
        task.setNodeIndex(0);
        task.setNodeRound(round);
        task.setRecordType(0);
        task.setAssigneeUserId(100L);
        task.setTaskStatus(0);
        when(instanceMapper.selectWorkflowInstanceByBusiness(1, 88L)).thenReturn(instance);
        when(instanceMapper.selectWorkflowInstanceByIdForUpdate(1103L)).thenReturn(instance);
        when(taskMapper.selectPendingWorkflowTask(eq(1103L), anyInt(), eq(100L), anyInt(), anyInt(), anyInt()))
                .thenReturn(task);
        // 首次发起还没有首节点待办；退回重提必须返回真实 pending 列表，不能误走首次提交分支。
        when(taskMapper.selectPendingWorkflowTasks(eq(1103L), anyInt(), eq(0), eq(0)))
                .thenAnswer(call -> round > 1 && Integer.valueOf(round).equals(call.getArgument(1))
                        && Integer.valueOf(0).equals(task.getTaskStatus()) ? List.of(task) : List.of());
        return instance;
    }

    @Test
    void manualSecondNodeNeedsNoInitiatorDepartment()
    {
        JSONArray nodes = JSONArray.parseArray("""
                [{"type":0,"operatorStrategy":1},
                 {"type":1,"name":"项目经理协调","operatorStrategy":7}]
                """);
        ReflectionTestUtils.invokeMethod(service, "resolveInitiatorAssignees", nodes, "starter");
        verify(userMapper, never()).selectUserByUserName(any());
    }

    /** 当前冻结办理人即使带旧追加备注也保留，历史协填追加任务必须排除，转办后以当前有效任务为准。 */
    @Test
    void measureCompletionRecipientsOnlyIncludeRealCurrentHandlers()
    {
        SysWorkflowInstance instance = createRcaRunningInstance(1004L);
        instance.setCurrentNodeIndex(2);
        instance.setCurrentNodeRound(3);
        instance.setCurrentNodeCode("DUTY_MEASURE");
        instance.setConfigSnapshot("{\"nodes\":[{},{},{\"assignees\":[{\"userId\":100}]}]}");
        when(instanceMapper.selectWorkflowInstanceByIdForUpdate(1004L)).thenReturn(instance);
        SysWorkflowTask handler = new SysWorkflowTask();
        handler.setRecordType(0);
        handler.setAssigneeUserId(100L);
        handler.setRemark("当前节点追加办理人");
        SysWorkflowTask legacyAssist = new SysWorkflowTask();
        legacyAssist.setRecordType(0);
        legacyAssist.setAssigneeUserId(400L);
        legacyAssist.setRemark("当前节点追加办理人");
        SysWorkflowTask transferredHandler = new SysWorkflowTask();
        transferredHandler.setRecordType(0);
        transferredHandler.setAssigneeUserId(200L);
        when(taskMapper.selectPendingWorkflowTasks(1004L, 3, 0, 0))
                .thenReturn(List.of(handler, legacyAssist, transferredHandler));
        assertEquals(List.of(handler, transferredHandler), service.selectCurrentRcaMeasureHandlers(1004L, 2, 3));
        assertThrows(ServiceException.class, () -> service.selectCurrentRcaMeasureHandlers(1004L, 2, 2));
        assertThrows(ServiceException.class, () -> service.selectCurrentRcaMeasureHandlers(1004L, 1, 3));
        instance.setInstanceStatus(WorkflowInstanceStatus.COMPLETED.getCode());
        assertThrows(ServiceException.class, () -> service.selectCurrentRcaMeasureHandlers(1004L, 2, 3));
        instance.setInstanceStatus(WorkflowInstanceStatus.RUNNING.getCode());
        instance.setCurrentNodeCode("CLOSE_VERIFY");
        assertThrows(ServiceException.class, () -> service.selectCurrentRcaMeasureHandlers(1004L, 2, 3));
        verify(taskMapper, never()).updateWorkflowTask(any());
        verify(instanceMapper, never()).updateWorkflowInstance(any());
    }

    /** 节点 2 的既有完成通知接收人查询继续沿用分析节点校验。 */
    @Test
    void analysisCompletionRecipientLookupKeepsExistingNodeBoundary()
    {
        SysWorkflowInstance instance = createRcaRunningInstance(1004L);
        when(instanceMapper.selectWorkflowInstanceByIdForUpdate(1004L)).thenReturn(instance);
        SysWorkflowTask handler = new SysWorkflowTask();
        handler.setRecordType(0);
        handler.setAssigneeUserId(100L);
        when(taskMapper.selectPendingWorkflowTasks(1004L, 1, 0, 0)).thenReturn(List.of(handler));
        assertEquals(List.of(handler), service.selectCurrentRcaAnalysisHandlers(1004L, 1));
        assertThrows(ServiceException.class, () -> service.selectCurrentRcaMeasureHandlers(1004L, 1, 1));
    }

    /** 构造不依赖流程办理人身份的合法回复上下文。 */
    private SysWorkflowMessageRecipient prepareReply(int status)
    {
        for (Long id : List.of(400L, 500L, 600L)) grantRoleView(id);
        when(instanceMapper.selectWorkflowInstanceByIdForUpdate(1004L)).thenReturn(createRcaRunningInstance(1004L));
        SysWorkflowMessage original = new SysWorkflowMessage();
        original.setMessageId(800L);
        original.setInstanceId(1004L);
        original.setSenderUserId(500L);
        when(messageMapper.selectWorkflowMessageById(800L)).thenReturn(original);
        SysWorkflowMessageRecipient receipt = new SysWorkflowMessageRecipient();
        receipt.setRecipientId(77L);
        receipt.setInstanceId(1004L);
        receipt.setRecipientUserId(400L);
        receipt.setHandleStatus(status);
        when(messageMapper.selectRecipientForUpdate(800L, 400L)).thenReturn(receipt);
        doAnswer(invocation -> { ((SysWorkflowMessage) invocation.getArgument(0)).setMessageId(901L); return 1; })
                .when(messageMapper).insertWorkflowMessage(any());
        return receipt;
    }
}
