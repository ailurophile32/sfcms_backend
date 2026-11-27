package com.liangyu.system.service.impl;

import com.liangyu.common.core.domain.entity.SysMenu;
import com.liangyu.common.exception.ServiceException;
import com.liangyu.common.utils.DateUtils;
import com.liangyu.system.config.MailProperties;
import com.liangyu.system.domain.SysMailScanCursor;
import com.liangyu.system.domain.SysMailTask;
import com.liangyu.system.domain.SysMailTemplate;
import com.liangyu.system.domain.dto.MailEntryQuery;
import com.liangyu.system.domain.dto.MailTaskBatchRequest;
import com.liangyu.system.domain.dto.MailTaskQuery;
import com.liangyu.system.domain.vo.MailBatchResult;
import com.liangyu.system.domain.vo.MailEntryNotice;
import com.liangyu.system.domain.vo.MailEntryResult;
import com.liangyu.system.domain.vo.MailRecipient;
import com.liangyu.system.domain.vo.MailRuntimeView;
import com.liangyu.system.domain.vo.MailStatusCount;
import com.liangyu.system.domain.vo.MailTaskDetail;
import com.liangyu.system.domain.vo.MailTemplatePreview;
import com.liangyu.system.domain.vo.MailTemplateSummary;
import com.liangyu.system.domain.vo.MailTemplateView;
import com.liangyu.system.enums.BusinessFormKey;
import com.liangyu.system.enums.MailAttemptResult;
import com.liangyu.system.enums.MailCardField;
import com.liangyu.system.enums.MailScanType;
import com.liangyu.system.enums.MailSourceType;
import com.liangyu.system.enums.MailStatus;
import com.liangyu.system.enums.MailTemplateVariable;
import com.liangyu.system.enums.MailType;
import com.liangyu.system.mapper.SysMailMapper;
import com.liangyu.system.service.ISysMailService;
import com.liangyu.system.service.ISysMenuService;
import com.liangyu.system.utils.MailSourceClassifier;
import com.liangyu.system.utils.MailTemplateRenderer;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Calendar;
import java.util.Comparator;
import java.util.Date;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.Function;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import org.springframework.stereotype.Service;

/**
 * 邮件管理和邮件链接入口。
 *
 * 人工操作都是带状态条件的单条 UPDATE：只处理状态允许的记录，与发送器并发时，
 * 已被领取（发送中）的邮件不会被改动，发送器写结果时也以令牌保护，不会覆盖人工处理。
 */
@Service
public class SysMailServiceImpl implements ISysMailService
{
    /** 未指定时间时默认查近 7 天，保证列表查询总能按生成时间索引收窄。 */
    private static final int DEFAULT_QUERY_DAYS = 7;

    private static final int MAX_QUERY_DAYS = 366;

    /** 单次批量操作上限，与列表单页最大条数相当。 */
    private static final int MAX_BATCH_SIZE = 100;

    private static final int ANOMALY_DAYS = 7;

    private static final int NO_EMAIL_NAME_LIMIT = 10;

    private static final Pattern ENTRY_KEY = Pattern.compile("[0-9a-f]{32}");

    private static final long DAY_MILLIS = 24 * 3_600_000L;

    private final SysMailMapper mailMapper;

    private final MailProperties properties;

    private final SmtpMailClient mailClient;

    private final ISysMenuService menuService;

    private volatile MailRuntimeView.ConnectionCheck lastCheck;

    public SysMailServiceImpl(SysMailMapper mailMapper, MailProperties properties, SmtpMailClient mailClient,
            ISysMenuService menuService)
    {
        this.mailMapper = mailMapper;
        this.properties = properties;
        this.mailClient = mailClient;
        this.menuService = menuService;
    }

    @Override
    public Map<String, Object> options()
    {
        Map<String, Object> options = new LinkedHashMap<>();
        options.put("mailTypes", MailType.options());
        options.put("mailStatuses", MailStatus.options());
        options.put("attemptResults", MailAttemptResult.options());
        options.put("cardFields", MailCardField.options());
        options.put("variables", Arrays.stream(MailTemplateVariable.values()).map(MailTemplateVariable::getLabel).toList());
        options.put("businessNames", businessNames());
        options.put("themeColorPresets", MailTemplateRenderer.themeColorPresets());
        return options;
    }

