package com.liangyu.system.service;

import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.time.format.DateTimeFormatter;
import java.util.*;
import java.util.function.Function;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import com.liangyu.common.enums.*;
import com.liangyu.common.exception.ServiceException;
import com.liangyu.common.utils.poi.CurrentViewExcelExporter;
import com.liangyu.system.domain.SysAuthAudit;
import com.liangyu.system.domain.vo.*;
import com.liangyu.system.mapper.SysAuthAuditMapper;
import com.liangyu.system.service.impl.CurrentViewExportColumnTitleResolver;

/** 认证审计的只追加查询与导出服务；权限在统一管理入口校验，查询不套部门数据范围。 */
@Service
@RequiredArgsConstructor
public class SysAuthAuditService
{
    public static final String TABLE_NAME = "system-auth-audit";
    private final SysAuthAuditMapper mapper;
    private final CurrentViewExportColumnTitleResolver titles;
    private static final Map<String, String> SORT_COLUMNS = Map.of(
        "nickName","nick_name","eventType","event_type","loginMethod","login_method",
        "ipAddress","ip_address","clientInfo","client_info","occurredAt","occurred_at","status","status",
        "userName","user_name","failureReason","failure_reason");

    /** 追加已由认证边界构造的事件；异常交由边界隔离，不开启覆盖认证事务的事务。 */
    public void append(SysAuthAudit record) { mapper.insert(record); }

    /** 校验日期及排序，重建全部内部查询字段，避免 Spring 参数绑定绕过白名单。 */
    public void prepareQuery(AuthAuditQuery query)
    {
        if (!AuthAuditEvent.accepts(query.getEventType()) || !AuthLoginMethod.accepts(query.getLoginMethod())
            || !AuthAuditStatus.accepts(query.getStatus())) throw bad("不支持的事件类型、登录方式或状态");
        query.setBeginInclusive(null);
        query.setEndExclusive(null);
        LocalDate begin = date(query.getBeginDate());
        LocalDate end = date(query.getEndDate());
        if (begin != null && end != null && begin.isAfter(end)) throw bad("开始日期不能晚于结束日期");
        if (begin != null) query.setBeginInclusive(begin.atStartOfDay());
        if (end != null) {
            if (end.getYear() >= 9999) throw bad("结束日期超出支持范围");
            query.setEndExclusive(end.plusDays(1).atStartOfDay());
        }
        query.setFilter(trim(query.getFilter()));
        query.setOperator(trim(query.getOperator()));
        query.setOrderClause(order(query.getOrderByColumn(), query.getIsAsc()));
    }

    /** 返回经过校验的列表；分页由 HTTP 入口建立，导出不携带分页。 */
    public List<SysAuthAudit> list(AuthAuditQuery query)
    {
        prepareQuery(query);
        return mapper.selectList(query);
    }

    /** 读取只读详情，不存在时给出可展示提示。 */
    public SysAuthAudit detail(Long id)
    {
        if (id == null || id <= 0) throw bad("日志ID必须为正整数");
        SysAuthAudit row = mapper.selectById(id);
        if (row == null) throw new ServiceException("无可展示详情，记录不存在或已不可查", 404);
        return row;
    }

    /** 前端选项及未知值展示均由后端提供。 */
    public Map<String, Object> options()
    {
        return Map.of("eventTypes", AuthAuditEvent.options(), "loginMethods", AuthLoginMethod.options(),
            "statuses", AuthAuditStatus.options(), "unknownLabel", "未识别");
    }

