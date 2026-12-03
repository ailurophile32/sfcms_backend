package com.liangyu.web.controller.system;

import java.io.ByteArrayInputStream;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import jakarta.servlet.http.HttpServletResponse;
import org.apache.commons.lang3.ArrayUtils;
import org.apache.poi.ss.usermodel.DataFormatter;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.ss.usermodel.WorkbookFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;
import com.liangyu.common.annotation.Log;
import com.liangyu.common.core.controller.BaseController;
import com.liangyu.common.core.domain.AjaxResult;
import com.liangyu.common.core.domain.entity.SysDept;
import com.liangyu.common.core.domain.entity.SysRole;
import com.liangyu.common.core.domain.entity.SysUser;
import com.liangyu.common.constant.HttpStatus;
import com.liangyu.common.core.page.PageDomain;
import com.liangyu.common.core.page.TableDataInfo;
import com.liangyu.common.core.page.TableSupport;
import com.liangyu.common.enums.BusinessType;
import com.liangyu.common.exception.ServiceException;
import com.liangyu.common.utils.PageUtils;
import com.liangyu.common.utils.ExceptionMessages;
import com.liangyu.common.utils.SecurityUtils;
import com.liangyu.common.utils.StringUtils;
import com.liangyu.common.utils.poi.ExcelImportErrorFileUtils;
import com.liangyu.common.utils.poi.ExcelImportErrorFileUtils.ErrorDetail;
import com.liangyu.common.utils.poi.ExcelImportErrorFileUtils.ImportSummary;
import com.liangyu.common.utils.poi.ExcelUtil;
import com.liangyu.system.domain.vo.SysUserCurrentViewExportRequest;
import com.liangyu.system.mapper.SysDeptMapper;
import com.liangyu.system.service.ISysDeptService;
import com.liangyu.system.service.ISysRoleService;
import com.liangyu.system.service.ISysUserService;
import com.liangyu.system.utils.SysUserOrderBy;

/**
 * 用户信息
 * 
 * @author liangyu
 */
@RestController
@RequestMapping("/system/user")
public class SysUserController extends BaseController
{
    @org.springframework.beans.factory.annotation.Autowired
    private com.liangyu.system.service.impl.SfImportTemplateService importTemplateService;

    /** 导入模板版本，模板表头或结构变化时提升，文件名随之变为 {业务名}导入模板_v{版本}.xlsx。 */
    private static final int IMPORT_TEMPLATE_VERSION = 2;

    private static final String DEFAULT_USER_PASSWORD = "sfjz@123";
    private static final String USER_IMPORT_FAILURE_MESSAGE = "导入失败，请下载导入文件[含错误标注]查看";
    private static final String[] USER_IMPORT_REQUIRED_HEADERS = { "登录账号", "用户姓名", "部门" };
    private static final String[] USER_EXCEL_FIELDS = { "userName", "nickName", "sex", "roleName", "phonenumber",
        "email", "userType", "companyName", "deptName", "activeFlag" };
    private static final Pattern EMAIL_PATTERN = Pattern.compile("^[^\\s@]+@[^\\s@]+\\.[^\\s@]+$");
    private static final Pattern CONTROL_CHAR_PATTERN = Pattern.compile("\\p{Cntrl}");
    private static final Pattern HTML_PATTERN = Pattern.compile("<[^>]*>");

    @Autowired
    private ISysUserService userService;

    @Autowired
    private ISysRoleService roleService;

    @Autowired
    private ISysDeptService deptService;

    @Autowired
    private SysDeptMapper deptMapper;

    /**
     * 获取用户列表
     */
    @PreAuthorize("@ss.hasPermi('system:user:list')")
    @GetMapping("/list")
    public TableDataInfo list(SysUser user)
    {
        startUserListPage();
        List<SysUser> list = userService.selectUserList(user);
        return getDataTable(list);
    }

