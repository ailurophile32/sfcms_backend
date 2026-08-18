package com.liangyu.system.domain.dto;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.Data;

/**
 * 用户列宽保存项。
 *
 * 功能职责：描述一个稳定业务列的个人宽度覆盖。
 * 输入：列标识和拖拽结束后的整数像素宽度。
 * 输出：供应用服务校验并转换为用户稀疏覆盖记录。
 * 约束：不包含显隐、顺序或固定位置，避免 WIDTH 请求覆盖其他设置。
 */
@Data
public class SysTableColumnWidthItem
{
    @NotBlank(message = "列标识不能为空")
    @Size(max = 128, message = "列标识长度不能超过128个字符")
    private String columnKey;

    @NotNull(message = "列宽不能为空")
    @Min(value = 80, message = "列宽不能小于80")
    @Max(value = 2000, message = "列宽不能大于2000")
    private Integer columnWidth;
}
