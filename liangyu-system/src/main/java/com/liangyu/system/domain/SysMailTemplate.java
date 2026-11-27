package com.liangyu.system.domain;

import com.liangyu.common.core.domain.BaseEntity;
import lombok.Data;
import lombok.EqualsAndHashCode;

/** 每类邮件一份模板；default_* 保存默认值，供“恢复默认”使用。version 兼作乐观锁。 */
@Data
@EqualsAndHashCode(callSuper = true)
public class SysMailTemplate extends BaseEntity
{
    private static final long serialVersionUID = 1L;

    private Long templateId;
    /** 编码见 MailType。 */
    private Integer mailType;
    private String subjectTemplate;
    private String bodyTemplate;
    /** JSON 数组，元素编码见 MailCardField。 */
    private String cardFields;
    private String ctaText;
    /** 模板主题色（#rrggbb 小写，空值表示回退默认主题色）。 */
    private String themeColor;
    private String defaultSubject;
    private String defaultBody;
    private String defaultCardFields;
    private String defaultCta;
    private String defaultThemeColor;
    private Integer version;
    private String delFlag;
}
