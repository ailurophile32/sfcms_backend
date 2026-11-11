package com.liangyu.system.integration.hrp;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.liangyu.common.core.domain.entity.SysDept;
import com.liangyu.common.core.domain.entity.SysUser;
import com.liangyu.system.mapper.HrpSyncMapper;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.transaction.PlatformTransactionManager;

/** 验证重复同步按HRP编码/工号原位更新，保留本地ID及账号受保护字段。 */
class HrpSyncWriterTest
{
    private static final HrpSyncWriter.Actor ACTOR = new HrpSyncWriter.Actor("quartz", null);
    private final HrpSyncMapper mapper = mock(HrpSyncMapper.class);
    private final HrpSyncWriter writer = new HrpSyncWriter(mapper, mock(PlatformTransactionManager.class));

    @Test
    void repeatedDepartmentSyncKeepsLocalIdAndUpdatesInPlace()
    {
        SysDept company = dept(100L, 0L, "0", "公司", null);
        SysDept bound = dept(205L, 100L, "0,100", "旧名称", "D1");
        when(mapper.selectDepartments()).thenReturn(List.of(company, bound));
        when(mapper.updateDepartment(any())).thenReturn(1);

        var change = writer.department(new HrpClient.Department("D1", "ROOT", "新名称", 0),
                100L, 100L, ACTOR, false, HrpSyncWriter.index(List.of(company, bound)));

        assertEquals(205L, change.departmentId());
        assertFalse(change.created());
        ArgumentCaptor<SysDept> saved = ArgumentCaptor.forClass(SysDept.class);
        verify(mapper).updateDepartment(saved.capture());
        assertEquals("新名称", saved.getValue().getDeptName());
        verify(mapper, never()).insertDepartment(any());
    }

    @Test
    void previewCreatesSimulatedDepartmentWithoutWriting()
    {
        Map<Long, SysDept> tree = HrpSyncWriter.index(List.of(dept(100L, 0L, "0", "公司", "ROOT")));

        var change = writer.department(new HrpClient.Department("D2", "ROOT", "新部门", 0),
                100L, 100L, ACTOR, true, tree);

        assertTrue(change.created());
        assertEquals("D2", tree.get(change.departmentId()).getHrpDeptCode());
        verify(mapper, never()).insertDepartment(any());
        verify(mapper, never()).advanceDepartmentSequence();
    }

    @Test
    void existingUserKeepsIdAndUnmatchedDepartmentIsNotCleared()
    {
        SysUser old = new SysUser();
        old.setUserId(9L);
        old.setUserName("00123");
        old.setDelFlag("0");
        when(mapper.selectUsers("00123")).thenReturn(List.of(old));
        when(mapper.updateUser(any())).thenReturn(1);

        var change = writer.user(new HrpClient.Staff("00123", "张三", "", "a@b.cn", "X", "男", "激活", "P9", ""),
                null, null, ACTOR, false);

        assertFalse(change.created());
        assertTrue(change.departmentPending());
        ArgumentCaptor<SysUser> saved = ArgumentCaptor.forClass(SysUser.class);
        verify(mapper).updateUser(saved.capture());
        assertEquals(9L, saved.getValue().getUserId());
        // null在更新SQL中表示保留原值，不能清空旧部门、岗位、职务、电话或改写密码。
        assertEquals(null, saved.getValue().getDeptId());
        assertEquals(null, saved.getValue().getPostId());
        assertEquals(null, saved.getValue().getJobTitle());
        assertEquals(null, saved.getValue().getPhonenumber());
        assertEquals(null, saved.getValue().getPassword());
        verify(mapper, never()).insertUser(any());
    }

    @Test
    void userLinksMatchedPostAndJobTitle()
    {
        when(mapper.selectUsers("00456")).thenReturn(List.of());
        when(mapper.insertUser(any())).thenReturn(1);

        var change = writer.user(new HrpClient.Staff("00456", "李四", "", "", "", "女", "激活", "P1", "技术服务一级工程师"),
                null, 31L, ACTOR, false);

        assertTrue(change.created());
        ArgumentCaptor<SysUser> saved = ArgumentCaptor.forClass(SysUser.class);
        verify(mapper).insertUser(saved.capture());
        assertEquals(31L, saved.getValue().getPostId());
        assertEquals("技术服务一级工程师", saved.getValue().getJobTitle());
    }

    @Test
    void repeatedPostSyncKeepsPostIdAndDisablesDeletedPost()
    {
        HrpPost old = new HrpPost();
        old.setPostId(31L);
        old.setHrpPostCode("50156552");
        old.setPostName("旧岗位");
        Map<String, HrpPost> existing = new LinkedHashMap<>(Map.of("50156552", old));
        when(mapper.updatePost(any())).thenReturn(1);

        var change = writer.post(new HrpClient.Position("50156552", "技术服务一级工程师", "50155639", 1),
                205L, ACTOR, false, existing);

        assertEquals(31L, change.postId());
        assertFalse(change.created());
        ArgumentCaptor<HrpPost> saved = ArgumentCaptor.forClass(HrpPost.class);
        verify(mapper).updatePost(saved.capture());
        assertEquals("技术服务一级工程师", saved.getValue().getPostName());
        assertEquals(205L, saved.getValue().getDeptId());
        assertEquals("1", saved.getValue().getStatus());
        verify(mapper, never()).insertPost(any());
    }

    @Test
    void newPostIsInsertedWithUnmatchedDepartmentLeftEmpty()
    {
        when(mapper.insertPost(any())).thenAnswer(invocation -> {
            invocation.<HrpPost>getArgument(0).setPostId(77L);
            return 1;
        });
        Map<String, HrpPost> existing = new LinkedHashMap<>();

        var change = writer.post(new HrpClient.Position("50156553", "技术服务三级工程师", "UNKNOWN", 0),
                null, ACTOR, false, existing);

        assertEquals(77L, change.postId());
        assertTrue(change.created());
        assertEquals(77L, existing.get("50156553").getPostId());
        assertEquals(null, existing.get("50156553").getDeptId());
        assertEquals("0", existing.get("50156553").getStatus());
    }

    private static SysDept dept(Long id, Long parentId, String ancestors, String name, String code)
    {
        SysDept dept = new SysDept();
        dept.setDeptId(id);
        dept.setParentId(parentId);
        dept.setAncestors(ancestors);
        dept.setDeptName(name);
        dept.setHrpDeptCode(code);
        dept.setStatus("0");
        dept.setDelFlag("0");
        return dept;
    }
}
