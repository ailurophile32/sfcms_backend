package com.liangyu.system.service;

import java.util.List;
import com.liangyu.system.domain.dto.SysTableColumnDefaultRequest;
import com.liangyu.system.domain.dto.SysTableColumnPreferenceRequest;
import com.liangyu.system.domain.vo.SysTableColumnApplyAllDefaultResultVo;
import com.liangyu.system.domain.vo.SysTableColumnApplyDefaultResultVo;
import com.liangyu.system.domain.vo.SysTableColumnDefaultSummaryVo;
import com.liangyu.system.domain.vo.SysTableColumnDefaultVo;
import com.liangyu.system.domain.vo.SysTableColumnPreferenceLayersVo;
import com.liangyu.system.domain.vo.SysTableColumnPreferenceVo;
import com.liangyu.system.domain.vo.SysTableColumnUserSummaryVo;

/**
 * 表格列偏好应用服务。
 *
 * 功能职责：管理系统默认稀疏覆盖，并提供当前用户有效偏好查询、保存和重置边界。
 * 输入：稳定表格标识、管理员请求或服务端登录用户信息。
 * 输出：安全的默认摘要、有效覆盖或受影响行数。
 * 约束：运行时权限、隐藏约束和代码静态列仍由前端最终处理。
 */
public interface ISysTableColumnPreferenceService
{
    /** 查询全部已配置表格的系统默认摘要。 */
    List<SysTableColumnDefaultSummaryVo> selectDefaultSummaries();

    /** 查询指定已注册表格的系统默认原始稀疏覆盖。 */
    List<SysTableColumnDefaultVo> selectDefaultOverrides(String tableName);
    /** 事务性替换指定表格的系统默认稀疏差异。 */
    void replaceDefaults(String tableName, String username, SysTableColumnDefaultRequest request);

    /** 物理删除指定表格的系统默认覆盖。 */
    int resetDefaults(String tableName);

    /** 查询系统默认与当前用户个人偏好合并后的有效覆盖。 */
    List<SysTableColumnPreferenceVo> selectEffectivePreference(String tableName, Long userId);

    /** 查询系统默认原始层、当前用户原始层和最终有效覆盖。 */
    SysTableColumnPreferenceLayersVo selectPreferenceLayers(String tableName, Long userId);

    /** 查询当前用户存在明确个人覆盖的已注册表格摘要。 */
    List<SysTableColumnUserSummaryVo> selectUserPreferenceSummaries(Long userId);

    /** 将当前用户全部有效列表覆盖原子应用为系统默认。 */
    SysTableColumnApplyAllDefaultResultVo applyAllCurrentUserPreferencesAsDefault(
            Long userId, String username);

    /** 将当前用户指定表格的有效列表覆盖应用为系统默认。 */
    SysTableColumnApplyDefaultResultVo applyCurrentUserPreferenceAsDefault(
            String tableName, Long userId, String username);

    /** 保存当前用户指定表格的个人列偏好覆盖。 */
    void savePreference(String tableName, Long userId, String username,
            SysTableColumnPreferenceRequest request);

    /** 物理删除当前用户指定表格的全部个人覆盖。 */
    int resetPreference(String tableName, Long userId);
}