    /**
     * 获取远程搜索用户候选。
     */
    @PreAuthorize("(#businessScope == null and @ss.hasPermi('system:user:list'))"
            + " or (#businessScope == 'witnessNotice' and (@ss.hasAnyPermi('planManagement:witnessNotice:add,planManagement:witnessNotice:edit')"
            + " or @workflowDynamicPermissionService.hasWorkflowActionPermission(T(com.liangyu.system.enums.BusinessFormKey).WITNESS_NOTICE.code())))"
            + " or (#businessScope == 'workContact' and (@ss.hasAnyPermi('workContact:internalContact:add,workContact:internalContact:edit,workContact:dqtUpload:handle')"
            + " or @workflowDynamicPermissionService.hasWorkflowActionPermission(T(com.liangyu.system.enums.BusinessFormKey).WORK_CONTACT.code())))"
            + " or (#businessScope == 'workArea' and @ss.hasAnyPermi('basicSettings:workArea:add,basicSettings:workArea:edit'))")
    @GetMapping("/options")
    public AjaxResult options(@RequestParam(required = false) String keyword,
            @RequestParam(required = false) String ids,
            @RequestParam(required = false) Long roleId,
            @RequestParam(required = false) String deptIds,
            @RequestParam(required = false) String workArea,
            @RequestParam(required = false) String externalCompany,
            @RequestParam(required = false) String externalDept,
            @RequestParam(required = false) String status,
            @RequestParam(required = false) String activeFlag,
            @RequestParam(required = false) Integer pageNum,
            @RequestParam(required = false) Integer pageSize,
            @RequestParam(required = false) String businessScope)
    {
        SysUser user = new SysUser();
        user.setFilter(keyword);
        user.setRoleId(roleId);
        user.getParams().put("workArea", workArea);
        user.setExternalCompany(externalCompany);
        user.setExternalDept(externalDept);
        user.setStatus(status);
        user.setActiveFlag(activeFlag);
        boolean userManagement = businessScope == null;
        if ("workContact".equals(businessScope))
        {
            user.getParams().put("workContactHeads", true);
        }
        // 业务选人仅查询启用账号，不授予用户管理权限或返回账号管理资料。
        List<SysUser> options = userManagement
                ? userService.selectUserOptions(user, ids, deptIds, pageNum, pageSize)
                : userService.selectBusinessUserOptions(user, ids, deptIds, pageNum, pageSize);
        return success(userManagement ? options : options.stream().map(SysUserController::businessUserOption).toList());
    }

    private static SysUser businessUserOption(SysUser source)
    {
        SysUser option = new SysUser();
        option.setUserId(source.getUserId());
        option.setUserName(source.getUserName());
        option.setNickName(source.getNickName());
        option.setDeptId(source.getDeptId());
        option.setDeptName(source.getDeptName());
        option.setRoleName(source.getRoleName());
        option.setStatus(source.getStatus());
        option.setActiveFlag(source.getActiveFlag());
        return option;
    }

    private void startUserListPage()
    {
        PageDomain pageDomain = TableSupport.buildPageRequest();
        String orderBy = SysUserOrderBy.resolveUserListOrderBy(pageDomain.getOrderByColumn(), pageDomain.getIsAsc());
        PageUtils.startPage(orderBy);
    }

    static String initialPassword(String password)
    {
        return StringUtils.isEmpty(password) ? DEFAULT_USER_PASSWORD : password;
    }

    static SysUser removePassword(SysUser user)
    {
        if (StringUtils.isNotNull(user))
        {
            user.setPassword(null);
        }
        return user;
    }

    static void encryptPasswordIfPresent(SysUser user)
    {
        if (StringUtils.isNotNull(user) && StringUtils.isNotEmpty(user.getPassword()))
        {
            user.setPassword(SecurityUtils.encryptPassword(user.getPassword()));
        }
    }

    static AjaxResult validateRoleIds(Long[] roleIds)
    {
        return StringUtils.isEmpty(roleIds) ? AjaxResult.error("用户角色不能为空") : null;
    }

