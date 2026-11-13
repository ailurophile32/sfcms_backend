package com.liangyu.web.controller.system;

import java.io.ByteArrayInputStream;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotBlank;
import jakarta.servlet.http.HttpServletResponse;
import org.apache.commons.lang3.StringUtils;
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
import com.liangyu.common.constant.HttpStatus;
import com.liangyu.common.constant.UserConstants;
import com.liangyu.common.core.controller.BaseController;
import com.liangyu.common.core.domain.AjaxResult;
import com.liangyu.common.core.domain.entity.SysDept;
import com.liangyu.common.core.domain.entity.SysRole;
import com.liangyu.common.core.domain.entity.SysUser;
import com.liangyu.common.core.page.PageDomain;
import com.liangyu.common.core.page.TableSupport;
import com.liangyu.common.core.page.TableDataInfo;
import com.liangyu.common.enums.BusinessType;
import com.liangyu.common.exception.ServiceException;
import com.liangyu.common.utils.PageUtils;
import com.liangyu.common.utils.ExceptionMessages;
import com.liangyu.common.utils.poi.ExcelImportErrorFileUtils;
import com.liangyu.common.utils.poi.ExcelImportErrorFileUtils.ErrorDetail;
import com.liangyu.common.utils.poi.ExcelImportErrorFileUtils.ImportSummary;
import com.liangyu.common.utils.poi.ExcelUtil;
import com.liangyu.framework.web.service.SysPermissionService;
import com.liangyu.framework.web.service.TokenService;
import com.liangyu.system.domain.SysUserRole;
import com.liangyu.system.domain.vo.SysRoleCurrentViewExportRequest;
import com.liangyu.system.utils.SfBusinessListOrderBy;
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
    @org.springframework.beans.factory.annotation.Autowired
    private com.liangyu.system.service.impl.SfImportTemplateService importTemplateService;

    /** 导入模板版本，模板表头或结构变化时提升，文件名随之变为 {业务名}导入模板_v{版本}.xlsx。 */
    private static final int IMPORT_TEMPLATE_VERSION = 1;

    private static final String[] ROLE_EXCEL_FIELDS = { "roleName", "remark", "status" };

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
        PageDomain page = TableSupport.buildPageRequest();
        // 服务端覆盖内部排序上下文，Mapper 只消费固定白名单结果。
        role.getParams().put("pageOrderBy", SfBusinessListOrderBy.resolveRole(
            page.getOrderByColumn(), page.getIsAsc()));
        PageUtils.startPage("");
        List<SysRole> list = roleService.selectRoleList(role);
        return getDataTable(list);
    }

    /**
     * 使用原导出路径按角色管理当前最终可见列导出。
     *
     * @param response HTTP响应
     * @param request 严格JSON当前视图请求
     * @return 参数或文件生成错误；成功时文件已写入响应并返回null
     */
    @Log(title = "角色管理", businessType = BusinessType.EXPORT)
    @PreAuthorize("@ss.hasPermi('system:role:export')")
    @PostMapping("/export")
    public Object export(HttpServletResponse response,
            @RequestBody(required = false) SysRoleCurrentViewExportRequest request)
    {
        try
        {
            if (request == null)
            {
                throw new ServiceException("导出参数不能为空", HttpStatus.BAD_REQUEST);
            }
            request.assertNoUnknownFields();
            roleService.exportCurrentView(new SysRole(), response, request);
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

    @Log(title = "角色管理", businessType = BusinessType.IMPORT)
    @PreAuthorize("@ss.hasPermi('system:role:import')")
    @PostMapping("/importData")
    public AjaxResult importData(MultipartFile file, boolean updateSupport) throws Exception
    {
        byte[] workbookBytes = file.getBytes();
        ExcelUtil<SysRole> util = roleExcelUtil();
        List<SysRole> roleList = List.of();
        try
        {
            util.validateImportHeaders(new ByteArrayInputStream(workbookBytes), "角色名称");
            List<RoleImportRow> rows = readRoleImportRows(workbookBytes);
            List<ErrorDetail> rawErrors = validateRoleRawRows(rows);
            if (!rawErrors.isEmpty())
            {
                return AjaxResult.error("导入失败", importErrorResult(workbookBytes, file.getOriginalFilename(),
                    rows.size(), rawErrors, "导入失败"));
            }
            roleList = util.importExcel(new ByteArrayInputStream(workbookBytes));
            normalizeRoleImportDefaults(roleList);
            List<ErrorDetail> errors = validateRoleImportRows(roleList, rows, updateSupport);
            if (!errors.isEmpty())
            {
                return AjaxResult.error("导入失败", importErrorResult(workbookBytes, file.getOriginalFilename(),
                    roleList.size(), errors, "导入失败"));
            }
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
            logger.error("角色导入失败", e);
            String message = ExceptionMessages.importMessage(e);
            return AjaxResult.error(message,
                importErrorResult(workbookBytes, file.getOriginalFilename(), roleList.size(), message));
        }
    }

    @PreAuthorize("@ss.hasPermi('system:role:import')")
    @PostMapping("/importTemplate")
    public void importTemplate(HttpServletResponse response)
    {
        ExcelUtil<SysRole> util = roleExcelUtil();
        util.importTemplateExcel(response, "角色数据", "角色管理", IMPORT_TEMPLATE_VERSION, workbook -> importTemplateService.decorate(workbook, "role"));
    }

    private static ExcelUtil<SysRole> roleExcelUtil()
    {
        ExcelUtil<SysRole> util = new ExcelUtil<SysRole>(SysRole.class);
        util.showColumn(ROLE_EXCEL_FIELDS);
        return util;
    }

    /**
     * 获取角色管理或流程配置可用的远程角色候选，仍按当前用户的数据范围过滤。
     */
    @PreAuthorize("@ss.hasAnyPermi('system:role:query,system:workflowConfig:query')")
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
    private List<RoleImportRow> readRoleImportRows(byte[] workbookBytes) throws Exception
    {
        List<RoleImportRow> rows = new ArrayList<>();
        try (Workbook workbook = WorkbookFactory.create(new ByteArrayInputStream(workbookBytes)))
        {
            Sheet sheet = workbook.getSheetAt(0);
            DataFormatter formatter = new DataFormatter();
            Row headerRow = sheet.getRow(0);
            Map<String, Integer> columns = new HashMap<>();
            if (headerRow != null)
            {
                for (int i = 0; i < headerRow.getLastCellNum(); i++)
                {
                    String header = normalizeHeader(formatter.formatCellValue(headerRow.getCell(i)));
                    if (StringUtils.isNotBlank(header))
                    {
                        columns.put(header, i + 1);
                    }
                }
            }
            for (int i = 1; i <= sheet.getLastRowNum(); i++)
            {
                Row row = sheet.getRow(i);
                if (row != null && hasText(row, formatter))
                {
                    rows.add(new RoleImportRow(sheet.getSheetName(), i + 1, columns, row, formatter));
                }
            }
        }
        return rows;
    }

    private List<ErrorDetail> validateRoleRawRows(List<RoleImportRow> rows)
    {
        List<ErrorDetail> errors = new ArrayList<>();
        Map<String, RoleImportRow> roleNames = new HashMap<>();
        for (RoleImportRow row : rows)
        {
            String roleName = row.value("角色名称");
            if (StringUtils.isBlank(roleName))
            {
                addRoleError(errors, row, "角色名称", "角色名称不能为空");
            }
            else if (markDuplicate(roleNames, roleName, row, "角色名称", errors))
            {
                addRoleError(errors, row, "角色名称", "角色名称在导入文件中重复");
            }
            validateChoice(errors, row, "状态", Set.of("启用", "停用"),
                "状态只能填写：启用、停用");
        }
        return errors;
    }

    private void normalizeRoleImportDefaults(List<SysRole> roles)
    {
        for (SysRole role : roles)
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
        }
    }

    private List<ErrorDetail> validateRoleImportRows(List<SysRole> roles, List<RoleImportRow> rows,
        boolean updateSupport)
    {
        List<ErrorDetail> errors = new ArrayList<>();
        for (int i = 0; i < roles.size(); i++)
        {
            SysRole role = roles.get(i);
            RoleImportRow row = i < rows.size() ? rows.get(i) : null;
            SysRole existingRole = roleService.selectRoleByRoleKey(role.getRoleKey());
            if (existingRole != null)
            {
                if (!updateSupport)
                {
                    addRoleError(errors, row, "角色名称", "角色已存在，如需更新请勾选覆盖已有数据");
                    continue;
                }
                role.setRoleId(existingRole.getRoleId());
                try
                {
                    roleService.checkRoleAllowed(role);
                    roleService.checkRoleDataScope(role.getRoleId());
                }
                catch (ServiceException e)
                {
                    addRoleError(errors, row, "角色名称", e.getMessage());
                }
            }
            if (!roleService.checkRoleNameUnique(role))
            {
                addRoleError(errors, row, "角色名称", "角色名称已存在");
            }
            if (StringUtils.isBlank(role.getStatus()))
            {
                role.setStatus(UserConstants.ROLE_NORMAL);
            }
        }
        return errors;
    }

    private boolean markDuplicate(Map<String, RoleImportRow> seen, String value, RoleImportRow row, String columnName,
        List<ErrorDetail> errors)
    {
        String key = StringUtils.trimToEmpty(value);
        RoleImportRow first = seen.putIfAbsent(key, row);
        if (first == null)
        {
            return false;
        }
        addRoleError(errors, first, columnName, columnName + "在导入文件中重复");
        return true;
    }

    private void validateChoice(List<ErrorDetail> errors, RoleImportRow row, String columnName, Set<String> choices,
        String message)
    {
        String value = row.value(columnName);
        if (StringUtils.isNotBlank(value) && !choices.contains(value))
        {
            addRoleError(errors, row, columnName, message);
        }
    }

    private void addRoleError(List<ErrorDetail> errors, RoleImportRow row, String columnName, String message)
    {
        errors.add(new ErrorDetail(row == null ? null : row.sheetName(), row == null ? null : row.rowNumber(),
            columnName, row == null ? null : row.columnIndex(columnName), message));
    }

    private boolean hasText(Row row, DataFormatter formatter)
    {
        for (int i = 0; i < row.getLastCellNum(); i++)
        {
            if (StringUtils.isNotBlank(formatter.formatCellValue(row.getCell(i))))
            {
                return true;
            }
        }
        return false;
    }

    private String normalizeHeader(String text)
    {
        return StringUtils.defaultString(text).replaceAll("\\s+", "");
    }

    private Map<String, Object> importErrorResult(byte[] workbookBytes, String originalFilename,
        int total, List<ErrorDetail> details, String message)
    {
        Map<String, Object> result = new LinkedHashMap<>();
        int failed = Math.max(details.size(), 1);
        result.put("total", total);
        result.put("success", 0);
        result.put("failed", true);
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
            result.put("errorWorkbookMode", "row_marked");
        }
        catch (Exception e)
        {
            logger.error("角色导入错误文件生成失败", e);
            result.put("message", message + "；错误文件生成失败，请联系管理员");
        }
        return result;
    }

    private Map<String, Object> importErrorResult(byte[] workbookBytes, String originalFilename,
        int total, String message)
    {
        List<ErrorDetail> details = ExcelImportErrorFileUtils.errorDetailsFromMessage(message);
        Map<String, Object> result = new LinkedHashMap<>();
        int failed = Math.max(details.size(), 1);
        result.put("total", total);
        result.put("success", 0);
        result.put("failed", true);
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
            result.put("errorWorkbookMode", details.stream().anyMatch(detail -> detail.rowNumber() != null)
                ? "row_marked" : "file_summary");
        }
        catch (Exception e)
        {
            logger.error("角色导入错误文件生成失败", e);
            result.put("message", message + "；错误文件生成失败，请联系管理员");
        }
        return result;
    }

    private record RoleImportRow(String sheetName, Integer rowNumber, Map<String, Integer> columns, Row row,
        DataFormatter formatter)
    {
        private String value(String columnName)
        {
            Integer columnIndex = columnIndex(columnName);
            return columnIndex == null ? "" : StringUtils.trimToEmpty(
                formatter.formatCellValue(row.getCell(columnIndex - 1)));
        }

        private Integer columnIndex(String columnName)
        {
            return columns.get(StringUtils.defaultString(columnName).replaceAll("\\s+", ""));
        }
    }
}
