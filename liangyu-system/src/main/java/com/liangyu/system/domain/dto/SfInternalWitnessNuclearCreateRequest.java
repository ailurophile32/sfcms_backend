package com.liangyu.system.domain.dto;

import java.util.List;
import lombok.Data;

/**
 * 从核电质量计划生成厂内见证计划的最小请求。
 *
 * 约束：前端只提交来源计划、当前候选标识和目标工号；产品类型、模板及业务快照均由后端重查。
 */
@Data
public class SfInternalWitnessNuclearCreateRequest
{
    private Long sourcePlanId;

    private List<String> sourceRowKeys;

    private List<String> jobNos;

    /** 第二步勾选的预览候选标识；null 兼容旧入口，不传客户端日期和业务快照。 */
    private List<String> selectedCandidateKeys;
}
