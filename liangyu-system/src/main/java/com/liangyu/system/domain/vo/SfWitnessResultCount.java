package com.liangyu.system.domain.vo;

import lombok.Data;

/** 有效计划按主体和结果分组的只读计数；空结果与未见证保留为不同分组。 */
@Data
public class SfWitnessResultCount
{
    private String subject;
    private Integer resultCode;
    private long count;
}
