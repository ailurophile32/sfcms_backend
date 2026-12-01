package com.liangyu.system.service.impl;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import com.liangyu.common.core.domain.entity.SysMenu;
import com.liangyu.common.exception.ServiceException;
import com.liangyu.system.domain.SysUserMenuSortPreference;
import com.liangyu.system.domain.dto.SysUserMenuSortSaveRequest;
import com.liangyu.system.domain.vo.SysUserMenuSortVo;
import com.liangyu.system.mapper.SysUserMenuSortPreferenceMapper;
import com.liangyu.system.service.ISysMenuService;
import com.liangyu.system.service.IWorkflowDynamicPermissionService;

/**
 * 用户个人菜单排序服务核心规则单元测试。
 */
class SysUserMenuSortServiceImplTest
{
    private SysUserMenuSortPreferenceMapper preferenceMapper;

    private ISysMenuService menuService;

    private IWorkflowDynamicPermissionService dynamicPermissionService;

    private SysUserMenuSortServiceImpl service;

    @BeforeEach
    void setUp()
    {
        preferenceMapper = mock(SysUserMenuSortPreferenceMapper.class);
        menuService = mock(ISysMenuService.class);
        dynamicPermissionService = mock(IWorkflowDynamicPermissionService.class);
        service = new SysUserMenuSortServiceImpl(preferenceMapper, menuService, dynamicPermissionService);
    }

    @Test
    void applyUserMenuSortOrdersRootAndDirectorySiblingsAndAppendsNewMenus()
    {
        List<SysMenu> tree = sampleAuthorizedTree();
        when(preferenceMapper.selectByUserId(10L)).thenReturn(List.of(
                pref(10L, 157L, 0L, 1),
                pref(10L, 141L, 0L, 2),
                // 已无权限的历史偏好行应被静默忽略，绝不补出菜单
                pref(10L, 999L, 0L, 3),
                // 子目录内自定义排序
                pref(10L, 144L, 143L, 1),
                pref(10L, 154L, 143L, 2)));

        List<SysMenu> sorted = service.applyUserMenuSort(tree, 10L);

        // 157、141 按个人排序居前；未配置的新/其余一级菜单 153、143 按系统默认顺序追加在后
        assertEquals(List.of(157L, 141L, 153L, 143L), sorted.stream().map(SysMenu::getMenuId).toList());
        SysMenu basicDir = sorted.get(3);
        assertEquals(List.of(144L, 154L), basicDir.getChildren().stream().map(SysMenu::getMenuId).toList());
    }

    @Test
    void applyUserMenuSortIgnoresStaleParentIdAfterAdminMovedMenu()
    {
        SysMenu movedChild = menu(154L, 143L, "监造协议", "C", 2, "0");
        SysMenu existingChild = menu(144L, 143L, "见证点模板", "C", 1, "0");
        SysMenu dir = dir(143L, 0L, "基础设置", 1, "0", List.of(existingChild, movedChild));

        // 154 以前在根目录(parent_id=0)排第1，后来被管理员挪入目录 143
        when(preferenceMapper.selectByUserId(10L)).thenReturn(List.of(pref(10L, 154L, 0L, 1)));

        List<SysMenu> sorted = service.applyUserMenuSort(List.of(dir), 10L);

        assertEquals(List.of(144L, 154L), sorted.get(0).getChildren().stream().map(SysMenu::getMenuId).toList());
    }

    @Test
    void applyUserMenuSortDegradesGracefullyWhenMapperThrows()
    {
        List<SysMenu> tree = sampleAuthorizedTree();
        when(preferenceMapper.selectByUserId(10L)).thenThrow(new RuntimeException("db unavailable"));

        List<SysMenu> result = service.applyUserMenuSort(tree, 10L);

        assertEquals(List.of(141L, 153L, 157L, 143L), result.stream().map(SysMenu::getMenuId).toList());
    }

