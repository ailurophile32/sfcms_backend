package com.liangyu.web.controller.plan;

import com.liangyu.common.annotation.Log;
import com.liangyu.common.core.controller.BaseController;
import com.liangyu.common.core.domain.AjaxResult;
import com.liangyu.common.enums.BusinessType;
import com.liangyu.system.service.impl.SupplierNuclearPlanImportService;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

/** 供方列表Word导入与厂内明细解析分离，权限只由供方菜单决定。 */
@RestController
@RequestMapping("/planManagement/supplierNuclearQualityPlan/import")
public class SupplierNuclearPlanImportController extends BaseController
{
    private final SupplierNuclearPlanImportService imports;
    public SupplierNuclearPlanImportController(SupplierNuclearPlanImportService imports) { this.imports = imports; }

    @PostMapping("/preview")
    @PreAuthorize("@ss.hasPermi('planManagement:supplierNuclearQualityPlan:import')")
    public AjaxResult preview(@RequestParam("file") MultipartFile file)
    {
        return success(imports.preview(file, getUserId()));
    }

    @PostMapping("/confirm")
    @Log(title = "供方核电质量计划导入", businessType = BusinessType.IMPORT)
    @PreAuthorize("@ss.hasPermi('planManagement:supplierNuclearQualityPlan:import')")
    public AjaxResult confirm(@RequestParam("file") MultipartFile file, @RequestParam String previewToken,
            @RequestParam String metadata)
    {
        return success(imports.confirm(file, previewToken, metadata, getUserId(), getUsername()));
    }
}
