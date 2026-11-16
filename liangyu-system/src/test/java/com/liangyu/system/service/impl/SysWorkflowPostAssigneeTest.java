package com.liangyu.system.service.impl;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.alibaba.fastjson2.JSON;
import com.alibaba.fastjson2.JSONArray;
import com.alibaba.fastjson2.JSONObject;
import com.liangyu.common.core.domain.entity.SysUser;
import com.liangyu.common.exception.ServiceException;
import com.liangyu.system.domain.SysWorkflowConfig;
import com.liangyu.system.domain.WorkflowPostOption;
import com.liangyu.system.domain.WorkflowPostUser;
import com.liangyu.system.mapper.SysDeptMapper;
import com.liangyu.system.mapper.SysNotificationMapper;
import com.liangyu.system.mapper.SysUserMapper;
import com.liangyu.system.mapper.SysWorkflowConfigMapper;
import com.liangyu.system.mapper.SysWorkflowConfigSnapshotMapper;
import com.liangyu.system.mapper.SysWorkflowInstanceMapper;
import com.liangyu.system.mapper.SysWorkflowLogMapper;
import com.liangyu.system.mapper.SysWorkflowMessageMapper;
import com.liangyu.system.mapper.SysWorkflowPostMapper;
import com.liangyu.system.mapper.SysWorkflowTaskMapper;
import com.liangyu.system.service.ISysWorkflowInstanceService;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

/**
 * 按岗位取人：配置保存“部门 + 岗位名”分组键，发起时取分组内全部同名岗位人员并冻结；
 * 办理岗位无人阻断、抄送岗位与具体人员合并且无人不阻断；旧配置的岗位ID按所在分组兼容。
 */
@org.junit.jupiter.api.extension.ExtendWith(com.liangyu.system.utils.IntegrityTestSupport.class)
class SysWorkflowPostAssigneeTest
{
    private static final Long STAFFED_POST = 10L;
    private static final Long EMPTY_POST = 11L;
    private static final String STAFFED_KEY = WorkflowPostOption.groupKey(1L, null, "监造工程师");
    private static final String EMPTY_KEY = WorkflowPostOption.groupKey(1L, null, "质量主管");

    private SysUserMapper userMapper;
    private SysWorkflowPostMapper postMapper;
    private SysWorkflowConfigMapper configMapper;
    private SysWorkflowInstanceServiceImpl instanceService;
    private SysWorkflowConfigServiceImpl configService;

    @BeforeEach
    void setUp()
    {
        userMapper = mock(SysUserMapper.class);
        postMapper = mock(SysWorkflowPostMapper.class);
        configMapper = mock(SysWorkflowConfigMapper.class);
        instanceService = new SysWorkflowInstanceServiceImpl(configMapper, mock(SysWorkflowInstanceMapper.class),
                mock(SysWorkflowConfigSnapshotMapper.class), userMapper, mock(SysDeptMapper.class),
                mock(SysWorkflowTaskMapper.class), mock(SysWorkflowLogMapper.class),
                mock(SysNotificationMapper.class), mock(SysWorkflowMessageMapper.class));
        ReflectionTestUtils.setField(instanceService, "workflowPostMapper", postMapper);
        configService = new SysWorkflowConfigServiceImpl(configMapper, mock(ISysWorkflowInstanceService.class),
                userMapper, mock(SysWorkflowConfigSnapshotMapper.class));
        ReflectionTestUtils.setField(configService, "workflowPostMapper", postMapper);

        when(postMapper.selectWorkflowPostOptions(isNull(), any(), isNull(), isNull())).thenAnswer(invocation ->
        {
            List<Long> ids = invocation.getArgument(1);
            return ids.stream().filter(id -> id.equals(STAFFED_POST) || id.equals(EMPTY_POST))
                    .map(id -> post(id.equals(STAFFED_POST) ? "监造工程师" : "质量主管")).toList();
        });
        when(postMapper.selectWorkflowPostGroups(isNull(), any(), isNull(), isNull())).thenAnswer(invocation ->
        {
            List<WorkflowPostOption> groups = invocation.getArgument(1);
            return groups.stream().filter(group -> List.of(STAFFED_KEY, EMPTY_KEY).contains(group.getKey()))
                    .map(group -> post(group.getPostName())).toList();
        });
        when(postMapper.selectWorkflowPostGroupUsers(any())).thenAnswer(invocation ->
        {
            List<WorkflowPostOption> groups = invocation.getArgument(0);
            return groups.stream().anyMatch(group -> STAFFED_KEY.equals(group.getKey()))
                    ? List.of(postUser(1L), postUser(3L)) : List.of();
        });
        when(userMapper.selectWorkflowAssignees(any())).thenAnswer(invocation ->
        {
            List<Long> ids = invocation.getArgument(0);
            return ids.stream().map(this::activeUser).toList();
        });
    }