    @Override
    public MailTaskQuery normalizeQuery(MailTaskQuery query)
    {
        MailTaskQuery normalized = query == null ? new MailTaskQuery() : query;
        normalized.setFilter(trimToNull(normalized.getFilter()));
        normalized.setBusinessNo(trimToNull(normalized.getBusinessNo()));
        normalized.setRecipient(trimToNull(normalized.getRecipient()));
        normalized.setBusinessName(trimToNull(normalized.getBusinessName()));
        Date end = normalized.getEndTime() == null ? new Date(System.currentTimeMillis() + 60_000L) : normalized.getEndTime();
        Date begin = normalized.getBeginTime() == null ? new Date(end.getTime() - DEFAULT_QUERY_DAYS * DAY_MILLIS)
                : normalized.getBeginTime();
        if (!begin.before(end))
        {
            throw new ServiceException("开始时间必须早于结束时间");
        }
        if (end.getTime() - begin.getTime() > MAX_QUERY_DAYS * DAY_MILLIS)
        {
            throw new ServiceException("生成时间跨度不能超过一年");
        }
        normalized.setBeginTime(begin);
        normalized.setEndTime(end);
        return normalized;
    }

    @Override
    public List<SysMailTask> selectMailTaskList(MailTaskQuery query)
    {
        return mailMapper.selectMailTaskList(query);
    }

    @Override
    public List<MailStatusCount> countMailTasksByStatus(MailTaskQuery query)
    {
        return mailMapper.countMailTasksByStatus(query);
    }

    @Override
    public MailTaskDetail selectMailTaskDetail(Long mailId)
    {
        SysMailTask task = requireTask(mailId);
        // 领取令牌只在发送器内部使用，不对外返回。
        task.setLockToken(null);
        return new MailTaskDetail(task, mailMapper.selectMailAttempts(mailId));
    }

    @Override
    public MailBatchResult retryMailTasks(MailTaskBatchRequest request, String operator, String operatorName)
    {
        List<Long> mailIds = normalizeIds(request == null ? null : request.getMailIds());
        boolean confirmed = request != null && Boolean.TRUE.equals(request.getConfirmUnknown());
        List<Integer> statuses = MailStatus.codesWhere(
                status -> status.isRetryable() && (confirmed || !status.isRetryConfirmRequired()));
        int success = mailMapper.requeueMailTasks(mailIds, statuses, MailStatus.PENDING.getCode(), new Date(), null,
                reason("人工重试，已重新排队", operatorName), operator);
        return new MailBatchResult(success, mailIds.size() - success);
    }

    @Override
    public MailBatchResult cancelMailTasks(MailTaskBatchRequest request, String operator, String operatorName)
    {
        List<Long> mailIds = normalizeIds(request == null ? null : request.getMailIds());
        int success = mailMapper.cancelMailTasksManually(mailIds, MailStatus.codesWhere(MailStatus::isCancellable),
                MailStatus.CANCELLED.getCode(), reason("人工取消", operatorName), operator);
        return new MailBatchResult(success, mailIds.size() - success);
    }

    @Override
    public void resolveUnknownMailTask(Long mailId, String operator, String operatorName)
    {
        requireTask(mailId);
        int updated = mailMapper.cancelMailTasksManually(List.of(mailId), MailStatus.codesWhere(MailStatus::isResolvable),
                MailStatus.CANCELLED.getCode(), reason("人工确认已处理", operatorName), operator);
        if (updated == 0)
        {
            throw new ServiceException("只有“结果未知”的邮件可以标记已处理，请刷新后重试");
        }
    }