    /**
     * 使用原导出路径按用户管理当前最终可见列导出。
     *
     * @param response HTTP响应
     * @param request 严格JSON当前视图请求
     * @return 参数或文件生成错误；成功时文件已写入响应并返回null
     */
    @Log(title = "用户管理", businessType = BusinessType.EXPORT)
    @PreAuthorize("@ss.hasPermi('system:user:export')")
    @PostMapping("/export")
    public Object export(HttpServletResponse response,
            @RequestBody(required = false) SysUserCurrentViewExportRequest request)
    {
        try
        {
            if (request == null)
            {
                throw new ServiceException("导出参数不能为空", HttpStatus.BAD_REQUEST);
            }
            request.assertNoUnknownFields();
            userService.exportCurrentView(new SysUser(), response, request);
            return null;
        }
        catch (ServiceException exception)
        {
            int status = Integer.valueOf(HttpStatus.BAD_REQUEST).equals(exception.getCode())
                ? HttpStatus.BAD_REQUEST : HttpStatus.ERROR;
            response.reset();
            response.setStatus(status);
            return AjaxResult.error(status, exception.getMessage());
        }
    }

    @Log(title = "用户管理", businessType = BusinessType.IMPORT)
    @PreAuthorize("@ss.hasPermi('system:user:import')")
    @PostMapping("/importData")
    public AjaxResult importData(MultipartFile file, boolean updateSupport) throws Exception
    {
        byte[] workbookBytes = file.getBytes();
        ExcelUtil<SysUser> util = userExcelUtil();
        List<SysUser> userList = List.of();
        try
        {
            util.validateImportHeaders(new ByteArrayInputStream(workbookBytes), USER_IMPORT_REQUIRED_HEADERS);
            userList = util.importExcel(new ByteArrayInputStream(workbookBytes));
            List<ErrorDetail> details = validateUserImportRows(workbookBytes, userList, updateSupport);
            if (!details.isEmpty())
            {
                return AjaxResult.error(USER_IMPORT_FAILURE_MESSAGE,
                    importErrorResult(workbookBytes, file.getOriginalFilename(), userList.size(),
                        USER_IMPORT_FAILURE_MESSAGE, details));
            }
            String operName = getUsername();
            String message = userService.importUser(userList, updateSupport, operName);
            return success(message);
        }
        catch (ServiceException e)
        {
            return AjaxResult.error(e.getMessage(),
                importErrorResult(workbookBytes, file.getOriginalFilename(), userList.size(), e.getMessage()));
        }
        catch (Exception e)
        {
            logger.error("用户导入失败", e);
            String message = ExceptionMessages.importMessage(e);
            return AjaxResult.error(message,
                importErrorResult(workbookBytes, file.getOriginalFilename(), userList.size(), message));
        }
    }

    @PreAuthorize("@ss.hasPermi('system:user:import')")
    @PostMapping("/importTemplate")
    public void importTemplate(HttpServletResponse response)
    {
        ExcelUtil<SysUser> util = userExcelUtil();
        util.importTemplateExcel(response, "用户数据", "用户管理", IMPORT_TEMPLATE_VERSION, workbook -> importTemplateService.decorate(workbook, "user"));
    }

    private static ExcelUtil<SysUser> userExcelUtil()
    {
        ExcelUtil<SysUser> util = new ExcelUtil<SysUser>(SysUser.class);
        util.showColumn(USER_EXCEL_FIELDS);
        return util;
    }

    /**
     * 根据用户编号获取详细信息
     */
    @PreAuthorize("@ss.hasPermi('system:user:query')")
    @GetMapping(value = { "/", "/{userId}" })
    public AjaxResult getInfo(@PathVariable(value = "userId", required = false) Long userId)
    {
        AjaxResult ajax = AjaxResult.success();
        if (StringUtils.isNotNull(userId))
        {
            userService.checkUserDataScope(userId);
            SysUser sysUser = userService.selectUserById(userId);
            ajax.put(AjaxResult.DATA_TAG, removePassword(sysUser));
            ajax.put("roleIds", sysUser.getRoles().stream().map(SysRole::getRoleId).collect(Collectors.toList()));
        }
        List<SysRole> roles = roleService.selectRoleAll();
        ajax.put("roles", SecurityUtils.isAdmin(userId) ? roles : roles.stream().filter(r -> !r.isAdmin()).collect(Collectors.toList()));
        return ajax;
    }

