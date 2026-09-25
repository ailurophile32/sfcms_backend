package com.liangyu.system.domain.vo;

import java.util.ArrayList;
import java.util.List;
import com.liangyu.common.exception.ServiceException;
import lombok.Data;
import lombok.EqualsAndHashCode;

/**
 * 核电质量计划当前视图导出请求。
 *
 * 功能职责：承载核电质量计划全部/所选范围、筛选、排序和最终可见列快照。
 * 输入：scope、计划ID、列表筛选排序参数和view。
 * 输出：Service可验证的强类型当前视图导出请求。
 * 约束：仅允许 plan-nuclear-quality-plan 已注册业务字段，不承载详情JSON、附件或任意数据库字段。
 */
@Data
@EqualsAndHashCode(callSuper = false)
public class SfNuclearQualityPlanCurrentViewExportRequest extends StrictJsonRequest
{
    private static final long serialVersionUID = 1L;

    private CurrentViewExportScope scope;

    private List<Long> planIds;

    private Integer templateType;

    private String productType;

    private String projectName;

    private String planTitle;

    private String planNo;

    private String subject;

    private Integer status;

    private Integer displayStatus;

    private String filter;

    private String orderByColumn;

    private String isAsc;

    private ExportViewSnapshot view;

    /** 拒绝当前请求及嵌套视图中的未声明 JSON 字段。 */
    public void assertNoUnknownFields()
    {
        List<String> fields = new ArrayList<>(unknownFieldPaths(""));
        if (view != null)
        {
            fields.addAll(view.collectUnknownFieldPaths());
        }
        if (!fields.isEmpty())
        {
            throw new ServiceException("存在不支持的请求字段：" + String.join("、", fields),
                com.liangyu.common.constant.HttpStatus.BAD_REQUEST);
        }
    }
}
