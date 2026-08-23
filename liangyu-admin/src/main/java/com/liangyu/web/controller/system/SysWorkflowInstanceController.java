package com.liangyu.web.controller.system;

import com.liangyu.common.core.controller.BaseController;
import com.liangyu.common.core.domain.AjaxResult;
import com.liangyu.common.utils.SecurityUtils;
import com.liangyu.system.domain.dto.SysWorkflowCommunicateRequest;
import com.liangyu.system.service.ISysWorkflowInstanceService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** Runtime workflow instance APIs that are independent from concrete business forms. */
@RestController
@RequestMapping("/system/workflow-instance")
public class SysWorkflowInstanceController extends BaseController
{
    @Autowired
    private ISysWorkflowInstanceService workflowInstanceService;

    @GetMapping("/{instanceId}/messages")
    public AjaxResult messages(@PathVariable Long instanceId)
    {
        return success(workflowInstanceService.selectWorkflowMessagesByInstanceId(instanceId, SecurityUtils.getUserId()));
    }

    @PostMapping("/{instanceId}/communicate")
    public AjaxResult communicate(@PathVariable Long instanceId, @RequestBody SysWorkflowCommunicateRequest request)
    {
        workflowInstanceService.communicateWorkflowInstance(instanceId,
                request == null || request.getExpectedNodeIndex() == null ? -1 : request.getExpectedNodeIndex(),
                request == null ? null : request.getReplyToMessageId(),
                request == null ? null : request.getRecipientUserIds(),
                request == null ? null : request.getContent(),
                request == null ? null : request.getAttachmentJson(),
                SecurityUtils.getUserId(), SecurityUtils.getUsername(), SecurityUtils.getUsername());
        return success();
    }
}