    @Override
    public String refreshRecipientEmail(Long mailId, String operator, String operatorName)
    {
        SysMailTask task = requireTask(mailId);
        if (!task.isCanRefreshEmail())
        {
            throw new ServiceException("只有“邮箱缺失”的邮件可以重新获取邮箱，请刷新后重试");
        }
        MailRecipient recipient = mailMapper.selectMailRecipient(task.getRecipientUserId());
        if (recipient == null || !"0".equals(recipient.getStatus()) || !"0".equals(recipient.getDelFlag()))
        {
            throw new ServiceException("收件人已停用或删除，无法发送");
        }
        String email = recipient.getEmail() == null ? "" : recipient.getEmail().trim();
        String problem = MailDeliveryService.emailProblem(email);
        if (problem != null)
        {
            throw new ServiceException("用户“" + task.getRecipientName() + "”仍未维护有效邮箱（" + problem
                    + "），请先在用户管理中补充");
        }
        int updated = mailMapper.requeueMailTasks(List.of(mailId), MailStatus.codesWhere(MailStatus::isEmailRefreshable),
                MailStatus.PENDING.getCode(), new Date(), email, reason("已重新获取邮箱，重新排队", operatorName),
                operator);
        if (updated == 0)
        {
            throw new ServiceException("邮件状态已变化，请刷新后重试");
        }
        return email;
    }

    @Override
    public List<MailTemplateSummary> listTemplates()
    {
        Map<Integer, SysMailTemplate> templates = mailMapper.selectMailTemplates().stream()
                .collect(Collectors.toMap(SysMailTemplate::getMailType, Function.identity(), (left, right) -> left));
        List<MailTemplateSummary> rows = new ArrayList<>();
        Arrays.stream(MailType.values())
                .sorted(Comparator.comparing(MailType::getGroup).thenComparingInt(MailType::getCode))
                .forEach(type -> {
                    SysMailTemplate template = templates.get(type.getCode());
                    if (template != null)
                    {
                        rows.add(new MailTemplateSummary(type.getCode(), type.getLabel(), type.getGroup().name(),
                                type.getGroup().getLabel(), type.getTrigger(), template.getSubjectTemplate(),
                                MailTemplateRenderer.resolveThemeColor(template.getThemeColor(), type),
                                isModified(template, type), template.getVersion(), template.getUpdateBy(),
                                template.getUpdateTime()));
                    }
                });
        return rows;
    }

    @Override
    public MailTemplateView getTemplate(Integer mailType)
    {
        MailType type = requireMailType(mailType);
        SysMailTemplate template = mailMapper.selectMailTemplateByType(type.getCode());
        if (template == null)
        {
            throw new ServiceException("“" + type.getLabel() + "”模板不存在，请先执行邮件通知数据库升级脚本");
        }
        template.setThemeColor(MailTemplateRenderer.resolveThemeColor(template.getThemeColor(), type));
        template.setDefaultThemeColor(MailTemplateRenderer.resolveThemeColor(template.getDefaultThemeColor(), type));
        return new MailTemplateView(template, type.getLabel(), type.getGroup().getLabel(), type.getTrigger(),
                type.isWorkflowSource(), isModified(template, type), type.isWarningLayout());
    }

    @Override
    public MailTemplateView saveTemplate(SysMailTemplate request, String operator)
    {
        if (request == null)
        {
            throw new ServiceException("模板内容不能为空");
        }
        MailType type = requireMailType(request.getMailType());
        if (request.getVersion() == null)
        {
            throw new ServiceException("模板版本不能为空，请刷新后重试");
        }
        SysMailTemplate template = trimmedTemplate(request, type);
        List<String> errors = MailTemplateRenderer.validate(type, template.getSubjectTemplate(),
                template.getBodyTemplate(), template.getCardFields(), template.getCtaText(), template.getThemeColor());
        if (!errors.isEmpty())
        {
            throw new ServiceException(String.join("；", errors));
        }
        template.setVersion(request.getVersion());
        template.setUpdateBy(operator);
        if (mailMapper.updateMailTemplate(template) == 0)
        {
            throw new ServiceException("模板已被他人修改，请刷新后重试");
        }
        return getTemplate(type.getCode());
    }

