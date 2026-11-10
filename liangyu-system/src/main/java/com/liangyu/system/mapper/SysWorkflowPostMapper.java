package com.liangyu.system.mapper;

import com.liangyu.common.core.domain.entity.SysUser;
import com.liangyu.system.domain.WorkflowPostOption;
import java.util.List;
import org.apache.ibatis.annotations.Param;

/** 流程按岗位取人的只读查询；岗位数据仅由HRP同步维护。 */
public interface SysWorkflowPostMapper
{
    /**
     * 查询岗位选项。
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
     * 查询启用岗位下可办理流程的用户，只返回 userId 和 postId。
     *
     * @param postIds 岗位ID，不能为空
     * @return 正常、在职且未删除的用户
     */
    List<SysUser> selectWorkflowPostUsers(@Param("postIds") List<Long> postIds);
}
