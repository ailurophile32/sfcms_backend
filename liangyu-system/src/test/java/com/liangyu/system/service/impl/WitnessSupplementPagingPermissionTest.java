package com.liangyu.system.service.impl;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

import com.github.pagehelper.PageHelper;
import com.liangyu.system.service.ISysMenuService;
import java.util.Set;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

/** 防止补充人员权限 SQL 提前消费业务分页，以及把业务表别名带入权限查询。 */
class WitnessSupplementPagingPermissionTest
{
    @AfterEach
    void cleanup() { PageHelper.clearPage(); }

    @Test
    void permissionQueriesDoNotConsumePagingOrBusinessOrder()
    {
        var menus = mock(ISysMenuService.class);
        var service = new WorkflowDynamicPermissionServiceImpl(null, menus, null, null, null, null);
        var page = PageHelper.startPage(2, 10); page.setOrderBy("n.notice_id desc");
        when(menus.selectMenuPermsByUserId(8L)).thenAnswer(call -> {
            assertNull(PageHelper.getLocalPage());
            return Set.of("planManagement:witnessNotice:query");
        });
        assertFalse(service.isWitnessSupplementOnlyViewer(8L));
        assertSame(page, PageHelper.getLocalPage());
        assertEquals(2, page.getPageNum()); assertEquals(10, page.getPageSize());
        assertEquals("n.notice_id desc", page.getOrderBy());
    }

    @Test
    void pagingIsRestoredEvenWhenPermissionLookupFails()
    {
        var menus = mock(ISysMenuService.class);
        var service = new WorkflowDynamicPermissionServiceImpl(null, menus, null, null, null, null);
        var page = PageHelper.startPage(1, 20); page.setOrderBy("n.notice_id desc");
        when(menus.selectMenuPermsByUserId(8L)).thenThrow(new IllegalStateException("权限查询失败"));
        assertThrows(IllegalStateException.class, () -> service.isWitnessSupplementOnlyViewer(8L));
        assertSame(page, PageHelper.getLocalPage());
    }
}