    /**
     * 新增用户
     */
    @PreAuthorize("@ss.hasPermi('system:user:add')")
    @Log(title = "用户管理", businessType = BusinessType.INSERT)
    @PostMapping
    public AjaxResult add(@Validated @RequestBody SysUser user)
    {
        AjaxResult roleIdsError = validateRoleIds(user.getRoleIds());
        if (roleIdsError != null)
        {
            return roleIdsError;
        }
        deptService.checkDeptDataScope(user.getDeptId());
        roleService.checkRoleDataScope(user.getRoleIds());
        if (!userService.checkUserNameUnique(user))
        {
            return error("新增用户'" + user.getUserName() + "'失败，登录账号已存在");
        }
        else if (StringUtils.isNotEmpty(user.getPhonenumber()) && !userService.checkPhoneUnique(user))
        {
            return error("新增用户'" + user.getUserName() + "'失败，联系方式已存在");
        }
        else if (StringUtils.isNotEmpty(user.getEmail()) && !userService.checkEmailUnique(user))
        {
            return error("新增用户'" + user.getUserName() + "'失败，邮箱账号已存在");
        }
        user.setCreateBy(auditDisplayName());
        user.setCreateUserId(getUserId());
        user.setPassword(SecurityUtils.encryptPassword(initialPassword(user.getPassword())));
        return toAjax(userService.insertUser(user));
    }

    /**
     * 修改用户
     */
    @PreAuthorize("@ss.hasPermi('system:user:edit')")
    @Log(title = "用户管理", businessType = BusinessType.UPDATE)
    @PutMapping
    public AjaxResult edit(@Validated @RequestBody SysUser user)
    {
        AjaxResult roleIdsError = validateRoleIds(user.getRoleIds());
        if (roleIdsError != null)
        {
            return roleIdsError;
        }
        userService.checkUserAllowed(user);
        userService.checkUserDataScope(user.getUserId());
        deptService.checkDeptDataScope(user.getDeptId());
        roleService.checkRoleDataScope(user.getRoleIds());
        if (!userService.checkUserNameUnique(user))
        {
            return error("修改用户'" + user.getUserName() + "'失败，登录账号已存在");
        }
        else if (StringUtils.isNotEmpty(user.getPhonenumber()) && !userService.checkPhoneUnique(user))
        {
            return error("修改用户'" + user.getUserName() + "'失败，联系方式已存在");
        }
        else if (StringUtils.isNotEmpty(user.getEmail()) && !userService.checkEmailUnique(user))
        {
            return error("修改用户'" + user.getUserName() + "'失败，邮箱账号已存在");
        }
        setUpdateAudit(user);
        encryptPasswordIfPresent(user);
        return toAjax(userService.updateUser(user));
    }

    /**
     * 删除用户
     */
    @PreAuthorize("@ss.hasPermi('system:user:remove')")
    @Log(title = "用户管理", businessType = BusinessType.DELETE)
    @DeleteMapping("/{userIds}")
    public AjaxResult remove(@PathVariable Long[] userIds)
    {
        if (ArrayUtils.contains(userIds, getUserId()))
        {
            return error("当前用户不能删除");
        }
        return toAjax(userService.deleteUserByIds(userIds));
    }

    /**
     * 重置密码
     */
    @PreAuthorize("@ss.hasPermi('system:user:resetPwd')")
    @Log(title = "用户管理", businessType = BusinessType.UPDATE)
    @PutMapping("/resetPwd")
    public AjaxResult resetPwd(@RequestBody SysUser user)
    {
        userService.checkUserAllowed(user);
        userService.checkUserDataScope(user.getUserId());
        user.setPassword(SecurityUtils.encryptPassword(user.getPassword()));
        setUpdateAudit(user);
        return toAjax(userService.resetPwd(user));
    }

    /**
     * 状态修改
     */
    @PreAuthorize("@ss.hasPermi('system:user:edit')")
    @Log(title = "用户管理", businessType = BusinessType.UPDATE)
    @PutMapping("/changeStatus")
    public AjaxResult changeStatus(@RequestBody SysUser user)
    {
        userService.checkUserAllowed(user);
        userService.checkUserDataScope(user.getUserId());
        setUpdateAudit(user);
        return toAjax(userService.updateUserStatus(user));
    }

