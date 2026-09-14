package com.liangyu.web.controller.system;

import java.util.List;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.validation.annotation.Validated;
import jakarta.validation.groups.Default;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import com.liangyu.common.annotation.Log;
import com.liangyu.common.core.controller.BaseController;
import com.liangyu.common.core.domain.AjaxResult;
import com.liangyu.common.core.page.TableDataInfo;
import com.liangyu.common.enums.BusinessType;
import com.liangyu.system.domain.SfDictData;
import com.liangyu.system.service.ISfDictDataService;

/**
 * 业务数据字典项。
 */
@RestController
@RequestMapping("/system/business-dict/data")
public class SfDictDataController extends BaseController
{
    @Autowired
    private ISfDictDataService dictDataService;

    @PreAuthorize("@ss.hasPermi('system:businessDict:list')")
    @GetMapping("/list")
    public TableDataInfo list(SfDictData dictData)
    {
        startPage();
        List<SfDictData> list = dictDataService.selectDictDataList(dictData);
        return getDataTable(list);
    }

    @PreAuthorize("@ss.hasPermi('system:businessDict:query')")
    @GetMapping(value = "/{dictCode}")
    public AjaxResult getInfo(@PathVariable Long dictCode)
    {
        return success(dictDataService.selectDictDataById(dictCode));
    }

    @GetMapping(value = "/type/{menuId}/{dictType}")
    public AjaxResult dictType(@PathVariable Long menuId, @PathVariable String dictType)
    {
        return success(dictDataService.selectDictDataByType(menuId, dictType));
    }

    /** 菜单页大型业务字典远程选项，不要求字典管理权限。 */
    @GetMapping(value = "/options/{menuId}/{dictType}")
    public AjaxResult remoteOptions(@PathVariable Long menuId, @PathVariable String dictType,
            @RequestParam(required = false) String keyword,
            @RequestParam(defaultValue = "1") int pageNum,
            @RequestParam(defaultValue = "20") int pageSize,
            @RequestParam(required = false) Long selectedValue)
    {
        return success(dictDataService.selectRemoteDictOptions(menuId, dictType, keyword,
                pageNum, pageSize, selectedValue));
    }

    @GetMapping(value = "/type/{dictType}")
    public AjaxResult dictType(@PathVariable String dictType)
    {
        return success(dictDataService.selectDictDataByDictType(dictType));
    }

    @PreAuthorize("@ss.hasPermi('system:businessDict:add')")
    @Log(title = "业务数据字典项", businessType = BusinessType.INSERT)
    @PostMapping
    public AjaxResult add(@Validated({Default.class, SfDictData.DirectSave.class}) @RequestBody SfDictData dict)
    {
        if (!dictDataService.checkDictDataUnique(dict))
        {
            return error("新增字典项'" + dict.getDictLabel() + "'失败，存储值已存在");
        }
        dict.setCreateBy(getUsername());
        return toAjax(dictDataService.insertDictData(dict));
    }

    @PreAuthorize("@ss.hasPermi('system:businessDict:edit')")
    @Log(title = "业务数据字典项", businessType = BusinessType.UPDATE)
    @PutMapping
    public AjaxResult edit(@Validated({Default.class, SfDictData.DirectSave.class}) @RequestBody SfDictData dict)
    {
        if (!dictDataService.checkDictDataUnique(dict))
        {
            return error("修改字典项'" + dict.getDictLabel() + "'失败，存储值已存在");
        }
        dict.setUpdateBy(getUsername());
        return toAjax(dictDataService.updateDictData(dict));
    }

    @PreAuthorize("@ss.hasPermi('system:businessDict:remove')")
    @Log(title = "业务数据字典项", businessType = BusinessType.DELETE)
    @DeleteMapping("/{dictCodes}")
    public AjaxResult remove(@PathVariable Long[] dictCodes)
    {
        return toAjax(dictDataService.deleteDictDataByIds(dictCodes));
    }
}
