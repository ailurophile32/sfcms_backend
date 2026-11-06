package com.liangyu.system.mapper;

import com.liangyu.system.domain.SysUserPageStylePreference;
import org.apache.ibatis.annotations.Param;

/**
 * 用户页面样式偏好数据访问接口。
 *
 * 功能职责：提供按用户ID查询、幂等保存（UPSERT）和恢复默认（删除个人记录）的数据库操作。
 * 输入：用户ID或页面样式偏好实体。
 * 输出：持久化记录或受影响行数。
 * 约束条件：仅操作 public.sys_user_page_style_preference 单表，通过 user_id 唯一约束保证幂等。
 */
public interface SysUserPageStylePreferenceMapper
{
    /**
     * 按用户ID查询已保存的页面样式偏好。
     *
     * @param userId 用户ID
     * @return 页面样式偏好实体，未配置时返回 null
     */
    SysUserPageStylePreference selectByUserId(@Param("userId") Long userId);

    /**
     * 新增或更新当前用户的页面样式偏好（按 user_id 冲突更新）。
     *
     * @param preference 页面样式偏好实体
     * @return 受影响行数
     */
    int upsertPreference(SysUserPageStylePreference preference);

    /**
     * 删除指定用户的页面样式偏好记录，用于恢复系统默认配置。
     *
     * @param userId 用户ID
     * @return 受影响行数
     */
    int deleteByUserId(@Param("userId") Long userId);
}