    @Test
    void selectUserMenuSortExcludesHiddenMenusAndEmptyDirectories()
    {
        SysMenu visiblePage = menu(141L, 0L, "个人工作台", "C", 1, "0");
        SysMenu hiddenPage = menu(199L, 0L, "隐藏内部页", "C", 2, "1");
        SysMenu hiddenChild = menu(201L, 200L, "隐藏子页", "C", 1, "1");
        SysMenu emptyAfterFilterDir = dir(200L, 0L, "全隐藏目录", 3, "0", List.of(hiddenChild));
        List<SysMenu> raw = List.of(visiblePage, hiddenPage, emptyAfterFilterDir);

        when(menuService.selectMenuTreeByUserId(7L)).thenReturn(raw);
        when(dynamicPermissionService.mergeDynamicMenus(raw, 7L)).thenReturn(raw);
        when(preferenceMapper.selectByUserId(7L)).thenReturn(List.of());

        SysUserMenuSortVo vo = service.selectUserMenuSort(7L);

        assertFalse(vo.isConfigured());
        assertEquals(1, vo.getMenus().size());
        assertEquals(141L, vo.getMenus().get(0).getMenuId());
        assertNull(vo.getMenus().get(0).getCustomOrderNum());
    }

    @Test
    @SuppressWarnings("unchecked")
    void saveUserMenuSortPersistsOnlyChangedParentGroupsSparsely()
    {
        List<SysMenu> raw = sampleAuthorizedTree();
        when(menuService.selectMenuTreeByUserId(7L)).thenReturn(raw);
        when(dynamicPermissionService.mergeDynamicMenus(raw, 7L)).thenReturn(raw);

        // 一级菜单保持默认顺序 [141, 153, 157, 143]，仅调整目录 143 内部顺序为 [144, 154]
        SysUserMenuSortSaveRequest request = new SysUserMenuSortSaveRequest();
        request.setGroups(List.of(
                group(0L, List.of(141L, 153L, 157L, 143L)),
                group(143L, List.of(144L, 154L))));

        SysUserMenuSortVo vo = service.saveUserMenuSort(7L, request, "tester");

        verify(preferenceMapper).deleteByUserId(7L);
        ArgumentCaptor<List<SysUserMenuSortPreference>> captor = ArgumentCaptor.forClass(List.class);
        verify(preferenceMapper).batchInsert(captor.capture());

        List<SysUserMenuSortPreference> inserted = captor.getValue();
        assertEquals(2, inserted.size());
        assertEquals(144L, inserted.get(0).getMenuId());
        assertEquals(143L, inserted.get(0).getParentId());
        assertEquals(1, inserted.get(0).getOrderNum());
        assertEquals("tester", inserted.get(0).getCreateBy());
        assertEquals(7L, inserted.get(0).getCreateUserId());
        assertEquals(154L, inserted.get(1).getMenuId());
        assertEquals(2, inserted.get(1).getOrderNum());

        assertTrue(vo.isConfigured());
        assertFalse(vo.getMenus().get(0).isCustomized());
        assertTrue(vo.getMenus().get(3).getChildren().get(0).isCustomized());
        assertEquals(144L, vo.getMenus().get(3).getChildren().get(0).getMenuId());
    }

    @Test
    void saveUserMenuSortClearsPreferencesWhenOrderMatchesSystemDefault()
    {
        List<SysMenu> raw = sampleAuthorizedTree();
        when(menuService.selectMenuTreeByUserId(7L)).thenReturn(raw);
        when(dynamicPermissionService.mergeDynamicMenus(raw, 7L)).thenReturn(raw);

        SysUserMenuSortSaveRequest request = new SysUserMenuSortSaveRequest();
        request.setGroups(List.of(group(0L, List.of(141L, 153L, 157L, 143L))));

        SysUserMenuSortVo vo = service.saveUserMenuSort(7L, request, "tester");

        verify(preferenceMapper).deleteByUserId(7L);
        verify(preferenceMapper, never()).batchInsert(anyList());
        assertFalse(vo.isConfigured());
    }

