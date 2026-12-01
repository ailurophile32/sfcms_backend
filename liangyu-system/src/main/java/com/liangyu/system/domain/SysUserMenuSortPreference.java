package com.liangyu.system.domain;

import com.liangyu.common.core.domain.BaseEntity;
import lombok.Data;
import lombok.EqualsAndHashCode;

/**
 * 用户个人菜单排序偏好实体（对应表 public.sys_user_menu_sort_preference）。
 *
 * 功能职责：按用户与稳定菜单ID保存同级显示顺序覆写记录。
 * 约束条件：每个 (userId, menuId) 唯一；parentId 记录保存时父目录用于防跨目录失效错位。
 */
@Data
@EqualsAndHashCode(callSuper = true)
public class SysUserMenuSortPreference extends BaseEntity
{
    private static final long serialVersionUID = 1L;

    /** 主键ID */
    private Long preferenceId;

    /** 用户ID（逻辑关联 sys_user.user_id） */
    private Long userId;

    /** 菜单ID（逻辑关联 sys_menu.menu_id） */
    private Long menuId;

    /** 保存时所属父菜单ID（0表示一级菜单） */
    private Long parentId;

    /** 个人同级显示顺序（从1开始升序） */
    private Integer orderNum;
}
