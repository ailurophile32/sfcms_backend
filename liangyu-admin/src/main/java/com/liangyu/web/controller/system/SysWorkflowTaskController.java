package com.liangyu.web.controller.system;

import com.liangyu.common.constant.UserConstants;
import com.liangyu.common.core.controller.BaseController;
import com.liangyu.common.core.domain.AjaxResult;
import com.liangyu.common.core.domain.entity.SysMenu;
import com.liangyu.common.core.domain.model.LoginUser;
import com.liangyu.common.core.page.TableDataInfo;
import com.liangyu.common.core.page.PageDomain;
import com.liangyu.common.core.page.TableSupport;
import com.liangyu.common.utils.PageUtils;
import com.liangyu.common.utils.SecurityUtils;
import com.liangyu.common.utils.StringUtils;
import com.liangyu.system.domain.SysWorkflowTask;
import com.liangyu.system.enums.BusinessFormKey;
import com.liangyu.system.service.ISysMenuService;
import com.liangyu.system.service.ISysNotificationService;
import com.liangyu.system.service.ISysWorkflowInstanceService;
import com.liangyu.system.utils.SysWorkflowOrderBy;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** 当前登录用户的流程待办通知入口，只允许读取和更新本人的任务。 */
@RestController
@RequestMapping("/system/workflow-task")
public class SysWorkflowTaskController extends BaseController
{
    @Autowired
    private ISysWorkflowInstanceService workflowInstanceService;

    @Autowired
    private ISysMenuService menuService;

    @Autowired
    private ISysNotificationService notificationService;

    /** 前端高频点查版本；版本不变时无需刷新汇总和列表。 */
    @GetMapping("/change-version")
    public AjaxResult changeVersion()
    {
        return success(notificationService.getUserState(SecurityUtils.getUserId()));
    }

    /** 查询业务通知预览，通知中心按统一通知模型展示。 */
    @GetMapping("/business-notices")
    public AjaxResult businessNotices(@RequestParam(required = false) Boolean unreadOnly,
            @RequestParam(defaultValue = "20") Integer limit)
    {
        return success(notificationService.listBusinessNotifications(SecurityUtils.getUserId(), unreadOnly, limit));
    }

    /** 持久化关闭公告条，仅有新增或等级升级时再次出现。 */
    @PutMapping("/banner/dismiss")
    public AjaxResult dismissBanner(@RequestBody Map<String, Number> request)
    {
        Number version = request.get("attentionVersion");
        Number level = request.get("level");
        if (version == null || level == null)
        {
            return error("公告状态参数不完整");
        }
        return toAjax(notificationService.dismissBanner(SecurityUtils.getUserId(), version.longValue(), level.intValue()));
    }

