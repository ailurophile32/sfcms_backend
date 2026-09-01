package com.liangyu.common.core.domain.entity;

import lombok.Data;
import java.util.Set;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import com.liangyu.common.annotation.Excel;
import com.liangyu.common.annotation.Excel.ColumnType;
import com.liangyu.common.annotation.Excel.Type;
import com.liangyu.common.constant.Constants;
import com.liangyu.common.core.domain.BaseEntity;

/**
 * 角色表 sys_role
 * 
 * @author liangyu
 */
@Data
public class SysRole extends BaseEntity
{
    private static final long serialVersionUID = 1L;

    /** 角色ID */
    @Excel(name = "角色序号", cellType = ColumnType.NUMERIC, type = Type.EXPORT)
    private Long roleId;

    /** 角色名称 */
    @Excel(name = "角色名称", sort = 1, comment = "必填，角色名称长度不能超过30个字符。")
    @NotBlank(message = "角色名称不能为空")
    @Size(min = 0, max = 30, message = "角色名称长度不能超过30个字符")
    private String roleName;

    /** 角色权限 */
    @Excel(name = "角色权限", type = Type.EXPORT)
    @NotBlank(message = "权限字符不能为空")
    @Size(min = 0, max = 100, message = "权限字符长度不能超过100个字符")
    private String roleKey;

    /** 角色排序 */
    @Excel(name = "角色排序", type = Type.EXPORT)
    @NotNull(message = "显示顺序不能为空")
    private Integer roleSort;

    /** 数据范围（1：所有数据权限；2：自定义数据权限；3：本部门数据权限；4：本部门及以下数据权限；5：仅本人数据权限） */
    @Excel(name = "数据范围", readConverterExp = "1=所有数据权限,2=自定义数据权限,3=本部门数据权限,4=本部门及以下数据权限,5=仅本人数据权限", type = Type.EXPORT)
    private String dataScope;

    /** 菜单树选择项是否关联显示（ 0：父子不互相关联显示 1：父子互相关联显示） */
    private boolean menuCheckStrictly;

    /** 部门树选择项是否关联显示（0：父子不互相关联显示 1：父子互相关联显示 ） */
    private boolean deptCheckStrictly;

    /** 角色状态（0正常 1停用） */
    @Excel(name = "状态", readConverterExp = "0=启用,1=停用", sort = 3, comment = "仅可填写：启用、停用；空白按启用处理。")
    private String status;

    /** 删除标记：0未删除，删除后写入本行角色ID */
    private String delFlag;

    /** 用户是否存在此角色标识 默认不存在 */
    private boolean flag = false;

    /** 关联用户数量 */
    private Integer userCount;

    /** 角色描述（用于角色列表和导入模板的“描述”列） */
    @Excel(name = "描述", sort = 2)
    @Size(max = 500, message = "备注长度不能超过500个字符")
    private String remark;

    /** 列表通用搜索 */
    private String filter;

    /** 菜单组 */
    private Long[] menuIds;

    /** 部门组（数据权限） */
    private Long[] deptIds;

    /** 角色菜单权限 */
    private Set<String> permissions;

    public SysRole()
    {

    }

    public SysRole(Long roleId)
    {
        this.roleId = roleId;
    }


    public boolean isAdmin()
    {
        return isAdmin(this.roleId) || Constants.SUPER_ADMIN.equals(this.roleKey);
    }

    public static boolean isAdmin(Long roleId)
    {
        return roleId != null && 1L == roleId;
    }


}
