package com.liangyu.system.enums;

import java.util.Arrays;
import java.util.List;

/**
 * 邮件模板允许使用的变量白名单。模板中写作 {{标签}}，标签即中文名称。
 * “发起人”固定指流程发起人；转办人、邀请人、留言人不在变量范围内。
 */
public enum MailTemplateVariable
{
    RECIPIENT("收件人"),
    BUSINESS_NAME("业务类型"),
    BUSINESS_NO("业务单号"),
    SUMMARY("事项摘要"),
    CURRENT_NODE("当前节点"),
    INITIATOR("发起人"),
    DUE_TIME("截止时间"),
    SEND_TIME("发送时间");

    private final String label;

    MailTemplateVariable(String label)
    {
        this.label = label;
    }

    public String getLabel()
    {
        return label;
    }

    /** 模板中的占位写法，例如 {{业务单号}}。 */
    public String token()
    {
        return "{{" + label + "}}";
    }

    public static MailTemplateVariable fromLabel(String label)
    {
        if (label == null)
        {
            return null;
        }
        return Arrays.stream(values()).filter(item -> item.label.equals(label)).findFirst().orElse(null);
    }

    public static List<String> labels()
    {
        return Arrays.stream(values()).map(MailTemplateVariable::getLabel).toList();
    }
}
