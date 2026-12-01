package com.liangyu.system.mapper;

import java.util.Date;
import java.util.List;
import org.apache.ibatis.annotations.Param;
import com.liangyu.common.core.domain.entity.SysUser;

/**
 * 用户表 数据层
 * 
 * @author liangyu
 */
public interface SysUserMapper
{
    /**
     * 根据条件分页查询用户列表
     * 
     * @param sysUser 用户信息
     * @return 用户信息集合信息
     */
    public List<SysUser> selectUserList(SysUser sysUser);

    /**
     * 查询远程下拉候选用户。
     *
     * @param user 带关键字、分页、过滤和数据权限参数的用户查询对象
     * @return 用户候选集合
     */
    public List<SysUser> selectUserOptionMatches(SysUser user);

    /**
     * 按ID补齐已选用户候选。
     *
     * @param user 带数据权限参数的用户查询对象
     * @param userIds 用户ID集合
     * @return 用户候选集合
     */
    public List<SysUser> selectUserOptionsByIds(@Param("user") SysUser user, @Param("userIds") List<Long> userIds);

    /** 只为已通过数据范围筛选的用户批量补齐角色，不扩大候选用户集合。 */
    List<SysUser> selectUserRoleSnapshots(@Param("userIds") List<Long> userIds);

    /**
     * 根据条件分页查询已配用户角色列表
     * 
     * @param user 用户信息
     * @return 用户信息集合信息
     */
    public List<SysUser> selectAllocatedList(SysUser user);

    /**
     * 根据条件分页查询未分配用户角色列表
     * 
     * @param user 用户信息
     * @return 用户信息集合信息
     */
    public List<SysUser> selectUnallocatedList(SysUser user);

    /**
     * 通过用户名查询用户
     * 
     * @param userName 用户名
     * @return 用户对象信息
     */
    public SysUser selectUserByUserName(String userName);

    /** 按本次导入涉及的账号批量读取当前用户，空集合不得扩大为全表查询。 */
    List<SysUser> selectUsersByNames(@Param("userNames") List<String> userNames);

    /** 按导入姓名批量精确匹配未删除用户；保留全部同名候选，不因账号停用丢失历史签字身份。 */
    List<SysUser> selectSignatureUsersByDisplayNames(@Param("names") List<String> names);

    /**
     * 通过用户ID查询用户
     * 
     * @param userId 用户ID
     * @return 用户对象信息
     */
    public SysUser selectUserById(Long userId);

    public List<SysUser> selectWorkflowAssignees(@Param("userIds") List<Long> userIds);

    /**
     * 查询拥有指定业务菜单流程动作按钮权限的可用用户，用于“所有人”节点生成待办。
     *
     * @param menuId 业务菜单 ID，必须来自 BusinessFormKey 白名单
     * @param actions 当前节点动作编码集合
     * @return 可生成流程待办的用户集合
     */
    public List<SysUser> selectWorkflowActionAssignees(@Param("menuId") Long menuId, @Param("actions") List<String> actions);

    /** 实时核对有效用户的业务菜单新增权限，用于首节点“所有人”的首次发起。 */
    boolean hasWorkflowStartAddPermission(@Param("menuId") Long menuId, @Param("userId") Long userId);

    /**
     * 新增用户信息
     * 
     * @param user 用户信息
     * @return 结果
     */
    public int insertUser(SysUser user);

    /**
     * 修改用户信息
     * 
     * @param user 用户信息
     * @return 结果
     */
    public int updateUser(SysUser user);

    /**
     * 修改用户头像
     * 
     * @param userId 用户ID
     * @param avatar 头像地址
     * @return 结果
     */
    public int updateUserAvatar(@Param("userId") Long userId, @Param("avatar") String avatar);

    /** 仅更新当前用户的个人电子签名私有文件标识。 */
    public int updateUserSignature(@Param("userId") Long userId,
            @Param("signatureFileName") String signatureFileName);

    /**
     * 修改用户状态
     * 
     * @param userId 用户ID
     * @param status 状态
     * @param updateBy 更新人姓名快照
     * @param updateUserId 更新人稳定用户 ID
     * @return 结果
     */
    public int updateUserStatus(@Param("userId") Long userId, @Param("status") String status,
            @Param("updateBy") String updateBy, @Param("updateUserId") Long updateUserId);

    /**
     * 修改用户激活状态
     *
     * @param userId 用户ID
     * @param activeFlag 激活状态
     * @param updateBy 更新人姓名快照
     * @param updateUserId 更新人稳定用户 ID
     * @return 结果
     */
    public int updateUserActiveFlag(@Param("userId") Long userId, @Param("activeFlag") String activeFlag,
            @Param("updateBy") String updateBy, @Param("updateUserId") Long updateUserId);

    /**
     * 更新用户登录信息（IP和登录时间）
     * 
     * @param userId 用户ID
     * @param loginIp 登录IP地址
     * @param loginDate 登录时间
     * @return 结果
     */
    public int updateLoginInfo(@Param("userId") Long userId, @Param("loginIp") String loginIp, @Param("loginDate") Date loginDate);

    /**
     * 重置用户密码
     * 
     * @param userId 用户ID
     * @param password 密码
     * @param updateBy 更新人姓名快照
     * @param updateUserId 更新人稳定用户 ID
     * @return 结果
     */
    public int resetUserPwd(@Param("userId") Long userId, @Param("password") String password,
            @Param("updateBy") String updateBy, @Param("updateUserId") Long updateUserId);

    /**
     * 通过用户ID删除用户
     * 
     * @param userId 用户ID
     * @return 结果
     */
    public int deleteUserById(Long userId);

    /**
     * 批量删除用户信息
     * 
     * @param userIds 需要删除的用户ID
     * @return 结果
     */
    public int deleteUserByIds(Long[] userIds);

    /**
     * 校验用户名称是否唯一
     * 
     * @param userName 用户名称
     * @return 结果
     */
    public SysUser checkUserNameUnique(String userName);

    /**
     * 校验手机号码是否唯一
     *
     * @param phonenumber 手机号码
     * @return 结果
     */
    public SysUser checkPhoneUnique(String phonenumber);

    /**
     * 校验email是否唯一
     *
     * @param email 用户邮箱
     * @return 结果
     */
    public SysUser checkEmailUnique(String email);
}
