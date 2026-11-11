package com.liangyu.system.utils;

import java.util.Map;

import com.liangyu.common.utils.StringUtils;

/**
 * 用户列表排序字段白名单。
 */
public final class SysUserOrderBy
{
    private static final Map<String, String> USER_LIST_ORDER_COLUMNS = Map.ofEntries(
            Map.entry("nickName", "u.nick_name"),
            Map.entry("employeeName", "u.nick_name"),
            Map.entry("userName", "u.user_name"),
            Map.entry("sex", "u.sex"),
            Map.entry("roleName", "role_name"),
            Map.entry("phonenumber", "u.phonenumber"),
            Map.entry("email", "u.email"),
            Map.entry("userType", "u.user_type"),
            Map.entry("companyName", "company_name"),
            Map.entry("company", "company_name"),
            Map.entry("deptName", "dept_name"),
            Map.entry("activeFlag", "u.active_flag"),
            Map.entry("postName", "hp.post_name"),
            Map.entry("jobTitle", "u.job_title"));

    private SysUserOrderBy()
    {
    }

    public static String resolveUserListOrderBy(String orderByColumn, String isAsc)
    {
        if (StringUtils.isEmpty(orderByColumn))
        {
            return "";
        }
        String column = USER_LIST_ORDER_COLUMNS.get(orderByColumn);
        if (StringUtils.isEmpty(column))
        {
            return "";
        }
        return column + " " + normalizeDirection(isAsc);
    }

    private static String normalizeDirection(String isAsc)
    {
        if ("descending".equals(isAsc) || "desc".equalsIgnoreCase(isAsc))
        {
            return "desc NULLS LAST";
        }
        return "asc NULLS FIRST";
    }
}
