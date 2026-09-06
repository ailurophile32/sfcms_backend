package com.liangyu.system.domain.dto;

import java.util.List;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.Data;

/**
 * 用户表格列偏好保存请求。
 *
 * 功能职责：区分列宽保存与显隐、顺序、固定位置设置替换。
 * 输入：保存模式和本次需要写入的列覆盖。
 * 输出：由应用服务按模式执行互不破坏的稀疏更新。
 * 约束：WIDTH 至少包含一列；SETTINGS 允许空列表以清除设置但保留列宽。
 */
@Data
public class SysTableColumnPreferenceRequest
{
    @NotBlank(message = "保存模式不能为空")
    private String mode;

    /** SETTINGS 的表格级滚动偏好：0表格内、1整页；缺省保留原值，兼容旧客户端。 */
    private Integer scrollMode;

    @Valid
    @NotNull(message = "列偏好不能为空")
    @Size(max = 200, message = "单次最多保存200列")
    private List<SysTableColumnPreferenceItem> columns;
}
