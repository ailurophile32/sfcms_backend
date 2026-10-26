package com.liangyu.system.domain;

import com.liangyu.common.core.domain.BaseEntity;
import lombok.Data;
import lombok.EqualsAndHashCode;

/** 月报分单位驻厂监造人员（sf_monthly_report_staff）；人数为空表示未填写，本月新增是期间数不与月末相加。 */
@Data
@EqualsAndHashCode(callSuper = true)
public class SfMonthlyReportStaff extends BaseEntity
{
    private static final long serialVersionUID = 1L;

    private Long staffId;
    private Long reportId;
    private String unitName;
    private Integer residentCount;
    private Integer temporaryCount;
    private Integer addedCount;
    private Integer sortOrder;
    private String delFlag;
}
