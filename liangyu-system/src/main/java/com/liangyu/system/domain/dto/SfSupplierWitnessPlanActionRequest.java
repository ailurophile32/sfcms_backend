package com.liangyu.system.domain.dto;

import java.io.Serializable;
import java.util.List;
import lombok.Data;

/** 供方见证计划单条或批量状态动作请求。 */
@Data
public class SfSupplierWitnessPlanActionRequest implements Serializable
{
    private static final long serialVersionUID = 1L;

    private List<Long> planIds;
    private String opinion;
}
