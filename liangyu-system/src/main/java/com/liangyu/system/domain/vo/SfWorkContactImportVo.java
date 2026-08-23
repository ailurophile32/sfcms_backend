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
    @Excel(name = "联系单范围", comment = "必填，当前仅支持填写厂内。")
    private String contactScope;

    @Excel(name = "项目工号", comment = "必填，填写有效厂内见证计划中的项目工号。")
    private String jobNo;

    @Excel(name = "项目名称", comment = "同一项目工号存在多个项目名称时必填，必须精确匹配有效厂内见证计划候选。")
    private String projectName;

    @Excel(name = "问题分类", comment = "必填，仅可填写：质量、技术、管理、其他。")
    private String problemCategory;

    @Excel(name = "是否涉及厂内NCR", comment = "可填写：是、否；空白按否处理。")
    private String involvesFactoryNcr;

    @Excel(name = "厂内NCR编号", comment = "涉及厂内NCR时必填，长度不能超过100个字符。")
    private String factoryNcrNo;

    @Excel(name = "主题", comment = "可填；空白时按项目工号生成默认主题，长度不能超过255个字符。")
    private String subject;

    @Excel(name = "涉及事业部", comment = "填写系统启用事业部名称，多个用中文顿号分隔；不存在或重名会导入失败。")
    private String involvedDepartments;

    @Excel(name = "监造意见", comment = "必填，长度不能超过4000个字符。")
    private String supervisionOpinion;
}
