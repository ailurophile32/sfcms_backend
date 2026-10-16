package com.liangyu.system.domain.vo;

import com.liangyu.common.constant.HttpStatus;
import com.liangyu.common.exception.ServiceException;
import java.util.ArrayList;
import java.util.List;
import lombok.Data;
import lombok.EqualsAndHashCode;

/** RCA 当前视图导出请求；ALL 承载受控筛选排序，SELECTED 只承载明确报告 ID。 */
@Data
@EqualsAndHashCode(callSuper = false)
public class SfRcaReportCurrentViewExportRequest extends StrictJsonRequest
{
    private static final long serialVersionUID = 1L;
    private CurrentViewExportScope scope;
    private List<Long> reportIds;
    private String reportNo;
    private String projectName;
    private String equipmentKeyword;
    private Integer issueCategory;
    private Integer issueLevel;
    private Integer status;
    private Integer stage;
    private String compilerKeyword;
    private String beginCompileDate;
    private String endCompileDate;
    private String filter;
    private String orderByColumn;
    private String isAsc;
    private ExportViewSnapshot view;

    /** SELECTED 不得夹带筛选或排序条件，避免范围语义含糊。 */
    public boolean hasAllOnlyConditions()
    {
        return reportNo != null || projectName != null || equipmentKeyword != null || issueCategory != null
                || issueLevel != null || status != null || stage != null || compilerKeyword != null
                || beginCompileDate != null || endCompileDate != null || filter != null
                || orderByColumn != null || isAsc != null;
    }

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
