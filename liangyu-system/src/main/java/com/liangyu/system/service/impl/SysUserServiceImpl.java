package com.liangyu.system.service.impl;

import java.util.Date;
import java.util.List;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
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
import org.springframework.util.CollectionUtils;
import com.liangyu.common.annotation.DataScope;
import com.liangyu.common.constant.HttpStatus;
import com.liangyu.common.constant.UserConstants;
import com.liangyu.common.core.domain.entity.SysRole;
import com.liangyu.common.core.domain.entity.SysUser;
import com.liangyu.common.exception.ServiceException;
import com.liangyu.common.utils.SecurityUtils;
import com.liangyu.common.utils.StringUtils;
import com.liangyu.common.utils.bean.BeanValidators;
import com.liangyu.common.utils.poi.CurrentViewExcelExporter;
import com.liangyu.common.utils.spring.SpringUtils;
import com.liangyu.system.domain.SfDictData;
import com.liangyu.system.domain.SysUserRole;
import com.liangyu.system.domain.vo.CurrentViewExportScope;
import com.liangyu.system.domain.vo.ExportViewColumn;
import com.liangyu.system.domain.vo.SysUserCurrentViewExportRequest;
import com.liangyu.system.mapper.SysRoleMapper;
import com.liangyu.system.mapper.SysUserMapper;
import com.liangyu.system.mapper.SysUserRoleMapper;
import com.liangyu.system.service.ISfDictDataService;
import com.liangyu.system.service.ISysDeptService;
import com.liangyu.system.service.ISysRoleService;
import com.liangyu.system.service.ISysUserService;
import com.liangyu.system.utils.OptionSearchUtils;

/**
 * 用户 业务层处理
 * 
 * @author liangyu
 */
@Service
public class SysUserServiceImpl implements ISysUserService
{
    private static final Logger log = LoggerFactory.getLogger(SysUserServiceImpl.class);
    private static final String DEFAULT_USER_PASSWORD = "sfjz@123";
    private static final long USER_MANAGEMENT_MENU_ID = 100L;
    private static final String EXTERNAL_COMPANY_DICT = "external_company";
    private static final String EXTERNAL_DEPT_DICT = "external_dept";

    @Autowired
    private CurrentViewExportColumnTitleResolver currentViewExportColumnTitleResolver;

    @Autowired
    private SysUserMapper userMapper;

    @Autowired
    private SysRoleMapper roleMapper;

    @Autowired
    private SysUserRoleMapper userRoleMapper;

    @Autowired
    private SysWorkflowReferenceService workflowReferenceService;

    @Autowired
    private com.liangyu.system.service.ISysWorkflowInstanceService ownerWorkflowService;

    @Autowired
    private ISysDeptService deptService;

    @Autowired
    private ISysRoleService roleService;

    @Autowired
    private ISfDictDataService dictDataService;

    @Autowired
    protected Validator validator;

    /**
     * 根据条件分页查询用户列表
     * 
     * @param user 用户信息
     * @return 用户信息集合信息
     */
    @Override
    @DataScope(deptAlias = "d", userAlias = "u")
    public List<SysUser> selectUserList(SysUser user)
    {
        return fillUserRoles(userMapper.selectUserList(user));
    }


    /**
     * 按用户管理当前可见列导出全部匹配或所选用户。
     *
     * @param query 数据权限和数据库筛选载体，必须作为首个参数供 DataScope 注入
     * @param response HTTP响应
     * @param request 当前视图、范围、筛选和排序参数
     */
    @Override
    @DataScope(deptAlias = "d", userAlias = "u")
    public void exportCurrentView(SysUser query, HttpServletResponse response,
            SysUserCurrentViewExportRequest request)
    {
        validateCurrentViewRequest(request);
        Map<String, String> externalCompanyLabels = dictLabelMap(EXTERNAL_COMPANY_DICT);
        Map<String, String> externalDeptLabels = dictLabelMap(EXTERNAL_DEPT_DICT);
        List<CurrentViewExcelExporter.Column<SysUser>> columns = resolveCurrentViewColumns(
            request.getView().getColumns(), currentViewRegistry(externalCompanyLabels, externalDeptLabels));
        columns = currentViewExportColumnTitleResolver.resolve(
            request.getView().getTableName(), columns);
        List<SysUser> rows = resolveCurrentViewUsers(query, request);
        if (rows.isEmpty())
        {
            throw badRequest(CurrentViewExportScope.ALL.equals(request.getScope())
                ? "当前筛选条件下没有可导出的用户" : "请选择要导出的用户");
        }
        CurrentViewExcelExporter.export(response, rows, columns, "用户管理当前列表", "用户管理当前列表.xlsx");
    }

    /** 校验用户管理当前视图的结构、表格标识和排序参数。 */
    private void validateCurrentViewRequest(SysUserCurrentViewExportRequest request)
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
        if (!"system-user".equals(request.getView().getTableName().trim()))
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

