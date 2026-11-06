package com.liangyu.system.domain;

import com.liangyu.common.annotation.Excel;
import com.liangyu.common.annotation.Excel.ColumnType;
import com.liangyu.common.core.domain.BaseEntity;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.Data;

/**
 * 部套件月度计划对象 sf_component_plan。
 *
 * 功能职责：承载部套件计划年月、来源文件、明细统计和备注等月度台账字段。
 * 输入：页面查询条件、导入自动建账信息和计划备注编辑表单。
 * 输出：部套件计划列表、详情和导出辅助数据。
 * 约束：计划年月按 yyyy-MM 存储，每个月仅允许一条计划。
 *
 * @author codex
 */
@Data
public class SfComponentPlan extends BaseEntity
{
    private static final long serialVersionUID = 1L;

    /** 成功确认导入来源：0其他来源，1导入计划。 */
    private Integer importedFlag;

    /** 部套件计划ID */
    @Excel(name = "部套件计划ID", cellType = ColumnType.NUMERIC)
    private Long planId;

    /** 计划年月，格式yyyy-MM */
    @Excel(name = "计划年月")
    @NotBlank(message = "计划年月不能为空")
    @Size(max = 7, message = "计划年月长度不能超过7个字符")
    private String planMonth;

    /** 来源文件名称 */
    @Excel(name = "来源文件名称")
    @Size(max = 255, message = "来源文件名称长度不能超过255个字符")
    private String sourceFileName;

    /** 明细条数 */
    @Excel(name = "明细条数", cellType = ColumnType.NUMERIC)
    private Integer detailCount;

    /** 工号数量 */
    @Excel(name = "工号数量", cellType = ColumnType.NUMERIC)
    private Integer jobNoCount;

    /** 删除标记：0未删除，删除后写入本行计划ID */
    private String delFlag;

    /** 列表通用搜索 */
    private String filter;
}
