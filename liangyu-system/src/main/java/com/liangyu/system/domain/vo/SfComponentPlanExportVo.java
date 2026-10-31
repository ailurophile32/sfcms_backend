package com.liangyu.system.domain.vo;

import java.util.Date;
import com.liangyu.common.annotation.Excel;
import com.liangyu.common.annotation.Excel.ColumnType;
import lombok.Data;

/**
 * 部套件计划导出行。
 *
 * 功能职责：将月度计划与其工序明细合并为单个 Excel 工作表行。
 * 输入：计划年月、计划 ID 和工序明细字段。
 * 输出：ExcelUtil 可直接写出的导出数据。
 * 约束：多计划导出必须保留计划年月与计划 ID，避免同结构明细失去归属。
 *
 * @author codex
 */
@Data
public class SfComponentPlanExportVo
{
    @Excel(name = "部套件计划ID", cellType = ColumnType.NUMERIC)
    private Long planId;

    @Excel(name = "计划年月")
    private String planMonth;

    @Excel(name = "项目工号", importAliases = {"工号"})
    private String jobNo;

    @Excel(name = "产品类型")
    private String productType;

    @Excel(name = "参考图号")
    private String refDrawingNo;

    @Excel(name = "部件名称", importAliases = {"部件"})
    private String componentName;

    @Excel(name = "工序名称", importAliases = {"工序"})
    private String processName;

    @Excel(name = "开工日期", dateFormat = "yyyy-MM-dd")
    private Date startDate;

    @Excel(name = "完工日期", dateFormat = "yyyy-MM-dd")
    private Date finishDate;

    @Excel(name = "工区")
    private String workArea;
}
