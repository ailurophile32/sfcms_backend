package com.liangyu.web.controller.system;

import com.liangyu.common.core.controller.BaseController;
import com.liangyu.common.core.domain.AjaxResult;
import com.liangyu.common.core.page.TableDataInfo;
import com.liangyu.common.utils.SecurityUtils;
import com.liangyu.system.domain.SysWorkflowTask;
import com.liangyu.system.service.ISysWorkflowInstanceService;
import java.util.List;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.web.bind.annotation.RequestBody;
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

    /** 查询当前用户通知待办页顶部统计。 */
    @GetMapping("/summary")
    public AjaxResult summary()
    {
        return success(workflowInstanceService.selectWorkflowTaskSummary(SecurityUtils.getUserId()));
    }

    /** 分页查询当前用户的待办、通知或已办任务。 */
    @GetMapping("/page")
    public TableDataInfo page(SysWorkflowTask query)
    {
        startPage();
        List<SysWorkflowTask> list = workflowInstanceService.selectWorkflowTaskPage(SecurityUtils.getUserId(), query);
        return getDataTable(list);
    }

    /** 标记当前用户自己的待办通知为已读，用户ID不由前端传入。 */
    @PutMapping("/notices/{taskId}/read")
    public AjaxResult readNotice(@PathVariable Long taskId)
    {
        return toAjax(workflowInstanceService.markWorkflowTaskRead(taskId, SecurityUtils.getUserId()));
    }

    /** 标记当前用户自己的待办通知为未读，用户ID不由前端传入。 */
    @PutMapping("/notices/{taskId}/unread")
    public AjaxResult unreadNotice(@PathVariable Long taskId)
    {
        return toAjax(workflowInstanceService.markWorkflowTaskUnread(taskId, SecurityUtils.getUserId()));
    }

    /** 批量标记当前用户自己的指定待办通知为已读。 */
    @PutMapping("/notices/read")
    public AjaxResult readNotices(@RequestBody Long[] taskIds)
    {
        return toAjax(workflowInstanceService.markWorkflowTasksRead(taskIds, SecurityUtils.getUserId()));
    }

    /** 标记当前用户自己的全部待办通知为已读。 */
    @PutMapping("/notices/read-all")
    public AjaxResult readAllNotices()
    {
        return toAjax(workflowInstanceService.markAllWorkflowTasksRead(SecurityUtils.getUserId()));
    }
}
