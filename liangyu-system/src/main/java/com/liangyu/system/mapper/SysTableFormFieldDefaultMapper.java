package com.liangyu.system.mapper;

import java.util.List;
import org.apache.ibatis.annotations.Param;
import com.liangyu.system.domain.SysTableFormFieldDefault;

/**
 * 表单字段系统默认数据访问接口。
 *
 * 功能职责：按稳定表格标识读取、事务替换和重置表单字段系统默认覆盖。
 * 输入：稳定表格标识及已完成后端校验的系统默认记录。
 * 输出：系统表单默认记录、已配置表格标识或受影响行数。
 * 约束：调用方必须先通过代码注册中心校验，Mapper不拼接动态表名或字段名。
 */
public interface SysTableFormFieldDefaultMapper
{
    /** 查询存在任意表单系统默认覆盖的表格标识。 */
    List<String> selectConfiguredTableNames();

    /** 查询指定表格的表单系统默认覆盖。 */
    List<SysTableFormFieldDefault> selectFormDefaults(@Param("tableName") String tableName);

    /** 批量新增或更新表单系统默认覆盖。 */
    int upsertFormDefaults(@Param("defaults") List<SysTableFormFieldDefault> defaults);

    /** 物理删除指定表格的全部表单系统默认覆盖。 */
    int deleteFormDefaults(@Param("tableName") String tableName);
}
