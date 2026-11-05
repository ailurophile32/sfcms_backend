package com.liangyu.system.domain.vo;

import java.util.List;
import lombok.Data;
import lombok.EqualsAndHashCode;

/** 表头精确值筛选；include 空集合匹配零行，exclude 空集合表示不限制。 */
@Data
@EqualsAndHashCode(callSuper = false)
public class ColumnValueFilter extends StrictJsonRequest
{
    private static final long serialVersionUID = 1L;
    private String columnKey;
    private String mode;
    private List<String> values;
}
