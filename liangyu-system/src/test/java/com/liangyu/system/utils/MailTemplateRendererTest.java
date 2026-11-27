package com.liangyu.system.utils;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.liangyu.system.domain.SysMailTemplate;
import com.liangyu.system.enums.MailCardField;
import com.liangyu.system.enums.MailTemplateVariable;
import com.liangyu.system.enums.MailType;
import com.liangyu.system.utils.MailTemplateRenderer.MailVisualTone;
import com.liangyu.system.utils.MailTemplateRenderer.RenderedMail;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

/**
 * 邮件模板渲染与校验测试。
 *
 * 重点覆盖安全边界：业务数据和模板都不能注入 HTML 或邮件头，变量只做单次替换；
 * 以及与数据库列长一致的长度校验、流程类模板必须带业务单号的规则。
 */
class MailTemplateRendererTest
{
    private static final String LINK = "https://cms.example.com/notice-entry?k=0123456789abcdef0123456789abcdef";

    @Test
    void rendersVariablesCardAndButton()
    {
        RenderedMail mail = MailTemplateRenderer.render(
                template("[待办] {{业务类型}} {{业务单号}} · {{当前节点}}", "{{收件人}}，您好：\n请办理。", "[0,2,4]", "前往 CMS 办理"),
                MailTemplateRenderer.sampleValues(), LINK);

        assertEquals("[待办] 工作联系单 GZLXD-2026-0412 · 监造确认", mail.subject());
        assertTrue(mail.bodyHtml().contains("张伟，您好：<br/>请办理。"));
        assertTrue(mail.bodyHtml().contains(">业务类型</td>"));
        assertTrue(mail.bodyHtml().contains(">GZLXD-2026-0412</td>"));
        assertTrue(mail.bodyHtml().contains(">2026-10-24</td>"));
        // 未勾选的字段不出现在卡片里。
        assertFalse(mail.bodyHtml().contains(">事项摘要</td>"));
        assertFalse(mail.bodyHtml().contains(">发起人</td>"));
        assertTrue(mail.bodyHtml().contains("<a href=\"" + LINK + "\""));
        assertTrue(mail.bodyHtml().contains(">前往 CMS 办理</a>"));
        assertTrue(mail.bodyHtml().contains("background:#1f3a68;"));
        assertTrue(mail.bodyHtml().contains("background:#1677ff;"));
        assertFalse(mail.bodyHtml().contains("【临期提醒】"));
    }

    @Test
    void rendersWarningToneForDueSoonMail()
    {
        assertEquals(MailVisualTone.WARNING, MailTemplateRenderer.toneOf(MailType.TODO_DUE_SOON, false));
        assertEquals(MailVisualTone.WARNING, MailTemplateRenderer.toneOf(MailType.WORKFLOW_TODO, true));
        assertEquals(MailVisualTone.NORMAL, MailTemplateRenderer.toneOf(MailType.WORKFLOW_TODO, false));
        assertEquals(MailVisualTone.NORMAL, MailTemplateRenderer.toneOf(MailType.TODO_OVERDUE, false));

        RenderedMail mail = MailTemplateRenderer.render(
                template("[临期] {{业务单号}} 待办将于 {{截止时间}} 到期", "{{收件人}}，您好：\n以下待办即将到期，请尽快办理。",
                        "[0,1,2,4]", "前往 CMS 办理"),
                MailTemplateRenderer.sampleValues(), LINK, MailVisualTone.WARNING);

        assertTrue(mail.bodyHtml().contains("border:1px solid #ffd591;"));
        assertTrue(mail.bodyHtml().contains("background:#c25700;color:#ffffff;padding:12px 20px;"));
        assertTrue(mail.bodyHtml().contains(">临期提醒</span>"));
        assertTrue(mail.bodyHtml().contains("border-left:4px solid #fa8c16;"));
        assertTrue(mail.bodyHtml().contains("【临期提醒】该事项即将到达办理截止时间，请尽快处理。"));
        assertTrue(mail.bodyHtml().contains("background:#fffaf2;border:1px solid #ffe7ba;"));
        assertTrue(mail.bodyHtml().contains("<tr style=\"background:#fff3db;\"><td style=\"width:96px;padding:7px 12px;border-bottom:1px solid #ffe7ba;color:#86909c;white-space:nowrap;vertical-align:top;\">截止时间</td><td style=\"padding:7px 12px;border-bottom:1px solid #ffe7ba;color:#c25700;font-weight:600;\">2026-10-24</td></tr>"));
        assertFalse(mail.bodyHtml().contains("<tr style=\"background:#fff3db;\"><td style=\"width:96px;padding:7px 12px;border-bottom:1px solid #ffe7ba;color:#86909c;white-space:nowrap;vertical-align:top;\">业务单号</td>"));
        assertTrue(mail.bodyHtml().contains("display:inline-block;background:#c25700;color:#ffffff;text-decoration:none;padding:8px 20px;border-radius:4px;font-weight:600;"));
    }

