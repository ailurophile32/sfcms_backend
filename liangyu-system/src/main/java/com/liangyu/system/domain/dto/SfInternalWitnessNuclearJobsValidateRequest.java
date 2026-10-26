package com.liangyu.system.domain.dto;

import java.util.List;
import lombok.Data;

/** 核电生成的只读工号预校验；产品类型由来源计划重查，不接受客户端提供。 */
@Data
public class SfInternalWitnessNuclearJobsValidateRequest
{
    private Long sourcePlanId;

    private List<String> jobNos;
}
