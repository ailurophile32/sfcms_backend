package com.liangyu.system.domain.vo;

import java.util.ArrayList;
import java.util.List;
import com.liangyu.common.exception.ServiceException;
import lombok.Data;
import lombok.EqualsAndHashCode;

/**
 * 见证点模板当前视图导出请求。
 *
 * 功能职责：承载见证点模板全部/所选范围、筛选、排序和最终可见列快照。
 * 输入：scope、模板ID、列表筛选排序参数和view。
 * 输出：Service可验证的强类型当前视图导出请求。
 * 约束：仅允许 basic-witness-template 已注册业务字段，不承载导入模板或任意数据库字段。
 */
@Data
@EqualsAndHashCode(callSuper = false)
public class SfWitnessPointTemplateCurrentViewExportRequest extends StrictJsonRequest
{
    private static final long serialVersionUID = 1L;

    private CurrentViewExportScope scope;

    private List<Long> templateIds;

    private String productType;

    private String workAreaValue;

    private String componentName;

    private String witnessPointValue;

    private Integer isNuclear;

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
