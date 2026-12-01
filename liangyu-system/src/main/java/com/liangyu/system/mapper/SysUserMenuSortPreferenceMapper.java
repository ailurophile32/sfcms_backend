package com.liangyu.system.mapper;

import java.util.List;
import org.apache.ibatis.annotations.Param;
import com.liangyu.system.domain.SysUserMenuSortPreference;

/**
 * 用户个人菜单排序偏好数据访问接口。
 *
 * 功能职责：按用户ID查询、批量写入及物理清理个人菜单同级排序覆写记录。
 */
public interface SysUserMenuSortPreferenceMapper
{
    /**
     * 查询指定用户的全部个人菜单排序记录。
     *
     * @param userId 用户ID
     * @return 排序偏好列表
     */
    List<SysUserMenuSortPreference> selectByUserId(@Param("userId") Long userId);

    /**
     * 物理删除指定用户的全部个人菜单排序记录。
     *
     * @param userId 用户ID
     * @return 删除行数
     */
    int deleteByUserId(@Param("userId") Long userId);

    /**
     * 批量写入用户的个人菜单排序记录。
     *
     * @param preferences 待写入记录列表（非空）
     * @return 写入行数
     */
    int batchInsert(@Param("preferences") List<SysUserMenuSortPreference> preferences);
}
