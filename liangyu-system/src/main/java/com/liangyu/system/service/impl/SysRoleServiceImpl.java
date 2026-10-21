package com.liangyu.system.service.impl;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.Date;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Validator;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import com.liangyu.common.annotation.DataScope;
import com.liangyu.common.constant.Constants;
import com.liangyu.common.constant.HttpStatus;
import com.liangyu.common.constant.UserConstants;
import com.liangyu.common.core.domain.entity.SysRole;
import com.liangyu.common.exception.ServiceException;
import com.liangyu.common.utils.DateUtils;
import com.liangyu.common.utils.SecurityUtils;
import com.liangyu.common.utils.StringUtils;
import com.liangyu.common.utils.bean.BeanValidators;
import com.liangyu.common.utils.poi.CurrentViewExcelExporter;
import com.liangyu.common.utils.spring.SpringUtils;
import com.liangyu.system.domain.SysRoleDept;
import com.liangyu.system.domain.SysRoleMenu;
import com.liangyu.system.domain.SysUserRole;
import com.liangyu.system.domain.vo.CurrentViewExportScope;
import com.liangyu.system.domain.vo.ExportViewColumn;
import com.liangyu.system.domain.vo.SysRoleCurrentViewExportRequest;
import com.liangyu.system.mapper.SysRoleDeptMapper;
import com.liangyu.system.mapper.SysRoleMapper;
import com.liangyu.system.mapper.SysRoleMenuMapper;
import com.liangyu.system.mapper.SysUserRoleMapper;
import com.liangyu.system.service.ISysMenuService;
import com.liangyu.system.service.ISysRoleService;
import com.liangyu.system.utils.OptionSearchUtils;

/**
 * 角色 业务层处理
 * 
 * @author liangyu
 */
@Service
public class SysRoleServiceImpl implements ISysRoleService
{
    private static final Logger log = LoggerFactory.getLogger(SysRoleServiceImpl.class);

    @Autowired
    private CurrentViewExportColumnTitleResolver currentViewExportColumnTitleResolver;

    @Autowired
    private SysRoleMapper roleMapper;

    @Autowired
    private SysRoleMenuMapper roleMenuMapper;

    @Autowired
    private SysUserRoleMapper userRoleMapper;

    @Autowired
    private SysRoleDeptMapper roleDeptMapper;

    @Autowired
    private ISysMenuService menuService;

    @Autowired
    protected Validator validator;

    /**
     * 根据条件分页查询角色数据
     * 
     * @param role 角色信息
     * @return 角色数据集合信息
     */
    @Override
    @DataScope(deptAlias = "d")
    public List<SysRole> selectRoleList(SysRole role)
    {
        return roleMapper.selectRoleList(role);
    }

    /**
     * 按角色管理当前可见列导出全部匹配或所选角色。
     *
     * @param query 数据权限和数据库筛选载体，必须作为首个参数供 DataScope 注入
     * @param response HTTP响应
     * @param request 当前视图、范围、筛选和排序参数
     */
    @Override
    @DataScope(deptAlias = "d")
    public void exportCurrentView(SysRole query, HttpServletResponse response,
            SysRoleCurrentViewExportRequest request)
    {
        validateCurrentViewRequest(request);
        List<CurrentViewExcelExporter.Column<SysRole>> columns = resolveCurrentViewColumns(
            request.getView().getColumns(), currentViewRegistry());
        columns = currentViewExportColumnTitleResolver.resolve(
            request.getView().getTableName(), columns);
        List<SysRole> rows = resolveCurrentViewRoles(query, request);
        if (rows.isEmpty())
        {
            throw badRequest(CurrentViewExportScope.ALL.equals(request.getScope())
                ? "当前筛选条件下没有可导出的角色" : "请选择要导出的角色");
        }
        CurrentViewExcelExporter.export(response, rows, columns, "角色管理当前列表", "角色管理当前列表.xlsx");
    }

