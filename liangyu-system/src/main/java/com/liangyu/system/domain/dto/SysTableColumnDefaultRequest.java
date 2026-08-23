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
 * 约束：空列表表示恢复代码默认，不包含用户 ID 或用户偏好保存模式。
 */
@Data
public class SysTableColumnDefaultRequest
{
    @Valid
    @NotNull(message = "列默认设置不能为空")
    @Size(max = 200, message = "单次最多保存200列")
    private List<SysTableColumnDefaultItem> columns;
}
