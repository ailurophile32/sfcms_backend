package com.liangyu.framework.web.service;

import com.liangyu.system.service.IWorkflowDynamicPermissionService;
import com.liangyu.system.utils.SupplierBusinessScope;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

/** 两类业务共用控制器，鉴权始终使用服务端入口确定的权限命名空间。 */
@Component("supplierBusinessScope")
public class SupplierBusinessPermissionService
{
    @Autowired private PermissionService permissions;
    @Autowired private IWorkflowDynamicPermissionService workflow;

    public boolean hasPermi(String permission) { return permissions.hasPermi(SupplierBusinessScope.permission(permission)); }
    public boolean hasAnyPermi(String permission) { return permissions.hasAnyPermi(SupplierBusinessScope.permission(permission)); }

    public boolean hasWorkflowViewPermission(Integer form)
    {
        if (!SupplierBusinessScope.supplier()) return workflow.hasWorkflowViewPermission(form);
        return Integer.valueOf(4).equals(form) && (workflow.hasWorkflowViewPermission(8) || workflow.hasWorkflowViewPermission(4));
    }

    public boolean hasWorkflowActionPermission(Integer form)
    {
        if (!SupplierBusinessScope.supplier()) return workflow.hasWorkflowActionPermission(form);
        return Integer.valueOf(4).equals(form) && (workflow.hasWorkflowActionPermission(8) || workflow.hasWorkflowActionPermission(4));
    }

    public boolean hasWorkflowTerminatePermission(Integer form)
    {
        if (!SupplierBusinessScope.supplier()) return workflow.hasWorkflowTerminatePermission(form);
        return Integer.valueOf(4).equals(form) && (workflow.hasWorkflowTerminatePermission(8) || workflow.hasWorkflowTerminatePermission(4));
    }
}