    @Test
    void rendersCustomThemeColorsForNormalAndWarningWithContrastGuard()
    {
        SysMailTemplate normalCustom = template("[办结] {{业务单号}}", "{{收件人}}，您好：", "[0,1]", "在 CMS 查看");
        normalCustom.setThemeColor("#15803D");
        RenderedMail normalMail = MailTemplateRenderer.render(normalCustom, MailTemplateRenderer.sampleValues(), LINK,
                MailVisualTone.NORMAL);
        assertTrue(normalMail.bodyHtml().contains("background:#15803d;color:#ffffff;padding:12px 20px;"));
        assertTrue(normalMail.bodyHtml().contains("display:inline-block;background:#15803d;color:#ffffff;"));
        assertFalse(normalMail.bodyHtml().contains("【临期提醒】"));

        SysMailTemplate warningCustom = template("[临期] {{业务单号}}", "{{收件人}}，您好：", "[0,4]", "前往 CMS 办理");
        warningCustom.setThemeColor("#cf1322");
        RenderedMail warningMail = MailTemplateRenderer.render(warningCustom, MailTemplateRenderer.sampleValues(), LINK,
                MailVisualTone.WARNING);
        assertTrue(warningMail.bodyHtml().contains("background:#cf1322;color:#ffffff;padding:12px 20px;"));
        assertTrue(warningMail.bodyHtml().contains("border-left:4px solid #cf1322;"));
        assertTrue(warningMail.bodyHtml().contains("display:inline-block;background:#cf1322;color:#ffffff;"));

        // 偏浅自定义主色应自动切换深色顶栏与按钮文字，避免白字撞色。
        RenderedMail lightMail = MailTemplateRenderer.render(warningCustom, MailTemplateRenderer.sampleValues(), LINK,
                MailVisualTone.WARNING, "#fadb14");
        assertTrue(lightMail.bodyHtml().contains("background:#fadb14;color:#1f2329;padding:12px 20px;"));
        assertTrue(lightMail.bodyHtml().contains("display:inline-block;background:#fadb14;color:#1f2329;"));

        // 非法色值在渲染阶段安全回退默认色，不抛异常也不注入样式。
        RenderedMail fallbackMail = MailTemplateRenderer.render(warningCustom, MailTemplateRenderer.sampleValues(), LINK,
                MailVisualTone.WARNING, "red;background:url(x)");
        assertTrue(fallbackMail.bodyHtml().contains("background:#c25700;color:#ffffff;padding:12px 20px;"));
        assertFalse(fallbackMail.bodyHtml().contains("url(x)"));
    }

    @Test
    void validateRejectsInvalidThemeColorAndAcceptsValidHex()
    {
        assertFalse(MailTemplateRenderer.themeColorPresets().isEmpty());
        assertTrue(MailTemplateRenderer.themeColorPresets().stream()
                .allMatch(preset -> MailTemplateRenderer.isValidThemeColor(preset.value())));
        assertEquals(List.of(), MailTemplateRenderer.validate(MailType.TODO_DUE_SOON,
                "[临期] {{业务单号}}", "{{收件人}}，您好：", "[0,4]", "前往办理", "#CF1322"));
        List<String> invalid = MailTemplateRenderer.validate(MailType.TODO_DUE_SOON,
                "[临期] {{业务单号}}", "{{收件人}}，您好：", "[0,4]", "前往办理", "#123");
        assertEquals(List.of("主题色格式无效，请输入6位十六进制色值（如 #c25700）"), invalid);
        assertFalse(MailTemplateRenderer.validate(MailType.WORKFLOW_TODO,
                "[待办] {{业务单号}}", "{{收件人}}，您好：", "[0]", "办理", "").isEmpty());
    }

