package com.liangyu.system.domain.vo;

import lombok.Data;

/**
 * 当前用户表格列有效覆盖。
 *
 * 功能职责：向前端返回系统默认与当前用户个人偏好逐字段合并后的结果。
 * 输入：应用服务合并后的稀疏覆盖。
 * 输出：不包含用户 ID、数据库主键或审计字段的安全响应。
 * 约束：为空字段继续由前端代码静态列默认值决定。
 */
@Data
public class SysTableColumnPreferenceVo
{
    /** 稳定列标识。 */
    private String columnKey;

    /** 有效列宽像素值。 */
    private Integer columnWidth;

    /** 有效显示覆盖：1 显示，0 隐藏。 */
    private String columnVisible;

    /** 有效固定位置：left、none、right。 */
    private String columnPosition;

    /** 有效列顺序。 */
    private Integer columnOrder;
}
