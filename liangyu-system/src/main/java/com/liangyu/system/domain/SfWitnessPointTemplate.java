package com.liangyu.system.domain;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import org.apache.commons.lang3.builder.ToStringBuilder;
import org.apache.commons.lang3.builder.ToStringStyle;
import com.liangyu.common.annotation.Excel;
import com.liangyu.common.annotation.Excel.ColumnType;
import com.liangyu.common.core.domain.BaseEntity;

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
public class SfWitnessPointTemplate extends BaseEntity
{
    private static final long serialVersionUID = 1L;

    /** 模板明细ID */
    @Excel(name = "模板明细ID", cellType = ColumnType.NUMERIC)
    private Long templateId;

    /** 产品类型 */
    @Excel(name = "产品类型")
    private String productType;

    /** 是否核电（Y是 N否） */
    @Excel(name = "是否核电", readConverterExp = "Y=是,N=否")
    private String isNuclear;

    /** 工区 */
    @Excel(name = "工区")
    private String workArea;

    /** 部件名称 */
    @Excel(name = "部件名称")
    private String componentName;

    /** 见证点 */
    @Excel(name = "见证点")
    private String witnessPoint;

    /** 作业计划工序 */
    @Excel(name = "作业计划工序")
    private String planProcess;

    /** 匹配修正天数 */
    @Excel(name = "匹配修正", cellType = ColumnType.NUMERIC)
    private Integer matchOffset;

    /** 状态（0正常 1停用） */
    @Excel(name = "状态", readConverterExp = "0=正常,1=停用")
    private String status;

    public Long getTemplateId()
    {
        return templateId;
    }

    public void setTemplateId(Long templateId)
    {
        this.templateId = templateId;
    }

    @NotBlank(message = "产品类型不能为空")
    @Size(max = 100, message = "产品类型长度不能超过100个字符")
    public String getProductType()
    {
        return productType;
    }

    public void setProductType(String productType)
    {
        this.productType = productType;
    }

    @NotBlank(message = "是否核电不能为空")
    public String getIsNuclear()
    {
        return isNuclear;
    }

    public void setIsNuclear(String isNuclear)
    {
        this.isNuclear = isNuclear;
    }

    @NotBlank(message = "工区不能为空")
    @Size(max = 100, message = "工区长度不能超过100个字符")
    public String getWorkArea()
    {
        return workArea;
    }

    public void setWorkArea(String workArea)
    {
        this.workArea = workArea;
    }

    @NotBlank(message = "部件名称不能为空")
    @Size(max = 100, message = "部件名称长度不能超过100个字符")
    public String getComponentName()
    {
        return componentName;
    }

    public void setComponentName(String componentName)
    {
        this.componentName = componentName;
    }

    @NotBlank(message = "见证点不能为空")
    @Size(max = 255, message = "见证点长度不能超过255个字符")
    public String getWitnessPoint()
    {
        return witnessPoint;
    }

    public void setWitnessPoint(String witnessPoint)
    {
        this.witnessPoint = witnessPoint;
    }

    @NotBlank(message = "作业计划工序不能为空")
    @Size(max = 255, message = "作业计划工序长度不能超过255个字符")
    public String getPlanProcess()
    {
        return planProcess;
    }

    public void setPlanProcess(String planProcess)
    {
        this.planProcess = planProcess;
    }

    @NotNull(message = "匹配修正天数不能为空")
    public Integer getMatchOffset()
    {
        return matchOffset;
    }

    public void setMatchOffset(Integer matchOffset)
    {
        this.matchOffset = matchOffset;
    }

    @NotBlank(message = "状态不能为空")
    public String getStatus()
    {
        return status;
    }

    public void setStatus(String status)
    {
        this.status = status;
    }

    @Override
    public String toString()
    {
        return new ToStringBuilder(this, ToStringStyle.MULTI_LINE_STYLE)
            .append("templateId", getTemplateId())
            .append("productType", getProductType())
            .append("isNuclear", getIsNuclear())
            .append("workArea", getWorkArea())
            .append("componentName", getComponentName())
            .append("witnessPoint", getWitnessPoint())
            .append("planProcess", getPlanProcess())
            .append("matchOffset", getMatchOffset())
            .append("status", getStatus())
            .append("createBy", getCreateBy())
            .append("createTime", getCreateTime())
            .append("updateBy", getUpdateBy())
            .append("updateTime", getUpdateTime())
            .append("remark", getRemark())
            .toString();
    }
}