    /** 校验角色管理当前视图的结构、表格标识和排序参数。 */
    private void validateCurrentViewRequest(SysRoleCurrentViewExportRequest request)
    {
        if (request == null)
        {
            throw badRequest("导出参数不能为空");
        }
        request.assertNoUnknownFields();
        if (request.getScope() == null)
        {
            throw badRequest("导出范围必须为 ALL 或 SELECTED");
        }
        if (request.getView() == null || StringUtils.isEmpty(trimToNull(request.getView().getTableName())))
        {
            throw badRequest("当前视图表格标识不能为空");
        }
        if (!"system-role".equals(request.getView().getTableName().trim()))
        {
            throw badRequest("当前接口不支持表格标识：" + request.getView().getTableName());
        }
        if (request.getView().getColumns() == null || request.getView().getColumns().isEmpty())
        {
            throw badRequest("当前视图至少保留一个可导出业务列");
        }
        if (StringUtils.isEmpty(trimToNull(request.getOrderByColumn()))
                && StringUtils.isNotEmpty(trimToNull(request.getIsAsc())))
        {
            throw badRequest("排序方向必须与排序字段同时提交");
        }
    }

    /** 按全部或所选范围批量查询角色，并应用当前显式排序。 */
    private List<SysRole> resolveCurrentViewRoles(SysRole query, SysRoleCurrentViewExportRequest request)
    {
        SysRole effectiveQuery = query == null ? new SysRole() : query;
        List<Long> selectedIds = List.of();
        if (CurrentViewExportScope.SELECTED.equals(request.getScope()))
        {
            selectedIds = normalizeSelectedRoleIds(request.getRoleIds());
            effectiveQuery.getParams().put("exportRoleIds", selectedIds);
        }
        else
        {
            effectiveQuery.setRoleName(trimToNull(request.getRoleName()));
            effectiveQuery.setStatus(trimToNull(request.getStatus()));
            effectiveQuery.setFilter(trimToNull(request.getFilter()));
        }

        List<SysRole> roles = new ArrayList<>(roleMapper.selectRoleList(effectiveQuery));
        if (CurrentViewExportScope.SELECTED.equals(request.getScope()))
        {
            Map<Long, SysRole> rolesById = roles.stream().collect(Collectors.toMap(SysRole::getRoleId,
                Function.identity(), (left, right) -> left, LinkedHashMap::new));
            roles = new ArrayList<>();
            for (Long roleId : selectedIds)
            {
                SysRole role = rolesById.get(roleId);
                if (role == null)
                {
                    throw badRequest("角色ID " + roleId + " 不存在、已删除或无权访问");
                }
                roles.add(role);
            }
        }
        if (StringUtils.isNotEmpty(trimToNull(request.getOrderByColumn())))
        {
            roles.sort(currentViewComparator(request.getOrderByColumn().trim(), request.getIsAsc()));
        }
        return roles;
    }

    /** 校验所选角色 ID，任一非法或重复值都会终止整次导出。 */
    private List<Long> normalizeSelectedRoleIds(List<Long> roleIds)
    {
        if (roleIds == null || roleIds.isEmpty())
        {
            throw badRequest("请选择要导出的角色");
        }
        LinkedHashSet<Long> normalized = new LinkedHashSet<>();
        for (Long roleId : roleIds)
        {
            if (roleId == null || roleId <= 0)
            {
                throw badRequest("角色ID必须为正整数");
            }
            if (!normalized.add(roleId))
            {
                throw badRequest("角色ID存在重复值：" + roleId);
            }
        }
        return new ArrayList<>(normalized);
    }

    /** 注册角色管理页面允许导出的五个业务列及其页面显示值。 */
    private Map<String, CurrentViewExcelExporter.Column<SysRole>> currentViewRegistry()
    {
        Map<String, CurrentViewExcelExporter.Column<SysRole>> registry = new LinkedHashMap<>();
        registry.put("roleName", registeredColumn("roleName", "角色名称", 180, SysRole::getRoleName));
        registry.put("userCount", registeredColumn("userCount", "关联用户", 120,
            role -> String.valueOf(role.getUserCount() == null ? 0 : role.getUserCount()) + " 人"));
        registry.put("remark", registeredColumn("remark", "描述", 240, SysRole::getRemark));
        registry.put("updateTime", registeredColumn("updateTime", "更新时间", 170, this::formatRoleTime));
        registry.put("status", registeredColumn("status", "状态", 120, role -> statusLabel(role.getStatus())));
        registry.put("roleSort", registeredColumn("roleSort", "角色排序", 110, SysRole::getRoleSort));
        registry.put("createTime", registeredColumn("createTime", "创建时间", 180, SysRole::getCreateTime));
        return registry;
    }

