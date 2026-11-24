package com.liangyu.system.domain.vo;

import com.liangyu.common.constant.HttpStatus;
import com.liangyu.common.exception.ServiceException;
import java.util.ArrayList;
import java.util.List;
import lombok.Data;
import lombok.EqualsAndHashCode;

/**
 * 见证通知管理当前视图导出请求。
 *
 * 功能职责：承载见证通知全部/所选范围、筛选、排序和最终可见列快照。
 * 输入：scope、通知ID、列表筛选排序参数和view。
 * 输出：Service可验证的强类型当前视图导出请求。
 * 约束：仅允许 plan-witness-notice 已注册业务字段，status只作为筛选条件。
 */
@Data
@EqualsAndHashCode(callSuper = false)
public class SfWitnessNoticeCurrentViewExportRequest extends StrictJsonRequest
{
    private static final long serialVersionUID = 1L;

    private CurrentViewExportScope scope;

    private List<Long> noticeIds;

    private String noticeNo;

    private String componentName;

    private String supplierName;

    private Integer customerWitness;

    private Integer productType;

    /** 旧客户端筛选别名，新请求使用 productType。 */
    private Integer isNuclear;

    private Integer stage;

    private Integer status;

    /** 创建时间区间，yyyy-MM-dd 字符串，仅 ALL 范围生效。 */
    private String beginCreateTime;

    private String endCreateTime;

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