    @Override
    public MailTemplateView resetTemplate(Integer mailType, Integer version, String operator)
    {
        MailType type = requireMailType(mailType);
        if (version == null)
        {
            throw new ServiceException("模板版本不能为空，请刷新后重试");
        }
        if (mailMapper.resetMailTemplate(type.getCode(), version, operator) == 0)
        {
            throw new ServiceException("模板已被他人修改，请刷新后重试");
        }
        return getTemplate(type.getCode());
    }

    @Override
    public MailTemplatePreview previewTemplate(SysMailTemplate request)
    {
        return previewTemplate(request, false);
    }

    @Override
    public MailTemplatePreview previewTemplate(SysMailTemplate request, boolean dueSoonOnNotify)
    {
        if (request == null)
        {
            throw new ServiceException("模板内容不能为空");
        }
        MailType type = requireMailType(request.getMailType());
        SysMailTemplate template = trimmedTemplate(request, type);
        List<String> errors = MailTemplateRenderer.validate(type, template.getSubjectTemplate(),
                template.getBodyTemplate(), template.getCardFields(), template.getCtaText(), template.getThemeColor());
        String link = properties.entryLink("0".repeat(32));
        // 待办临期模板支持切换到“发出即临期流程待办”视角，复用当前草稿主题色与真实流程待办模板预览。
        if (type == MailType.TODO_DUE_SOON && dueSoonOnNotify)
        {
            SysMailTemplate workflowTodo = mailMapper.selectMailTemplateByType(MailType.WORKFLOW_TODO.getCode());
            SysMailTemplate effectiveTodo = workflowTodo != null ? workflowTodo : fallbackWorkflowTodoTemplate();
            MailTemplateRenderer.RenderedMail mail = MailTemplateRenderer.render(effectiveTodo,
                    MailTemplateRenderer.sampleValues(), link, MailTemplateRenderer.MailVisualTone.WARNING,
                    template.getThemeColor());
            return new MailTemplatePreview(MailTemplateRenderer.markDueSoonSubject(mail.subject()), mail.bodyHtml(),
                    errors);
        }
        // 与真实邮件使用同一链接和视觉主题规则：未配置站点地址时，预览同样显示“请登录上发监造 CMS 查看”。
        MailTemplateRenderer.RenderedMail mail = MailTemplateRenderer.render(template,
                MailTemplateRenderer.sampleValues(), link, MailTemplateRenderer.toneOf(type, false),
                template.getThemeColor());
        return new MailTemplatePreview(mail.subject(), mail.bodyHtml(), errors);
    }

