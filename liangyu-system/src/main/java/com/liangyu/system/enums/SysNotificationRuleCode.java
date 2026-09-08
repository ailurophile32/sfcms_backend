package com.liangyu.system.enums;

/** 平台内置通知规则，编码必须保持稳定。 */
public enum SysNotificationRuleCode
{
    TODO_DUE_SOON("待办临期提醒", 0, true, 2, 0, null, null, false, true),
    WITNESS_ADVANCE_INTERNAL("厂内见证计划提前通知", 1, true, null, 0, null, null, false, true),
    WITNESS_ADVANCE_SUPPLIER("供方见证计划提前通知", 1, false, null, 0, null, null, false, false),
    IWP_AREA_CONFIRM_LEAD("工区确认待办提前量", 0, true, 0, 1, null, null, false, true),
    IWP_JOB_AGGREGATE("工号聚合下达消息", 1, true, null, 0, null, null, false, true),
    AGREEMENT_UNSIGNED("监造协议未签订提醒", 2, false, null, 0, null, null, true, true),
    DQT_UPLOAD("电气通上传提醒", 1, false, null, 0, null, null, true, true),
    IWP_UNLINKED_NOTICE("未关联通知单预警", 2, true, null, 0, 3, 1, false, true);

    private final String ruleName;
    private final int ruleType;
    private final boolean enabled;
    private final Integer advanceDays;
    private final int dayMode;
    private final Integer nuclearDays;
    private final Integer conventionalDays;
    private final boolean recipientsRequired;
    private final boolean integrated;

    SysNotificationRuleCode(String ruleName, int ruleType, boolean enabled, Integer advanceDays, int dayMode,
            Integer nuclearDays, Integer conventionalDays, boolean recipientsRequired, boolean integrated)
    {
        this.ruleName = ruleName;
        this.ruleType = ruleType;
        this.enabled = enabled;
        this.advanceDays = advanceDays;
        this.dayMode = dayMode;
        this.nuclearDays = nuclearDays;
        this.conventionalDays = conventionalDays;
        this.recipientsRequired = recipientsRequired;
        this.integrated = integrated;
    }

    public String getRuleName() { return ruleName; }
    public int getRuleType() { return ruleType; }
    public boolean isEnabled() { return enabled; }
    public Integer getAdvanceDays() { return advanceDays; }
    public int getDayMode() { return dayMode; }
    public Integer getNuclearDays() { return nuclearDays; }
    public Integer getConventionalDays() { return conventionalDays; }
    public boolean isRecipientsRequired() { return recipientsRequired; }
    public boolean isIntegrated() { return integrated; }
}
