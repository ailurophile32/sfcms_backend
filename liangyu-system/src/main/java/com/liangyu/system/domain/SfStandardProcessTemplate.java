package com.liangyu.system.domain;

import lombok.Data;
import com.liangyu.common.annotation.BusinessText;
import com.liangyu.common.core.domain.BaseEntity;
import com.liangyu.common.enums.BusinessTextMode;

/** 标准工序模板。业务文本只去首尾空白，保留原符号；审计用户保存稳定 ID。 */
@Data
public class SfStandardProcessTemplate extends BaseEntity
{
    private Long templateId;
    @BusinessText(BusinessTextMode.RAW)
    private String productType;
    @BusinessText(BusinessTextMode.RAW)
    private String componentName;
    @BusinessText(BusinessTextMode.RAW)
    private String processName;
    @BusinessText(BusinessTextMode.RAW)
    private String workArea;
    /** 标准周期天数文本，选填；未填为null，保留小数内容，不限制数值精度。 */
    @BusinessText(BusinessTextMode.RAW)
    private String standardCycle;
    private Long createUserId;
    private Long updateUserId;
    private String filter;
}