    /** 创建一个代码注册的角色管理当前视图导出列。 */
    private <T> CurrentViewExcelExporter.Column<T> registeredColumn(String key, String title, int width,
            Function<T, Object> extractor)
    {
        return new CurrentViewExcelExporter.Column<>(key, title, width, extractor);
    }

    /** 按前端最终列顺序解析白名单列，并校验重复列和列宽。 */
    private <T> List<CurrentViewExcelExporter.Column<T>> resolveCurrentViewColumns(
            List<ExportViewColumn> requested, Map<String, CurrentViewExcelExporter.Column<T>> registry)
    {
        List<CurrentViewExcelExporter.Column<T>> resolved = new ArrayList<>();
        Set<String> seen = new HashSet<>();
        for (ExportViewColumn requestColumn : requested)
        {
            if (requestColumn == null || StringUtils.isEmpty(trimToNull(requestColumn.getColumnKey())))
            {
                throw badRequest("当前视图存在空列标识");
            }
            String columnKey = requestColumn.getColumnKey().trim();
            if (!seen.add(columnKey))
            {
                throw badRequest("当前视图存在重复列：" + columnKey);
            }
            CurrentViewExcelExporter.Column<T> registered = registry.get(columnKey);
            if (registered == null)
            {
                throw badRequest("当前视图包含未注册或不可导出的列：" + columnKey);
            }
            Integer requestedWidth = requestColumn.getWidth();
            if (requestedWidth != null && (requestedWidth < 80 || requestedWidth > 2000))
            {
                throw badRequest("列宽必须在80到2000像素之间：" + columnKey);
            }
            int width = requestedWidth == null ? registered.width() : requestedWidth;
            resolved.add(new CurrentViewExcelExporter.Column<>(registered.key(), registered.title(), width,
                registered.valueExtractor()));
        }
        return resolved;
    }

    /** 按角色列表排序白名单构造稳定排序，并确保升降序均保持空值后置。 */
    private Comparator<SysRole> currentViewComparator(String orderByColumn, String isAsc)
    {
        boolean descending = "descending".equalsIgnoreCase(isAsc);
        if (StringUtils.isNotEmpty(trimToNull(isAsc)) && !descending
                && !"ascending".equalsIgnoreCase(isAsc))
        {
            throw badRequest("当前列表不支持排序方向：" + isAsc);
        }
        Comparator<SysRole> comparator = switch (orderByColumn)
        {
            case "roleName" -> stringComparator(SysRole::getRoleName, descending);
            case "userCount" -> Comparator.comparing(SysRole::getUserCount,
                nullableValueComparator(descending));
            case "remark" -> stringComparator(SysRole::getRemark, descending);
            case "updateTime" -> Comparator.comparing(this::effectiveRoleTime,
                nullableValueComparator(descending));
            case "status" -> stringComparator(SysRole::getStatus, descending);
            default -> throw badRequest("当前列表不支持排序字段：" + orderByColumn);
        };
        return comparator.thenComparing(SysRole::getRoleId, Comparator.nullsLast(Long::compareTo));
    }

    /** 创建升降序均空值后置的字段比较器。 */
    private <T extends Comparable<? super T>> Comparator<T> nullableValueComparator(boolean descending)
    {
        Comparator<T> comparator = Comparator.naturalOrder();
        return Comparator.nullsLast(descending ? comparator.reversed() : comparator);
    }

    /** 创建空值后置的字符串字段比较器。 */
    private Comparator<SysRole> stringComparator(Function<SysRole, String> extractor, boolean descending)
    {
        return Comparator.comparing(extractor, nullableValueComparator(descending));
    }

    /** 返回页面显示使用的更新时间，缺少更新时间时回退创建时间。 */
    private Date effectiveRoleTime(SysRole role)
    {
        return role.getUpdateTime() == null ? role.getCreateTime() : role.getUpdateTime();
    }

    /** 将角色时间转换为页面格式，无时间时显示占位符。 */
    private String formatRoleTime(SysRole role)
    {
        Date value = effectiveRoleTime(role);
        return value == null ? "-" : DateUtils.parseDateToStr("yyyy-MM-dd HH:mm:ss", value);
    }

    /** 将角色状态编码转换为页面文本，未知历史值原样保留。 */
    private String statusLabel(String value)
    {
        return value == null || "0".equals(value) ? "启用" : "停用";
    }

    /** 清理查询文本两端空白，空文本不下传数据库。 */
    private String trimToNull(String value)
    {
        if (value == null)
        {
            return null;
        }
        String trimmed = value.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }

    /** 创建统一的 HTTP 400 业务异常。 */
    private ServiceException badRequest(String message)
    {
        return new ServiceException(message, HttpStatus.BAD_REQUEST);
    }

    /**
     * 查询远程下拉候选角色，并把已选角色补回候选池。
     */
    @Override
    @DataScope(deptAlias = "d")
    public List<SysRole> selectRoleOptions(SysRole role, String ids, Integer pageNum, Integer pageSize)
    {
        role.setFilter(OptionSearchUtils.normalizeKeyword(role.getFilter()));
        role.getParams().put("optionPageSize", OptionSearchUtils.normalizePageSize(pageSize));
        role.getParams().put("optionOffset", OptionSearchUtils.pageOffset(pageNum, pageSize));
        List<SysRole> matches = roleMapper.selectRoleOptionMatches(role);
        List<Long> roleIds = OptionSearchUtils.parseIds(ids);
        if (roleIds.isEmpty())
        {
            return matches;
        }
        return mergeRoles(matches, roleMapper.selectRoleOptionsByIds(role, roleIds));
    }

    private List<SysRole> mergeRoles(List<SysRole> matches, List<SysRole> selected)
    {
        LinkedHashMap<Long, SysRole> merged = new LinkedHashMap<>();
        for (SysRole role : matches)
        {
            merged.put(role.getRoleId(), role);
        }
        for (SysRole role : selected)
        {
            merged.putIfAbsent(role.getRoleId(), role);
        }
        return new ArrayList<>(merged.values());
    }

    /**
     * 根据用户ID查询角色
     * 
     * @param userId 用户ID
     * @return 角色列表
     */
    @Override
    public List<SysRole> selectRolesByUserId(Long userId)
    {
        List<SysRole> userRoles = roleMapper.selectRolePermissionByUserId(userId);
        List<SysRole> roles = selectRoleAll();
        for (SysRole role : roles)
        {
            for (SysRole userRole : userRoles)
            {
                if (role.getRoleId().longValue() == userRole.getRoleId().longValue())
                {
                    role.setFlag(true);
                    break;
                }
            }
        }
        return roles;
    }

    /**
     * 根据用户ID查询权限
     * 
     * @param userId 用户ID
     * @return 权限列表
     */
    @Override
    public Set<String> selectRolePermissionByUserId(Long userId)
    {
        List<SysRole> perms = roleMapper.selectRolePermissionByUserId(userId);
        Set<String> permsSet = new HashSet<>();
        for (SysRole perm : perms)
        {
            if (StringUtils.isNotNull(perm))
            {
                permsSet.addAll(Arrays.asList(perm.getRoleKey().trim().split(",")));
            }
        }
        return permsSet;
    }

    /**
     * 查询所有角色
     * 
     * @return 角色列表
     */
    @Override
    public List<SysRole> selectRoleAll()
    {
        return SpringUtils.getAopProxy(this).selectRoleList(new SysRole());
    }

    /**
     * 根据用户ID获取角色选择框列表
     * 
     * @param userId 用户ID
     * @return 选中角色ID列表
     */
    @Override
    public List<Long> selectRoleListByUserId(Long userId)
    {
        return roleMapper.selectRoleListByUserId(userId);
    }

    /**
     * 通过角色ID查询角色
     * 
     * @param roleId 角色ID
     * @return 角色对象信息
     */
    @Override
    public SysRole selectRoleById(Long roleId)
    {
        return roleMapper.selectRoleById(roleId);
    }

    @Override
    public SysRole selectRoleByRoleKey(String roleKey)
    {
        return roleMapper.checkRoleKeyUnique(roleKey);
    }

    /**
     * 校验角色名称是否唯一
     * 
     * @param role 角色信息
     * @return 结果
     */
    @Override
    public boolean checkRoleNameUnique(SysRole role)
    {
        Long roleId = StringUtils.isNull(role.getRoleId()) ? -1L : role.getRoleId();
        SysRole info = roleMapper.checkRoleNameUnique(role.getRoleName());
        if (StringUtils.isNotNull(info) && info.getRoleId().longValue() != roleId.longValue())
        {
            return UserConstants.NOT_UNIQUE;
        }
        return UserConstants.UNIQUE;
    }

