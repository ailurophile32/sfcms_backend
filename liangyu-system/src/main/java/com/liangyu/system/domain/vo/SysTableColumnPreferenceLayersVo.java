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
    /** 表格级有效滚动模式：0表格内、1整页；保留记录不进入任何列集合。 */
    private Integer scrollMode;

    /** 系统默认滚动；未配置时为 null，由有效值回退表格内滚动。 */
    private Integer systemScrollMode;

    /** 个人明确滚动；null 表示继续继承系统默认。 */
    private Integer userScrollMode;

    /** 管理员系统默认原始稀疏覆盖。 */
    private List<SysTableColumnPreferenceVo> systemDefaults;

    /** 当前登录用户原始稀疏覆盖。 */
    private List<SysTableColumnPreferenceVo> userPreferences;

    /** 系统默认与当前用户偏好逐字段合并后的有效覆盖。 */
    private List<SysTableColumnPreferenceVo> effectivePreferences;
}
