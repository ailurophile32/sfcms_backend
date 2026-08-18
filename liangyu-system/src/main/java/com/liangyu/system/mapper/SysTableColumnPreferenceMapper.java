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
    /** 查询指定表格的系统默认覆盖。 */
    List<SysTableColumnOverride> selectDefaultOverrides(@Param("tableName") String tableName);

    /** 查询当前用户指定表格的个人覆盖。 */
    List<SysTableColumnOverride> selectUserOverrides(@Param("userId") Long userId,
            @Param("tableName") String tableName);

    /** 批量新增或更新当前用户列宽，SQL 只更新列宽和审计字段。 */
    int upsertUserWidths(@Param("overrides") List<SysTableColumnOverride> overrides);

    /** 物理删除当前用户指定表格的全部个人覆盖。 */
    int deleteUserOverrides(@Param("userId") Long userId, @Param("tableName") String tableName);
}
