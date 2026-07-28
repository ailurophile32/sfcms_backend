package com.liangyu.system.domain.vo;

import java.io.Serializable;
import lombok.Data;

/**
 * 部套件计划导出请求。
 *
 * 功能职责：承载当前筛选范围的全部导出或已选择月度计划的合并导出条件。
 * 输入：计划 ID、计划年月、通用筛选和列表排序条件。
 * 输出：供 Service 解析为可导出的月度计划范围。
 * 约束：planId 仅用于兼容现有单计划页面；新调用应使用 planIds。
 *
 * @author codex
 */
@Data
public class SfComponentPlanExportRequest implements Serializable
{
    private static final long serialVersionUID = 1L;

    private Long planId;

    private Long[] planIds;

    private Boolean all;

    private String planMonth;

    private String filter;

    private String orderByColumn;

    private String isAsc;
}