    /**
     * 校验角色权限是否唯一
     * 
     * @param role 角色信息
     * @return 结果
     */
    @Override
    public boolean checkRoleKeyUnique(SysRole role)
    {
        Long roleId = StringUtils.isNull(role.getRoleId()) ? -1L : role.getRoleId();
        SysRole info = roleMapper.checkRoleKeyUnique(role.getRoleKey());
        if (StringUtils.isNotNull(info) && info.getRoleId().longValue() != roleId.longValue())
        {
            return UserConstants.NOT_UNIQUE;
        }
        return UserConstants.UNIQUE;
    }

    /**
     * 校验角色是否允许操作
     * 
     * @param role 角色信息
     */
    @Override
    public void checkRoleAllowed(SysRole role)
    {
        if (StringUtils.isNotNull(role.getRoleId()) && role.isAdmin())
        {
            throw new ServiceException("不允许操作超级管理员角色");
        }
    }

    /**
     * 校验角色是否有数据权限
     * 
     * @param roleIds 角色id
     */
    @Override
    public void checkRoleDataScope(Long... roleIds)
    {
        if (!SecurityUtils.isAdmin())
        {
            for (Long roleId : roleIds)
            {
                SysRole role = new SysRole();
                role.setRoleId(roleId);
                List<SysRole> roles = SpringUtils.getAopProxy(this).selectRoleList(role);
                if (StringUtils.isEmpty(roles))
                {
                    throw new ServiceException("没有权限访问角色数据！");
                }
            }
        }
    }

    /**
     * 通过角色ID查询角色使用数量
     * 
     * @param roleId 角色ID
     * @return 结果
     */
    @Override
    public int countUserRoleByRoleId(Long roleId)
    {
        return userRoleMapper.countUserRoleByRoleId(roleId);
    }

    /**
     * 新增保存角色信息
     * 
     * @param role 角色信息
     * @return 结果
     */
    @Override
    @Transactional
    public int insertRole(SysRole role)
    {
        constrainRoleMenuIds(role, false);
        if (StringUtils.isEmpty(role.getDataScope()))
        {
            role.setDataScope(Constants.Dept.DATA_SCOPE_ALL);
        }
        // 新增角色信息
        roleMapper.insertRole(role);
        return insertRoleMenu(role);
    }

    /**
     * 导入角色数据
     *
     * @param roleList 角色数据列表
     * @param isUpdateSupport 是否更新支持，如果已存在，则进行更新数据
     * @param operName 操作用户
     * @return 结果
     */
    @Override
    @Transactional
    public String importRole(List<SysRole> roleList, Boolean isUpdateSupport, String operName)
    {
        if (StringUtils.isNull(roleList) || roleList.size() == 0)
        {
            throw new ServiceException("导入角色数据不能为空！");
        }
        int successNum = 0;
        int failureNum = 0;
        StringBuilder successMsg = new StringBuilder();
        StringBuilder failureMsg = new StringBuilder();
        for (SysRole role : roleList)
        {
            try
            {
                normalizeImportRoleDefaults(role);
                BeanValidators.validateWithException(validator, role);
                SysRole existingRole = roleMapper.checkRoleKeyUnique(role.getRoleKey());
                if (StringUtils.isNull(existingRole))
                {
                    if (!checkRoleNameUnique(role))
                    {
                        throw new ServiceException("角色名称已存在");
                    }
                    role.setCreateBy(operName);
                    role.setMenuIds(new Long[0]);
                    insertRole(role);
                    successNum++;
                    successMsg.append("<br/>" + successNum + "、角色 " + role.getRoleName() + " 导入成功");
                }
                else if (isUpdateSupport)
                {
                    role.setRoleId(existingRole.getRoleId());
                    checkRoleAllowed(role);
                    checkRoleDataScope(role.getRoleId());
                    if (!checkRoleNameUnique(role))
                    {
                        throw new ServiceException("角色名称已存在");
                    }
                    role.setUpdateBy(operName);
                    role.setMenuIds(new Long[0]);
                    updateRole(role);
                    successNum++;
                    successMsg.append("<br/>" + successNum + "、角色 " + role.getRoleName() + " 更新成功");
                }
                else
                {
                    failureNum++;
                    failureMsg.append("<br/>" + failureNum + "、角色 " + role.getRoleName() + " 已存在");
                }
            }
            catch (Exception e)
            {
                failureNum++;
                String msg = "<br/>" + failureNum + "、角色 " + role.getRoleName() + " 导入失败：";
                failureMsg.append(msg + e.getMessage());
                log.error(msg, e);
            }
        }
        if (failureNum > 0)
        {
            failureMsg.insert(0, "很抱歉，导入失败！共 " + failureNum + " 条数据格式不正确，错误如下：");
            throw new ServiceException(failureMsg.toString());
        }
        successMsg.insert(0, "恭喜您，数据已全部导入成功！共 " + successNum + " 条，数据如下：");
        return successMsg.toString();
    }

