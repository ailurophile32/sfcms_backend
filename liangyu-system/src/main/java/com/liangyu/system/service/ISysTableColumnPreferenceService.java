package com.liangyu.system.service;

import java.util.List;
import com.liangyu.system.domain.dto.SysTableColumnPreferenceRequest;
import com.liangyu.system.domain.vo.SysTableColumnPreferenceLayersVo;
import com.liangyu.system.domain.vo.SysTableColumnPreferenceVo;

/**
 * 表格列偏好应用服务。
 *
 * 功能职责：提供当前用户有效列覆盖查询、列宽写入和个人重置边界。
 * 输入：稳定表格标识和服务端登录用户信息。
 * 输出：安全的有效覆盖或受影响行数。
 * 约束：权限、运行时隐藏和代码静态列仍由前端最终约束。
 */
public interface ISysTableColumnPreferenceService
{
    /** 查询系统默认与当前用户个人偏好合并后的有效覆盖。 */
    List<SysTableColumnPreferenceVo> selectEffectivePreference(String tableName, Long userId);

    /** 查询系统默认原始层、当前用户原始层和最终有效覆盖。 */
    SysTableColumnPreferenceLayersVo selectPreferenceLayers(String tableName, Long userId);

    /** 保存当前用户指定表格的个人列偏好覆盖。 */
    void savePreference(String tableName, Long userId, String username,
            SysTableColumnPreferenceRequest request);

    /** 物理删除当前用户指定表格的全部个人覆盖。 */
    int resetPreference(String tableName, Long userId);
}
