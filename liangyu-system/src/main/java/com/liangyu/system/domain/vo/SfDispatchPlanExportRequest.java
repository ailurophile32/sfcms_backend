package com.liangyu.system.domain.vo;

import java.io.Serializable;
import lombok.Data;

/**
 * 生产调度计划导出请求。
 *
 * 功能职责：统一承载单计划、多选计划和按当前主表条件导出全部计划的兼容参数。
 * 输入：planId、planIds/ids、all、主表筛选条件及排序条件。
 * 输出：Service 可验证的导出选择范围。
 * 约束：空选择由前端优先阻止，后端仍拒绝无 planId 且非 all 的请求。
 */
@Data
public class SfDispatchPlanExportRequest implements Serializable
{
    private static final long serialVersionUID = 1L;

    private Long planId;

    private Long[] planIds;

    private Long[] ids;

    private Boolean all;

    private String planCycle;

    private String meetingTitle;

    private String sourceFileName;

    private String filter;

    private String orderByColumn;

    private String isAsc;
}
