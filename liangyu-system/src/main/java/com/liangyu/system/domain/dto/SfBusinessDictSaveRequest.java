package com.liangyu.system.domain.dto;

import java.util.List;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import lombok.Data;
import com.liangyu.system.domain.SfDictData;
import com.liangyu.system.domain.SfDictType;

/**
 * 业务数据字典聚合保存请求。
 *
 * 功能职责：承载一个字典类型、引用页面和最终字典项集合。
 * 输入：完整字典类型与非空 items 集合，空集合表示清空字典项。
 * 输出：供业务字典服务在单个事务内计算并保存最终状态。
 * 约束：items 缺失不能解释为清空，字典项的 dictId 由服务端统一覆盖。
 */
@Data
public class SfBusinessDictSaveRequest
{
    /** 字典类型和引用页面。 */
    @Valid
    @NotNull(message = "字典信息不能为空")
    private SfDictType dict;

    /** 最终有效字典项集合；空集合表示清空。 */
    @Valid
    @NotNull(message = "字典项不能为空")
    private List<SfDictData> items;
}