    /**
     * 激活状态修改
     */
    @PreAuthorize("@ss.hasPermi('system:user:edit')")
    @Log(title = "用户管理", businessType = BusinessType.UPDATE)
    @PutMapping("/changeActiveFlag")
    public AjaxResult changeActiveFlag(@RequestBody SysUser user)
    {
        userService.checkUserAllowed(user);
        userService.checkUserDataScope(user.getUserId());
        setUpdateAudit(user);
        return toAjax(userService.updateUserActiveFlag(user));
    }

    /** sys_user 不能通过查询自身的触发器解析操作人，因此由控制器写入姓名快照和稳定用户ID。 */
    private void setUpdateAudit(SysUser user)
    {
        user.setUpdateBy(auditDisplayName());
        user.setUpdateUserId(getUserId());
    }

    private String auditDisplayName()
    {
        SysUser current = getLoginUser().getUser();
        return current == null ? getUsername() : StringUtils.defaultIfBlank(current.getNickName(), getUsername());
    }

    /**
     * 根据用户编号获取授权角色
     */
    @PreAuthorize("@ss.hasPermi('system:user:query')")
    @GetMapping("/authRole/{userId}")
    public AjaxResult authRole(@PathVariable("userId") Long userId)
    {
        AjaxResult ajax = AjaxResult.success();
        SysUser user = userService.selectUserById(userId);
        List<SysRole> roles = roleService.selectRolesByUserId(userId);
        ajax.put("user", user);
        ajax.put("roles", SecurityUtils.isAdmin(userId) ? roles : roles.stream().filter(r -> !r.isAdmin()).collect(Collectors.toList()));
        return ajax;
    }

    /**
     * 用户授权角色
     */
    @PreAuthorize("@ss.hasPermi('system:user:edit')")
    @Log(title = "用户管理", businessType = BusinessType.GRANT)
    @PutMapping("/authRole")
    public AjaxResult insertAuthRole(Long userId, Long[] roleIds)
    {
        userService.checkUserDataScope(userId);
        roleService.checkRoleDataScope(roleIds);
        userService.insertUserAuth(userId, roleIds);
        return success();
    }

    /**
     * 获取部门树列表
     */
    @PreAuthorize("@ss.hasPermi('system:user:list')")
    @GetMapping("/deptTree")
    public AjaxResult deptTree(SysDept dept)
    {
        return success(deptService.selectDeptTreeList(dept));
    }

    /**
     * 校验用户导入工作簿中当前模板已有字段，返回可直接标注原单元格的错误明细。
     */
    private List<ErrorDetail> validateUserImportRows(byte[] workbookBytes, List<SysUser> userList,
        boolean updateSupport) throws Exception
    {
        List<ErrorDetail> details = new ArrayList<>();
        try (Workbook workbook = WorkbookFactory.create(new ByteArrayInputStream(workbookBytes)))
        {
            Sheet sheet = workbook.getSheetAt(0);
            DataFormatter formatter = new DataFormatter();
            Map<String, Integer> header = readHeader(sheet, formatter);
            // 仅本次预校验共享数据库当前态；正式写入服务会在事务内重新读取账号。
            Map<String, SysUser> existingUsers = userService.selectUsersByNames(userList.stream()
                    .filter(java.util.Objects::nonNull).map(SysUser::getUserName)
                    .filter(java.util.Objects::nonNull).map(String::trim).distinct().toList()).stream()
                    .collect(Collectors.toMap(SysUser::getUserName, user -> user, (first, second) -> first));
            Map<String, List<SysDept>> departmentsRead = new HashMap<>();
            Map<String, UserImportRow> seenUserNames = new HashMap<>();
            Map<String, UserImportRow> seenPhones = new HashMap<>();
            Map<String, UserImportRow> seenEmails = new HashMap<>();
            Set<String> markedDuplicateUserNames = new HashSet<>();
            Set<String> markedDuplicatePhones = new HashSet<>();
            Set<String> markedDuplicateEmails = new HashSet<>();
            int entityIndex = 0;
            for (int rowIndex = 1; rowIndex <= sheet.getLastRowNum(); rowIndex++)
            {
                Row row = sheet.getRow(rowIndex);
                if (isUserImportRowEmpty(row, formatter))
                {
                    continue;
                }
                SysUser user = entityIndex < userList.size() ? userList.get(entityIndex) : new SysUser();
                entityIndex++;
                UserImportRow context = new UserImportRow(sheet.getSheetName(), rowIndex + 1, row, header, formatter);
                // 联系号码直接读取原单元格，避免通用数值转换改写文本中的 .0 或前导零。
                user.setPhonenumber(context.rawValue("联系电话"));
                validateUserImportRow(details, context, user, updateSupport, existingUsers, departmentsRead);
                markDuplicate(details, context, seenUserNames, markedDuplicateUserNames,
                    normalizeKey(user.getUserName()), "登录账号", "登录账号在导入文件中重复");
                markDuplicate(details, context, seenPhones, markedDuplicatePhones,
                    normalizeKey(user.getPhonenumber()), "联系电话", "联系方式在导入文件中重复");
                markDuplicate(details, context, seenEmails, markedDuplicateEmails,
                    normalizeKey(user.getEmail()), "Email", "Email在导入文件中重复");
            }
        }
        return details;
    }

