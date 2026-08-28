package com.liangyu.system.domain.vo;

import lombok.Data;
import lombok.EqualsAndHashCode;

/**
 * 当前视图导出列。
 *
 * 功能职责：承载前端最终可见列的稳定标识和近似像素宽度。
 * 输入：columnKey、width。
 * 输出：后端字段白名单校验和 Excel 列宽设置依据。
 * 约束：不接收表头、数据库字段、实体属性路径或格式化器。
 */
@Data
@EqualsAndHashCode(callSuper = false)
public class ExportViewColumn extends StrictJsonRequest
{
    private static final long serialVersionUID = 1L;

    private String columnKey;

    private Integer width;
}
