package com.liangyu.system.domain.vo;

import java.util.ArrayList;
import java.util.List;
import com.liangyu.common.constant.HttpStatus;
import com.liangyu.common.exception.ServiceException;
import lombok.Data;
import lombok.EqualsAndHashCode;

/**
 * 用户管理当前视图导出请求。
 *
 * 功能职责：承载用户列表全部/所选范围、筛选、排序和最终可见列快照。
 * 输入：scope、用户ID、页面筛选排序参数和view。
 * 输出：Service可验证的强类型当前视图导出请求。
 * 约束：仅允许用户管理页面已注册业务字段，不接受数据库字段表达式。
 */
@Data
@EqualsAndHashCode(callSuper = false)
public class SysUserCurrentViewExportRequest extends StrictJsonRequest
{
    private static final long serialVersionUID = 1L;

    private CurrentViewExportScope scope;

    private List<Long> userIds;

    private String userName;

    private String nickName;

    private String companyName;

    private String deptName;

    private String roleName;

    private String userType;

    private String activeFlag;

    private String status;

    private String phonenumber;

    private String telephoneExtension;

    private Long deptId;

    private String filter;

    private String orderByColumn;

    private String isAsc;

    private ExportViewSnapshot view;

    /** 拒绝当前请求及嵌套视图中的未声明 JSON 字段。 */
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