    private void validateUserImportRow(List<ErrorDetail> details, UserImportRow context, SysUser user,
        boolean updateSupport, Map<String, SysUser> existingUsers, Map<String, List<SysDept>> departmentsRead)
    {
        validateDept(details, context, user, departmentsRead);
        boolean validUserName = validateRequiredLength(details, context, "登录账号", user.getUserName(), 30);
        SysUser existing = null;
        if (validUserName)
        {
            existing = existingUsers.get(trim(user.getUserName()));
            if (existing != null && !updateSupport)
            {
                addUserImportError(details, context, "登录账号", "登录账号已存在");
            }
            if (existing != null && updateSupport)
            {
                try
                {
                    userService.checkUserAllowed(existing);
                    userService.checkUserDataScope(existing.getUserId());
                    user.setUserId(existing.getUserId());
                }
                catch (Exception e)
                {
                    logger.error("用户导入账号校验失败", e);
                    addUserImportError(details, context, "登录账号", ExceptionMessages.importMessage(e));
                }
            }
        }
        validateNickName(details, context, user.getNickName());
        validateOptionalEnum(details, context, "用户类型", user.getUserType(),
            "用户类型只能填写：内部、外部", "00", "01");
        validateOptionalEmail(details, context, user, existing);
        validateOptionalPhone(details, context, user, existing);
        validateOptionalEnum(details, context, "性别", user.getSex(),
            "性别只能填写：男、女、未知", "0", "1", "2");
        validateOptionalEnum(details, context, "激活状态", user.getActiveFlag(),
            "激活状态只能填写：是、否", "Y", "N");
    }

    private void validateDept(List<ErrorDetail> details, UserImportRow context, SysUser user,
            Map<String, List<SysDept>> departmentsRead)
    {
        String deptName = context.value("部门");
        if (StringUtils.isEmpty(deptName))
        {
            addUserImportError(details, context, "部门", "部门不能为空");
            return;
        }
        try
        {
            List<SysDept> matches = departmentsRead.get(deptName);
            if (matches == null)
            {
                SysDept query = new SysDept();
                query.setDeptName(deptName);
                matches = deptMapper.selectDeptList(query).stream()
                        .filter(dept -> deptName.equals(trim(dept.getDeptName())))
                        .collect(Collectors.toList());
                departmentsRead.put(deptName, matches);
            }
            if (matches.isEmpty())
            {
                addUserImportError(details, context, "部门", "部门不存在");
                return;
            }
            if (matches.size() > 1)
            {
                addUserImportError(details, context, "部门", "部门不唯一，请维护唯一部门名称后再导入");
                return;
            }
            SysDept dept = matches.get(0);
            deptService.checkDeptDataScope(dept.getDeptId());
            if (StringUtils.isNotEmpty(dept.getStatus()) && !"0".equals(dept.getStatus()))
            {
                addUserImportError(details, context, "部门", "部门已停用");
                return;
            }
            user.setDeptId(dept.getDeptId());
        }
        catch (Exception e)
        {
            logger.error("用户导入部门校验失败", e);
            addUserImportError(details, context, "部门", ExceptionMessages.importMessage(e));
        }
    }

