package com.liangyu.system.domain.dto;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.Data;

/**
 * 管理员表格系统默认保存项。
 *
 * 功能职责：承载单个已注册业务列的系统级稀疏展示覆盖。
 * 输入：稳定列标识、显示名称、宽度、显隐、固定位置、顺序和用户可定制性。
 * 输出：供应用服务校验后写入系统默认层。
 * 约束：空属性表示不覆盖代码默认；不能用于保存用户个人偏好。
 */
@Data
public class SysTableColumnDefaultItem
{
    @NotBlank(message = "列标识不能为空")
    @Size(max = 128, message = "列标识长度不能超过128个字符")
    private String columnKey;

    @Size(max = 128, message = "系统显示名称长度不能超过128个字符")
    private String displayName;

    @Min(value = 56, message = "列宽不能小于56")
    @Max(value = 2000, message = "列宽不能大于2000")
    private Integer columnWidth;

    /** 列显隐覆盖：1显示、0隐藏、NULL不覆盖。 */
    private String columnVisible;

    /** 列固定位置：left、none、right、NULL不覆盖。 */
    private String columnPosition;

    @Min(value = 0, message = "列顺序必须为非负整数")
    private Integer columnOrder;

    /** 是否允许普通用户自定义：1允许、0禁止、NULL不覆盖。 */
    private String userCustomizable;
}
