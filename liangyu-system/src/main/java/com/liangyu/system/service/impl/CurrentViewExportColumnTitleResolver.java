package com.liangyu.system.service.impl;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.springframework.stereotype.Component;
import com.liangyu.common.utils.StringUtils;
import com.liangyu.common.utils.poi.CurrentViewExcelExporter;
import com.liangyu.system.domain.vo.SysTableColumnDefaultVo;
import com.liangyu.system.service.ISysTableColumnPreferenceService;

/**
 * 当前视图导出列标题解析器。
 *
 * 功能职责：按表格标识读取系统默认显示名称，并覆盖后端注册列的代码标题。
 * 输入：已校验的稳定表格标识和有序导出列。
 * 输出：保持列顺序、宽度和值提取器不变的导出列。
 * 约束：只处理当前视图导出；完整业务导出和导入模板不得调用本解析器。
 */
@Component
public class CurrentViewExportColumnTitleResolver
{
    private final ISysTableColumnPreferenceService tableColumnPreferenceService;

    /**
     * 创建当前视图导出列标题解析器。
     *
     * @param tableColumnPreferenceService 系统默认列配置查询服务
     */
    public CurrentViewExportColumnTitleResolver(
            ISysTableColumnPreferenceService tableColumnPreferenceService)
    {
        this.tableColumnPreferenceService = tableColumnPreferenceService;
    }

    /**
     * 使用指定表格的系统显示名称覆盖代码标题。
     *
     * @param tableName 已注册表格标识
     * @param columns 已按当前视图顺序和宽度解析的导出列
     * @param <T> 导出业务行类型
     * @return 应用于当前视图 Excel 的有序导出列
     */
    public <T> List<CurrentViewExcelExporter.Column<T>> resolve(
            String tableName, List<CurrentViewExcelExporter.Column<T>> columns)
    {
        List<SysTableColumnDefaultVo> defaults =
            tableColumnPreferenceService.selectDefaultOverrides(tableName);
        if (defaults == null || defaults.isEmpty())
        {
            return columns;
        }

        Map<String, String> displayNames = new LinkedHashMap<>();
        for (SysTableColumnDefaultVo item : defaults)
        {
            if (item != null && StringUtils.isNotBlank(item.getColumnKey())
                    && StringUtils.isNotBlank(item.getDisplayName()))
            {
                displayNames.put(item.getColumnKey().trim(), item.getDisplayName().trim());
            }
        }
        if (displayNames.isEmpty())
        {
            return columns;
        }

        List<CurrentViewExcelExporter.Column<T>> resolved = new ArrayList<>(columns.size());
        for (CurrentViewExcelExporter.Column<T> column : columns)
        {
            resolved.add(new CurrentViewExcelExporter.Column<>(column.key(),
                displayNames.getOrDefault(column.key(), column.title()), column.width(),
                column.valueExtractor()));
        }
        return resolved;
    }
}