    /** 按全部或所选范围批量查询用户，并应用当前显式排序。 */
    private List<SysUser> resolveCurrentViewUsers(SysUser query, SysUserCurrentViewExportRequest request)
    {
        SysUser effectiveQuery = query == null ? new SysUser() : query;
        List<Long> selectedIds = List.of();
        if (CurrentViewExportScope.SELECTED.equals(request.getScope()))
        {
            selectedIds = normalizeSelectedUserIds(request.getUserIds());
            effectiveQuery.getParams().put("exportUserIds", selectedIds);
        }
        else
        {
            effectiveQuery.setUserName(trimToNull(request.getUserName()));
            effectiveQuery.setNickName(trimToNull(request.getNickName()));
            effectiveQuery.setCompanyName(trimToNull(request.getCompanyName()));
            effectiveQuery.setDeptName(trimToNull(request.getDeptName()));
            effectiveQuery.setRoleName(trimToNull(request.getRoleName()));
            effectiveQuery.setUserType(trimToNull(request.getUserType()));
            effectiveQuery.setActiveFlag(trimToNull(request.getActiveFlag()));
            effectiveQuery.setStatus(trimToNull(request.getStatus()));
            effectiveQuery.setPhonenumber(trimToNull(request.getPhonenumber()));
            effectiveQuery.setTelephoneExtension(trimToNull(request.getTelephoneExtension()));
            effectiveQuery.setDeptId(request.getDeptId());
            effectiveQuery.setFilter(trimToNull(request.getFilter()));
        }

        List<SysUser> users = new ArrayList<>(userMapper.selectUserList(effectiveQuery));
        if (CurrentViewExportScope.SELECTED.equals(request.getScope()))
        {
            Map<Long, SysUser> usersById = users.stream().collect(Collectors.toMap(SysUser::getUserId,
                Function.identity(), (left, right) -> left, LinkedHashMap::new));
            users = new ArrayList<>();
            for (Long userId : selectedIds)
            {
                SysUser user = usersById.get(userId);
                if (user == null)
                {
                    throw badRequest("用户ID " + userId + " 不存在、已删除或无权访问");
                }
                users.add(user);
            }
        }
        if (StringUtils.isNotEmpty(trimToNull(request.getOrderByColumn())))
        {
            users.sort(currentViewComparator(request.getOrderByColumn().trim(), request.getIsAsc()));
        }
        return users;
    }

    /** 校验所选用户 ID，任一非法或重复值都会终止整次导出。 */
    private List<Long> normalizeSelectedUserIds(List<Long> userIds)
    {
        if (userIds == null || userIds.isEmpty())
        {
            throw badRequest("请选择要导出的用户");
        }
        LinkedHashSet<Long> normalized = new LinkedHashSet<>();
        for (Long userId : userIds)
        {
            if (userId == null || userId <= 0)
            {
                throw badRequest("用户ID必须为正整数");
            }
            if (!normalized.add(userId))
            {
                throw badRequest("用户ID存在重复值：" + userId);
            }
        }
        return new ArrayList<>(normalized);
    }

    /** 注册用户管理页面允许导出的业务列及其页面显示值。 */
    private Map<String, CurrentViewExcelExporter.Column<SysUser>> currentViewRegistry(
            Map<String, String> externalCompanyLabels, Map<String, String> externalDeptLabels)
    {
        Map<String, CurrentViewExcelExporter.Column<SysUser>> registry = new LinkedHashMap<>();
        registry.put("userName", registeredColumn("userName", "登录账号", 120, SysUser::getUserName));
        registry.put("nickName", registeredColumn("nickName", "用户姓名", 130, SysUser::getNickName));
        registry.put("sex", registeredColumn("sex", "性别", 90, user -> sexLabel(user.getSex())));
        registry.put("roleName", registeredColumn("roleName", "角色", 160, this::roleDisplayValue));
        registry.put("phonenumber", registeredColumn("phonenumber", "联系电话", 140, SysUser::getPhonenumber));
        registry.put("email", registeredColumn("email", "Email", 180, SysUser::getEmail));
        registry.put("userType", registeredColumn("userType", "用户类型", 110,
            user -> userTypeLabel(user.getUserType())));
        registry.put("companyName", registeredColumn("companyName", "公司", 160,
            user -> organizationDisplayValue(user, externalCompanyLabels, user.getCompanyName())));
        registry.put("deptName", registeredColumn("deptName", "部门", 160,
            user -> organizationDisplayValue(user, externalDeptLabels, user.getDeptName())));
        registry.put("activeFlag", registeredColumn("activeFlag", "激活状态", 100,
            user -> activeFlagLabel(user.getActiveFlag())));
        registry.put("status", registeredColumn("status", "账号状态", 110,
            user -> "0".equals(user.getStatus()) ? "正常" : "停用"));
        registry.put("telephoneExtension", registeredColumn("telephoneExtension", "电话分机", 120,
            SysUser::getTelephoneExtension));
        registry.put("externalCompany", registeredColumn("externalCompany", "外部公司", 180,
            user -> organizationDisplayValue(user, externalCompanyLabels, user.getExternalCompany())));
        registry.put("externalDept", registeredColumn("externalDept", "外部部门", 180,
            user -> organizationDisplayValue(user, externalDeptLabels, user.getExternalDept())));
        registry.put("createTime", registeredColumn("createTime", "创建时间", 180, SysUser::getCreateTime));
        registry.put("remark", registeredColumn("remark", "备注", 240, SysUser::getRemark));
        registry.put("postName", registeredColumn("postName", "岗位", 160, SysUser::getPostName));
        registry.put("jobTitle", registeredColumn("jobTitle", "职务", 200, SysUser::getJobTitle));
        return registry;
    }

