package com.liangyu.system.service;

import com.liangyu.system.domain.dto.SysPageStylePreferenceSaveRequest;
import com.liangyu.system.domain.vo.SysPageStylePreferenceVo;

/**
 * 用户页面样式设置应用服务接口。
 *
 * 功能职责：负责按用户ID读取生效的页面样式配置（含系统默认回退與推荐预设列表）、保存自定义配置以及恢复系统默认。
 * 输入：当前登录用户ID、操作人账号及保存请求参数。
 * 输出：完整的页面样式设置视图对象 SysPageStylePreferenceVo。
 * 约束条件：不修改全局共享配置，所有写操作仅针对当前登录用户记录。
 */
public interface ISysPageStylePreferenceService
{
    /**
     * 查询指定用户的页面样式偏好，未配置时返回系统默认配置与预设列表。
     *
     * @param userId 用户ID
     * @return 页面样式配置视图对象
     */
    SysPageStylePreferenceVo selectUserPreference(Long userId);

    /**
     * 保存指定用户的页面样式偏好并返回最新配置。
     *
     * @param userId 用户ID
     * @param request 页面样式保存请求参数
     * @param operator 操作人账号
     * @return 保存后的页面样式配置视图对象
     */
    SysPageStylePreferenceVo saveUserPreference(Long userId, SysPageStylePreferenceSaveRequest request, String operator);

    /**
     * 恢复指定用户的页面样式为系统默认配置。
     *
     * @param userId 用户ID
     * @return 恢复默认后的页面样式配置视图对象
     */
    SysPageStylePreferenceVo resetUserPreference(Long userId);
}
