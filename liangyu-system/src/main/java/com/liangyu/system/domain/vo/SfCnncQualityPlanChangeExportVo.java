package com.liangyu.system.domain.vo;

import com.liangyu.common.annotation.Excel;
import java.util.Date;
import lombok.Data;

/** Export row for CNNC quality plan change list. */
@Data
public class SfCnncQualityPlanChangeExportVo
{
    @Excel(name = "变更单编号")
    private String changeNo;

    @Excel(name = "质量计划名称")
    private String qualityPlanName;

    @Excel(name = "质量计划编号")
    private String qualityPlanNo;

    @Excel(name = "版本")
    private String version;

    @Excel(name = "状态")
    private String status;

    @Excel(name = "更新时间", dateFormat = "yyyy-MM-dd HH:mm:ss")
    private Date updateTime;
}
