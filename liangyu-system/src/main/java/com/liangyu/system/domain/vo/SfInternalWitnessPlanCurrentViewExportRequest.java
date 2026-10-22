package com.liangyu.system.domain.vo;

import java.util.ArrayList;
import java.util.List;
import com.liangyu.common.constant.HttpStatus;
import com.liangyu.common.exception.ServiceException;
import lombok.Data;
import lombok.EqualsAndHashCode;

/**
 * 厂内见证计划当前视图导出请求。
 *
 * 功能职责：承载当前列表全部/所选范围、筛选、排序和最终可见列快照。
 * 输入：scope、计划ID、页面筛选排序参数和view。
 * 输出：Service可验证的强类型当前视图导出请求。
 * 约束：仅允许厂内见证计划列表公开字段，不接受数据库字段表达式。
 */
@Data
@EqualsAndHashCode(callSuper = false)
public class SfInternalWitnessPlanCurrentViewExportRequest extends StrictJsonRequest
{
    private static final long serialVersionUID = 1L;

    private CurrentViewExportScope scope;

    private List<Long> planIds;

    private Integer sourceType;

    private Integer planStatus;

    /** 是否核电筛选（0否 1是），与列表筛选保持一致。 */
    private Integer isNuclear;

    private String jobNo;

    private String projectName;

    private String workAreaValue;

    private String ownerName;

    private String filter;

    private String orderByColumn;

    private String isAsc;

    private ExportViewSnapshot view;

    /**
     * 拒绝当前请求及嵌套快照中的未声明JSON字段。
     *
     * 输出：无返回；存在未知字段时抛出HTTP 400语义业务异常。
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
