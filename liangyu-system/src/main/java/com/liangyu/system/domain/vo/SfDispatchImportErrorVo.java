package com.liangyu.system.domain.vo;

import java.io.Serializable;
import lombok.Data;

/**
 * 生产调度导入结构化错误。
 *
 * 功能职责：仅在接口响应和错误工作簿生成期间保留真实工作表、行、列、表头及原值位置。
 * 输入：解析阶段识别到的具体单元格错误。
 * 输出：导入响应 errors 和错误文件标注模型。
 * 约束：不写入现有导入日志错误表，jobNo/reason 仅用于兼容旧前端。
 */
@Data
public class SfDispatchImportErrorVo implements Serializable
{
    private static final long serialVersionUID = 1L;

    /** 工作表名称。 */
    private String sheetName;

    /** Excel 一基行号。 */
    private Integer rowNumber;

    /** Excel 一基列号。 */
    private Integer columnIndex;

    /** 后端字段编码。 */
    private String columnKey;

    /** 原工作簿中的真实表头。 */
    private String columnName;

    /** 原单元格显示值。 */
    private String originalValue;

    /** 可修正的错误消息。 */
    private String message;

    /** 兼容旧前端的工号。 */
    private String jobNo;

    /** 兼容旧前端的错误原因。 */
    private String reason;
}
