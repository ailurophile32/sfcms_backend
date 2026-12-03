package com.liangyu.web.controller.basic;

import jakarta.validation.Valid;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import com.liangyu.common.annotation.Log;
import com.liangyu.common.core.controller.BaseController;
import com.liangyu.common.core.domain.AjaxResult;
import com.liangyu.common.enums.BusinessType;
import com.liangyu.system.domain.dto.SfStandardProcessTemplateSync.Request;
import com.liangyu.system.service.impl.SfStandardProcessTemplateSyncService;

/** 独立同步授权同时覆盖来源预览、冲突预检和确认，不借用普通新增或编辑权限。 */
@RestController
@RequestMapping("/basicSettings/standardProcessTemplate/sync")
@PreAuthorize("@ss.hasPermi('basicSettings:standardProcessTemplate:sync')")
public class SfStandardProcessTemplateSyncController extends BaseController
{
    private final SfStandardProcessTemplateSyncService service;
    public SfStandardProcessTemplateSyncController(SfStandardProcessTemplateSyncService service) { this.service = service; }

    @GetMapping("/preview")
    public AjaxResult preview() { return success(service.preview()); }

    @PostMapping("/check")
    public AjaxResult check(@Valid @RequestBody Request request) { return success(service.check(request)); }

    @Log(title = "见证点模板名称同步", businessType = BusinessType.UPDATE)
    @PostMapping
    public AjaxResult synchronize(@Valid @RequestBody Request request)
    {
        return success(service.synchronize(request, getUserId(), getUsername()));
    }
}
