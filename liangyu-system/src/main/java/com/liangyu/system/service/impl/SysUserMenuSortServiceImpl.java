package com.liangyu.system.service.impl;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import com.liangyu.common.constant.UserConstants;
import com.liangyu.common.core.domain.entity.SysMenu;
import com.liangyu.common.exception.ServiceException;
import com.liangyu.system.domain.SysUserMenuSortPreference;
import com.liangyu.system.domain.dto.SysUserMenuSortSaveRequest;
import com.liangyu.system.domain.vo.SysUserMenuSortNodeVo;
import com.liangyu.system.domain.vo.SysUserMenuSortVo;
import com.liangyu.system.mapper.SysUserMenuSortPreferenceMapper;
import com.liangyu.system.service.ISysMenuService;
import com.liangyu.system.service.ISysUserMenuSortService;
import com.liangyu.system.service.IWorkflowDynamicPermissionService;

/**
 * 用户个人菜单排序服务实现。
 *
 * 功能职责：
 *   1. 在 /getRouters 下发链路中，对已完成角色与动态流程鉴权的菜单树执行同级个人排序覆写；
 *   2. 提供个人设置页“菜单排序”所需的可见菜单树查询、同级校验稀疏保存与恢复系统默认能力。
 * 约束条件：
 *   - 菜单显隐、启停、目录归属与按钮权限完全由 sys_menu 与角色/流程权限决定，本服务仅做同级重排；
 *   - 排序读取异常时平稳回退系统默认顺序，避免阻塞登录和菜单加载。
 */
@Service
public class SysUserMenuSortServiceImpl implements ISysUserMenuSortService
{
    private static final Logger LOG = LoggerFactory.getLogger(SysUserMenuSortServiceImpl.class);

    private static final Long MENU_ROOT_ID = 0L;

    private static final String MENU_HIDDEN = "1";

    private static final Comparator<SysMenu> DEFAULT_MENU_COMPARATOR = Comparator
            .comparing(SysMenu::getOrderNum, Comparator.nullsLast(Integer::compareTo))
            .thenComparing(SysMenu::getMenuId, Comparator.nullsLast(Long::compareTo));

    private final SysUserMenuSortPreferenceMapper preferenceMapper;

    private final ISysMenuService menuService;

    private final IWorkflowDynamicPermissionService workflowDynamicPermissionService;

    public SysUserMenuSortServiceImpl(
            SysUserMenuSortPreferenceMapper preferenceMapper,
            ISysMenuService menuService,
            IWorkflowDynamicPermissionService workflowDynamicPermissionService)
    {
        this.preferenceMapper = preferenceMapper;
        this.menuService = menuService;
        this.workflowDynamicPermissionService = workflowDynamicPermissionService;
    }

    @Override
    public List<SysMenu> applyUserMenuSort(List<SysMenu> menus, Long userId)
    {
        if (menus == null || menus.isEmpty() || userId == null)
        {
            return menus;
        }
        try
        {
            List<SysUserMenuSortPreference> stored = preferenceMapper.selectByUserId(userId);
            if (stored == null || stored.isEmpty())
            {
                return menus;
            }
            Map<Long, SysUserMenuSortPreference> prefByMenuId = indexPreferences(stored);
            return sortMenuLevel(menus, MENU_ROOT_ID, prefByMenuId);
        }
        catch (Exception ex)
        {
            // getRouters 在登录与首屏必经链路上调用，排序读取异常时降级为系统默认顺序。
            LOG.warn("读取用户菜单排序偏好失败，已回退系统默认顺序，userId={}：{}", userId, ex.getMessage());
            return menus;
        }
    }

