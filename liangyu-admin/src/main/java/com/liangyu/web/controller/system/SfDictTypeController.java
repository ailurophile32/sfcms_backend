package com.liangyu.web.controller.system;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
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
import org.springframework.web.bind.annotation.RestController;
import com.liangyu.common.annotation.Log;
import com.liangyu.common.constant.HttpStatus;
import com.liangyu.common.core.controller.BaseController;
import com.liangyu.common.core.domain.AjaxResult;
import com.liangyu.common.core.domain.entity.SysMenu;
import com.liangyu.common.core.page.PageDomain;
import com.liangyu.common.core.page.TableSupport;
import com.liangyu.common.core.page.TableDataInfo;
import com.liangyu.common.enums.BusinessType;
import com.liangyu.common.exception.ServiceException;
import com.liangyu.common.utils.PageUtils;
import com.liangyu.system.domain.SfDictType;
import com.liangyu.system.domain.dto.SfBusinessDictSaveRequest;
import com.liangyu.system.domain.vo.SfDictTypeCurrentViewExportRequest;
import com.liangyu.system.utils.SfBusinessListOrderBy;
import com.liangyu.system.service.ISfDictTypeService;
import com.liangyu.system.service.ISysMenuService;

/**
 * 业务数据字典类型。
 */
@RestController
@RequestMapping("/system/business-dict/type")
public class SfDictTypeController extends BaseController
{
    @Autowired
    private ISfDictTypeService dictTypeService;

    @Autowired
    private ISysMenuService menuService;

    @PreAuthorize("@ss.hasPermi('system:businessDict:list')")
    @GetMapping("/list")
    public TableDataInfo list(SfDictType dictType)
    {
        PageDomain page = TableSupport.buildPageRequest();
        // 服务端覆盖内部排序上下文，Mapper 只消费固定白名单结果。
        dictType.getParams().put("pageOrderBy", SfBusinessListOrderBy.resolveBusinessDict(
            page.getOrderByColumn(), page.getIsAsc()));
        PageUtils.startPage("");
        List<SfDictType> list = dictTypeService.selectDictTypeList(dictType);
        return getDataTable(list);
    }

    /**
     * 使用原导出路径按业务数据字典类型主列表当前最终可见列导出。
     *
     * @param response HTTP响应
     * @param request 严格JSON当前视图请求
     * @return 参数或文件生成错误；成功时文件已写入响应并返回null
     */
    @Log(title = "业务数据字典", businessType = BusinessType.EXPORT)
    @PreAuthorize("@ss.hasPermi('system:businessDict:export')")
    @PostMapping("/export")
    public Object export(HttpServletResponse response,
            @RequestBody(required = false) SfDictTypeCurrentViewExportRequest request)
    {
        try
        {
            if (request == null)
            {
                throw new ServiceException("导出参数不能为空", HttpStatus.BAD_REQUEST);
            }
            request.assertNoUnknownFields();
            dictTypeService.exportCurrentView(new SfDictType(), response, request);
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

    @PreAuthorize("@ss.hasPermi('system:businessDict:query')")
    @GetMapping(value = "/{dictId}")
    public AjaxResult getInfo(@PathVariable Long dictId)
    {
        return success(dictTypeService.selectDictTypeById(dictId));
    }

    @GetMapping("/ref-options")
    public AjaxResult refOptions()
    {
        List<SysMenu> menus = menuService.buildMenuTree(menuService.selectMenuList(new SysMenu(), getUserId()));
        return success(toRefOptions(menus));
    }

    @PreAuthorize("@ss.hasPermi('system:businessDict:add')")
    @Log(title = "业务数据字典", businessType = BusinessType.INSERT)
    @PostMapping
    public AjaxResult add(@Validated @RequestBody SfDictType dict)
    {
        if (!dictTypeService.checkDictTypeUnique(dict))
        {
            return error("新增字典'" + dict.getDictName() + "'失败，同一引用页面下字典类型已存在");
        }
        dict.setCreateBy(getUsername());
        dictTypeService.insertDictType(dict);
        return success(dict);
    }

    @PreAuthorize("@ss.hasPermi('system:businessDict:edit')")
    @Log(title = "业务数据字典", businessType = BusinessType.UPDATE)
    @PutMapping
    public AjaxResult edit(@Validated @RequestBody SfDictType dict)
    {
        if (!dictTypeService.checkDictTypeUnique(dict))
        {
            return error("修改字典'" + dict.getDictName() + "'失败，同一引用页面下字典类型已存在");
        }
        dict.setUpdateBy(getUsername());
        return toAjax(dictTypeService.updateDictType(dict));
    }

    /**
     * 新增字典类型、引用页面和最终字典项集合。
     */
    @PreAuthorize("@ss.hasPermi('system:businessDict:add')")
    @Log(title = "业务数据字典", businessType = BusinessType.INSERT)
    @PostMapping("/save")
    public AjaxResult saveAdd(@Validated @RequestBody SfBusinessDictSaveRequest request)
    {
        return success(dictTypeService.insertDictWithItems(request, getUsername()));
    }

    /**
     * 修改字典类型、引用页面和最终字典项集合。
     */
    @PreAuthorize("@ss.hasPermi('system:businessDict:edit')")
    @Log(title = "业务数据字典", businessType = BusinessType.UPDATE)
    @PutMapping("/save")
    public AjaxResult saveEdit(@Validated @RequestBody SfBusinessDictSaveRequest request)
    {
        return success(dictTypeService.updateDictWithItems(request, getUsername()));
    }

    @PreAuthorize("@ss.hasPermi('system:businessDict:edit')")
    @Log(title = "业务数据字典状态", businessType = BusinessType.UPDATE)
    @PutMapping("/status")
    public AjaxResult editStatus(@RequestBody SfDictType dict)
    {
        return toAjax(dictTypeService.updateDictTypeStatus(dict.getDictIds(), dict.getStatus(), getUsername()));
    }

    @PreAuthorize("@ss.hasPermi('system:businessDict:remove')")
    @Log(title = "业务数据字典", businessType = BusinessType.DELETE)
    @DeleteMapping("/{dictIds}")
    public AjaxResult remove(@PathVariable Long[] dictIds)
    {
        dictTypeService.deleteDictTypeByIds(dictIds);
        return success();
    }

    private List<Map<String, Object>> toRefOptions(List<SysMenu> menus)
    {
        List<Map<String, Object>> options = new ArrayList<>();
        if (menus == null)
        {
            return options;
        }
        for (SysMenu menu : menus)
        {
            Map<String, Object> option = toRefOption(menu);
            if (option != null)
            {
                options.add(option);
            }
        }
        return options;
    }

    private Map<String, Object> toRefOption(SysMenu menu)
    {
        if ("F".equals(menu.getMenuType()))
        {
            return null;
        }
        List<Map<String, Object>> children = toRefOptions(menu.getChildren());
        if (!"C".equals(menu.getMenuType()) && children.isEmpty())
        {
            return null;
        }
        Map<String, Object> option = new LinkedHashMap<>();
        option.put("id", String.valueOf(menu.getMenuId()));
        option.put("label", menu.getMenuName());
        option.put("menuId", menu.getMenuId());
        option.put("menuName", menu.getMenuName());
        option.put("menuType", menu.getMenuType());
        option.put("disabled", !"C".equals(menu.getMenuType()));
        if (!children.isEmpty())
        {
            option.put("children", children);
        }
        return option;
    }
}
