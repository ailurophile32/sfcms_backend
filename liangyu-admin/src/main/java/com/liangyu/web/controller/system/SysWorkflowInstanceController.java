package com.liangyu.web.controller.system;

import com.liangyu.common.core.controller.BaseController;
import com.liangyu.common.core.domain.AjaxResult;
import com.liangyu.common.utils.SecurityUtils;
import com.liangyu.system.domain.dto.SysWorkflowCommunicateRequest;
import com.liangyu.system.domain.dto.SysWorkflowTransferRequest;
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

    /** 选人即时校验不写消息、不授予权限；发送接口仍会重新检查全部接收人。 */
    @PostMapping("/{instanceId}/communicate/validate-recipients")
    public AjaxResult validateRecipients(@PathVariable Long instanceId, @RequestBody SysWorkflowCommunicateRequest request)
    {
        return success(workflowInstanceService.validateWorkflowCommunicationRecipients(instanceId,
                request == null ? null : request.getRecipientUserIds(), SecurityUtils.getUserId()));
    }

    /** 转办只操作当前登录用户自己的待办，目标用户由服务端校验有效性。 */
    @PostMapping("/{instanceId}/transfer")
    public AjaxResult transfer(@PathVariable Long instanceId, @RequestBody SysWorkflowTransferRequest request)
    {
        workflowInstanceService.transferCurrentWorkflowTask(instanceId,
                request == null || request.getExpectedNodeIndex() == null ? -1 : request.getExpectedNodeIndex(),
                request == null ? null : request.getTargetUserId(), SecurityUtils.getUserId(),
                SecurityUtils.getUsername(), request == null ? null : request.getOpinion(), SecurityUtils.getUsername());
        return success();
    }
}
