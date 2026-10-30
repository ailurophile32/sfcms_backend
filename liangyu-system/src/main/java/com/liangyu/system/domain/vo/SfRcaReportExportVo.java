package com.liangyu.system.domain.vo;

import com.liangyu.common.annotation.Excel;
import java.util.Date;
import lombok.Data;

/** RCA 报告列表导入导出行。 */
@Data
public class SfRcaReportExportVo
{
    @Excel(name = "RCA编号", importAliases = {"报告编号"}) private String reportNo;
    @Excel(name = "项目名称", importAliases = {"项目"}) private String projectName;
    @Excel(name = "项目工号", importAliases = {"制造工号", "工号"}) private String jobNo;
    @Excel(name = "部件名称", importAliases = {"部组件名称", "部件", "见证部件名称"}) private String componentName;
    @Excel(name = "产品类型", importAliases = {"设备名称"}) private String productType;
    @Excel(name = "问题归类", importAliases = {"归类"}) private String issueCategory;
    @Excel(name = "问题等级", importAliases = {"等级"}) private String issueLevel;
    @Excel(name = "是否有NCR") private String hasNcr;
    @Excel(name = "NCR编号") private String ncrNo;
    @Excel(name = "编制人") private String compilerUserName;
    @Excel(name = "编制日期", dateFormat = "yyyy-MM-dd") private Date compileDate;
    @Excel(name = "问题描述") private String problemDescription;
    @Excel(name = "状态", type = Excel.Type.EXPORT) private String status;
    @Excel(name = "当前阶段", type = Excel.Type.EXPORT) private String stage;
    @Excel(name = "流程进度", suffix = "%", type = Excel.Type.EXPORT) private Integer progress;
}
