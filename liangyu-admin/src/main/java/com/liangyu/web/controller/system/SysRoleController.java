package com.liangyu.web.controller.system;

import java.io.ByteArrayInputStream;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotBlank;
import jakarta.servlet.http.HttpServletResponse;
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
import com.liangyu.common.core.page.TableDataInfo;
import com.liangyu.common.enums.BusinessType;
import com.liangyu.common.exception.ServiceException;
import com.liangyu.common.utils.poi.ExcelImportErrorFileUtils;
import com.liangyu.common.utils.poi.ExcelImportErrorFileUtils.ErrorDetail;
import com.liangyu.common.utils.poi.ExcelImportErrorFileUtils.ImportSummary;
import com.liangyu.common.utils.poi.ExcelUtil;
import com.liangyu.framework.web.service.SysPermissionService;
import com.liangyu.framework.web.service.TokenService;
import com.liangyu.system.domain.SysUserRole;
import com.liangyu.system.service.ISysDeptService;
import com.liangyu.system.service.ISysRoleService;
import com.liangyu.system.service.ISysUserService;

/**
 * 角色信息
 * 
 * @author liangyu
 */
@RestController
@RequestMapping("/system/role")
public class SysRoleController extends BaseController
{
    @Autowired
    private ISysRoleService roleService;

    @Autowired
    private TokenService tokenService;

    @Autowired
    private SysPermissionService permissionService;

    @Autowired
    private ISysUserService userService;

    @Autowired
    private ISysDeptService deptService;

    @PreAuthorize("@ss.hasPermi('system:role:list')")
    @GetMapping("/list")
    public TableDataInfo list(SysRole role)
    {
        startPage();
        List<SysRole> list = roleService.selectRoleList(role);
        return getDataTable(list);
    }

    @Log(title = "角色管理", businessType = BusinessType.EXPORT)
    @PreAuthorize("@ss.hasPermi('system:role:export')")
    @PostMapping("/export")
    public void export(HttpServletResponse response, SysRole role)
    {
        List<SysRole> list = roleService.selectRoleList(role);
        ExcelUtil<SysRole> util = new ExcelUtil<SysRole>(SysRole.class);
        util.exportExcel(response, list, "角色数据");
    }

    @Log(title = "角色管理", businessType = BusinessType.IMPORT)
    @PreAuthorize("@ss.hasPermi('system:role:import')")
    @PostMapping("/importData")
    public AjaxResult importData(MultipartFile file, boolean updateSupport) throws Exception
    {
        byte[] workbookBytes = file.getBytes();
        ExcelUtil<SysRole> util = new ExcelUtil<SysRole>(SysRole.class);
        List<SysRole> roleList = List.of();
        try
        {
            roleList = util.importExcel(new ByteArrayInputStream(workbookBytes));
            String message = roleService.importRole(roleList, updateSupport, getUsername());
            return success(message);
        }
        catch (ServiceException e)
        {
            return AjaxResult.error(e.getMessage(),
                importErrorResult(workbookBytes, file.getOriginalFilename(), roleList.size(), e.getMessage()));
        }
        catch (Exception e)
        {
            return AjaxResult.error(e.getMessage(),
                importErrorResult(workbookBytes, file.getOriginalFilename(), roleList.size(), e.getMessage()));
        }
    }

    @PostMapping("/importTemplate")
    public void importTemplate(HttpServletResponse response)
    {
        ExcelUtil<SysRole> util = new ExcelUtil<SysRole>(SysRole.class);
        util.importTemplateExcel(response, "角色数据");
    }

    /**
     * 获取远程搜索角色候选。
     */
    @PreAuthorize("@ss.hasPermi('system:role:query')")
    @GetMapping("/options")
    public AjaxResult options(@RequestParam(required = false) String keyword,
            @RequestParam(required = false) String ids,
            @RequestParam(required = false) Integer pageNum,
            @RequestParam(required = false) Integer pageSize)
    {
        SysRole role = new SysRole();
        role.setFilter(keyword);
        return success(roleService.selectRoleOptions(role, ids, pageNum, pageSize));
    }

    /**
     * 根据角色编号获取详细信息
     */
    @PreAuthorize("@ss.hasPermi('system:role:query')")
    @GetMapping(value = "/{roleId}")
    public AjaxResult getInfo(@PathVariable Long roleId)
    {
        roleService.checkRoleDataScope(roleId);
        return success(roleService.selectRoleById(roleId));
    }

    /**
     * 新增角色
     */
    @PreAuthorize("@ss.hasPermi('system:role:add')")
    @Log(title = "角色管理", businessType = BusinessType.INSERT)
    @PostMapping
    public AjaxResult add(@Validated @RequestBody SysRole role)
    {
        if (!roleService.checkRoleNameUnique(role))
        {
            return error("新增角色'" + role.getRoleName() + "'失败，角色名称已存在");
        }
        else if (!roleService.checkRoleKeyUnique(role))
        {
            return error("新增角色'" + role.getRoleName() + "'失败，角色权限已存在");
        }
        role.setCreateBy(getUsername());
        return toAjax(roleService.insertRole(role));

    }

