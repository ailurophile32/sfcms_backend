package com.liangyu.system.enums;

/** 平台内置通知规则，编码必须保持稳定。 */
public enum SysNotificationRuleCode
{
    TODO_DUE_SOON("待办临期提醒", 0, true, 2, null, null, false, true),
    RCA_ANALYSIS_FILL_TIMEOUT("意见整改单原因分析填写时限", 0, true, 7, null, null, false, true),
    RCA_MEASURE_FILL_TIMEOUT("意见整改单纠正措施填写时限", 0, true, 14, null, null, false, true),
    WITNESS_ADVANCE_INTERNAL("厂内见证计划提前通知", 1, true, null, null, null, false, true),
    WITNESS_ADVANCE_SUPPLIER("供方见证计划提前通知", 1, false, null, null, null, false, false),
    WITNESS_NOTICE_AREA_OVERDUE("见证通知工区逾期通知负责人A", 1, true, null, null, null, false, false),
    IWP_AREA_CONFIRM_LEAD("工区确认待办提前量", 0, false, 0, null, null, false, false),
    IWP_JOB_AGGREGATE("工号聚合下达消息", 1, false, null, null, null, false, false),
    IWP_SATISFACTION_SURVEY("客户满意度调查提醒", 1, true, null, null, null, false, false),
    AGREEMENT_UNSIGNED("监造协议未签订提醒", 2, false, null, null, null, true, true),
    DQT_UPLOAD("电气通上传提醒", 1, false, null, null, null, false, true),
    IWP_UNLINKED_NOTICE("未关联通知单预警", 2, true, null, 3, 1, false, true);

    private final String ruleName;
    private final int ruleType;
    private final boolean enabled;
    private final Integer advanceDays;
    private final Integer nuclearDays;
    private final Integer conventionalDays;
    private final boolean recipientsRequired;
    private final boolean integrated;

    SysNotificationRuleCode(String ruleName, int ruleType, boolean enabled, Integer advanceDays,
            Integer nuclearDays, Integer conventionalDays, boolean recipientsRequired, boolean integrated)
    {
        this.ruleName = ruleName;
        this.ruleType = ruleType;
        this.enabled = enabled;
        this.advanceDays = advanceDays;
        this.nuclearDays = nuclearDays;
        this.conventionalDays = conventionalDays;
        this.recipientsRequired = recipientsRequired;
        this.integrated = integrated;
    }

    public String getRuleName() { return ruleName; }
    public int getRuleType() { return ruleType; }
    public boolean isEnabled() { return enabled; }
    public Integer getAdvanceDays() { return advanceDays; }
    public Integer getNuclearDays() { return nuclearDays; }
    public Integer getConventionalDays() { return conventionalDays; }
    public boolean isRecipientsRequired() { return recipientsRequired; }
    public boolean isIntegrated() { return integrated; }
}
