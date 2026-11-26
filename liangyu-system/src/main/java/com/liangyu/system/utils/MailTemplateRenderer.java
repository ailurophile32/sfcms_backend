package com.liangyu.system.utils;

import com.alibaba.fastjson2.JSON;
import com.alibaba.fastjson2.JSONArray;
import com.liangyu.system.domain.SysMailTemplate;
import com.liangyu.system.enums.MailCardField;
import com.liangyu.system.enums.MailTemplateVariable;
import com.liangyu.system.enums.MailType;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.springframework.web.util.HtmlUtils;

/**
 * 邮件模板校验与渲染。
 *
 * 移植自 SFLH 的 MailTemplateService：沿用“先替换占位符、再整体做 HTML 转义”的做法，
 * 因此模板和业务数据里都不能注入 HTML。在此基础上增加：变量白名单校验、业务信息卡片、
 * 办理按钮，以及标题换行清理（防止邮件头注入）。
 * 纯函数，不访问数据库和配置，登记、预览和测试共用同一份渲染结果。
 */
public final class MailTemplateRenderer
{
    /** 与 sys_mail_template.subject_template、sys_mail_task.subject 的列长一致。 */
    public static final int SUBJECT_MAX_LENGTH = 200;

    /** 与 sys_mail_template.body_template 的列长一致。 */
    public static final int BODY_MAX_LENGTH = 1000;

    /** 与 sys_mail_template.cta_text 的列长一致。 */
    public static final int CTA_MAX_LENGTH = 20;

    private static final Pattern TOKEN = Pattern.compile("\\{\\{\\s*([^{}]*?)\\s*}}");

    private static final Pattern SUBJECT_BREAKS = Pattern.compile("[\\r\\n\\t]+");

    private static final Pattern REPEATED_SPACES = Pattern.compile(" {2,}");

    private static final String FOOTER = "本邮件由系统自动发送，请勿直接回复。打开链接需登录 CMS，并按您的业务权限显示。"
            + "事项状态以系统内为准，若已处理可忽略本邮件。";

    private MailTemplateRenderer()
    {
    }

    /** 渲染结果：标题为纯文本，正文为完整 HTML。 */
    public record RenderedMail(String subject, String bodyHtml)
    {
    }

    /** 邮件视觉主题：普通邮件保持深蓝品牌基调，临期邮件采用高对比琥珀橙警告主题。 */
    public enum MailVisualTone
    {
        NORMAL("#e5e6eb", "#1f3a68", null, null, null, null, null, null, null, null, "#fafbfc", "#eef0f3", null, null,
                "#1677ff", "500"),
        WARNING("#ffd591", "#c25700", "临期提醒", "#fff7e6", "#ad4e00", "#fff7e6", "#ffd591", "#fa8c16", "#ad4e00",
                "【临期提醒】该事项即将到达办理截止时间，请尽快处理。", "#fffaf2", "#ffe7ba", "#fff3db", "#c25700",
                "#c25700", "600");

        private final String outerBorder;
        private final String headerBg;
        private final String headerBadgeText;
        private final String headerBadgeBg;
        private final String headerBadgeColor;
        private final String bannerBg;
        private final String bannerBorderBottom;
        private final String bannerLeftAccent;
        private final String bannerColor;
        private final String bannerText;
        private final String cardBg;
        private final String cardBorder;
        private final String dueRowBg;
        private final String dueValueColor;
        private final String ctaBg;
        private final String ctaWeight;

        MailVisualTone(String outerBorder, String headerBg, String headerBadgeText, String headerBadgeBg,
                String headerBadgeColor, String bannerBg, String bannerBorderBottom, String bannerLeftAccent,
                String bannerColor, String bannerText, String cardBg, String cardBorder, String dueRowBg,
                String dueValueColor, String ctaBg, String ctaWeight)
        {
            this.outerBorder = outerBorder;
            this.headerBg = headerBg;
            this.headerBadgeText = headerBadgeText;
            this.headerBadgeBg = headerBadgeBg;
            this.headerBadgeColor = headerBadgeColor;
            this.bannerBg = bannerBg;
            this.bannerBorderBottom = bannerBorderBottom;
            this.bannerLeftAccent = bannerLeftAccent;
            this.bannerColor = bannerColor;
            this.bannerText = bannerText;
            this.cardBg = cardBg;
            this.cardBorder = cardBorder;
            this.dueRowBg = dueRowBg;
            this.dueValueColor = dueValueColor;
            this.ctaBg = ctaBg;
            this.ctaWeight = ctaWeight;
        }
    }

