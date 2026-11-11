package com.liangyu.system.mapper;

import com.liangyu.system.domain.WorkflowPostOption;
import com.liangyu.system.domain.WorkflowPostUser;
import java.util.List;
import org.apache.ibatis.annotations.Param;

/** 流程按岗位取人的只读查询；岗位数据仅由HRP同步维护。 */
public interface SysWorkflowPostMapper
{
    /**
     * 按岗位记录查询；现仅用于把旧配置保存的岗位ID换算为岗位分组。
     *
     * @param keyword 岗位或部门名称关键字，可空
     * @param postIds 指定岗位ID，可空；传入时不过滤停用岗位、不分页，用于回显和校验
     * @param pageSize 页大小，可空表示不分页
     * @param offset 偏移量
     * @return 岗位及所属部门名称
     */
    List<WorkflowPostOption> selectWorkflowPostOptions(@Param("keyword") String keyword,
            @Param("postIds") List<Long> postIds, @Param("pageSize") Integer pageSize, @Param("offset") Long offset);

    /**
     * 按“部门 + 岗位名”分组查询岗位选项。
     *
     * @param keyword 岗位或部门名称关键字，可空
     * @param groups 指定分组，可空；传入时不过滤停用岗位、不分页，用于回显和校验
     * @param pageSize 页大小，可空表示不分页
     * @param offset 偏移量
     * @return 岗位分组，status 为 0 表示分组内至少一条岗位启用
     */
    List<WorkflowPostOption> selectWorkflowPostGroups(@Param("keyword") String keyword,
            @Param("groups") List<WorkflowPostOption> groups, @Param("pageSize") Integer pageSize,
            @Param("offset") Long offset);

    /**
     * 查询岗位分组下全部启用岗位的可办理用户。
     *
     * @param groups 岗位分组，不能为空
     * @return 正常、在职且未删除的用户及其所属分组
     */
    List<WorkflowPostUser> selectWorkflowPostGroupUsers(@Param("groups") List<WorkflowPostOption> groups);

    /**
     * 统计岗位分组下正常但未激活的用户数，仅用于配置页提示。
     *
     * @param groups 岗位分组，不能为空
     * @return 有未激活用户的分组及 inactiveUserCount
     */
    List<WorkflowPostOption> selectWorkflowPostGroupInactiveCounts(@Param("groups") List<WorkflowPostOption> groups);
}