    @Test
    void escapesHtmlFromBusinessDataAndTemplate()
    {
        Map<MailTemplateVariable, String> values = MailTemplateRenderer.sampleValues();
        values.put(MailTemplateVariable.SUMMARY, "<script>alert('x')</script> & \"引号\"");
        RenderedMail mail = MailTemplateRenderer.render(
                template("标题", "<b>{{事项摘要}}</b>", "[1]", "<i>办理</i>"), values, LINK);

        assertFalse(mail.bodyHtml().contains("<script>"));
        assertFalse(mail.bodyHtml().contains("<b>"));
        assertFalse(mail.bodyHtml().contains("<i>"));
        assertTrue(mail.bodyHtml().contains("&lt;script&gt;alert(&#39;x&#39;)&lt;/script&gt; &amp; &quot;引号&quot;"));
        assertTrue(mail.bodyHtml().contains("&lt;i&gt;办理&lt;/i&gt;"));
    }

    @Test
    void doesNotExpandPlaceholdersInsideValues()
    {
        Map<MailTemplateVariable, String> values = MailTemplateRenderer.sampleValues();
        values.put(MailTemplateVariable.SUMMARY, "{{收件人}} $1 \\ 文本");
        RenderedMail mail = MailTemplateRenderer.render(template("{{事项摘要}}", "{{事项摘要}}", "[]", "查看"),
                values, LINK);

        assertEquals("{{收件人}} $1 \\ 文本", mail.subject());
        assertTrue(mail.bodyHtml().contains("{{收件人}} $1 \\ 文本"));
    }

    @Test
    void subjectHasNoLineBreaksAndFitsColumn()
    {
        Map<MailTemplateVariable, String> values = MailTemplateRenderer.sampleValues();
        values.put(MailTemplateVariable.SUMMARY, "第一行\r\nBcc: someone@example.com\t第三段");
        RenderedMail injected = MailTemplateRenderer.render(template("{{事项摘要}}", "x", "[]", "查看"), values, LINK);
        assertEquals("第一行 Bcc: someone@example.com 第三段", injected.subject());

        // 码点计数：200 个“😀”（每个占两个 UTF-16 单元）应完整保留且不被截成半个字符。
        values.put(MailTemplateVariable.SUMMARY, "😀".repeat(205));
        String subject = MailTemplateRenderer.render(template("{{事项摘要}}", "x", "[]", "查看"), values, LINK).subject();
        assertEquals(200, subject.codePointCount(0, subject.length()));
        assertEquals("😀".repeat(200), subject);
    }

    @Test
    void unsafeOrMissingLinkHasNoHref()
    {
        String html = MailTemplateRenderer.render(template("t", "b", "[]", "查看"), Map.of(),
                "javascript:alert(1)").bodyHtml();
        assertFalse(html.contains("href="));
        assertFalse(html.contains("javascript:"));
        assertTrue(html.contains("请登录上发监造 CMS 查看。"));
        assertFalse(MailTemplateRenderer.render(template("t", "b", "[]", "查看"), null, null).bodyHtml()
                .contains("href="));
    }

    @Test
    void blankValuesAndInvalidCardJsonSkipRows()
    {
        Map<MailTemplateVariable, String> values = new EnumMap<>(MailTemplateVariable.class);
        values.put(MailTemplateVariable.BUSINESS_NO, "DQT-1");
        String html = MailTemplateRenderer.render(template("t", "{{收件人}}您好", "[0,1]", "查看"), values, LINK)
                .bodyHtml();
        assertTrue(html.contains(">业务单号</td>"));
        assertFalse(html.contains(">事项摘要</td>"));
        assertFalse(html.contains(">业务类型</td>"));
        assertTrue(html.contains(">您好</p>"));

        String noCard = MailTemplateRenderer.render(template("t", "b", "not-json", "查看"), values, LINK).bodyHtml();
        assertFalse(noCard.contains(">业务单号</td>"));
    }

