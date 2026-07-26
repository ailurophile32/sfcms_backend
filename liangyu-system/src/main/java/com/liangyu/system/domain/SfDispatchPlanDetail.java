package com.liangyu.system.domain;

import java.util.Date;
import com.liangyu.common.annotation.Excel;
import com.liangyu.common.annotation.Excel.ColumnType;
import com.liangyu.common.annotation.Excel.Type;
import com.liangyu.common.config.serializer.FlexibleDateDeserializer;
import com.liangyu.common.core.domain.BaseEntity;
import com.liangyu.system.enums.BusinessYesNo;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.Data;
import tools.jackson.databind.annotation.JsonDeserialize;

/**
 * 生产调度计划制造作业明细对象 sf_dispatch_plan_detail。
 *
 * 功能职责：承载工号、产品类型、条线、工序、计划日期、监造标识、见证计划状态和执行工区。
 * 输入：Excel 导入行、复制草稿明细、明细查询条件和明细编辑表单。
 * 输出：制造作业计划明细列表、详情和导出 Excel 行数据。
 * 约束：计划开始和完工日期必须是合法日期，且完工日期不得早于开始日期。
 *
 * @author codex
 */
@Data
public class SfDispatchPlanDetail extends BaseEntity
{
    private static final long serialVersionUID = 1L;

    public static final int WITNESS_PLAN_STATUS_UNLINKED = 0;

    public static final int WITNESS_PLAN_STATUS_LINKED = 1;

    public static final String WITNESS_PLAN_STATUS_UNLINKED_LABEL = "-";

    public static final String WITNESS_PLAN_STATUS_LINKED_LABEL = "已创建";

    private static final String WITNESS_PLAN_STATUS_CONVERTER =
        WITNESS_PLAN_STATUS_UNLINKED + "=" + WITNESS_PLAN_STATUS_UNLINKED_LABEL + ","
            + WITNESS_PLAN_STATUS_LINKED + "=" + WITNESS_PLAN_STATUS_LINKED_LABEL;

    /** 生产调度计划明细ID */
    @Excel(name = "生产调度计划明细ID", cellType = ColumnType.NUMERIC)
    private Long detailId;

    /** 生产调度计划ID */
    private Long planId;

    /** 工号 */
    @Excel(name = "工号")
    @NotBlank(message = "工号不能为空")
    @Size(max = 100, message = "工号长度不能超过100个字符")
    private String jobNo;

    /** 产品类型 */
    @Excel(name = "产品类型")
    @Size(max = 100, message = "产品类型长度不能超过100个字符")
    private String productType;

    /** 条线 */
    @Excel(name = "条线")
    @Size(max = 100, message = "条线长度不能超过100个字符")
    private String productionLine;

    /** 工序 */
    @Excel(name = "工序")
    @NotBlank(message = "工序不能为空")
    @Size(max = 100, message = "工序长度不能超过100个字符")
    private String processName;

    /** 工序字典值 */
    private String processValue;

    /** 计划开始日期 */
    @Excel(name = "计划开始日期", dateFormat = "yyyy-MM-dd")
    @JsonDeserialize(using = FlexibleDateDeserializer.class)
    @NotNull(message = "计划开始日期不能为空")
    private Date planStartDate;

    /** 计划完工日期 */
    @Excel(name = "计划完工日期", dateFormat = "yyyy-MM-dd")
    @JsonDeserialize(using = FlexibleDateDeserializer.class)
    @NotNull(message = "计划完工日期不能为空")
    private Date planFinishDate;

    /** 厂内见证计划状态 */
    @Excel(name = "厂内见证计划状态", readConverterExp = WITNESS_PLAN_STATUS_CONVERTER, type = Type.EXPORT)
    private Integer witnessPlanStatus;

    /** 是否监造（0否 1是） */
    @Excel(name = "是否监造", readConverterExp = "0=否,1=是")
    @NotNull(message = "是否监造不能为空")
    @Min(value = 0, message = "是否监造只能为0或1")
    @Max(value = 1, message = "是否监造只能为0或1")
    private Integer isSupervised;

    /** 执行工区 */
    @Excel(name = "执行工区")
    @Size(max = 100, message = "执行工区长度不能超过100个字符")
    private String workArea;

    /** 删除标志（0代表存在 2代表删除） */
    private String delFlag;

    /** 明细通用搜索 */
    private String filter;

    /**
     * Accepts legacy Y/N and stores numeric 0/1.
     */
    public void setIsSupervised(Object isSupervised)
    {
        Integer code = BusinessYesNo.parseCode(isSupervised);
        this.isSupervised = code != null || !(isSupervised instanceof Number number) ? code : number.intValue();
    }
}