    @Test
    void saveUserMenuSortRejectsUnauthorizedHiddenCrossDirectoryAndDuplicateMenus()
    {
        List<SysMenu> raw = sampleAuthorizedTree();
        when(menuService.selectMenuTreeByUserId(7L)).thenReturn(raw);
        when(dynamicPermissionService.mergeDynamicMenus(raw, 7L)).thenReturn(raw);

        // 1. 越权菜单 ID
        SysUserMenuSortSaveRequest unauthorized = new SysUserMenuSortSaveRequest();
        unauthorized.setGroups(List.of(group(0L, List.of(141L, 888L))));
        assertThrows(ServiceException.class, () -> service.saveUserMenuSort(7L, unauthorized, "tester"));

        // 2. 跨目录提交（把目录 143 下的子菜单 154 提交到根分组 0）
        SysUserMenuSortSaveRequest crossDir = new SysUserMenuSortSaveRequest();
        crossDir.setGroups(List.of(group(0L, List.of(141L, 154L))));
        assertThrows(ServiceException.class, () -> service.saveUserMenuSort(7L, crossDir, "tester"));

        // 3. 重复菜单 ID
        SysUserMenuSortSaveRequest dupMenu = new SysUserMenuSortSaveRequest();
        dupMenu.setGroups(List.of(group(0L, List.of(141L, 141L))));
        assertThrows(ServiceException.class, () -> service.saveUserMenuSort(7L, dupMenu, "tester"));

        // 4. 重复父目录分组
        SysUserMenuSortSaveRequest dupParent = new SysUserMenuSortSaveRequest();
        dupParent.setGroups(List.of(group(0L, List.of(141L)), group(0L, List.of(153L))));
        assertThrows(ServiceException.class, () -> service.saveUserMenuSort(7L, dupParent, "tester"));

        verify(preferenceMapper, never()).deleteByUserId(eq(7L));
        verify(preferenceMapper, never()).batchInsert(anyList());
    }

    @Test
    void resetUserMenuSortDeletesUserRowsAndReturnsDefaultOrder()
    {
        List<SysMenu> raw = sampleAuthorizedTree();
        when(menuService.selectMenuTreeByUserId(7L)).thenReturn(raw);
        when(dynamicPermissionService.mergeDynamicMenus(raw, 7L)).thenReturn(raw);

        SysUserMenuSortVo vo = service.resetUserMenuSort(7L);

        verify(preferenceMapper).deleteByUserId(7L);
        assertFalse(vo.isConfigured());
        assertEquals(List.of(141L, 153L, 157L, 143L), vo.getMenus().stream().map(n -> n.getMenuId()).toList());
    }

    private List<SysMenu> sampleAuthorizedTree()
    {
        SysMenu m141 = menu(141L, 0L, "个人工作台", "C", 1, "0");
        SysMenu m153 = menu(153L, 0L, "核电质量计划", "C", 3, "0");
        SysMenu m157 = menu(157L, 0L, "见证通知", "C", 6, "0");
        SysMenu c154 = menu(154L, 143L, "监造协议", "C", 1, "0");
        SysMenu c144 = menu(144L, 143L, "见证点模板", "C", 2, "0");
        SysMenu d143 = dir(143L, 0L, "基础设置", 9, "0", List.of(c154, c144));
        return new ArrayList<>(List.of(m141, m153, m157, d143));
    }

    private SysMenu menu(Long id, Long parentId, String name, String type, int orderNum, String visible)
    {
        SysMenu menu = new SysMenu();
        menu.setMenuId(id);
        menu.setParentId(parentId);
        menu.setMenuName(name);
        menu.setMenuType(type);
        menu.setOrderNum(orderNum);
        menu.setVisible(visible);
        menu.setStatus("0");
        menu.setChildren(new ArrayList<>());
        return menu;
    }

    private SysMenu dir(Long id, Long parentId, String name, int orderNum, String visible, List<SysMenu> children)
    {
        SysMenu dir = menu(id, parentId, name, "M", orderNum, visible);
        dir.setChildren(new ArrayList<>(children));
        return dir;
    }

    private SysUserMenuSortPreference pref(Long userId, Long menuId, Long parentId, int orderNum)
    {
        SysUserMenuSortPreference item = new SysUserMenuSortPreference();
        item.setUserId(userId);
        item.setMenuId(menuId);
        item.setParentId(parentId);
        item.setOrderNum(orderNum);
        return item;
    }

    private SysUserMenuSortSaveRequest.GroupItem group(Long parentId, List<Long> menuIds)
    {
        SysUserMenuSortSaveRequest.GroupItem item = new SysUserMenuSortSaveRequest.GroupItem();
        item.setParentId(parentId);
        item.setMenuIds(menuIds);
        return item;
    }
}
