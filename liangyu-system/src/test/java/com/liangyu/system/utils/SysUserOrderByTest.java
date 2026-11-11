package com.liangyu.system.utils;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;

/** 验证用户列表排序白名单，岗位来自 sys_hrp_post 关联、职务来自 sys_user 原文。 */
class SysUserOrderByTest
{
    @Test
    void shouldResolvePostNameAndJobTitle()
    {
        assertEquals("hp.post_name asc NULLS FIRST", SysUserOrderBy.resolveUserListOrderBy("postName", "ascending"));
        assertEquals("u.job_title desc NULLS LAST", SysUserOrderBy.resolveUserListOrderBy("jobTitle", "descending"));
    }

    @Test
    void shouldIgnoreUnknownOrEmptyColumn()
    {
        assertEquals("", SysUserOrderBy.resolveUserListOrderBy("post_name", "ascending"));
        assertEquals("", SysUserOrderBy.resolveUserListOrderBy(null, "descending"));
    }
}
