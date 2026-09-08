package com.liangyu.system.domain.vo;

import java.util.ArrayList;
import java.util.List;
import lombok.Data;
import lombok.EqualsAndHashCode;
import com.liangyu.common.exception.ServiceException;

/** 仅所选审计导出契约；拒绝未知字段及嵌套视图参数，不支持 ALL。 */
@Data
@EqualsAndHashCode(callSuper = false)
public class AuthAuditExportRequest extends StrictJsonRequest
{
    private static final long serialVersionUID = 1L;
    private List<Long> auditIds;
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
