package com.liangyu.system.domain.vo;

import lombok.Data;

/** 统计专用最小来源投影；一行是计划与有效通知的关联，不直接作为计数单位。 */
@Data
public class SfWitnessStatisticsRow
{
    private Long planId;
    private String jobNo;
    private String projectName;
    private String componentName;
    private String witnessPoint;
    private Integer witnessResult;
    private Integer isOverPoint;
    private Long noticeId;
    private String noticeNo;
    private String executionJson;
    /** 关联通知的产品分类编码（0常规 1核电）；无通知时为空。 */
    private Integer productClass;
    /** 产品类型文本：厂内取计划快照，供方取监造协议台账当前值。 */
    private String productType;
    /** 关联通知是否客户见证（0否 1是）；统计分析与月报只计客户参与的现场见证点。 */
    private Integer customerWitness;
    /** 见证类型 W/H/R：厂内取计划字段，供方计划无此字段时为空。 */
    private String pointType;
}
