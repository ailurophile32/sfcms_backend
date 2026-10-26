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
    /** 联系单按工号关联监造协议台账的是否核电（0常规 1核电），未匹配台账为空；RCA不填。 */
    private Integer productClass;
    private long total;
}
