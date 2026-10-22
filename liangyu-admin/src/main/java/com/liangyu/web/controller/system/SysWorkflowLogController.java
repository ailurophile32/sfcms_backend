package com.liangyu.web.controller.system;

import com.liangyu.common.core.controller.BaseController;
import com.liangyu.common.core.page.PageDomain;
import com.liangyu.common.core.page.TableDataInfo;
import com.liangyu.common.core.page.TableSupport;
import com.liangyu.common.utils.PageUtils;
import com.liangyu.system.domain.SysWorkflowLog;
import com.liangyu.system.service.ISysWorkflowInstanceService;
import com.liangyu.system.utils.SysWorkflowOrderBy;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** 流程审计日志查询入口，不承载待办状态或通知操作。 */
@RestController
@RequestMapping("/system/workflow-log")
public class SysWorkflowLogController extends BaseController
{
    @Autowired
    private ISysWorkflowInstanceService workflowInstanceService;

    /** 按流程、业务单、处理人和时间分页查询流程日志。 */
    @PreAuthorize("@ss.hasPermi('system:workflowLog:list')")
    @GetMapping("/list")
    public TableDataInfo list(SysWorkflowLog workflowLog)
    {
        PageDomain pageDomain = TableSupport.buildPageRequest();
        PageUtils.startPage(SysWorkflowOrderBy.resolveLogOrderBy(
                pageDomain.getOrderByColumn(), pageDomain.getIsAsc()));
        return getDataTable(workflowInstanceService.selectWorkflowLogList(workflowLog));
    }
}
