package com.liangyu.web.controller.system;

import java.io.ByteArrayInputStream;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import jakarta.servlet.http.HttpServletResponse;
import org.apache.commons.lang3.ArrayUtils;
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
import com.liangyu.common.core.page.PageDomain;
import com.liangyu.common.core.page.TableDataInfo;
import com.liangyu.common.core.page.TableSupport;
import com.liangyu.common.enums.BusinessType;
import com.liangyu.common.exception.ServiceException;
import com.liangyu.common.utils.PageUtils;
import com.liangyu.common.utils.SecurityUtils;
import com.liangyu.common.utils.StringUtils;
import com.liangyu.common.utils.poi.ExcelImportErrorFileUtils;
import com.liangyu.common.utils.poi.ExcelImportErrorFileUtils.ErrorDetail;
import com.liangyu.common.utils.poi.ExcelImportErrorFileUtils.ImportSummary;
import com.liangyu.common.utils.poi.ExcelUtil;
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
    private static final String DEFAULT_USER_PASSWORD = "sfjz@123";

    @Autowired
    private ISysUserService userService;

    @Autowired
    private ISysRoleService roleService;

    @Autowired
    private ISysDeptService deptService;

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
    @PreAuthorize("@ss.hasPermi('system:user:list')")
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
            @RequestParam(required = false) Integer pageSize)
    {
        SysUser user = new SysUser();
        user.setFilter(keyword);
        user.setRoleId(roleId);
        user.getParams().put("workArea", workArea);
        user.setExternalCompany(externalCompany);
        user.setExternalDept(externalDept);
        user.setStatus(status);
        user.setActiveFlag(activeFlag);
        return success(userService.selectUserOptions(user, ids, deptIds, pageNum, pageSize));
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

    @Log(title = "用户管理", businessType = BusinessType.EXPORT)
    @PreAuthorize("@ss.hasPermi('system:user:export')")
    @PostMapping("/export")
    public void export(HttpServletResponse response, SysUser user)
    {
        List<SysUser> list = userService.selectUserList(user);
        ExcelUtil<SysUser> util = new ExcelUtil<SysUser>(SysUser.class);
        util.exportExcel(response, list, "用户数据");
    }

    @Log(title = "用户管理", businessType = BusinessType.IMPORT)
    @PreAuthorize("@ss.hasPermi('system:user:import')")
    @PostMapping("/importData")
    public AjaxResult importData(MultipartFile file, boolean updateSupport) throws Exception
    {
        byte[] workbookBytes = file.getBytes();
        ExcelUtil<SysUser> util = new ExcelUtil<SysUser>(SysUser.class);
        List<SysUser> userList = List.of();
        try
        {
            util.validateImportHeaders(new ByteArrayInputStream(workbookBytes), "工号", "用户名称");
            userList = util.importExcel(new ByteArrayInputStream(workbookBytes));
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
            return AjaxResult.error(e.getMessage(),
                importErrorResult(workbookBytes, file.getOriginalFilename(), userList.size(), e.getMessage()));
        }
    }

    @PostMapping("/importTemplate")
    public void importTemplate(HttpServletResponse response)
    {
        ExcelUtil<SysUser> util = new ExcelUtil<SysUser>(SysUser.class);
        util.importTemplateExcel(response, "用户数据");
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
            return error("新增用户'" + user.getUserName() + "'失败，工号已存在");
        }
        else if (StringUtils.isNotEmpty(user.getPhonenumber()) && !userService.checkPhoneUnique(user))
        {
            return error("新增用户'" + user.getUserName() + "'失败，手机号码已存在");
        }
        else if (StringUtils.isNotEmpty(user.getEmail()) && !userService.checkEmailUnique(user))
        {
            return error("新增用户'" + user.getUserName() + "'失败，邮箱账号已存在");
        }
        user.setCreateBy(getUsername());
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
            return error("修改用户'" + user.getUserName() + "'失败，工号已存在");
        }
        else if (StringUtils.isNotEmpty(user.getPhonenumber()) && !userService.checkPhoneUnique(user))
        {
            return error("修改用户'" + user.getUserName() + "'失败，手机号码已存在");
        }
        else if (StringUtils.isNotEmpty(user.getEmail()) && !userService.checkEmailUnique(user))
        {
            return error("修改用户'" + user.getUserName() + "'失败，邮箱账号已存在");
        }
        user.setUpdateBy(getUsername());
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
        user.setUpdateBy(getUsername());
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
        user.setUpdateBy(getUsername());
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
        user.setUpdateBy(getUsername());
        return toAjax(userService.updateUserActiveFlag(user));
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

    /** 旧文本导入失败时生成可下载错误明细工作簿，不改变成功导入契约。 */
    private Map<String, Object> importErrorResult(byte[] workbookBytes, String originalFilename,
        int total, String message)
    {
        List<ErrorDetail> details = ExcelImportErrorFileUtils.errorDetailsFromMessage(message);
        Map<String, Object> result = new LinkedHashMap<>();
        int failed = Math.max(details.size(), 1);
        result.put("total", total);
        result.put("success", 0);
        result.put("failed", failed);
        result.put("failedCount", failed);
        result.put("errorCount", failed);
        result.put("errors", details);
        result.put("message", message);
        try
        {
            result.put("errorFileName", ExcelImportErrorFileUtils.markAndSaveDetails(workbookBytes,
                originalFilename, new ImportSummary(total, 0, failed, 0, null, message, null, null),
                details));
            result.put("errorWorkbookMode", "file_summary");
        }
        catch (Exception e)
        {
            result.put("message", message + "；错误文件生成失败：" + e.getMessage());
        }
        return result;
    }
}
