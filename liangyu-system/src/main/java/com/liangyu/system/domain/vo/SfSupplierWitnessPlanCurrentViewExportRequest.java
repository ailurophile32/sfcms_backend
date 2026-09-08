package com.liangyu.system.domain.vo;

import com.liangyu.common.constant.HttpStatus;
import com.liangyu.common.exception.ServiceException;
import java.util.ArrayList;
import java.util.List;
import lombok.Data;
import lombok.EqualsAndHashCode;

/** 供方见证计划当前视图导出请求，只接受页面公开筛选和视图字段。 */
@Data
@EqualsAndHashCode(callSuper = false)
public class SfSupplierWitnessPlanCurrentViewExportRequest extends StrictJsonRequest
{
    private static final long serialVersionUID = 1L;

    private CurrentViewExportScope scope;
    private List<Long> planIds;
    private String filter;
    private String jobNo;
    private String projectName;
    private String componentName;
    private String witnessPoint;
    private String supplierName;
    private Integer planStatus;
    private String orderByColumn;
    private String isAsc;
    private ExportViewSnapshot view;

    /** 拒绝请求及嵌套视图中的未知 JSON 字段。 */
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
