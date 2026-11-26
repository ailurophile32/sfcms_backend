package com.liangyu.system.domain;

import java.util.Date;
import com.fasterxml.jackson.annotation.JsonFormat;
import com.liangyu.common.annotation.Excel;
import com.liangyu.common.annotation.Excel.ColumnType;
import com.liangyu.common.annotation.Excel.Type;
import com.liangyu.common.config.serializer.FlexibleDateDeserializer;
import com.liangyu.common.core.domain.BaseEntity;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.Data;
import tools.jackson.databind.annotation.JsonDeserialize;

/**
 * 生产调度计划制造作业明细对象 sf_dispatch_plan_detail。
 *
 * 功能职责：承载工号、产品类型、部件、工序、计划日期、监造标识、见证计划状态和执行工区。
 * 输入：Excel 导入行、复制草稿明细、明细查询条件和明细编辑表单。
 * 输出：制造作业计划明细列表、详情和导出 Excel 行数据。
 * 约束：工序和计划日期均选填；两个日期都有值时完工日期不得早于开始日期，
 *       导入单元格不是日期时原样保存到对应原文字段。
 *
 * @author codex
 */
@Data
public class SfDispatchPlanDetail extends BaseEntity
{
    private static final long serialVersionUID = 1L;

    /** 生产调度计划明细ID */
    @Excel(name = "生产调度计划明细ID", cellType = ColumnType.NUMERIC)
    private Long detailId;

    /** 生产调度计划ID */
    private Long planId;

    /** 工号 */
    @Excel(name = "项目工号", importAliases = {"工号"})
    @NotBlank(message = "项目工号不能为空")
    @Size(max = 100, message = "项目工号长度不能超过100个字符")
    private String jobNo;

    /** 产品类型 */
    @Excel(name = "产品类型")
    @Size(max = 100, message = "产品类型长度不能超过100个字符")
    private String productType;

    /** 部件 */
    @Excel(name = "部件名称", importAliases = {"部件"})
    @Size(max = 100, message = "部件名称长度不能超过100个字符")
    private String productionLine;

    /** 工序 */
    @Excel(name = "工序名称", importAliases = {"工序"})
    @Size(max = 100, message = "工序名称长度不能超过100个字符")
    private String processName;

    /** 工序字典值 */
    private String processValue;

    /** 计划开始日期 */
    @Excel(name = "计划开始日期", dateFormat = "yyyy-MM-dd")
    @JsonFormat(pattern = "yyyy-MM-dd", timezone = "GMT+8")
    @JsonDeserialize(using = FlexibleDateDeserializer.class)
    private Date planStartDate;

    /** 计划完工日期 */
    @Excel(name = "计划完工日期", dateFormat = "yyyy-MM-dd")
    @JsonFormat(pattern = "yyyy-MM-dd", timezone = "GMT+8")
    @JsonDeserialize(using = FlexibleDateDeserializer.class)
    private Date planFinishDate;

    /** 计划开始原文，保存导入单元格中无法识别为日期的文字。 */
    @Excel(name = "计划开始原文")
    @Size(max = 100, message = "计划开始原文长度不能超过100个字符")
    private String planStartText;

    /** 计划完工原文，保存导入单元格中无法识别为日期的文字（如“已完工”）。 */
    @Excel(name = "计划完工原文")
    @Size(max = 100, message = "计划完工原文长度不能超过100个字符")
    private String planFinishText;

    /** 厂内见证计划状态 */
    @Excel(name = "厂内见证计划状态", type = Type.EXPORT)
    private Integer witnessPlanStatus;

    /** 执行工区 */
    @Excel(name = "工区", importAliases = {"执行工区"})
    @Size(max = 100, message = "执行工区长度不能超过100个字符")
    private String workArea;

    /** 删除标记：0未删除，删除后写入本行明细ID */
    private String delFlag;

    /** 明细通用搜索 */
    private String filter;
}
