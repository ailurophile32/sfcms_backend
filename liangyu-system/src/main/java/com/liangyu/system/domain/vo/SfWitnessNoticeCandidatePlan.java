package com.liangyu.system.domain.vo;

import com.fasterxml.jackson.annotation.JsonFormat;
import com.liangyu.common.core.domain.BaseEntity;
import java.util.Date;
import lombok.Data;
import lombok.EqualsAndHashCode;

/**
 * 见证通知统一候选计划。
 *
 * <p>职责：承载当前业务入口的候选及查询条件，归属仅由服务端入口确定；不参与计划或通知持久化。
 */
@Data
@EqualsAndHashCode(callSuper = true)
public class SfWitnessNoticeCandidatePlan extends BaseEntity
{
    private static final long serialVersionUID = 1L;

    private Long planId;
    private String batchId;
    private String jobNo;
    private String projectName;
    private String componentName;
    private String planProcessName;
    private String witnessPointName;
    /** 核电明细序号，只读展示。 */
    private String serialNo;
    @JsonFormat(pattern = "yyyy-MM-dd", timezone = "GMT+8")
    private Date plannedWitnessDate;
    private String ownerName;

    /** 列表普通搜索关键字，仅用于查询。 */
    private String filter;
}
