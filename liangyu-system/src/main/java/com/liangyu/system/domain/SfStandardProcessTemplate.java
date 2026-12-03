package com.liangyu.system.domain;

import lombok.Data;
import com.liangyu.common.core.domain.BaseEntity;

/** 标准工序模板。业务分类均为文本，审计用户保存稳定 ID。 */
@Data
public class SfStandardProcessTemplate extends BaseEntity
{
    private Long templateId;
    private String productType;
    private String componentName;
    private String processName;
    private String workArea;
    /** 标准周期天数文本，选填；未填为null，保留小数内容，不限制数值精度。 */
    private String standardCycle;
    private Long createUserId;
    private Long updateUserId;
    private String filter;
}
