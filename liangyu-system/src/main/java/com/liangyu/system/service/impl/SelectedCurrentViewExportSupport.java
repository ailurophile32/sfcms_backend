package com.liangyu.system.service.impl;

import com.liangyu.common.constant.HttpStatus;
import com.liangyu.common.core.domain.BaseEntity;
import com.liangyu.system.mapper.SysUserMapper;
import org.springframework.beans.factory.annotation.Autowired;
import com.liangyu.common.exception.ServiceException;
import com.liangyu.common.utils.poi.CurrentViewExcelExporter.Column;
import com.liangyu.system.domain.vo.ExportViewColumn;
import com.liangyu.system.domain.vo.ExportViewSnapshot;
import com.liangyu.system.registry.TableConfigurationRegistry;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import org.springframework.stereotype.Component;

/**
 * 按明确记录 ID 导出当前视图的公共校验。
 * 业务服务负责权限内查询和显式列取值；本类拒绝空范围、缺失记录及越界列，不扩大查询范围。
 */
@Component
public class SelectedCurrentViewExportSupport
{
    private final CurrentViewExportColumnTitleResolver titles;

    @Autowired
    private SysUserMapper auditUserMapper;

    /** 注入系统列标题解析，保持导出与当前列表显示名称一致。 */
    public SelectedCurrentViewExportSupport(CurrentViewExportColumnTitleResolver titles)
    {
        this.titles = titles;
    }

    /** 校验非空、正数、唯一的记录 ID；返回副本，避免校验后请求被修改。 */
    public List<Long> requireIds(List<Long> ids)
    {
        if (ids == null || ids.isEmpty())
        {
            throw invalid("没有可导出的记录");
        }
        Set<Long> unique = new HashSet<>();
        for (Long id : ids)
        {
            if (id == null || id <= 0 || !unique.add(id))
            {
                throw invalid("导出记录ID无效或重复，请刷新后重试");
            }
        }
        return List.copyOf(ids);
    }

    /** 按请求顺序还原查询结果，任一记录不存在或不可见时整次失败。 */
    public <T> List<T> orderRows(List<Long> ids, List<T> rows, Function<T, Long> key)
    {
        Map<Long, T> indexed = new LinkedHashMap<>();
        for (T row : rows)
        {
            if (row != null) indexed.put(key.apply(row), row);
        }
        List<T> ordered = new ArrayList<>();
        for (Long id : ids)
        {
            T row = indexed.get(id);
            if (row == null) throw invalid("导出记录 " + id + " 不存在、已失效或无权访问，请刷新后重试");
            ordered.add(row);
        }
        return ordered;
    }

    /** 只接受当前菜单已注册业务列，保留快照的列顺序和宽度，标题和值取自服务端。 */
    public <T extends BaseEntity> List<Column<T>> columns(ExportViewSnapshot view, String tableName, List<Column<T>> definitions)
    {
        if (view == null || !tableName.equals(view.getTableName())
                || view.getColumns() == null || view.getColumns().isEmpty())
        {
            throw invalid("无法获取有效的当前列表列配置，请刷新后重试");
        }
        if (!view.collectUnknownFieldPaths().isEmpty()) throw invalid("当前视图包含未声明字段");
        Map<String, Column<T>> registered = new LinkedHashMap<>();
        for (Column<T> column : definitions) registered.put(column.key(), column);
        CurrentViewAuditColumns.register(tableName, registered, auditUserMapper);
        Set<String> seen = new HashSet<>();
        List<Column<T>> result = new ArrayList<>();
        for (ExportViewColumn requested : view.getColumns())
        {
            String key = requested == null ? null : requested.getColumnKey();
            Column<T> column = registered.get(key);
            if (column == null || !TableConfigurationRegistry.isRegisteredColumn(tableName, key) || !seen.add(key))
            {
                throw invalid("当前视图包含未注册、重复或不可导出的列：" + key);
            }
            Integer width = requested.getWidth();
            result.add(new Column<>(key, column.title(), width == null ? column.width() : width, column.valueExtractor()));
        }
        return titles.resolve(tableName, result);
    }

    private static ServiceException invalid(String message)
    {
        return new ServiceException(message, HttpStatus.BAD_REQUEST);
    }
}
