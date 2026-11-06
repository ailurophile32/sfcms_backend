package com.liangyu.system.domain.vo;

import java.util.ArrayList;
import java.util.List;
import com.liangyu.common.constant.HttpStatus;
import com.liangyu.common.exception.ServiceException;
import lombok.Data;
import lombok.EqualsAndHashCode;

/**
 * 部套件计划当前视图导出请求。
 *
 * 功能职责：统一承载月计划主列表和工序明细的全部/所选范围、筛选、排序及视图快照。
 * 输入：scope、计划或明细主键、菜单级筛选排序字段和 view。
 * 输出：Service 可验证的强类型当前视图导出请求。
 * 约束：只允许受控表格标识和已声明 JSON 字段，不接受数据库字段表达式。
 */
@Data
@EqualsAndHashCode(callSuper = false)
public class SfComponentPlanCurrentViewExportRequest extends StrictJsonRequest
{
    private static final long serialVersionUID = 1L;

    private CurrentViewExportScope scope;

    private Long planId;

    private List<Long> planIds;

    private List<Long> detailIds;

    private String planMonth;

    private String sourceFileName;

    private String remark;

    private String jobNo;

    private String productType;

    private String refDrawingNo;

    private String componentName;

    private String processName;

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
     * 输出：无返回；存在未知字段时抛出 HTTP 400 语义业务异常。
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