    /** 按当前筛选全量或所选 ID 导出可见列，不携带分页；非法范围/ID/列均原子失败。 */
    public void export(HttpServletResponse response, AuthAuditExportRequest request)
    {
        if (request == null) throw bad("导出参数不能为空");
        request.assertNoUnknownFields();
        List<Long> ids = request.getAuditIds();
        if (request.getScope() == null) throw bad("不支持的导出范围");
        boolean selected = request.getScope() == CurrentViewExportScope.SELECTED;
        if (selected && (ids == null || ids.isEmpty())) throw bad("请先选择日志");
        if (!selected && ids != null && !ids.isEmpty()) throw bad("导出全部不能同时指定所选日志");
        Set<Long> uniqueIds = new HashSet<>();
        for (Long id : ids == null ? List.<Long>of() : ids) {
            if (id == null || id <= 0 || !uniqueIds.add(id)) throw bad("日志ID必须为不重复的正整数");
        }
        var view = request.getView();
        if (view == null || !TABLE_NAME.equals(view.getTableName())) throw bad("当前接口不支持该表格标识");
        if (view.getColumns() == null || view.getColumns().isEmpty()) throw bad("请至少显示一个业务列");
        var registry = exportColumns();
        List<CurrentViewExcelExporter.Column<SysAuthAudit>> columns = new ArrayList<>();
        Set<String> seen = new HashSet<>();
        for (ExportViewColumn input : view.getColumns()) {
            if (input == null || !registry.containsKey(input.getColumnKey()) || !seen.add(input.getColumnKey()))
                throw bad("当前视图包含未注册或重复的业务列");
            var registered = registry.get(input.getColumnKey());
            Integer width = input.getWidth();
            if (width != null && (width < 80 || width > 2000)) throw bad("列宽必须在80到2000像素之间");
            columns.add(new CurrentViewExcelExporter.Column<>(registered.key(), registered.title(),
                width == null ? registered.width() : width, registered.valueExtractor()));
        }
        AuthAuditQuery query = new AuthAuditQuery();
        query.setAuditIds(selected ? ids : null);
        query.setFilter(request.getFilter());
        query.setOperator(request.getOperator());
        query.setEventType(request.getEventType());
        query.setLoginMethod(request.getLoginMethod());
        query.setStatus(request.getStatus());
        query.setBeginDate(request.getBeginDate());
        query.setEndDate(request.getEndDate());
        query.setOrderByColumn(request.getOrderByColumn());
        query.setIsAsc(request.getIsAsc());
        prepareQuery(query);
        List<SysAuthAudit> rows = mapper.selectExportList(query);
        if (!selected && rows.isEmpty()) throw bad("当前筛选条件下没有可导出的日志");
        Set<Long> returned = new HashSet<>();
        rows.forEach(row -> returned.add(row.getAuditId()));
        if (selected && !returned.equals(uniqueIds)) throw bad("所选日志不存在或已不可查，请刷新后重试");
        columns = titles.resolve(TABLE_NAME, columns);
        CurrentViewExcelExporter.export(response, rows, columns, "认证审计日志", "认证审计日志.xlsx");
    }

    /** 只注册真实列表列，详情独有文本不偷偷加入导出。 */
    private Map<String, CurrentViewExcelExporter.Column<SysAuthAudit>> exportColumns()
    {
        Map<String, CurrentViewExcelExporter.Column<SysAuthAudit>> columns = new LinkedHashMap<>();
        add(columns, "nickName", "用户姓名", 120, SysAuthAudit::getNickName);
        add(columns, "eventType", "事件类型", 100, SysAuthAudit::getEventTypeLabel);
        add(columns, "loginMethod", "登录方式", 120, SysAuthAudit::getLoginMethodLabel);
        add(columns, "ipAddress", "IP 地址", 150, SysAuthAudit::getIpAddress);
        add(columns, "clientInfo", "终端信息", 220, SysAuthAudit::getClientInfo);
        add(columns, "occurredAt", "发生时间", 200, r -> r.getOccurredAt() == null ? "" :
            r.getOccurredAt().format(DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss")));
        add(columns, "status", "状态", 100, SysAuthAudit::getStatusLabel);
        return columns;
    }

    private void add(Map<String, CurrentViewExcelExporter.Column<SysAuthAudit>> columns,
        String key, String title, int width, Function<SysAuthAudit, Object> value)
    {
        columns.put(key, new CurrentViewExcelExporter.Column<>(key, title, width, value));
    }

    /** 排序片段只由固定映射构造，不接受客户端 SQL。 */
    private String order(String field, String direction)
    {
        field = trim(field);
        direction = trim(direction);
        if (field == null) {
            if (direction != null) throw bad("排序方向必须与排序字段同时提交");
            return "occurred_at DESC NULLS LAST, audit_id DESC NULLS LAST";
        }
        if (!SORT_COLUMNS.containsKey(field)) throw bad("不支持的排序字段");
        String dir = direction == null ? "asc" : direction.toLowerCase(Locale.ROOT);
        if (!Set.of("asc","ascending","desc","descending").contains(dir)) throw bad("不支持的排序方向");
        return SORT_COLUMNS.get(field) + (dir.startsWith("desc") ? " DESC NULLS LAST" : " ASC NULLS FIRST") + ", audit_id DESC NULLS LAST";
    }

    private LocalDate date(String value)
    {
        if (trim(value) == null) return null;
        try {
            if (!value.matches("\\d{4}-\\d{2}-\\d{2}")) throw bad("日期格式必须为yyyy-MM-dd");
            LocalDate date = LocalDate.parse(value);
            if (date.getYear() < 1000) throw bad("日期超出支持范围");
            return date;
        } catch (DateTimeParseException e) { throw bad("无效日期"); }
    }

    private String trim(String value) { return value == null || value.isBlank() ? null : value.trim(); }
    private ServiceException bad(String message) { return new ServiceException(message, 400); }
}