    /**
     * 角色导入模板只保留页面可维护字段，入库必需字段在服务层统一补齐。
     */
    private void normalizeImportRoleDefaults(SysRole role)
    {
        if (StringUtils.isBlank(role.getRoleKey()))
        {
            role.setRoleKey(role.getRoleName());
        }
        if (role.getRoleSort() == null)
        {
            role.setRoleSort(0);
        }
        if (StringUtils.isBlank(role.getStatus()))
        {
            role.setStatus(UserConstants.ROLE_NORMAL);
        }
        if (StringUtils.isBlank(role.getDataScope()))
        {
            role.setDataScope(Constants.Dept.DATA_SCOPE_ALL);
        }
        if (role.getMenuIds() == null)
        {
            role.setMenuIds(new Long[0]);
        }
    }

    /**
     * 修改保存角色信息
     * 
     * @param role 角色信息
     * @return 结果
     */
    @Override
    @Transactional
    public int updateRole(SysRole role)
    {
        constrainRoleMenuIds(role, true);
        // 修改角色信息
        roleMapper.updateRole(role);
        // 删除角色与菜单关联
        roleMenuMapper.deleteRoleMenuByRoleId(role.getRoleId());
        return insertRoleMenu(role);
    }

    /**
     * 在角色事务写入前收口菜单权限：拒绝新增任何操作者范围外的权限，并在编辑时
     * 自动合并目标角色原有的越权权限，避免前端遗漏或篡改导致越权权限被增删。
     */
    private void constrainRoleMenuIds(SysRole role, boolean editing)
    {
        Set<Long> assignableIds = new HashSet<>(menuService.selectAssignableMenuIds(SecurityUtils.getUserId()));
        LinkedHashSet<Long> requestedIds = role.getMenuIds() == null
                ? new LinkedHashSet<>() : new LinkedHashSet<>(Arrays.asList(role.getMenuIds()));
        LinkedHashSet<Long> existingIds = editing
                ? new LinkedHashSet<>(menuService.selectAssignedMenuIdsByRoleId(role.getRoleId()))
                : new LinkedHashSet<>();

        boolean containsUnauthorizedGrant = requestedIds.stream()
                .anyMatch(menuId -> !assignableIds.contains(menuId) && !existingIds.contains(menuId));
        if (containsUnauthorizedGrant)
        {
            throw new ServiceException("不能授予超出当前账号权限范围的菜单权限");
        }

        LinkedHashSet<Long> finalIds = requestedIds.stream().filter(assignableIds::contains)
                .collect(Collectors.toCollection(LinkedHashSet::new));
        existingIds.stream().filter(menuId -> !assignableIds.contains(menuId)).forEach(finalIds::add);
        role.setMenuIds(finalIds.toArray(new Long[0]));
    }

    /**
     * 修改角色状态
     * 
     * @param role 角色信息
     * @return 结果
     */
    @Override
    public int updateRoleStatus(SysRole role)
    {
        return roleMapper.updateRole(role);
    }

    /**
     * 批量修改角色状态
     * 
     * @param roleIds 角色ID
     * @param status 角色状态
     * @param updateBy 更新人
     * @return 结果
     */
    @Override
    @Transactional
    public int batchUpdateRoleStatus(Long[] roleIds, String status, String updateBy)
    {
        if (!UserConstants.ROLE_NORMAL.equals(status) && !UserConstants.ROLE_DISABLE.equals(status))
        {
            throw new ServiceException("角色状态不正确");
        }
        if (roleIds == null || roleIds.length == 0)
        {
            return 0;
        }
        for (Long roleId : roleIds)
        {
            checkRoleAllowed(new SysRole(roleId));
            checkRoleDataScope(roleId);
        }

        int rows = 0;
        for (Long roleId : roleIds)
        {
            SysRole role = new SysRole(roleId);
            role.setStatus(status);
            role.setUpdateBy(updateBy);
            rows += updateRoleStatus(role);
        }
        return rows;
    }

