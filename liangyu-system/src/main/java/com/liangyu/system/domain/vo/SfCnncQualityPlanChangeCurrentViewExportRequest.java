package com.liangyu.system.domain.vo;

import com.liangyu.common.constant.HttpStatus;
import com.liangyu.common.exception.ServiceException;
import java.util.ArrayList;
import java.util.List;
import lombok.Data;
import lombok.EqualsAndHashCode;

/**
 * 中核质量计划变更单当前视图导出请求。
 *
 * 功能职责：承载变更单全部/所选范围、筛选、排序和最终可见列快照。
 * 输入：scope、变更单ID、列表筛选排序参数和view。
 * 输出：Service可验证的强类型当前视图导出请求。
 * 约束：仅允许 plan-cnnc-quality-plan-change 已注册业务字段，不承载详情JSON或附件。
 */
@Data
@EqualsAndHashCode(callSuper = false)
public class SfCnncQualityPlanChangeCurrentViewExportRequest extends StrictJsonRequest
{
    private static final long serialVersionUID = 1L;

    private CurrentViewExportScope scope;

    private List<Long> changeIds;

    private String changeNo;

    private String qualityPlanName;

    private String qualityPlanNo;

    private Integer status;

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
                HttpStatus.BAD_REQUEST);
        }
    }
}