    private boolean validateRequiredLength(List<ErrorDetail> details, UserImportRow context, String columnName,
        String value, int maxLength)
    {
        String text = trim(value);
        if (StringUtils.isEmpty(text))
        {
            addUserImportError(details, context, columnName, columnName + "不能为空");
            return false;
        }
        if (text.length() > maxLength)
        {
            addUserImportError(details, context, columnName, columnName + "长度不能超过" + maxLength + "个字符");
            return false;
        }
        return true;
    }

    private void validateNickName(List<ErrorDetail> details, UserImportRow context, String value)
    {
        if (!validateRequiredLength(details, context, "用户姓名", value, 30))
        {
            return;
        }
        String text = trim(value);
        if (text.matches("^\\d+$"))
        {
            addUserImportError(details, context, "用户姓名", "用户姓名不能为纯数字");
        }
        if (CONTROL_CHAR_PATTERN.matcher(text).find() || HTML_PATTERN.matcher(text).find())
        {
            addUserImportError(details, context, "用户姓名", "用户姓名包含非法字符");
        }
    }

    private void validateOptionalEmail(List<ErrorDetail> details, UserImportRow context, SysUser user,
        SysUser existing)
    {
        String email = trim(user.getEmail());
        if (StringUtils.isEmpty(email))
        {
            return;
        }
        if (email.length() > 50)
        {
            addUserImportError(details, context, "Email", "Email长度不能超过50个字符");
            return;
        }
        if (!EMAIL_PATTERN.matcher(email).matches())
        {
            addUserImportError(details, context, "Email", "Email格式不正确");
            return;
        }
        SysUser probe = new SysUser();
        probe.setUserId(existing == null ? null : existing.getUserId());
        probe.setEmail(email);
        if (!userService.checkEmailUnique(probe))
        {
            addUserImportError(details, context, "Email", "邮箱账号已存在");
        }
    }

    private void validateOptionalPhone(List<ErrorDetail> details, UserImportRow context, SysUser user,
        SysUser existing)
    {
        String phone = user.getPhonenumber();
        if (StringUtils.isEmpty(phone))
        {
            return;
        }
        if (phone.length() > 50)
        {
            addUserImportError(details, context, "联系电话", "联系号码长度不能超过50个字符");
            return;
        }
        SysUser probe = new SysUser();
        probe.setUserId(existing == null ? null : existing.getUserId());
        probe.setPhonenumber(phone);
        if (!userService.checkPhoneUnique(probe))
        {
            addUserImportError(details, context, "联系电话", "联系方式已存在");
        }
    }

    private void validateOptionalLength(List<ErrorDetail> details, UserImportRow context, String columnName,
        String value, int maxLength)
    {
        String text = trim(value);
        if (StringUtils.isNotEmpty(text) && text.length() > maxLength)
        {
            addUserImportError(details, context, columnName, columnName + "长度不能超过" + maxLength + "个字符");
        }
    }

    private void validateOptionalEnum(List<ErrorDetail> details, UserImportRow context, String columnName,
        String value, String message, String... allowedValues)
    {
        if (!context.hasValue(columnName))
        {
            return;
        }
        String text = trim(value);
        if (StringUtils.isEmpty(text))
        {
            addUserImportError(details, context, columnName, message);
            return;
        }
        if (!StringUtils.equalsAny(text, allowedValues))
        {
            addUserImportError(details, context, columnName, message);
        }
    }

    private void markDuplicate(List<ErrorDetail> details, UserImportRow context, Map<String, UserImportRow> seen,
        Set<String> markedFirsts, String value, String columnName, String message)
    {
        if (StringUtils.isEmpty(value))
        {
            return;
        }
        UserImportRow first = seen.putIfAbsent(value, context);
        if (first == null)
        {
            return;
        }
        if (markedFirsts.add(value))
        {
            addUserImportError(details, first, columnName, message);
        }
        addUserImportError(details, context, columnName, message);
    }