    /**
     * 修改数据权限信息
     * 
     * @param role 角色信息
     * @return 结果
     */
    @Override
    @Transactional
    public int authDataScope(SysRole role)
    {
        // 修改角色信息
        roleMapper.updateRole(role);
        // 删除角色与部门关联
        roleDeptMapper.deleteRoleDeptByRoleId(role.getRoleId());
        // 新增角色和部门信息（数据权限）
        return insertRoleDept(role);
    }

    /**
     * 新增角色菜单信息
     * 
     * @param role 角色对象
     */
    public int insertRoleMenu(SysRole role)
    {
        int rows = 1;
        // 新增用户与角色管理
        List<SysRoleMenu> list = new ArrayList<SysRoleMenu>();
        if (role.getMenuIds() == null)
        {
            return rows;
        }
        for (Long menuId : role.getMenuIds())
        {
            SysRoleMenu rm = new SysRoleMenu();
            rm.setRoleId(role.getRoleId());
            rm.setMenuId(menuId);
            list.add(rm);
        }
        if (list.size() > 0)
        {
            rows = roleMenuMapper.batchRoleMenu(list);
        }
        return rows;
    }

    /**
     * 新增角色部门信息(数据权限)
     *
     * @param role 角色对象
     */
    public int insertRoleDept(SysRole role)
    {
        int rows = 1;
        // 新增角色与部门（数据权限）管理
        List<SysRoleDept> list = new ArrayList<SysRoleDept>();
        for (Long deptId : role.getDeptIds())
        {
            SysRoleDept rd = new SysRoleDept();
            rd.setRoleId(role.getRoleId());
            rd.setDeptId(deptId);
            list.add(rd);
        }
        if (list.size() > 0)
        {
            rows = roleDeptMapper.batchRoleDept(list);
        }
        return rows;
    }

    /**
     * 通过角色ID删除角色
     * 
     * @param roleId 角色ID
     * @return 结果
     */
    @Override
    @Transactional
    public int deleteRoleById(Long roleId)
    {
        // 删除角色与菜单关联
        roleMenuMapper.deleteRoleMenuByRoleId(roleId);
        // 删除角色与部门关联
        roleDeptMapper.deleteRoleDeptByRoleId(roleId);
        return roleMapper.deleteRoleById(roleId);
    }

    /**
     * 批量删除角色信息
     * 
     * @param roleIds 需要删除的角色ID
     * @return 结果
     */
    @Override
    @Transactional
    public int deleteRoleByIds(Long[] roleIds)
    {
        for (Long roleId : roleIds)
        {
            checkRoleAllowed(new SysRole(roleId));
            checkRoleDataScope(roleId);
            SysRole role = selectRoleById(roleId);
            if (countUserRoleByRoleId(roleId) > 0)
            {
                throw new ServiceException(String.format("%1$s已分配,不能删除", role.getRoleName()));
            }
        }
        // 删除角色与菜单关联
        roleMenuMapper.deleteRoleMenu(roleIds);
        // 删除角色与部门关联
        roleDeptMapper.deleteRoleDept(roleIds);
        return roleMapper.deleteRoleByIds(roleIds);
    }

    /**
     * 取消授权用户角色
     * 
     * @param userRole 用户和角色关联信息
     * @return 结果
     */
    @Override
    public int deleteAuthUser(SysUserRole userRole)
    {
        return userRoleMapper.deleteUserRoleInfo(userRole);
    }

    /**
     * 批量取消授权用户角色
     * 
     * @param roleId 角色ID
     * @param userIds 需要取消授权的用户数据ID
     * @return 结果
     */
    @Override
    public int deleteAuthUsers(Long roleId, Long[] userIds)
    {
        return userRoleMapper.deleteUserRoleInfos(roleId, userIds);
    }

    /**
     * 批量选择授权用户角色
     * 
     * @param roleId 角色ID
     * @param userIds 需要授权的用户数据ID
     * @return 结果
     */
    @Override
    public int insertAuthUsers(Long roleId, Long[] userIds)
    {
        // 新增用户与角色管理
        List<SysUserRole> list = new ArrayList<SysUserRole>();
        for (Long userId : userIds)
        {
            SysUserRole ur = new SysUserRole();
            ur.setUserId(userId);
            ur.setRoleId(roleId);
            list.add(ur);
        }
        return userRoleMapper.batchUserRole(list);
    }

}
