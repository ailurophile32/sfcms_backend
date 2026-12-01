package com.liangyu.system.domain.dto;

import java.util.List;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import lombok.Data;

/**
 * 个人菜单排序保存请求参数。
 *
 * 功能职责：按父菜单分组接收当前登录用户的同级菜单ID顺序列表。
 * 约束条件：不接收用户身份字段；仅允许提交同父级下当前用户可见且已授权的菜单ID。
 */
@Data
public class SysUserMenuSortSaveRequest
{
    /** 按父菜单ID划分的同级排序分组列表，传空数组等价于恢复全部默认顺序。 */
    @NotNull(message = "菜单排序分组不能为空")
    @Valid
    private List<GroupItem> groups;

    /** 单个父菜单下的同级排序分组。 */
    @Data
    public static class GroupItem
    {
        /** 父菜单ID，0 表示一级菜单。 */
        @NotNull(message = "父菜单ID不能为空")
        @Min(value = 0, message = "父菜单ID不能小于0")
        private Long parentId;

        /** 该父菜单下按期望展示顺序排列的稳定菜单ID列表。 */
        @NotEmpty(message = "同级菜单ID列表不能为空")
        private List<@NotNull(message = "菜单ID不能为空") Long> menuIds;
    }
}
