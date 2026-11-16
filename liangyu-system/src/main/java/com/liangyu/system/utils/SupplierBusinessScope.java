package com.liangyu.system.utils;

import jakarta.servlet.http.HttpServletRequest;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

/** 业务入口确定范围，客户端表单和查询参数不能改变厂内/供方边界。 */
public final class SupplierBusinessScope
{
    private SupplierBusinessScope() { }

    public static boolean supplier()
    {
        HttpServletRequest request = request();
        if (request == null) return false;
        String path = request.getServletPath();
        if (path == null || path.isEmpty()) path = request.getRequestURI();
        return path.matches("(?:/api)?/planManagement/supplier(?:NuclearQualityPlan|WitnessNotice)(?:/.*)?");
    }

    public static int scope() { return supplier() ? 1 : 0; }

    public static String permission(String permission)
    {
        if (!supplier()) return permission;
        return permission.replace("planManagement:nuclearQualityPlan:", "planManagement:supplierNuclearQualityPlan:")
                .replace("planManagement:witnessNotice:", "planManagement:supplierWitnessNotice:");
    }

    public static HttpServletRequest request()
    {
        return RequestContextHolder.getRequestAttributes() instanceof ServletRequestAttributes attributes
                ? attributes.getRequest() : null;
    }
}