    @Override
    public MailRuntimeView getRuntime(int dispatchIntervalSeconds)
    {
        Date now = new Date();
        Date today = DateUtils.truncate(now, Calendar.DAY_OF_MONTH);
        Date anomalySince = new Date(now.getTime() - ANOMALY_DAYS * DAY_MILLIS);
        // 未结束的状态按枚举顺序全部返回，数量为 0 的也补齐，页面不需要知道有哪些状态编码。
        List<Integer> openStatuses = List.of(MailStatus.PENDING.getCode(), MailStatus.SENDING.getCode(),
                MailStatus.FAILED.getCode(), MailStatus.UNKNOWN.getCode(), MailStatus.NO_EMAIL.getCode());
        Map<Integer, Long> totals = mailMapper.countOpenMailTasks(openStatuses).stream()
                .collect(Collectors.toMap(MailStatusCount::getMailStatus, MailStatusCount::getTotal, Long::sum));
        List<MailStatusCount> openCounts = openStatuses.stream().map(code -> {
            MailStatusCount count = new MailStatusCount();
            count.setMailStatus(code);
            count.setTotal(totals.getOrDefault(code, 0L));
            return count;
        }).toList();
        // 自动发送只在生成后的过期时限内进行，更早生成的只有人工重试才会在今天被接受，忽略不计；
        // 按生成时间收窄范围，避免按状态扫描全部历史已接受记录。
        long acceptedToday = mailMapper.countAcceptedSince(MailStatus.ACCEPTED.getCode(), today,
                new Date(today.getTime() - Math.max(24, properties.getExpireHours()) * 3_600_000L));
        SmtpMailClient.SmtpSummary smtp = mailClient.summary();
        List<MailRuntimeView.ScanProgress> scans = new ArrayList<>();
        for (SysMailScanCursor cursor : mailMapper.selectScanCursors())
        {
            MailScanType scanType = MailScanType.fromCode(cursor.getScanType());
            scans.add(new MailRuntimeView.ScanProgress(cursor.getScanType(),
                    scanType == null ? String.valueOf(cursor.getScanType()) : scanType.getLabel(),
                    cursor.getWatermarkTime()));
        }
        return new MailRuntimeView(properties.isEnabled(), properties.isPaused(), mailClient.isConfigured(), openCounts,
                acceptedToday, mailMapper.selectOldestPendingTime(MailStatus.PENDING.getCode()),
                new MailRuntimeView.Strategy(dispatchIntervalSeconds, properties.getBatchSize(),
                        properties.getMaxRetries(), properties.getRetryBackoffMinutes(), properties.getExpireHours(),
                        properties.getPilotUserIds() == null ? 0 : properties.getPilotUserIds().size()),
                new MailRuntimeView.Smtp(smtp.host(), smtp.port(), smtp.protocol(), smtp.credentialsConfigured(),
                        smtp.fromAddress(), smtp.fromName(), properties.getLinkBaseUrl()),
                lastCheck,
                new MailRuntimeView.Anomalies(ANOMALY_DAYS,
                        mailMapper.selectMailAnomalies(List.of(MailStatus.FAILED.getCode(),
                                MailStatus.UNKNOWN.getCode(), MailStatus.NO_EMAIL.getCode()), anomalySince),
                        mailMapper.selectRecentNoEmailRecipients(MailStatus.NO_EMAIL.getCode(), anomalySince,
                                NO_EMAIL_NAME_LIMIT)),
                scans);
    }

    @Override
    public MailRuntimeView.ConnectionCheck checkConnection()
    {
        String problem = mailClient.checkConnection();
        MailRuntimeView.ConnectionCheck check = new MailRuntimeView.ConnectionCheck(new Date(), problem == null,
                problem == null ? "连接正常" : problem);
        lastCheck = check;
        return check;
    }

    @Override
    public MailEntryResult resolveEntry(String entryKey, Long userId)
    {
        if (entryKey == null || !ENTRY_KEY.matcher(entryKey).matches())
        {
            throw new ServiceException("邮件链接无效");
        }
        SysMailTask task = mailMapper.selectMailTaskByEntryKey(entryKey);
        if (task == null)
        {
            throw new ServiceException("邮件链接无效或已失效");
        }
        if (userId == null || !userId.equals(task.getRecipientUserId()))
        {
            throw new ServiceException("该邮件链接不属于当前账号，请使用收件人账号登录");
        }
        MailEntryQuery query = new MailEntryQuery(task.getSourceId(), userId);
        MailSourceType sourceType = MailSourceType.fromCode(task.getSourceType());
        MailEntryNotice notice = sourceType == null ? null : switch (sourceType)
        {
            case WORKFLOW_TASK -> mailMapper.selectMailEntryWorkflowTask(query);
            case BUSINESS_NOTIFICATION -> mailMapper.selectMailEntryBusinessNotification(query);
            case WORKFLOW_MESSAGE -> mailMapper.selectMailEntryWorkflowMessage(query);
        };
        String message = null;
        boolean active = notice != null && Boolean.TRUE.equals(notice.getActive());
        if (notice == null)
        {
            message = "该事项已不存在或已撤销";
        }
        else if (!active)
        {
            message = sourceType == MailSourceType.BUSINESS_NOTIFICATION ? "该提醒已解除，无需处理"
                    : "该事项已处理（已办理、已转办或已撤回），无需再次办理";
        }
        return new MailEntryResult(active, message, notice, task.getSubject(), task.getBusinessName(),
                task.getBusinessNo(), task.getNodeName());
    }

