package com.liangyu.system.domain.dto;

import java.util.List;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import lombok.Data;
import com.liangyu.common.core.domain.entity.SysDictData;
import com.liangyu.common.core.domain.entity.SysDictType;

/** 系统字典原子保存：items 必须显式提交，空数组表示清空，缺失不能解释为删除。 */
@Data
public class SysDictSaveRequest
{
    @Valid
    @NotNull(message = "字典信息不能为空")
    private SysDictType dict;

    @Valid
    @NotNull(message = "字典项不能为空")
    private List<@NotNull SysDictData> items;
}
