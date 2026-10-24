package com.liangyu.system.domain.dto;

import com.liangyu.system.domain.SfComponentPlan;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/**
 * 部套件计划备注更新请求。
 *
 * <p>仅接收备注编辑所需字段，避免列表只读字段的校验规则影响局部更新。</p>
 */
public class SfComponentPlanRemarkUpdateRequest
{
    @NotNull(message = "计划ID不能为空")
    private Long planId;

    @Size(max = 500, message = "备注长度不能超过500个字符")
    private String remark;

    public Long getPlanId()
    {
        return planId;
    }

    public void setPlanId(Long planId)
    {
        this.planId = planId;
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
     * 转换为备注更新所需的领域对象。
     *
     * @param updateBy 更新人
     * @return 仅包含允许更新字段的计划对象
     */
    public SfComponentPlan toDomain(String updateBy)
    {
        SfComponentPlan componentPlan = new SfComponentPlan();
        componentPlan.setPlanId(planId);
        componentPlan.setRemark(remark);
        componentPlan.setUpdateBy(updateBy);
        return componentPlan;
    }
}
