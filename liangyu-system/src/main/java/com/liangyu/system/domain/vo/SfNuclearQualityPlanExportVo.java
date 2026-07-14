package com.liangyu.system.domain.vo;

import com.liangyu.common.annotation.Excel;
import java.util.Date;
import lombok.Data;

/** 核电质量计划列表导出行。 */
@Data
public class SfNuclearQualityPlanExportVo
{
    @Excel(name = "模板")
    private String templateType;

    @Excel(name = "项目名称")
    private String projectName;

    @Excel(name = "质量计划编号")
    private String planNo;

    @Excel(name = "制造工序/物料")
    private String subject;

    @Excel(name = "版本/版次")
    private String revision;

    @Excel(name = "状态")
    private String status;

    @Excel(name = "更新时间", dateFormat = "yyyy-MM-dd HH:mm:ss")
    private Date updateTime;
}
