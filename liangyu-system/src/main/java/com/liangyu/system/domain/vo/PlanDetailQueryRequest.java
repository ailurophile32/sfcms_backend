package com.liangyu.system.domain.vo;

import java.util.List;
import lombok.Data;
import lombok.EqualsAndHashCode;

/** 两类计划内层明细的只读查询；分页、值筛选和候选搜索不写入业务实体。 */
@Data
@EqualsAndHashCode(callSuper = false)
public class PlanDetailQueryRequest extends StrictJsonRequest
{
    private static final long serialVersionUID = 1L;
    private Long planId;
    private Integer pageNum = 1;
    private Integer pageSize = 20;
    private String jobNo;
    private String productType;
    private String productionLine;
    private String refDrawingNo;
    private String componentName;
    private String processName;
    private Integer witnessPlanStatus;
    private String workArea;
    private String filter;
    private String orderByColumn;
    private String isAsc;
    private List<ColumnValueFilter> columnFilters;
    private String columnKey;
    private String keyword;
}
