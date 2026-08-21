package com.liangyu.system.domain.vo;

import java.util.ArrayList;
import java.util.List;
import com.liangyu.common.constant.HttpStatus;
import com.liangyu.common.exception.ServiceException;
import lombok.Data;
import lombok.EqualsAndHashCode;

/**
 * 业务数据字典类型主列表当前视图导出请求。
 *
 * 功能职责：承载业务字典类型主列表全部/所选范围、筛选、时间范围、排序和最终可见列快照。
 * 输入：scope、业务字典类型ID、主列表筛选排序参数和view。
 * 输出：Service可验证的强类型当前视图导出请求。
 * 约束：仅允许 system-business-dict 已注册业务字段，不导出字典项明细或技术字段。
 */
@Data
@EqualsAndHashCode(callSuper = false)
public class SfDictTypeCurrentViewExportRequest extends StrictJsonRequest
{
    private static final long serialVersionUID = 1L;

    private CurrentViewExportScope scope;

    private List<Long> dictIds;

    private Long menuId;

    private String dictName;

    private String dictType;

    private String status;

    private String filter;

    private String beginTime;

    private String endTime;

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
            throw new ServiceException("存在不支持的请求字段：" + String.join("、", fields), HttpStatus.BAD_REQUEST);
        }
    }
}