    @Test
    void postNodeFreezesEveryUserOfThePostWhenStarting()
    {
        JSONObject node = postNode(STAFFED_KEY, EMPTY_KEY);

        ReflectionTestUtils.invokeMethod(instanceService, "resolvePostAssignees", JSONArray.of(node));

        assertEquals(List.of(1L, 3L), userIds(node.getJSONArray("assignees")));
    }

    @Test
    void workContactSecondNodeAllowsPostStrategy()
    {
        JSONArray nodes = JSONArray.parseArray("""
                [{"type":0,"operatorStrategy":1,"sectionKeys":["stage1_info"]},
                 {"type":1,"operatorStrategy":8,"sectionKeys":["stage2_pm"]},
                 {"type":0,"operatorStrategy":1,"sectionKeys":["stage3_biz"]},
                 {"type":1,"operatorStrategy":1,"sectionKeys":["stage4_audit"]}]
                """);
        ReflectionTestUtils.invokeMethod(configService, "validateWorkContactNodes", nodes);
        nodes.set(1, postNode(STAFFED_KEY));
        ReflectionTestUtils.invokeMethod(instanceService, "resolveInitiatorAssignees", nodes, "starter");
        assertEquals(List.of(1L, 3L), userIds(nodes.getJSONObject(1).getJSONArray("assignees")));
    }

    @Test
    void legacyPostIdsResolveUsersOfTheirWholeGroup()
    {
        JSONObject node = postNode();
        node.getJSONObject("operatorConfigs").getJSONObject("8").put("postIds", JSONArray.of(STAFFED_POST));

        ReflectionTestUtils.invokeMethod(instanceService, "resolvePostAssignees", JSONArray.of(node));

        assertEquals(List.of(1L, 3L), userIds(node.getJSONArray("assignees")));
    }

    @Test
    void displayUpgradesLegacyPostIdsToGroupKeys()
    {
        JSONObject node = postNode();
        node.getJSONObject("operatorConfigs").getJSONObject("8").put("postIds", JSONArray.of(STAFFED_POST));
        node.put("ccPostIds", JSONArray.of(EMPTY_POST));
        JSONObject config = new JSONObject();
        config.put("nodes", JSONArray.of(node));
        SysWorkflowConfig saved = new SysWorkflowConfig();
        saved.setConfigJson(config.toJSONString());
        when(configMapper.selectWorkflowConfigById(eq(8L))).thenReturn(saved);

        JSONObject shown = JSON.parseObject(configService.selectWorkflowConfigById(8L).getConfigJson())
                .getJSONArray("nodes").getJSONObject(0);

        JSONObject post = shown.getJSONObject("operatorConfigs").getJSONObject("8");
        assertEquals(List.of(STAFFED_KEY), post.getJSONArray("postKeys").toList(String.class));
        assertEquals(List.of("制造部 / 监造工程师"), post.getJSONArray("posts").toList(String.class));
        assertEquals(List.of(EMPTY_KEY), shown.getJSONArray("ccPostKeys").toList(String.class));
        assertTrue(!post.containsKey("postIds") && !shown.containsKey("ccPostIds"));
    }

    @Test
    void postUsersPreviewListsUsersPerGroup()
    {
        WorkflowPostUser inactiveA = postUser(7L);
        inactiveA.setPostName("质量主管");
        WorkflowPostUser inactiveB = postUser(8L);
        inactiveB.setPostName("质量主管");
        when(postMapper.selectWorkflowPostGroupInactiveUsers(any())).thenReturn(List.of(inactiveA, inactiveB));

        List<WorkflowPostOption> groups = configService.selectWorkflowPostUsers(STAFFED_KEY + "," + EMPTY_KEY + ",bad");

        assertEquals(List.of(STAFFED_KEY, EMPTY_KEY), groups.stream().map(WorkflowPostOption::getKey).toList());
        assertEquals(2, groups.get(0).getUsers().size());
        assertTrue(groups.get(1).getUsers().isEmpty());
        assertEquals(List.of(7L, 8L), groups.get(1).getInactiveUsers().stream()
                .map(WorkflowPostUser::getUserId).toList());
        assertEquals(List.of(0, 2), groups.stream().map(WorkflowPostOption::getInactiveUserCount).toList());
    }

    @Test
    void postNodeWithoutAnyUserBlocksStartAndNamesThePost()
    {
        JSONObject node = postNode(EMPTY_KEY);

        ServiceException error = assertThrows(ServiceException.class,
                () -> ReflectionTestUtils.invokeMethod(instanceService, "resolvePostAssignees", JSONArray.of(node)));

        assertTrue(error.getMessage().contains("制造部 / 质量主管"), error.getMessage());
    }

