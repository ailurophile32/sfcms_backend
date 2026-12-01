package com.liangyu.system.domain.vo;

import java.util.ArrayList;
import java.util.List;
import lombok.Data;

/**
 * 个人菜单排序树节点视图对象。
 *
 * 功能职责：向个人设置页下发当前用户可见菜单的展示信息、系统默认序号与个人覆写序号。
 */
@Data
public class SysUserMenuSortNodeVo
{
    /** 稳定菜单ID */
    private Long menuId;

    /** 父菜单ID（0表示一级菜单） */
    private Long parentId;

    /** 菜单名称 */
    private String menuName;

    /** 菜单类型（M目录 C菜单） */
    private String menuType;

    /** 菜单图标标识 */
    private String icon;

    /** 系统默认顺序（sys_menu.order_num） */
    private Integer defaultOrderNum;

    /** 当前用户自定义顺序（未自定义时为 null） */
    private Integer customOrderNum;

    /** 当前节点所在分组是否已启用个人排序 */
    private boolean customized;

    /** 同级可见子菜单列表 */
    private List<SysUserMenuSortNodeVo> children = new ArrayList<>();
}
