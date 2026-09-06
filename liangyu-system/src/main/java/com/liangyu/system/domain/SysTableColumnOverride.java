package com.liangyu.system.domain;

import com.liangyu.common.core.domain.BaseEntity;
import lombok.Data;
import lombok.EqualsAndHashCode;

/**
 * 表格列稀疏覆盖记录。
 *
 * 功能职责：承载系统默认层或用户个人层对代码静态列展示属性的覆盖值。
 * 输入：稳定表格标识、稳定列标识以及本层实际覆盖的字段。
 * 输出：供 Mapper 持久化并由应用服务逐字段合并。
 * 约束：字段为空表示当前层没有覆盖；显示名称和用户可定制性仅允许系统默认层使用，不承载渲染器或权限元数据。
 */
@Data
@EqualsAndHashCode(callSuper = true)
public class SysTableColumnOverride extends BaseEntity
{
    private static final long serialVersionUID = 1L;

    /** 覆盖记录主键。 */
    private Long id;

    /** 用户主键；系统默认层为空。 */
    private Long userId;

    /** 前端注册表中的稳定表格标识。 */
    private String tableName;

    /** 同一表格内稳定且唯一的列标识。 */
    private String columnKey;

    /** 仅表格级保留记录使用：0表格内滚动，1页面整体滚动。 */
    private Integer scrollMode;

    /** 系统显示名称；用户个人层始终为空。 */
    private String displayName;

    /** 列宽像素值。 */
    private Integer columnWidth;

    /** 列显示覆盖：1 显示，0 隐藏。 */
    private String columnVisible;

    /** 列固定位置：left、none、right。 */
    private String columnPosition;

    /** 列顺序覆盖，非负整数。 */
    private Integer columnOrder;

    /** 是否允许普通用户自定义；用户个人层始终为空。 */
    private String userCustomizable;
}
