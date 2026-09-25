package com.liangyu.system.domain.vo;

import java.util.ArrayList;
import java.util.List;
import com.liangyu.common.constant.HttpStatus;
import com.liangyu.common.exception.ServiceException;
import lombok.Data;
import lombok.EqualsAndHashCode;

/**
 * 监造协议台账当前视图导出请求。
 *
 * 功能职责：承载当前列表全部/所选范围、筛选、排序和最终可见列快照。
 * 输入：scope、台账ID、页面筛选排序参数和view。
 * 输出：Service可验证的强类型当前视图导出请求。
 * 约束：仅允许监造协议台账页面公开字段，不接受数据库字段表达式。
 */
@Data
@EqualsAndHashCode(callSuper = false)
public class SfSupervisionAgreementCurrentViewExportRequest extends StrictJsonRequest
{
    private static final long serialVersionUID = 1L;

    private CurrentViewExportScope scope;

    private List<Long> agreementIds;

    private String factoryJobNoCapacity;

    private String projectName;

    private String productType;

    private Integer agreementStatus;

    private String supervisorParty;

    private String ownerNames;

    private Integer hasAbWitness;

    private String filter;

    private String orderByColumn;

    private String isAsc;

    private ExportViewSnapshot view;

    /**
     * 拒绝当前请求及嵌套快照中的未声明JSON字段。
     *
     * 输出：无返回；存在未知字段时抛出HTTP 400语义业务异常。
     */
    public void assertNoUnknownFields()
    {
        List<String> fields = new ArrayList<>(unknownFieldPaths(""));
        if (view != null)
        {
            fields.addAll(view.collectUnknownFieldPaths());
        }
        if (!fields.isEmpty())
        {
            throw new ServiceException("存在不支持的请求字段：" + String.join("、", fields), HttpStatus.BAD_REQUEST);
        }
    }
}
