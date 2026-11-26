package com.liangyu.system.domain;

import java.util.Date;
import com.fasterxml.jackson.annotation.JsonFormat;
import com.liangyu.common.annotation.Excel;
import com.liangyu.common.annotation.Excel.ColumnType;
import com.liangyu.common.config.serializer.FlexibleDateDeserializer;
import com.liangyu.common.core.domain.BaseEntity;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.Data;
import tools.jackson.databind.annotation.JsonDeserialize;

/**
 * 部套件计划工序明细对象 sf_component_plan_detail。
 *
 * 功能职责：承载月度部套件计划下的工号、产品类型、参考图号、部件、工序、开完工日期和工区。
 * 输入：Excel 导入行、明细编辑表单和明细查询条件。
 * 输出：月计划明细列表、详情和导出 Excel 行数据。
 * 约束：同一计划下工号、部件和工序共同构成明细唯一识别口径。
 *
 * @author codex
 */
@Data
public class SfComponentPlanDetail extends BaseEntity
{
    private static final long serialVersionUID = 1L;

    /** 部套件计划明细ID */
    @Excel(name = "部套件计划明细ID", cellType = ColumnType.NUMERIC)
    private Long detailId;

    /** 部套件计划ID */
    private Long planId;

    /** 工号 */
    @Excel(name = "项目工号", importAliases = {"工号"})
    @NotBlank(message = "项目工号不能为空")
    @Size(max = 100, message = "项目工号长度不能超过100个字符")
    private String jobNo;

    /** 产品类型 */
    @Excel(name = "产品类型")
    @NotBlank(message = "产品类型不能为空")
    @Size(max = 100, message = "产品类型长度不能超过100个字符")
    private String productType;

    /** 参考图号，选填；未填写时由服务层归一化为空字符串 */
    @Excel(name = "参考图号")
    @Size(max = 1000, message = "参考图号长度不能超过1000个字符")
    private String refDrawingNo;

    /** 部件 */
    @Excel(name = "部件名称", importAliases = {"部件"})
    @NotBlank(message = "部件不能为空")
    @Size(max = 100, message = "部件名称长度不能超过100个字符")
    private String componentName;

    /** 工序 */
    @Excel(name = "工序名称", importAliases = {"工序"})
    @NotBlank(message = "工序不能为空")
    @Size(max = 100, message = "工序名称长度不能超过100个字符")
    private String processName;

    /** 工序业务字典值，按 plan_process 字典匹配后保存 */
    private String processValue;

    /** 开工日期 */
    @Excel(name = "开工日期", dateFormat = "yyyy-MM-dd")
    @NotNull(message = "开工日期不能为空")
    @JsonFormat(pattern = "yyyy-MM-dd", timezone = "GMT+8")
    @JsonDeserialize(using = FlexibleDateDeserializer.class)
    private Date startDate;

    /** 完工日期 */
    @Excel(name = "完工日期", dateFormat = "yyyy-MM-dd")
    @NotNull(message = "完工日期不能为空")
    @JsonFormat(pattern = "yyyy-MM-dd", timezone = "GMT+8")
    @JsonDeserialize(using = FlexibleDateDeserializer.class)
    private Date finishDate;

    /** 工区 */
    @Excel(name = "工区")
    @NotBlank(message = "工区不能为空")
    @Size(max = 100, message = "工区长度不能超过100个字符")
    private String workArea;

    /** 删除标记：0未删除，删除后写入本行明细ID */
    private String delFlag;

    /** 明细通用搜索 */
    private String filter;
}
