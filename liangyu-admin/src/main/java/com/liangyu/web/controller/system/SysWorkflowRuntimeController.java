package com.liangyu.web.controller.system;

import com.liangyu.common.core.controller.BaseController;
import com.liangyu.common.core.domain.AjaxResult;
import com.liangyu.common.utils.SecurityUtils;
import com.liangyu.system.service.ISysWorkflowInstanceService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** Runtime workflow metadata APIs used by both detail pages and list action menus. */
@RestController
@RequestMapping("/system/workflow-runtime")
public class SysWorkflowRuntimeController extends BaseController
{
    @Autowired
    private ISysWorkflowInstanceService workflowInstanceService;

    /** Returns visible and enabled workflow actions for the current user and business record. */
    @GetMapping("/actions")
    public AjaxResult actions(@RequestParam Integer formKey, @RequestParam(required = false) Long businessId,
            @RequestParam(required = false) Long instanceId, @RequestParam(required = false) String scene)
    {
        return success(workflowInstanceService.selectWorkflowRuntimeActions(formKey, businessId, instanceId,
                scene, SecurityUtils.getUserId()));
    }
}
