package com.liangyu.system.domain.vo;

import java.util.List;
import lombok.Data;

/**
 * 当前用户表格列偏好分层响应。
 *
 * 功能职责：同时返回系统默认原始层、当前用户原始层和逐字段合并后的有效层。
 * 输入：同一表格的系统默认覆盖与当前登录用户个人覆盖。
 * 输出：仅包含安全列展示字段的三层列表。
 * 约束：不暴露数据库主键、用户 ID 或审计字段，代码静态默认仍由前端提供。
 */
@Data
public class SysTableColumnPreferenceLayersVo
{
    /** 管理员系统默认原始稀疏覆盖。 */
    private List<SysTableColumnPreferenceVo> systemDefaults;

    /** 当前登录用户原始稀疏覆盖。 */
    private List<SysTableColumnPreferenceVo> userPreferences;

    /** 系统默认与当前用户偏好逐字段合并后的有效覆盖。 */
    private List<SysTableColumnPreferenceVo> effectivePreferences;
}