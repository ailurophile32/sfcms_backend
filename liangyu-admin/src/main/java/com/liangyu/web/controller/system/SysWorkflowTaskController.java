package com.liangyu.web.controller.system;

import com.liangyu.common.core.controller.BaseController;
import com.liangyu.common.core.domain.AjaxResult;
import com.liangyu.common.utils.SecurityUtils;
import com.liangyu.system.service.ISysWorkflowInstanceService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** 当前登录用户的流程待办通知入口，只允许读取和更新本人的任务。 */
@RestController
@RequestMapping("/system/workflow-task")
public class SysWorkflowTaskController extends BaseController
{
    @Autowired
    private ISysWorkflowInstanceService workflowInstanceService;

    /** 查询当前用户仍处于待办状态的顶部通知。 */
    @GetMapping("/notices")
    public AjaxResult notices()
    {
        return success(workflowInstanceService.selectPendingTaskNotices(SecurityUtils.getUserId()));
    }

    /** 标记当前用户自己的待办通知为已读，用户ID不由前端传入。 */
    @PutMapping("/notices/{taskId}/read")
    public AjaxResult readNotice(@PathVariable Long taskId)
    {
        return toAjax(workflowInstanceService.markWorkflowTaskRead(taskId, SecurityUtils.getUserId()));
    }
}
