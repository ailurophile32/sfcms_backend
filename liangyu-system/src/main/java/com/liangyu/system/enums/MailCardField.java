package com.liangyu.system.enums;

import java.util.Arrays;
import java.util.List;

/**
 * 邮件业务信息卡片可选字段，编码保存在 sys_mail_template.card_fields 的 JSON 数组中。
 * 卡片按编码顺序展示，与选择顺序无关，保证同类邮件版式稳定。
 */
public enum MailCardField
{
    /** 编码 0。 */
    BUSINESS_NO(0, MailTemplateVariable.BUSINESS_NO),
    /** 编码 1。 */
    SUMMARY(1, MailTemplateVariable.SUMMARY),
    /** 编码 2。 */
    CURRENT_NODE(2, MailTemplateVariable.CURRENT_NODE),
    /** 编码 3。 */
    INITIATOR(3, MailTemplateVariable.INITIATOR),
    /** 编码 4。 */
    DUE_TIME(4, MailTemplateVariable.DUE_TIME);

    private final int code;

    private final MailTemplateVariable variable;

    MailCardField(int code, MailTemplateVariable variable)
    {
        this.code = code;
        this.variable = variable;
    }

    public int getCode()
    {
        return code;
    }

    public MailTemplateVariable getVariable()
    {
        return variable;
    }

    public String getLabel()
    {
        return variable.getLabel();
    }

    public static MailCardField fromCode(Integer code)
    {
        if (code == null)
        {
            return null;
        }
        return Arrays.stream(values()).filter(item -> item.code == code).findFirst().orElse(null);
    }

    public static List<Option> options()
    {
        return Arrays.stream(values()).map(item -> new Option(item.getLabel(), item.code)).toList();
    }

    public record Option(String label, int value)
    {
    }
}
