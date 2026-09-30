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
    private Long noticeId;
    private String noticeNo;
    private String executionJson;
}