    @Test
    void publishSnapshotDoesNotRequireUsersForPostNode()
    {
        JSONObject config = new JSONObject();
        config.put("nodes", JSONArray.of(postNode(EMPTY_KEY)));

        String snapshot = ReflectionTestUtils.invokeMethod(instanceService, "freezeAssigneeSnapshot", config.toJSONString());

        assertTrue(JSON.parseObject(snapshot).getJSONArray("nodes").getJSONObject(0).getJSONArray("assignees").isEmpty());
    }

    @Test
    void ccPostUsersMergeWithDirectUsersAndEmptyPostIsSkipped()
    {
        JSONObject node = JSONObject.parseObject(
                "{\"type\":1,\"name\":\"审核\",\"ccEnabled\":true,\"ccAssignees\":[{\"userId\":1},{\"userId\":2}]}");
        node.put("ccPostKeys", JSONArray.of(STAFFED_KEY, EMPTY_KEY));

        ReflectionTestUtils.invokeMethod(instanceService, "resolvePostCcAssignees", JSONArray.of(node));

        assertEquals(List.of(1L, 2L, 3L), userIds(node.getJSONArray("ccAssignees")));
    }

    @Test
    void ccAcceptsPostsWithoutDirectUsersButRejectsEmptyAndDisabledTargets()
    {
        JSONObject node = new JSONObject();
        node.put("ccPostKeys", JSONArray.of(STAFFED_KEY));
        ReflectionTestUtils.invokeMethod(configService, "validateCcTargets", node, 2);

        assertThrows(ServiceException.class,
                () -> ReflectionTestUtils.invokeMethod(configService, "validateCcTargets", new JSONObject(), 2));
        node.put("ccPostKeys", JSONArray.of(WorkflowPostOption.groupKey(1L, null, "不存在")));
        assertThrows(ServiceException.class,
                () -> ReflectionTestUtils.invokeMethod(configService, "validateCcTargets", node, 2));
        node.put("ccPostKeys", JSONArray.of(STAFFED_KEY, STAFFED_KEY));
        assertThrows(ServiceException.class,
                () -> ReflectionTestUtils.invokeMethod(configService, "validateCcTargets", node, 2));
    }

    @Test
    void firstNodeCannotUsePostStrategy()
    {
        JSONObject node = postNode(STAFFED_KEY);
        node.put("type", "1");
        node.put("signMode", 0);

        ServiceException error = assertThrows(ServiceException.class,
                () -> ReflectionTestUtils.invokeMethod(configService, "validateNode", node, 1, true, 0));

        assertTrue(error.getMessage().contains("首个办理节点"), error.getMessage());
    }

    @Test
    void publishWarnsAboutCcPostWithoutUsers()
    {
        JSONObject node = JSONObject.parseObject("{\"type\":1,\"name\":\"审核\",\"ccEnabled\":true}");
        node.put("ccPostKeys", JSONArray.of(STAFFED_KEY, EMPTY_KEY));
        JSONObject config = new JSONObject();
        config.put("nodes", JSONArray.of(node));
        SysWorkflowConfig saved = new SysWorkflowConfig();
        saved.setConfigJson(config.toJSONString());
        when(configMapper.selectWorkflowConfigById(eq(7L))).thenReturn(saved);

        List<String> warnings = configService.selectWorkflowPublishWarnings(7L);

        assertEquals(1, warnings.size());
        assertTrue(warnings.get(0).contains("制造部 / 质量主管"), warnings.get(0));
    }

    private JSONObject postNode(String... postKeys)
    {
        JSONObject node = JSONObject.parseObject("{\"type\":1,\"name\":\"审核\",\"operatorStrategy\":8}");
        JSONObject config = new JSONObject();
        config.put("postKeys", JSONArray.of((Object[]) postKeys));
        JSONObject configs = new JSONObject();
        configs.put("8", config);
        node.put("operatorConfigs", configs);
        return node;
    }

    private WorkflowPostOption post(String name)
    {
        WorkflowPostOption post = new WorkflowPostOption();
        post.setPostName(name);
        post.setDeptId(1L);
        post.setDeptName("制造部");
        post.setStatus("0");
        return post;
    }

    private WorkflowPostUser postUser(Long userId)
    {
        WorkflowPostUser user = new WorkflowPostUser();
        user.setUserId(userId);
        user.setDeptId(1L);
        user.setPostName("监造工程师");
        return user;
    }

    private SysUser activeUser(Long userId)
    {
        SysUser user = new SysUser(userId);
        user.setUserName("user" + userId);
        user.setNickName("人员" + userId);
        return user;
    }

    private List<Long> userIds(JSONArray people)
    {
        return people.stream().map(item -> ((JSONObject) item).getLong("userId")).toList();
    }
}
