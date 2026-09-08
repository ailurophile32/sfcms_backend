package com.liangyu.system.domain.vo;

import java.time.LocalDateTime;
import java.util.List;
import lombok.Data;

/** 审计查询条件；内部日期边界与排序由 Service 每次重建，不能信任请求绑定的内部值。 */
@Data
public class AuthAuditQuery
{
    private String filter;
    private String operator;
    private Integer eventType;
    private Integer loginMethod;
    private Integer status;
    private String beginDate;
    private String endDate;
    private String orderByColumn;
    private String isAsc;
    private LocalDateTime beginInclusive;
    private LocalDateTime endExclusive;
    private String orderClause;
    private List<Long> auditIds;
}
