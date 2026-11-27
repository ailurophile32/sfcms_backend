package com.liangyu.system.service.impl;

import static org.junit.jupiter.api.Assertions.assertEquals;

import com.liangyu.system.domain.DeptPostUserCandidate;
import com.liangyu.system.domain.WorkflowPostOption;
import com.liangyu.system.domain.WorkflowPostUser;
import com.liangyu.system.mapper.SysWorkflowPostMapper;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

/** 流程配置岗位人员预览同时返回可办理人员和未激活人员明细。 */
class SysWorkflowPostPreviewTest
{
    private static final String POST_NAME = "招聘与培训";
    private static final String POST_KEY = WorkflowPostOption.groupKey(1L, null, POST_NAME);

    @Test
    void previewReturnsInactiveUsersAndCompatibleCount()
    {
        SysWorkflowConfigServiceImpl service = new SysWorkflowConfigServiceImpl(null, null, null, null);
        ReflectionTestUtils.setField(service, "workflowPostMapper", new PreviewPostMapper());

        List<WorkflowPostOption> groups = service.selectWorkflowPostUsers(POST_KEY);

        assertEquals(1, groups.size());
        assertEquals(List.of(11L), groups.get(0).getUsers().stream().map(WorkflowPostUser::getUserId).toList());
        assertEquals(List.of(12L), groups.get(0).getInactiveUsers().stream()
                .map(WorkflowPostUser::getUserId).toList());
        assertEquals(1, groups.get(0).getInactiveUserCount());
    }

    private static class PreviewPostMapper implements SysWorkflowPostMapper
    {
        @Override
        public List<WorkflowPostOption> selectWorkflowPostOptions(String keyword, List<Long> postIds,
                Integer pageSize, Long offset)
        {
            return List.of();
        }

        @Override
        public List<WorkflowPostOption> selectWorkflowPostGroups(String keyword, List<WorkflowPostOption> groups,
                Integer pageSize, Long offset)
        {
            WorkflowPostOption group = WorkflowPostOption.parseGroupKey(POST_KEY);
            group.setDeptName("人力资源部人事管理");
            group.setStatus("0");
            return List.of(group);
        }

        @Override
        public List<WorkflowPostUser> selectWorkflowPostGroupUsers(List<WorkflowPostOption> groups)
        {
            return List.of(user(11L));
        }

        @Override
        public List<WorkflowPostUser> selectWorkflowPostGroupInactiveUsers(List<WorkflowPostOption> groups)
        {
            return List.of(user(12L));
        }

        @Override
        public List<DeptPostUserCandidate> selectDeptPostUserCandidates(Long deptId, String keyword)
        {
            return List.of();
        }

        private WorkflowPostUser user(Long userId)
        {
            WorkflowPostUser user = new WorkflowPostUser();
            user.setUserId(userId);
            user.setDeptId(1L);
            user.setPostName(POST_NAME);
            return user;
        }
    }
}
