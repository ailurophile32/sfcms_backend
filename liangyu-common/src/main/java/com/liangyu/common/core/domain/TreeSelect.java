package com.liangyu.common.core.domain;

import lombok.Data;
import java.io.Serializable;
import java.util.List;
import java.util.stream.Collectors;
import com.fasterxml.jackson.annotation.JsonInclude;
import com.liangyu.common.constant.UserConstants;
import com.liangyu.common.core.domain.entity.SysDept;
import com.liangyu.common.core.domain.entity.SysMenu;
import com.liangyu.common.utils.StringUtils;

/**
 * Treeselect树结构实体类
 * 
 * @author liangyu
 */
@Data
public class TreeSelect implements Serializable
{
    private static final long serialVersionUID = 1L;

    /** 节点ID */
    private Long id;

    /** 节点名称 */
    private String label;

    /** 节点禁用 */
    private boolean disabled = false;

    /** 菜单类型（M目录 C菜单 F按钮） */
    @JsonInclude(JsonInclude.Include.NON_EMPTY)
    private String menuType;

    /** 子节点 */
    @JsonInclude(JsonInclude.Include.NON_EMPTY)
    private List<TreeSelect> children;

    public TreeSelect()
    {

    }

    public TreeSelect(SysDept dept)
    {
        this.id = dept.getDeptId();
        this.label = dept.getDeptName();
        this.disabled = StringUtils.equals(UserConstants.DEPT_DISABLE, dept.getStatus());
        this.children = dept.getChildren().stream().map(TreeSelect::new).collect(Collectors.toList());
    }

    public TreeSelect(SysMenu menu)
    {
        this.id = menu.getMenuId();
        this.label = menu.getMenuName();
        this.menuType = menu.getMenuType();
        this.children = menu.getChildren().stream().map(TreeSelect::new).collect(Collectors.toList());
    }


}
