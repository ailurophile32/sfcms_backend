package com.liangyu.system.domain.vo;

import java.io.Serializable;
import lombok.Data;

/**
 * 监造协议台账导出请求。
 *
 * 功能职责：承载当前筛选范围的全部导出或已选择台账的合并导出条件。
 * 输入：台账 ID、筛选条件及排序条件。
 * 输出：供 Controller 解析为可导出台账集合。
 * 约束：新调用以 agreementIds 表示多选记录；all 为 true 时仅按当前筛选范围导出。
 *
 * @author codex
 */
@Data
public class SfSupervisionAgreementExportRequest implements Serializable
{
    private static final long serialVersionUID = 1L;

    private Boolean all;

    private Long[] agreementIds;

    private String factoryJobNoCapacity;

    private String projectName;

    private Integer agreementStatus;

    private String supervisorParty;

    private String ownerNames;

    private Integer hasAbWitness;

    private String filter;

    private String orderByColumn;

    private String isAsc;
}
