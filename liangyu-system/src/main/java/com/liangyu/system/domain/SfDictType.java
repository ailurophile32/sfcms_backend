package com.liangyu.system.domain;

import java.util.List;
import com.liangyu.common.annotation.Excel;
import com.liangyu.common.annotation.Excel.ColumnType;
import com.liangyu.common.core.domain.BaseEntity;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import lombok.Data;

/**
 * 业务字典类型对象 sf_dict_type。
 */
@Data
public class SfDictType extends BaseEntity
{
    private static final long serialVersionUID = 1L;

    /** 字典主键 */
    @Excel(name = "字典主键", cellType = ColumnType.NUMERIC)
    private Long dictId;

    /** 引用页面菜单ID */
    @Excel(name = "引用页面菜单ID", cellType = ColumnType.NUMERIC)
    @NotNull(message = "引用页面不能为空")
    private Long menuId;

    /** 引用页面菜单名称 */
    @Excel(name = "引用页面")
    private String menuName;

    /** 引用页面字段 */
    private List<SfDictRef> refs;

    /** 引用页面字段显示 */
    private String refPages;

    /** 字典名称 */
    @Excel(name = "字典名称")
    @NotBlank(message = "字典名称不能为空")
    @Size(max = 100, message = "字典名称长度不能超过100个字符")
    private String dictName;

    /** 字典类型 */
    @Excel(name = "字典类型")
    @NotBlank(message = "字典类型不能为空")
    @Size(max = 100, message = "字典类型长度不能超过100个字符")
    @Pattern(regexp = "^[a-z][a-z0-9_]*$", message = "字典类型必须以小写字母开头，且只能包含小写字母、数字、下划线")
    private String dictType;

    /** 状态（0启用 1停用） */
    @Excel(name = "状态", readConverterExp = "0=启用,1=停用")
    private String status;

    /** 删除标记：0未删除，删除后写入本行字典主键 */
    private String delFlag;

    /** 字典项数量 */
    private Integer dataCount;

    /** 启用字典项数量 */
    private Integer enabledDataCount;

    /** 列表通用搜索 */
    private String filter;

    /** 批量操作ID */
    private Long[] dictIds;
}
