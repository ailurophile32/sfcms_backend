package com.liangyu.system.domain;

import lombok.Data;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import com.liangyu.common.annotation.Excel;
import com.liangyu.common.annotation.Excel.ColumnType;
import com.liangyu.common.core.domain.BaseEntity;
import com.liangyu.system.enums.BusinessYesNo;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;

/**
 * 见证点模板明细对象 sf_witness_point_template。
 *
 * 功能职责：承载产品类型、工区、部件、见证点和作业计划工序之间的模板映射。
 * 输入：菜单页面录入、Excel 导入和查询筛选条件。
 * 输出：模板明细列表、详情和导出 Excel 行数据。
 * 约束：产品类型、工区、部件名称和作业计划工序共同构成唯一匹配口径。
 *
 * @author codex
 */
@Data
public class SfWitnessPointTemplate extends BaseEntity
{
    private static final long serialVersionUID = 1L;

    /** 模板明细ID */
    @Excel(name = "模板明细ID", cellType = ColumnType.NUMERIC)
    private Long templateId;

    /** 产品类型 */
    @Excel(name = "产品类型")
    @NotBlank(message = "产品类型不能为空")
    @Size(max = 100, message = "产品类型长度不能超过100个字符")
    private String productType;

    /** 是否核电（0否 1是） */
    @Excel(name = "是否核电", readConverterExp = "0=否,1=是")
    @NotNull(message = "是否核电不能为空")
    @Min(value = 0, message = "是否核电只能为0或1")
    @Max(value = 1, message = "是否核电只能为0或1")
    private Integer isNuclear;

    /** 工区 */
    @Excel(name = "工区")
    @NotBlank(message = "工区不能为空")
    @Size(max = 100, message = "工区长度不能超过100个字符")
    private String workArea;

    /** 部件名称 */
    @Excel(name = "部件名称")
    @NotBlank(message = "部件名称不能为空")
    @Size(max = 100, message = "部件名称长度不能超过100个字符")
    private String componentName;

    /** 见证点 */
    @Excel(name = "见证点")
    @NotBlank(message = "见证点不能为空")
    @Size(max = 100, message = "见证点长度不能超过100个字符")
    private String witnessPoint;

    /** 作业计划工序 */
    @Excel(name = "作业计划工序")
    @NotBlank(message = "作业计划工序不能为空")
    @Size(max = 100, message = "作业计划工序长度不能超过100个字符")
    private String planProcess;

    /** 匹配修正天数 */
    @Excel(name = "匹配修正", cellType = ColumnType.NUMERIC)
    @NotNull(message = "匹配修正天数不能为空")
    private Integer matchOffset;

    /** 状态（0正常 1停用） */
    @Excel(name = "状态", dictType = "sys_normal_disable")
    @NotBlank(message = "状态不能为空")
    @Pattern(regexp = "0|1", message = "状态只能为0或1")
    private String status;

    /** 创建人用户ID */
    private Long createUserId;

    /** 列表通用搜索关键字，仅用于查询，不持久化。 */
    private String filter;

    /**
     * Accepts legacy Y/N and stores numeric 0/1.
     */
    public void setIsNuclear(Object isNuclear)
    {
        Integer code = BusinessYesNo.parseCode(isNuclear);
        this.isNuclear = code != null || !(isNuclear instanceof Number number) ? code : number.intValue();
    }
}
