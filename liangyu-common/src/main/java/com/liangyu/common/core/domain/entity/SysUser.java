package com.liangyu.common.core.domain.entity;

import java.util.Date;
import java.util.List;
import jakarta.validation.constraints.*;
import lombok.Data;
import com.fasterxml.jackson.annotation.JsonFormat;
import com.fasterxml.jackson.annotation.JsonIgnore;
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
    @Excel(name = "部门", sort = 9, comment = "必填，填写系统部门管理中已维护的部门名称。")
    private String deptName;

    /** 工号 */
    @Excel(name = "登录账号", importAliases = {"工号", "用户账号"}, sort = 1, comment = "必填，填写系统登录账号，导入覆盖时按登录账号匹配用户。")
    private String userName;

    /** 用户昵称 */
    @Excel(name = "用户姓名", importAliases = {"员工名", "用户昵称", "姓名"}, sort = 2, comment = "必填，填写用户姓名。")
    private String nickName;

    /** 用户类型（00内部 01外部） */
    @Excel(name = "用户类型", readConverterExp = "00=内部,01=外部", sort = 7, comment = "仅可填写：内部、外部。")
    private String userType;

    /** 角色名称 */
    @Excel(name = "角色", sort = 4, comment = "填写角色管理中已维护的角色名称。")
    private String roleName;

    /** 公司名称 */
    @Excel(name = "公司", sort = 8, comment = "填写系统维护的公司名称；外部用户按实际公司填写。")
    private String companyName;

    /** External company name */
    private String externalCompany;

    /** External dept name */
    private String externalDept;

    /** HRP岗位ID，仅由HRP同步维护。 */
    private Long postId;

    /** HRP岗位名称，列表展示用。 */
    private String postName;

    /** HRP职务原文，仅由HRP同步维护。 */
    private String jobTitle;

    /** Global list search keyword */
    private String filter;

    /** 用户邮箱 */
    @Excel(name = "Email", sort = 6, comment = "填写邮箱格式，例如 user@example.com。")
    private String email;

    /** 联系号码按文本保存，支持手机号、座机、短号及分机说明。 */
    @Excel(name = "联系电话", importAliases = {"手机号", "手机号码"}, cellType = ColumnType.TEXT, sort = 5, comment = "按文本填写手机号、座机或短号，最多50个字符，保留前导零和符号。")
    @Size(max = 50, message = "联系号码长度不能超过50个字符")
    private String phonenumber;

    /** 电话分机号 */
    private String telephoneExtension;

    /** 用户性别 */
    @Excel(name = "性别", readConverterExp = "0=男,1=女,2=未知", sort = 3, comment = "仅可填写：男、女、未知。")
    private String sex;

    /** 用户头像 */
    private String avatar;

    /** 个人电子签名私有文件标识，不通过用户资料接口暴露。 */
    @JsonIgnore
    private String signatureFileName;

    /** 密码 */
    private String password;

    /** 账号状态（0正常 1停用） */
    @Excel(name = "账号状态", readConverterExp = "0=正常,1=停用", type = Type.EXPORT)
    private String status;

    /** 是否激活（Y是 N否） */
    @Excel(name = "激活状态", importAliases = {"激活", "启用状态"}, readConverterExp = "Y=是,N=否", sort = 10, comment = "仅可填写：是、否。")
    private String activeFlag;

    /** 删除标记：0未删除，删除后写入本行用户ID */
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
