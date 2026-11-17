package com.liangyu.system.service;

import com.liangyu.system.enums.BusinessFormKey;
import com.liangyu.system.mapper.SysMenuMapper;
import com.liangyu.system.utils.SupplierBusinessScope;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

/** 新菜单以数据库中的稳定权限标识绑定，保留历史表单菜单ID兼容。 */
@Service
public class BusinessFormMenuService
{
    @Autowired private SysMenuMapper menuMapper;

    public static Long resolve(BusinessFormKey form)
    {
        if (form == null) return null;
        if (form != BusinessFormKey.SUPPLIER_WITNESS_NOTICE) return form.legacyMenuId();
        return com.liangyu.common.utils.spring.SpringUtils.getBean(BusinessFormMenuService.class).menuId(form);
    }

    public static BusinessFormKey resolveForm(Long id)
    {
        BusinessFormKey form = BusinessFormKey.fromMenuId(id);
        if (form != null || id == null) return form;
        return com.liangyu.common.utils.spring.SpringUtils.getBean(BusinessFormMenuService.class).fromMenuId(id);
    }

    public Long menuId(BusinessFormKey form)
    {
        if (form == null) return null;
        if (form != BusinessFormKey.SUPPLIER_WITNESS_NOTICE) return form.legacyMenuId();
        String key = BusinessFormMenuService.class.getName() + ".supplierNoticeMenu";
        var request = SupplierBusinessScope.request();
        if (request != null && request.getAttribute(key) instanceof Long id) return id;
        Long id = menuMapper.selectMenuIdByPermission("planManagement:supplierWitnessNotice:list");
        if (request != null && id != null) request.setAttribute(key, id);
        return id;
    }

    public BusinessFormKey fromMenuId(Long id)
    {
        BusinessFormKey legacy = BusinessFormKey.fromMenuId(id);
        if (legacy != null) return legacy;
        return id != null && id.equals(menuId(BusinessFormKey.SUPPLIER_WITNESS_NOTICE))
                ? BusinessFormKey.SUPPLIER_WITNESS_NOTICE : null;
    }
}
