package com.liangyu.web.controller.system;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.mockito.InOrder;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.test.util.ReflectionTestUtils;
import com.liangyu.common.core.domain.AjaxResult;
import com.liangyu.common.core.domain.entity.SysMenu;
import com.liangyu.common.core.domain.entity.SysUser;
import com.liangyu.common.core.domain.model.LoginUser;
import com.liangyu.system.domain.dto.SysUserMenuSortSaveRequest;
import com.liangyu.system.domain.vo.RouterVo;
import com.liangyu.system.domain.vo.SysUserMenuSortVo;
import com.liangyu.system.service.ISysMenuService;
import com.liangyu.system.service.ISysUserMenuSortService;
import com.liangyu.system.service.IWorkflowDynamicPermissionService;

/**
 * 个人菜单排序控制器与登录路由排序接入测试。
 */
class SysUserMenuSortControllerTest
{
    @AfterEach
    void clearSecurityContext()
    {
        SecurityContextHolder.clearContext();
    }

    @Test
    void endpointsAlwaysUseAuthenticatedUserContext()
    {
        ISysUserMenuSortService sortService = mock(ISysUserMenuSortService.class);
        SysUserMenuSortVo vo = new SysUserMenuSortVo();
        vo.setConfigured(true);
        SysUserMenuSortSaveRequest request = new SysUserMenuSortSaveRequest();
        request.setGroups(List.of());

        when(sortService.selectUserMenuSort(42L)).thenReturn(vo);
        when(sortService.saveUserMenuSort(42L, request, "engineer")).thenReturn(vo);
        when(sortService.resetUserMenuSort(42L)).thenReturn(vo);

        SysUserMenuSortController controller = new TestSysUserMenuSortController(sortService);

        assertEquals(vo, controller.getMenuSort().get(AjaxResult.DATA_TAG));
        assertEquals(vo, controller.saveMenuSort(request).get(AjaxResult.DATA_TAG));
        assertEquals(vo, controller.resetMenuSort().get(AjaxResult.DATA_TAG));

        verify(sortService).selectUserMenuSort(42L);
        verify(sortService).saveUserMenuSort(42L, request, "engineer");
        verify(sortService).resetUserMenuSort(42L);
    }

    @Test
    void loginGetRoutersAppliesUserMenuSortAfterDynamicMenuMerge()
    {
        SysUser user = new SysUser(42L);
        user.setUserName("engineer");
        LoginUser loginUser = new LoginUser(42L, null, user, java.util.Set.of());
        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken(loginUser, null, List.of()));

        ISysMenuService menuService = mock(ISysMenuService.class);
        IWorkflowDynamicPermissionService dynamicService = mock(IWorkflowDynamicPermissionService.class);
        ISysUserMenuSortService sortService = mock(ISysUserMenuSortService.class);

        List<SysMenu> roleMenus = List.of(new SysMenu());
        List<SysMenu> mergedMenus = List.of(new SysMenu());
        List<SysMenu> sortedMenus = List.of(new SysMenu());
        List<RouterVo> routers = List.of(new RouterVo());

        when(menuService.selectMenuTreeByUserId(42L)).thenReturn(roleMenus);
        when(dynamicService.mergeDynamicMenus(roleMenus, 42L)).thenReturn(mergedMenus);
        when(sortService.applyUserMenuSort(mergedMenus, 42L)).thenReturn(sortedMenus);
        when(menuService.buildMenus(sortedMenus)).thenReturn(routers);

        SysLoginController loginController = new SysLoginController();
        ReflectionTestUtils.setField(loginController, "menuService", menuService);
        ReflectionTestUtils.setField(loginController, "workflowDynamicPermissionService", dynamicService);
        ReflectionTestUtils.setField(loginController, "userMenuSortService", sortService);

        AjaxResult result = loginController.getRouters();

        assertEquals(routers, result.get(AjaxResult.DATA_TAG));
        InOrder order = inOrder(menuService, dynamicService, sortService);
        order.verify(menuService).selectMenuTreeByUserId(42L);
        order.verify(dynamicService).mergeDynamicMenus(roleMenus, 42L);
        order.verify(sortService).applyUserMenuSort(mergedMenus, 42L);
        order.verify(menuService).buildMenus(sortedMenus);
    }

    private static class TestSysUserMenuSortController extends SysUserMenuSortController
    {
        TestSysUserMenuSortController(ISysUserMenuSortService userMenuSortService)
        {
            super(userMenuSortService);
        }

        @Override
        public Long getUserId()
        {
            return 42L;
        }

        @Override
        public String getUsername()
        {
            return "engineer";
        }
    }
}
