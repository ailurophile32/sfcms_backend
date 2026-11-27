package com.liangyu.web.controller.system;

import com.liangyu.common.annotation.Log;
import com.liangyu.common.core.controller.BaseController;
import com.liangyu.common.core.domain.AjaxResult;
import com.liangyu.common.core.domain.model.LoginUser;
import com.liangyu.common.core.page.PageDomain;
import com.liangyu.common.core.page.TableDataInfo;
import com.liangyu.common.core.page.TableSupport;
import com.liangyu.common.enums.BusinessType;
import com.liangyu.common.utils.PageUtils;
import com.liangyu.common.utils.SecurityUtils;
import com.liangyu.config.MailQuartzConfig;
import com.liangyu.system.domain.SysMailTemplate;
import com.liangyu.system.domain.dto.MailTaskBatchRequest;
import com.liangyu.system.domain.dto.MailTaskQuery;
import com.liangyu.system.domain.vo.MailBatchResult;
import com.liangyu.system.service.ISysMailService;
import java.util.Map;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * 系统管理 → 邮件管理（投递记录、邮件模板、运行状态），以及邮件链接落地接口。
 * 人工操作都记操作日志；邮件链接入口只要求登录，是否为收件人本人由服务端判断。
 */
@RestController
@RequestMapping("/system/mail")
public class SysMailController extends BaseController
{
    /** 列表排序白名单；同一时间的记录再按主键排序，翻页结果稳定。 */
    private static final Map<String, String> ORDER_COLUMNS = Map.of(
            "createTime", "create_time",
            "updateTime", "update_time");

    private final ISysMailService mailService;

    public SysMailController(ISysMailService mailService)
    {
        this.mailService = mailService;
    }

    @PreAuthorize("@ss.hasPermi('system:mail:query')")
    @GetMapping("/options")
    public AjaxResult options()
    {
        return success(mailService.options());
    }

    @PreAuthorize("@ss.hasPermi('system:mail:query')")
    @GetMapping("/task/list")
    public TableDataInfo list(MailTaskQuery query)
    {
        MailTaskQuery normalized = mailService.normalizeQuery(query);
        PageDomain pageDomain = TableSupport.buildPageRequest();
        PageUtils.startPage(orderBy(pageDomain.getOrderByColumn(), pageDomain.getIsAsc()));
        return getDataTable(mailService.selectMailTaskList(normalized));
    }

    @PreAuthorize("@ss.hasPermi('system:mail:query')")
    @GetMapping("/task/status-counts")
    public AjaxResult statusCounts(MailTaskQuery query)
    {
        return success(mailService.countMailTasksByStatus(mailService.normalizeQuery(query)));
    }

    @PreAuthorize("@ss.hasPermi('system:mail:query')")
    @GetMapping("/task/{mailId}")
    public AjaxResult detail(@PathVariable Long mailId)
    {
        return success(mailService.selectMailTaskDetail(mailId));
    }

    @PreAuthorize("@ss.hasPermi('system:mail:handle')")
    @Log(title = "邮件重试", businessType = BusinessType.UPDATE)
    @PostMapping("/task/retry")
    public AjaxResult retry(@RequestBody MailTaskBatchRequest request)
    {
        LoginUser user = SecurityUtils.getLoginUser();
        return batchResult(mailService.retryMailTasks(request, user.getUsername(), user.getUser().getNickName()),
                "已重新排队");
    }

    @PreAuthorize("@ss.hasPermi('system:mail:handle')")
    @Log(title = "邮件取消", businessType = BusinessType.UPDATE)
    @PostMapping("/task/cancel")
    public AjaxResult cancel(@RequestBody MailTaskBatchRequest request)
    {
        LoginUser user = SecurityUtils.getLoginUser();
        return batchResult(mailService.cancelMailTasks(request, user.getUsername(), user.getUser().getNickName()),
                "已取消");
    }

