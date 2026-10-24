package com.liangyu.system.domain.dto;

import com.liangyu.system.domain.SfComponentPlanDetail;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.sql.Date;
import java.time.LocalDate;

/**
 * 部套件计划工序明细更新请求。
 *
 * <p>日期按前端提交的 yyyy-MM-dd 进行解析，并在进入现有服务层前转换为 Date。</p>
 */
public class SfComponentPlanDetailUpdateRequest
{
    @NotNull(message = "明细ID不能为空")
    private Long detailId;

    @NotBlank(message = "工作号不能为空")
    @Size(max = 100, message = "工作号长度不能超过100个字符")
    private String jobNo;

    @NotBlank(message = "产品类型不能为空")
    @Size(max = 100, message = "产品类型长度不能超过100个字符")
    private String productType;

    @NotBlank(message = "部套名称不能为空")
    @Size(max = 100, message = "部套名称长度不能超过100个字符")
    private String componentName;

    @NotBlank(message = "工序名称不能为空")
    @Size(max = 100, message = "工序名称长度不能超过100个字符")
    private String processName;

    @Size(max = 100, message = "参照图号长度不能超过100个字符")
    private String refDrawingNo;

    @NotBlank(message = "作业区不能为空")
    @Size(max = 100, message = "作业区长度不能超过100个字符")
    private String workArea;

    @NotNull(message = "计划开始日期不能为空")
    private LocalDate startDate;

    @NotNull(message = "计划完成日期不能为空")
    private LocalDate finishDate;

    @Size(max = 500, message = "备注长度不能超过500个字符")
    private String remark;

    public Long getDetailId()
    {
        return detailId;
    }

    public void setDetailId(Long detailId)
    {
        this.detailId = detailId;
    }

    public String getJobNo()
    {
        return jobNo;
    }

    public void setJobNo(String jobNo)
    {
        this.jobNo = jobNo;
    }

    public String getProductType()
    {
        return productType;
    }

    public void setProductType(String productType)
    {
        this.productType = productType;
    }

    public String getComponentName()
    {
        return componentName;
    }

    public void setComponentName(String componentName)
    {
        this.componentName = componentName;
    }

    public String getProcessName()
    {
        return processName;
    }

    public void setProcessName(String processName)
    {
        this.processName = processName;
    }

    public String getRefDrawingNo()
    {
        return refDrawingNo;
    }

    public void setRefDrawingNo(String refDrawingNo)
    {
        this.refDrawingNo = refDrawingNo;
    }

    public String getWorkArea()
    {
        return workArea;
    }

    public void setWorkArea(String workArea)
    {
        this.workArea = workArea;
    }

    public LocalDate getStartDate()
    {
        return startDate;
    }

    public void setStartDate(LocalDate startDate)
    {
        this.startDate = startDate;
    }

    public LocalDate getFinishDate()
    {
        return finishDate;
    }

    public void setFinishDate(LocalDate finishDate)
    {
        this.finishDate = finishDate;
    }

    public String getRemark()
    {
        return remark;
    }

    public void setRemark(String remark)
    {
        this.remark = remark;
    }

    /**
     * 转换为现有服务层使用的工序明细对象。
     *
     * @return 仅包含允许更新字段的工序明细
     */
    public SfComponentPlanDetail toDomain()
    {
        SfComponentPlanDetail detail = new SfComponentPlanDetail();
        detail.setDetailId(detailId);
        detail.setJobNo(jobNo);
        detail.setProductType(productType);
        detail.setComponentName(componentName);
        detail.setProcessName(processName);
        detail.setRefDrawingNo(refDrawingNo);
        detail.setWorkArea(workArea);
        detail.setStartDate(Date.valueOf(startDate));
        detail.setFinishDate(Date.valueOf(finishDate));
        detail.setRemark(remark);
        return detail;
    }
}
