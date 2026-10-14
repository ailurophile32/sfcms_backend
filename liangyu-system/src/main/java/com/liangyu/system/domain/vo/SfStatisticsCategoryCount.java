package com.liangyu.system.domain.vo;

import lombok.Data;

/** 统计看板分组计数：分类编码 + 月份（+ 主体），联系单与RCA共用，只承载聚合数字不含业务明细。 */
@Data
public class SfStatisticsCategoryCount
{
    /** 联系单主体（0供方 1厂内）；RCA不拆主体时为空。 */
    private Integer scope;
    private Integer category;
    private Integer month;
    private long total;
}
