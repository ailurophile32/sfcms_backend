package com.liangyu.common.core.domain.entity;

import java.util.Date;
import java.util.List;
import jakarta.validation.constraints.*;
import lombok.Data;
import com.fasterxml.jackson.annotation.JsonFormat;
import com.fasterxml.jackson.annotation.JsonProperty;
import com.liangyu.common.annotation.Excel;
import com.liangyu.common.annotation.Excel.ColumnType;
import com.liangyu.common.annotation.Excel.Type;
import com.liangyu.common.annotation.Excels;
import com.liangyu.common.core.domain.BaseEntity;
import com.liangyu.common.utils.SecurityUtils;
import com.liangyu.common.xss.Xss;

/**
 * 用户对象 sys_user
 * 
 * @author liangyu
 */
@Data
public class SysUser extends BaseEntity
{
    private static final long serialVersionUID = 1L;

    /** 用户ID */
    @Excel(name = "用户序号", type = Type.EXPORT, cellType = ColumnType.NUMERIC, prompt = "用户编号")
    private Long userId;

    /** 部门ID */
    private Long deptId;

    /** 部门名称（仅用户导入模板使用，导入时解析为部门ID） */
    @Excel(name = "部门", sort = 9)
    private String deptName;

    /** 工号 */
    @Excel(name = "工号", sort = 1)
    private String userName;

    /** 用户昵称 */
    @Excel(name = "员工名", sort = 2)
    private String nickName;

    /** 用户类型（00内部 01外部） */
    @Excel(name = "用户类型", readConverterExp = "00=内部,01=外部", sort = 7)
    private String userType;

    /** 角色名称 */
    @Excel(name = "角色", sort = 4)
    private String roleName;

    /** 公司名称 */
    @Excel(name = "公司", sort = 8)
    private String companyName;

    /** External company name */
    private String externalCompany;

    /** External dept name */
    private String externalDept;

    /** Global list search keyword */
    private String filter;

    /** 用户邮箱 */
    @Excel(name = "Email", sort = 6)
    private String email;

    /** 手机号码 */
    @Excel(name = "手机号", cellType = ColumnType.TEXT, sort = 5)
    private String phonenumber;

    /** 电话分机号 */
    private String telephoneExtension;

    /** 用户性别 */
    @Excel(name = "性别", readConverterExp = "0=男,1=女,2=未知", sort = 3)
    private String sex;

    /** 用户头像 */
    private String avatar;

    /** 密码 */
    private String password;

    /** 账号状态（0正常 1停用） */
    @Excel(name = "账号状态", readConverterExp = "0=正常,1=停用", type = Type.EXPORT)
    private String status;

    /** 是否激活（Y是 N否） */
    @Excel(name = "激活", readConverterExp = "Y=是,N=否", sort = 10)
    private String activeFlag;

    /** 删除标志（0代表存在 2代表删除） */
    private String delFlag;

    /** 最后登录IP */
    @Excel(name = "最后登录IP", type = Type.EXPORT)
    private String loginIp;

    /** 最后登录时间 */
    @JsonFormat(pattern = "yyyy-MM-dd HH:mm:ss")
    @Excel(name = "最后登录时间", width = 30, dateFormat = "yyyy-MM-dd HH:mm:ss", type = Type.EXPORT)
    private Date loginDate;

    /** 密码最后更新时间 */
    private Date pwdUpdateDate;

    /** 部门对象 */
    @Excels({
        @Excel(name = "部门名称", targetAttr = "deptName", type = Type.EXPORT),
        @Excel(name = "部门负责人", targetAttr = "leader", type = Type.EXPORT)
    })
    private SysDept dept;

    /** 角色对象 */
    private List<SysRole> roles;

    /** 角色组 */
    private Long[] roleIds;

    /** 角色ID */
    private Long roleId;

    public SysUser()
    {

    }

    public SysUser(Long userId)
    {
        this.userId = userId;
    }


    public boolean isAdmin()
    {
        return SecurityUtils.isAdmin(this.userId);
    }

}
