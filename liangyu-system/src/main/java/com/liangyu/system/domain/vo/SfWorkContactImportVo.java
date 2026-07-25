package com.liangyu.system.domain.vo;

import com.liangyu.common.annotation.Excel;
import lombok.Data;

/**
 * 工作联系单草稿导入模板行。
 *
 * 功能职责：定义用户可填写的 Excel 列，不承载联系单编号、附件或审计字段。
 * 输入：厂内联系单范围、工号、可选消歧项目名称、问题信息和可选事业部。
 * 输出：标准导入模板表头。
 * 约束：项目名称只用于同工号多候选时消歧，持久化值由有效厂内见证计划带出。
 */
@Data
public class SfWorkContactImportVo
{
    @Excel(name = "联系单范围")
    private String contactScope;

    @Excel(name = "项目工号")
    private String jobNo;

    @Excel(name = "项目名称")
    private String projectName;

    @Excel(name = "问题分类")
    private String problemCategory;

    @Excel(name = "是否涉及厂内NCR")
    private String involvesFactoryNcr;

    @Excel(name = "厂内NCR编号")
    private String factoryNcrNo;

    @Excel(name = "主题")
    private String subject;

    @Excel(name = "涉及事业部")
    private String involvedDepartments;

    @Excel(name = "监造意见")
    private String supervisionOpinion;
}