    /** 统一决定登记与预览的视觉主题：待办临期及发出即临期的流程待办使用警告色，其余保持默认样式。 */
    public static MailVisualTone toneOf(MailType mailType, boolean dueSoonOnNotify)
    {
        if (mailType == MailType.TODO_DUE_SOON || dueSoonOnNotify)
        {
            return MailVisualTone.WARNING;
        }
        return MailVisualTone.NORMAL;
    }

    /**
     * 校验管理员提交的模板，返回全部错误文案，空列表表示通过。
     * 长度按字符（码点）计算，与 MySQL varchar 的计数方式一致。
     */
    public static List<String> validate(MailType mailType, String subject, String body, String cardFields,
            String cta)
    {
        List<String> errors = new ArrayList<>();
        if (isBlank(subject))
        {
            errors.add("邮件标题不能为空");
        }
        else if (length(subject) > SUBJECT_MAX_LENGTH)
        {
            errors.add("邮件标题长度不能超过" + SUBJECT_MAX_LENGTH + "个字符");
        }
        if (isBlank(body))
        {
            errors.add("正文导语不能为空");
        }
        else if (length(body) > BODY_MAX_LENGTH)
        {
            errors.add("正文导语长度不能超过" + BODY_MAX_LENGTH + "个字符");
        }
        if (isBlank(cta))
        {
            errors.add("按钮文字不能为空");
        }
        else if (length(cta) > CTA_MAX_LENGTH)
        {
            errors.add("按钮文字长度不能超过" + CTA_MAX_LENGTH + "个字符");
        }
        Set<String> unknown = new LinkedHashSet<>();
        unknown.addAll(unknownVariables(subject));
        unknown.addAll(unknownVariables(body));
        if (!unknown.isEmpty())
        {
            errors.add("未知变量：" + String.join("、", unknown));
        }
        List<MailCardField> fields = parseCardFields(cardFields);
        if (fields == null)
        {
            errors.add("业务信息卡片字段无效");
        }
        // 流程类邮件靠单号定位业务；业务提醒的来源不一定有单号（如电气通上传记录），不强制。
        else if (mailType != null && mailType.isWorkflowSource() && !fields.contains(MailCardField.BUSINESS_NO)
                && (subject == null || !subject.contains(MailTemplateVariable.BUSINESS_NO.token())))
        {
            errors.add("流程类模板的标题或业务信息卡片至少一处需包含业务单号");
        }
        return errors;
    }

    /**
     * 解析卡片字段 JSON 数组。允许空数组；元素必须是不重复的 MailCardField 编码。
     * 格式不合法时返回 null，由调用方决定报错还是降级为不显示卡片。
     */
    public static List<MailCardField> parseCardFields(String json)
    {
        if (isBlank(json))
        {
            return null;
        }
        JSONArray array;
        try
        {
            array = JSON.parseArray(json);
        }
        catch (RuntimeException e)
        {
            return null;
        }
        if (array == null)
        {
            return null;
        }
        List<MailCardField> fields = new ArrayList<>();
        for (Object item : array)
        {
            MailCardField field = item instanceof Integer code ? MailCardField.fromCode(code) : null;
            if (field == null || fields.contains(field))
            {
                return null;
            }
            fields.add(field);
        }
        return fields;
    }

    /**
     * 用模板和变量值按默认视觉主题渲染邮件。缺少的变量按空字符串处理；卡片字段格式异常时不显示卡片，
     * 不因个别模板数据问题阻断发送。link 只接受 http/https，其他协议不生成可点击链接。
     */
    public static RenderedMail render(SysMailTemplate template, Map<MailTemplateVariable, String> values,
            String link)
    {
        return render(template, values, link, MailVisualTone.NORMAL);
    }

    /** 按指定视觉主题渲染邮件；tone 为空时回退为默认主题。 */
    public static RenderedMail render(SysMailTemplate template, Map<MailTemplateVariable, String> values,
            String link, MailVisualTone tone)
    {
        MailVisualTone safeTone = tone == null ? MailVisualTone.NORMAL : tone;
        Map<MailTemplateVariable, String> safeValues = values == null ? Map.of() : values;
        String subject = cleanSubject(fill(template.getSubjectTemplate(), safeValues));
        String intro = escape(fill(template.getBodyTemplate(), safeValues)).replace("\r\n", "\n").replace("\n", "<br/>");
        List<MailCardField> fields = parseCardFields(template.getCardFields());
        StringBuilder html = new StringBuilder(2048);
        html.append("<div style=\"background:#f0f2f5;padding:16px;font-family:-apple-system,'Segoe UI','PingFang SC',")
                .append("'Microsoft YaHei',sans-serif;\">")
                .append("<table role=\"presentation\" width=\"100%\" cellpadding=\"0\" cellspacing=\"0\" ")
                .append("style=\"max-width:600px;margin:0 auto;background:#ffffff;border:1px solid ")
                .append(safeTone.outerBorder).append(";border-collapse:collapse;\">");
        appendHeader(html, safeTone);
        appendBanner(html, safeTone);
        html.append("<tr><td style=\"padding:20px;font-size:14px;line-height:1.7;color:#1f2329;\">")
                .append("<p style=\"margin:0 0 12px;\">").append(intro).append("</p>");
        appendCard(html, fields == null ? List.of() : fields, safeValues, safeTone);
        appendLink(html, template.getCtaText(), link, safeTone);
        html.append("</td></tr>")
                .append("<tr><td style=\"padding:12px 20px;background:#fafbfc;border-top:1px solid #eef0f3;")
                .append("font-size:12px;color:#86909c;\">").append(escape(FOOTER)).append("</td></tr>")
                .append("</table></div>");
        return new RenderedMail(subject, html.toString());
    }

