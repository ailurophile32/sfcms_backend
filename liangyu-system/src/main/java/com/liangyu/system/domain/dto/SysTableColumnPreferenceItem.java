package com.liangyu.system.domain.dto;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.Data;

/**
 * 用户表格列偏好保存项。
 *
 * 功能职责：承载 WIDTH 或 SETTINGS 模式下单个稳定业务列的稀疏覆盖。
 * 输入：列标识，以及由保存模式决定是否使用的宽度、显隐、顺序和固定位置。
 * 输出：供应用服务按模式校验并转换为用户覆盖记录。
 * 约束：SETTINGS 不写入列宽，WIDTH 不写入其他设置字段。
 */
@Data
public class SysTableColumnPreferenceItem
{
    @NotBlank(message = "列标识不能为空")
    @Size(max = 128, message = "列标识长度不能超过128个字符")
    private String columnKey;

    @Min(value = 80, message = "列宽不能小于80")
    @Max(value = 2000, message = "列宽不能大于2000")
    private Integer columnWidth;

    /** 列显隐覆盖：1 显示、0 隐藏、NULL 不覆盖。 */
    private String columnVisible;

    /** 列固定位置：left、none、right、NULL 不覆盖。 */
    private String columnPosition;

    @Min(value = 0, message = "列顺序必须为非负整数")
    private Integer columnOrder;
}
