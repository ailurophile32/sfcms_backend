package com.liangyu.system.domain.vo;

import java.util.ArrayList;
import java.util.List;
import lombok.Data;
import lombok.EqualsAndHashCode;
import com.liangyu.common.exception.ServiceException;

/** 全部/所选审计当前视图导出契约；未传范围兼容已有仅所选客户端。 */
@Data
@EqualsAndHashCode(callSuper = false)
public class AuthAuditExportRequest extends StrictJsonRequest
{
    private static final long serialVersionUID = 1L;
    private List<Long> auditIds;
    private CurrentViewExportScope scope = CurrentViewExportScope.SELECTED;
    private String filter;
    private String operator;
    private Integer eventType;
    private Integer loginMethod;
    private Integer status;
    private String beginDate;
    private String endDate;
    private String orderByColumn;
    private String isAsc;
    private ExportViewSnapshot view;

    /** 校验本对象和嵌套列快照中的未知字段。 */
    public void assertNoUnknownFields()
    {
        List<String> fields = new ArrayList<>(unknownFieldPaths(""));
        if (view != null) fields.addAll(view.collectUnknownFieldPaths());
        if (!fields.isEmpty()) throw new ServiceException("存在不支持的请求字段：" + String.join("、", fields), 400);
    }
}
