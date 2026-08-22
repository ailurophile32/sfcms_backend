package com.liangyu.system.domain.vo;

import com.liangyu.common.constant.HttpStatus;
import com.liangyu.common.exception.ServiceException;
import java.util.ArrayList;
import java.util.List;
import lombok.Data;
import lombok.EqualsAndHashCode;

/**
 * 工作联系单当前视图导出请求。
 *
 * 功能职责：承载内部联系单全部/所选范围、筛选、排序和最终可见列快照。
 * 输入：scope、联系单ID、列表筛选排序参数和view。
 * 输出：Service可验证的强类型当前视图导出请求。
 * 约束：仅允许 work-contact-internal-contact 已注册业务字段，不承载详情JSON或附件。
 */
@Data
@EqualsAndHashCode(callSuper = false)
public class SfWorkContactCurrentViewExportRequest extends StrictJsonRequest
{
    private static final long serialVersionUID = 1L;

    private CurrentViewExportScope scope;

    private List<Long> contactIds;

    private String filter;

    private String jobNo;

    private String subject;

    private Integer problemCategory;

    private String workflowStatus;

    private String currentNode;

    private String createBy;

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