    @PreAuthorize("@ss.hasPermi('system:mail:handle')")
    @Log(title = "邮件标记已处理", businessType = BusinessType.UPDATE)
    @PostMapping("/task/{mailId}/resolve")
    public AjaxResult resolve(@PathVariable Long mailId)
    {
        LoginUser user = SecurityUtils.getLoginUser();
        mailService.resolveUnknownMailTask(mailId, user.getUsername(), user.getUser().getNickName());
        return success("已标记为已处理");
    }

    @PreAuthorize("@ss.hasPermi('system:mail:handle')")
    @Log(title = "邮件重新获取邮箱", businessType = BusinessType.UPDATE)
    @PostMapping("/task/{mailId}/refresh-email")
    public AjaxResult refreshEmail(@PathVariable Long mailId)
    {
        LoginUser user = SecurityUtils.getLoginUser();
        String email = mailService.refreshRecipientEmail(mailId, user.getUsername(), user.getUser().getNickName());
        return AjaxResult.success("已获取邮箱并重新排队", email);
    }

    @PreAuthorize("@ss.hasPermi('system:mail:query')")
    @GetMapping("/template/list")
    public AjaxResult templates()
    {
        return success(mailService.listTemplates());
    }

    @PreAuthorize("@ss.hasPermi('system:mail:query')")
    @GetMapping("/template/{mailType}")
    public AjaxResult template(@PathVariable Integer mailType)
    {
        return success(mailService.getTemplate(mailType));
    }

    @PreAuthorize("@ss.hasPermi('system:mail:template')")
    @Log(title = "邮件模板", businessType = BusinessType.UPDATE)
    @PutMapping("/template")
    public AjaxResult saveTemplate(@RequestBody SysMailTemplate template)
    {
        return success(mailService.saveTemplate(template, SecurityUtils.getUsername()));
    }

    @PreAuthorize("@ss.hasPermi('system:mail:template')")
    @Log(title = "邮件模板恢复默认", businessType = BusinessType.UPDATE)
    @PostMapping("/template/{mailType}/reset")
    public AjaxResult resetTemplate(@PathVariable Integer mailType, @RequestParam Integer version)
    {
        return success(mailService.resetTemplate(mailType, version, SecurityUtils.getUsername()));
    }

    /** 预览只渲染不保存，查看权限即可使用。 */
    @PreAuthorize("@ss.hasPermi('system:mail:query')")
    @PostMapping("/template/preview")
    public AjaxResult previewTemplate(@RequestBody SysMailTemplate template,
            @RequestParam(defaultValue = "false") boolean dueSoonOnNotify)
    {
        return success(mailService.previewTemplate(template, dueSoonOnNotify));
    }

    @PreAuthorize("@ss.hasPermi('system:mail:query')")
    @GetMapping("/runtime")
    public AjaxResult runtime()
    {
        return success(mailService.getRuntime(MailQuartzConfig.DISPATCH_INTERVAL_SECONDS));
    }

    @PreAuthorize("@ss.hasPermi('system:mail:handle')")
    @Log(title = "邮件检测连接", businessType = BusinessType.OTHER)
    @PostMapping("/runtime/check-connection")
    public AjaxResult checkConnection()
    {
        return success(mailService.checkConnection());
    }

    /** 邮件链接落地：登录即可调用，只允许收件人本人打开。 */
    @GetMapping("/entry/{entryKey}")
    public AjaxResult entry(@PathVariable String entryKey)
    {
        return success(mailService.resolveEntry(entryKey, SecurityUtils.getUserId()));
    }

    private static String orderBy(String orderByColumn, String isAsc)
    {
        String column = orderByColumn == null ? null : ORDER_COLUMNS.get(orderByColumn);
        if (column == null)
        {
            return "";
        }
        String direction = "ascending".equalsIgnoreCase(isAsc) || "asc".equalsIgnoreCase(isAsc) ? "asc" : "desc";
        return column + " " + direction + ", mail_id " + direction;
    }

    private AjaxResult batchResult(MailBatchResult result, String action)
    {
        String message = result.skipped() == 0 ? action + " " + result.success() + " 条"
                : action + " " + result.success() + " 条，跳过 " + result.skipped() + " 条（状态不符合）";
        return AjaxResult.success(message, result);
    }
}
