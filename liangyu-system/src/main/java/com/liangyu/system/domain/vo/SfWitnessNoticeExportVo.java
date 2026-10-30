package com.liangyu.system.domain.vo;

import com.liangyu.common.annotation.Excel;
import java.util.Date;
import lombok.Data;

@Data
public class SfWitnessNoticeExportVo
{
    @Excel(name = "通知单编号")
    private String noticeNo;

    @Excel(name = "大分类")
    private String categoryTypeLabel;

    @Excel(name = "产品类型")
    private String productTypeLabel;

    @Excel(name = "部件名称", importAliases = {"见证部件"})
    private String componentName;

    @Excel(name = "供方名称")
    private String supplierName;

    @Excel(name = "客户见证")
    private String customerWitnessLabel;

    @Excel(name = "是否核电")
    private String isNuclearLabel;

    @Excel(name = "见证日期", dateFormat = "yyyy-MM-dd")
    private Date witnessDate;

    @Excel(name = "进度")
    private Integer progress;

    @Excel(name = "当前阶段")
    private String stageLabel;

    @Excel(name = "状态")
    private String statusLabel;
}
