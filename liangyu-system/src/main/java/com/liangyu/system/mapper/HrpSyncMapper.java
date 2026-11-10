package com.liangyu.system.mapper;

import com.liangyu.common.core.domain.entity.SysDept;
import com.liangyu.common.core.domain.entity.SysUser;
import com.liangyu.system.integration.hrp.HrpPost;
import java.util.List;
import org.apache.ibatis.annotations.Param;

/** HRP专用有限字段写入；复用原有表，持久保存组织外部码，不重建用户角色。 */
public interface HrpSyncMapper
{
    /** 事务级互斥同时保护手工同步和Quartz任务，连接归还前自动释放。 */
    boolean trySyncLock();
    /** 在消耗HRP调用额度前确认组织编码字段及有效唯一索引已升级。 */
    boolean organizationSchemaReady();
    /** 短事务串行化部门新增及序列高水位维护。 */
    void lockDepartments();
    /** 读取现有完整组织树以校验层级和循环，不按名称自动合并。 */
    List<SysDept> selectDepartments();
    /** 人员写入前通过主键重新核对部门状态。 */
    SysDept selectDepartment(@Param("id") long id);
    /** 包含已删除记录，防止同工号重建为新ID；本地重复记录不任取一条覆盖。 */
    List<SysUser> selectUsers(@Param("staffNo") String staffNo);
    /** 排除当前用户后检查联系方式冲突。 */
    int countContactConflicts(@Param("userId") Long userId, @Param("phone") String phone, @Param("email") String email);
    /** 只绑定现有公司外部码，不修改公司的主键、名称、层级或状态。 */
    int bindCompany(@Param("id") long id, @Param("code") String code, @Param("actor") String actor);
    /** 新组织使用数据库自增ID，并回填同一实体；HRP编码不作为本地主键。 */
    int insertDepartment(SysDept department);
    /** 只修改组织名称、关系和状态，保留联系方式及其他本地配置。 */
    int updateDepartment(SysDept department);
    /** 同步修改受影响下级的祖级路径，保持非HRP下级组织的引用完整。 */
    int updateDescendantPaths(@Param("oldPrefix") String oldPrefix, @Param("newPrefix") String newPrefix);
    /** 创建前校正原有序列高水位，避免导入的既有公司ID与自增新部门碰撞。 */
    Long advanceDepartmentSequence();
    /** 在消耗HRP调用额度前确认岗位表、唯一索引及用户岗位/职务字段已升级。 */
    boolean postSchemaReady();
    /** 读取全部已同步岗位，用于按HRP编码原位更新。 */
    List<HrpPost> selectPosts();
    /** 新岗位使用数据库自增ID，并回填同一实体。 */
    int insertPost(HrpPost post);
    /** 按HRP岗位编码更新名称、所属部门和状态，保留postId。 */
    int updatePost(HrpPost post);
    /** 显式写入可空部门，只新增人员自身，不创建或重置任何角色关系。 */
    int insertUser(SysUser user);
    /** 白名单仅包含姓名、联系方式、已匹配部门及审计字段；空部门保留原值。 */
    int updateUser(SysUser user);
}