    private Map<String, Integer> readHeader(Sheet sheet, DataFormatter formatter)
    {
        Map<String, Integer> header = new HashMap<>();
        Row row = sheet.getRow(0);
        if (row == null)
        {
            return header;
        }
        for (int columnIndex = 0; columnIndex < row.getLastCellNum(); columnIndex++)
        {
            String name = trim(formatter.formatCellValue(row.getCell(columnIndex)));
            if (StringUtils.isNotEmpty(name))
            {
                header.putIfAbsent(userExcelUtil().resolveImportHeaderName(name), columnIndex);
            }
        }
        return header;
    }

    private boolean isUserImportRowEmpty(Row row, DataFormatter formatter)
    {
        if (row == null)
        {
            return true;
        }
        for (int columnIndex = 0; columnIndex < row.getLastCellNum(); columnIndex++)
        {
            if (StringUtils.isNotEmpty(trim(formatter.formatCellValue(row.getCell(columnIndex)))))
            {
                return false;
            }
        }
        return true;
    }

    private void addUserImportError(List<ErrorDetail> details, UserImportRow context, String columnName,
        String message)
    {
        Integer columnNumber = context.columnNumber(columnName);
        String originalName = columnNumber == null ? columnName : context.formatter().formatCellValue(
            context.row().getSheet().getRow(0).getCell(columnNumber - 1));
        String reason = StringUtils.isEmpty(message) ? "数据校验失败" : message;
        if (!columnName.equals(originalName))
        {
            reason = originalName + "（统一名称：" + columnName + "）：" + reason;
        }
        details.add(new ErrorDetail(context.sheetName(), context.rowNumber(), originalName, columnNumber, reason));
    }

    private String normalizeKey(String value)
    {
        return trim(value).toLowerCase();
    }

    private String trim(String value)
    {
        return value == null ? "" : value.trim();
    }

    /** 用户导入行上下文，保留原始 Sheet、Excel 行号和表头列号用于错误标注。 */
    private record UserImportRow(String sheetName, int rowNumber, Row row, Map<String, Integer> header,
        DataFormatter formatter)
    {
        private String value(String columnName)
        {
            return rawValue(columnName).trim();
        }

        /** 文本联系号码保留原单元格字符，其他业务字段继续使用原有去空格规则。 */
        private String rawValue(String columnName)
        {
            Integer columnIndex = header.get(columnName);
            return columnIndex == null ? "" : formatter.formatCellValue(row.getCell(columnIndex));
        }

        private boolean hasValue(String columnName)
        {
            return StringUtils.isNotEmpty(value(columnName));
        }

        private Integer columnNumber(String columnName)
        {
            Integer columnIndex = header.get(columnName);
            return columnIndex == null ? null : columnIndex + 1;
        }
    }

    /** 旧文本导入失败时生成可下载错误明细工作簿，不改变成功导入契约。 */
    private Map<String, Object> importErrorResult(byte[] workbookBytes, String originalFilename,
        int total, String message)
    {
        List<ErrorDetail> details = ExcelImportErrorFileUtils.errorDetailsFromMessage(message);
        return importErrorResult(workbookBytes, originalFilename, total, message, details);
    }

    private Map<String, Object> importErrorResult(byte[] workbookBytes, String originalFilename,
        int total, String message, List<ErrorDetail> details)
    {
        Map<String, Object> result = new LinkedHashMap<>();
        int failed = Math.max(details.size(), 1);
        result.put("total", total);
        result.put("success", 0);
        result.put("failed", failed);
        result.put("failedCount", total);
        result.put("errorCount", failed);
        result.put("errors", details);
        result.put("errorRowCount", ExcelImportErrorFileUtils.countErrorRows(details));
        result.put("message", message);
        try
        {
            result.put("errorFileName", ExcelImportErrorFileUtils.markAndSaveDetails(workbookBytes,
                originalFilename, new ImportSummary(total, 0, total, 0, null, message, null, null),
                details));
            result.put("errorWorkbookMode", hasCellMarks(details) ? "row_marked" : "file_summary");
        }
        catch (Exception e)
        {
            logger.error("用户导入错误文件生成失败", e);
            result.put("message", message + "；错误文件生成失败，请联系管理员");
        }
        return result;
    }

    private boolean hasCellMarks(List<ErrorDetail> details)
    {
        return details.stream().anyMatch(detail -> detail != null && detail.sheetName() != null
            && detail.rowNumber() != null && detail.columnIndex() != null);
    }
}
