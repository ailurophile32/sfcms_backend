package com.liangyu.system.domain.vo;

import com.fasterxml.jackson.annotation.JsonFormat;
import java.util.Date;
import lombok.Data;

/**
 * 可归档厂内见证计划工号候选。
 *
 * 功能职责：按工号聚合厂内见证计划行，供资料包新建弹窗选择来源。
 * 约束：Mapper 只返回未被有效资料包占用的工号，创建时仍会再次校验唯一性。
 */
@Data
public class SfDocumentArchiveCandidatePlan
{
    private Long internalPlanId;
    private String jobNo;
    private String projectName;
    private Integer projectType;
    private String projectTypeLabel;
    private String equipmentType;
    private String componentName;
    @JsonFormat(pattern = "yyyy-MM-dd", timezone = "GMT+8")
    private Date planStartDate;
    @JsonFormat(pattern = "yyyy-MM-dd", timezone = "GMT+8")
    private Date planEndDate;
    private Integer witnessPointCount;
    private Integer expectedFileCount;
    private String planDateRange;
}