    /** 在已渲染的标题前加固定前缀（如“[临期] ”），结果仍满足列长。 */
    public static String prefixSubject(String prefix, String subject)
    {
        return cleanSubject(nullToEmpty(prefix) + nullToEmpty(subject));
    }

    /** 模板预览使用的示例数据，与原型保持一致。 */
    public static Map<MailTemplateVariable, String> sampleValues()
    {
        Map<MailTemplateVariable, String> values = new EnumMap<>(MailTemplateVariable.class);
        values.put(MailTemplateVariable.RECIPIENT, "张伟");
        values.put(MailTemplateVariable.BUSINESS_NAME, "工作联系单");
        values.put(MailTemplateVariable.BUSINESS_NO, "GZLXD-2026-0412");
        values.put(MailTemplateVariable.SUMMARY, "关于主泵电机定子线圈耐压试验见证点调整");
        values.put(MailTemplateVariable.CURRENT_NODE, "监造确认");
        values.put(MailTemplateVariable.INITIATOR, "李娜");
        values.put(MailTemplateVariable.DUE_TIME, "2026-10-24 17:00");
        values.put(MailTemplateVariable.SEND_TIME, "2026-10-22 10:15");
        return values;
    }

    /**
     * 单次扫描替换占位符。替换值不会再被当作模板解析，
     * 所以业务数据中出现 {{收件人}} 之类的文字时原样输出，不会被二次展开。
     */
    private static String fill(String template, Map<MailTemplateVariable, String> values)
    {
        if (template == null)
        {
            return "";
        }
        Matcher matcher = TOKEN.matcher(template);
        StringBuilder result = new StringBuilder(template.length() + 64);
        while (matcher.find())
        {
            MailTemplateVariable variable = MailTemplateVariable.fromLabel(matcher.group(1));
            String value = variable == null ? "" : nullToEmpty(values.get(variable));
            matcher.appendReplacement(result, Matcher.quoteReplacement(value));
        }
        matcher.appendTail(result);
        return result.toString();
    }

    private static List<String> unknownVariables(String text)
    {
        List<String> unknown = new ArrayList<>();
        if (text == null)
        {
            return unknown;
        }
        Matcher matcher = TOKEN.matcher(text);
        while (matcher.find())
        {
            if (MailTemplateVariable.fromLabel(matcher.group(1)) == null && !unknown.contains(matcher.group(1)))
            {
                unknown.add(matcher.group(1));
            }
        }
        return unknown;
    }

    /** 标题进入邮件头，必须去掉换行防止头注入；超长时按列长截断，避免登记时写库失败。 */
    private static String cleanSubject(String subject)
    {
        String singleLine = REPEATED_SPACES.matcher(SUBJECT_BREAKS.matcher(subject).replaceAll(" ")).replaceAll(" ")
                .trim();
        if (length(singleLine) <= SUBJECT_MAX_LENGTH)
        {
            return singleLine;
        }
        return singleLine.substring(0, singleLine.offsetByCodePoints(0, SUBJECT_MAX_LENGTH));
    }

    private record CardRow(String label, String value, boolean highlight)
    {
    }

