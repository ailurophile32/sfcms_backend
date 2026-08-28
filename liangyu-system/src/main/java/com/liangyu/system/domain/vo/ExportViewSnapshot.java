package com.liangyu.system.domain.vo;

import java.util.ArrayList;
import java.util.List;
import lombok.Data;
import lombok.EqualsAndHashCode;

/**
 * 当前列表视图快照。
 *
 * 功能职责：描述导出发生时的业务表格标识和有序可见列。
 * 输入：tableName 和按屏幕顺序排列的 columns。
 * 输出：业务接口绑定校验、字段白名单解析和 Excel 列顺序。
 * 约束：快照只描述展示，不直接描述数据库查询字段。
 */
@Data
@EqualsAndHashCode(callSuper = false)
public class ExportViewSnapshot extends StrictJsonRequest
{
    private static final long serialVersionUID = 1L;

    private String tableName;

    private List<ExportViewColumn> columns;

    /**
     * 收集快照及列对象中的未知字段路径。
     *
     * @return 未知字段路径集合
     */
    public List<String> collectUnknownFieldPaths()
    {
        List<String> paths = new ArrayList<>(unknownFieldPaths("view"));
        if (columns != null)
        {
            for (int index = 0; index < columns.size(); index++)
            {
                ExportViewColumn column = columns.get(index);
                if (column != null)
                {
                    paths.addAll(column.unknownFieldPaths("view.columns[" + index + "]"));
                }
            }
        }
        return paths;
    }
}
