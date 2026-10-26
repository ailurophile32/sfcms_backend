package com.liangyu.system.domain.vo;

import java.time.LocalDate;
import lombok.Data;

/** 在制机组投影：一行一个工号，计划区间取该工号全部调度明细的最早开始与最晚完工。 */
@Data
public class SfStatisticsUnitRow
{
    private String jobNo;
    /** 监造协议台账项目名称；未匹配台账为空。 */
    private String projectName;
    /** 监造协议台账是否核电（0常规 1核电）；未匹配台账为空。 */
    private Integer productClass;
    private LocalDate planStartDate;
    private LocalDate planFinishDate;
}
