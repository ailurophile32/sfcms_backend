package com.liangyu.system.domain.dto;

import java.util.ArrayList;
import java.util.List;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;
import lombok.Data;
import com.liangyu.system.domain.SfDictData;
import com.liangyu.system.domain.SfDictType;

/** 字典项分页增量请求：仅更新 items 和显式删除项，未提交的其他页保持不变。 */
@Data
public class SfBusinessDictDataBatchRequest
{
    @NotNull(message = "字典编号不能为空")
    @Positive(message = "字典编号必须为正整数")
    private Long dictId;

    /** 统一编辑时可同时保存基本信息；省略时仍只保存字典项增量。 */
    @Valid
    private SfDictType dict;

    @Valid
    @NotNull(message = "修改项不能为空")
    @Size(max = 100, message = "每次最多保存100个字典项")
    private List<@NotNull SfDictData> items = new ArrayList<>();

    @NotNull(message = "删除项不能为空")
    @Size(max = 100, message = "每次最多删除100个字典项")
    private List<@NotNull @Positive Long> deletedCodes = new ArrayList<>();
}