    /**
     * 修改保存角色
     */
    @PreAuthorize("@ss.hasPermi('system:role:edit')")
    @Log(title = "角色管理", businessType = BusinessType.UPDATE)
    @PutMapping
    public AjaxResult edit(@Validated @RequestBody SysRole role)
    {
        roleService.checkRoleAllowed(role);
        roleService.checkRoleDataScope(role.getRoleId());
        if (!roleService.checkRoleNameUnique(role))
        {
            return error("修改角色'" + role.getRoleName() + "'失败，角色名称已存在");
        }
        else if (!roleService.checkRoleKeyUnique(role))
        {
            return error("修改角色'" + role.getRoleName() + "'失败，角色权限已存在");
        }
        role.setUpdateBy(getUsername());
        
        if (roleService.updateRole(role) > 0)
        {
            // 刷新所有持有该角色的在线用户权限
            tokenService.refreshPermissionByRoleId(role.getRoleId(), permissionService);
            return success();
        }
        return error("修改角色'" + role.getRoleName() + "'失败，请联系管理员");
    }

    /**
     * 修改保存数据权限
     */
    @PreAuthorize("@ss.hasPermi('system:role:edit')")
    @Log(title = "角色管理", businessType = BusinessType.UPDATE)
    @PutMapping("/dataScope")
    public AjaxResult dataScope(@RequestBody SysRole role)
    {
        roleService.checkRoleAllowed(role);
        roleService.checkRoleDataScope(role.getRoleId());
        return toAjax(roleService.authDataScope(role));
    }

    /**
     * 状态修改
     */
    @PreAuthorize("@ss.hasPermi('system:role:edit')")
    @Log(title = "角色管理", businessType = BusinessType.UPDATE)
    @PutMapping("/changeStatus")
    public AjaxResult changeStatus(@RequestBody SysRole role)
    {
        roleService.checkRoleAllowed(role);
        roleService.checkRoleDataScope(role.getRoleId());
        role.setUpdateBy(getUsername());
        return toAjax(roleService.updateRoleStatus(role));
    }

    /**
     * 批量状态修改
     */
    @PreAuthorize("@ss.hasPermi('system:role:edit')")
    @Log(title = "角色管理", businessType = BusinessType.UPDATE)
    @PutMapping("/batchChangeStatus")
    public AjaxResult batchChangeStatus(@Validated @RequestBody RoleStatusBatchRequest request)
    {
        return toAjax(roleService.batchUpdateRoleStatus(request.getRoleIds(), request.getStatus(), getUsername()));
    }

    /**
     * 删除角色
     */
    @PreAuthorize("@ss.hasPermi('system:role:remove')")
    @Log(title = "角色管理", businessType = BusinessType.DELETE)
    @DeleteMapping("/{roleIds}")
    public AjaxResult remove(@PathVariable Long[] roleIds)
    {
        return toAjax(roleService.deleteRoleByIds(roleIds));
    }

    /**
     * 获取角色选择框列表
     */
    @PreAuthorize("@ss.hasPermi('system:role:query')")
    @GetMapping("/optionselect")
    public AjaxResult optionselect()
    {
        return success(roleService.selectRoleAll());
    }

    /**
     * 查询已分配用户角色列表
     */
    @PreAuthorize("@ss.hasPermi('system:role:list')")
    @GetMapping("/authUser/allocatedList")
    public TableDataInfo allocatedList(SysUser user)
    {
        startPage();
        List<SysUser> list = userService.selectAllocatedList(user);
        return getDataTable(list);
    }

    /**
     * 查询未分配用户角色列表
     */
    @PreAuthorize("@ss.hasPermi('system:role:list')")
    @GetMapping("/authUser/unallocatedList")
    public TableDataInfo unallocatedList(SysUser user)
    {
        startPage();
        List<SysUser> list = userService.selectUnallocatedList(user);
        return getDataTable(list);
    }

    /**
     * 取消授权用户
     */
    @PreAuthorize("@ss.hasPermi('system:role:edit')")
    @Log(title = "角色管理", businessType = BusinessType.GRANT)
    @PutMapping("/authUser/cancel")
    public AjaxResult cancelAuthUser(@RequestBody SysUserRole userRole)
    {
        return toAjax(roleService.deleteAuthUser(userRole));
    }

    /**
     * 批量取消授权用户
     */
    @PreAuthorize("@ss.hasPermi('system:role:edit')")
    @Log(title = "角色管理", businessType = BusinessType.GRANT)
    @PutMapping("/authUser/cancelAll")
    public AjaxResult cancelAuthUserAll(Long roleId, Long[] userIds)
    {
        return toAjax(roleService.deleteAuthUsers(roleId, userIds));
    }

    /**
     * 批量选择用户授权
     */
    @PreAuthorize("@ss.hasPermi('system:role:edit')")
    @Log(title = "角色管理", businessType = BusinessType.GRANT)
    @PutMapping("/authUser/selectAll")
    public AjaxResult selectAuthUserAll(Long roleId, Long[] userIds)
    {
        roleService.checkRoleDataScope(roleId);
        return toAjax(roleService.insertAuthUsers(roleId, userIds));
    }

    /**
     * 获取对应角色部门树列表
     */
    @PreAuthorize("@ss.hasPermi('system:role:query')")
    @GetMapping(value = "/deptTree/{roleId}")
    public AjaxResult deptTree(@PathVariable("roleId") Long roleId)
    {
        AjaxResult ajax = AjaxResult.success();
        ajax.put("checkedKeys", deptService.selectDeptListByRoleId(roleId));
        ajax.put("depts", deptService.selectDeptTreeList(new SysDept()));
        return ajax;
    }

    public static class RoleStatusBatchRequest
    {
        @NotEmpty(message = "角色ID不能为空")
        private Long[] roleIds;

        @NotBlank(message = "角色状态不能为空")
        private String status;

        public Long[] getRoleIds()
        {
            return roleIds;
        }

        public void setRoleIds(Long[] roleIds)
        {
            this.roleIds = roleIds;
        }

        public String getStatus()
        {
            return status;
        }

        public void setStatus(String status)
        {
            this.status = status;
        }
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
