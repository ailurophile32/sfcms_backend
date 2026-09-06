package com.liangyu.system.mapper;

import java.util.List;
import org.apache.ibatis.annotations.Param;
import com.liangyu.system.domain.SysTableColumnOverride;

/**
 * 表格列覆盖数据访问接口。
 *
 * 功能职责：按系统默认层和当前用户层读取、写入和重置稀疏列覆盖。
 * 输入：稳定表格标识及服务端确定的用户 ID。
 * 输出：覆盖记录列表或受影响行数。
 * 约束：不得根据客户端输入读取或修改其他用户偏好。
 */
public interface SysTableColumnPreferenceMapper
{
    /** 查询全部表格的系统默认覆盖，供管理员列表按表格汇总。 */
    List<SysTableColumnOverride> selectAllDefaultOverrides();

    /** 查询指定表格的系统默认覆盖。 */
    List<SysTableColumnOverride> selectDefaultOverrides(@Param("tableName") String tableName);

    /** 批量新增或更新指定表格的系统默认覆盖。 */
    int upsertDefaultOverrides(@Param("overrides") List<SysTableColumnOverride> overrides);

    /** 物理删除指定表格的全部系统默认覆盖。 */
    int deleteDefaultOverrides(@Param("tableName") String tableName);

    /** 替换列配置时仅清理业务列，保留旧请求没有提交的默认滚动值。 */
    int deleteDefaultColumnOverrides(@Param("tableName") String tableName);

    /** 查询当前用户指定表格的个人覆盖。 */
    List<SysTableColumnOverride> selectUserOverrides(@Param("userId") Long userId,
            @Param("tableName") String tableName);

    /** 查询当前用户全部个人覆盖，供已调整菜单摘要使用。 */
    List<SysTableColumnOverride> selectAllUserOverrides(@Param("userId") Long userId);

    /** 批量新增或更新当前用户列宽，SQL 只更新列宽和审计字段。 */
    int upsertUserWidths(@Param("overrides") List<SysTableColumnOverride> overrides);

    /** 只更新当前账号、当前表格保留记录的滚动模式，不影响真实列。 */
    int upsertUserScrollMode(SysTableColumnOverride override);

    /** 清空当前用户指定表格的显隐、顺序和固定位置，保留列宽。 */
    int clearUserSettings(@Param("userId") Long userId, @Param("tableName") String tableName,
            @Param("updateBy") String updateBy);

    /** 批量新增或更新当前用户设置，SQL 不修改列宽。 */
    int upsertUserSettings(@Param("overrides") List<SysTableColumnOverride> overrides);

    /** 删除当前作用域内所有覆盖字段均为空的占位记录。 */
    int deleteEmptyUserOverrides(@Param("userId") Long userId,
            @Param("tableName") String tableName);

    /** 物理删除当前用户指定表格的全部个人覆盖。 */
    int deleteUserOverrides(@Param("userId") Long userId, @Param("tableName") String tableName);
}
