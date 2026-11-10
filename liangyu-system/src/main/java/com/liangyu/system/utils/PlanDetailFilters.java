package com.liangyu.system.utils;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.time.format.ResolverStyle;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import com.liangyu.common.constant.HttpStatus;
import com.liangyu.common.exception.ServiceException;
import com.liangyu.system.domain.vo.ColumnValueFilter;

/** 列表、候选和导出共用的筛选白名单；只向 Mapper 传递已验证的值，不接受 SQL 表达式。 */
public final class PlanDetailFilters
{
    private PlanDetailFilters() { }

    private static final Set<String> COMMON = Set.of("jobNo", "productType", "processName", "workArea",
        "remark", "createTime", "updateTime");
    private static final Set<String> DISPATCH = Set.of("productionLine", "planStartDate", "planFinishDate",
        "planStartText", "planFinishText", "witnessPlanStatus");
    private static final Set<String> COMPONENT = Set.of("refDrawingNo", "componentName", "startDate", "finishDate");

    /** 验证候选列或排序列确实属于当前明细表，禁止辅助列及另一模块的字段。 */
    public static void assertColumn(String key, boolean dispatch)
    {
        if (key == null || !(COMMON.contains(key) || (dispatch ? DISPATCH : COMPONENT).contains(key)))
        {
            throw new ServiceException("不支持的明细列：" + key, HttpStatus.BAD_REQUEST);
        }
    }

    /** 归一空白及重复值；候选查询仅排除本列条件，仍校验全部传入条件。 */
    public static void apply(List<ColumnValueFilter> filters, Map<String, Object> params, boolean dispatch, String omitted)
    {
        List<ColumnValueFilter> normalized = new ArrayList<>();
        Set<String> keys = new HashSet<>();
        if (filters != null)
        {
            for (ColumnValueFilter filter : filters)
            {
                if (filter == null) throw new ServiceException("筛选条件不能为空", HttpStatus.BAD_REQUEST);
                assertColumn(filter.getColumnKey(), dispatch);
                if (!filter.unknownFieldPaths("").isEmpty() || !keys.add(filter.getColumnKey())
                    || !("include".equals(filter.getMode()) || "exclude".equals(filter.getMode())) || filter.getValues() == null)
                {
                    throw new ServiceException("筛选条件存在未知字段、重复列或无效模式/值", HttpStatus.BAD_REQUEST);
                }
                List<String> values = filter.getValues().stream().map(value -> value == null ? "" : value).distinct().toList();
                values.forEach(value -> validateValue(filter.getColumnKey(), value));
                if (!filter.getColumnKey().equals(omitted))
                {
                    ColumnValueFilter copy = new ColumnValueFilter();
                    copy.setColumnKey(filter.getColumnKey());
                    copy.setMode(filter.getMode());
                    copy.setValues(values);
                    normalized.add(copy);
                }
            }
        }
        params.put("columnFilters", normalized);
    }

    /** 排序字段与方向成对校验，Mapper 通过受控分支生成 SQL 并追加稳定主键排序。 */
    public static void order(String column, String direction, Map<String, Object> params, boolean dispatch)
    {
        if (column == null || column.isBlank())
        {
            if (direction != null && !direction.isBlank()) throw new ServiceException("排序字段不能为空", HttpStatus.BAD_REQUEST);
            return;
        }
        assertColumn(column, dispatch);
        if (!List.of("ascending", "descending", "asc", "desc").contains(direction == null ? "" : direction))
            throw new ServiceException("排序方向无效", HttpStatus.BAD_REQUEST);
        params.put("detailOrderColumn", column);
        params.put("detailOrderDescending", "descending".equals(direction) || "desc".equals(direction));
    }

    /** 日期采用页面展示精度；非法日期或枚举值不得被当作合法的“零匹配”筛选。 */
    private static void validateValue(String key, String value)
    {
        if (value.isEmpty()) return;
        try
        {
            if (key.endsWith("Date")) LocalDate.parse(value, DateTimeFormatter.ISO_LOCAL_DATE);
            if (key.endsWith("Time")) LocalDateTime.parse(value,
                DateTimeFormatter.ofPattern("uuuu-MM-dd HH:mm:ss").withResolverStyle(ResolverStyle.STRICT));
            if ("witnessPlanStatus".equals(key)
                && com.liangyu.system.enums.SfDispatchPlanWitnessStatus.fromCode(Integer.valueOf(value)) == null)
                throw new IllegalArgumentException();
        }
        catch (RuntimeException exception)
        {
            throw new ServiceException("筛选值格式无效：" + key, HttpStatus.BAD_REQUEST);
        }
    }
}
