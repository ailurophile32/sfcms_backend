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

/** 按岗位取人：发起时解析并冻结、办理岗位无人阻断、抄送岗位与具体人员合并且无人不阻断。 */
class SysWorkflowPostAssigneeTest
{
    private static final Long STAFFED_POST = 10L;
    private static final Long EMPTY_POST = 11L;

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
                    .map(id -> post(id, id.equals(STAFFED_POST) ? "监造工程师" : "质量主管", "0")).toList();
        });
        when(postMapper.selectWorkflowPostUsers(any())).thenAnswer(invocation ->
        {
            List<Long> ids = invocation.getArgument(0);
            return ids.contains(STAFFED_POST) ? List.of(postUser(1L), postUser(3L)) : List.of();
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
        JSONObject node = postNode(STAFFED_POST, EMPTY_POST);

        ReflectionTestUtils.invokeMethod(instanceService, "resolvePostAssignees", JSONArray.of(node));

        assertEquals(List.of(1L, 3L), userIds(node.getJSONArray("assignees")));
    }

    @Test
    void postNodeWithoutAnyUserBlocksStartAndNamesThePost()
    {
        JSONObject node = postNode(EMPTY_POST);

        ServiceException error = assertThrows(ServiceException.class,
                () -> ReflectionTestUtils.invokeMethod(instanceService, "resolvePostAssignees", JSONArray.of(node)));

        assertTrue(error.getMessage().contains("制造部 / 质量主管"), error.getMessage());
    }

    @Test
    void publishSnapshotDoesNotRequireUsersForPostNode()
    {
        JSONObject config = new JSONObject();
        config.put("nodes", JSONArray.of(postNode(EMPTY_POST)));

        String snapshot = ReflectionTestUtils.invokeMethod(instanceService, "freezeAssigneeSnapshot", config.toJSONString());

        assertTrue(JSON.parseObject(snapshot).getJSONArray("nodes").getJSONObject(0).getJSONArray("assignees").isEmpty());
    }

    @Test
    void ccPostUsersMergeWithDirectUsersAndEmptyPostIsSkipped()
    {
        JSONObject node = JSONObject.parseObject(
                "{\"type\":1,\"name\":\"审核\",\"ccEnabled\":true,\"ccAssignees\":[{\"userId\":1},{\"userId\":2}]}");
        node.put("ccPostIds", JSONArray.of(STAFFED_POST, EMPTY_POST));

        ReflectionTestUtils.invokeMethod(instanceService, "resolvePostCcAssignees", JSONArray.of(node));

        assertEquals(List.of(1L, 2L, 3L), userIds(node.getJSONArray("ccAssignees")));
    }

    @Test
    void ccAcceptsPostsWithoutDirectUsersButRejectsEmptyAndDisabledTargets()
    {
        JSONObject node = new JSONObject();
        node.put("ccPostIds", JSONArray.of(STAFFED_POST));
        ReflectionTestUtils.invokeMethod(configService, "validateCcTargets", node, 2);

        assertThrows(ServiceException.class,
                () -> ReflectionTestUtils.invokeMethod(configService, "validateCcTargets", new JSONObject(), 2));
        node.put("ccPostIds", JSONArray.of(99L));
        assertThrows(ServiceException.class,
                () -> ReflectionTestUtils.invokeMethod(configService, "validateCcTargets", node, 2));
    }

    @Test
    void firstNodeCannotUsePostStrategy()
    {
        JSONObject node = postNode(STAFFED_POST);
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
        node.put("ccPostIds", JSONArray.of(STAFFED_POST, EMPTY_POST));
        JSONObject config = new JSONObject();
        config.put("nodes", JSONArray.of(node));
        SysWorkflowConfig saved = new SysWorkflowConfig();
        saved.setConfigJson(config.toJSONString());
        when(configMapper.selectWorkflowConfigById(eq(7L))).thenReturn(saved);

        List<String> warnings = configService.selectWorkflowPublishWarnings(7L);

        assertEquals(1, warnings.size());
        assertTrue(warnings.get(0).contains("制造部 / 质量主管"), warnings.get(0));
    }

    private JSONObject postNode(Long... postIds)
    {
        JSONObject node = JSONObject.parseObject("{\"type\":1,\"name\":\"审核\",\"operatorStrategy\":8}");
        JSONObject config = new JSONObject();
        config.put("postIds", JSONArray.of((Object[]) postIds));
        JSONObject configs = new JSONObject();
        configs.put("8", config);
        node.put("operatorConfigs", configs);
        return node;
    }

    private WorkflowPostOption post(Long postId, String name, String status)
    {
        WorkflowPostOption post = new WorkflowPostOption();
        post.setPostId(postId);
        post.setPostName(name);
        post.setDeptName("制造部");
        post.setStatus(status);
        return post;
    }

    private SysUser postUser(Long userId)
    {
        SysUser user = new SysUser(userId);
        user.setPostId(STAFFED_POST);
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
