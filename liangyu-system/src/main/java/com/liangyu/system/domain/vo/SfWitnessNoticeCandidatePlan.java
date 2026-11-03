package com.liangyu.system.domain.vo;

import com.liangyu.common.core.domain.BaseEntity;
import java.util.Date;
import lombok.Data;
import lombok.EqualsAndHashCode;

/**
 * 见证通知统一候选计划。
 *
 * <p>职责：以同一响应结构承载厂内与供方候选，并提供候选列表查询条件；不参与计划或通知持久化。
 */
@Data
@EqualsAndHashCode(callSuper = true)
public class SfWitnessNoticeCandidatePlan extends BaseEntity
{
    private static final long serialVersionUID = 1L;

    private Integer sourceType;
    private String sourceTypeLabel;
    private Long planId;
    private String batchId;
    private String jobNo;
    private String projectName;
    private String componentName;
    private String planProcessName;
    private String witnessPointName;
    private Date plannedWitnessDate;
    private String ownerName;

    /** 列表普通搜索关键字，仅用于查询。 */
    private String filter;
}
