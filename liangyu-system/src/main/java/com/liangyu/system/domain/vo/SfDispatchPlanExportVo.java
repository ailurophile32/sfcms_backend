package com.liangyu.system.domain.vo;

import java.util.Date;
import com.liangyu.common.annotation.Excel;
import com.liangyu.common.annotation.Excel.ColumnType;
import lombok.Data;

/**
 * 生产调度计划明细导出行。
 *
 * 功能职责：将计划主表标识和制造作业明细合并为单个“生产调度计划明细”工作表行。
 * 输入：符合权限及选择范围的计划与未删除明细联表结果。
 * 输出：单文件单 Sheet Excel 数据。
 * 约束：保留 planId 以便多计划数据追溯，不改变数据库实体和表结构。
 */
@Data
public class SfDispatchPlanExportVo
{
    @Excel(name = "生产调度计划ID", cellType = ColumnType.NUMERIC)
    private Long planId;

    @Excel(name = "调度周期")
    private String planCycle;

    @Excel(name = "纪要标题")
    private String meetingTitle;

    @Excel(name = "会议日期", dateFormat = "yyyy-MM-dd")
    private Date meetingDate;

    @Excel(name = "来源文件名称")
    private String sourceFileName;

    @Excel(name = "生产调度计划明细ID", cellType = ColumnType.NUMERIC)
    private Long detailId;

    @Excel(name = "项目工号", importAliases = {"工号"})
    private String jobNo;

    @Excel(name = "产品类型")
    private String productType;

    @Excel(name = "部件名称", importAliases = {"部件"})
    private String productionLine;

    @Excel(name = "工序名称", importAliases = {"工序"})
    private String processName;

    @Excel(name = "计划开始日期", dateFormat = "yyyy-MM-dd")
    private Date planStartDate;

    @Excel(name = "计划完工日期", dateFormat = "yyyy-MM-dd")
    private Date planFinishDate;

    @Excel(name = "计划开始原文")
    private String planStartText;

    @Excel(name = "计划完工原文")
    private String planFinishText;

    @Excel(name = "厂内见证计划状态")
    private String witnessPlanStatus;

    @Excel(name = "工区", importAliases = {"执行工区"})
    private String workArea;
}