    @Override
    public SysUserMenuSortVo selectUserMenuSort(Long userId)
    {
        if (userId == null)
        {
            throw new ServiceException("未获取到当前登录用户信息，无法查询菜单排序");
        }
        List<SysMenu> visibleDefaultTree = selectVisibleSidebarMenuTree(userId);
        List<SysUserMenuSortPreference> stored = preferenceMapper.selectByUserId(userId);
        List<SysUserMenuSortPreference> safeStored = stored == null ? Collections.emptyList() : stored;
        return buildSortVo(visibleDefaultTree, safeStored);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public SysUserMenuSortVo saveUserMenuSort(Long userId, SysUserMenuSortSaveRequest request, String operator)
    {
        if (userId == null)
        {
            throw new ServiceException("未获取到当前登录用户信息，无法保存菜单排序");
        }
        if (request == null || request.getGroups() == null)
        {
            throw new ServiceException("菜单排序参数不能为空");
        }

        List<SysMenu> visibleDefaultTree = selectVisibleSidebarMenuTree(userId);
        Map<Long, SysMenu> authorizedById = new LinkedHashMap<>();
        Map<Long, List<SysMenu>> defaultSiblingsByParentId = new LinkedHashMap<>();
        indexVisibleTree(visibleDefaultTree, MENU_ROOT_ID, authorizedById, defaultSiblingsByParentId);

        String safeOperator = operator == null ? "" : operator.trim();
        Set<Long> seenParentIds = new HashSet<>();
        List<SysUserMenuSortPreference> toInsert = new ArrayList<>();

        for (SysUserMenuSortSaveRequest.GroupItem group : request.getGroups())
        {
            if (group == null || group.getParentId() == null)
            {
                throw new ServiceException("父菜单ID不能为空");
            }
            Long parentId = group.getParentId();
            if (!seenParentIds.add(parentId))
            {
                throw new ServiceException("菜单排序分组中存在重复的父目录");
            }
            List<SysMenu> defaultSiblings = defaultSiblingsByParentId.get(parentId);
            if (defaultSiblings == null)
            {
                throw new ServiceException("存在无权限或已失效的菜单目录，请刷新后重试");
            }
            List<Long> submittedIds = group.getMenuIds();
            if (submittedIds == null || submittedIds.isEmpty())
            {
                throw new ServiceException("同级菜单ID列表不能为空");
            }

            Set<Long> seenMenuIds = new HashSet<>();
            List<Long> effectiveIds = new ArrayList<>(defaultSiblings.size());
            for (Long menuId : submittedIds)
            {
                if (menuId == null)
                {
                    throw new ServiceException("菜单ID不能为空");
                }
                if (!seenMenuIds.add(menuId))
                {
                    throw new ServiceException("同级菜单排序中存在重复菜单项，请重新调整");
                }
                SysMenu actual = authorizedById.get(menuId);
                if (actual == null || !Objects.equals(normalizeParentId(actual.getParentId()), parentId))
                {
                    throw new ServiceException("存在无权限、已隐藏或跨目录的菜单项，请刷新页面后重试");
                }
                effectiveIds.add(menuId);
            }

            // 若保存期间后台新增或新授权了同级菜单，按系统默认顺序安全追加到本组末尾。
            for (SysMenu sibling : defaultSiblings)
            {
                if (seenMenuIds.add(sibling.getMenuId()))
                {
                    effectiveIds.add(sibling.getMenuId());
                }
            }

            List<Long> defaultIds = defaultSiblings.stream().map(SysMenu::getMenuId).toList();
            if (effectiveIds.equals(defaultIds))
            {
                // 与后台默认顺序完全一致的分组不落库，保持稀疏覆写，持续跟随系统默认。
                continue;
            }

            for (int i = 0; i < effectiveIds.size(); i++)
            {
                SysUserMenuSortPreference pref = new SysUserMenuSortPreference();
                pref.setUserId(userId);
                pref.setMenuId(effectiveIds.get(i));
                pref.setParentId(parentId);
                pref.setOrderNum(i + 1);
                pref.setCreateBy(safeOperator);
                pref.setCreateUserId(userId);
                pref.setUpdateBy(safeOperator);
                pref.setUpdateUserId(userId);
                toInsert.add(pref);
            }
        }

        preferenceMapper.deleteByUserId(userId);
        if (!toInsert.isEmpty())
        {
            preferenceMapper.batchInsert(toInsert);
        }
        return buildSortVo(visibleDefaultTree, toInsert);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public SysUserMenuSortVo resetUserMenuSort(Long userId)
    {
        if (userId == null)
        {
            throw new ServiceException("未获取到当前登录用户信息，无法恢复默认菜单排序");
        }
        preferenceMapper.deleteByUserId(userId);
        List<SysMenu> visibleDefaultTree = selectVisibleSidebarMenuTree(userId);
        return buildSortVo(visibleDefaultTree, Collections.emptyList());
    }

    private List<SysMenu> selectVisibleSidebarMenuTree(Long userId)
    {
        List<SysMenu> authorized = menuService.selectMenuTreeByUserId(userId);
        List<SysMenu> merged = workflowDynamicPermissionService.mergeDynamicMenus(authorized, userId);
        return filterVisibleSidebarMenus(merged);
    }

    private List<SysMenu> filterVisibleSidebarMenus(List<SysMenu> menus)
    {
        if (menus == null || menus.isEmpty())
        {
            return Collections.emptyList();
        }
        List<SysMenu> visible = new ArrayList<>();
        for (SysMenu menu : menus)
        {
            if (menu == null || MENU_HIDDEN.equals(menu.getVisible()))
            {
                continue;
            }
            if (UserConstants.TYPE_DIR.equals(menu.getMenuType()))
            {
                List<SysMenu> visibleChildren = filterVisibleSidebarMenus(menu.getChildren());
                if (visibleChildren.isEmpty())
                {
                    continue;
                }
                visible.add(copyMenuWithChildren(menu, visibleChildren));
            }
            else if (UserConstants.TYPE_MENU.equals(menu.getMenuType()))
            {
                visible.add(copyMenuWithChildren(menu, Collections.emptyList()));
            }
        }
        visible.sort(DEFAULT_MENU_COMPARATOR);
        return visible;
    }

    private SysMenu copyMenuWithChildren(SysMenu source, List<SysMenu> children)
    {
        SysMenu copy = new SysMenu();
        copy.setMenuId(source.getMenuId());
        copy.setParentId(normalizeParentId(source.getParentId()));
        copy.setMenuName(source.getMenuName());
        copy.setMenuType(source.getMenuType());
        copy.setIcon(source.getIcon());
        copy.setOrderNum(source.getOrderNum());
        copy.setVisible(source.getVisible());
        copy.setStatus(source.getStatus());
        copy.setPath(source.getPath());
        copy.setComponent(source.getComponent());
        copy.setPerms(source.getPerms());
        copy.setChildren(new ArrayList<>(children));
        return copy;
    }

    private void indexVisibleTree(
            List<SysMenu> nodes,
            Long parentId,
            Map<Long, SysMenu> authorizedById,
            Map<Long, List<SysMenu>> defaultSiblingsByParentId)
    {
        if (nodes == null || nodes.isEmpty())
        {
            return;
        }
        defaultSiblingsByParentId.put(parentId, nodes);
        for (SysMenu node : nodes)
        {
            authorizedById.put(node.getMenuId(), node);
            if (node.getChildren() != null && !node.getChildren().isEmpty())
            {
                indexVisibleTree(node.getChildren(), node.getMenuId(), authorizedById, defaultSiblingsByParentId);
            }
        }
    }

    private SysUserMenuSortVo buildSortVo(
            List<SysMenu> visibleDefaultTree,
            List<SysUserMenuSortPreference> storedPreferences)
    {
        Map<Long, SysUserMenuSortPreference> prefByMenuId = indexPreferences(storedPreferences);
        List<SysMenu> sortedTree = sortMenuLevel(visibleDefaultTree, MENU_ROOT_ID, prefByMenuId);

        SysUserMenuSortVo vo = new SysUserMenuSortVo();
        vo.setConfigured(!storedPreferences.isEmpty());
        vo.setMenus(toNodeVos(sortedTree, MENU_ROOT_ID, prefByMenuId));
        return vo;
    }

    private List<SysUserMenuSortNodeVo> toNodeVos(
            List<SysMenu> menus,
            Long expectedParentId,
            Map<Long, SysUserMenuSortPreference> prefByMenuId)
    {
        List<SysUserMenuSortNodeVo> result = new ArrayList<>(menus.size());
        for (SysMenu menu : menus)
        {
            SysUserMenuSortPreference pref = resolveValidPreference(menu, expectedParentId, prefByMenuId);
            SysUserMenuSortNodeVo nodeVo = new SysUserMenuSortNodeVo();
            nodeVo.setMenuId(menu.getMenuId());
            nodeVo.setParentId(normalizeParentId(menu.getParentId()));
            nodeVo.setMenuName(menu.getMenuName());
            nodeVo.setMenuType(menu.getMenuType());
            nodeVo.setIcon(menu.getIcon());
            nodeVo.setDefaultOrderNum(menu.getOrderNum());
            nodeVo.setCustomOrderNum(pref != null ? pref.getOrderNum() : null);
            nodeVo.setCustomized(pref != null);
            if (menu.getChildren() != null && !menu.getChildren().isEmpty())
            {
                nodeVo.setChildren(toNodeVos(menu.getChildren(), menu.getMenuId(), prefByMenuId));
            }
            else
            {
                nodeVo.setChildren(Collections.emptyList());
            }
            result.add(nodeVo);
        }
        return result;
    }

    private List<SysMenu> sortMenuLevel(
            List<SysMenu> menus,
            Long expectedParentId,
            Map<Long, SysUserMenuSortPreference> prefByMenuId)
    {
        if (menus == null || menus.isEmpty())
        {
            return menus;
        }
        List<SysMenu> sorted = new ArrayList<>(menus);
        sorted.sort((left, right) -> compareMenus(left, right, expectedParentId, prefByMenuId));
        for (SysMenu menu : sorted)
        {
            if (menu.getChildren() != null && !menu.getChildren().isEmpty())
            {
                menu.setChildren(sortMenuLevel(menu.getChildren(), menu.getMenuId(), prefByMenuId));
            }
        }
        return sorted;
    }

    private int compareMenus(
            SysMenu left,
            SysMenu right,
            Long expectedParentId,
            Map<Long, SysUserMenuSortPreference> prefByMenuId)
    {
        SysUserMenuSortPreference leftPref = resolveValidPreference(left, expectedParentId, prefByMenuId);
        SysUserMenuSortPreference rightPref = resolveValidPreference(right, expectedParentId, prefByMenuId);
        boolean leftCustom = leftPref != null;
        boolean rightCustom = rightPref != null;
        if (leftCustom != rightCustom)
        {
            return leftCustom ? -1 : 1;
        }
        if (leftCustom)
        {
            int byCustom = Integer.compare(leftPref.getOrderNum(), rightPref.getOrderNum());
            if (byCustom != 0)
            {
                return byCustom;
            }
        }
        return DEFAULT_MENU_COMPARATOR.compare(left, right);
    }

    private SysUserMenuSortPreference resolveValidPreference(
            SysMenu menu,
            Long expectedParentId,
            Map<Long, SysUserMenuSortPreference> prefByMenuId)
    {
        if (menu == null || menu.getMenuId() == null)
        {
            return null;
        }
        SysUserMenuSortPreference pref = prefByMenuId.get(menu.getMenuId());
        if (pref == null || pref.getOrderNum() == null)
        {
            return null;
        }
        // 仅当菜单仍归属保存时的同一父目录时才应用个人顺序；管理员跨目录调整后自动回退新目录默认顺序。
        if (!Objects.equals(normalizeParentId(pref.getParentId()), expectedParentId))
        {
            return null;
        }
        return pref;
    }

    private Map<Long, SysUserMenuSortPreference> indexPreferences(List<SysUserMenuSortPreference> stored)
    {
        if (stored == null || stored.isEmpty())
        {
            return Collections.emptyMap();
        }
        Map<Long, SysUserMenuSortPreference> map = new LinkedHashMap<>();
        for (SysUserMenuSortPreference item : stored)
        {
            if (item != null && item.getMenuId() != null)
            {
                map.put(item.getMenuId(), item);
            }
        }
        return map;
    }

    private Long normalizeParentId(Long parentId)
    {
        return parentId == null ? MENU_ROOT_ID : parentId;
    }
}