    private static void appendHeader(StringBuilder html, MailVisualTone tone)
    {
        html.append("<tr><td style=\"background:").append(tone.headerBg)
                .append(";color:#ffffff;padding:12px 20px;font-size:15px;font-weight:600;\">");
        if (tone.headerBadgeText == null)
        {
            html.append("上发监造 CMS");
        }
        else
        {
            // 用嵌套表格替代 flex，确保 Outlook 等企业邮箱客户端左右对齐不坍塌。
            html.append("<table role=\"presentation\" width=\"100%\" cellpadding=\"0\" cellspacing=\"0\" ")
                    .append("style=\"border-collapse:collapse;\"><tr>")
                    .append("<td style=\"color:#ffffff;font-size:15px;font-weight:600;\">上发监造 CMS</td>")
                    .append("<td align=\"right\" style=\"white-space:nowrap;\">")
                    .append("<span style=\"display:inline-block;background:").append(tone.headerBadgeBg)
                    .append(";color:").append(tone.headerBadgeColor)
                    .append(";font-size:12px;font-weight:600;padding:2px 8px;border-radius:3px;\">")
                    .append(escape(tone.headerBadgeText)).append("</span></td></tr></table>");
        }
        html.append("</td></tr>");
    }

    private static void appendBanner(StringBuilder html, MailVisualTone tone)
    {
        if (tone.bannerText == null)
        {
            return;
        }
        html.append("<tr><td style=\"background:").append(tone.bannerBg)
                .append(";border-bottom:1px solid ").append(tone.bannerBorderBottom)
                .append(";border-left:4px solid ").append(tone.bannerLeftAccent)
                .append(";padding:8px 16px;font-size:13px;font-weight:600;color:").append(tone.bannerColor)
                .append(";\">").append(escape(tone.bannerText)).append("</td></tr>");
    }

    /** 业务类型固定排第一行，其余按卡片字段编码顺序；空值不占行。 */
    private static void appendCard(StringBuilder html, List<MailCardField> fields,
            Map<MailTemplateVariable, String> values, MailVisualTone tone)
    {
        List<CardRow> rows = new ArrayList<>();
        addRow(rows, MailTemplateVariable.BUSINESS_NAME.getLabel(), values.get(MailTemplateVariable.BUSINESS_NAME),
                false);
        for (MailCardField field : MailCardField.values())
        {
            if (fields.contains(field))
            {
                boolean highlight = field == MailCardField.DUE_TIME && tone.dueValueColor != null;
                addRow(rows, field.getLabel(), values.get(field.getVariable()), highlight);
            }
        }
        if (rows.isEmpty())
        {
            return;
        }
        html.append("<table role=\"presentation\" width=\"100%\" cellpadding=\"0\" cellspacing=\"0\" ")
                .append("style=\"margin:12px 0 18px;background:").append(tone.cardBg)
                .append(";border:1px solid ").append(tone.cardBorder).append(";border-collapse:collapse;\">");
        for (CardRow row : rows)
        {
            html.append(row.highlight() && tone.dueRowBg != null
                    ? "<tr style=\"background:" + tone.dueRowBg + ";\">" : "<tr>")
                    .append("<td style=\"width:96px;padding:7px 12px;border-bottom:1px solid ").append(tone.cardBorder)
                    .append(";color:#86909c;white-space:nowrap;vertical-align:top;\">")
                    .append(escape(row.label())).append("</td>")
                    .append("<td style=\"padding:7px 12px;border-bottom:1px solid ").append(tone.cardBorder).append(";")
                    .append(row.highlight() ? "color:" + tone.dueValueColor + ";font-weight:600;" : "")
                    .append("\">").append(escape(row.value())).append("</td></tr>");
        }
        html.append("</table>");
    }

    private static void addRow(List<CardRow> rows, String label, String value, boolean highlight)
    {
        if (!isBlank(value))
        {
            rows.add(new CardRow(label, value, highlight));
        }
    }

    private static void appendLink(StringBuilder html, String cta, String link, MailVisualTone tone)
    {
        if (link == null || !(link.startsWith("https://") || link.startsWith("http://")))
        {
            html.append("<p style=\"margin:0;\">请登录上发监造 CMS 查看。</p>");
            return;
        }
        String safeLink = escape(link);
        html.append("<a href=\"").append(safeLink).append("\" style=\"display:inline-block;background:")
                .append(tone.ctaBg).append(";color:#ffffff;text-decoration:none;padding:8px 20px;border-radius:4px;")
                .append("font-weight:").append(tone.ctaWeight).append(";\">")
                .append(escape(cta)).append("</a>")
                .append("<p style=\"margin:14px 0 0;font-size:12px;color:#86909c;\">按钮无法打开时，请复制链接到浏览器：<br/>")
                .append(safeLink).append("</p>");
    }

    private static String escape(String text)
    {
        return text == null ? "" : HtmlUtils.htmlEscape(text, "UTF-8");
    }

    private static int length(String text)
    {
        return text.codePointCount(0, text.length());
    }

    private static boolean isBlank(String text)
    {
        return text == null || text.isBlank();
    }

    private static String nullToEmpty(String text)
    {
        return text == null ? "" : text;
    }
}