    /** 标记当前用户的一条业务通知为已读或未读。 */
    @PutMapping("/business-notices/{notificationId}/{readStatus}")
    public AjaxResult readBusinessNotice(@PathVariable Long notificationId, @PathVariable Integer readStatus)
    {
        return toAjax(notificationService.markBusinessNotificationRead(notificationId, SecurityUtils.getUserId(),
                Integer.valueOf(1).equals(readStatus)));
    }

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
        PageDomain pageDomain = TableSupport.buildPageRequest();
        // 只接收服务端白名单排序，覆盖客户端同名 params；排序由 Mapper 输出，避免分页插件解析复杂 SQL。
        query.getParams().put("workflowTaskOrderBy", SysWorkflowOrderBy.resolveTaskOrderBy(
                pageDomain.getOrderByColumn(), pageDomain.getIsAsc()));
        PageUtils.startPage("");
        List<SysWorkflowTask> list = workflowInstanceService.selectWorkflowTaskPage(SecurityUtils.getUserId(), query);
        return getDataTable(list);
    }

    /** 查询工作台最近流程动态；使用限量查询，不触发分页总数统计。 */
    @GetMapping("/dynamics")
    public AjaxResult dynamics(@RequestParam(defaultValue = "4") Integer limit)
    {
        return success(workflowInstanceService.selectWorkflowTaskDynamics(SecurityUtils.getUserId(), limit));
    }

    /** 查询个人工作台筛选项和快捷入口，菜单路径仍由前端按当前路由树解析。 */
    @GetMapping("/workbench-meta")
    public AjaxResult workbenchMeta()
    {
        LoginUser loginUser = SecurityUtils.getLoginUser();
        Map<String, Object> meta = new LinkedHashMap<>();
        meta.put("businessOptions", businessOptions());
        meta.put("priorityOptions", priorityOptions());
        meta.put("quickEntries", quickEntries(loginUser.getPermissions()));
        return success(meta);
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

    /** 标记当前用户自己的沟通通知为已读。 */
    @PutMapping("/notices/message/{recipientId}/read")
    public AjaxResult readMessageNotice(@PathVariable Long recipientId)
    {
        return toAjax(workflowInstanceService.markWorkflowMessageNoticeRead(recipientId, SecurityUtils.getUserId()));
    }

    /** 标记当前用户自己的沟通通知为未读。 */
    @PutMapping("/notices/message/{recipientId}/unread")
    public AjaxResult unreadMessageNotice(@PathVariable Long recipientId)
    {
        return toAjax(workflowInstanceService.markWorkflowMessageNoticeUnread(recipientId, SecurityUtils.getUserId()));
    }

    /** 批量标记当前用户自己的沟通通知为已读。 */
    @PutMapping("/notices/message/read")
    public AjaxResult readMessageNotices(@RequestBody Long[] recipientIds)
    {
        return toAjax(workflowInstanceService.markWorkflowMessageNoticesRead(recipientIds, SecurityUtils.getUserId()));
    }

    /** 一键已读仅处理本人普通流程通知和业务通知，不处理待办及沟通待回复。 */
    @PutMapping("/notices/read-all")
    public AjaxResult readAllNotices()
    {
        Long userId = SecurityUtils.getUserId();
        int rows = workflowInstanceService.markAllWorkflowTasksRead(userId)
                + notificationService.markAllBusinessNotificationsRead(userId);
        notificationService.touchUsers(java.util.Collections.singletonList(userId), false);
        return toAjax(rows);
    }

    private List<Map<String, Object>> businessOptions()
    {
        List<Map<String, Object>> options = new ArrayList<>();
        options.add(option("全部业务", "all"));
        for (BusinessFormKey form : BusinessFormKey.values())
        {
            options.add(option(form.formName(), form.code()));
        }
        return options;
    }

    private List<Map<String, Object>> priorityOptions()
    {
        List<Map<String, Object>> options = new ArrayList<>();
        options.add(option("全部优先级", "all"));
        options.add(option("高", "high"));
        options.add(option("普通", "normal"));
        return options;
    }

    private List<Map<String, Object>> quickEntries(Set<String> permissions)
    {
        List<Map<String, Object>> entries = new ArrayList<>();
        for (BusinessFormKey form : BusinessFormKey.values())
        {
            SysMenu menu = menuService.selectMenuById(form.legacyMenuId());
            Map<String, Object> entry = new LinkedHashMap<>();
            entry.put("formKey", form.code());
            entry.put("label", form.formName());
            entry.put("component", menu == null ? "" : menu.getComponent());
            entry.put("perms", menu == null ? "" : menu.getPerms());
            entry.put("enabled", canUseQuickEntry(menu, permissions));
            entries.add(entry);
        }
        return entries;
    }

    /** 判断工作台快捷入口能否展示为可跳转入口，复用登录态权限，避免重新构建整棵菜单树。 */
    private boolean canUseQuickEntry(SysMenu menu, Set<String> permissions)
    {
        if (menu == null || permissions == null)
        {
            return false;
        }
        if (!UserConstants.NORMAL.equals(menu.getStatus()))
        {
            return false;
        }
        if (!UserConstants.TYPE_DIR.equals(menu.getMenuType()) && !UserConstants.TYPE_MENU.equals(menu.getMenuType()))
        {
            return false;
        }
        for (String perm : splitPerms(menu.getPerms()))
        {
            if (SecurityUtils.hasPermi(permissions, perm))
            {
                return true;
            }
        }
        return false;
    }

    private List<String> splitPerms(String perms)
    {
        List<String> result = new ArrayList<>();
        if (StringUtils.isEmpty(perms))
        {
            return result;
        }
        for (String perm : perms.split(","))
        {
            String value = StringUtils.trim(perm);
            if (StringUtils.isNotEmpty(value))
            {
                result.add(value);
            }
        }
        return result;
    }

    private Map<String, Object> option(String label, Object value)
    {
        Map<String, Object> option = new LinkedHashMap<>();
        option.put("label", label);
        option.put("value", value);
        return option;
    }
}
