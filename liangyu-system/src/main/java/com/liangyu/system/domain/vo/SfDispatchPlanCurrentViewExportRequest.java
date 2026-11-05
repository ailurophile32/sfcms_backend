package com.liangyu.system.domain.vo;

import java.util.ArrayList;
import java.util.List;
import com.liangyu.common.constant.HttpStatus;
import com.liangyu.common.exception.ServiceException;
import lombok.Data;
import lombok.EqualsAndHashCode;

/**
 * 生产调度当前视图导出请求。
 *
 * 功能职责：统一承载主列表和制造作业计划明细的全部/所选范围、业务筛选、排序及视图快照。
 * 输入：scope、计划或明细主键、菜单级筛选排序字段和 view。
 * 输出：Service 可验证的强类型导出请求。
 * 约束：主表与明细只允许受控 tableName；未知 JSON 字段必须在生成文件前拒绝。
 */
@Data
@EqualsAndHashCode(callSuper = false)
public class SfDispatchPlanCurrentViewExportRequest extends StrictJsonRequest
{
    private static final long serialVersionUID = 1L;

    private CurrentViewExportScope scope;

    private Long planId;

    private List<Long> planIds;

    private List<Long> detailIds;

    private String planCycle;

    private String meetingTitle;

    private String sourceFileName;

    private String jobNo;

    private String productType;

    private String productionLine;

    private String processName;

    private Integer witnessPlanStatus;

    private String workArea;

    private String filter;

    /** 内层明细精确值筛选；缺省时保持既有导出契约。 */
    private List<ColumnValueFilter> columnFilters;

    private String orderByColumn;

    private String isAsc;

    private ExportViewSnapshot view;

    /**
     * 拒绝当前请求及嵌套快照中的未声明 JSON 字段。
     *
     * 输出：无返回；存在未知字段时抛出 HTTP 400 语义的业务异常。
     */
    public void assertNoUnknownFields()
    {
        List<String> fields = new ArrayList<>(unknownFieldPaths(""));
        if (view != null)
        {
            fields.addAll(view.collectUnknownFieldPaths());
        }
        if (!fields.isEmpty())
        {
            throw new ServiceException("存在不支持的请求字段：" + String.join("、", fields), HttpStatus.BAD_REQUEST);
        }
    }
}