    @Test
    void validateAcceptsDefaultStyleTemplates()
    {
        assertEquals(List.of(), MailTemplateRenderer.validate(MailType.WORKFLOW_TODO,
                "[待办] {{业务类型}} {{业务单号}} 待您办理 · {{当前节点}}", "{{收件人}}，您好：\n需要您办理。",
                "[0,1,2,3,4]", "前往 CMS 办理"));
        // 电气通上传记录没有业务单号，业务提醒类不强制单号。
        assertEquals(List.of(), MailTemplateRenderer.validate(MailType.DQT_UPLOAD,
                "[提醒] 有新的电气通资料待处理", "{{收件人}}，您好：", "[1]", "前往处理"));
    }

    @Test
    void validateReportsEveryProblem()
    {
        List<String> errors = MailTemplateRenderer.validate(MailType.WORKFLOW_TODO, " ", "{{错误变量}}{{收件人}}{{另一个}}",
                "[9]", "");
        assertTrue(errors.contains("邮件标题不能为空"));
        assertTrue(errors.contains("按钮文字不能为空"));
        assertTrue(errors.contains("未知变量：错误变量、另一个"));
        assertTrue(errors.contains("业务信息卡片字段无效"));
    }

    @Test
    void workflowTemplateMustShowBusinessNo()
    {
        assertTrue(MailTemplateRenderer.validate(MailType.WORKFLOW_CC, "[抄送] {{当前节点}}", "b", "[1,2]", "查看")
                .contains("流程类模板的标题或业务信息卡片至少一处需包含业务单号"));
        assertEquals(List.of(), MailTemplateRenderer.validate(MailType.WORKFLOW_CC, "[抄送] {{业务单号}}", "b", "[]", "查看"));
        assertEquals(List.of(), MailTemplateRenderer.validate(MailType.WORKFLOW_CC, "[抄送]", "b", "[0]", "查看"));
    }

    @Test
    void lengthLimitsCountCharactersLikeMysql()
    {
        assertEquals(List.of(), MailTemplateRenderer.validate(MailType.DQT_UPLOAD, "汉".repeat(200), "正".repeat(1000),
                "[]", "按".repeat(20)));
        List<String> errors = MailTemplateRenderer.validate(MailType.DQT_UPLOAD, "汉".repeat(201), "正".repeat(1001),
                "[]", "按".repeat(21));
        assertTrue(errors.contains("邮件标题长度不能超过200个字符"));
        assertTrue(errors.contains("正文导语长度不能超过1000个字符"));
        assertTrue(errors.contains("按钮文字长度不能超过20个字符"));
    }

    @Test
    void parseCardFieldsRejectsMalformedInput()
    {
        assertEquals(List.of(MailCardField.DUE_TIME, MailCardField.BUSINESS_NO), MailTemplateRenderer.parseCardFields("[4,0]"));
        assertEquals(List.of(), MailTemplateRenderer.parseCardFields("[]"));
        assertNull(MailTemplateRenderer.parseCardFields(null));
        assertNull(MailTemplateRenderer.parseCardFields("[0,0]"));
        assertNull(MailTemplateRenderer.parseCardFields("[5]"));
        assertNull(MailTemplateRenderer.parseCardFields("[\"0\"]"));
        assertNull(MailTemplateRenderer.parseCardFields("[0.0]"));
        assertNull(MailTemplateRenderer.parseCardFields("{\"a\":1}"));
        assertNull(MailTemplateRenderer.parseCardFields("abc"));
    }

    private static SysMailTemplate template(String subject, String body, String cardFields, String cta)
    {
        SysMailTemplate template = new SysMailTemplate();
        template.setSubjectTemplate(subject);
        template.setBodyTemplate(body);
        template.setCardFields(cardFields);
        template.setCtaText(cta);
        return template;
    }
}
