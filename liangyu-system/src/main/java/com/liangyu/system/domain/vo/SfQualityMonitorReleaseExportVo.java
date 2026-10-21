package com.liangyu.system.domain.vo;

import com.liangyu.common.annotation.Excel;
import java.util.Date;
import lombok.Data;

/** 质量监装放行列表导出行。 */
@Data
public class SfQualityMonitorReleaseExportVo
{
    @Excel(name = "单据编号")
    private String releaseNo;

    @Excel(name = "项目名称")
    private String projectName;

    @Excel(name = "合同号")
    private String contractNo;

    @Excel(name = "采购包号")
    private String purchasePackageNo;

    @Excel(name = "箱号")
    private String boxNo;

    @Excel(name = "供应商")
    private String supplier;

    @Excel(name = "制造商")
    private String manufacturer;

    @Excel(name = "发起人")
    private String initiator;

    @Excel(name = "放行结论")
    private String releaseConclusion;

    @Excel(name = "监装放行")
    private String enableMonitor;

    @Excel(name = "流程状态")
    private String currentNodeName;

    @Excel(name = "状态")
    private String status;

    @Excel(name = "更新时间", dateFormat = "yyyy-MM-dd HH:mm:ss")
    private Date updateTime;
}
