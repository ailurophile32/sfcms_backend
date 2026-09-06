package com.liangyu.system.domain.dto;

import java.util.List;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.Data;

/**
 * 管理员表格系统默认保存请求。
 *
 * 功能职责：一次性提交指定表格相对代码静态列的完整稀疏默认差异。
 * 输入：最多 200 个稳定列标识及显示名称、宽度、显隐、固定位置、顺序、用户可定制性覆盖。
 * 输出：由应用服务事务性替换指定表格的系统默认层。
 * 约束：空列表恢复列代码默认；滚动模式缺省时保留原值，不包含用户 ID。
 */
@Data
public class SysTableColumnDefaultRequest
{
    /** 菜单默认滚动：0表格内、1页面；缺省保留，整体重置时清除。 */
    private Integer scrollMode;

    @Valid
    @NotNull(message = "列默认设置不能为空")
    @Size(max = 200, message = "单次最多保存200列")
    private List<SysTableColumnDefaultItem> columns;
}