    /** 创建一个代码注册的用户管理当前视图导出列。 */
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

    /** 按用户列表排序白名单构造稳定排序。 */
    private Comparator<SysUser> currentViewComparator(String orderByColumn, String isAsc)
    {
        Comparator<SysUser> comparator = switch (orderByColumn)
        {
            case "userName" -> stringComparator(SysUser::getUserName);
            case "nickName" -> stringComparator(SysUser::getNickName);
            case "sex" -> stringComparator(SysUser::getSex);
            case "roleName" -> stringComparator(SysUser::getRoleName);
            case "phonenumber" -> stringComparator(SysUser::getPhonenumber);
            case "email" -> stringComparator(SysUser::getEmail);
            case "userType" -> stringComparator(SysUser::getUserType);
            case "companyName" -> stringComparator(SysUser::getCompanyName);
            case "deptName" -> stringComparator(SysUser::getDeptName);
            case "activeFlag" -> stringComparator(SysUser::getActiveFlag);
            case "status" -> stringComparator(SysUser::getStatus);
            case "telephoneExtension" -> stringComparator(SysUser::getTelephoneExtension);
            case "externalCompany" -> stringComparator(SysUser::getExternalCompany);
            case "externalDept" -> stringComparator(SysUser::getExternalDept);
            case "createTime" -> Comparator.comparing(SysUser::getCreateTime,
                Comparator.nullsLast(java.util.Date::compareTo));
            case "remark" -> stringComparator(SysUser::getRemark);
            case "postName" -> stringComparator(SysUser::getPostName);
            case "jobTitle" -> stringComparator(SysUser::getJobTitle);
            default -> throw badRequest("当前列表不支持排序字段：" + orderByColumn);
        };
        if ("descending".equalsIgnoreCase(isAsc) || "desc".equalsIgnoreCase(isAsc))
        {
            comparator = comparator.reversed();
        }
        else if (StringUtils.isNotEmpty(trimToNull(isAsc)) && !"ascending".equalsIgnoreCase(isAsc)
                && !"asc".equalsIgnoreCase(isAsc))
        {
            throw badRequest("当前列表不支持排序方向：" + isAsc);
        }
        return comparator.thenComparing(SysUser::getUserId, Comparator.nullsLast(Long::compareTo));
    }

    /** 创建空值后置的字符串字段比较器。 */
    private Comparator<SysUser> stringComparator(Function<SysUser, String> extractor)
    {
        return Comparator.comparing(extractor, Comparator.nullsLast(String::compareTo));
    }

    /** 读取启用业务字典项形成存储值到显示名称的映射。 */
    private Map<String, String> dictLabelMap(String dictType)
    {
        Map<String, String> labels = new LinkedHashMap<>();
        List<SfDictData> dataList = dictDataService.selectDictDataByType(USER_MANAGEMENT_MENU_ID, dictType);
        if (dataList != null)
        {
            for (SfDictData data : dataList)
            {
                labels.put(data.getDictValue(), data.getDictLabel());
            }
        }
        return labels;
    }

    /** 返回页面使用的角色名称，主查询字段为空时回退角色集合。 */
    private String roleDisplayValue(SysUser user)
    {
        if (StringUtils.isNotEmpty(trimToNull(user.getRoleName())))
        {
            return user.getRoleName();
        }
        if (user.getRoles() == null)
        {
            return "";
        }
        return user.getRoles().stream().map(SysRole::getRoleName).filter(StringUtils::isNotEmpty)
            .collect(Collectors.joining(", "));
    }

    /** 外部组织代码转换为业务字典标签，内部组织直接使用查询展示值。 */
    private String organizationDisplayValue(SysUser user, Map<String, String> labels, String storedValue)
    {
        String displayValue = storedValue;
        if ("01".equals(user.getUserType()))
        {
            displayValue = labels.getOrDefault(StringUtils.defaultString(storedValue), storedValue);
        }
        return pageDisplayText(displayValue);
    }

