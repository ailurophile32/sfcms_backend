package com.liangyu.system.domain.dto;

import java.util.List;
import lombok.Data;

/**
 * 从监造协议生成厂内见证计划的最小请求。
 *
 * 约束：候选内容、模板和协议快照必须按当前数据库状态在服务端重新装载。
 */
@Data
public class SfInternalWitnessAgreementCreateRequest
{
    private Long agreementId;

    private List<String> sourceRowKeys;
}
