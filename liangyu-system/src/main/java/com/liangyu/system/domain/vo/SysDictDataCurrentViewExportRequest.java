package com.liangyu.system.domain.vo;

import com.liangyu.common.constant.HttpStatus;
import com.liangyu.common.exception.ServiceException;
import java.util.ArrayList;
import java.util.List;
import lombok.Data;
import lombok.EqualsAndHashCode;

/** 字典数据当前视图导出请求；仅接收当前页或勾选记录ID与可见列，不接受全量查询兜底。 */
@Data
@EqualsAndHashCode(callSuper = false)
public class SysDictDataCurrentViewExportRequest extends StrictJsonRequest
{
    private static final long serialVersionUID = 1L;
    private List<Long> dictCodes;
    private ExportViewSnapshot view;

    private String dictType;

    /** 拒绝请求及嵌套视图中的未知字段，防止筛选参数或任意字段被静默接受。 */
    public void assertNoUnknownFields()
    {
        List<String> fields = new ArrayList<>(unknownFieldPaths(""));
        if (view != null) fields.addAll(view.collectUnknownFieldPaths());
        if (!fields.isEmpty())
        {
            throw new ServiceException("存在不支持的请求字段：" + String.join("、", fields), HttpStatus.BAD_REQUEST);
        }
    }
}
