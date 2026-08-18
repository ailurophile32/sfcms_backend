package com.liangyu.system.domain.dto;

import java.util.List;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.Size;
import lombok.Data;

/**
 * 用户表格列偏好保存请求。
 *
 * 功能职责：区分列宽保存与后续完整设置保存模式。
 * 输入：保存模式和本次需要写入的列覆盖。
 * 输出：由应用服务按模式执行不破坏其他字段的稀疏更新。
 * 约束：工单 01 只接受 WIDTH，SETTINGS 留给后续工单扩展。
 */
@Data
public class SysTableColumnPreferenceRequest
{
    @NotBlank(message = "保存模式不能为空")
    private String mode;

    @Valid
    @NotEmpty(message = "列偏好不能为空")
    @Size(max = 200, message = "单次最多保存200列")
    private List<SysTableColumnWidthItem> columns;
}