    /** 业务类型筛选项：流程表单取菜单名称（与登记时的快照口径一致），再加业务提醒的名称。 */
    private List<String> businessNames()
    {
        Set<String> names = new LinkedHashSet<>();
        for (BusinessFormKey form : BusinessFormKey.values())
        {
            SysMenu menu = menuService.selectMenuById(com.liangyu.system.service.BusinessFormMenuService.resolve(form));
            String name = menu == null ? null : trimToNull(menu.getMenuName());
            names.add(name == null ? form.formName() : name);
        }
        names.addAll(MailSourceClassifier.reminderBusinessNames());
        return new ArrayList<>(names);
    }

    private SysMailTask requireTask(Long mailId)
    {
        SysMailTask task = mailId == null ? null : mailMapper.selectMailTaskById(mailId);
        if (task == null)
        {
            throw new ServiceException("邮件记录不存在");
        }
        return task;
    }

    private static MailType requireMailType(Integer mailType)
    {
        MailType type = MailType.fromCode(mailType);
        if (type == null)
        {
            throw new ServiceException("邮件类型不存在");
        }
        return type;
    }

    /** 去重并校验批量 ID；空数组、空 ID 直接拦截，不进入 SQL。 */
    private static List<Long> normalizeIds(List<Long> mailIds)
    {
        if (mailIds == null || mailIds.isEmpty())
        {
            throw new ServiceException("请选择邮件记录");
        }
        if (mailIds.stream().anyMatch(id -> id == null || id <= 0))
        {
            throw new ServiceException("邮件记录ID无效");
        }
        List<Long> distinct = mailIds.stream().distinct().toList();
        if (distinct.size() > MAX_BATCH_SIZE)
        {
            throw new ServiceException("单次最多处理" + MAX_BATCH_SIZE + "条邮件记录");
        }
        return distinct;
    }

    private static SysMailTemplate trimmedTemplate(SysMailTemplate request, MailType type)
    {
        SysMailTemplate template = new SysMailTemplate();
        template.setMailType(type.getCode());
        template.setSubjectTemplate(trimToNull(request.getSubjectTemplate()));
        template.setBodyTemplate(trimToNull(request.getBodyTemplate()));
        template.setCardFields(trimToNull(request.getCardFields()));
        template.setCtaText(trimToNull(request.getCtaText()));
        if (request.getThemeColor() == null)
        {
            template.setThemeColor(type.defaultThemeColor());
        }
        else
        {
            String raw = request.getThemeColor().trim();
            String normalized = MailTemplateRenderer.normalizeThemeColor(raw);
            // 合法色值统一转小写；非法输入（含空串）保留给 validate 拦截提示。
            template.setThemeColor(normalized != null ? normalized : raw);
        }
        return template;
    }

    private static SysMailTemplate fallbackWorkflowTodoTemplate()
    {
        SysMailTemplate fallback = new SysMailTemplate();
        fallback.setMailType(MailType.WORKFLOW_TODO.getCode());
        fallback.setSubjectTemplate("[待办] {{业务类型}} {{业务单号}} 待您办理 · {{当前节点}}");
        fallback.setBodyTemplate("{{收件人}}，您好：\n{{业务类型}} {{业务单号}} 已流转到“{{当前节点}}”，需要您办理。");
        fallback.setCardFields("[0,1,2,3,4]");
        fallback.setCtaText("前往 CMS 办理");
        return fallback;
    }

    private static boolean isModified(SysMailTemplate template, MailType type)
    {
        return !Objects.equals(template.getSubjectTemplate(), template.getDefaultSubject())
                || !Objects.equals(template.getBodyTemplate(), template.getDefaultBody())
                || !Objects.equals(template.getCardFields(), template.getDefaultCardFields())
                || !Objects.equals(template.getCtaText(), template.getDefaultCta())
                || !Objects.equals(MailTemplateRenderer.resolveThemeColor(template.getThemeColor(), type),
                        MailTemplateRenderer.resolveThemeColor(template.getDefaultThemeColor(), type));
    }

    private static String reason(String action, String operatorName)
    {
        return operatorName == null || operatorName.isBlank() ? action : action + "（" + operatorName + "）";
    }

    private static String trimToNull(String text)
    {
        if (text == null)
        {
            return null;
        }
        String trimmed = text.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }
}
