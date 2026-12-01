package com.liangyu.system.domain.vo;

import java.util.ArrayList;
import java.util.List;
import lombok.Data;

/**
 * 个人菜单排序配置视图对象。
 *
 * 功能职责：返回当前登录用户是否已启用自定义菜单排序及按当前生效顺序排列的可见菜单树。
 */
@Data
public class SysUserMenuSortVo
{
    /** 是否存在已持久化的个人菜单排序覆写 */
    private boolean configured;

    /** 当前用户在侧边栏实际可见的菜单树（已按生效顺序排列） */
    private List<SysUserMenuSortNodeVo> menus = new ArrayList<>();
}