    /** 将性别编码转换为页面文本，未知历史值原样保留。 */
    private String sexLabel(String value)
    {
        return switch (StringUtils.defaultString(value))
        {
            case "0" -> "男";
            case "1" -> "女";
            case "2" -> "未知";
            default -> pageDisplayText(value);
        };
    }

    /** 将用户类型编码转换为页面文本，未知历史值原样保留。 */
    private String userTypeLabel(String value)
    {
        return switch (StringUtils.defaultString(value))
        {
            case "00" -> "内部";
            case "01" -> "外部";
            default -> pageDisplayText(value);
        };
    }

    /** 将激活编码转换为页面文本，未知历史值原样保留。 */
    private String activeFlagLabel(String value)
    {
        return switch (StringUtils.defaultString(value))
        {
            case "Y" -> "是";
            case "N" -> "否";
            default -> pageDisplayText(value);
        };
    }

    /** 将页面空值占位符用于所见即所得导出。 */
    private String pageDisplayText(String value)
    {
        return StringUtils.isEmpty(value) ? "-" : value;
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
     * 查询远程下拉候选用户，并把已选用户补回候选池。
     */
    @Override
    @DataScope(deptAlias = "d", userAlias = "u")
    public List<SysUser> selectUserOptions(SysUser user, String ids, String deptIds, Integer pageNum, Integer pageSize)
    {
        return queryUserOptions(user, ids, deptIds, pageNum, pageSize);
    }

    /** 入口已校验业务权限；跨部门启用人员可被选择，不继承账号管理的数据范围。 */
    @Override
    public List<SysUser> selectBusinessUserOptions(SysUser user, String ids, String deptIds, Integer pageNum, Integer pageSize)
    {
        user.setStatus("0");
        if (Boolean.TRUE.equals(user.getParams().get("workContactHeads")))
        {
            user.setActiveFlag(null);
        }
        else
        {
            user.setActiveFlag("Y");
        }
        user.getParams().remove("dataScope");
        return queryUserOptions(user, ids, deptIds, pageNum, pageSize);
    }

    private List<SysUser> queryUserOptions(SysUser user, String ids, String deptIds, Integer pageNum, Integer pageSize)
    {
        user.setFilter(OptionSearchUtils.normalizeKeyword(user.getFilter()));
        user.getParams().put("optionDeptIds", OptionSearchUtils.parseIds(deptIds));
        user.getParams().put("optionPageSize", OptionSearchUtils.normalizePageSize(pageSize));
        user.getParams().put("optionOffset", OptionSearchUtils.pageOffset(pageNum, pageSize));
        List<SysUser> matches = userMapper.selectUserOptionMatches(user);
        List<Long> userIds = OptionSearchUtils.parseIds(ids);
        if (userIds.isEmpty())
        {
            return fillUserRoles(matches);
        }
        return fillUserRoles(mergeUsers(matches, userMapper.selectUserOptionsByIds(user, userIds)));
    }

    /** 保留用户与角色响应，只把原本逐人的角色查询合并；不替换分页结果或已选回填顺序。 */
    private List<SysUser> fillUserRoles(List<SysUser> rows)
    {
        if (rows == null || rows.isEmpty()) return rows;
        List<Long> ids = rows.stream().map(SysUser::getUserId).filter(java.util.Objects::nonNull).distinct().toList();
        if (ids.isEmpty()) return rows;
        Map<Long, List<SysRole>> roles = new LinkedHashMap<>();
        for (SysUser user : userMapper.selectUserRoleSnapshots(ids))
            roles.put(user.getUserId(), user.getRoles() == null ? List.of() : user.getRoles());
        for (SysUser row : rows) row.setRoles(roles.getOrDefault(row.getUserId(), List.of()));
        return rows;
    }

    private List<SysUser> mergeUsers(List<SysUser> matches, List<SysUser> selected)
    {
        LinkedHashMap<Long, SysUser> merged = new LinkedHashMap<>();
        for (SysUser user : matches)
        {
            merged.put(user.getUserId(), user);
        }
        for (SysUser user : selected)
        {
            merged.putIfAbsent(user.getUserId(), user);
        }
        return new ArrayList<>(merged.values());
    }

    /**
     * 根据条件分页查询已分配用户角色列表
     * 
     * @param user 用户信息
     * @return 用户信息集合信息
     */
    @Override
    @DataScope(deptAlias = "d", userAlias = "u")
    public List<SysUser> selectAllocatedList(SysUser user)
    {
        return userMapper.selectAllocatedList(user);
    }

    /**
     * 根据条件分页查询未分配用户角色列表
     * 
     * @param user 用户信息
     * @return 用户信息集合信息
     */
    @Override
    @DataScope(deptAlias = "d", userAlias = "u")
    public List<SysUser> selectUnallocatedList(SysUser user)
    {
        return userMapper.selectUnallocatedList(user);
    }

    /**
     * 通过用户名查询用户
     * 
     * @param userName 用户名
     * @return 用户对象信息
     */
    @Override
    public SysUser selectUserByUserName(String userName)
    {
        return userMapper.selectUserByUserName(userName);
    }

    /** 批量读取导入账号，独立调用及每次导入都会重新访问数据库。 */
    @Override
    public List<SysUser> selectUsersByNames(List<String> userNames)
    {
        return CollectionUtils.isEmpty(userNames) ? List.of() : userMapper.selectUsersByNames(userNames);
    }

    /**
     * 通过用户ID查询用户
     * 
     * @param userId 用户ID
     * @return 用户对象信息
     */
    @Override
    public SysUser selectUserById(Long userId)
    {
        return userMapper.selectUserById(userId);
    }

    /**
     * 查询用户所属角色组
     * 
     * @param userName 用户名
     * @return 结果
     */
    @Override
    public String selectUserRoleGroup(String userName)
    {
        List<SysRole> list = roleMapper.selectRolesByUserName(userName);
        if (CollectionUtils.isEmpty(list))
        {
            return StringUtils.EMPTY;
        }
        return list.stream().map(SysRole::getRoleName).collect(Collectors.joining(","));
    }

    /**
     * 查询用户所属岗位组
     * 
     * @param userName 用户名
     * @return 结果
     */
    @Override
    public String selectUserPostGroup(String userName)
    {
        return StringUtils.EMPTY;
    }

    /**
     * 校验用户名称是否唯一
     * 
     * @param user 用户信息
     * @return 结果
     */
    @Override
    public boolean checkUserNameUnique(SysUser user)
    {
        Long userId = StringUtils.isNull(user.getUserId()) ? -1L : user.getUserId();
        SysUser info = userMapper.checkUserNameUnique(user.getUserName());
        if (StringUtils.isNotNull(info) && info.getUserId().longValue() != userId.longValue())
        {
            return UserConstants.NOT_UNIQUE;
        }
        return UserConstants.UNIQUE;
    }

    /**
     * 校验手机号码是否唯一
     *
     * @param user 用户信息
     * @return
     */
    @Override
    public boolean checkPhoneUnique(SysUser user)
    {
        Long userId = StringUtils.isNull(user.getUserId()) ? -1L : user.getUserId();
        SysUser info = userMapper.checkPhoneUnique(user.getPhonenumber());
        if (StringUtils.isNotNull(info) && info.getUserId().longValue() != userId.longValue())
        {
            return UserConstants.NOT_UNIQUE;
        }
        return UserConstants.UNIQUE;
    }

    /**
     * 校验email是否唯一
     *
     * @param user 用户信息
     * @return
     */
    @Override
    public boolean checkEmailUnique(SysUser user)
    {
        Long userId = StringUtils.isNull(user.getUserId()) ? -1L : user.getUserId();
        SysUser info = userMapper.checkEmailUnique(user.getEmail());
        if (StringUtils.isNotNull(info) && info.getUserId().longValue() != userId.longValue())
        {
            return UserConstants.NOT_UNIQUE;
        }
        return UserConstants.UNIQUE;
    }

    /**
     * 校验用户是否允许操作
     * 
     * @param user 用户信息
     */
    @Override
    public void checkUserAllowed(SysUser user)
    {
        if (StringUtils.isNotNull(user.getUserId()) && user.isAdmin())
        {
            throw new ServiceException("不允许操作超级管理员用户");
        }
    }

    /**
     * 校验用户是否有数据权限
     * 
     * @param userId 用户id
     */
    @Override
    public void checkUserDataScope(Long userId)
    {
        if (!SecurityUtils.isAdmin())
        {
            SysUser user = new SysUser();
            user.setUserId(userId);
            List<SysUser> users = SpringUtils.getAopProxy(this).selectUserList(user);
            if (StringUtils.isEmpty(users))
            {
                throw new ServiceException("没有权限访问用户数据！");
            }
        }
    }

    /**
     * 新增保存用户信息
     * 
     * @param user 用户信息
     * @return 结果
     */
    @Override
    @Transactional
    public int insertUser(SysUser user)
    {
        // 新增用户信息
        int rows = userMapper.insertUser(user);
        // 新增用户与角色管理
        insertUserRole(user);
        return rows;
    }

    /**
     * 注册用户信息
     * 
     * @param user 用户信息
     * @return 结果
     */
    @Override
    public boolean registerUser(SysUser user)
    {
        return userMapper.insertUser(user) > 0;
    }

    /**
     * 修改保存用户信息
     * 
     * @param user 用户信息
     * @return 结果
     */
    @Override
    @Transactional
    public int updateUser(SysUser user)
    {
        Long userId = user.getUserId();
        checkWorkflowUserUpdate(user);
        // 删除用户与角色关联
        userRoleMapper.deleteUserRoleByUserId(userId);
        // 新增用户与角色管理
        insertUserRole(user);
        int rows = userMapper.updateUser(user);
        if (rows > 0 && ownerWorkflowService != null) ownerWorkflowService.syncQualityReleaseOwnersForUsers(List.of(userId));
        return rows;
    }

    /**
     * 用户授权角色
     * 
     * @param userId 用户ID
     * @param roleIds 角色组
     */
    @Override
    @Transactional
    public void insertUserAuth(Long userId, Long[] roleIds)
    {
        userRoleMapper.deleteUserRoleByUserId(userId);
        insertUserRole(userId, roleIds);
    }

    /**
     * 修改用户状态
     * 
     * @param user 用户信息
     * @return 结果
     */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public int updateUserStatus(SysUser user)
    {
        if (!UserConstants.NORMAL.equals(user.getStatus()))
        {
            checkWorkflowUserChangeAllowed(user.getUserId(), "停用");
        }
        int rows = userMapper.updateUserStatus(user.getUserId(), user.getStatus(), user.getUpdateBy(), user.getUpdateUserId());
        if (rows > 0 && ownerWorkflowService != null) ownerWorkflowService.syncQualityReleaseOwnersForUsers(List.of(user.getUserId()));
        return rows;
    }

    /**
     * 修改用户激活状态
     *
     * @param user 用户信息
     * @return 结果
     */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public int updateUserActiveFlag(SysUser user)
    {
        if (!"Y".equals(user.getActiveFlag()) && !"N".equals(user.getActiveFlag()))
        {
            throw new ServiceException("用户激活状态不正确");
        }
        if (!"Y".equals(user.getActiveFlag()))
        {
            checkWorkflowUserChangeAllowed(user.getUserId(), "变更关键关系");
        }
        int rows = userMapper.updateUserActiveFlag(user.getUserId(), user.getActiveFlag(), user.getUpdateBy(), user.getUpdateUserId());
        if (rows > 0 && ownerWorkflowService != null) ownerWorkflowService.syncQualityReleaseOwnersForUsers(List.of(user.getUserId()));
        return rows;
    }

    /**
     * 修改用户基本信息
     * 
     * @param user 用户信息
     * @return 结果
     */
    @Override
    public int updateUserProfile(SysUser user)
    {
        return userMapper.updateUser(user);
    }

    /**
     * 修改用户头像
     * 
     * @param userId 用户ID
     * @param avatar 头像地址
     * @return 结果
     */
    @Override
    public boolean updateUserAvatar(Long userId, String avatar)
    {
        return userMapper.updateUserAvatar(userId, avatar) > 0;
    }

    /**
     * 更新用户登录信息（IP和登录时间）
     * 
     * @param userId 用户ID
     * @param loginIp 登录IP地址
     * @param loginDate 登录时间
     * @return 结果
     */
    public void updateLoginInfo(Long userId, String loginIp, Date loginDate)
    {
        userMapper.updateLoginInfo(userId, loginIp, loginDate);
    }

    /**
     * 重置用户密码
     * 
     * @param user 用户信息
     * @return 结果
     */
    @Override
    public int resetPwd(SysUser user)
    {
        return userMapper.resetUserPwd(user.getUserId(), user.getPassword(),
                user.getUpdateBy(), user.getUpdateUserId());
    }

    /**
     * 重置用户密码
     * 
     * @param userId 用户ID
     * @param password 密码
     * @return 结果
     */
    @Override
    public int resetUserPwd(Long userId, String password)
    {
        // 个人中心改密也传递姓名快照与稳定 ID，匹配 Mapper 的现有审计字段。
        SysUser current = SecurityUtils.getLoginUser().getUser();
        String displayName = current == null ? SecurityUtils.getUsername()
                : StringUtils.defaultIfBlank(current.getNickName(), SecurityUtils.getUsername());
        return userMapper.resetUserPwd(userId, password, displayName, SecurityUtils.getUserId());
    }

    /**
     * 新增用户角色信息
     * 
     * @param user 用户对象
     */
    public void insertUserRole(SysUser user)
    {
        this.insertUserRole(user.getUserId(), user.getRoleIds());
    }

    /**
     * 新增用户角色信息
     * 
     * @param userId 用户ID
     * @param roleIds 角色组
     */
    public void insertUserRole(Long userId, Long[] roleIds)
    {
        if (StringUtils.isNotEmpty(roleIds))
        {
            // 新增用户与角色管理
            List<SysUserRole> list = new ArrayList<SysUserRole>(roleIds.length);
            for (Long roleId : roleIds)
            {
                SysUserRole ur = new SysUserRole();
                ur.setUserId(userId);
                ur.setRoleId(roleId);
                list.add(ur);
            }
            userRoleMapper.batchUserRole(list);
        }
    }

    /**
     * 通过用户ID删除用户
     * 
     * @param userId 用户ID
     * @return 结果
     */
    @Override
    @Transactional
    public int deleteUserById(Long userId)
    {
        checkWorkflowUserChangeAllowed(userId, "删除");
        // 删除用户与角色关联
        userRoleMapper.deleteUserRoleByUserId(userId);
        int rows = userMapper.deleteUserById(userId);
        if (rows > 0 && ownerWorkflowService != null) ownerWorkflowService.syncQualityReleaseOwnersForUsers(List.of(userId));
        return rows;
    }

    /**
     * 批量删除用户信息
     * 
     * @param userIds 需要删除的用户ID
     * @return 结果
     */
    @Override
    @Transactional
    public int deleteUserByIds(Long[] userIds)
    {
        for (Long userId : userIds)
        {
            checkUserAllowed(new SysUser(userId));
            checkUserDataScope(userId);
            checkWorkflowUserChangeAllowed(userId, "删除");
        }
        // 删除用户与角色关联
        userRoleMapper.deleteUserRole(userIds);
        int rows = userMapper.deleteUserByIds(userIds);
        if (rows > 0 && ownerWorkflowService != null) ownerWorkflowService.syncQualityReleaseOwnersForUsers(java.util.Arrays.asList(userIds));
        return rows;
    }

    /**
     * 导入用户数据
     * 
     * @param userList 用户数据列表
     * @param isUpdateSupport 是否更新支持，如果已存在，则进行更新数据
     * @param operName 操作用户
     * @return 结果
     */
    @Override
    @Transactional
    public String importUser(List<SysUser> userList, Boolean isUpdateSupport, String operName)
    {
        if (StringUtils.isNull(userList) || userList.size() == 0)
        {
            throw new ServiceException("导入用户数据不能为空！");
        }
        int successNum = 0;
        int failureNum = 0;
        // 写入事务内重新读取，不复用控制器预校验时的数据，避免两阶段之间的变更被遗漏。
        List<String> accountNames = userList.stream().filter(java.util.Objects::nonNull)
                .map(SysUser::getUserName).filter(java.util.Objects::nonNull)
                .collect(Collectors.toCollection(ArrayList::new));
        accountNames.add(operName);
        Map<String, SysUser> existingUsers = selectUsersByNames(accountNames.stream().distinct().toList()).stream()
                .collect(Collectors.toMap(SysUser::getUserName, Function.identity(), (first, second) -> first,
                        LinkedHashMap::new));
        SysUser operator = existingUsers.get(operName);
        // Excel 的“角色”是展示名称，必须解析为当前操作者有权分配的稳定角色 ID。
        // 不接受未知、停用或重名角色；不通过默认角色兜底授予权限。
        boolean hasRoleNames = userList.stream().filter(java.util.Objects::nonNull)
                .anyMatch(user -> StringUtils.isNotBlank(user.getRoleName()));
        Map<String, List<SysRole>> importRoles = hasRoleNames
                ? roleService.selectRoleList(new SysRole()).stream()
                        .collect(Collectors.groupingBy(SysRole::getRoleName))
                : Map.of();
        String operatorName = operator == null
                ? operName : StringUtils.defaultIfEmpty(operator.getNickName(), operName);
        Long operatorId = operator == null ? null : operator.getUserId();
        StringBuilder successMsg = new StringBuilder();
        StringBuilder failureMsg = new StringBuilder();
        for (int index = 0; index < userList.size(); index++)
        {
            SysUser user = userList.get(index);
            if (user == null)
            {
                throw new ServiceException("导入失败：第 " + (index + 1) + " 行用户数据为空");
            }
            try
            {
                // 验证是否存在这个用户
                SysUser u = existingUsers.get(user.getUserName());
                Long[] importedRoleIds = resolveImportedRoleIds(user.getRoleName(), importRoles);
                user.setRoleIds(importedRoleIds);
                // 外部用户的公司/部门是独立业务字段，不能只停留在 Excel 展示属性中。
                if ("01".equals(user.getUserType()))
                {
                    if (StringUtils.isNotBlank(user.getCompanyName()))
                        user.setExternalCompany(user.getCompanyName().trim());
                    if (StringUtils.isNotBlank(user.getDeptName()))
                        user.setExternalDept(user.getDeptName().trim());
                }
                if (StringUtils.isNull(u))
                {
                    BeanValidators.validateWithException(validator, user);
                    deptService.checkDeptDataScope(user.getDeptId());
                    user.setPassword(SecurityUtils.encryptPassword(DEFAULT_USER_PASSWORD));
                    user.setCreateBy(operatorName);
                    user.setCreateUserId(operatorId);
                    insertUser(user);
                    // 同一批直接服务调用出现重复账号时，仍按原顺序执行重复/覆盖规则。
                    existingUsers.put(user.getUserName(), user);
                    successNum++;
                    successMsg.append("<br/>" + successNum + "、账号 " + user.getUserName() + " 导入成功");
                }
                else if (isUpdateSupport)
                {
                    BeanValidators.validateWithException(validator, user);
                    checkUserAllowed(u);
                    checkUserDataScope(u.getUserId());
                    // 控制器已解析并校验导入部门；仅兼容未提供部门的旧服务调用。
                    if (user.getDeptId() == null) user.setDeptId(u.getDeptId());
                    deptService.checkDeptDataScope(user.getDeptId());
                    user.setUserId(u.getUserId());
                    user.setUpdateBy(operatorName);
                    user.setUpdateUserId(operatorId);
                    // 空角色列兼容原有覆盖导入：保留既有授权；填写角色时复用普通编辑的关联写入和校验。
                    if (importedRoleIds == null)
                    {
                        checkWorkflowUserUpdate(user);
                        userMapper.updateUser(user);
                        if (ownerWorkflowService != null) ownerWorkflowService.syncQualityReleaseOwnersForUsers(List.of(user.getUserId()));
                    }
                    else
                        updateUser(user);
                    successNum++;
                    successMsg.append("<br/>" + successNum + "、账号 " + user.getUserName() + " 更新成功");
                }
                else
                {
                    failureNum++;
                    failureMsg.append("<br/>" + failureNum + "、账号 " + user.getUserName() + " 已存在");
                }
            }
            catch (Exception e)
            {
                failureNum++;
                String msg = "<br/>" + failureNum + "、账号 " + user.getUserName() + " 导入失败：";
                failureMsg.append(msg).append(com.liangyu.common.utils.ExceptionMessages.importMessage(e));
                log.error(msg, e);
            }
        }
        if (failureNum > 0)
        {
            failureMsg.insert(0, "很抱歉，导入失败！共 " + failureNum + " 条数据格式不正确，错误如下：");
            throw new ServiceException(failureMsg.toString());
        }
        else
        {
            successMsg.insert(0, "恭喜您，数据已全部导入成功！共 " + successNum + " 条，数据如下：");
        }
        return successMsg.toString();
    }

    /** 将本次导入提供的名称解析为可访问的角色 ID；支持导出所用的英文逗号分隔格式。 */
    private Long[] resolveImportedRoleIds(String roleNames, Map<String, List<SysRole>> roles)
    {
        if (StringUtils.isBlank(roleNames)) return null;
        String text = roleNames.trim();
        String[] names = roles.containsKey(text) ? new String[] { text } : text.split("[,，]", -1);
        Set<Long> ids = new LinkedHashSet<>();
        for (String name : names)
        {
            String normalized = name.trim();
            List<SysRole> matches = roles.getOrDefault(normalized, List.of());
            if (matches.size() != 1 || !UserConstants.ROLE_NORMAL.equals(matches.get(0).getStatus()))
                throw new ServiceException("角色[" + normalized + "]不存在、已停用、名称不唯一或没有分配权限");
            ids.add(matches.get(0).getRoleId());
        }
        return ids.toArray(Long[]::new);
    }

    private void checkWorkflowUserUpdate(SysUser user)
    {
        if (user == null || user.getUserId() == null)
        {
            return;
        }
        boolean disabled = !StringUtils.isEmpty(user.getStatus()) && !UserConstants.NORMAL.equals(user.getStatus());
        boolean inactive = !StringUtils.isEmpty(user.getActiveFlag()) && !"Y".equals(user.getActiveFlag());
        if (disabled || inactive)
        {
            checkWorkflowUserChangeAllowed(user.getUserId(), "变更关键关系");
        }
    }

    private void checkWorkflowUserChangeAllowed(Long userId, String action)
    {
        try
        {
            workflowReferenceService.checkUserChangeAllowed(userId, action);
        }
        catch (ServiceException e)
        {
            throw new ServiceException(buildWorkflowUserChangeBlockedMessage(userId, e.getMessage()));
        }
    }

    /**
     * 将流程引用阻断文案补上具体用户标识，方便前端直接展示给操作人。
     */
    private String buildWorkflowUserChangeBlockedMessage(Long userId, String message)
    {
        String blockedMessage = StringUtils.isEmpty(message) ? "操作失败" : message;
        if (blockedMessage.startsWith("用户"))
        {
            blockedMessage = blockedMessage.substring("用户".length());
        }
        return "用户「" + getWorkflowUserDisplayName(userId) + "」" + blockedMessage;
    }

    private String getWorkflowUserDisplayName(Long userId)
    {
        SysUser user = userMapper.selectUserById(userId);
        if (user == null)
        {
            return String.valueOf(userId);
        }
        if (StringUtils.isNotEmpty(user.getNickName()))
        {
            return user.getNickName();
        }
        if (StringUtils.isNotEmpty(user.getUserName()))
        {
            return user.getUserName();
        }
        return String.valueOf(userId);
    }
}
