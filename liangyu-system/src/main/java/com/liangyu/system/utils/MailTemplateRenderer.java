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
import java.util.Locale;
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

    /** 普通邮件默认主题色（品牌深蓝）。 */
    public static final String DEFAULT_NORMAL_THEME_COLOR = "#1f3a68";

    /** 临期警告邮件默认主题色（琥珀橙）。 */
    public static final String DEFAULT_WARNING_THEME_COLOR = "#c25700";

    private static final Pattern HEX_COLOR = Pattern.compile("^#[0-9a-fA-F]{6}$");

    private static final String TODO_SUBJECT_TAG = "[待办]";

    private static final String DUE_SOON_TODO_SUBJECT_TAG = "[待办·临期]";

    private static final String DUE_SOON_SUBJECT_PREFIX = "[临期] ";

    private static final Pattern TOKEN = Pattern.compile("\\{\\{\\s*([^{}]*?)\\s*}}");

    private static final Pattern SUBJECT_BREAKS = Pattern.compile("[\\r\\n\\t]+");

    private static final Pattern REPEATED_SPACES = Pattern.compile(" {2,}");

    private static final String FOOTER = "本邮件由系统自动发送，请勿直接回复。打开链接需登录 CMS，并按您的业务权限显示。"
            + "事项状态以系统内为准，若已处理可忽略本邮件。";

    /** 全模板可选推荐预设主题色（均满足与白字 WCAG AA ≥ 4.5:1 对比度）。 */
    public record ThemeColorPreset(String label, String value)
    {
    }

    private static final List<ThemeColorPreset> THEME_COLOR_PRESETS = List.of(
            new ThemeColorPreset("品牌深蓝", "#1f3a68"),
            new ThemeColorPreset("科技蓝", "#1d4ed8"),
            new ThemeColorPreset("琥珀橙", "#c25700"),
            new ThemeColorPreset("警示红", "#cf1322"),
            new ThemeColorPreset("朱砂橙", "#d4380d"),
            new ThemeColorPreset("鎏金棕", "#b45309"),
            new ThemeColorPreset("松石青", "#0e7490"),
            new ThemeColorPreset("森林绿", "#15803d"),
            new ThemeColorPreset("典雅紫", "#6d28d9"));

    private static final MailVisualPalette DEFAULT_NORMAL_PALETTE = new MailVisualPalette(
            "#e5e6eb", "#1f3a68", "#ffffff", null, null, null, null, null, null, null, null,
            "#fafbfc", "#eef0f3", null, null, "#1677ff", "#ffffff", "500");

    private static final MailVisualPalette DEFAULT_WARNING_PALETTE = new MailVisualPalette(
            "#ffd591", "#c25700", "#ffffff", "临期提醒", "#fff7e6", "#ad4e00", "#fff7e6", "#ffd591", "#fa8c16", "#ad4e00",
            "【临期提醒】该事项即将到达办理截止时间，请尽快处理。", "#fffaf2", "#ffe7ba", "#fff3db", "#c25700",
            "#c25700", "#ffffff", "600");

    private MailTemplateRenderer()
    {
    }

    /** 渲染结果：标题为纯文本，正文为完整 HTML。 */
    public record RenderedMail(String subject, String bodyHtml)
    {
    }

    /** 邮件视觉版式：普通邮件保持简洁品牌卡片，临期邮件附带角标、顶部提醒条与截止时间高亮。 */
    public enum MailVisualTone
    {
        NORMAL,
        WARNING
    }

    /** 实际渲染使用的静态内联色板，全部为标准 #rrggbb 以兼容企业邮箱客户端。 */
    private record MailVisualPalette(
            String outerBorder,
            String headerBg,
            String headerText,
            String headerBadgeText,
            String headerBadgeBg,
            String headerBadgeColor,
            String bannerBg,
            String bannerBorderBottom,
            String bannerLeftAccent,
            String bannerColor,
            String bannerText,
            String cardBg,
            String cardBorder,
            String dueRowBg,
            String dueValueColor,
            String ctaBg,
            String ctaText,
            String ctaWeight)
    {
    }

    public static List<ThemeColorPreset> themeColorPresets()
    {
        return THEME_COLOR_PRESETS;
    }

    public static boolean isValidThemeColor(String color)
    {
        return color != null && HEX_COLOR.matcher(color.trim()).matches();
    }

    /** 规范化为小写 #rrggbb；不合法时返回 null。 */
    public static String normalizeThemeColor(String color)
    {
        if (!isValidThemeColor(color))
        {
            return null;
        }
        return color.trim().toLowerCase(Locale.ROOT);
    }

    /** 解析有效主题色；为空或不合法时按邮件类型回退默认主题色。 */
    public static String resolveThemeColor(String color, MailType mailType)
    {
        String normalized = normalizeThemeColor(color);
        if (normalized != null)
        {
            return normalized;
        }
        return mailType != null ? mailType.defaultThemeColor() : DEFAULT_NORMAL_THEME_COLOR;
    }

    /** 统一决定登记与预览的视觉主题：待办临期及发出即临期的流程待办使用警告版式，其余保持普通版式。 */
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
     * 长度按字符（码点）计算，与数据库 varchar 字符计数方式一致。
     */
    public static List<String> validate(MailType mailType, String subject, String body, String cardFields,
            String cta)
    {
        return validate(mailType, subject, body, cardFields, cta, null);
    }

    /** 含主题色校验的完整模板校验；themeColor 为 null 时表示沿用默认色，非空须满足 #rrggbb。 */
    public static List<String> validate(MailType mailType, String subject, String body, String cardFields,
            String cta, String themeColor)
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
        if (themeColor != null && !isValidThemeColor(themeColor))
        {
            String example = mailType != null ? mailType.defaultThemeColor() : DEFAULT_NORMAL_THEME_COLOR;
            errors.add("主题色格式无效，请输入6位十六进制色值（如 " + example + "）");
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

    /** 按指定视觉主题渲染邮件；默认读取模板自身配置的主题色，tone 为空时回退为普通版式。 */
    public static RenderedMail render(SysMailTemplate template, Map<MailTemplateVariable, String> values,
            String link, MailVisualTone tone)
    {
        return render(template, values, link, tone, template == null ? null : template.getThemeColor());
    }

    /** 按指定视觉版式和显式主题色渲染邮件；用于“发出即临期”复用待办临期模板主题色等场景。 */
    public static RenderedMail render(SysMailTemplate template, Map<MailTemplateVariable, String> values,
            String link, MailVisualTone tone, String themeColor)
    {
        MailVisualPalette palette = resolvePalette(tone == null ? MailVisualTone.NORMAL : tone, themeColor);
        Map<MailTemplateVariable, String> safeValues = values == null ? Map.of() : values;
        String subject = cleanSubject(fill(template.getSubjectTemplate(), safeValues));
        String intro = escape(fill(template.getBodyTemplate(), safeValues)).replace("\r\n", "\n").replace("\n", "<br/>");
        List<MailCardField> fields = parseCardFields(template.getCardFields());
        StringBuilder html = new StringBuilder(2048);
        html.append("<div style=\"background:#f0f2f5;padding:16px;font-family:-apple-system,'Segoe UI','PingFang SC',")
                .append("'Microsoft YaHei',sans-serif;\">")
                .append("<table role=\"presentation\" width=\"100%\" cellpadding=\"0\" cellspacing=\"0\" ")
                .append("style=\"max-width:600px;margin:0 auto;background:#ffffff;border:1px solid ")
                .append(palette.outerBorder).append(";border-collapse:collapse;\">");
        appendHeader(html, palette);
        appendBanner(html, palette);
        html.append("<tr><td style=\"padding:20px;font-size:14px;line-height:1.7;color:#1f2329;\">")
                .append("<p style=\"margin:0 0 12px;\">").append(intro).append("</p>");
        appendCard(html, fields == null ? List.of() : fields, safeValues, palette);
        appendLink(html, template.getCtaText(), link, palette);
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

    /**
     * 发出即临期流程待办标题加临期标签：以“[待办]”开头时合并为“[待办·临期]”，
     * 管理员改掉默认标签时退回在最前面加“[临期] ”。
     */
    public static String markDueSoonSubject(String subject)
    {
        String safe = nullToEmpty(subject);
        if (safe.startsWith(TODO_SUBJECT_TAG))
        {
            return prefixSubject(DUE_SOON_TODO_SUBJECT_TAG, safe.substring(TODO_SUBJECT_TAG.length()));
        }
        return prefixSubject(DUE_SOON_SUBJECT_PREFIX, safe);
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
        values.put(MailTemplateVariable.DUE_TIME, "2026-10-24");
        values.put(MailTemplateVariable.SEND_TIME, "2026-10-22 10:15:00");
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

    /**
     * 按视觉版式和主色生成静态内联色板。默认主色保持既有精调色值零回归；
     * 自定义主色在 sRGB 空间派生协调浅底与边框，并按 WCAG 4.5:1 自动保护顶栏/按钮/提示文字可读性。
     */
    private static MailVisualPalette resolvePalette(MailVisualTone tone, String themeColor)
    {
        String hex = normalizeThemeColor(themeColor);
        if (tone == MailVisualTone.WARNING)
        {
            if (hex == null || DEFAULT_WARNING_THEME_COLOR.equals(hex))
            {
                return DEFAULT_WARNING_PALETTE;
            }
            String onPrimary = readableTextOn(hex);
            String bannerBg = mixHex(hex, "#ffffff", 0.08);
            String dueRowBg = mixHex(hex, "#ffffff", 0.14);
            String accentText = ensureReadableDarkText(hex, dueRowBg, 4.5);
            return new MailVisualPalette(
                    mixHex(hex, "#ffffff", 0.38),
                    hex,
                    onPrimary,
                    "临期提醒",
                    bannerBg,
                    accentText,
                    bannerBg,
                    mixHex(hex, "#ffffff", 0.36),
                    hex,
                    accentText,
                    "【临期提醒】该事项即将到达办理截止时间，请尽快处理。",
                    mixHex(hex, "#ffffff", 0.04),
                    mixHex(hex, "#ffffff", 0.22),
                    dueRowBg,
                    accentText,
                    hex,
                    onPrimary,
                    "600");
        }
        if (hex == null || DEFAULT_NORMAL_THEME_COLOR.equals(hex))
        {
            return DEFAULT_NORMAL_PALETTE;
        }
        String onPrimary = readableTextOn(hex);
        return new MailVisualPalette(
                mixHex(hex, "#ffffff", 0.32),
                hex,
                onPrimary,
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                mixHex(hex, "#ffffff", 0.03),
                mixHex(hex, "#ffffff", 0.18),
                null,
                null,
                hex,
                onPrimary,
                "500");
    }

    private static int[] hexToRgb(String hex)
    {
        int n = Integer.parseInt(hex.substring(1), 16);
        return new int[] { (n >> 16) & 0xFF, (n >> 8) & 0xFF, n & 0xFF };
    }

    private static String rgbToHex(double r, double g, double b)
    {
        int cr = Math.max(0, Math.min(255, (int) Math.round(r)));
        int cg = Math.max(0, Math.min(255, (int) Math.round(g)));
        int cb = Math.max(0, Math.min(255, (int) Math.round(b)));
        return String.format(Locale.ROOT, "#%02x%02x%02x", cr, cg, cb);
    }

    private static String mixHex(String hex1, String hex2, double weight1)
    {
        int[] c1 = hexToRgb(hex1);
        int[] c2 = hexToRgb(hex2);
        double weight2 = 1.0 - weight1;
        return rgbToHex(c1[0] * weight1 + c2[0] * weight2, c1[1] * weight1 + c2[1] * weight2,
                c1[2] * weight1 + c2[2] * weight2);
    }

    private static double relativeLuminance(String hex)
    {
        int[] rgb = hexToRgb(hex);
        double r = linearizeChannel(rgb[0]);
        double g = linearizeChannel(rgb[1]);
        double b = linearizeChannel(rgb[2]);
        return 0.2126 * r + 0.7152 * g + 0.0722 * b;
    }

    private static double linearizeChannel(int channel)
    {
        double s = channel / 255.0;
        return s <= 0.03928 ? s / 12.92 : Math.pow((s + 0.055) / 1.055, 2.4);
    }

    private static double contrastRatio(String hex1, String hex2)
    {
        double l1 = relativeLuminance(hex1);
        double l2 = relativeLuminance(hex2);
        return (Math.max(l1, l2) + 0.05) / (Math.min(l1, l2) + 0.05);
    }

    private static String readableTextOn(String bgHex)
    {
        double whiteRatio = contrastRatio(bgHex, "#ffffff");
        double darkRatio = contrastRatio(bgHex, "#1f2329");
        return (whiteRatio < 4.5 && darkRatio > whiteRatio) ? "#1f2329" : "#ffffff";
    }

    private static String ensureReadableDarkText(String baseHex, String bgHex, double minRatio)
    {
        if (contrastRatio(baseHex, bgHex) >= minRatio)
        {
            return baseHex;
        }
        for (int step = 1; step <= 20; step++)
        {
            String candidate = mixHex(baseHex, "#000000", 1.0 - step * 0.045);
            if (contrastRatio(candidate, bgHex) >= minRatio)
            {
                return candidate;
            }
        }
        return "#1f2329";
    }

    private static void appendHeader(StringBuilder html, MailVisualPalette palette)
    {
        html.append("<tr><td style=\"background:").append(palette.headerBg)
                .append(";color:").append(palette.headerText)
                .append(";padding:12px 20px;font-size:15px;font-weight:600;\">");
        if (palette.headerBadgeText == null)
        {
            html.append("上发监造 CMS");
        }
        else
        {
            // 用嵌套表格替代 flex，确保 Outlook 等企业邮箱客户端左右对齐不坍塌。
            html.append("<table role=\"presentation\" width=\"100%\" cellpadding=\"0\" cellspacing=\"0\" ")
                    .append("style=\"border-collapse:collapse;\"><tr>")
                    .append("<td style=\"color:").append(palette.headerText)
                    .append(";font-size:15px;font-weight:600;\">上发监造 CMS</td>")
                    .append("<td align=\"right\" style=\"white-space:nowrap;\">")
                    .append("<span style=\"display:inline-block;background:").append(palette.headerBadgeBg)
                    .append(";color:").append(palette.headerBadgeColor)
                    .append(";font-size:12px;font-weight:600;padding:2px 8px;border-radius:3px;\">")
                    .append(escape(palette.headerBadgeText)).append("</span></td></tr></table>");
        }
        html.append("</td></tr>");
    }

    private static void appendBanner(StringBuilder html, MailVisualPalette palette)
    {
        if (palette.bannerText == null)
        {
            return;
        }
        html.append("<tr><td style=\"background:").append(palette.bannerBg)
                .append(";border-bottom:1px solid ").append(palette.bannerBorderBottom)
                .append(";border-left:4px solid ").append(palette.bannerLeftAccent)
                .append(";padding:8px 16px;font-size:13px;font-weight:600;color:").append(palette.bannerColor)
                .append(";\">").append(escape(palette.bannerText)).append("</td></tr>");
    }

    /** 业务类型固定排第一行，其余按卡片字段编码顺序；空值不占行。 */
    private static void appendCard(StringBuilder html, List<MailCardField> fields,
            Map<MailTemplateVariable, String> values, MailVisualPalette palette)
    {
        List<CardRow> rows = new ArrayList<>();
        addRow(rows, MailTemplateVariable.BUSINESS_NAME.getLabel(), values.get(MailTemplateVariable.BUSINESS_NAME),
                false);
        for (MailCardField field : MailCardField.values())
        {
            if (fields.contains(field))
            {
                boolean highlight = field == MailCardField.DUE_TIME && palette.dueValueColor != null;
                addRow(rows, field.getLabel(), values.get(field.getVariable()), highlight);
            }
        }
        if (rows.isEmpty())
        {
            return;
        }
        html.append("<table role=\"presentation\" width=\"100%\" cellpadding=\"0\" cellspacing=\"0\" ")
                .append("style=\"margin:12px 0 18px;background:").append(palette.cardBg)
                .append(";border:1px solid ").append(palette.cardBorder).append(";border-collapse:collapse;\">");
        for (CardRow row : rows)
        {
            html.append(row.highlight() && palette.dueRowBg != null
                    ? "<tr style=\"background:" + palette.dueRowBg + ";\">" : "<tr>")
                    .append("<td style=\"width:96px;padding:7px 12px;border-bottom:1px solid ").append(palette.cardBorder)
                    .append(";color:#86909c;white-space:nowrap;vertical-align:top;\">")
                    .append(escape(row.label())).append("</td>")
                    .append("<td style=\"padding:7px 12px;border-bottom:1px solid ").append(palette.cardBorder).append(";")
                    .append(row.highlight() ? "color:" + palette.dueValueColor + ";font-weight:600;" : "")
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

    private static void appendLink(StringBuilder html, String cta, String link, MailVisualPalette palette)
    {
        if (link == null || !(link.startsWith("https://") || link.startsWith("http://")))
        {
            html.append("<p style=\"margin:0;\">请登录上发监造 CMS 查看。</p>");
            return;
        }
        String safeLink = escape(link);
        html.append("<a href=\"").append(safeLink).append("\" style=\"display:inline-block;background:")
                .append(palette.ctaBg).append(";color:").append(palette.ctaText)
                .append(";text-decoration:none;padding:8px 20px;border-radius:4px;")
                .append("font-weight:").append(palette.ctaWeight).append(";\">")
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
